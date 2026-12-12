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
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /ah - players list items for sale, others buy them with money. */
public class AuctionManager implements Listener {
    private static final int PER_PAGE = 45;

    private final EconomySMP plugin;
    private final File file;
    private final Map<Integer, Listing> listings = new LinkedHashMap<>();
    private int nextId = 1;

    private static class Listing {
        int id;
        UUID seller;
        String sellerName;
        double price;
        ItemStack item;
    }

    public static class AhHolder implements InventoryHolder {
        final int page;
        final List<Integer> ids = new ArrayList<>();
        Inventory inv;
        AhHolder(int page) { this.page = page; }
        @Override public Inventory getInventory() { return inv; }
    }

    public AuctionManager(EconomySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "auctions.yml");
        load();
    }

    private void load() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yaml.getConfigurationSection("listings");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            ItemStack item = s.getItemStack("item");
            String seller = s.getString("seller");
            if (item == null || seller == null) continue;
            try {
                Listing l = new Listing();
                l.id = Integer.parseInt(key);
                l.seller = UUID.fromString(seller);
                l.sellerName = s.getString("name", "?");
                l.price = s.getDouble("price");
                l.item = item;
                listings.put(l.id, l);
                nextId = Math.max(nextId, l.id + 1);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Listing l : listings.values()) {
            String path = "listings." + l.id;
            yaml.set(path + ".seller", l.seller.toString());
            yaml.set(path + ".name", l.sellerName);
            yaml.set(path + ".price", l.price);
            yaml.set(path + ".item", l.item);
        }
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save auctions.yml: " + e.getMessage());
        }
    }

    /** /ah sell <price> - lists the item in your hand. */
    public void list(Player p, double price) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            plugin.msg(p, "&cHold the item you want to sell.");
            return;
        }
        int max = plugin.getConfig().getInt("ah.max-listings", 10);
        long mine = listings.values().stream().filter(l -> l.seller.equals(p.getUniqueId())).count();
        if (mine >= max) {
            plugin.msg(p, "&cYou can only have &f" + max + " &cactive listings.");
            return;
        }
        Listing l = new Listing();
        l.id = nextId++;
        l.seller = p.getUniqueId();
        l.sellerName = p.getName();
        l.price = price;
        l.item = hand.clone();
        listings.put(l.id, l);
        p.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        save();
        plugin.msg(p, "Listed for &a$" + Util.money(price) + "&7. Open &f/ah &7to see it.");
    }

    public void open(Player p, int page) {
        List<Listing> all = new ArrayList<>(listings.values());
        Collections.reverse(all); // newest first
        int pages = Math.max(1, (int) Math.ceil(all.size() / (double) PER_PAGE));
        page = Math.max(0, Math.min(page, pages - 1));

        AhHolder holder = new AhHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Util.color("&8Auction House &7(" + (page + 1) + "/" + pages + ")"));
        holder.inv = inv;

        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < all.size(); i++) {
            Listing l = all.get(start + i);
            holder.ids.add(l.id);
            boolean own = l.seller.equals(p.getUniqueId());
            ItemStack shown = l.item.clone();
            Util.withLore(shown, "",
                    "&7Price: &a$" + Util.money(l.price),
                    "&7Seller: &f" + l.sellerName,
                    own ? "&cClick to cancel your listing" : "&eClick to buy");
            inv.setItem(i, shown);
        }

        ItemStack filler = Util.icon(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, filler);
        if (page > 0) inv.setItem(45, Util.icon(Material.ARROW, "&ePrevious page"));
        if (page < pages - 1) inv.setItem(53, Util.icon(Material.ARROW, "&eNext page"));
        PlayerData d = plugin.data().get(p.getUniqueId());
        inv.setItem(49, Util.icon(Material.GOLD_INGOT, "&6Your balance",
                "&a$" + Util.money(d.money), "", "&7Sell: &f/ah sell <price>", "&7(hold the item)"));
        p.openInventory(inv);
    }

    private void reopen(Player p, int page) {
        Bukkit.getScheduler().runTask(plugin, () -> open(p, page));
    }

    private void give(Player p, ItemStack item) {
        p.getInventory().addItem(item).values()
                .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof AhHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        Player p = (Player) e.getWhoClicked();
        int slot = e.getSlot();
        if (slot == 45 && h.page > 0) { reopen(p, h.page - 1); return; }
        if (slot == 53) { reopen(p, h.page + 1); return; }
        if (slot < 0 || slot >= h.ids.size()) return;

        Listing l = listings.get(h.ids.get(slot));
        if (l == null) {
            plugin.msg(p, "&cThat listing is no longer available.");
            reopen(p, h.page);
            return;
        }

        if (l.seller.equals(p.getUniqueId())) {
            listings.remove(l.id);
            save();
            give(p, l.item.clone());
            plugin.msg(p, "Listing cancelled and item returned.");
            reopen(p, h.page);
            return;
        }

        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d.money < l.price) {
            plugin.msg(p, "&cYou need &a$" + Util.money(l.price) + "&c.");
            return;
        }
        d.money -= l.price;
        plugin.data().addMoney(l.seller, l.price);
        listings.remove(l.id);
        save();
        give(p, l.item.clone());
        plugin.sidebar().update(p);

        Player seller = Bukkit.getPlayer(l.seller);
        if (seller != null) {
            plugin.sidebar().update(seller);
            plugin.msg(seller, "&f" + p.getName() + " &7bought your item for &a$" + Util.money(l.price) + "&7.");
        }
        plugin.msg(p, "Bought for &a$" + Util.money(l.price) + "&7.");
        reopen(p, h.page);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof AhHolder) e.setCancelled(true);
    }
}
