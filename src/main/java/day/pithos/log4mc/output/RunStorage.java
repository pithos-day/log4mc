package day.pithos.log4mc.output;

import day.pithos.log4mc.config.StorageConfig;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 前回までの記録を圧縮し、設定に従って古いものを消す。 */
final class RunStorage {
    private static final long MIB = 1024 * 1024;
    /** 消す設定をしていないときに、増えすぎを知らせる大きさ。 */
    private static final long WARNING_SIZE = 5 * 1024 * MIB;
    /** log4mc が付けた名前のフォルダだけを扱う。人が名前を変えたものは、残したい記録とみなす。 */
    private static final Pattern RUN_NAME = Pattern.compile("\\d{8}-\\d{6}\\.\\d{3}");

    private record Measured(PastRun run, Instant lastWrittenAt, long size) {}

    private final Path runsDir;
    private final Path currentDir;
    private final StorageConfig config;
    private final RecorderLog log;

    /**
     * @param runsDir    起動ごとのフォルダが並ぶ場所
     * @param currentDir 今の起動で書いているフォルダ。触らない
     */
    RunStorage(Path runsDir, Path currentDir, StorageConfig config, RecorderLog log) {
        this.runsDir = runsDir;
        this.currentDir = currentDir;
        this.config = config;
        this.log = log;
    }

    /** 1つの記録で失敗しても、残りは続ける。スレッドを中断されたら、区切りのよいところで終わる。 */
    void maintain(Instant now) throws IOException {
        List<PastRun> runs = pastRuns();
        if (config.keepDays() > 0) {
            deleteExpired(runs, now.minus(Duration.ofDays(config.keepDays())));
        }
        if (config.compress()) {
            compress(runs);
        }
        if (Thread.currentThread().isInterrupted()) {
            return;
        }
        List<Measured> measured = measure(runs);
        long total = new PastRun(currentDir).size() + measured.stream().mapToLong(Measured::size).sum();
        if (config.maxTotalMb() > 0) {
            total = deleteUntilWithin(measured, total, config.maxTotalMb() * MIB);
        }
        report(total);
    }

    private List<PastRun> pastRuns() throws IOException {
        List<PastRun> runs = new ArrayList<>();
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(runsDir)) {
            for (Path dir : dirs) {
                PastRun run = new PastRun(dir);
                if (!dir.getFileName().equals(currentDir.getFileName())
                        && RUN_NAME.matcher(run.name()).matches()
                        && Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)
                        && !run.isEmpty()) {
                    runs.add(run);
                }
            }
        }
        runs.sort(Comparator.comparing(PastRun::name));
        return runs;
    }

    private void deleteExpired(List<PastRun> runs, Instant limit) throws IOException {
        for (Measured run : measure(runs)) {
            if (run.lastWrittenAt().isBefore(limit) && delete(run, config.keepDays() + " 日を過ぎた")) {
                runs.remove(run.run());
            }
        }
    }

    /** 消したら、残りの合計を返す。 */
    private long deleteUntilWithin(List<Measured> runs, long total, long limit) {
        List<Measured> oldestFirst = new ArrayList<>(runs);
        oldestFirst.sort(Comparator.comparing(Measured::lastWrittenAt));
        long remaining = total;
        for (Measured run : oldestFirst) {
            if (remaining <= limit) {
                break;
            }
            if (delete(run, "合計が " + config.maxTotalMb() + " MB を超えた")) {
                remaining -= run.size();
            }
        }
        return remaining;
    }

    private boolean delete(Measured run, String reason) {
        try {
            run.run().delete();
            log.info(reason + "ため、古い記録を消しました: " + run.run().name() + "（" + megabytes(run.size()) + "）");
            return true;
        } catch (IOException e) {
            log.warn("古い記録を消せません: " + run.run().name() + ": " + e);
            return false;
        }
    }

    private void compress(List<PastRun> runs) {
        int count = 0;
        long saved = 0;
        for (PastRun run : runs) {
            try {
                long before = run.size();
                if (run.compress()) {
                    count++;
                    saved += before - run.size();
                }
            } catch (IOException e) {
                if (Thread.currentThread().isInterrupted()) {
                    // 続きは、次に起動したときに行う
                    break;
                }
                log.warn("前の記録を圧縮できません: " + run.name() + ": " + e);
            }
        }
        if (count > 0) {
            log.info("前の記録 " + count + " 回分を圧縮し、" + megabytes(saved) + " 減らしました");
        }
    }

    private static List<Measured> measure(List<PastRun> runs) throws IOException {
        List<Measured> measured = new ArrayList<>();
        for (PastRun run : runs) {
            measured.add(new Measured(run, run.lastWrittenAt(), run.size()));
        }
        return measured;
    }

    private void report(long total) {
        String message = "記録の合計は " + megabytes(total) + " です: " + runsDir;
        if (config.keepDays() == 0 && config.maxTotalMb() == 0 && total > WARNING_SIZE) {
            log.warn(message + "。設定の storage で、古い記録を自動で消せます");
        } else {
            log.info(message);
        }
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f MB", (double) bytes / MIB);
    }
}
