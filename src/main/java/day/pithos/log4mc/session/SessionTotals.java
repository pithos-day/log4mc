package day.pithos.log4mc.session;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * サーバーの統計から、セッションの開始からの累計を求める。
 *
 * <p>統計は {@code org.bukkit.Statistic} の名前と値で受け取る。
 */
public final class SessionTotals {
    private static final String DISTANCE_SUFFIX = "_ONE_CM";
    /** ダメージの統計は、体力の 10 倍の値で数えられている。 */
    private static final double DAMAGE_SCALE = 10.0;

    private final Map<String, Integer> start;
    private Map<String, Integer> last;
    /** 途中で値を減らされ、累計が分からなくなった統計。 */
    private final Set<String> broken = new HashSet<>();

    public SessionTotals(Map<String, Integer> start) {
        this.start = new TreeMap<>(start);
        this.last = this.start;
    }

    /** 記録に使う統計か。 */
    public static boolean uses(String statistic) {
        return statistic.endsWith(DISTANCE_SUFFIX)
                || switch (statistic) {
                    case "PLAY_ONE_MINUTE", "DAMAGE_DEALT", "DAMAGE_TAKEN", "MOB_KILLS", "PLAYER_KILLS", "DEATHS" -> true;
                    default -> false;
                };
    }

    public JsonObject update(Map<String, Integer> now) {
        for (Map.Entry<String, Integer> entry : last.entrySet()) {
            Integer value = now.get(entry.getKey());
            if (value == null || value < entry.getValue()) {
                broken.add(entry.getKey());
            }
        }
        last = new TreeMap<>(now);

        JsonObject distance = new JsonObject();
        for (String statistic : start.keySet()) {
            if (statistic.endsWith(DISTANCE_SUFFIX)) {
                String means = statistic.substring(0, statistic.length() - DISTANCE_SUFFIX.length());
                add(distance, means.toLowerCase(Locale.ROOT), statistic);
            }
        }
        JsonObject totals = new JsonObject();
        // 名前は「1分」だが、実際は tick で数えられている
        add(totals, "playTicks", "PLAY_ONE_MINUTE");
        totals.add("distanceCm", distance);
        addDamage(totals, "damageDealt", "DAMAGE_DEALT");
        addDamage(totals, "damageTaken", "DAMAGE_TAKEN");
        add(totals, "mobKills", "MOB_KILLS");
        add(totals, "playerKills", "PLAYER_KILLS");
        add(totals, "deaths", "DEATHS");
        return totals;
    }

    private Integer difference(String statistic) {
        Integer from = start.get(statistic);
        Integer to = last.get(statistic);
        return from == null || to == null || broken.contains(statistic) ? null : to - from;
    }

    private void add(JsonObject target, String key, String statistic) {
        Integer value = difference(statistic);
        target.add(key, value == null ? JsonNull.INSTANCE : new JsonPrimitive(value));
    }

    private void addDamage(JsonObject target, String key, String statistic) {
        Integer value = difference(statistic);
        target.add(key, value == null ? JsonNull.INSTANCE : new JsonPrimitive(value / DAMAGE_SCALE));
    }
}
