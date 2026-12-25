package day.pithos.log4mc.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** 設定ファイルを読む。省略は既定値で補い、知らない項目は警告にとどめ、型の誤りは拒む。 */
public final class ConfigParser {
    private static final int SECONDS_PER_DAY = 24 * 60 * 60;
    private static final int TICKS_PER_SECOND = 20;
    private static final int MAX_KEEP_DAYS = 100 * 365;

    private final List<String> unknown = new ArrayList<>();

    private ConfigParser() {}

    public static RecorderConfig read(Path file) throws ConfigException {
        String text;
        try {
            text = Files.readString(file);
        } catch (IOException e) {
            throw new ConfigException("設定ファイルを読めません: " + e);
        }
        return parse(text);
    }

    public static RecorderConfig parse(String text) throws ConfigException {
        return new ConfigParser().convert(parseObject(text));
    }

    private static JsonObject parseObject(String text) throws ConfigException {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.STRICT);
            JsonElement root = JsonParser.parseReader(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new ConfigException("設定ファイルの JSON の後に、余分な内容があります");
            }
            if (!root.isJsonObject()) {
                throw new ConfigException("設定ファイルの中身が JSON のオブジェクトではありません");
            }
            return root.getAsJsonObject();
        } catch (IOException | JsonParseException e) {
            throw new ConfigException("設定ファイルの JSON が壊れています: " + e.getMessage());
        }
    }

    private RecorderConfig convert(JsonObject json) throws ConfigException {
        // 版が違えばほかの項目の意味も変わりうるので、最初に確かめる
        Section root = new Section("", json);
        JsonElement schema = root.take("schema");
        if (schema != null && !isNumber(schema, RecorderConfig.SCHEMA)) {
            throw new ConfigException("対応していない schema です: " + schema + "（対応しているのは " + RecorderConfig.SCHEMA + "）");
        }

        boolean enabled = root.bool("enabled", true);
        String serverId = root.string("serverId");
        String runId = root.string("runId");
        Path outputDir = outputDir(root.string("outputDir"));
        boolean recordSpectators = root.bool("spectators", false);

        Section eventsSection = root.section("events");
        Set<EventKind> events = EnumSet.noneOf(EventKind.class);
        for (EventKind kind : EventKind.values()) {
            if (eventsSection.bool(kind.key(), kind.enabledByDefault())) {
                events.add(kind);
            }
        }
        eventsSection.finish();

        Section samples = root.section("samples");
        int sampleInterval = samples.integer("intervalSec", 10, SECONDS_PER_DAY);
        Set<SampleField> fields = sampleFields(samples);
        samples.finish();

        Section tracks = root.section("tracks");
        int trackInterval = tracks.integer("intervalTicks", 4, SECONDS_PER_DAY * TICKS_PER_SECOND);
        tracks.finish();

        Section totals = root.section("totals");
        int totalsInterval = totals.integer("intervalSec", 60, SECONDS_PER_DAY);
        totals.finish();

        Section load = root.section("load");
        int loadInterval = load.integer("intervalSec", 10, SECONDS_PER_DAY);
        load.finish();

        Section privacy = root.section("privacy");
        boolean recordIp = privacy.bool("ip", false);
        privacy.finish();

        Section storageSection = root.section("storage");
        StorageConfig storage = new StorageConfig(
                storageSection.bool("compress", true),
                storageSection.integer("keepDays", 0, MAX_KEEP_DAYS),
                storageSection.integer("maxTotalMb", 0, Integer.MAX_VALUE));
        storageSection.finish();
        root.finish();

        List<String> warnings = unknown.isEmpty()
                ? List.of()
                : List.of("設定に知らない項目があるため、無視します: " + String.join(", ", unknown));
        return new RecorderConfig(enabled, serverId, runId, outputDir, recordSpectators,
                Collections.unmodifiableSet(events), sampleInterval, Collections.unmodifiableSet(fields), trackInterval,
                totalsInterval, loadInterval, recordIp, null, storage, warnings);
    }

    private static Path outputDir(String text) throws ConfigException {
        if (text == null) {
            return null;
        }
        try {
            Path path = Path.of(text);
            if (path.isAbsolute()) {
                return path;
            }
        } catch (InvalidPathException e) {
            // 下でまとめて拒む
        }
        throw new ConfigException("outputDir は絶対パスで指定してください: " + text);
    }

    private Set<SampleField> sampleFields(Section samples) throws ConfigException {
        JsonElement value = samples.take("fields");
        if (value == null) {
            return EnumSet.complementOf(EnumSet.of(SampleField.INVENTORY));
        }
        if (!(value instanceof JsonArray array)) {
            throw new ConfigException("samples.fields は文字列の配列で指定してください: " + value);
        }
        Set<SampleField> fields = EnumSet.noneOf(SampleField.class);
        for (JsonElement element : array) {
            if (!(element instanceof JsonPrimitive primitive) || !primitive.isString()) {
                throw new ConfigException("samples.fields は文字列の配列で指定してください: " + value);
            }
            SampleField field = SampleField.fromKey(primitive.getAsString());
            if (field == null) {
                unknown.add("samples.fields の " + primitive);
            } else {
                fields.add(field);
            }
        }
        return fields;
    }

    private static boolean isNumber(JsonElement value, int expected) {
        return value instanceof JsonPrimitive primitive
                && primitive.isNumber()
                && primitive.getAsBigDecimal().compareTo(BigDecimal.valueOf(expected)) == 0;
    }

    /** 設定の1階層。読んだ項目を取り除いていき、最後に残ったものを知らない項目とみなす。 */
    private final class Section {
        private final String prefix;
        private final JsonObject json;

        Section(String prefix, JsonObject json) {
            this.prefix = prefix;
            this.json = json;
        }

        /** 値を取り出す。省略と null は区別しない。 */
        JsonElement take(String key) {
            JsonElement value = json.remove(key);
            return value == null || value.isJsonNull() ? null : value;
        }

        Section section(String key) throws ConfigException {
            JsonElement value = take(key);
            if (value != null && !value.isJsonObject()) {
                throw invalid(key, "オブジェクト", value);
            }
            return new Section(prefix + key + ".", value == null ? new JsonObject() : value.getAsJsonObject());
        }

        String string(String key) throws ConfigException {
            JsonElement value = take(key);
            if (value == null) {
                return null;
            }
            if (value instanceof JsonPrimitive primitive && primitive.isString()) {
                return primitive.getAsString();
            }
            throw invalid(key, "文字列", value);
        }

        boolean bool(String key, boolean defaultValue) throws ConfigException {
            JsonElement value = take(key);
            if (value == null) {
                return defaultValue;
            }
            if (value instanceof JsonPrimitive primitive && primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            throw invalid(key, "true か false", value);
        }

        int integer(String key, int defaultValue, int max) throws ConfigException {
            JsonElement value = take(key);
            if (value == null) {
                return defaultValue;
            }
            if (value instanceof JsonPrimitive primitive && primitive.isNumber()) {
                try {
                    int number = primitive.getAsBigDecimal().intValueExact();
                    if (number >= 0 && number <= max) {
                        return number;
                    }
                } catch (ArithmeticException e) {
                    // 下でまとめて拒む
                }
            }
            throw invalid(key, "0 以上 " + max + " 以下の整数", value);
        }

        void finish() {
            for (String key : json.keySet()) {
                unknown.add(prefix + key);
            }
        }

        private ConfigException invalid(String key, String expected, JsonElement actual) {
            return new ConfigException(prefix + key + " は" + expected + "で指定してください: " + actual);
        }
    }
}
