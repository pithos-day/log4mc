package day.pithos.log4mc.output;

import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 行を受け取り、専用のスレッド1本でファイルに書く。
 *
 * <p>受け取る側は待たされない。列があふれたら行を捨てて数え、書き込みに失敗したら間を空けてやり直す。
 */
public final class RecordWriter {
    private static final int FORMAT_VERSION = 1;
    /** セッションの始まりと終わりのために、上限を超えて使える行数。 */
    private static final int RESERVED = 1_000;
    private static final int MAX_BATCH = 2_000;
    private static final long MIN_BACKOFF_MS = 100;
    private static final long MAX_BACKOFF_MS = 5_000;
    /** 書き切れなかったときに、スレッドを終わらせて後始末するための時間。 */
    private static final Duration ABANDON_GRACE = Duration.ofMillis(500);

    /** スレッドを諦めたことを、やり直しの途中から抜けるために知らせる。 */
    private static final class AbandonedException extends Exception {
        private static final long serialVersionUID = 1L;
    }

    @FunctionalInterface
    private interface Attempt {
        void run() throws IOException;
    }

    private final Path dir;
    private final RecorderInfo info;
    private final RecorderLog log;
    private final ChannelOpener opener;
    private final long statusIntervalNanos;
    private final RecorderStatus status;
    private final LinkedBlockingQueue<Row> queue = new LinkedBlockingQueue<>();
    private final Map<RecordFile, AtomicInteger> pending = new EnumMap<>(RecordFile.class);
    private final Map<RecordFile, Long> lastSeq = new EnumMap<>(RecordFile.class);
    private final Map<RecordFile, JsonlFile> files = new EnumMap<>(RecordFile.class);
    private final CountDownLatch closing = new CountDownLatch(1);
    private final Thread thread;
    private volatile boolean abandoned;
    private boolean overflowLogged;
    private boolean statusFailureLogged;
    private boolean finished;
    private boolean succeeded;
    private long nextStatusAt;

    public RecordWriter(Path dir, RecorderInfo info, RecorderLog log) {
        this(dir, info, log, ChannelOpener.DEFAULT, Duration.ofSeconds(30));
    }

    RecordWriter(Path dir, RecorderInfo info, RecorderLog log, ChannelOpener opener, Duration statusInterval) {
        this.dir = dir;
        this.info = info;
        this.log = log;
        this.opener = opener;
        this.statusIntervalNanos = statusInterval.toNanos();
        this.status = new RecorderStatus(info);
        for (RecordFile file : RecordFile.values()) {
            pending.put(file, new AtomicInteger());
            lastSeq.put(file, 0L);
        }
        this.thread = Thread.ofPlatform().name("log4mc-writer").daemon().unstarted(this::run);
    }

    public void start() {
        thread.start();
    }

    /** 1行を渡す。あふれていれば捨てて数える。 */
    public void write(RecordFile file, Instant at, int tick, String type, JsonObject body) {
        enqueue(file, at, tick, type, body, file.capacity());
    }

    /** ほかの行が意味を持つために欠かせない行を渡す。列があふれていても、予備の分まで受け付ける。 */
    public void writeEssential(RecordFile file, Instant at, int tick, String type, JsonObject body) {
        enqueue(file, at, tick, type, body, file.capacity() + RESERVED);
    }

    private synchronized void enqueue(
            RecordFile file, Instant at, int tick, String type, JsonObject body, int capacity) {
        // 捨てる行にも番号を振り、欠けたことが番号の飛びで分かるようにする
        long seq = lastSeq.merge(file, 1L, Long::sum);
        AtomicInteger waiting = pending.get(file);
        if (finished || waiting.get() >= capacity) {
            status.drop(file, 1);
            if (!overflowLogged) {
                overflowLogged = true;
                String message = file.fileName() + " への書き込みが間に合わず、行を捨てました";
                status.setLastError(message);
                log.warn(message + "。捨てた数は recorder.json に残します");
            }
            return;
        }
        waiting.incrementAndGet();
        queue.add(new Row(file, seq, at, tick, type, body));
    }

    /** 定期的な記録を1回分飛ばすべきか。飛ばすなら、その回数も数える。 */
    public boolean skipIfBusy(RecordFile file, int allowedPending) {
        if (pending.get(file).get() <= allowedPending) {
            return false;
        }
        status.skip(file);
        return true;
    }

    /** 出来事を写し取れず、行を作れなかったことを数える。 */
    public void lost(RecordFile file, String reason) {
        status.drop(file, 1);
        status.setLastError(reason);
    }

    /**
     * 残りを全部書いて終わる。
     *
     * @return 時間内に全部書けたか
     */
    public boolean close(Duration limit) {
        closing.countDown();
        long deadline = System.nanoTime() + limit.minus(ABANDON_GRACE).toNanos();
        if (!join(Duration.ofNanos(Math.max(1, deadline - System.nanoTime())))) {
            abandoned = true;
            thread.interrupt();
            join(ABANDON_GRACE);
        }
        // スレッドが入出力から戻らないときは、ここで終わりを記録する
        return finish(false);
    }

    private boolean join(Duration limit) {
        boolean interrupted = false;
        try {
            return thread.join(limit);
        } catch (InterruptedException e) {
            interrupted = true;
            return false;
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void run() {
        boolean complete = false;
        try {
            retry("記録を始められません", this::openFiles);
            log.info("記録を始めました: " + dir);
            saveStatus();
            List<Row> batch = new ArrayList<>();
            while (true) {
                // 閉じる合図より後に列が空だと確かめられれば、書き残しはない
                boolean last = closing.getCount() == 0;
                Row first = last ? queue.poll() : queue.poll(100, TimeUnit.MILLISECONDS);
                if (first != null) {
                    batch.add(first);
                    queue.drainTo(batch, MAX_BATCH - 1);
                    writeBatch(batch);
                    batch.clear();
                } else if (last) {
                    break;
                }
                if (System.nanoTime() - nextStatusAt >= 0) {
                    saveStatus();
                }
            }
            complete = true;
        } catch (AbandonedException | InterruptedException e) {
            // 書き残しは finish で数える
        } catch (Throwable e) {
            status.setLastError("記録のスレッドが止まりました: " + e);
            log.warn("記録のスレッドが止まりました: " + e);
        } finally {
            Thread.interrupted();
            closeFiles();
            finish(complete);
        }
    }

    private void openFiles() throws IOException {
        for (RecordFile file : RecordFile.values()) {
            if (files.containsKey(file)) {
                continue;
            }
            JsonlFile opened = JsonlFile.open(dir.resolve(file.fileName()), opener);
            files.put(file, opened);
            status.setWritten(file, opened.lines());
            if (opened.hadBrokenTail()) {
                status.drop(file, 1);
                log.warn(file.fileName() + " の末尾に書きかけの行があったため、取り除きました");
            }
        }
        try {
            status.inherit(dir);
        } catch (IOException e) {
            // 引き継げなくても、これからの記録は続けられる
            status.setLastError(e.getMessage());
            log.warn("前の記録の欠けを引き継げません: " + e.getMessage());
        }
    }

    private void writeBatch(List<Row> batch) throws AbandonedException {
        Map<RecordFile, ByteArrayOutputStream> buffers = new EnumMap<>(RecordFile.class);
        Map<RecordFile, Integer> counts = new EnumMap<>(RecordFile.class);
        for (Row row : batch) {
            byte[] line;
            try {
                line = encode(row);
            } catch (RuntimeException e) {
                pending.get(row.file()).decrementAndGet();
                lost(row.file(), row.type() + " の行を JSON にできません: " + e);
                continue;
            }
            buffers.computeIfAbsent(row.file(), _ -> new ByteArrayOutputStream()).writeBytes(line);
            counts.merge(row.file(), 1, Integer::sum);
        }
        for (Map.Entry<RecordFile, ByteArrayOutputStream> entry : buffers.entrySet()) {
            RecordFile file = entry.getKey();
            JsonlFile target = files.get(file);
            byte[] bytes = entry.getValue().toByteArray();
            int rows = counts.get(file);
            retry(file.fileName() + " に書けません", () -> target.append(bytes, rows));
            status.setWritten(file, target.lines());
            pending.get(file).addAndGet(-rows);
        }
    }

    private byte[] encode(Row row) {
        JsonObject json = new JsonObject();
        json.addProperty("v", FORMAT_VERSION);
        json.addProperty("instance", info.instance());
        json.addProperty("seq", row.seq());
        json.addProperty("at", Json.time(row.at()));
        json.addProperty("tick", row.tick());
        json.addProperty("type", row.type());
        row.body().asMap().forEach(json::add);
        return (Json.compact(json) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    /** 成功するまで、間隔を広げながらやり直す。ログには、失敗の始まりと回復だけを出す。 */
    private void retry(String failure, Attempt attempt) throws AbandonedException {
        long backoff = MIN_BACKOFF_MS;
        boolean failed = false;
        while (true) {
            if (abandoned) {
                throw new AbandonedException();
            }
            try {
                attempt.run();
                if (failed) {
                    log.info("記録の書き込みを再開しました");
                    saveStatus();
                }
                return;
            } catch (IOException e) {
                status.setLastError(failure + ": " + e);
                if (!failed) {
                    failed = true;
                    log.warn(failure + "。間を空けてやり直します: " + e);
                    saveStatus();
                }
            }
            try {
                if (closing.await(backoff, TimeUnit.MILLISECONDS)) {
                    // 停止を待たせているので、間隔を広げずに試し続ける
                    Thread.sleep(MIN_BACKOFF_MS);
                } else {
                    backoff = Math.min(backoff * 2, MAX_BACKOFF_MS);
                }
            } catch (InterruptedException e) {
                throw new AbandonedException();
            }
        }
    }

    private void saveStatus() {
        nextStatusAt = System.nanoTime() + statusIntervalNanos;
        saveStatus(RecorderStatus.State.RECORDING);
    }

    private void saveStatus(RecorderStatus.State state) {
        try {
            status.save(dir, state);
            statusFailureLogged = false;
        } catch (IOException e) {
            if (!statusFailureLogged) {
                statusFailureLogged = true;
                status.setLastError("recorder.json を書けません: " + e);
                log.warn("recorder.json を書けません: " + e);
            }
        }
    }

    private void closeFiles() {
        for (JsonlFile file : files.values()) {
            try (file) {
                file.discardPartial();
            } catch (IOException e) {
                status.setLastError("ファイルを閉じられません: " + e);
            }
        }
    }

    /** 終わり方を1度だけ記録する。 */
    private synchronized boolean finish(boolean complete) {
        if (finished) {
            return succeeded;
        }
        finished = true;
        succeeded = complete;
        long remaining = 0;
        for (RecordFile file : RecordFile.values()) {
            int rows = pending.get(file).getAndSet(0);
            status.drop(file, rows);
            remaining += rows;
        }
        if (!complete) {
            log.warn("記録を最後まで書けませんでした。書き残した行: " + remaining);
        }
        saveStatus(complete ? RecorderStatus.State.CLOSED : RecorderStatus.State.FAILED);
        long dropped = status.totalDropped();
        if (dropped > 0) {
            log.warn("この起動回で記録できなかった行: " + dropped);
        }
        return succeeded;
    }
}
