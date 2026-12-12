package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A menu paid for with shards. Used for /shardshop and /spawnershop (one file each).
 * Crates: left-click spins a roulette, right-click previews every reward and its chance.
 */
public class ShardShop implements Listener {
    private final EconomySMP plugin;
    private final String fileName;
    private final int version;
    private final String defaultTitle;
    private final Map<Integer, Entry> entries = new HashMap<>();
    private String title;
    private int size = 54;

    private record Entry(Material material, long cost, List<String> enchants, String name,
                         List<String> rewards, String spawner, String action, String opens) {}

    private record Reward(int weight, String what, int amount, List<String> enchants) {}

    public static class ShopHolder implements InventoryHolder {
        final ShardShop owner;
        Inventory inv;
        ShopHolder(ShardShop owner) { this.owner = owner; }
        @Override public Inventory getInventory() { return inv; }
    }

    public static class PreviewHolder implements InventoryHolder {
        final ShardShop owner;
        Inventory inv;
        PreviewHolder(ShardShop owner) { this.owner = owner; }
        @Override public Inventory getInventory() { return inv; }
    }

    public static class RouletteHolder implements InventoryHolder {
        final ShardShop owner;
        Inventory inv;
        RouletteHolder(ShardShop owner) { this.owner = owner; }
        @Override public Inventory getInventory() { return inv; }
    }

    public ShardShop(EconomySMP plugin, String fileName, int version, String defaultTitle) {
        this.plugin = plugin;
        this.fileName = fileName;
        this.version = version;
        this.defaultTitle = defaultTitle;
        reload();
    }

    public void reload() {
        entries.clear();
        File file = Util.resource(plugin, fileName, version);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        title = yaml.getString("title", defaultTitle);
        size = Math.max(9, Math.min(54, (yaml.getInt("size", 54) / 9) * 9));

        ConfigurationSection sec = yaml.getConfigurationSection("items");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;

            String spawner = s.getString("spawner");
            String action = s.getString("action");
            Material m = spawner != null ? Material.SPAWNER
                    : "sellaxe".equals(action) ? Material.NETHERITE_AXE
                    : Material.matchMaterial(s.getString("material", ""));
            if (m == null) {
                plugin.getLogger().warning("Unknown material in " + fileName + ": " + key);
                continue;
            }
            if (spawner != null && Items.entity(spawner) == null) {
                plugin.getLogger().warning("Unknown mob type in " + fileName + ": " + spawner);
                continue;
            }
            entries.put(s.getInt("slot"), new Entry(m, s.getLong("cost"), Items.list(s, "enchants"),
                    s.getString("name"), s.getStringList("rewards"), spawner,
                    s.getString("action"), s.getString("opens")));
        }
    }

    public void open(Player p) {
        ShopHolder holder = new ShopHolder(this);
        Inventory inv = Bukkit.createInventory(holder, size, Util.color(title));
        holder.inv = inv;
        PlayerData d = plugin.data().get(p.getUniqueId());

        entries.forEach((slot, e) -> {
            if (slot < 0 || slot >= size) return;
            inv.setItem(slot, display(e, d));
        });
        p.openInventory(inv);
    }

    private ItemStack display(Entry e, PlayerData d) {
        if (e.opens() != null) {
            return Util.icon(e.material(), e.name(), "&eClick to open");
        }
        if ("home".equals(e.action())) {
            return Util.icon(e.material(), e.name(),
                    "&7Cost: &d" + plugin.homes().price() + " shards",
                    "&7Extra homes bought: &f" + d.extraHomes + "/" + plugin.homes().maxExtra(),
                    "", "&eClick to buy");
        }
        if ("sellaxe".equals(e.action())) {
            return Util.withLore(Items.sellAxe(plugin.getLogger()), "",
                    "&7Cost: &d" + e.cost() + " shards", "&eClick to buy");
        }
        if (!e.rewards().isEmpty()) {
            return Util.icon(e.material(), e.name(),
                    "&7Cost: &d" + e.cost() + " shards",
                    "&7Spin for a random reward!",
                    "",
                    "&eLeft-click: &fopen crate",
                    "&eRight-click: &fsee all rewards");
        }
        ItemStack item = e.spawner() != null
                ? Items.spawner(e.spawner(), 1)
                : Items.build(e.material(), 1, e.enchants(), plugin.getLogger());
        return Util.withLore(item, "", "&7Cost: &d" + e.cost() + " shards", "&eClick to buy");
    }

    private void navigate(Player p, String target) {
        switch (target.toLowerCase()) {
            case "shards" -> plugin.shardShop().open(p);
            case "spawners" -> plugin.spawnerShop().open(p);
            case "shop" -> plugin.shop().open(p);
            default -> { }
        }
    }

    private void sound(Player p, String name, float pitch) {
        Sound s = Items.constant(Sound.class, name);
        if (s != null) p.playSound(p.getLocation(), s, 0.6f, pitch);
    }

    // ---------- clicks ----------

    @EventHandler
    public void onClick(InventoryClickEvent ev) {
        InventoryHolder top = ev.getView().getTopInventory().getHolder();

        if (top instanceof RouletteHolder rh && rh.owner == this) {
            ev.setCancelled(true);
            return;
        }
        if (top instanceof PreviewHolder ph && ph.owner == this) {
            ev.setCancelled(true);
            if (ev.getClickedInventory() == ev.getView().getTopInventory() && ev.getSlot() == 49) {
                Player p = (Player) ev.getWhoClicked();
                Bukkit.getScheduler().runTask(plugin, () -> open(p));
            }
            return;
        }
        if (!(top instanceof ShopHolder holder) || holder.owner != this) return;
        ev.setCancelled(true);
        if (ev.getClickedInventory() != ev.getView().getTopInventory()) return;

        Entry e = entries.get(ev.getSlot());
        if (e == null) return;
        Player p = (Player) ev.getWhoClicked();

        if (e.opens() != null) {
            Bukkit.getScheduler().runTask(plugin, () -> navigate(p, e.opens()));
            return;
        }
        if ("home".equals(e.action())) {
            plugin.homes().buySlot(p);
            Bukkit.getScheduler().runTask(plugin, () -> open(p));
            return;
        }

        if (!e.rewards().isEmpty()) {
            List<Reward> rewards = crateRewards(e);
            if (rewards.isEmpty()) {
                plugin.msg(p, "&cThis crate has no valid rewards. Check the shop file.");
                return;
            }
            if (ev.isRightClick()) {
                Bukkit.getScheduler().runTask(plugin, () -> preview(p, e, rewards));
                return;
            }
            PlayerData data = plugin.data().get(p.getUniqueId());
            if (data.shards < e.cost()) {
                plugin.msg(p, "&cYou need &d" + e.cost() + " shards&c, you only have &d" + data.shards + "&c.");
                return;
            }
            data.shards -= e.cost();
            Reward winner = pick(rewards, totalWeight(rewards));
            String text = grant(p, data, winner); // the prize is given now; the roulette is the show
            plugin.sidebar().update(p);
            Bukkit.getScheduler().runTask(plugin, () -> startRoulette(p, rewards, winner, text));
            return;
        }

        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d.shards < e.cost()) {
            plugin.msg(p, "&cYou need &d" + e.cost() + " shards&c, you only have &d" + d.shards + "&c.");
            return;
        }
        d.shards -= e.cost();
        ItemStack bought = "sellaxe".equals(e.action()) ? Items.sellAxe(plugin.getLogger())
                : e.spawner() != null
                ? Items.spawner(e.spawner(), 1)
                : Items.build(e.material(), 1, e.enchants(), plugin.getLogger());
        p.getInventory().addItem(bought).values()
                .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        plugin.msg(p, "Purchased for &d" + e.cost() + " shards&7.");
        plugin.sidebar().update(p);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder top = e.getView().getTopInventory().getHolder();
        if ((top instanceof ShopHolder a && a.owner == this)
                || (top instanceof PreviewHolder b && b.owner == this)
                || (top instanceof RouletteHolder c && c.owner == this)) {
            e.setCancelled(true);
        }
    }

    // ---------- crate rewards ----------

    private Reward parse(String line) {
        String[] p = line.split("\\|");
        if (p.length < 3) return null;
        try {
            int weight = Integer.parseInt(p[0].trim());
            int amount = Integer.parseInt(p[2].trim());
            String what = p[1].trim();
            if (!what.equalsIgnoreCase("MONEY") && Material.matchMaterial(what) == null) return null;
            List<String> enchants = new ArrayList<>();
            if (p.length > 3) {
                Arrays.stream(p[3].split(",")).map(String::trim).filter(x -> !x.isEmpty()).forEach(enchants::add);
            }
            return new Reward(weight, what, amount, enchants);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private List<Reward> crateRewards(Entry e) {
        List<Reward> out = new ArrayList<>();
        for (String line : e.rewards()) {
            Reward r = parse(line);
            if (r != null && r.weight() > 0) out.add(r);
        }
        return out;
    }

    private int totalWeight(List<Reward> rewards) {
        int total = 0;
        for (Reward r : rewards) total += r.weight();
        return total;
    }

    private Reward pick(List<Reward> rewards, int total) {
        int pick = ThreadLocalRandom.current().nextInt(total);
        for (Reward r : rewards) {
            pick -= r.weight();
            if (pick < 0) return r;
        }
        return rewards.get(rewards.size() - 1);
    }

    /** Gives the reward and returns a short description of it. */
    private String grant(Player p, PlayerData d, Reward r) {
        if (r.what().equalsIgnoreCase("MONEY")) {
            d.money += r.amount();
            return "&a$" + Util.money(r.amount());
        }
        Material m = Material.matchMaterial(r.what());
        ItemStack item = Items.build(m, r.amount(), r.enchants(), plugin.getLogger());
        p.getInventory().addItem(item).values()
                .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        return "&f" + r.amount() + "x " + m.name().toLowerCase().replace('_', ' ');
    }

    /** chance < 0 means "don't show a chance line". */
    private ItemStack rewardIcon(Reward r, double chance) {
        ItemStack icon;
        if (r.what().equalsIgnoreCase("MONEY")) {
            icon = Util.icon(Material.GOLD_INGOT, "&a$" + Util.money(r.amount()));
        } else {
            Material m = Material.matchMaterial(r.what());
            icon = Items.build(m, Math.max(1, Math.min(r.amount(), m.getMaxStackSize())), r.enchants(), plugin.getLogger());
        }
        if (chance >= 0) {
            Util.withLore(icon, "", "&7Chance: &f" + String.format("%.1f%%", chance));
        }
        return icon;
    }

    // ---------- preview ----------

    private void preview(Player p, Entry e, List<Reward> rewards) {
        PreviewHolder holder = new PreviewHolder(this);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Util.color("&8Rewards: " + (e.name() == null ? "Crate" : e.name())));
        holder.inv = inv;
        int total = totalWeight(rewards);

        for (int i = 0; i < rewards.size() && i < 45; i++) {
            Reward r = rewards.get(i);
            inv.setItem(i, rewardIcon(r, r.weight() * 100.0 / total));
        }
        ItemStack filler = Util.icon(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, filler);
        inv.setItem(49, Util.icon(Material.ARROW, "&cBack"));
        p.openInventory(inv);
    }

    // ---------- roulette ----------

    private void startRoulette(Player p, List<Reward> rewards, Reward winner, String text) {
        int steps = 40;
        int total = totalWeight(rewards);
        List<Reward> strip = new ArrayList<>();
        for (int i = 0; i < steps + 9; i++) strip.add(pick(rewards, total));
        strip.set(steps + 4, winner); // the centre slot lands on the winner at the end

        RouletteHolder holder = new RouletteHolder(this);
        Inventory inv = Bukkit.createInventory(holder, 27, Util.color("&8Opening crate..."));
        holder.inv = inv;

        ItemStack filler = Util.icon(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);
        ItemStack pointer = Util.icon(Material.LIME_STAINED_GLASS_PANE, "&a\u25bc Your prize \u25b2");
        inv.setItem(4, pointer);
        inv.setItem(22, pointer);
        show(inv, strip, 0);

        p.openInventory(inv);
        spin(p, inv, strip, 0, steps, text);
    }

    private void show(Inventory inv, List<Reward> strip, int offset) {
        for (int i = 0; i < 9; i++) inv.setItem(9 + i, rewardIcon(strip.get(offset + i), -1));
    }

    private void spin(Player p, Inventory inv, List<Reward> strip, int step, int steps, String text) {
        if (step >= steps) {
            sound(p, "ENTITY_PLAYER_LEVELUP", 1.0f);
            announce(p, text);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() instanceof RouletteHolder) {
                    p.closeInventory();
                }
            }, 60L);
            return;
        }
        int next = step + 1;
        long delay = next < 22 ? 2L : next < 32 ? 3L : next < 37 ? 5L : 8L; // slows down near the end
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            if (!(p.getOpenInventory().getTopInventory().getHolder() instanceof RouletteHolder)) {
                announce(p, text); // closed early: the prize was already given
                return;
            }
            show(inv, strip, next);
            sound(p, "BLOCK_NOTE_BLOCK_HAT", 0.8f + next / 40f);
            spin(p, inv, strip, next, steps, text);
        }, delay);
    }

    private void announce(Player p, String text) {
        plugin.msg(p, "You won " + text + "&7!");
    }
}
