package day.pithos.log4mc;

import day.pithos.log4mc.capture.Capture;
import day.pithos.log4mc.config.ConfigException;
import day.pithos.log4mc.config.ConfigLoader;
import day.pithos.log4mc.config.RecorderConfig;
import day.pithos.log4mc.output.RecordWriter;
import day.pithos.log4mc.output.RecorderInfo;
import day.pithos.log4mc.output.RecorderLog;
import day.pithos.log4mc.output.StorageKeeper;
import day.pithos.log4mc.session.Ids;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** 設定に従って記録を始め、止まるときに書き切る。 */
public final class Log4mcPlugin extends JavaPlugin {
    private static final String CONFIG_PROPERTY = "log4mc.config";
    private static final Duration CLOSE_LIMIT = Duration.ofSeconds(10);
    private static final Duration STORAGE_CLOSE_LIMIT = Duration.ofSeconds(2);

    private RecordWriter writer;
    private Capture capture;
    /** 書き出し先を指定されているときは、記録の整理も任せるので null。 */
    private StorageKeeper storageKeeper;

    @Override
    public void onEnable() {
        RecorderConfig config;
        try {
            config = loadConfig();
        } catch (ConfigException | IllegalArgumentException e) {
            getSLF4JLogger().error("記録を始められません: {}", e.getMessage());
            return;
        }
        config.warnings().forEach(getSLF4JLogger()::warn);
        if (!config.enabled()) {
            getSLF4JLogger().info("設定の enabled が false のため、記録しません");
            return;
        }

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
        if (config.runsDir() != null) {
            storageKeeper = new StorageKeeper(config.runsDir(), config.outputDir(), config.storage(), log);
            storageKeeper.start();
        }
    }

    /** 起動時に渡された設定があればそれを、なければプラグインのフォルダの設定を使う。 */
    private RecorderConfig loadConfig() throws ConfigException {
        String given = System.getProperty(CONFIG_PROPERTY);
        if (given != null && !given.isBlank()) {
            return ConfigLoader.loadGiven(Path.of(given));
        }
        Instant serverStartedAt = Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime());
        return ConfigLoader.loadOwn(getDataPath(), serverStartedAt);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (capture == null) {
            sender.sendMessage("記録できません: 記録が動いていません");
            return true;
        }
        try {
            capture.note(args);
            sender.sendMessage("記録しました");
        } catch (IllegalArgumentException e) {
            sender.sendMessage("記録できません: " + e.getMessage());
        }
        return true;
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
            if (storageKeeper != null) {
                storageKeeper.close(STORAGE_CLOSE_LIMIT);
                storageKeeper = null;
            }
        }
    }
}
