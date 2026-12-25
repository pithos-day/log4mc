package day.pithos.log4mc.output;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import day.pithos.log4mc.config.StorageConfig;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunStorageTest {
    private static final Instant NOW = Instant.parse("2026-12-26T00:00:00Z");
    private static final String OLD = "20261101-000000.000";
    private static final String RECENT = "20261220-000000.000";
    private static final String CURRENT = "20261226-000000.000";
    private static final int MIB = 1024 * 1024;

    @TempDir
    Path runs;

    private final List<String> infos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final RecorderLog log = new RecorderLog() {
        @Override
        public void info(String message) {
            infos.add(message);
        }

        @Override
        public void warn(String message) {
            warnings.add(message);
        }
    };

    @BeforeEach
    void 今の記録を作る() throws IOException {
        run(CURRENT, 0, "{\"now\":1}\n".getBytes(StandardCharsets.UTF_8));
    }

    private Path run(String name, int daysAgo, byte[] events) throws IOException {
        Path dir = Files.createDirectory(runs.resolve(name));
        Files.write(dir.resolve("events.jsonl"), events);
        Files.writeString(dir.resolve("tracks.jsonl"), "");
        Files.writeString(dir.resolve("recorder.json"), "{}");
        for (String file : List.of("events.jsonl", "tracks.jsonl", "recorder.json")) {
            Files.setLastModifiedTime(dir.resolve(file), FileTime.from(NOW.minus(Duration.ofDays(daysAgo))));
        }
        return dir;
    }

    private void maintain(boolean compress, int keepDays, int maxTotalMb) throws IOException {
        new RunStorage(runs, runs.resolve(CURRENT), new StorageConfig(compress, keepDays, maxTotalMb), log).maintain(NOW);
    }

    private static Set<String> names(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(file -> file.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    private static byte[] decompress(Path file) throws IOException {
        try (InputStream input = new GZIPInputStream(Files.newInputStream(file))) {
            return input.readAllBytes();
        }
    }

    private static byte[] incompressible(int size) {
        byte[] bytes = new byte[size];
        new Random(1).nextBytes(bytes);
        return bytes;
    }

    @Test
    void 前回までの記録だけを圧縮する() throws IOException {
        byte[] events = "{\"message\":\"日本語😀\"}\n".repeat(50_000).getBytes(StandardCharsets.UTF_8);
        Path old = run(OLD, 50, events);
        maintain(true, 0, 0);

        assertEquals(Set.of("events.jsonl.gz", "tracks.jsonl.gz", "recorder.json"), names(old));
        assertEquals(new String(events, StandardCharsets.UTF_8),
                new String(decompress(old.resolve("events.jsonl.gz")), StandardCharsets.UTF_8));
        assertEquals(0, decompress(old.resolve("tracks.jsonl.gz")).length);
        assertEquals(NOW.minus(Duration.ofDays(50)),
                Files.getLastModifiedTime(old.resolve("events.jsonl.gz")).toInstant());
        assertEquals(Set.of("events.jsonl", "tracks.jsonl", "recorder.json"), names(runs.resolve(CURRENT)));
        assertTrue(warnings.isEmpty(), warnings.toString());

        infos.clear();
        maintain(true, 0, 0);
        assertEquals(1, infos.size(), "圧縮済みなら、合計だけを出す");
    }

    @Test
    void 途中で止まった圧縮はやり直す() throws IOException {
        Path old = run(OLD, 50, "{}\n".getBytes(StandardCharsets.UTF_8));
        Files.writeString(old.resolve("events.jsonl.gz"), "壊れている");
        Files.writeString(old.resolve("events.jsonl.gz.tmp"), "書きかけ");
        maintain(true, 0, 0);
        assertEquals("{}\n", new String(decompress(old.resolve("events.jsonl.gz")), StandardCharsets.UTF_8));
        assertEquals(Set.of("events.jsonl.gz", "tracks.jsonl.gz", "recorder.json"), names(old));
    }

    @Test
    void 圧縮できない記録があっても残りを続ける() throws IOException {
        Path broken = run(OLD, 50, "{}\n".getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(broken.resolve("events.jsonl.gz.tmp/中身"));
        Path recent = run(RECENT, 6, "{}\n".getBytes(StandardCharsets.UTF_8));
        try {
            maintain(true, 0, 0);
        } finally {
            assertTrue(Files.exists(broken.resolve("events.jsonl")), "元のファイルは残る");
        }
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(Files.exists(recent.resolve("events.jsonl.gz")));
    }

    @Test
    void 中断されたら元のファイルを残して終わる() throws IOException {
        Path old = run(OLD, 50, incompressible(MIB));
        Thread.currentThread().interrupt();
        try {
            maintain(true, 0, 0);
        } finally {
            assertTrue(Thread.interrupted());
        }
        assertEquals(Set.of("events.jsonl", "tracks.jsonl", "recorder.json"), names(old));
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void 既定では消さない() throws IOException {
        run("20000101-000000.000", 9_000, new byte[0]);
        maintain(true, 0, 0);
        assertEquals(2, names(runs).size());
    }

    @Test
    void 最後に書いてから日数を過ぎた記録を消す() throws IOException {
        run(OLD, 31, new byte[0]);
        // 始まりは古いが、最近まで動いていた
        Path longRunning = run("20260101-000000.000", 29, new byte[0]);
        maintain(false, 30, 0);
        assertEquals(Set.of(CURRENT, longRunning.getFileName().toString()), names(runs));
        assertTrue(infos.getFirst().contains(OLD), infos.toString());
    }

    @Test
    void 合計を超えたら古い方から消す() throws IOException {
        run(OLD, 50, incompressible(2 * MIB));
        run("20261201-000000.000", 25, incompressible(2 * MIB));
        run(RECENT, 6, incompressible(2 * MIB));
        maintain(false, 0, 5);
        assertEquals(Set.of("20261201-000000.000", RECENT, CURRENT), names(runs));
    }

    @Test
    void 今の記録は上限を超えても消さない() throws IOException {
        Files.write(runs.resolve(CURRENT).resolve("events.jsonl"), incompressible(2 * MIB));
        maintain(true, 1, 1);
        assertEquals(Set.of("events.jsonl", "tracks.jsonl", "recorder.json"), names(runs.resolve(CURRENT)));
    }

    @Test
    void 人が変えたものには触らない() throws IOException {
        Path renamed = run("残したい記録", 9_000, new byte[] {'\n'});
        Path noted = run(OLD, 50, new byte[0]);
        Files.writeString(noted.resolve("メモ.txt"), "x");
        Path elsewhere = Files.createDirectory(runs.resolve("実体"));
        Files.writeString(elsewhere.resolve("events.jsonl"), "{}\n");
        Files.createSymbolicLink(runs.resolve("20200101-000000.000"), elsewhere);
        maintain(true, 1, 1);
        assertEquals(Set.of("events.jsonl", "tracks.jsonl", "recorder.json"), names(renamed));
        assertEquals(Set.of("メモ.txt"), names(noted));
        assertEquals(Set.of("events.jsonl"), names(elsewhere));

        infos.clear();
        maintain(true, 1, 1);
        assertEquals(1, infos.size(), infos.toString());
        assertFalse(infos.getFirst().contains(OLD));
    }
}
