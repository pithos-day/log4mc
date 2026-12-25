package day.pithos.log4mc.capture;

import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import day.pithos.log4mc.config.RecorderConfig;
import day.pithos.log4mc.output.RecordFile;
import day.pithos.log4mc.output.RecordWriter;
import day.pithos.log4mc.output.RecorderLog;
import day.pithos.log4mc.session.Session;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * ゲーム内の出来事を写し取り、書き込みに渡す。チャットの受け取りのほかは、すべてメインスレッドで動く。
 *
 * <p>ここで起きた例外は、ゲームの処理に漏らさず、失った行として数える。
 */
public final class Capture {
    /** 起きた時点で写した行。残りの項目は、後から足してから書いてもよい。 */
    record Draft(Instant at, int tick, String type, JsonObject body) {}

    /** スペクテイターを記録しないときも書く。記録が途切れた区間と、観戦中の操作ではない出来事が分かるようにする。 */
    private static final Set<String> KEPT_FOR_SPECTATORS =
            Set.of("session_start", "session_end", "gamemode_change", "death", "chat", "mark", "activity");

    private final Plugin plugin;
    private final RecorderConfig config;
    private final RecordWriter writer;
    private final RecorderLog log;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Listener listener = new Listener() {};
    /** チャットは別のスレッドで届く。 */
    private final Set<String> loggedFailures = ConcurrentHashMap.newKeySet();
    private final List<Runnable> deferred = new ArrayList<>();
    private final List<Consumer<Player>> sessionClosers = new ArrayList<>();
    private boolean settleScheduled;
    private final SessionEvents sessionEvents;
    private final Notes notes;

    public Capture(Plugin plugin, RecorderConfig config, RecordWriter writer, RecorderLog log) {
        this.plugin = plugin;
        this.config = config;
        this.writer = writer;
        this.log = log;
        this.sessionEvents = new SessionEvents(this);
        this.notes = new Notes(this);
    }

    public void start() {
        sessionEvents.register();
        new CombatEvents(this).register();
        new TargetEvents(this).register();
        new EffectEvents(this).register();
        new MiningEvents(this).register();
        new WorldEvents(this).register();
        new DestructionEvents(this).register();
        new ItemEvents(this).register();
        new InventoryEvents(this).register();
        new PeriodicRecords(this).register();
        new LoadEvents(this).register();
        // ほかの処理が最後に書く行にも行動を付けるため、行動を終わらせるのは最後にする
        notes.register();
        // 読み込み直されたときは、既に参加しているプレイヤーがいる
        Bukkit.getOnlinePlayers().forEach(player -> guard("session_start", () -> sessionEvents.begin(player, true)));
    }

    public void stop(String reason) {
        settle();
        for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
            guard("session_end", () -> sessionEvents.end(player, reason));
        }
    }

    /**
     * コマンドで渡された内容を書く。
     *
     * @throws IllegalArgumentException 書き込めない理由。メッセージは、そのまま返答にできる
     */
    public void note(String[] args) {
        notes.write(Note.parse(args));
    }

    RecorderConfig config() {
        return config;
    }

    RecordWriter writer() {
        return writer;
    }

    Map<UUID, Session> sessions() {
        return sessions;
    }

    /** 設定で有効なときだけ、実際に起きた出来事を受け取る。 */
    <E extends Event> void on(EventKind kind, Class<E> type, Consumer<E> handler) {
        if (config.records(kind)) {
            listen(type, EventPriority.MONITOR, true, handler);
        }
    }

    <E extends Event> void listen(
            Class<E> type, EventPriority priority, boolean ignoreCancelled, Consumer<E> handler) {
        Bukkit.getPluginManager().registerEvent(type, listener, priority, (_, event) -> {
            // 親の種類と登録先を共有するイベントは、別の種類も届く
            if (type.isInstance(event)) {
                guard(type.getSimpleName(), () -> handler.accept(type.cast(event)));
            }
        }, plugin, ignoreCancelled);
    }

    void every(long ticks, String name, Runnable action) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> guard(name, action), ticks, ticks);
    }

    void later(long ticks, String name, Runnable action) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(name, action), ticks);
    }

    /** 続いている途中のことを、{@code session_end} より先に書くための処理を登録する。 */
    void beforeSessionEnd(Consumer<Player> closer) {
        sessionClosers.add(closer);
    }

    void closeUnfinished(Player player) {
        sessionClosers.forEach(closer -> guard("session_end", () -> closer.accept(player)));
    }

    void onMainThread(String name, Runnable action) {
        Bukkit.getScheduler().runTask(plugin, () -> guard(name, action));
    }

    void guard(String name, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError e) {
            writer.lost(RecordFile.EVENTS, name + " を記録できません: " + e);
            if (loggedFailures.add(name)) {
                log.warn(name + " を記録できません（同じ警告は繰り返しません）: " + e);
            }
        }
    }

    /**
     * 今の操作が反映された後で実行する。
     *
     * <p>クリックなどのイベントは、反映される前に届く。ホッパーなどが動く前の、次の区切りで結果を調べる。
     */
    void defer(String name, Runnable action) {
        deferred.add(() -> guard(name, action));
        if (!settleScheduled) {
            settleScheduled = true;
            Bukkit.getScheduler().runTask(plugin, this::settle);
        }
    }

    /** 後回しにした処理を、次の操作の影響を受ける前に済ませる。 */
    void settle() {
        settleScheduled = false;
        if (deferred.isEmpty()) {
            return;
        }
        List<Runnable> actions = List.copyOf(deferred);
        deferred.clear();
        actions.forEach(Runnable::run);
    }

    /** 設定により記録しないスペクテイターか。 */
    boolean isHidden(Player player) {
        return !config.recordSpectators() && player.getGameMode() == GameMode.SPECTATOR;
    }

    /** プレイヤーに共通の項目だけを写した行を作る。セッションの外か、記録しないスペクテイターなら null。 */
    Draft draft(Player player, String type) {
        Draft draft = draftWithoutPosition(player, type);
        if (draft != null) {
            draft.body().add("pos", Describe.position(player.getLocation()));
        }
        return draft;
    }

    /** 位置を別の形で書くか、書かない行のために、{@code pos} を除いて作る。 */
    Draft draftWithoutPosition(Player player, String type) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null || (isHidden(player) && !KEPT_FOR_SPECTATORS.contains(type))) {
            return null;
        }
        JsonObject body = new JsonObject();
        body.add("player", session.player());
        body.addProperty("session", session.id());
        body.addProperty("gamemode", Describe.lower(player.getGameMode()));
        if (session.activity() != null) {
            body.addProperty("activity", session.activity().name());
        }
        return new Draft(Instant.now(), Bukkit.getCurrentTick(), type, body);
    }

    void write(Draft draft) {
        write(RecordFile.EVENTS, draft);
    }

    void write(RecordFile file, Draft draft) {
        writer.write(file, draft.at(), draft.tick(), draft.type(), draft.body());
    }

    /** ほかの行が意味を持つために欠かせない出来事を書く。 */
    void writeEssential(Draft draft) {
        writer.writeEssential(RecordFile.EVENTS, draft.at(), draft.tick(), draft.type(), draft.body());
    }

    /** その場で全部の項目が分かる出来事を書く。 */
    void event(Player player, String type, Consumer<JsonObject> details) {
        Draft draft = draft(player, type);
        if (draft != null) {
            details.accept(draft.body());
            write(draft);
        }
    }

    /** プレイヤーの行動ではない出来事を書く。共通の項目は {@code pos} だけになる。 */
    void worldEvent(Location location, String type, Consumer<JsonObject> details) {
        serverEvent(type, body -> {
            body.add("pos", Describe.position(location));
            details.accept(body);
        });
    }

    /** 場所もないサーバー全体のことを書く。共通の項目は付かない。 */
    void serverEvent(String type, Consumer<JsonObject> details) {
        JsonObject body = new JsonObject();
        details.accept(body);
        write(new Draft(Instant.now(), Bukkit.getCurrentTick(), type, body));
    }
}
