package day.pithos.log4mc.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * 何をどこに記録するか。
 *
 * @param serverId  省略されていれば null
 * @param runId     省略されていれば null
 * @param outputDir 省略されていれば null
 * @param recordSpectators スペクテイターの行動や動きも記録するか
 * @param runsDir   起動ごとのフォルダを log4mc が作って並べる場所。書き出し先を指定されていれば null
 * @param storage   {@code runsDir} にある記録の残し方
 * @param warnings  記録は始められるが、ログに出すべきこと
 */
public record RecorderConfig(
        boolean enabled,
        String serverId,
        String runId,
        Path outputDir,
        boolean recordSpectators,
        Set<EventKind> events,
        int sampleIntervalSec,
        Set<SampleField> sampleFields,
        int trackIntervalTicks,
        int totalsIntervalSec,
        int loadIntervalSec,
        boolean recordIp,
        Path runsDir,
        StorageConfig storage,
        List<String> warnings) {

    public static final int SCHEMA = 1;

    public boolean records(EventKind kind) {
        return events.contains(kind);
    }

    /** 書き出し先を、{@code newRunsDir} の中のフォルダにする。 */
    RecorderConfig withOwnRun(Path newRunsDir, String name) {
        return new RecorderConfig(enabled, serverId, runId == null ? name : runId, newRunsDir.resolve(name),
                recordSpectators, events, sampleIntervalSec, sampleFields, trackIntervalTicks, totalsIntervalSec,
                loadIntervalSec, recordIp, newRunsDir, storage, warnings);
    }
}
