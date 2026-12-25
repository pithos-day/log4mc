package day.pithos.log4mc.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigParserTest {
    @Test
    void 省略された項目は既定値になる() throws ConfigException {
        RecorderConfig config = ConfigParser.parse("{}");
        assertTrue(config.enabled());
        assertNull(config.outputDir());
        assertNull(config.runId());
        assertFalse(config.recordSpectators());
        assertEquals(EnumSet.complementOf(EnumSet.of(EventKind.CHAT)), config.events());
        assertEquals(10, config.sampleIntervalSec());
        assertEquals(EnumSet.complementOf(EnumSet.of(SampleField.INVENTORY)), config.sampleFields());
        assertEquals(4, config.trackIntervalTicks());
        assertEquals(60, config.totalsIntervalSec());
        assertEquals(10, config.loadIntervalSec());
        assertFalse(config.recordIp());
        assertEquals(new StorageConfig(true, 0, 0), config.storage());
        assertTrue(config.warnings().isEmpty());
    }

    @Test
    void 指定した値を読む() throws ConfigException {
        RecorderConfig config = ConfigParser.parse("""
                {"schema":1,"enabled":false,"serverId":"s","runId":"r","outputDir":"/runs/日本語","spectators":true,
                 "events":{"chat":true,"death":false},
                 "samples":{"intervalSec":0,"fields":["inventory"]},
                 "tracks":{"intervalTicks":1},"totals":{"intervalSec":5},"load":{"intervalSec":7},"privacy":{"ip":true},
                 "storage":{"compress":false,"keepDays":30,"maxTotalMb":1000}}""");
        assertFalse(config.enabled());
        assertEquals("s", config.serverId());
        assertEquals("r", config.runId());
        assertEquals(Path.of("/runs/日本語"), config.outputDir());
        assertTrue(config.recordSpectators());
        assertTrue(config.records(EventKind.CHAT));
        assertFalse(config.records(EventKind.DEATH));
        assertTrue(config.records(EventKind.KILL));
        assertEquals(0, config.sampleIntervalSec());
        assertEquals(Set.of(SampleField.INVENTORY), config.sampleFields());
        assertEquals(1, config.trackIntervalTicks());
        assertEquals(5, config.totalsIntervalSec());
        assertEquals(7, config.loadIntervalSec());
        assertTrue(config.recordIp());
        assertEquals(new StorageConfig(false, 30, 1000), config.storage());
    }

    @Test
    void 知らない項目は1つの警告にまとめる() throws ConfigException {
        RecorderConfig config = ConfigParser.parse("""
                {"outputDir":"/a","future":1,"events":{"fishing":true},"samples":{"fields":["position","mood"]}}""");
        assertEquals(1, config.warnings().size());
        String warning = config.warnings().getFirst();
        assertTrue(warning.contains("future") && warning.contains("events.fishing") && warning.contains("mood"), warning);
        assertEquals(Set.of(SampleField.POSITION), config.sampleFields());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "0", "\"1\"", "1.5", "true"})
    void 対応していないschemaは拒む(String schema) {
        ConfigException error = assertThrows(ConfigException.class,
                () -> ConfigParser.parse("{\"schema\":" + schema + ",\"outputDir\":\"/a\",\"events\":3}"));
        assertTrue(error.getMessage().contains("schema"), error.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "null", "{\"outputDir\":\"/a\"", "{\"outputDir\":\"/a\"} x", "{outputDir:'/a'}"})
    void 壊れたJSONは拒む(String text) {
        assertThrows(ConfigException.class, () -> ConfigParser.parse(text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"enabled":"no"}                                 | enabled は
            {"spectators":"no"}                              | spectators は
            {"outputDir":"runs/a"}                           | outputDir は絶対パス
            {"outputDir":3}                                  | outputDir は文字列
            {"outputDir":"/a","events":{"death":"yes"}}      | events.death は
            {"outputDir":"/a","events":[]}                   | events は
            {"outputDir":"/a","samples":{"intervalSec":-1}}  | samples.intervalSec は
            {"outputDir":"/a","samples":{"intervalSec":1.5}} | samples.intervalSec は
            {"outputDir":"/a","samples":{"fields":"xp"}}     | samples.fields は
            {"outputDir":"/a","totals":{"intervalSec":1e99}} | totals.intervalSec は
            {"outputDir":"/a","storage":{"keepDays":-1}}     | storage.keepDays は
            """)
    void 使えない値は理由を示して拒む(String text, String reason) {
        ConfigException error = assertThrows(ConfigException.class, () -> ConfigParser.parse(text));
        assertTrue(error.getMessage().contains(reason), error.getMessage());
    }

    @Test
    void 読めないファイルは拒む() {
        assertThrows(ConfigException.class, () -> ConfigParser.read(Path.of("/存在しない/config.json")));
    }
}
