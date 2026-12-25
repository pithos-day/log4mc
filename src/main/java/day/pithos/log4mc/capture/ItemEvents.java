package day.pithos.log4mc.capture;

import com.google.gson.JsonObject;
import day.pithos.log4mc.config.EventKind;
import io.papermc.paper.event.inventory.ItemCraftedEvent;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.inventory.ItemStack;

/** アイテムの作成、付与、消費、移動。 */
final class ItemEvents {
    private record CraftKey(UUID player, String item, String via) {}

    private static final class Crafting {
        private final Capture.Draft draft;
        /** 統計で加算された数。Q で捨てたときは、何個できても 1 しか増えない。 */
        private int counted;
        /** 完成品として取り出された数。まとめて作ったときは、イベントが届かない。 */
        private int taken;

        Crafting(Capture.Draft draft) {
            this.draft = draft;
        }
    }

    private final Capture capture;
    /** 1回のクリックで何度も加算されるので、反映されるまで足し合わせる。 */
    private final Map<CraftKey, Crafting> pending = new HashMap<>();

    ItemEvents(Capture capture) {
        this.capture = capture;
    }

    void register() {
        capture.on(EventKind.CRAFT, PlayerStatisticIncrementEvent.class, event -> {
            if (event.getStatistic() == Statistic.CRAFT_ITEM && event.getMaterial() != null) {
                int count = event.getNewValue() - event.getPreviousValue();
                craft(event.getPlayer(), event.getMaterial(), crafting -> crafting.counted += count);
            }
        });
        capture.on(EventKind.CRAFT, ItemCraftedEvent.class, event -> taken(event.getPlayer(), event.getCraftedItem()));
        capture.on(EventKind.CRAFT, PlayerPurchaseEvent.class,
                event -> taken(event.getPlayer(), event.getTrade().getResult()));
        capture.on(EventKind.ENCHANT, EnchantItemEvent.class, this::enchant);
        capture.on(EventKind.CONSUME, PlayerItemConsumeEvent.class, event ->
                capture.event(event.getPlayer(), "consume", body -> body.add("item", Describe.item(event.getItem()))));
        capture.on(EventKind.ITEM_PICKUP, EntityPickupItemEvent.class, event -> {
            if (event.getEntity() instanceof Player player) {
                itemMoved(player, "item_pickup", event.getItem().getItemStack());
            }
        });
        capture.on(EventKind.ITEM_DROP, PlayerDropItemEvent.class, event ->
                itemMoved(event.getPlayer(), "item_drop", event.getItemDrop().getItemStack()));
        capture.on(EventKind.INVENTORY_CHANGE, PlayerInventorySlotChangeEvent.class, this::inventoryChange);
    }

    private void itemMoved(Player player, String type, ItemStack item) {
        capture.event(player, type, body -> {
            body.add("item", Describe.item(item));
            body.addProperty("count", item.getAmount());
        });
    }

    private void taken(Player player, ItemStack result) {
        if (!result.isEmpty()) {
            craft(player, result.getType(), crafting -> crafting.taken += result.getAmount());
        }
    }

    private void craft(Player player, Material material, Consumer<Crafting> count) {
        InventoryType type = player.getOpenInventory().getTopInventory().getType();
        if (material.isAir() || Workstation.of(type) != null) {
            // InventoryEvents が、材料の減り方から記録する
            return;
        }
        String item = material.getKey().toString();
        String via = via(type);
        CraftKey key = new CraftKey(player.getUniqueId(), item, via);
        Crafting current = pending.get(key);
        if (current == null) {
            Capture.Draft draft = capture.draft(player, "craft");
            if (draft == null) {
                return;
            }
            current = new Crafting(draft);
            pending.put(key, current);
            capture.defer("craft", () -> finish(key));
        }
        count.accept(current);
    }

    private void finish(CraftKey key) {
        Crafting crafting = pending.remove(key);
        int count = Math.max(crafting.counted, crafting.taken);
        if (count > 0) {
            JsonObject body = crafting.draft.body();
            body.addProperty("item", key.item());
            body.addProperty("count", count);
            body.add("via", Describe.text(key.via()));
            capture.write(crafting.draft);
        }
    }

    private static String via(InventoryType type) {
        return switch (type) {
            case CRAFTING -> "inventory";
            case WORKBENCH -> "crafting_table";
            case FURNACE, BLAST_FURNACE, SMOKER, MERCHANT -> Describe.lower(type);
            default -> null;
        };
    }

    private void enchant(EnchantItemEvent event) {
        capture.event(event.getEnchanter(), "enchant", body -> {
            Map<Enchantment, Integer> enchants = event.getEnchantsToAdd();
            body.add("item", Describe.item(event.getItem()));
            body.add("enchants", Describe.enchants(enchants));
            body.addProperty("requiredLevel", event.getExpLevelCost());
            // 上から n 番目の候補を選ぶと、n レベルを消費する
            body.addProperty("cost", event.whichButton() + 1);
        });
    }

    private void inventoryChange(PlayerInventorySlotChangeEvent event) {
        ItemStack from = event.getOldItemStack();
        ItemStack to = event.getNewItemStack();
        if (from.getType() == to.getType() && from.getAmount() == to.getAmount()) {
            // 道具を使うたびに耐久値が変わる
            return;
        }
        capture.event(event.getPlayer(), "inventory_change", body -> {
            body.addProperty("slot", event.getSlot());
            body.add("from", Describe.stack(from));
            body.add("to", Describe.stack(to));
        });
    }
}
