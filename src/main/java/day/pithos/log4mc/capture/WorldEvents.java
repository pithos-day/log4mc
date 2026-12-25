package day.pithos.log4mc.capture;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import com.google.gson.JsonNull;
import day.pithos.log4mc.config.EventKind;
import day.pithos.log4mc.output.RecordFile;
import io.papermc.paper.advancement.AdvancementDisplay;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Instant;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** 設置、進捗、ゲームモード、移動、操作、チャット。 */
final class WorldEvents {
    private final Capture capture;

    WorldEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        capture.on(EventKind.BLOCK_PLACE, BlockPlaceEvent.class, event -> {
            if (event.canBuild()) {
                capture.event(event.getPlayer(), "block_place",
                        body -> body.add("block", Describe.block(event.getBlockPlaced())));
            }
        });
        capture.on(EventKind.ADVANCEMENT, PlayerAdvancementDoneEvent.class, event ->
                capture.event(event.getPlayer(), "advancement", body -> {
                    AdvancementDisplay display = event.getAdvancement().getDisplay();
                    body.addProperty("advancement", event.getAdvancement().getKey().toString());
                    body.addProperty("announced",
                            display != null && (display.doesShowToast() || display.doesAnnounceToChat()));
                }));
        capture.on(EventKind.RESPAWN, PlayerPostRespawnEvent.class, event ->
                capture.event(event.getPlayer(), "respawn", body -> {
                    body.add("pos", Describe.position(event.getRespawnedLocation()));
                    body.addProperty("reason", Describe.lower(event.getRespawnReason()));
                }));
        // 変わる前に届くので、共通の項目の gamemode は from と同じになる
        capture.on(EventKind.GAMEMODE_CHANGE, PlayerGameModeChangeEvent.class, event ->
                capture.event(event.getPlayer(), "gamemode_change", body -> {
                    body.addProperty("from", Describe.lower(event.getPlayer().getGameMode()));
                    body.addProperty("to", Describe.lower(event.getNewGameMode()));
                }));
        // 動く前に届くので、共通の項目の pos は from と同じになる
        capture.on(EventKind.TELEPORT, PlayerTeleportEvent.class, event ->
                capture.event(event.getPlayer(), "teleport", body -> {
                    body.add("from", Describe.position(event.getFrom()));
                    body.add("to", Describe.position(event.getTo()));
                    body.addProperty("reason", Describe.lower(event.getCause()));
                }));
        capture.on(EventKind.WORLD_CHANGE, PlayerChangedWorldEvent.class, event ->
                capture.event(event.getPlayer(), "world_change", body -> {
                    body.addProperty("from", event.getFrom().getKey().toString());
                    body.addProperty("to", event.getPlayer().getWorld().getKey().toString());
                }));
        if (capture.config().records(EventKind.INTERACT)) {
            // 空中への右クリックは、最初から取り消された扱いで届く
            capture.listen(PlayerInteractEvent.class, EventPriority.MONITOR, false, this::interact);
        }
        capture.on(EventKind.INTERACT, PlayerInteractEntityEvent.class, this::interactEntity);
        // 記録しないときは、本文を受け取ることもしない
        capture.on(EventKind.CHAT, AsyncChatEvent.class, this::chat);
    }

    private void interact(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick()) {
            return;
        }
        boolean onBlock = event.getClickedBlock() != null;
        boolean canUseBlock = onBlock && event.useInteractedBlock() != Event.Result.DENY;
        boolean canUseItem = event.useItemInHand() != Event.Result.DENY;
        if (!canUseBlock && !canUseItem) {
            return;
        }
        capture.event(event.getPlayer(), "interact", body -> {
            body.addProperty("action", onBlock ? "block" : "item");
            body.addProperty("hand", event.getHand() == null ? null : Describe.lower(event.getHand()));
            body.add("item", Describe.item(event.getItem()));
            body.add("block", onBlock ? Describe.block(event.getClickedBlock()) : JsonNull.INSTANCE);
            body.add("entity", JsonNull.INSTANCE);
        });
    }

    private void interactEntity(PlayerInteractEntityEvent event) {
        if (event instanceof PlayerInteractAtEntityEvent) {
            // 同じ1回の操作で、両方のイベントが届く
            return;
        }
        Player player = event.getPlayer();
        capture.event(player, "interact", body -> {
            body.addProperty("action", "entity");
            body.addProperty("hand", Describe.lower(event.getHand()));
            body.add("item", Describe.item(player.getInventory().getItem(event.getHand())));
            body.add("block", JsonNull.INSTANCE);
            body.add("entity", Describe.entity(event.getRightClicked()));
        });
    }

    /** チャットは別のスレッドで届くので、時刻と本文だけを控えて、残りはメインスレッドで写す。 */
    private void chat(AsyncChatEvent event) {
        Instant at = Instant.now();
        Player player = event.getPlayer();
        String message = Describe.plain(event.message());
        capture.onMainThread("chat", () -> {
            Capture.Draft draft = capture.draft(player, "chat");
            if (draft == null) {
                capture.writer().lost(RecordFile.EVENTS, "退出と重なったチャットを記録できません");
                return;
            }
            draft.body().addProperty("message", message);
            capture.write(new Capture.Draft(at, draft.tick(), draft.type(), draft.body()));
        });
    }
}
