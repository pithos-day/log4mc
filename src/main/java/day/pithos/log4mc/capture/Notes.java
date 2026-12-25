package day.pithos.log4mc.capture;

import com.google.gson.JsonNull;
import day.pithos.log4mc.config.EventKind;
import day.pithos.log4mc.session.Session;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Bot を動かすプログラムなどが、コマンドで書き込む目印と行動。 */
final class Notes {
    private final Capture capture;

    Notes(Capture capture) {
        this.capture = capture;
    }

    void register() {
        // 終わっていない行動にも、長さを残す
        capture.beforeSessionEnd(player -> {
            Session session = capture.sessions().get(player.getUniqueId());
            if (session != null && session.activity() != null) {
                switchActivity(player, session, null);
            }
        });
    }

    /** @throws IllegalArgumentException 書き込めない理由。メッセージは、そのまま返答にできる */
    void write(Note note) {
        Player player = Bukkit.getPlayerExact(note.player());
        Session session = player == null ? null : capture.sessions().get(player.getUniqueId());
        if (session == null) {
            throw new IllegalArgumentException("参加していないプレイヤーです: " + note.player());
        }
        switch (note) {
            case Note.Mark mark -> {
                require(EventKind.MARK);
                capture.event(player, "mark", body -> {
                    body.addProperty("label", mark.label());
                    body.add("data", mark.data() == null ? JsonNull.INSTANCE : mark.data());
                });
            }
            case Note.Activity activity -> {
                require(EventKind.ACTIVITY);
                switchActivity(player, session, activity.name());
            }
        }
    }

    private void require(EventKind kind) {
        if (!capture.config().records(kind)) {
            throw new IllegalArgumentException("設定の events." + kind.key() + " が false のため、記録しません");
        }
    }

    private void switchActivity(Player player, Session session, String name) {
        Session.Activity from = session.activity();
        int now = Bukkit.getCurrentTick();
        capture.event(player, "activity", body -> {
            body.addProperty("from", from == null ? null : from.name());
            body.addProperty("to", name);
            body.addProperty("ticks", from == null ? null : now - from.startTick());
        });
        session.setActivity(name == null ? null : new Session.Activity(name, now));
    }
}
