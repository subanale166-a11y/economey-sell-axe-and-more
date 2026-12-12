package com.example.economysmp;

import org.bukkit.Bukkit;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /orders - players post buy orders (money held in escrow); sellers fill them. */
public class OrderManager implements Listener {
    private static final int PER_PAGE = 45;

    private final EconomySMP plugin;
    private final File file;
    private final Map<Integer, Order> orders = new LinkedHashMap<>();
    private int nextId = 1;

    private static class Order {
        int id;
        UUID owner;
        String ownerName;
        Material material;
        int amount;   // total wanted
        int filled;   // delivered by sellers
        int claimed;  // picked up by the buyer
        double price; // per item
    }

    public record FillResult(int quantity, double paid) {}

    public static class OrderHolder implements InventoryHolder {
        final int page;
        final List<Integer> ids = new ArrayList<>();
        Inventory inv;
        OrderHolder(int page) { this.page = page; }
        @Override public Inventory getInventory() { return inv; }
    }

    public OrderManager(EconomySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "orders.yml");
        load();
    }

    private void load() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yaml.getConfigurationSection("orders");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            Material m = Material.matchMaterial(s.getString("material", ""));
            if (m == null) continue;
            try {
                Order o = new Order();
                o.id = Integer.parseInt(key);
                o.owner = UUID.fromString(s.getString("owner", ""));
                o.ownerName = s.getString("name", "?");
                o.material = m;
                o.amount = s.getInt("amount");
                o.filled = s.getInt("filled");
                o.claimed = s.getInt("claimed");
                o.price = s.getDouble("price");
                orders.put(o.id, o);
                nextId = Math.max(nextId, o.id + 1);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Order o : orders.values()) {
            String path = "orders." + o.id;
            yaml.set(path + ".owner", o.owner.toString());
            yaml.set(path + ".name", o.ownerName);
            yaml.set(path + ".material", o.material.name());
            yaml.set(path + ".amount", o.amount);
            yaml.set(path + ".filled", o.filled);
            yaml.set(path + ".claimed", o.claimed);
            yaml.set(path + ".price", o.price);
        }
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save orders.yml: " + e.getMessage());
        }
    }

    private static String nice(Material m) {
        return m.name().toLowerCase().replace('_', ' ');
    }

    // ---------- creating ----------

    public void create(Player p, Material m, int amount, double price) {
        if (!m.isItem() || m.isAir()) { plugin.msg(p, "&cThat is not an item you can order."); return; }
        if (amount < 1) { plugin.msg(p, "&cAmount must be at least 1."); return; }
        if (price <= 0) { plugin.msg(p, "&cPrice must be above 0."); return; }
        int max = plugin.getConfig().getInt("orders.max-orders", 5);
        long mine = orders.values().stream().filter(o -> o.owner.equals(p.getUniqueId())).count();
        if (mine >= max) { plugin.msg(p, "&cYou can only have &f" + max + " &cactive orders."); return; }

        double total = amount * price;
        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d.money < total) {
            plugin.msg(p, "&cThat order costs &a$" + Util.money(total) + "&c, you have &a$" + Util.money(d.money) + "&c.");
            return;
        }
        d.money -= total;

        Order o = new Order();
        o.id = nextId++;
        o.owner = p.getUniqueId();
        o.ownerName = p.getName();
        o.material = m;
        o.amount = amount;
        o.price = price;
        orders.put(o.id, o);
        save();
        plugin.sidebar().update(p);
        plugin.msg(p, "Order placed: &f" + amount + "x " + nice(m) + " &7at &a$" + Util.money(price)
                + " &7each (&a$" + Util.money(total) + " &7held). Open &f/orders &7to collect items.");
    }

    // ---------- used by /sell ----------

    /**
     * Fills open orders for this material, best price first. Never pays less than minPrice.
     * The caller credits the returned amount to the seller.
     */
    public FillResult fillOrders(Player seller, Material m, int qty, double minPrice) {
        List<Order> open = new ArrayList<>();
        for (Order o : orders.values()) {
            if (o.material == m && o.filled < o.amount
                    && !o.owner.equals(seller.getUniqueId()) && o.price >= minPrice) {
                open.add(o);
            }
        }
        open.sort(Comparator.comparingDouble((Order o) -> o.price).reversed());

        int left = qty;
        int filledQty = 0;
        double paid = 0;
        for (Order o : open) {
            if (left <= 0) break;
            int take = Math.min(left, o.amount - o.filled);
            o.filled += take;
            left -= take;
            filledQty += take;
            paid += take * o.price;
            notifyOwner(o, seller.getName(), take);
        }
        if (filledQty > 0) save();
        return new FillResult(filledQty, paid);
    }

    private void notifyOwner(Order o, String sellerName, int amount) {
        Player owner = Bukkit.getPlayer(o.owner);
        if (owner != null) {
            plugin.msg(owner, "&f" + sellerName + " &7delivered &f" + amount + "x " + nice(o.material)
                    + " &7to your order. Collect it in &f/orders&7.");
        }
    }

    // ---------- GUI ----------

    public void open(Player p, int page) {
        List<Order> visible = new ArrayList<>();
        for (Order o : orders.values()) {
            boolean open = o.filled < o.amount;
            boolean ready = o.owner.equals(p.getUniqueId()) && o.filled > o.claimed;
            if (open || ready) visible.add(o);
        }
        visible.sort(Comparator.comparingDouble((Order o) -> o.price).reversed());

        int pages = Math.max(1, (int) Math.ceil(visible.size() / (double) PER_PAGE));
        page = Math.max(0, Math.min(page, pages - 1));

        OrderHolder holder = new OrderHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Util.color("&8Orders &7(" + (page + 1) + "/" + pages + ")"));
        holder.inv = inv;

        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < visible.size(); i++) {
            Order o = visible.get(start + i);
            holder.ids.add(o.id);
            boolean own = o.owner.equals(p.getUniqueId());
            int remaining = o.amount - o.filled;
            int ready = o.filled - o.claimed;
            ItemStack shown = Util.icon(o.material, null,
                    "&7Needs: &f" + remaining + "&7 of " + o.amount,
                    "&7Pays: &a$" + Util.money(o.price) + " &7each",
                    "&7Buyer: &f" + o.ownerName,
                    "",
                    own ? "&eLeft-click: &fcollect " + ready + " delivered" : "&eClick: &fsell this item from your inventory",
                    own ? "&cShift-right-click: &fcancel and refund" : "");
            shown.setAmount(Math.max(1, Math.min(o.material.getMaxStackSize(), remaining)));
            inv.setItem(i, shown);
        }

        ItemStack filler = Util.icon(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, filler);
        if (page > 0) inv.setItem(45, Util.icon(Material.ARROW, "&ePrevious page"));
        if (page < pages - 1) inv.setItem(53, Util.icon(Material.ARROW, "&eNext page"));
        inv.setItem(49, Util.icon(Material.WRITABLE_BOOK, "&6Create an order",
                "&7/orders create <item> <amount> <price each>",
                "&7Example: &f/orders create diamond 64 150"));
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
        if (!(e.getView().getTopInventory().getHolder() instanceof OrderHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        Player p = (Player) e.getWhoClicked();
        int slot = e.getSlot();
        if (slot == 45 && h.page > 0) { reopen(p, h.page - 1); return; }
        if (slot == 53) { reopen(p, h.page + 1); return; }
        if (slot < 0 || slot >= h.ids.size()) return;

        Order o = orders.get(h.ids.get(slot));
        if (o == null) {
            plugin.msg(p, "&cThat order is gone.");
            reopen(p, h.page);
            return;
        }
        if (o.owner.equals(p.getUniqueId())) {
            if (e.getClick() == ClickType.SHIFT_RIGHT) cancel(p, o);
            else claim(p, o);
        } else {
            sellTo(p, o);
        }
        reopen(p, h.page);
    }

    private void claim(Player p, Order o) {
        int ready = o.filled - o.claimed;
        if (ready <= 0) {
            plugin.msg(p, "&cNothing has been delivered to this order yet.");
            return;
        }
        give(p, new ItemStack(o.material, ready));
        o.claimed += ready;
        if (o.filled >= o.amount && o.claimed >= o.filled) orders.remove(o.id);
        save();
        plugin.msg(p, "Collected &f" + ready + "x " + nice(o.material) + "&7.");
    }

    private void cancel(Player p, Order o) {
        int ready = o.filled - o.claimed;
        double refund = (o.amount - o.filled) * o.price;
        plugin.data().get(p.getUniqueId()).money += refund;
        if (ready > 0) give(p, new ItemStack(o.material, ready));
        orders.remove(o.id);
        save();
        plugin.sidebar().update(p);
        plugin.msg(p, "Order cancelled. Refunded &a$" + Util.money(refund) + "&7.");
    }

    private void sellTo(Player p, Order o) {
        int remaining = o.amount - o.filled;
        if (remaining <= 0) return;

        ItemStack[] contents = p.getInventory().getStorageContents();
        int have = 0;
        for (ItemStack s : contents) {
            if (s != null && s.getType() == o.material && !s.hasItemMeta()) have += s.getAmount();
        }
        int take = Math.min(have, remaining);
        if (take <= 0) {
            plugin.msg(p, "&cYou have no plain &f" + nice(o.material) + " &cto sell.");
            return;
        }

        int need = take;
        for (int i = 0; i < contents.length && need > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType() != o.material || s.hasItemMeta()) continue;
            int r = Math.min(need, s.getAmount());
            if (r == s.getAmount()) contents[i] = null;
            else s.setAmount(s.getAmount() - r);
            need -= r;
        }
        p.getInventory().setStorageContents(contents);

        double pay = take * o.price;
        plugin.data().get(p.getUniqueId()).money += pay;
        o.filled += take;
        save();
        plugin.sidebar().update(p);
        notifyOwner(o, p.getName(), take);
        plugin.msg(p, "Sold &f" + take + "x " + nice(o.material) + " &7to &f" + o.ownerName
                + " &7for &a$" + Util.money(pay) + "&7.");
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof OrderHolder) e.setCancelled(true);
    }
}
