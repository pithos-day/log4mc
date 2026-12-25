package day.pithos.log4mc.capture;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import day.pithos.log4mc.config.EventKind;
import java.util.List;
import org.bukkit.ExplosionResult;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

/** 爆発、延焼、モブなど、プレイヤーが直接壊していないブロック。どれも、ブロックが消える前に届く。 */
final class DestructionEvents {
    private final Capture capture;

    DestructionEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        capture.on(EventKind.EXPLOSION, EntityExplodeEvent.class, event ->
                explosion(event.getLocation(), event.getExplosionResult(), event.blockList(),
                        event.getEntity(), JsonNull.INSTANCE));
        capture.on(EventKind.EXPLOSION, BlockExplodeEvent.class, event ->
                explosion(event.getBlock().getLocation(), event.getExplosionResult(), event.blockList(),
                        null, explodedBlock(event.getExplodedBlockState())));
        capture.on(EventKind.BLOCK_BURN, BlockBurnEvent.class, event -> {
            Block fire = event.getIgnitingBlock();
            capture.worldEvent(event.getBlock().getLocation(), "block_burn", body -> {
                body.add("block", Describe.block(event.getBlock()));
                body.add("fire", fire == null ? JsonNull.INSTANCE : Describe.block(fire));
            });
        });
        capture.on(EventKind.ENTITY_BLOCK_BREAK, EntityChangeBlockEvent.class, this::entityBlockBreak);
    }

    /** 1回の爆発を1行にする。連鎖しても、書き込みを待つ行があふれにくい。 */
    private void explosion(
            Location center, ExplosionResult result, List<Block> affected, Entity entity, JsonElement block) {
        // 風の弾は、ドアなどを動かすだけのブロックも一覧に入れて届く
        boolean destroys = result == ExplosionResult.DESTROY || result == ExplosionResult.DESTROY_WITH_DECAY;
        if (!destroys) {
            return;
        }
        List<Block> blocks = affected.stream().filter(target -> !Tag.FIRE.isTagged(target.getType())).toList();
        if (blocks.isEmpty()) {
            return;
        }
        capture.worldEvent(center, "explosion", body -> {
            body.add("entity", Describe.entity(entity));
            body.add("block", block);
            body.add("causer", Describe.entity(causer(entity)));
            body.add("blocks", Describe.blocks(blocks));
        });
    }

    /** 爆発したベッドなど。分からなければ null。 */
    private static JsonElement explodedBlock(BlockState state) {
        // ベッドなどは、消えてから爆発する。まだあるなら、元が分からない爆発の中心に、たまたまあったブロック
        boolean stillThere = state.getBlock().getType() == state.getType();
        return stillThere
                ? JsonNull.INSTANCE
                : Describe.block(state.getType(), state.getX(), state.getY(), state.getZ());
    }

    private void entityBlockBreak(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        Block block = event.getBlock();
        // 砂などは、落ち始めるときにも届く
        if (entity instanceof Player || entity instanceof FallingBlock || !removes(block.getType(), event.getTo())) {
            return;
        }
        capture.worldEvent(entity.getLocation(), "entity_block_break", body -> {
            body.add("entity", Describe.entity(entity));
            body.add("causer", Describe.entity(causer(entity)));
            body.add("block", Describe.block(block));
        });
    }

    /** ブロックがなくなる変化か。水に浸かったブロックは、なくなると水になる。火が消えただけなら含めない。 */
    private static boolean removes(Material from, Material to) {
        boolean emptied = to.isAir() || to == Material.WATER;
        return emptied && from != to && !from.isAir() && !Tag.FIRE.isTagged(from);
    }

    /** 着火した人や、エンドクリスタルを攻撃した人、飛び道具を放った相手。分からなければ null。 */
    private static Entity causer(Entity entity) {
        return switch (entity) {
            case TNTPrimed tnt -> tnt.getSource();
            case Creeper creeper -> creeper.getIgniter();
            case EnderCrystal crystal when crystal.getLastDamageCause() != null ->
                    crystal.getLastDamageCause().getDamageSource().getCausingEntity();
            case Projectile projectile when projectile.getShooter() instanceof Entity shooter -> shooter;
            case null, default -> null;
        };
    }
}
