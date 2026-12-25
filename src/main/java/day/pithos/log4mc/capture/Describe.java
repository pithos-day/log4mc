package day.pithos.log4mc.capture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrowableProjectile;
import org.bukkit.entity.Trident;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.potion.PotionEffect;

/** ゲーム内のものを、別のスレッドに渡せる JSON に写す。 */
final class Describe {
    private static final int NEARBY_RADIUS = 16;
    private static final int NEARBY_LIMIT = 16;
    private static final int POSITION_DIGITS = 3;
    private static final double ROUNDABLE = 1e12;

    private Describe() {}

    /** 1行の文にする。翻訳は、サーバーが持つ英語になる。空なら null。 */
    static String plain(Component message) {
        if (message == null) {
            return null;
        }
        String text = PlainTextComponentSerializer.plainText().serialize(message).replaceAll("\\R", " ");
        return text.isEmpty() ? null : text;
    }

    static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    static double round(double value, int digits) {
        if (Math.abs(value) > ROUNDABLE) {
            // /kill のダメージのように桁違いに大きい値は、丸めると壊れる
            return value;
        }
        double scale = Math.pow(10, digits);
        return Math.round(value * scale) / scale;
    }

    static JsonObject position(Location location) {
        return position(location, POSITION_DIGITS);
    }

    static JsonObject position(Location location, int digits) {
        JsonObject json = new JsonObject();
        json.addProperty("world", location.getWorld().getKey().toString());
        json.addProperty("x", round(location.getX(), digits));
        json.addProperty("y", round(location.getY(), digits));
        json.addProperty("z", round(location.getZ(), digits));
        return json;
    }

    /** 時刻、天気、目の高さの明るさ。昼夜のないディメンションでは、時刻と天気に意味がないので null にする。 */
    static JsonObject environment(Player player) {
        World world = player.getWorld();
        boolean hasDays = !world.isFixedTime();
        Block eye = player.getEyeLocation().getBlock();
        JsonObject light = new JsonObject();
        light.addProperty("sky", eye.getLightFromSky());
        light.addProperty("block", eye.getLightFromBlocks());
        JsonObject json = new JsonObject();
        json.addProperty("time", hasDays ? world.getTime() : null);
        json.addProperty("isDay", hasDays ? world.isDayTime() : null);
        json.addProperty("weather", hasDays ? weather(world) : null);
        json.add("light", light);
        return json;
    }

    private static String weather(World world) {
        if (!world.hasStorm()) {
            return "clear";
        }
        return world.isThundering() ? "thunder" : "rain";
    }

    static JsonObject block(Block block) {
        return block(block.getType(), block.getX(), block.getY(), block.getZ());
    }

    static JsonObject block(Material type, int x, int y, int z) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type.getKey().toString());
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("z", z);
        return json;
    }

    static JsonArray blocks(List<Block> blocks) {
        JsonArray json = new JsonArray();
        blocks.forEach(block -> json.add(block(block)));
        return json;
    }

    static String itemKey(ItemStack item) {
        return item == null || item.isEmpty() ? null : item.getType().getKey().toString();
    }

    static JsonElement item(ItemStack item) {
        String key = itemKey(item);
        return key == null ? JsonNull.INSTANCE : new JsonPrimitive(key);
    }

    static JsonElement stack(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return JsonNull.INSTANCE;
        }
        JsonObject json = new JsonObject();
        json.addProperty("item", itemKey(item));
        json.addProperty("count", item.getAmount());
        return json;
    }

    /** エンチャントも含めた説明。付けられた名前は、書いた人の文章なので含めない。 */
    static JsonElement stackWithEnchants(ItemStack item) {
        JsonElement json = stack(item);
        if (json instanceof JsonObject object) {
            Map<Enchantment, Integer> enchants = item.getItemMeta() instanceof EnchantmentStorageMeta stored
                    ? stored.getStoredEnchants()
                    : item.getEnchantments();
            object.add("enchants", enchants(enchants));
        }
        return json;
    }

    /** 空の枠を除いた一覧。 */
    static JsonArray stacksWithEnchants(List<ItemStack> items) {
        JsonArray json = new JsonArray();
        for (ItemStack item : items) {
            if (item != null && !item.isEmpty()) {
                json.add(stackWithEnchants(item));
            }
        }
        return json;
    }

    /** 持ち物を枠ごとに並べる。防具とオフハンドも含み、空の枠は除く。 */
    static JsonArray inventory(Player player) {
        JsonArray json = new JsonArray();
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (stack(contents[slot]) instanceof JsonObject item) {
                JsonObject entry = new JsonObject();
                entry.addProperty("slot", slot);
                item.asMap().forEach(entry::add);
                json.add(entry);
            }
        }
        return json;
    }

    static JsonObject enchants(Map<Enchantment, Integer> enchants) {
        JsonObject json = new JsonObject();
        enchants.forEach((enchant, level) -> json.addProperty(enchant.getKey().toString(), level));
        return json;
    }

    static JsonArray effects(Player player) {
        JsonArray json = new JsonArray();
        player.getActivePotionEffects().forEach(effect -> json.add(effect(effect)));
        return json;
    }

    /** {@code durationTicks} は残り時間。切れない効果なら null。 */
    static JsonObject effect(PotionEffect effect) {
        JsonObject json = new JsonObject();
        json.addProperty("effect", effect.getType().getKey().toString());
        json.addProperty("level", level(effect));
        json.addProperty("durationTicks", effect.isInfinite() ? null : effect.getDuration());
        return json;
    }

    /** 画面の表示と同じく、1 から数えた強さ。 */
    static int level(PotionEffect effect) {
        return effect.getAmplifier() + 1;
    }

    static JsonElement entity(Entity entity) {
        if (entity == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject json = new JsonObject();
        json.addProperty("type", entityKey(entity));
        if (entity instanceof Player player) {
            json.addProperty("uuid", player.getUniqueId().toString());
            json.addProperty("name", player.getName());
        }
        return json;
    }

    /** 同じ種類の中の、どの1体かまで分かる説明。 */
    static JsonObject individual(Entity entity) {
        JsonObject json = entity(entity).getAsJsonObject();
        json.addProperty("id", entity.getUniqueId().toString());
        addCoordinates(json, entity.getLocation());
        return json;
    }

    private static void addCoordinates(JsonObject json, Location location) {
        json.addProperty("x", round(location.getX(), POSITION_DIGITS));
        json.addProperty("y", round(location.getY(), POSITION_DIGITS));
        json.addProperty("z", round(location.getZ(), POSITION_DIGITS));
    }

    static String entityKey(Entity entity) {
        return entity == null ? null : entity.getType().getKey().toString();
    }

    /** 攻撃に使われた武器。飛び道具は、放ったときの弓などを返す。 */
    static JsonElement weapon(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof AbstractArrow arrow) {
            return launcher(arrow);
        }
        if (direct instanceof LivingEntity attacker && direct.equals(source.getCausingEntity())) {
            EntityEquipment equipment = attacker.getEquipment();
            return equipment == null ? JsonNull.INSTANCE : item(equipment.getItemInMainHand());
        }
        return JsonNull.INSTANCE;
    }

    /** 飛び道具を放った武器。トライデントや雪玉のように投げるものは、それ自体。分からなければ null。 */
    static JsonElement launcher(Projectile projectile) {
        return switch (projectile) {
            case Trident trident -> item(trident.getItemStack());
            case AbstractArrow arrow -> item(arrow.getWeapon());
            case ThrowableProjectile thrown -> item(thrown.getItem());
            default -> JsonNull.INSTANCE;
        };
    }

    /** 周囲の生き物を、{@code hidden} に当てはまるものを除いて、近い順に並べる。 */
    static JsonArray nearby(Player player, Predicate<LivingEntity> hidden) {
        Location center = player.getLocation();
        record Neighbor(LivingEntity entity, Location location, double distanceSquared) {}
        List<Neighbor> neighbors = player.getNearbyEntities(NEARBY_RADIUS, NEARBY_RADIUS, NEARBY_RADIUS).stream()
                .filter(LivingEntity.class::isInstance)
                .map(LivingEntity.class::cast)
                .filter(hidden.negate())
                .map(entity -> {
                    Location location = entity.getLocation();
                    return new Neighbor(entity, location, location.distanceSquared(center));
                })
                .filter(neighbor -> neighbor.distanceSquared() <= NEARBY_RADIUS * NEARBY_RADIUS)
                .sorted(Comparator.comparingDouble(Neighbor::distanceSquared))
                .limit(NEARBY_LIMIT)
                .toList();
        JsonArray json = new JsonArray();
        for (Neighbor neighbor : neighbors) {
            JsonObject entry = entity(neighbor.entity()).getAsJsonObject();
            addCoordinates(entry, neighbor.location());
            entry.addProperty("health", round(neighbor.entity().getHealth(), 2));
            json.add(entry);
        }
        return json;
    }
}
