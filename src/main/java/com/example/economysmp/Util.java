package com.example.economysmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class Util {
    private Util() {}

    public static Component color(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
    }

    /** Colored text without Minecraft's default italic (for item names/lore). */
    public static Component plain(String s) {
        return color(s).decoration(TextDecoration.ITALIC, false);
    }

    public static ItemStack icon(Material m, String name, String... lore) {
        ItemStack stack = new ItemStack(m);
        ItemMeta meta = stack.getItemMeta();
        if (name != null) meta.displayName(plain(name));
        if (lore.length > 0) {
            List<Component> lines = new ArrayList<>();
            for (String l : lore) lines.add(plain(l));
            meta.lore(lines);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /**
     * Returns a config file from the plugin folder, creating it from the jar if missing.
     * If the file's "file-version" is older than the jar's, the old copy is renamed to
     * name.old and a fresh one is created.
     */
    public static File resource(EconomySMP plugin, String name, int version) {
        File f = new File(plugin.getDataFolder(), name);
        if (!f.exists()) {
            plugin.saveResource(name, false);
            return f;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        if (y.getInt("file-version", 0) < version) {
            File old = new File(plugin.getDataFolder(), name + ".old");
            if (old.exists()) old.delete();
            f.renameTo(old);
            plugin.saveResource(name, false);
            plugin.getLogger().info(name + " was updated. Your old copy was saved as " + name + ".old");
        }
        return f;
    }

    /** ZOMBIFIED_PIGLIN -> Zombified Piglin */
    public static String pretty(String name) {
        StringBuilder sb = new StringBuilder();
        for (String part : name.toLowerCase().split("_")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    /** Appends lore lines to an item (keeps existing lore). */
    public static ItemStack withLore(ItemStack stack, String... lines) {
        ItemMeta meta = stack.getItemMeta();
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        for (String l : lines) lore.add(plain(l));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    /** 1500 -> 1.5K, 2000000 -> 2.0M */
    public static String money(double v) {
        String[] suffix = {"", "K", "M", "B", "T", "Q"};
        int i = 0;
        double n = v;
        while (n >= 1000 && i < suffix.length - 1) {
            n /= 1000;
            i++;
        }
        if (i == 0) return String.format("%.2f", n);
        return String.format("%.1f%s", n, suffix[i]);
    }

    public static String time(long seconds) {
        long d = seconds / 86400;
        long h = (seconds % 86400) / 3600;
        long m = (seconds % 3600) / 60;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m";
        return seconds + "s";
    }

    /** Parses 100, 1.5k, 2m, 3b. Returns -1 if invalid. */
    public static double parseAmount(String in) {
        try {
            String s = in.toLowerCase().trim();
            double mult = 1;
            if (s.endsWith("k")) { mult = 1_000; s = s.substring(0, s.length() - 1); }
            else if (s.endsWith("m")) { mult = 1_000_000; s = s.substring(0, s.length() - 1); }
            else if (s.endsWith("b")) { mult = 1_000_000_000; s = s.substring(0, s.length() - 1); }
            double v = Double.parseDouble(s) * mult;
            if (Double.isNaN(v) || Double.isInfinite(v) || v < 0) return -1;
            return v;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
