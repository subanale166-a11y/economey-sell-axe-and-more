package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /sethome /home /delhome /homes (GUI). More home slots can be bought with shards. */
public class HomeManager implements Listener {
    private static final Material[] BEDS = {
            Material.RED_BED, Material.ORANGE_BED, Material.YELLOW_BED, Material.LIME_BED,
            Material.GREEN_BED, Material.CYAN_BED, Material.LIGHT_BLUE_BED, Material.BLUE_BED,
            Material.PURPLE_BED, Material.MAGENTA_BED, Material.PINK_BED
    };

    private final EconomySMP plugin;
    private final File file;
    private final Map<UUID, Map<String, Location>> homes = new HashMap<>();

    public static class HomesHolder implements InventoryHolder {
        final List<Integer> slots = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        int buySlot;
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    public HomeManager(EconomySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "homes.yml");
        load();
    }

    private void load() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("homes");
        if (root == null) return;
        for (String uuid : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(uuid);
            if (s == null) continue;
            Map<String, Location> map = new LinkedHashMap<>();
            for (String name : s.getKeys(false)) {
                try {
                    Location l = s.getLocation(name);
                    if (l != null) map.put(name, l);
                } catch (Exception ignored) {}
            }
            try {
                homes.put(UUID.fromString(uuid), map);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        homes.forEach((id, map) -> map.forEach((name, loc) -> yaml.set("homes." + id + "." + name, loc)));
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save homes.yml: " + e.getMessage());
        }
    }

    public Map<String, Location> of(UUID id) {
        return homes.computeIfAbsent(id, k -> new LinkedHashMap<>());
    }

    public int limit(Player p) {
        return plugin.getConfig().getInt("homes.base-limit", 1) + plugin.data().get(p.getUniqueId()).extraHomes;
    }

    public long price() {
        return plugin.getConfig().getLong("homes.price-shards", 50);
    }

    public int maxExtra() {
        return plugin.getConfig().getInt("homes.max-extra", 9);
    }

    /** Returns false if the player is at their limit (and the home is new). */
    public boolean set(Player p, String name) {
        Map<String, Location> map = of(p.getUniqueId());
        if (!map.containsKey(name) && map.size() >= limit(p)) return false;
        map.put(name, p.getLocation());
        save();
        return true;
    }

    public boolean delete(Player p, String name) {
        boolean removed = of(p.getUniqueId()).remove(name) != null;
        if (removed) save();
        return removed;
    }

    public void buySlot(Player p) {
        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d.extraHomes >= maxExtra()) {
            plugin.msg(p, "&cYou already have the maximum number of home slots.");
            return;
        }
        long cost = price();
        if (d.shards < cost) {
            plugin.msg(p, "&cYou need &d" + cost + " shards&c, you only have &d" + d.shards + "&c.");
            return;
        }
        d.shards -= cost;
        d.extraHomes++;
        plugin.sidebar().update(p);
        plugin.msg(p, "You bought a home slot! You can now set &f" + limit(p) + " &7homes.");
    }

    // ---------- GUI ----------

    public void open(Player p) {
        Map<String, Location> map = of(p.getUniqueId());
        int limit = limit(p);
        PlayerData d = plugin.data().get(p.getUniqueId());
        int total = plugin.getConfig().getInt("homes.base-limit", 1) + maxExtra();
        int rows = Math.max(1, (int) Math.ceil(total / 7.0));
        int size = Math.min(54, (rows + 2) * 9);

        HomesHolder holder = new HomesHolder();
        Inventory inv = Bukkit.createInventory(holder, size,
                Util.color("&8Your Homes &7(" + map.size() + "/" + limit + ")"));
        holder.inv = inv;

        ItemStack filler = Util.icon(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < size; i++) inv.setItem(i, filler);

        holder.names.addAll(map.keySet());
        for (int i = 0; i < total; i++) {
            int slot = 10 + (i / 7) * 9 + (i % 7);
            if (slot >= size - 9) break;
            holder.slots.add(slot);

            ItemStack icon;
            if (i < holder.names.size()) {
                String name = holder.names.get(i);
                Location l = map.get(name);
                String world = l.getWorld() == null ? "?" : l.getWorld().getName();
                icon = Util.icon(BEDS[i % BEDS.length], "&a" + name,
                        "&7World: &f" + world,
                        "&7XYZ: &f" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ(),
                        "",
                        "&eLeft-click: &fteleport",
                        "&cShift-right-click: &fdelete");
            } else if (i < limit) {
                icon = Util.icon(Material.GRAY_BED, "&7Empty slot",
                        "&7Click to set a home", "&7at your current location");
            } else {
                icon = Util.icon(Material.RED_STAINED_GLASS_PANE, "&cLocked slot",
                        "&7Cost: &d" + price() + " shards",
                        i == limit ? "&eClick to unlock" : "&7Unlock the previous slot first");
            }
            inv.setItem(slot, icon);
        }

        holder.buySlot = size - 5;
        inv.setItem(holder.buySlot, Util.icon(Material.EMERALD, "&dBuy extra home slot",
                "&7Cost: &d" + price() + " shards",
                "&7Bought: &f" + d.extraHomes + "&7/" + maxExtra(),
                "&7Your shards: &d" + d.shards));
        p.openInventory(inv);
    }

    private void refresh(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> open(p));
    }

    private String freeName(Player p) {
        Map<String, Location> map = of(p.getUniqueId());
        int n = 1;
        while (map.containsKey("home" + n)) n++;
        return "home" + n;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof HomesHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        Player p = (Player) e.getWhoClicked();
        int slot = e.getSlot();

        if (slot == h.buySlot) {
            buySlot(p);
            refresh(p);
            return;
        }
        int i = h.slots.indexOf(slot);
        if (i < 0) return;
        int limit = limit(p);

        if (i < h.names.size()) {
            String name = h.names.get(i);
            Location l = of(p.getUniqueId()).get(name);
            if (l == null) { refresh(p); return; }
            if (e.getClick() == ClickType.SHIFT_RIGHT) {
                delete(p, name);
                plugin.msg(p, "Deleted home &f" + name + "&7.");
                refresh(p);
            } else {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    p.closeInventory();
                    p.teleport(l);
                    plugin.msg(p, "Teleported to home &f" + name + "&7.");
                });
            }
        } else if (i < limit) {
            String name = freeName(p);
            set(p, name);
            plugin.msg(p, "Home &f" + name + " &7set at your location.");
            refresh(p);
        } else if (i == limit) {
            buySlot(p);
            refresh(p);
        } else {
            plugin.msg(p, "&cUnlock the previous slot first.");
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof HomesHolder) e.setCancelled(true);
    }
}
