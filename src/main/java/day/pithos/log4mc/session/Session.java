package day.pithos.log4mc.session;

import com.google.gson.JsonObject;
import java.util.UUID;

/** 1人のプレイヤーの、参加から退出まで。 */
public final class Session {
    /** 外から知らされた、今している行動。 */
    public record Activity(String name, int startTick) {}

    private final String id = Ids.random();
    private final JsonObject player = new JsonObject();
    private final SessionTotals totals;
    private Object lastTrack;
    private Activity activity;

    public Session(UUID uuid, String name, SessionTotals totals) {
        this.totals = totals;
        player.addProperty("uuid", uuid.toString());
        player.addProperty("name", name);
    }

    public String id() {
        return id;
    }

    /** 行に付ける {@code player}。複数の行で使い回すので、変更してはならない。 */
    public JsonObject player() {
        return player;
    }

    public SessionTotals totals() {
        return totals;
    }

    /** 知らされていなければ null。 */
    public Activity activity() {
        return activity;
    }

    public void setActivity(Activity activity) {
        this.activity = activity;
    }

    /**
     * 前に書いた動きと違えば、覚え直す。
     *
     * @return 違っていたか
     */
    public boolean updateTrackIfChanged(Object track) {
        if (track.equals(lastTrack)) {
            return false;
        }
        lastTrack = track;
        return true;
    }

    /** 動きの記録を途切れさせる。次の動きは、前に書いたものと同じでも書く。 */
    public void forgetTrack() {
        lastTrack = null;
    }
}
