package day.pithos.log4mc.output;

import day.pithos.log4mc.config.StorageConfig;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

/** 前回までの記録を、起動時と1日ごとに、記録とは別のスレッドで整理する。 */
public final class StorageKeeper {
    private static final Duration INTERVAL = Duration.ofDays(1);

    private final RunStorage storage;
    private final RecorderLog log;
    private final Thread thread;

    public StorageKeeper(Path runsDir, Path currentDir, StorageConfig config, RecorderLog log) {
        this.storage = new RunStorage(runsDir, currentDir, config, log);
        this.log = log;
        this.thread = Thread.ofPlatform()
                .name("log4mc-storage")
                .daemon()
                .priority(Thread.MIN_PRIORITY)
                .unstarted(this::run);
    }

    public void start() {
        thread.start();
    }

    private void run() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                storage.maintain(Instant.now());
            } catch (IOException | RuntimeException e) {
                if (!Thread.currentThread().isInterrupted()) {
                    log.warn("前の記録を整理できません: " + e);
                }
            }
            try {
                Thread.sleep(INTERVAL);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** 途中でも止める。圧縮の途中だったものは、次に起動したときにやり直す。 */
    public void close(Duration limit) {
        thread.interrupt();
        try {
            thread.join(limit);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
