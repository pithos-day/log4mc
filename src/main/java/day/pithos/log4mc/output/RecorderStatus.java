package day.pithos.log4mc.output;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** recorder.json の中身。欠けの数は、起動回の中で読み込み直されても引き継ぐ。 */
final class RecorderStatus {
    private static final int SCHEMA = 1;
    private static final String FILE_NAME = "recorder.json";

    enum State {
        RECORDING,
        CLOSED,
        FAILED
    }

    private final RecorderInfo info;
    private final Instant startedAt = Instant.now();
    private final Map<RecordFile, AtomicLong> written = counters();
    private final Map<RecordFile, AtomicLong> dropped = counters();
    private final AtomicLong skippedSamples = new AtomicLong();
    private final AtomicLong skippedTracks = new AtomicLong();
    private volatile String lastError;

    RecorderStatus(RecorderInfo info) {
        this.info = info;
    }

    private static Map<RecordFile, AtomicLong> counters() {
        Map<RecordFile, AtomicLong> counters = new EnumMap<>(RecordFile.class);
        for (RecordFile file : RecordFile.values()) {
            counters.put(file, new AtomicLong());
        }
        return counters;
    }

    void setWritten(RecordFile file, long lines) {
        written.get(file).set(lines);
    }

    void drop(RecordFile file, long rows) {
        dropped.get(file).addAndGet(rows);
    }

    long totalDropped() {
        return dropped.values().stream().mapToLong(AtomicLong::get).sum();
    }

    void skip(RecordFile file) {
        switch (file) {
            case SAMPLES -> skippedSamples.incrementAndGet();
            case TRACKS -> skippedTracks.incrementAndGet();
            case EVENTS -> throw new IllegalArgumentException("定期的な記録ではありません: " + file);
        }
    }

    void setLastError(String message) {
        lastError = message;
    }

    /** 同じ起動回の前の instance が残した欠けを足す。 */
    void inherit(Path dir) throws IOException {
        JsonObject previous;
        try {
            previous = JsonParser.parseString(Files.readString(dir.resolve(FILE_NAME))).getAsJsonObject();
        } catch (NoSuchFileException e) {
            return;
        } catch (RuntimeException e) {
            throw new IOException("前の " + FILE_NAME + " が壊れています", e);
        }
        if (previous.get("dropped") instanceof JsonObject counts) {
            for (RecordFile file : RecordFile.values()) {
                drop(file, count(counts.get(file.key())));
            }
        }
        skippedSamples.addAndGet(count(previous.get("skippedSamples")));
        skippedTracks.addAndGet(count(previous.get("skippedTracks")));
        if (previous.get("lastError") instanceof JsonElement error && error.isJsonPrimitive() && lastError == null) {
            lastError = error.getAsString();
        }
    }

    private static long count(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsLong() : 0;
    }

    /** 読む側が書きかけを見ないよう、別のファイルに書いてから置き換える。 */
    void save(Path dir, State state) throws IOException {
        Path temporary = dir.resolve(FILE_NAME + ".tmp");
        Files.writeString(temporary, Json.pretty(toJson(state)) + "\n");
        Files.move(temporary, dir.resolve(FILE_NAME), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private JsonObject toJson(State state) {
        String now = Json.time(Instant.now());
        JsonObject json = new JsonObject();
        json.addProperty("schema", SCHEMA);
        json.addProperty("pluginVersion", info.pluginVersion());
        json.addProperty("serverId", info.serverId());
        json.addProperty("runId", info.runId());
        json.addProperty("instance", info.instance());
        json.addProperty("state", state.name().toLowerCase(Locale.ROOT));
        json.addProperty("startedAt", Json.time(startedAt));
        json.addProperty("updatedAt", now);
        if (state == State.RECORDING) {
            json.add("closedAt", JsonNull.INSTANCE);
        } else {
            json.addProperty("closedAt", now);
        }
        json.add("written", toJson(written));
        json.add("dropped", toJson(dropped));
        json.addProperty("skippedSamples", skippedSamples.get());
        json.addProperty("skippedTracks", skippedTracks.get());
        json.addProperty("lastError", lastError);
        return json;
    }

    private static JsonObject toJson(Map<RecordFile, AtomicLong> counters) {
        JsonObject json = new JsonObject();
        counters.forEach((file, count) -> json.addProperty(file.key(), count.get()));
        return json;
    }
}
