package day.pithos.log4mc.capture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;

/** 死亡、討伐、ダメージ、飛び道具。 */
final class CombatEvents {
    private final Capture capture;

    CombatEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        capture.on(EventKind.DEATH, PlayerDeathEvent.class, this::death);
        capture.on(EventKind.KILL, EntityDeathEvent.class, this::kill);
        capture.on(EventKind.DAMAGE, EntityDamageEvent.class, this::damage);
        capture.on(EventKind.ATTACK, EntityDamageEvent.class, this::attack);
        capture.on(EventKind.SHOOT, ProjectileLaunchEvent.class, this::shoot);
    }

    private void death(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        DamageSource source = event.getDamageSource();
        capture.event(player, "death", body -> {
            Component message = event.deathMessage();
            body.addProperty("damageType", damageType(source));
            body.addProperty("messageKey", message instanceof TranslatableComponent text ? text.key() : null);
            body.addProperty("message", Describe.plain(message));
            body.add("killer", Describe.entity(source.getCausingEntity()));
            body.addProperty("direct", Describe.entityKey(source.getDirectEntity()));
            body.add("weapon", Describe.weapon(source));
            body.addProperty("keptInventory", event.getKeepInventory());
            body.add("drops", Describe.stacksWithEnchants(event.getDrops()));
            body.add("environment", Describe.environment(player));
            body.add("nearby", nearby(player));
        });
    }

    private void kill(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        // サーバーが討伐数を加算する相手と同じ。飼いオオカミや、攻撃した後の落下なども含む
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) {
            return;
        }
        DamageSource source = event.getDamageSource();
        boolean byPlayer = killer.equals(source.getCausingEntity());
        capture.event(killer, "kill", body -> {
            body.add("victim", Describe.entity(victim));
            JsonElement weapon = byPlayer ? Describe.weapon(source) : JsonNull.INSTANCE;
            body.add("weapon", weapon);
            body.addProperty("damageType", damageType(source));
            body.addProperty("byPlayer", byPlayer);
        });
    }

    private void damage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DamageSource source = event.getDamageSource();
        capture.event(player, "damage", body -> {
            addAmount(body, event);
            body.add("attacker", Describe.entity(source.getCausingEntity()));
            body.addProperty("direct", Describe.entityKey(source.getDirectEntity()));
            body.addProperty("health", Describe.round(player.getHealth(), 2));
            body.add("nearby", nearby(player));
        });
    }

    private void attack(EntityDamageEvent event) {
        DamageSource source = event.getDamageSource();
        if (!(event.getEntity() instanceof LivingEntity victim)
                || !(source.getCausingEntity() instanceof Player player)
                || player.equals(victim)) {
            return;
        }
        capture.event(player, "attack", body -> {
            body.add("victim", Describe.entity(victim));
            addAmount(body, event);
            body.add("weapon", Describe.weapon(source));
        });
    }

    private JsonArray nearby(Player player) {
        return Describe.nearby(player, entity -> entity instanceof Player other && capture.isHidden(other));
    }

    private static void addAmount(JsonObject body, EntityDamageEvent event) {
        body.addProperty("amount", Describe.round(event.getFinalDamage(), 3));
        body.addProperty("damageType", damageType(event.getDamageSource()));
    }

    private void shoot(ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player) {
            capture.event(player, "shoot", body -> {
                body.addProperty("projectile", Describe.entityKey(event.getEntity()));
                body.add("weapon", Describe.launcher(event.getEntity()));
            });
        }
    }

    private static String damageType(DamageSource source) {
        return source.getDamageType().getKey().toString();
    }
}
