package day.pithos.log4mc.capture;

import com.google.gson.JsonObject;
import java.util.Arrays;

/** 一定の数の tick について、処理にかかった時間をまとめる。 */
final class LoadMeter {
    private static final double SLOW_MS = 50;
    private static final double NANOS_PER_SECOND = 1e9;

    private final double[] durations;
    private final long startedAt;
    private int ticks;

    /** @param startedAt 最初の tick の直前の時刻（ナノ秒） */
    LoadMeter(int capacity, long startedAt) {
        this.durations = new double[capacity];
        this.startedAt = startedAt;
    }

    void add(double durationMs) {
        durations[ticks++] = durationMs;
    }

    boolean isFull() {
        return ticks == durations.length;
    }

    /** @param now 最後の tick の直後の時刻（ナノ秒） */
    void describe(JsonObject body, long now) {
        double[] sorted = Arrays.copyOf(durations, ticks);
        Arrays.sort(sorted);
        JsonObject mspt = new JsonObject();
        mspt.addProperty("avg", Describe.round(Arrays.stream(sorted).average().orElseThrow(), 2));
        mspt.addProperty("p95", Describe.round(sorted[(int) Math.ceil(ticks * 0.95) - 1], 2));
        mspt.addProperty("max", Describe.round(sorted[ticks - 1], 2));
        body.addProperty("tps", Describe.round(ticks * NANOS_PER_SECOND / (now - startedAt), 2));
        body.add("mspt", mspt);
        body.addProperty("slowTicks", Arrays.stream(sorted).filter(duration -> duration > SLOW_MS).count());
    }
}
