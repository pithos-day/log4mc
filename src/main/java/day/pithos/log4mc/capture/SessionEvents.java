package day.pithos.log4mc.capture;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import day.pithos.log4mc.session.Session;
import day.pithos.log4mc.session.SessionTotals;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** セッションの始まりと終わり、累計。 */
final class SessionEvents {
    private static final long TICKS_PER_SECOND = 20;
    private static final List<Statistic> STATISTICS =
            Arrays.stream(Statistic.values()).filter(statistic -> SessionTotals.uses(statistic.name())).toList();

    private final Capture capture;

    SessionEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        // ほかのプラグインが参加時に起こす出来事より先に始める
        capture.listen(PlayerJoinEvent.class, EventPriority.LOWEST, false, event -> begin(event.getPlayer(), false));
        capture.listen(PlayerQuitEvent.class, EventPriority.MONITOR, false, event -> {
            capture.settle();
            end(event.getPlayer(), Describe.lower(event.getReason()));
        });
        int interval = capture.config().totalsIntervalSec();
        if (interval > 0) {
            capture.every(interval * TICKS_PER_SECOND, "totals", () -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    capture.event(player, "totals", body -> body.add("totals", totals(player)));
                }
            });
        }
    }

    void begin(Player player, boolean alreadyOnline) {
        if (capture.sessions().containsKey(player.getUniqueId())) {
            end(player, null);
        }
        SessionTotals totals = new SessionTotals(statistics(player));
        capture.sessions().put(player.getUniqueId(), new Session(player.getUniqueId(), player.getName(), totals));
        Capture.Draft draft = capture.draft(player, "session_start");
        JsonObject body = draft.body();
        if (alreadyOnline) {
            // 参加した時点のことは、もう分からない
            body.add("firstJoin", JsonNull.INSTANCE);
        } else {
            body.addProperty("firstJoin", !player.hasPlayedBefore());
        }
        body.addProperty("alreadyOnline", alreadyOnline);
        body.add("inventory", Describe.inventory(player));
        body.add("effects", Describe.effects(player));
        if (capture.config().recordIp()) {
            InetSocketAddress address = player.getAddress();
            body.addProperty("ip",
                    address == null || address.getAddress() == null ? null : address.getAddress().getHostAddress());
        }
        writeIfEnabled(draft);
    }

    void end(Player player, String reason) {
        capture.closeUnfinished(player);
        Capture.Draft draft = capture.draft(player, "session_end");
        if (draft == null) {
            return;
        }
        draft.body().addProperty("reason", reason);
        draft.body().add("totals", totals(player));
        capture.sessions().remove(player.getUniqueId());
        writeIfEnabled(draft);
    }

    private void writeIfEnabled(Capture.Draft draft) {
        if (capture.config().records(EventKind.SESSION)) {
            capture.writeEssential(draft);
        }
    }

    private JsonObject totals(Player player) {
        return capture.sessions().get(player.getUniqueId()).totals().update(statistics(player));
    }

    private static Map<String, Integer> statistics(Player player) {
        Map<String, Integer> values = new HashMap<>();
        for (Statistic statistic : STATISTICS) {
            values.put(statistic.name(), player.getStatistic(statistic));
        }
        return values;
    }
}
