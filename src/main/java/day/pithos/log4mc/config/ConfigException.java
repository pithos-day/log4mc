package day.pithos.log4mc.config;

/** 設定が使えないため、記録を始められない。メッセージはそのままログに出す。 */
public final class ConfigException extends Exception {
    private static final long serialVersionUID = 1L;

    public ConfigException(String message) {
        super(message);
    }
}
