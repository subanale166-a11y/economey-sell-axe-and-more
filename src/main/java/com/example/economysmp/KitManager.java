package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** /kit - a menu of kits (each shown as a shulker box). Kits are defined in kits.yml. */
public class KitManager implements Listener {
    private final EconomySMP plugin;
    private final Map<String, Kit> kits = new LinkedHashMap<>();
    private String title = "&8Kits";

    private record KitItem(String slot, Material material, int amount, List<String> enchants, String extra) {}

    private static class Kit {
        String id;
        String name;
        Material icon;
        String rank;
        long cooldown;
        final List<KitItem> items = new ArrayList<>();
    }

    public static class KitsHolder implements InventoryHolder {
        final List<Integer> slots = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    public static class PreviewHolder implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    public KitManager(EconomySMP plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        kits.clear();
        File f = Util.resource(plugin, "kits.yml", 1);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
        title = yaml.getString("title", "&8Kits");
        ConfigurationSection sec = yaml.getConfigurationSection("kits");
        if (sec == null) return;

        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            Kit k = new Kit();
            k.id = id.toLowerCase();
            k.name = s.getString("name", id);
            Material icon = Material.matchMaterial(s.getString("icon", "SHULKER_BOX"));
            k.icon = icon == null ? Material.SHULKER_BOX : icon;
            k.rank = s.getString("rank", "default").toLowerCase();
            k.cooldown = s.getLong("cooldown", 3600);
            for (String line : s.getStringList("items")) {
                KitItem item = parse(line, id);
                if (item != null) k.items.add(item);
            }
            kits.put(k.id, k);
        }
    }

    private KitItem parse(String line, String kit) {
        String[] p = line.split("\\|", -1);
        if (p.length < 2) return null;
        Material m = Material.matchMaterial(p[1].trim());
        if (m == null) {
            plugin.getLogger().warning("Unknown material in kit " + kit + ": " + p[1]);
            return null;
        }
        int amount = 1;
        if (p.length > 2) {
            try { amount = Math.max(1, Integer.parseInt(p[2].trim())); } catch (NumberFormatException ignored) {}
        }
        List<String> enchants = new ArrayList<>();
        if (p.length > 3) {
            for (String part : p[3].split(",")) {
                if (!part.isBlank()) enchants.add(part.trim());
            }
        }
        String extra = p.length > 4 ? p[4].trim() : "";
        return new KitItem(p[0].trim(), m, amount, enchants, extra);
    }

    public Set<String> ids() { return kits.keySet(); }

    /** Display names of the kits that need exactly this rank. */
    public List<String> kitNamesForRank(String rankId) {
        List<String> out = new ArrayList<>();
        for (Kit k : kits.values()) {
            if (k.rank.equals(rankId)) out.add(k.name);
        }
        return out;
    }

    private ItemStack build(KitItem ki) {
        return Items.build(ki.material(), ki.amount(), ki.enchants(), ki.extra(), plugin.getLogger());
    }

    private boolean allowed(Player p, Kit k) {
        if (p.hasPermission("economysmp.admin")) return true;
        PlayerData d = plugin.data().get(p.getUniqueId());
        return plugin.ranks().level(d.rank) >= plugin.ranks().level(k.rank);
    }

    private long secondsLeft(Player p, Kit k) {
        PlayerData d = plugin.data().get(p.getUniqueId());
        Long last = d.kitTimes.get(k.id);
        if (last == null) return 0;
        long left = last + k.cooldown * 1000L - System.currentTimeMillis();
        return left <= 0 ? 0 : left / 1000 + 1;
    }

    private int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    // ---------- menu ----------

    public void open(Player p) {
        List<Kit> list = new ArrayList<>(kits.values());
        int rows = Math.max(1, (int) Math.ceil(list.size() / 7.0));
        int size = Math.min(54, (rows + 2) * 9);

        KitsHolder holder = new KitsHolder();
        Inventory inv = Bukkit.createInventory(holder, size, Util.color(title));
        holder.inv = inv;
        ItemStack filler = Util.icon(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < size; i++) inv.setItem(i, filler);

        for (int i = 0; i < list.size(); i++) {
            int slot = 10 + (i / 7) * 9 + (i % 7);
            if (slot >= size - 9) break;
            Kit k = list.get(i);
            holder.slots.add(slot);
            holder.ids.add(k.id);

            String status;
            if (!allowed(p, k)) status = "&cRequires " + plugin.ranks().display(k.rank);
            else if (secondsLeft(p, k) > 0) status = "&cReady in &f" + Util.time(secondsLeft(p, k));
            else status = "&aAvailable";

            inv.setItem(slot, Util.icon(k.icon, k.name,
                    "&7Rank: " + plugin.ranks().display(k.rank),
                    "&7Cooldown: &f" + Util.time(k.cooldown),
                    "",
                    status,
                    "",
                    "&eLeft-click: &fclaim",
                    "&eRight-click: &fpreview",
                    "&8Tip: empty your inventory first"));
        }
        p.openInventory(inv);
    }

    private void preview(Player p, Kit k) {
        PreviewHolder holder = new PreviewHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, Util.color("&8Preview: " + k.name));
        holder.inv = inv;

        // layout mirrors your inventory: armor row on top, then the 3 inventory rows, then the hotbar
        ItemStack filler = Util.icon(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 9; i++) inv.setItem(i, filler);
        for (int i = 45; i < 54; i++) inv.setItem(i, filler);

        List<ItemStack> loose = new ArrayList<>();
        for (KitItem ki : k.items) {
            ItemStack stack = build(ki);
            int slot = switch (ki.slot().toLowerCase()) {
                case "head" -> 0;
                case "chest" -> 1;
                case "legs" -> 2;
                case "feet" -> 3;
                case "offhand" -> 4;
                default -> {
                    int n = parseInt(ki.slot());
                    yield n >= 0 && n < 9 ? 36 + n : (n >= 9 && n < 36 ? n : -1);
                }
            };
            if (slot >= 0) inv.setItem(slot, stack);
            else loose.add(stack);
        }
        for (ItemStack stack : loose) {
            for (int s = 9; s < 45; s++) {
                ItemStack cur = inv.getItem(s);
                if (cur == null || cur.getType().isAir()) { inv.setItem(s, stack); break; }
            }
        }
        inv.setItem(49, Util.icon(Material.ARROW, "&cBack"));
        p.openInventory(inv);
    }

    // ---------- claiming ----------

    public void claimByName(Player p, String name) {
        Kit k = kits.get(name.toLowerCase());
        if (k == null) {
            plugin.msg(p, "&cUnknown kit. Kits: &f" + String.join(", ", kits.keySet()));
            return;
        }
        claim(p, k);
    }

    private void claim(Player p, Kit k) {
        boolean admin = p.hasPermission("economysmp.admin");
        if (!allowed(p, k)) {
            plugin.msg(p, "&cThat kit needs the " + plugin.ranks().display(k.rank) + " &crank.");
            return;
        }
        long left = secondsLeft(p, k);
        if (left > 0 && !admin) {
            plugin.msg(p, "&cThat kit is ready in &f" + Util.time(left) + "&c.");
            return;
        }
        plugin.data().get(p.getUniqueId()).kitTimes.put(k.id, System.currentTimeMillis());
        for (KitItem ki : k.items) place(p, ki.slot(), build(ki));
        plugin.msg(p, "You claimed the " + k.name + " &7kit!");
    }

    /** Puts an item in its slot; if that slot is taken, it goes to the first free slot (or drops). */
    private void place(Player p, String slot, ItemStack stack) {
        PlayerInventory inv = p.getInventory();
        switch (slot.toLowerCase()) {
            case "head" -> { if (inv.getHelmet() == null) { inv.setHelmet(stack); return; } }
            case "chest" -> { if (inv.getChestplate() == null) { inv.setChestplate(stack); return; } }
            case "legs" -> { if (inv.getLeggings() == null) { inv.setLeggings(stack); return; } }
            case "feet" -> { if (inv.getBoots() == null) { inv.setBoots(stack); return; } }
            case "offhand" -> {
                if (inv.getItemInOffHand().getType().isAir()) { inv.setItemInOffHand(stack); return; }
            }
            default -> {
                int n = parseInt(slot);
                if (n >= 0 && n < 36) {
                    ItemStack cur = inv.getItem(n);
                    if (cur == null || cur.getType().isAir()) { inv.setItem(n, stack); return; }
                }
            }
        }
        inv.addItem(stack).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
    }

    // ---------- clicks ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder top = e.getView().getTopInventory().getHolder();

        if (top instanceof PreviewHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() == e.getView().getTopInventory() && e.getSlot() == 49) {
                Player p = (Player) e.getWhoClicked();
                Bukkit.getScheduler().runTask(plugin, () -> open(p));
            }
            return;
        }
        if (!(top instanceof KitsHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        int i = h.slots.indexOf(e.getSlot());
        if (i < 0) return;
        Kit k = kits.get(h.ids.get(i));
        if (k == null) return;
        Player p = (Player) e.getWhoClicked();

        if (e.isRightClick()) {
            Bukkit.getScheduler().runTask(plugin, () -> preview(p, k));
        } else {
            claim(p, k);
            Bukkit.getScheduler().runTask(plugin, () -> open(p));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder top = e.getView().getTopInventory().getHolder();
        if (top instanceof KitsHolder || top instanceof PreviewHolder) e.setCancelled(true);
    }
}
