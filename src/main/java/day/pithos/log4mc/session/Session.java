package day.pithos.log4mc.session;

import com.google.gson.JsonObject;
import java.util.UUID;

/** 1人のプレイヤーの、参加から退出まで。 */
public final class Session {
    private final String id = Ids.random();
    private final UUID uuid;
    private final JsonObject player = new JsonObject();
    private final SessionTotals totals;
    private Object lastTrack;

    public Session(UUID uuid, String name, SessionTotals totals) {
        this.uuid = uuid;
        this.totals = totals;
        player.addProperty("uuid", uuid.toString());
        player.addProperty("name", name);
    }

    public String id() {
        return id;
    }

    public UUID uuid() {
        return uuid;
    }

    /** 行に付ける {@code player}。複数の行で使い回すので、変更してはならない。 */
    public JsonObject player() {
        return player;
    }

    public SessionTotals totals() {
        return totals;
    }

    /** 前に書いた動きと違うか。違えば覚え直す。 */
    public boolean moved(Object track) {
        if (track.equals(lastTrack)) {
            return false;
        }
        lastTrack = track;
        return true;
    }
}
