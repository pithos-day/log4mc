package day.pithos.log4mc.config;

import java.util.Locale;

/** 設定の {@code events} で切り替えられる出来事。 */
public enum EventKind {
    SESSION,
    DEATH,
    ADVANCEMENT,
    CHAT(false),
    BLOCK_BREAK,
    BLOCK_BREAK_ABORT,
    BLOCK_PLACE,
    EXPLOSION,
    BLOCK_BURN,
    ENTITY_BLOCK_BREAK,
    CRAFT,
    CONSUME,
    KILL,
    DAMAGE,
    MOB_TARGET,
    EFFECT,
    GAMEMODE_CHANGE,
    TELEPORT,
    WORLD_CHANGE,
    RESPAWN,
    ENCHANT,
    ANVIL,
    GRINDSTONE,
    ATTACK,
    SHOOT,
    INTERACT,
    ITEM_PICKUP,
    ITEM_DROP,
    INVENTORY_CHANGE,
    CONTAINER,
    MARK,
    ACTIVITY;

    private final boolean enabledByDefault;

    EventKind() {
        this(true);
    }

    EventKind(boolean enabledByDefault) {
        this.enabledByDefault = enabledByDefault;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    boolean enabledByDefault() {
        return enabledByDefault;
    }
}
