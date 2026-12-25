package day.pithos.log4mc.config;

import java.util.Locale;

/** 設定の {@code samples.fields} に書ける値。 */
public enum SampleField {
    POSITION,
    HEALTH,
    FOOD,
    XP,
    INVENTORY;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
