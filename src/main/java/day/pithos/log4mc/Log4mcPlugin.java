package day.pithos.log4mc;

import day.pithos.log4mc.capture.Capture;
import day.pithos.log4mc.config.ConfigException;
import day.pithos.log4mc.config.ConfigParser;
import day.pithos.log4mc.config.RecorderConfig;
import day.pithos.log4mc.output.RecordWriter;
import day.pithos.log4mc.output.RecorderInfo;
import day.pithos.log4mc.output.RecorderLog;
import day.pithos.log4mc.session.Ids;
import java.nio.file.Path;
import java.time.Duration;
import org.bukkit.plugin.java.JavaPlugin;

/** 設定の場所を受け取ったときだけ、記録を始める。 */
public final class Log4mcPlugin extends JavaPlugin {
    private static final String CONFIG_PROPERTY = "log4mc.config";
    private static final Duration CLOSE_LIMIT = Duration.ofSeconds(10);

    private RecordWriter writer;
    private Capture capture;

    @Override
    public void onEnable() {
        String configPath = System.getProperty(CONFIG_PROPERTY);
        if (configPath == null || configPath.isBlank()) {
            getSLF4JLogger().info("-D{} が指定されていないため、記録しません", CONFIG_PROPERTY);
            return;
        }
        RecorderConfig config;
        try {
            config = ConfigParser.read(Path.of(configPath));
        } catch (ConfigException | IllegalArgumentException e) {
            getSLF4JLogger().error("記録を始められません: {}", e.getMessage());
            return;
        }
        config.warnings().forEach(getSLF4JLogger()::warn);

        RecorderLog log = new RecorderLog() {
            @Override
            public void info(String message) {
                getSLF4JLogger().info(message);
            }

            @Override
            public void warn(String message) {
                getSLF4JLogger().warn(message);
            }
        };
        RecorderInfo info =
                new RecorderInfo(getPluginMeta().getVersion(), Ids.random(), config.serverId(), config.runId());
        writer = new RecordWriter(config.outputDir(), info, log);
        writer.start();
        capture = new Capture(this, config, writer, log);
        capture.start();
    }

    @Override
    public void onDisable() {
        if (writer == null) {
            return;
        }
        try {
            // 停止するときは、プレイヤーの退出より先にここへ来る
            capture.stop(getServer().isStopping() ? "server_stop" : "plugin_disable");
        } finally {
            writer.close(CLOSE_LIMIT);
            writer = null;
            capture = null;
        }
    }
}
