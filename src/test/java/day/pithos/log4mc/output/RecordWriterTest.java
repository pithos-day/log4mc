package day.pithos.log4mc.output;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordWriterTest {
    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final Instant AT = Instant.parse("2026-12-26T01:33:08.120Z");

    @TempDir
    Path dir;

    private final FaultyDisk disk = new FaultyDisk();
    private final List<String> warnings = new CopyOnWriteArrayList<>();
    private final RecorderLog log = new RecorderLog() {
        @Override
        public void info(String message) {}

        @Override
        public void warn(String message) {
            warnings.add(message);
        }
    };

    private RecordWriter start(String instance) {
        RecordWriter writer = new RecordWriter(
                dir, new RecorderInfo("1.0.0", instance, "server", "run"), log, disk, Duration.ofMillis(200));
        writer.start();
        return writer;
    }

    private static void event(RecordWriter writer, String message) {
        JsonObject body = new JsonObject();
        body.addProperty("message", message);
        writer.write(RecordFile.EVENTS, AT, 7, "chat", body);
    }

    private List<JsonObject> rows(RecordFile file) throws IOException {
        return Files.readAllLines(dir.resolve(file.fileName())).stream()
                .map(line -> JsonParser.parseString(line).getAsJsonObject())
                .toList();
    }

    private JsonObject status() throws IOException {
        return JsonParser.parseString(Files.readString(dir.resolve("recorder.json"))).getAsJsonObject();
    }

    private static long count(JsonObject status, String group, RecordFile file) {
        return status.getAsJsonObject(group).get(file.key()).getAsLong();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "時間内に条件を満たさなかった");
            Thread.sleep(10);
        }
    }

    @Test
    void 改行や絵文字を含む値も1行に収まる() throws IOException {
        String message = "1行目\n2行目\r\t\"引用\" <b>&'\u2028 😀 \\";
        RecordWriter writer = start("a");
        event(writer, message);
        JsonObject body = new JsonObject();
        body.add("weapon", null);
        writer.write(RecordFile.EVENTS, AT, 8, "death", body);
        assertTrue(writer.close(LIMIT));

        List<JsonObject> rows = rows(RecordFile.EVENTS);
        assertEquals(2, rows.size());
        JsonObject first = rows.getFirst();
        assertEquals(message, first.get("message").getAsString());
        assertEquals(1, first.get("v").getAsInt());
        assertEquals("a", first.get("instance").getAsString());
        assertEquals(1, first.get("seq").getAsLong());
        assertEquals(7, first.get("tick").getAsInt());
        assertEquals("chat", first.get("type").getAsString());
        assertEquals(AT, OffsetDateTime.parse(first.get("at").getAsString()).toInstant());
        assertTrue(first.get("at").getAsString().matches(".*T\\d\\d:\\d\\d:\\d\\d\\.120[+-]\\d\\d:\\d\\d"));
        assertTrue(rows.get(1).get("weapon").isJsonNull());
    }

    @Test
    void 正常に終わるとclosedになる() throws IOException {
        RecordWriter writer = start("a");
        for (int i = 0; i < 5_000; i++) {
            event(writer, "m" + i);
        }
        assertTrue(writer.close(LIMIT));
        JsonObject status = status();
        assertEquals("closed", status.get("state").getAsString());
        assertFalse(status.get("closedAt").isJsonNull());
        assertTrue(status.get("lastError").isJsonNull());
        assertEquals("run", status.get("runId").getAsString());
        assertEquals(5_000, count(status, "written", RecordFile.EVENTS));
        assertEquals(5_000, rows(RecordFile.EVENTS).size());
        assertEquals(0, count(status, "written", RecordFile.SAMPLES));
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void 閉じなくても1秒以内に書き出す() throws Exception {
        RecordWriter writer = start("a");
        event(writer, "x");
        Thread.sleep(1_000);
        assertEquals(1, rows(RecordFile.EVENTS).size());
        assertEquals("recording", status().get("state").getAsString());
        writer.close(LIMIT);
    }

    @Test
    void あふれた行は捨てて数え番号を飛ばす() throws Exception {
        disk.hung = true;
        RecordWriter writer = start("a");
        event(writer, "最初");
        int capacity = RecordFile.EVENTS.capacity();
        for (int i = 0; i < capacity + 50; i++) {
            event(writer, "m");
        }
        writer.writeEssential(RecordFile.EVENTS, AT, 9, "session_end", new JsonObject());
        disk.hung = false;
        assertTrue(writer.close(LIMIT));

        List<JsonObject> rows = rows(RecordFile.EVENTS);
        assertEquals(capacity + 1, rows.size());
        assertEquals("session_end", rows.getLast().get("type").getAsString());
        assertEquals(capacity + 52, rows.getLast().get("seq").getAsLong());
        JsonObject status = status();
        assertEquals(51, count(status, "dropped", RecordFile.EVENTS));
        assertEquals(capacity + 1, count(status, "written", RecordFile.EVENTS));
        assertEquals("closed", status.get("state").getAsString());
        assertFalse(status.get("lastError").isJsonNull());
    }

    @Test
    void 書き込みに失敗しても回復すれば欠けない() throws Exception {
        RecordWriter writer = start("a");
        event(writer, "前");
        await(() -> lines() == 1);
        disk.full = true;
        event(writer, "失敗中1");
        await(() -> !warnings.isEmpty());
        event(writer, "失敗中2");
        Thread.sleep(500);
        assertEquals(1, warnings.size(), "同じ警告を出し続けない");
        assertEquals("recording", status().get("state").getAsString());
        assertFalse(status().get("lastError").isJsonNull());
        disk.full = false;
        assertTrue(writer.close(LIMIT));

        assertEquals(List.of("前", "失敗中1", "失敗中2"),
                rows(RecordFile.EVENTS).stream().map(row -> row.get("message").getAsString()).toList());
        assertEquals(3, count(status(), "written", RecordFile.EVENTS));
        assertEquals(0, count(status(), "dropped", RecordFile.EVENTS));
    }

    private long lines() {
        try {
            return Files.readString(dir.resolve(RecordFile.EVENTS.fileName())).chars().filter(c -> c == '\n').count();
        } catch (IOException e) {
            return 0;
        }
    }

    @Test
    void 停止までに書けなければfailedになり断片も残らない() throws Exception {
        RecordWriter writer = start("a");
        event(writer, "前");
        await(() -> lines() == 1);
        disk.full = true;
        event(writer, "書けない1");
        event(writer, "書けない2");
        long start = System.nanoTime();
        assertFalse(writer.close(Duration.ofSeconds(1)));
        assertTrue(System.nanoTime() - start < Duration.ofSeconds(2).toNanos());

        assertEquals(1, rows(RecordFile.EVENTS).size());
        assertEquals("failed", status().get("state").getAsString());
        assertEquals(1, count(status(), "written", RecordFile.EVENTS));
        assertEquals(2, count(status(), "dropped", RecordFile.EVENTS));
    }

    @Test
    void 書き込みが戻らなくても停止は時間内に終わる() throws IOException {
        disk.hung = true;
        RecordWriter writer = start("a");
        event(writer, "x");
        assertFalse(writer.close(Duration.ofSeconds(1)));
        assertEquals("failed", status().get("state").getAsString());
        assertEquals(1, count(status(), "dropped", RecordFile.EVENTS));
    }

    @Test
    void 出力先が後からできても書き始める() throws Exception {
        Path parent = dir;
        dir = parent.resolve("runs");
        RecordWriter writer = start("a");
        event(writer, "x");
        await(() -> !warnings.isEmpty());
        Files.createDirectory(dir);
        assertTrue(writer.close(LIMIT));
        assertEquals(1, rows(RecordFile.EVENTS).size());
    }

    @Test
    void 読み込み直しても続きに追記し欠けの数を引き継ぐ() throws IOException {
        RecordWriter first = start("a");
        event(first, "1");
        first.lost(RecordFile.EVENTS, "写し取れない");
        assertFalse(first.skipIfBusy(RecordFile.SAMPLES, 0));
        assertTrue(first.close(LIMIT));
        RecordWriter second = start("b");
        event(second, "2");
        assertTrue(second.close(LIMIT));

        List<JsonObject> rows = rows(RecordFile.EVENTS);
        assertEquals(List.of("a", "b"), rows.stream().map(row -> row.get("instance").getAsString()).toList());
        assertEquals(List.of(1L, 1L), rows.stream().map(row -> row.get("seq").getAsLong()).toList());
        JsonObject status = status();
        assertEquals("b", status.get("instance").getAsString());
        assertEquals(2, count(status, "written", RecordFile.EVENTS));
        assertEquals(1, count(status, "dropped", RecordFile.EVENTS));
        assertNotNull(status.get("lastError").getAsString());
    }

    @Test
    void 書きかけの末尾は取り除いて数える() throws IOException {
        Files.writeString(dir.resolve("events.jsonl"), "{\"a\":1}\n{\"a\":\"とちゅ");
        RecordWriter writer = start("b");
        event(writer, "続き");
        assertTrue(writer.close(LIMIT));
        assertEquals(2, rows(RecordFile.EVENTS).size());
        assertEquals(2, count(status(), "written", RecordFile.EVENTS));
        assertEquals(1, count(status(), "dropped", RecordFile.EVENTS));
    }

    @Test
    void 改行だけが欠けた末尾は残す() throws IOException {
        Files.writeString(dir.resolve("events.jsonl"), "{\"a\":1}\n{\"a\":2}");
        RecordWriter writer = start("b");
        event(writer, "続き");
        assertTrue(writer.close(LIMIT));
        assertEquals(3, rows(RecordFile.EVENTS).size());
        assertEquals(3, count(status(), "written", RecordFile.EVENTS));
        assertEquals(0, count(status(), "dropped", RecordFile.EVENTS));
    }

    @Test
    void 前の回が書けていなければ定期的な記録を飛ばす() throws Exception {
        disk.hung = true;
        RecordWriter writer = start("a");
        writer.write(RecordFile.SAMPLES, AT, 1, "sample", new JsonObject());
        assertTrue(writer.skipIfBusy(RecordFile.SAMPLES, 0));
        disk.hung = false;
        assertTrue(writer.close(LIMIT));
        assertEquals(1, status().get("skippedSamples").getAsLong());
        assertEquals(0, status().get("skippedTracks").getAsLong());
    }
}
