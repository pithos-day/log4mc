package day.pithos.log4mc.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SessionTotalsTest {
    private static Map<String, Integer> statistics(int base) {
        Map<String, Integer> values = new HashMap<>();
        for (String name : new String[] {
            "PLAY_ONE_MINUTE", "DAMAGE_DEALT", "DAMAGE_TAKEN", "MOB_KILLS", "PLAYER_KILLS", "DEATHS", "WALK_ONE_CM", "WALK_UNDER_WATER_ONE_CM"
        }) {
            values.put(name, base);
        }
        return values;
    }

    @Test
    void 過去の累計があっても0から始まる() {
        JsonObject totals = new SessionTotals(statistics(5_000)).update(statistics(5_000));
        assertEquals(
                "{\"playTicks\":0,\"distanceCm\":{\"walk\":0,\"walk_under_water\":0},\"damageDealt\":0.0,"
                        + "\"damageTaken\":0.0,\"mobKills\":0,\"playerKills\":0,\"deaths\":0}",
                totals.toString());
    }

    @Test
    void 開始からの差を単位を直して返す() {
        SessionTotals session = new SessionTotals(statistics(100));
        session.update(statistics(110));
        Map<String, Integer> now = statistics(125);
        now.put("DAMAGE_TAKEN", 110);
        JsonObject totals = session.update(now);
        assertEquals(25, totals.get("playTicks").getAsInt());
        assertEquals(2.5, totals.get("damageDealt").getAsDouble());
        assertEquals(1.0, totals.get("damageTaken").getAsDouble());
        assertEquals(25, totals.getAsJsonObject("distanceCm").get("walk").getAsInt());
    }

    @Test
    void 減らされた値はその後もnullにする() {
        SessionTotals session = new SessionTotals(statistics(100));
        session.update(statistics(200));
        // 開始時よりは多いが、途中で減っている
        Map<String, Integer> reduced = statistics(200);
        reduced.put("DEATHS", 150);
        reduced.put("WALK_ONE_CM", 0);
        assertTrue(session.update(reduced).get("deaths").isJsonNull());
        JsonObject later = session.update(statistics(300));
        assertTrue(later.get("deaths").isJsonNull());
        assertTrue(later.getAsJsonObject("distanceCm").get("walk").isJsonNull());
        assertEquals(200, later.get("mobKills").getAsInt());
    }

    @Test
    void 使う統計を選ぶ() {
        assertTrue(SessionTotals.uses("HAPPY_GHAST_ONE_CM"));
        assertTrue(SessionTotals.uses("DEATHS"));
        assertFalse(SessionTotals.uses("JUMP"));
    }
}
