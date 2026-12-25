package day.pithos.log4mc.capture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.view.AnvilView;

/** 入れ物の出し入れと、イベントや統計からは完了や個数が分からない作業台。 */
final class InventoryEvents {
    private static final Set<InventoryType> CONTAINERS = EnumSet.of(
            InventoryType.CHEST, InventoryType.ENDER_CHEST, InventoryType.BARREL, InventoryType.SHULKER_BOX,
            InventoryType.DISPENSER, InventoryType.DROPPER, InventoryType.HOPPER, InventoryType.CRAFTER,
            InventoryType.FURNACE, InventoryType.BLAST_FURNACE, InventoryType.SMOKER, InventoryType.BREWING);

    private final Capture capture;

    InventoryEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        // 作成の記録も settle で区切るので、入れ物や作業台を記録しない設定でも受け取る
        capture.listen(InventoryClickEvent.class, EventPriority.MONITOR, true, event -> {
            capture.settle();
            if (event.getWhoClicked() instanceof Player player) {
                watchContainer(player, event.getView());
                watchWorkstation(player, event.getView(), event.getRawSlot(), event.getCurrentItem());
            }
        });
        capture.listen(InventoryDragEvent.class, EventPriority.MONITOR, true, event -> {
            capture.settle();
            if (event.getWhoClicked() instanceof Player player) {
                watchContainer(player, event.getView());
            }
        });
        capture.listen(InventoryCloseEvent.class, EventPriority.MONITOR, false, event -> {
            capture.settle();
            if (event.getPlayer() instanceof Player player) {
                containerEvent(player, "container_close", event.getInventory());
            }
        });
        capture.on(EventKind.CONTAINER, InventoryOpenEvent.class, event -> {
            if (event.getPlayer() instanceof Player player) {
                containerEvent(player, "container_open", event.getInventory());
            }
        });
    }

    private boolean recordsContainer(Inventory inventory) {
        return capture.config().records(EventKind.CONTAINER) && CONTAINERS.contains(inventory.getType());
    }

    private void containerEvent(Player player, String type, Inventory inventory) {
        if (recordsContainer(inventory)) {
            capture.event(player, type, body -> addContainer(body, inventory));
        }
    }

    private static void addContainer(JsonObject body, Inventory inventory) {
        body.addProperty("container", Describe.lower(inventory.getType()));
        JsonElement block = JsonNull.INSTANCE;
        JsonElement entity = JsonNull.INSTANCE;
        if (inventory.getHolder(false) instanceof Entity holder) {
            entity = Describe.entity(holder);
        } else {
            Location location = inventory.getLocation();
            if (location != null) {
                block = Describe.block(location.getBlock());
            }
        }
        body.add("block", block);
        body.add("entity", entity);
    }

    /** クリックの前後で入れ物の中身を比べる。 */
    private void watchContainer(Player player, InventoryView view) {
        Inventory container = view.getTopInventory();
        if (!recordsContainer(container)) {
            return;
        }
        Capture.Draft draft = capture.draft(player, "container_change");
        if (draft == null) {
            return;
        }
        Map<String, Integer> before = count(container);
        capture.defer("container_change", () -> {
            Map<String, Integer> delta = count(container);
            before.forEach((item, count) -> delta.merge(item, -count, Integer::sum));
            JsonArray changes = new JsonArray();
            delta.forEach((item, count) -> {
                if (count != 0) {
                    JsonObject change = new JsonObject();
                    change.addProperty("item", item);
                    change.addProperty("delta", count);
                    changes.add(change);
                }
            });
            if (!changes.isEmpty()) {
                addContainer(draft.body(), container);
                draft.body().add("changes", changes);
                capture.write(draft);
            }
        });
    }

    private static Map<String, Integer> count(Inventory inventory) {
        Map<String, Integer> counts = new TreeMap<>();
        for (ItemStack item : inventory.getContents()) {
            if (item != null && !item.isEmpty()) {
                counts.merge(Describe.itemKey(item), item.getAmount(), Integer::sum);
            }
        }
        return counts;
    }

    /** 完成品の枠のクリックで材料が減ったら、作業が完了したとみなす。 */
    private void watchWorkstation(Player player, InventoryView view, int rawSlot, ItemStack clicked) {
        Inventory top = view.getTopInventory();
        Workstation station = Workstation.of(top.getType());
        if (station == null || rawSlot != station.resultSlot() || !capture.config().records(station.kind())
                || clicked == null || clicked.isEmpty()) {
            return;
        }
        Capture.Draft draft = capture.draft(player, station.kind().key());
        if (draft == null) {
            return;
        }
        JsonObject body = draft.body();
        ItemStack result = clicked.clone();
        int[] before = amounts(top, station.resultSlot());
        boolean isCraft = station.kind() == EventKind.CRAFT;
        if (!isCraft) {
            addInputsAndResult(body, view, before, result);
        }
        capture.defer(station.kind().key(), () -> {
            int used = maxDecrease(before, amounts(top, station.resultSlot()));
            if (used == 0) {
                return;
            }
            if (isCraft) {
                // 1回に使う材料はどれも1個ずつなので、減った数が作った回数になる（機織り機の型紙は減らない）
                body.add("item", Describe.item(result));
                body.addProperty("count", used * result.getAmount());
                body.addProperty("via", station.via());
            }
            capture.write(draft);
        });
    }

    private static void addInputsAndResult(JsonObject body, InventoryView view, int[] amounts, ItemStack result) {
        JsonArray inputs = new JsonArray();
        for (int slot = 0; slot < amounts.length; slot++) {
            if (amounts[slot] > 0) {
                inputs.add(Describe.stackWithEnchants(view.getTopInventory().getItem(slot)));
            }
        }
        body.add("inputs", inputs);
        body.add("result", Describe.stackWithEnchants(result));
        if (view instanceof AnvilView anvil) {
            body.addProperty("cost", anvil.getRepairCost());
        }
    }

    /** 最も多く減った枠の、減った数。どの枠も減っていなければ 0。 */
    private static int maxDecrease(int[] before, int[] after) {
        int max = 0;
        for (int slot = 0; slot < before.length; slot++) {
            max = Math.max(max, before[slot] - after[slot]);
        }
        return max;
    }

    private static int[] amounts(Inventory inventory, int slots) {
        int[] amounts = new int[slots];
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = inventory.getItem(slot);
            amounts[slot] = item == null ? 0 : item.getAmount();
        }
        return amounts;
    }
}
