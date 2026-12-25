package day.pithos.log4mc.capture;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventPriority;

/** サーバーの負荷。 */
final class LoadEvents {
    private static final int TICKS_PER_SECOND = 20;

    private final Capture capture;
    private LoadMeter meter;

    LoadEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        int interval = capture.config().loadIntervalSec();
        if (interval > 0) {
            capture.listen(ServerTickEndEvent.class, EventPriority.MONITOR, false,
                    event -> measure(event.getTickDuration(), interval * TICKS_PER_SECOND));
        }
    }

    private void measure(double durationMs, int ticks) {
        int players = Bukkit.getOnlinePlayers().size();
        if (players == 0) {
            // 誰もいないとサーバーが tick を止めることがあるので、またいで測らない
            meter = null;
            return;
        }
        if (meter == null) {
            meter = new LoadMeter(ticks, System.nanoTime());
            return;
        }
        meter.add(durationMs);
        if (meter.isFull()) {
            LoadMeter full = meter;
            long now = System.nanoTime();
            meter = new LoadMeter(ticks, now);
            capture.serverEvent("server_load", body -> {
                full.describe(body, now);
                body.addProperty("players", players);
            });
        }
    }
}
