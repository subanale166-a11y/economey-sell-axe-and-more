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

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** /ranks - buy ranks with shards (rankshop.yml). */
public class RankShop implements Listener {
    private final EconomySMP plugin;
    private final Map<String, Offer> offers = new LinkedHashMap<>();
    private String title = "&8Rank Shop";

    private record Offer(long price, Material icon, List<String> perks) {}

    public static class RankHolder implements InventoryHolder {
        final List<Integer> slots = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    public RankShop(EconomySMP plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        offers.clear();
        File f = Util.resource(plugin, "rankshop.yml", 1);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
        title = yaml.getString("title", "&8Rank Shop");
        ConfigurationSection sec = yaml.getConfigurationSection("ranks");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            if (!plugin.ranks().exists(id)) {
                plugin.getLogger().warning("rankshop.yml lists a rank that is not in ranks.yml: " + id);
                continue;
            }
            Material icon = Material.matchMaterial(s.getString("icon", "EMERALD"));
            offers.put(id.toLowerCase(), new Offer(s.getLong("price"),
                    icon == null ? Material.EMERALD : icon, s.getStringList("perks")));
        }
    }

    public Set<String> ids() { return offers.keySet(); }

    private long priceOf(String rankId) {
        Offer o = offers.get(rankId);
        return o == null ? 0 : o.price();
    }

    /** What this player pays for a rank (the difference if they own a cheaper bought rank). */
    private long costFor(PlayerData d, String target) {
        return Math.max(0, offers.get(target).price() - priceOf(d.rank));
    }

    public void open(Player p) {
        List<String> ids = new ArrayList<>(offers.keySet());
        int rows = Math.max(1, (int) Math.ceil(ids.size() / 7.0));
        int size = Math.min(54, (rows + 2) * 9);

        RankHolder holder = new RankHolder();
        Inventory inv = Bukkit.createInventory(holder, size, Util.color(title));
        holder.inv = inv;
        ItemStack filler = Util.icon(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < size; i++) inv.setItem(i, filler);

        PlayerData d = plugin.data().get(p.getUniqueId());
        int current = plugin.ranks().level(d.rank);

        for (int i = 0; i < ids.size(); i++) {
            int slot = 10 + (i / 7) * 9 + (i % 7);
            if (slot >= size - 9) break;
            String id = ids.get(i);
            Offer o = offers.get(id);
            holder.slots.add(slot);
            holder.ids.add(id);

            List<String> lore = new ArrayList<>();
            lore.add("&7Price: &d" + o.price() + " shards");
            for (String perk : o.perks()) lore.add("&7\u2022 &f" + perk);
            List<String> kits = plugin.kits().kitNamesForRank(id);
            if (!kits.isEmpty()) lore.add("&7Unlocks: &f" + String.join("&7, &f", kits));
            lore.add("");

            int level = plugin.ranks().level(id);
            if (current > level) {
                lore.add("&7You already have a higher rank");
            } else if (current == level) {
                lore.add("&aYou have this rank");
            } else {
                lore.add("&7You pay: &d" + costFor(d, id) + " shards");
                lore.add("&eClick to buy");
            }
            inv.setItem(slot, Util.icon(o.icon(), plugin.ranks().display(id), lore.toArray(new String[0])));
        }

        inv.setItem(size - 5, Util.icon(Material.GOLD_INGOT, "&6Your shards",
                "&d" + d.shards, "&7Current rank: " + plugin.ranks().display(d.rank)));
        p.openInventory(inv);
    }

    public void buy(Player p, String id) {
        id = id.toLowerCase();
        Offer o = offers.get(id);
        if (o == null) {
            plugin.msg(p, "&cThat rank is not for sale. Buyable ranks: &f" + String.join(", ", offers.keySet()));
            return;
        }
        PlayerData d = plugin.data().get(p.getUniqueId());
        if (plugin.ranks().level(d.rank) >= plugin.ranks().level(id)) {
            plugin.msg(p, "&cYou already have this rank or a higher one.");
            return;
        }
        long cost = costFor(d, id);
        if (d.shards < cost) {
            plugin.msg(p, "&cYou need &d" + cost + " shards&c, you only have &d" + d.shards + "&c.");
            return;
        }
        d.shards -= cost;
        d.rank = id;
        plugin.sidebar().update(p);
        plugin.ranks().updateTab(p);
        plugin.msg(p, "You bought " + plugin.ranks().display(id) + " &7for &d" + cost
                + " shards&7! Open &f/kit &7to see your kits.");
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof RankHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        int i = h.slots.indexOf(e.getSlot());
        if (i < 0) return;
        Player p = (Player) e.getWhoClicked();
        buy(p, h.ids.get(i));
        Bukkit.getScheduler().runTask(plugin, () -> open(p));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof RankHolder) e.setCancelled(true);
    }
}
