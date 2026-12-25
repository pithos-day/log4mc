package day.pithos.log4mc.capture;

import day.pithos.log4mc.config.EventKind;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.potion.PotionEffect;

/** ポーションやモブの攻撃などで付いた、ステータス効果の始まりと終わり。 */
final class EffectEvents {
    private final Capture capture;

    EffectEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        capture.on(EventKind.EFFECT, EntityPotionEffectEvent.class, event -> {
            if (event.getEntity() instanceof Player player) {
                switch (event.getAction()) {
                    case ADDED -> start(player, event);
                    case CHANGED -> {
                        if (changesLevel(event)) {
                            start(player, event);
                        }
                    }
                    case REMOVED, CLEARED -> end(player, event);
                }
            }
        });
    }

    /**
     * 効果の強さが変わるか。
     *
     * <p>ビーコンやカメの甲羅は、同じ効果を短い間隔で掛け直し続けるので、時間が延びるだけのものは書かない。
     */
    private static boolean changesLevel(EntityPotionEffectEvent event) {
        return event.isOverride() && event.getOldEffect().getAmplifier() != event.getNewEffect().getAmplifier();
    }

    private void start(Player player, EntityPotionEffectEvent event) {
        capture.event(player, "effect", body -> {
            Describe.effect(event.getNewEffect()).asMap().forEach(body::add);
            body.addProperty("reason", Describe.lower(event.getCause()));
            body.add("causer", Describe.entity(event.getSource()));
        });
    }

    private void end(Player player, EntityPotionEffectEvent event) {
        PotionEffect ended = event.getOldEffect();
        capture.event(player, "effect_end", body -> {
            body.addProperty("effect", ended.getType().getKey().toString());
            body.addProperty("level", Describe.level(ended));
            body.addProperty("reason", Describe.lower(event.getCause()));
        });
    }
}
