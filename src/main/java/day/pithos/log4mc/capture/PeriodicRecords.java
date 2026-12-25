package day.pithos.log4mc.capture;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import day.pithos.log4mc.config.SampleField;
import day.pithos.log4mc.output.RecordFile;
import day.pithos.log4mc.session.Session;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** 一定の間隔で調べる、状態と動き。 */
final class PeriodicRecords {
    private static final long TICKS_PER_SECOND = 20;
    /** 動きは間隔が短いので、これだけ書き込みがたまるまでは飛ばさない。 */
    private static final int TRACK_BACKLOG = 1_000;

    private record Track(
            String world, double x, double y, double z, double yaw, double pitch,
            String input, List<String> state, String held, String vehicle, double health, int food) {}

    private final Capture capture;

    PeriodicRecords(Capture capture) {
        this.capture = capture;
    }

    void register() {
        int sampleInterval = capture.config().sampleIntervalSec();
        if (sampleInterval > 0) {
            capture.every(sampleInterval * TICKS_PER_SECOND, "sample", this::samples);
        }
        int trackInterval = capture.config().trackIntervalTicks();
        if (trackInterval > 0) {
            capture.every(trackInterval, "track", this::tracks);
        }
    }

    private void samples() {
        Collection<? extends Player> players = Bukkit.getOnlinePlayers();
        if (players.isEmpty() || capture.writer().skipIfBusy(RecordFile.SAMPLES, 0)) {
            return;
        }
        for (Player player : players) {
            Capture.Draft draft = capture.draftWithoutPosition(player, "sample");
            if (draft != null) {
                addFields(draft.body(), player);
                capture.write(RecordFile.SAMPLES, draft);
            }
        }
    }

    private void addFields(JsonObject body, Player player) {
        for (SampleField field : capture.config().sampleFields()) {
            switch (field) {
                case POSITION -> {
                    Location location = player.getLocation();
                    JsonObject position = Describe.position(location);
                    position.addProperty("yaw", Describe.round(location.getYaw(), 1));
                    position.addProperty("pitch", Describe.round(location.getPitch(), 1));
                    body.add("pos", position);
                }
                case HEALTH -> {
                    AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
                    body.addProperty("health", Describe.round(player.getHealth(), 2));
                    body.addProperty("maxHealth", maxHealth == null ? null : maxHealth.getValue());
                }
                case FOOD -> {
                    body.addProperty("food", player.getFoodLevel());
                    body.addProperty("saturation", Describe.round(player.getSaturation(), 2));
                }
                case XP -> {
                    body.addProperty("xpLevel", player.getLevel());
                    body.addProperty("xpProgress", Describe.round(player.getExp(), 3));
                }
                case ENVIRONMENT -> body.add("environment", Describe.environment(player));
                case INVENTORY -> body.add("inventory", inventory(player));
            }
        }
    }

    private static JsonArray inventory(Player player) {
        JsonArray json = new JsonArray();
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (Describe.stack(contents[slot]) instanceof JsonObject stack) {
                JsonObject entry = new JsonObject();
                entry.addProperty("slot", slot);
                stack.asMap().forEach(entry::add);
                json.add(entry);
            }
        }
        return json;
    }

    private void tracks() {
        Collection<? extends Player> players = Bukkit.getOnlinePlayers();
        if (players.isEmpty() || capture.writer().skipIfBusy(RecordFile.TRACKS, TRACK_BACKLOG)) {
            return;
        }
        for (Player player : players) {
            Session session = capture.sessions().get(player.getUniqueId());
            if (session == null) {
                continue;
            }
            if (capture.isHidden(player)) {
                session.forgetTrack();
                continue;
            }
            Track track = track(player);
            if (session.updateTrackIfChanged(track)) {
                capture.writer().write(
                        RecordFile.TRACKS, Instant.now(), Bukkit.getCurrentTick(), "track", toJson(session, track));
            }
        }
    }

    private static Track track(Player player) {
        Location location = player.getLocation();
        return new Track(
                location.getWorld().getKey().toString(),
                Describe.round(location.getX(), 2),
                Describe.round(location.getY(), 2),
                Describe.round(location.getZ(), 2),
                Describe.round(location.getYaw(), 1),
                Describe.round(location.getPitch(), 1),
                input(player.getCurrentInput()),
                state(player),
                Describe.itemKey(player.getInventory().getItemInMainHand()),
                Describe.entityKey(player.getVehicle()),
                Describe.round(player.getHealth(), 2),
                player.getFoodLevel());
    }

    private static String input(Input input) {
        StringBuilder keys = new StringBuilder();
        append(keys, input.isForward(), 'W');
        append(keys, input.isLeft(), 'A');
        append(keys, input.isBackward(), 'S');
        append(keys, input.isRight(), 'D');
        append(keys, input.isJump(), 'J');
        append(keys, input.isSneak(), 'N');
        append(keys, input.isSprint(), 'R');
        return keys.toString();
    }

    private static void append(StringBuilder keys, boolean pressed, char key) {
        if (pressed) {
            keys.append(key);
        }
    }

    private static List<String> state(Player player) {
        List<String> state = new ArrayList<>();
        add(state, player.isSneaking(), "sneaking");
        add(state, player.isSprinting(), "sprinting");
        add(state, player.isSwimming(), "swimming");
        add(state, player.isGliding(), "gliding");
        add(state, player.isSleeping(), "sleeping");
        // Player の isOnGround はクライアントの申告で、非推奨になっている
        add(state, ((Entity) player).isOnGround(), "on_ground");
        return state;
    }

    private static void add(List<String> state, boolean applies, String name) {
        if (applies) {
            state.add(name);
        }
    }

    private static JsonObject toJson(Session session, Track track) {
        JsonObject position = new JsonObject();
        position.addProperty("world", track.world());
        position.addProperty("x", track.x());
        position.addProperty("y", track.y());
        position.addProperty("z", track.z());
        position.addProperty("yaw", track.yaw());
        position.addProperty("pitch", track.pitch());
        JsonArray state = new JsonArray();
        track.state().forEach(state::add);
        JsonObject body = new JsonObject();
        body.addProperty("session", session.id());
        body.add("pos", position);
        body.addProperty("input", track.input());
        body.add("state", state);
        body.addProperty("held", track.held());
        body.addProperty("vehicle", track.vehicle());
        body.addProperty("health", track.health());
        body.addProperty("food", track.food());
        return body;
    }
}
