package day.pithos.log4mc.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** 設定を読み、書き出し先まで決める。 */
public final class ConfigLoader {
    private static final String DEFAULT_CONFIG = "default-config.json";
    /** 形を変えるときは、RunStorage が古い記録を見分ける式も直す。 */
    private static final DateTimeFormatter RUN_NAME = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss.SSS");

    private ConfigLoader() {}

    /** 外から渡された設定を読む。書き出し先は、渡した側が決めて用意する。 */
    public static RecorderConfig loadGiven(Path file) throws ConfigException {
        RecorderConfig config = ConfigParser.read(file);
        if (config.enabled() && config.outputDir() == null) {
            throw new ConfigException("設定に outputDir がありません");
        }
        return config;
    }

    /**
     * プラグインのフォルダにある設定を読む。なければ既定値で作る。
     *
     * <p>書き出し先が指定されていなければ、サーバーの起動ごとにフォルダを作る。
     *
     * @param serverStartedAt サーバーの起動時刻。読み込み直しても変わらないので、同じフォルダに続けて書ける
     */
    public static RecorderConfig loadOwn(Path dataDir, Instant serverStartedAt) throws ConfigException {
        Path file = dataDir.resolve("config.json");
        if (Files.notExists(file)) {
            createDefault(file);
        }
        RecorderConfig config = ConfigParser.read(file);
        if (!config.enabled() || config.outputDir() != null) {
            return config;
        }
        String name = RUN_NAME.format(serverStartedAt.atZone(ZoneId.systemDefault()));
        RecorderConfig located = config.withOwnRun(dataDir.resolve("runs").toAbsolutePath(), name);
        try {
            Files.createDirectories(located.outputDir());
        } catch (IOException e) {
            throw new ConfigException("書き出すフォルダを作れません: " + e);
        }
        return located;
    }

    private static void createDefault(Path file) throws ConfigException {
        // 途中で止まっても、壊れた設定が残らないようにする
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try (InputStream content = ConfigLoader.class.getResourceAsStream(DEFAULT_CONFIG)) {
            Files.createDirectories(file.getParent());
            Files.copy(content, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new ConfigException("設定ファイルを作れません: " + e);
        }
    }
}
