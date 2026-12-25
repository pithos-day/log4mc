package day.pithos.log4mc.config;

/**
 * 前回までの記録の残し方。
 *
 * @param keepDays   最後に書いてから、これを過ぎた記録を消す。0 なら消さない
 * @param maxTotalMb 合計がこれを超えたら、古い記録から消す。0 なら消さない
 */
public record StorageConfig(boolean compress, int keepDays, int maxTotalMb) {}
