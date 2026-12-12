package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * /sell and the Sell Axe. Prices come from config.yml and can be changed in game with
 * /sellprice (those changes are saved in prices.yml and win over config.yml).
 */
public class SellManager implements Listener {
    private final EconomySMP plugin;
    private final File pricesFile;
    private final Map<Material, Double> prices = new EnumMap<>(Material.class);  // from config.yml
    private final Map<Material, Double> custom = new EnumMap<>(Material.class);  // from prices.yml
    private double defaultPrice = 1.0;     // per item for anything not listed (0 = only listed items)
    private Double customDefault = null;   // default price set in game

    /** What a sale did: items sold, money earned, and how many items went to player orders. */
    public record Result(int sold, double total, int toOrders) {}

    public SellManager(EconomySMP plugin) {
        this.plugin = plugin;
        this.pricesFile = new File(plugin.getDataFolder(), "prices.yml");
        reload();
    }

    public void reload() {
        prices.clear();
        custom.clear();
        customDefault = null;
        defaultPrice = plugin.getConfig().getDouble("sell.default-price", 1.0);

        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("sell.prices");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                Material m = Material.matchMaterial(key);
                if (m == null) {
                    plugin.getLogger().warning("Unknown material in sell.prices: " + key);
                    continue;
                }
                prices.put(m, sec.getDouble(key));
            }
        }

        YamlConfiguration y = YamlConfiguration.loadConfiguration(pricesFile);
        if (y.contains("default-price")) customDefault = y.getDouble("default-price");
        ConfigurationSection cs = y.getConfigurationSection("prices");
        if (cs != null) {
            for (String key : cs.getKeys(false)) {
                Material m = Material.matchMaterial(key);
                if (m != null) custom.put(m, cs.getDouble(key));
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (customDefault != null) y.set("default-price", customDefault);
        custom.forEach((m, p) -> y.set("prices." + m.name(), p));
        try {
            y.save(pricesFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save prices.yml: " + e.getMessage());
        }
    }

    /** Normal sell price per item, or null if the item can't be sold normally (price 0 = not sellable). */
    public Double priceFor(Material m) {
        Double price = custom.get(m);
        if (price == null) price = prices.get(m);
        if (price == null) {
            double d = defaultPrice();
            if (d > 0) price = d;
        }
        return price != null && price > 0 ? price : null;
    }

    // ----- price editing (used by /sellprice) -----

    public double defaultPrice() {
        return customDefault != null ? customDefault : defaultPrice;
    }

    public boolean isCustom(Material m) { return custom.containsKey(m); }

    public Map<Material, Double> customPrices() { return new LinkedHashMap<>(custom); }

    public void setPrice(Material m, double price) {
        custom.put(m, price);
        save();
    }

    /** Removes a price set in game; the config.yml price (or the default) applies again. */
    public boolean removePrice(Material m) {
        boolean removed = custom.remove(m) != null;
        if (removed) save();
        return removed;
    }

    public void setDefault(double price) {
        customDefault = price;
        save();
    }

    // ----- selling -----

    private boolean holdsItems(ItemStack it) {
        return it.getItemMeta() instanceof BlockStateMeta meta
                && meta.getBlockState() instanceof ShulkerBox box
                && !box.getInventory().isEmpty();
    }

    /**
     * Sells everything sellable in an inventory: removes it, pays the player, and leaves
     * anything that can't be sold. Player orders are filled first (if they pay at least the
     * normal price). Filled shulker boxes and Sell Axes are never sold.
     */
    public Result sellInventory(Player p, Inventory inv) {
        Map<Material, Integer> plain = new EnumMap<>(Material.class);
        double total = 0;
        int sold = 0;
        int toOrders = 0;

        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir()) continue;
            if (Items.isSellAxe(it) || holdsItems(it)) continue;
            if (it.hasItemMeta()) {
                // enchanted / named / damaged items: normal price only, never orders
                Double price = priceFor(it.getType());
                if (price != null) {
                    total += price * it.getAmount();
                    sold += it.getAmount();
                    inv.setItem(i, null);
                }
            } else {
                plain.merge(it.getType(), it.getAmount(), Integer::sum);
            }
        }

        for (Map.Entry<Material, Integer> en : plain.entrySet()) {
            Material m = en.getKey();
            int qty = en.getValue();
            Double normal = priceFor(m);

            // sell to player orders first (only if they pay at least the normal price)
            OrderManager.FillResult r = plugin.orders().fillOrders(p, m, qty, normal == null ? 0 : normal);
            total += r.paid();
            sold += r.quantity();
            toOrders += r.quantity();
            int removeQty = r.quantity();

            int left = qty - r.quantity();
            if (left > 0 && normal != null) {
                total += normal * left;
                sold += left;
                removeQty += left;
            }
            removePlain(inv, m, removeQty);
        }

        if (sold > 0) {
            plugin.data().get(p.getUniqueId()).money += total;
            plugin.sidebar().update(p);
        }
        return new Result(sold, total, toOrders);
    }

    private void removePlain(Inventory inv, Material m, int qty) {
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length && qty > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType() != m || s.hasItemMeta()) continue;
            int r = Math.min(qty, s.getAmount());
            if (r == s.getAmount()) {
                inv.setItem(i, null);
            } else {
                s.setAmount(s.getAmount() - r);
                inv.setItem(i, s);
            }
            qty -= r;
        }
    }

    // ----- the /sell menu -----

    public static class SellHolder implements InventoryHolder {
        private Inventory inv;
        @Override public Inventory getInventory() { return inv; }
        void set(Inventory i) { this.inv = i; }
    }

    public void open(Player p) {
        SellHolder holder = new SellHolder();
        Inventory inv = Bukkit.createInventory(holder, 54,
                Util.color(plugin.getConfig().getString("sell.title", "&8Sell Items")));
        holder.set(inv);
        p.openInventory(inv);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof SellHolder)) return;
        Player p = (Player) e.getPlayer();

        Result r = sellInventory(p, e.getInventory());

        // anything that wasn't sold goes back to the player
        for (ItemStack it : e.getInventory().getContents()) {
            if (it == null || it.getType().isAir()) continue;
            p.getInventory().addItem(it).values()
                    .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
        e.getInventory().clear();

        if (r.sold() > 0) {
            String extra = r.toOrders() > 0 ? " &7(&f" + r.toOrders() + " &7went to player orders)" : "";
            plugin.msg(p, "Sold &f" + r.sold() + " &7items for &a$" + Util.money(r.total()) + "&7." + extra);
        } else {
            plugin.msg(p, "Nothing was sold.");
        }
    }
}
