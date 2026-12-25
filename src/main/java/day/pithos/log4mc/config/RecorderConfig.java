package day.pithos.log4mc.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * mcfleet から受け取る設定。
 *
 * @param serverId 省略されていれば null
 * @param runId    省略されていれば null
 * @param warnings 記録は始められるが、ログに出すべきこと
 */
public record RecorderConfig(
        String serverId,
        String runId,
        Path outputDir,
        Set<EventKind> events,
        int sampleIntervalSec,
        Set<SampleField> sampleFields,
        int trackIntervalTicks,
        int totalsIntervalSec,
        boolean recordIp,
        List<String> warnings) {

    public static final int SCHEMA = 1;

    public boolean records(EventKind kind) {
        return events.contains(kind);
    }
}
