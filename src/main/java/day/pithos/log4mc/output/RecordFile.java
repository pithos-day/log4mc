package day.pithos.log4mc.output;

import java.util.Locale;

/** 書き出す JSONL の種類と、書き込みを待てる行数の上限。 */
public enum RecordFile {
    EVENTS(20_000),
    SAMPLES(2_000),
    TRACKS(5_000);

    private final int capacity;

    RecordFile(int capacity) {
        this.capacity = capacity;
    }

    int capacity() {
        return capacity;
    }

    /** recorder.json での名前。 */
    String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    String fileName() {
        return key() + ".jsonl";
    }
}
