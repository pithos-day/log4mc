package day.pithos.log4mc.output;

/** 書き込みスレッドからも呼ばれるログの出力先。 */
public interface RecorderLog {
    void info(String message);

    void warn(String message);
}
