package com.example.economysmp;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public final class Items {
    private Items() {}

    /** Finds a public static constant by name (works for enums and registry constants). */
    public static <T> T constant(Class<T> type, String name) {
        try {
            Object o = type.getField(name.trim().toUpperCase()).get(null);
            return type.isInstance(o) ? type.cast(o) : null;
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    public static Enchantment find(String name) {
        return constant(Enchantment.class, name);
    }

    public static EntityType entity(String name) {
        return constant(EntityType.class, name);
    }

    /** Reads a list from config: either a YAML list or a "a, b, c" string. */
    public static List<String> list(ConfigurationSection s, String key) {
        if (s.isList(key)) return s.getStringList(key);
        List<String> out = new ArrayList<>();
        for (String part : s.getString(key, "").split(",")) {
            if (!part.isBlank()) out.add(part.trim());
        }
        return out;
    }

    public static ItemStack build(Material m, int amount, List<String> enchants, Logger log) {
        return build(m, amount, enchants, null, log);
    }

    /** Builds an item with enchants ("name:level") and an optional trim ("pattern:material") or potion ("potion:TYPE"). */
    public static ItemStack build(Material m, int amount, List<String> enchants, String trim, Logger log) {
        ItemStack stack = new ItemStack(m, amount);
        for (String s : enchants) {
            String[] parts = s.split(":");
            Enchantment e = find(parts[0]);
            int level = 1;
            if (parts.length > 1) {
                try { level = Integer.parseInt(parts[1].trim()); } catch (NumberFormatException ignored) {}
            }
            if (e == null) {
                log.warning("Unknown enchantment: " + s);
                continue;
            }
            stack.addUnsafeEnchantment(e, level);
        }
        if (trim != null && !trim.isBlank()) {
            if (trim.toLowerCase().startsWith("potion:")) applyPotion(stack, trim.substring(7), log);
            else applyTrim(stack, trim, log);
        }
        return stack;
    }

    private static void applyPotion(ItemStack stack, String name, Logger log) {
        PotionType type = constant(PotionType.class, name);
        if (type == null) {
            log.warning("Unknown potion type: " + name);
            return;
        }
        if (stack.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(type);
            stack.setItemMeta(meta);
        }
    }

    private static void applyTrim(ItemStack stack, String trim, Logger log) {
        String[] p = trim.split(":");
        TrimPattern pattern = p.length > 1 ? constant(TrimPattern.class, p[0]) : null;
        TrimMaterial material = p.length > 1 ? constant(TrimMaterial.class, p[1]) : null;
        if (pattern == null || material == null) {
            log.warning("Unknown armor trim: " + trim + " (use pattern:material)");
            return;
        }
        if (stack.getItemMeta() instanceof ArmorMeta meta) {
            meta.setTrim(new ArmorTrim(material, pattern));
            stack.setItemMeta(meta);
        }
    }

    // ---------- spawners ----------

    public static String typeName(EntityType t) {
        return t == null ? "PIG" : t.getKey().getKey().toUpperCase();
    }

    private static final NamespacedKey SPAWNER_KEY = NamespacedKey.fromString("economysmp:spawner_type");

    /**
     * A spawner item that remembers its mob type. The type is stored as simple item data
     * (not block-entity data), so identical spawners stack up to 64 like in DonutSMP.
     */
    public static ItemStack spawner(String typeName, int amount) {
        ItemStack stack = new ItemStack(Material.SPAWNER, amount);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Util.plain("&6" + Util.pretty(typeName) + " Spawner"));
        List<Component> lore = new ArrayList<>();
        lore.add(Util.plain("&7Mine with Silk Touch."));
        lore.add(Util.plain("&7Right-click a placed spawner to stack."));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(SPAWNER_KEY, PersistentDataType.STRING, typeName.toUpperCase());
        stack.setItemMeta(meta);
        return stack;
    }

    public static String spawnerType(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String t = meta.getPersistentDataContainer().get(SPAWNER_KEY, PersistentDataType.STRING);
            if (t != null) return t;
            // older spawner items (or natural ones) keep their type in block data
            if (meta instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof CreatureSpawner cs) {
                return typeName(cs.getSpawnedType());
            }
        }
        return "PIG";
    }

    // ---------- sell axe ----------

    private static final NamespacedKey SELL_AXE_KEY = NamespacedKey.fromString("economysmp:sell_axe");

    /** The Sell Axe: right-click a container to sell everything inside. */
    public static ItemStack sellAxe(Logger log) {
        ItemStack stack = build(Material.NETHERITE_AXE, 1, List.of("efficiency:5", "unbreaking:3", "mending:1"), log);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Util.plain("&6&lSell Axe"));
        List<Component> lore = new ArrayList<>();
        lore.add(Util.plain("&7Right-click a chest, barrel or shulker box"));
        lore.add(Util.plain("&7to sell everything inside."));
        lore.add(Util.plain("&7Right-click the air to open /sell."));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(SELL_AXE_KEY, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public static boolean isSellAxe(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(SELL_AXE_KEY, PersistentDataType.BYTE);
    }
}
