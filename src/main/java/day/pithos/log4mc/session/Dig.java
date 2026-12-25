package day.pithos.log4mc.session;

/**
 * 1個のブロックを掘っている間の、始まりと見込み。
 *
 * @param neededTicks 掘り終えるまでにかかる長さの見込み。いつまでも掘り終わらないなら {@link Integer#MAX_VALUE}
 */
public record Dig(int startTick, int neededTicks) {
    /** @param speed 1 tick で進む割合。1 で掘り終わる */
    public static Dig start(int tick, float speed) {
        return new Dig(tick, speed > 0 ? (int) Math.ceil(1 / speed) : Integer.MAX_VALUE);
    }

    public int elapsed(int tick) {
        return tick - startTick;
    }

    /** 壊れなかったときに、掘っていた長さ。掘り終わるはずの時を過ぎた分は、掘っていないので除く。 */
    public int wasted(int tick) {
        return Math.min(elapsed(tick), neededTicks);
    }

    /** まだ壊れていなくても、この tick 数だけ待てば壊れる見込み。もう過ぎていれば 0。 */
    public int remaining(int tick) {
        return Math.max(neededTicks - elapsed(tick), 0);
    }
}
