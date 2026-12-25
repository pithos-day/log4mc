package day.pithos.log4mc.config;

import java.util.Locale;

/** 設定の {@code samples.fields} に書ける値。 */
public enum SampleField {
    POSITION,
    HEALTH,
    FOOD,
    XP,
    ENVIRONMENT,
    INVENTORY;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** 知らない値なら null。 */
    static SampleField fromKey(String key) {
        for (SampleField field : values()) {
            if (field.key().equals(key)) {
                return field;
            }
        }
        return null;
    }
}
