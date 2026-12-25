package day.pithos.log4mc.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigLoaderTest {
    private static final Instant STARTED_AT = Instant.parse("2026-12-26T01:24:48.299Z");

    @TempDir
    Path temporary;

    private Path dataDir;
    private Path configFile;

    @BeforeEach
    void 設定の場所を決める() {
        // プラグインのフォルダは、まだない
        dataDir = temporary.resolve("log4mc");
        configFile = dataDir.resolve("config.json");
    }

    private void write(String config) throws IOException {
        Files.createDirectories(dataDir);
        Files.writeString(configFile, config);
    }

    @Test
    void 設定がなければ既定値で作る() throws Exception {
        RecorderConfig config = ConfigLoader.loadOwn(dataDir, STARTED_AT);

        RecorderConfig defaults = ConfigParser.parse("{}");
        JsonObject json = JsonParser.parseString(Files.readString(configFile)).getAsJsonObject();
        assertEquals(defaults.withOwnRun(config.runsDir(), config.runId()), config);
        assertEquals(
                Set.of("schema", "enabled", "spectators", "events", "samples", "tracks", "totals", "load", "privacy", "storage"),
                json.keySet());
        assertEquals(
                Arrays.stream(EventKind.values()).map(EventKind::key).collect(Collectors.toSet()),
                json.getAsJsonObject("events").keySet());
        try (Stream<Path> files = Files.list(dataDir)) {
            assertEquals(2, files.count(), "config.json と runs のほかは残らない");
        }
    }

    @Test
    void 既にある設定は書き換えない() throws Exception {
        String text = "{\"events\":{\"death\":false}}";
        write(text);
        assertFalse(ConfigLoader.loadOwn(dataDir, STARTED_AT).records(EventKind.DEATH));
        assertEquals(text, Files.readString(configFile));
    }

    @Test
    void 起動ごとのフォルダに書く() throws Exception {
        RecorderConfig first = ConfigLoader.loadOwn(dataDir, STARTED_AT);
        RecorderConfig reloaded = ConfigLoader.loadOwn(dataDir, STARTED_AT);
        RecorderConfig restarted = ConfigLoader.loadOwn(dataDir, STARTED_AT.plusSeconds(60));

        assertTrue(first.runId().matches("\\d{8}-\\d{6}\\.299"), first.runId());
        assertEquals(dataDir.resolve("runs").resolve(first.runId()), first.outputDir());
        assertTrue(Files.isDirectory(first.outputDir()));
        assertEquals(first, reloaded);
        assertFalse(first.outputDir().equals(restarted.outputDir()));
    }

    @Test
    void 書き出し先の指定があれば従う() throws Exception {
        write("{\"outputDir\":\"/elsewhere\",\"runId\":\"r\"}");
        RecorderConfig config = ConfigLoader.loadOwn(dataDir, STARTED_AT);
        assertEquals(Path.of("/elsewhere"), config.outputDir());
        assertEquals("r", config.runId());
        assertNull(config.runsDir());
        assertFalse(Files.exists(dataDir.resolve("runs")));
    }

    @Test
    void 無効ならフォルダを作らない() throws Exception {
        write("{\"enabled\":false}");
        assertFalse(ConfigLoader.loadOwn(dataDir, STARTED_AT).enabled());
        assertFalse(Files.exists(dataDir.resolve("runs")));
    }

    @Test
    void 書き出すフォルダを作れなければ拒む() throws Exception {
        write("{}");
        Files.writeString(dataDir.resolve("runs"), "");
        assertThrows(ConfigException.class, () -> ConfigLoader.loadOwn(dataDir, STARTED_AT));
    }

    @Test
    void 外から渡された設定には書き出し先が要る() throws Exception {
        write("{}");
        ConfigException error = assertThrows(ConfigException.class, () -> ConfigLoader.loadGiven(configFile));
        assertTrue(error.getMessage().contains("outputDir"), error.getMessage());

        write("{\"outputDir\":\"/a\"}");
        assertEquals(Path.of("/a"), ConfigLoader.loadGiven(configFile).outputDir());
    }
}
