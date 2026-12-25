package day.pithos.log4mc.capture;

import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.bukkit.event.entity.PlayerDeathEvent;

/** モブがプレイヤーを狙い始めてから、狙わなくなるまで。 */
final class TargetEvents {
    private record Aim(Mob mob, UUID player, int startTick) {}

    private final Capture capture;
    /** 狙いが別の相手に移ったときは、前の相手が分からないので覚えておく。 */
    private final Map<UUID, Aim> aims = new HashMap<>();

    TargetEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        if (!capture.config().records(EventKind.MOB_TARGET)) {
            return;
        }
        capture.on(EventKind.MOB_TARGET, EntityTargetEvent.class, this::retarget);
        capture.on(EventKind.MOB_TARGET, EntityDeathEvent.class, event -> {
            if (event instanceof PlayerDeathEvent death) {
                endAll(death.getPlayer(), "target_died");
            } else {
                // 消えるのは、倒れてから 1 秒ほど後になる
                end(event.getEntity(), "mob_death");
            }
        });
        capture.on(EventKind.MOB_TARGET, EntityRemoveEvent.class,
                event -> end(event.getEntity(), "mob_" + Describe.lower(event.getCause())));
        capture.beforeSessionEnd(player -> endAll(player, "session_end"));
    }

    private void retarget(EntityTargetEvent event) {
        // 餌を持った人についていくだけのときも届く
        if (!(event.getEntity() instanceof Mob mob) || event.getReason() == TargetReason.TEMPT) {
            return;
        }
        Player target = event.getTarget() instanceof Player player ? player : null;
        Aim aim = aims.get(mob.getUniqueId());
        if (aim != null && target != null && aim.player().equals(target.getUniqueId())) {
            return;
        }
        String reason = Describe.lower(event.getReason());
        end(mob, reason);
        if (target != null && capture.sessions().containsKey(target.getUniqueId())) {
            aims.put(mob.getUniqueId(), new Aim(mob, target.getUniqueId(), Bukkit.getCurrentTick()));
            capture.event(target, "mob_target", body -> describe(body, mob, target, reason));
        }
    }

    private void endAll(Player player, String reason) {
        List<Aim> ended = aims.values().stream().filter(aim -> aim.player().equals(player.getUniqueId())).toList();
        ended.forEach(aim -> end(aim.mob(), reason));
    }

    private void end(Entity mob, String reason) {
        Aim aim = aims.remove(mob.getUniqueId());
        Player player = aim == null ? null : Bukkit.getPlayer(aim.player());
        if (player != null) {
            capture.event(player, "mob_target_end", body -> {
                describe(body, mob, player, reason);
                body.addProperty("ticks", Bukkit.getCurrentTick() - aim.startTick());
            });
        }
    }

    private static void describe(JsonObject body, Entity mob, Player player, String reason) {
        body.add("mob", Describe.individual(mob));
        Location from = mob.getLocation();
        Location to = player.getLocation();
        boolean sameWorld = from.getWorld().equals(to.getWorld());
        body.addProperty("distance", sameWorld ? Describe.round(from.distance(to), 2) : null);
        body.addProperty("reason", reason);
    }
}
