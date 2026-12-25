package day.pithos.log4mc.capture;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import day.pithos.log4mc.session.Dig;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

/** 採掘と、途中でやめた採掘。 */
final class MiningEvents {
    /** 見込みと実際のずれを待つ長さ。 */
    private static final int MARGIN_TICKS = 2;

    private record Target(Location location, JsonObject block, JsonElement tool, Dig dig) {}

    /** 別のブロックに移ったが、まだ壊れるかもしれない採掘。 */
    private record Left(Dig dig, Capture.Draft draft) {}

    private static final class Miner {
        private Target current;
        private final Map<Location, Left> left = new HashMap<>();
    }

    private final Capture capture;
    private final Map<UUID, Miner> miners = new HashMap<>();

    MiningEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        boolean recordsBreak = capture.config().records(EventKind.BLOCK_BREAK);
        boolean recordsAbort = capture.config().records(EventKind.BLOCK_BREAK_ABORT);
        if (!recordsBreak && !recordsAbort) {
            return;
        }
        // 片方だけを記録するときも、掘り始めた時刻と、掘り終えたことを知る必要がある
        EventKind either = recordsBreak ? EventKind.BLOCK_BREAK : EventKind.BLOCK_BREAK_ABORT;
        capture.on(either, BlockDamageEvent.class, this::start);
        capture.on(either, BlockBreakEvent.class, this::finish);
        capture.on(EventKind.BLOCK_BREAK_ABORT, BlockDamageAbortEvent.class,
                event -> abandon(event.getPlayer(), "aborted"));
        capture.on(EventKind.BLOCK_BREAK_ABORT, PlayerDeathEvent.class, event -> abandon(event.getPlayer(), "death"));
        capture.beforeSessionEnd(this::leave);
    }

    private void start(BlockDamageEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        Miner miner = miners.computeIfAbsent(player.getUniqueId(), _ -> new Miner());
        switchAway(player, miner);
        writeLeft(miner, block.getLocation(), null);
        miner.current = new Target(block.getLocation(), Describe.block(block), Describe.item(event.getItemInHand()),
                Dig.start(Bukkit.getCurrentTick(), block.getBreakSpeed(player)));
    }

    private void finish(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Dig dig = takeFinished(player, event.getBlock().getLocation());
        if (!capture.config().records(EventKind.BLOCK_BREAK)) {
            return;
        }
        capture.event(player, "block_break", body -> {
            body.add("block", Describe.block(event.getBlock()));
            body.add("tool", Describe.item(player.getInventory().getItemInMainHand()));
            body.addProperty("ticks", dig == null ? null : dig.elapsed(Bukkit.getCurrentTick()));
        });
    }

    /** 壊れたブロックの採掘を取り除いて返す。クリエイティブモードのように、掘らずに壊したら null。 */
    private Dig takeFinished(Player player, Location location) {
        Miner miner = miners.get(player.getUniqueId());
        if (miner == null) {
            return null;
        }
        if (miner.current != null && miner.current.location().equals(location)) {
            Dig dig = miner.current.dig();
            miner.current = null;
            return dig;
        }
        Left left = miner.left.remove(location);
        return left == null ? null : left.dig();
    }

    /**
     * 掘っている途中で、別のブロックを掘り始めた。
     *
     * <p>プレイヤーの側では掘り終えていても、サーバーでは少し遅れて壊れることがある。壊れるはずの時まで待ってから書く。
     */
    private void switchAway(Player player, Miner miner) {
        Target target = miner.current;
        miner.current = null;
        if (target == null) {
            return;
        }
        Capture.Draft draft = draft(player, target, "switched");
        if (draft == null) {
            return;
        }
        Left left = new Left(target.dig(), draft);
        miner.left.put(target.location(), left);
        int remaining = target.dig().remaining(draft.tick());
        boolean mayBreak = remaining > 0 && target.dig().neededTicks() != Integer.MAX_VALUE;
        if (mayBreak) {
            capture.later(remaining + MARGIN_TICKS, "block_break_abort",
                    () -> writeLeft(miner, target.location(), left));
        } else {
            writeLeft(miner, target.location(), left);
        }
    }

    /** @param expected 書くはずの採掘。同じ場所に別の採掘があれば書かない。null なら、どれでも書く */
    private void writeLeft(Miner miner, Location location, Left expected) {
        Left left = miner.left.get(location);
        if (left != null && (expected == null || left == expected)) {
            miner.left.remove(location);
            capture.write(left.draft());
        }
    }

    private void abandon(Player player, String reason) {
        Miner miner = miners.get(player.getUniqueId());
        if (miner == null || miner.current == null) {
            return;
        }
        Capture.Draft draft = draft(player, miner.current, reason);
        miner.current = null;
        if (draft != null) {
            capture.write(draft);
        }
    }

    private void leave(Player player) {
        abandon(player, "session_end");
        Miner miner = miners.remove(player.getUniqueId());
        if (miner != null) {
            List.copyOf(miner.left.keySet()).forEach(location -> writeLeft(miner, location, null));
        }
    }

    /** 記録しないなら null。 */
    private Capture.Draft draft(Player player, Target target, String reason) {
        if (!capture.config().records(EventKind.BLOCK_BREAK_ABORT)) {
            return null;
        }
        Capture.Draft draft = capture.draft(player, "block_break_abort");
        if (draft != null) {
            draft.body().add("block", target.block());
            draft.body().add("tool", target.tool());
            draft.body().addProperty("ticks", target.dig().wasted(draft.tick()));
            draft.body().addProperty("reason", reason);
        }
        return draft;
    }
}
