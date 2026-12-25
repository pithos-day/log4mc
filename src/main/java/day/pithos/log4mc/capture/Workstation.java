package day.pithos.log4mc.capture;

import day.pithos.log4mc.config.EventKind;
import org.bukkit.event.inventory.InventoryType;

/**
 * クリックの前後の材料を比べて、完了を判定する作業台。
 *
 * <p>石切台と鍛冶台は {@code CRAFT_ITEM} の統計を使うが、まとめて作ると加算されないため、統計には頼らない。
 *
 * @param resultSlot 完成品の枠。これより前は、すべて材料の枠
 * @param via        {@code craft} に書く場所。{@code craft} でなければ null
 */
record Workstation(EventKind kind, int resultSlot, String via) {
    static Workstation of(InventoryType type) {
        if (type.name().startsWith("SMITHING")) {
            return new Workstation(EventKind.CRAFT, 3, "smithing");
        }
        return switch (type) {
            case ANVIL -> new Workstation(EventKind.ANVIL, 2, null);
            case GRINDSTONE -> new Workstation(EventKind.GRINDSTONE, 2, null);
            case STONECUTTER -> new Workstation(EventKind.CRAFT, 1, "stonecutter");
            case LOOM -> new Workstation(EventKind.CRAFT, 3, "loom");
            case CARTOGRAPHY -> new Workstation(EventKind.CRAFT, 2, "cartography");
            default -> null;
        };
    }
}
