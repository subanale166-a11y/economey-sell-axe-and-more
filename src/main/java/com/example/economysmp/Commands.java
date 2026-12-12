package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class Commands implements CommandExecutor, TabCompleter {
    private final EconomySMP plugin;

    public Commands(EconomySMP plugin) {
        this.plugin = plugin;
    }

    private void msg(CommandSender to, String s) {
        plugin.msg(to, s);
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("economysmp.admin")) return true;
        msg(s, "&cNo permission.");
        return false;
    }

    private String join(String[] a, int from) {
        return a.length <= from ? "" : String.join(" ", Arrays.copyOfRange(a, from, a.length));
    }

    private int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        switch (name) {
            case "balance" -> balance(sender, args);
            case "pay" -> pay(sender, args);
            case "payshards" -> payShards(sender, args);
            case "scoreboard" -> scoreboardCmd(sender, args);
            case "sellprice" -> sellPrice(sender, args);
            case "sellaxe" -> sellAxeCmd(sender, args);
            case "hopperspeed" -> hopperSpeed(sender, args);
            case "eco" -> eco(sender, args);
            case "rank" -> rank(sender, args);
            case "commands" -> helpList(sender);
            default -> {
                // everything below needs a player
                if (!(sender instanceof Player p)) { msg(sender, "Players only."); return true; }
                playerCommand(p, name, args);
            }
        }
        return true;
    }

    private void playerCommand(Player p, String name, String[] args) {
        switch (name) {
            case "sell" -> plugin.sell().open(p);
            case "worth" -> worth(p);
            case "shop" -> plugin.shop().open(p);
            case "shardshop" -> plugin.shardShop().open(p);
            case "spawnershop" -> plugin.spawnerShop().open(p);
            case "ranks" -> {
                if (args.length >= 1) plugin.rankShop().buy(p, args[0]);
                else plugin.rankShop().open(p);
            }
            case "kit" -> {
                if (args.length >= 1) plugin.kits().claimByName(p, args[0]);
                else plugin.kits().open(p);
            }
            case "rules" -> plugin.rules().open(p);
            case "spawn" -> plugin.spawn().goSpawn(p);
            case "afk" -> plugin.spawn().goAfk(p);
            case "setspawn" -> {
                if (!admin(p)) return;
                plugin.spawn().setSpawn(p.getLocation());
                msg(p, "Spawn set to your location.");
            }
            case "setafk" -> {
                if (!admin(p)) return;
                plugin.spawn().setAfk(p.getLocation());
                msg(p, "AFK zone set to your location (radius "
                        + plugin.getConfig().getDouble("afk.radius", 20) + " blocks).");
            }
            case "ah" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("sell")) {
                    double price = args.length > 1 ? Util.parseAmount(args[1]) : -1;
                    if (price <= 0) { msg(p, "&cUsage: /ah sell <price>  (hold the item)"); return; }
                    plugin.auctions().list(p, price);
                } else {
                    plugin.auctions().open(p, 0);
                }
            }
            case "orders" -> orders(p, args);
            case "sethome" -> setHome(p, args);
            case "home" -> home(p, args);
            case "delhome" -> delHome(p, args);
            case "homes" -> plugin.homes().open(p);
            case "buyhome" -> plugin.homes().buySlot(p);
            default -> { }
        }
    }

    // ---------- money ----------

    private void balance(CommandSender sender, String[] args) {
        Player target;
        if (args.length > 0) {
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) { msg(sender, "&cPlayer not found."); return; }
        } else if (sender instanceof Player p) {
            target = p;
        } else { msg(sender, "Usage: /balance <player>"); return; }

        PlayerData d = plugin.data().get(target.getUniqueId());
        msg(sender, "&f" + target.getName() + "&7: &a$" + Util.money(d.money) + " &7| &d" + d.shards + " shards");
    }

    private void pay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg(sender, "Players only."); return; }
        if (args.length < 2) { msg(sender, "&cUsage: /pay <player> <amount>"); return; }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) { msg(sender, "&cPlayer not found."); return; }
        if (target.equals(p)) { msg(sender, "&cYou can't pay yourself."); return; }
        double amount = Util.parseAmount(args[1]);
        if (amount <= 0) { msg(sender, "&cInvalid amount."); return; }

        PlayerData from = plugin.data().get(p.getUniqueId());
        if (from.money < amount) { msg(sender, "&cYou don't have enough money."); return; }
        from.money -= amount;
        plugin.data().get(target.getUniqueId()).money += amount;
        plugin.sidebar().update(p);
        plugin.sidebar().update(target);
        msg(p, "Paid &f" + target.getName() + " &a$" + Util.money(amount) + "&7.");
        msg(target, "&f" + p.getName() + " &7paid you &a$" + Util.money(amount) + "&7.");
    }

    private void payShards(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg(sender, "Players only."); return; }
        if (args.length < 2) { msg(sender, "&cUsage: /payshards <player> <amount>"); return; }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) { msg(sender, "&cPlayer not found."); return; }
        if (target.equals(p)) { msg(sender, "&cYou can't pay yourself."); return; }
        double parsed = Util.parseAmount(args[1]);
        long amount = (long) parsed;
        if (parsed <= 0 || amount < 1) { msg(sender, "&cInvalid amount."); return; }

        PlayerData from = plugin.data().get(p.getUniqueId());
        if (from.shards < amount) { msg(sender, "&cYou don't have enough shards."); return; }
        from.shards -= amount;
        plugin.data().get(target.getUniqueId()).shards += amount;
        plugin.sidebar().update(p);
        plugin.sidebar().update(target);
        msg(p, "Sent &d" + amount + " shards &7to &f" + target.getName() + "&7.");
        msg(target, "&f" + p.getName() + " &7sent you &d" + amount + " shards&7.");
    }

    // ---------- sell prices ----------

    private Material resolveItem(CommandSender sender, String name) {
        if (name.equalsIgnoreCase("hand")) {
            if (!(sender instanceof Player p)) { msg(sender, "&cOnly players can use hand."); return null; }
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) { msg(sender, "&cHold an item first."); return null; }
            return hand.getType();
        }
        Material m = Material.matchMaterial(name);
        if (m == null || !m.isItem() || m.isAir()) {
            msg(sender, "&cUnknown item: &f" + name);
            return null;
        }
        return m;
    }

    private String nice(Material m) {
        return m.name().toLowerCase().replace('_', ' ');
    }

    private void sellPrice(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        SellManager sm = plugin.sell();
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "set" -> {
                if (args.length < 3) { msg(sender, "&cUsage: /sellprice set <item|hand> <price>"); return; }
                Material m = resolveItem(sender, args[1]);
                if (m == null) return;
                double price = Util.parseAmount(args[2]);
                if (price < 0) { msg(sender, "&cInvalid price. Examples: 5, 2.5, 1k"); return; }
                sm.setPrice(m, price);
                if (price == 0) msg(sender, "&f" + nice(m) + " &7can no longer be sold.");
                else msg(sender, "&f" + nice(m) + " &7now sells for &a$" + Util.money(price) + " &7each.");
            }
            case "remove" -> {
                if (args.length < 2) { msg(sender, "&cUsage: /sellprice remove <item|hand>"); return; }
                Material m = resolveItem(sender, args[1]);
                if (m == null) return;
                if (sm.removePrice(m)) {
                    Double now = sm.priceFor(m);
                    msg(sender, "Custom price removed. &f" + nice(m) + " &7now "
                            + (now == null ? "can't be sold." : "sells for &a$" + Util.money(now) + "&7."));
                } else {
                    msg(sender, "&f" + nice(m) + " &7has no price set in game.");
                }
            }
            case "default" -> {
                double price = args.length > 1 ? Util.parseAmount(args[1]) : -1;
                if (price < 0) { msg(sender, "&cUsage: /sellprice default <price>  (0 = only listed items sell)"); return; }
                sm.setDefault(price);
                if (price == 0) msg(sender, "Items without a price can no longer be sold.");
                else msg(sender, "Items without a price now sell for &a$" + Util.money(price) + " &7each.");
            }
            case "info" -> {
                if (args.length < 2) { msg(sender, "&cUsage: /sellprice info <item|hand>"); return; }
                Material m = resolveItem(sender, args[1]);
                if (m == null) return;
                Double price = sm.priceFor(m);
                msg(sender, "&f" + nice(m) + "&7: " + (price == null ? "&cnot sellable" : "&a$" + Util.money(price) + " &7each")
                        + (sm.isCustom(m) ? " &7(set in game)" : ""));
            }
            case "list" -> {
                Map<Material, Double> custom = sm.customPrices();
                msg(sender, "Default price: &a$" + Util.money(sm.defaultPrice()) + " &7| Prices set in game: &f" + custom.size());
                int shown = 0;
                for (Map.Entry<Material, Double> en : custom.entrySet()) {
                    if (shown++ >= 25) { msg(sender, "&7...and more. Open prices.yml to see them all."); break; }
                    msg(sender, "&f" + nice(en.getKey()) + "&7: &a$" + Util.money(en.getValue()));
                }
            }
            default -> {
                msg(sender, "&cUsage:");
                msg(sender, "&e/sellprice set <item|hand> <price> &7- set a price (0 = can't sell)");
                msg(sender, "&e/sellprice remove <item|hand> &7- undo a price you set");
                msg(sender, "&e/sellprice default <price> &7- price for items with no price");
                msg(sender, "&e/sellprice info <item|hand> &7- check a price");
                msg(sender, "&e/sellprice list &7- see prices you set");
            }
        }
    }

    private void sellAxeCmd(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        Player target = args.length > 0 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
        if (target == null) { msg(sender, "&cUsage: /sellaxe [player]"); return; }
        target.getInventory().addItem(Items.sellAxe(plugin.getLogger())).values()
                .forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
        msg(sender, "Gave a &6Sell Axe &7to &f" + target.getName() + "&7.");
        if (!target.equals(sender)) msg(target, "You received a &6Sell Axe&7! Right-click a chest with it.");
    }

    private void worth(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { msg(p, "&cHold an item to see what it sells for."); return; }
        Double price = plugin.sell().priceFor(hand.getType());
        if (price == null) {
            msg(p, "&f" + nice(hand.getType()) + " &7can't be sold.");
            return;
        }
        msg(p, "&f" + nice(hand.getType()) + " &7sells for &a$" + Util.money(price) + " &7each (&a$"
                + Util.money(price * hand.getAmount()) + " &7for your " + hand.getAmount() + ").");
    }

    // ---------- orders ----------

    private void orders(Player p, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("create")) {
            if (args.length < 4) {
                msg(p, "&cUsage: /orders create <item> <amount> <price each>");
                msg(p, "&7Example: /orders create diamond 64 150");
                return;
            }
            Material m = Material.matchMaterial(args[1]);
            if (m == null) { msg(p, "&cUnknown item: &f" + args[1]); return; }
            int amount = parseInt(args[2]);
            double price = Util.parseAmount(args[3]);
            plugin.orders().create(p, m, amount, price);
            return;
        }
        plugin.orders().open(p, 0);
    }

    // ---------- homes ----------

    private String homeName(String[] args) {
        return args.length > 0 ? args[0].toLowerCase() : "home";
    }

    private void setHome(Player p, String[] args) {
        String name = homeName(args);
        if (!name.matches("[a-z0-9_-]{1,16}")) {
            msg(p, "&cHome names can use letters, numbers, - and _ (max 16).");
            return;
        }
        if (!plugin.homes().set(p, name)) {
            msg(p, "&cYou have used all &f" + plugin.homes().limit(p) + " &chome slots. Buy more with &f/buyhome &c("
                    + plugin.homes().price() + " shards) or in &f/shardshop&c.");
            return;
        }
        msg(p, "Home &f" + name + " &7set. (" + plugin.homes().of(p.getUniqueId()).size()
                + "/" + plugin.homes().limit(p) + ")");
    }

    private void home(Player p, String[] args) {
        Map<String, Location> map = plugin.homes().of(p.getUniqueId());
        if (map.isEmpty()) { msg(p, "&cYou have no homes. Use &f/sethome&c."); return; }
        String name = args.length > 0 ? args[0].toLowerCase() : null;
        if (name == null) {
            if (map.size() == 1) name = map.keySet().iterator().next();
            else { plugin.homes().open(p); return; }
        }
        Location l = map.get(name);
        if (l == null) { msg(p, "&cNo home named &f" + name + "&c."); plugin.homes().open(p); return; }
        p.teleport(l);
        msg(p, "Teleported to home &f" + name + "&7.");
    }

    private void delHome(Player p, String[] args) {
        String name = homeName(args);
        if (plugin.homes().delete(p, name)) msg(p, "Deleted home &f" + name + "&7.");
        else msg(p, "&cNo home named &f" + name + "&c.");
    }

    // ---------- ranks ----------

    private void rank(CommandSender sender, String[] args) {
        RankManager rm = plugin.ranks();
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            msg(sender, "Ranks: &f" + String.join(", ", rm.ids()));
            if (sender instanceof Player p) {
                msg(sender, "Your rank: " + rm.display(plugin.data().get(p.getUniqueId()).rank));
            }
            return;
        }
        if (args[0].equalsIgnoreCase("set")) {
            if (!admin(sender)) return;
            if (args.length < 3) { msg(sender, "&cUsage: /rank set <player> <rank>"); return; }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { msg(sender, "&cPlayer not found."); return; }
            String id = args[2].toLowerCase();
            if (!rm.exists(id)) { msg(sender, "&cUnknown rank. Ranks: &f" + String.join(", ", rm.ids())); return; }
            plugin.data().get(target.getUniqueId()).rank = id;
            plugin.sidebar().update(target);
            rm.updateTab(target);
            msg(sender, target.getName() + " is now " + rm.display(id) + "&7.");
            msg(target, "Your rank is now " + rm.display(id) + "&7. Use &f/kit&7!");
            return;
        }
        msg(sender, "&cUsage: /rank list  or  /rank set <player> <rank>");
    }

    // ---------- scoreboard ----------

    private void scoreboardCmd(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        SidebarManager sb = plugin.sidebar();
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "list" -> {
                msg(sender, "Title: &r" + sb.title());
                int n = 1;
                for (String line : sb.lines()) msg(sender, "&f" + n++ + ". &r" + (line.isEmpty() ? "&8(blank)" : line));
            }
            case "title" -> {
                String text = join(args, 1);
                if (text.isEmpty()) { msg(sender, "&cUsage: /scoreboard title <text>"); return; }
                sb.setTitle(text);
                msg(sender, "Title updated.");
            }
            case "add" -> {
                if (!sb.addLine(join(args, 1))) { msg(sender, "&cMax " + SidebarManager.MAX_LINES + " lines."); return; }
                msg(sender, "Line added.");
            }
            case "set" -> {
                int n = args.length > 1 ? parseInt(args[1]) : -1;
                if (n < 1 || !sb.setLine(n - 1, join(args, 2))) {
                    msg(sender, "&cUsage: /scoreboard set <line number> <text>");
                    return;
                }
                msg(sender, "Line " + n + " updated.");
            }
            case "remove" -> {
                int n = args.length > 1 ? parseInt(args[1]) : -1;
                if (n < 1 || !sb.removeLine(n - 1)) {
                    msg(sender, "&cUsage: /scoreboard remove <line number>");
                    return;
                }
                msg(sender, "Line " + n + " removed.");
            }
            default -> msg(sender, "&cUsage: /scoreboard <list|title|add|set|remove>");
        }
    }

    // ---------- hopper speed ----------

    /**
     * Hopper speed is a spigot.yml setting that the server only reads at startup, so this
     * command edits the file and the change applies after a restart.
     */
    private void hopperSpeed(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        File spigot = new File(plugin.getDataFolder().getAbsoluteFile().getParentFile().getParentFile(), "spigot.yml");
        if (!spigot.exists()) { msg(sender, "&cCould not find spigot.yml next to the plugins folder."); return; }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(spigot);
        String base = "world-settings.default.ticks-per.";
        if (args.length == 0) {
            msg(sender, "Hopper transfer: &f" + yaml.getInt(base + "hopper-transfer", 8)
                    + " &7ticks | check: &f" + yaml.getInt(base + "hopper-check", 1)
                    + " &7ticks | items per move: &f" + yaml.getInt(base + "hopper-amount", 1));
            msg(sender, "&7Change it: &f/hopperspeed <ticks>&7 (default 8, lower = faster), "
                    + "&f/hopperspeed amount <items>&7, &f/hopperspeed check <ticks>");
            return;
        }

        String key = "hopper-transfer";
        String value = args[0];
        if (args.length >= 2) {
            switch (args[0].toLowerCase()) {
                case "transfer" -> key = "hopper-transfer";
                case "check" -> key = "hopper-check";
                case "amount" -> key = "hopper-amount";
                default -> { msg(sender, "&cUse transfer, check or amount."); return; }
            }
            value = args[1];
        }
        int n = parseInt(value);
        if (n < 1 || n > 1000) { msg(sender, "&cEnter a number from 1 to 1000."); return; }

        yaml.set(base + key, n);
        try {
            yaml.save(spigot);
        } catch (IOException e) {
            msg(sender, "&cCould not save spigot.yml: " + e.getMessage());
            return;
        }
        msg(sender, "Set &f" + key + " &7to &f" + n + "&7. &eRestart the server for it to take effect.");
        if (key.equals("hopper-transfer") && n < 4) {
            msg(sender, "&7Very low values can cause lag on busy servers.");
        }
    }

    // ---------- admin economy ----------

    private void eco(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadAll();
            msg(sender, "Reloaded config, prices, shops, ranks, spawners and scoreboard.");
            return;
        }
        if (args.length < 4) {
            msg(sender, "&cUsage: /eco <give|take|set> <money|shards> <player> <amount>  or  /eco reload");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) { msg(sender, "&cPlayer not found."); return; }
        double amount = Util.parseAmount(args[3]);
        if (amount < 0) { msg(sender, "&cInvalid amount."); return; }

        PlayerData d = plugin.data().get(target.getUniqueId());
        boolean shards = args[1].equalsIgnoreCase("shards");
        if (!shards && !args[1].equalsIgnoreCase("money")) { msg(sender, "&cType must be money or shards."); return; }

        switch (args[0].toLowerCase()) {
            case "give" -> { if (shards) d.shards += (long) amount; else d.money += amount; }
            case "take" -> {
                if (shards) d.shards = Math.max(0, d.shards - (long) amount);
                else d.money = Math.max(0, d.money - amount);
            }
            case "set" -> { if (shards) d.shards = (long) amount; else d.money = amount; }
            default -> { msg(sender, "&cUse give, take or set."); return; }
        }
        plugin.sidebar().update(target);
        msg(sender, "Done. " + target.getName() + " now has &a$" + Util.money(d.money)
                + " &7and &d" + d.shards + " shards&7.");
    }

    // ---------- help ----------

    private void helpList(CommandSender s) {
        String[][] list = {
                {"/shop", "buy items with money"},
                {"/sell", "sell items (player orders are filled first)"},
                {"/worth", "see what the item in your hand sells for"},
                {"Sell Axe", "right-click a chest with it to sell everything inside"},
                {"/shardshop", "spend shards on gear, crates, homes"},
                {"/spawnershop", "buy spawners with shards"},
                {"/ah  |  /ah sell <price>", "auction house"},
                {"/orders  |  /orders create <item> <amount> <price>", "buy orders"},
                {"/balance  |  /pay  |  /payshards", "check or send money and shards"},
                {"/rules", "read the server rules"},
                {"/kit  |  /kit <name>", "open the kits menu or claim a kit"},
                {"/spawn  |  /afk", "teleport to spawn or the AFK zone"},
                {"/homes  |  /sethome  |  /home  |  /delhome  |  /buyhome", "homes"},
                {"/ranks", "buy ranks with shards"},
                {"/rank list", "see the ranks"}
        };
        s.sendMessage(Util.color("&6&lCommands"));
        for (String[] row : list) s.sendMessage(Util.color("&e" + row[0] + " &7- " + row[1]));
        if (s.hasPermission("economysmp.admin")) {
            s.sendMessage(Util.color("&c&lAdmin"));
            String[][] admin = {
                    {"/eco give|take|set <money|shards> <player> <amount>", "change balances"},
                    {"/eco reload", "reload shops, prices, ranks and configs"},
                    {"/sellprice set|remove|default|info|list", "change what items sell for"},
                    {"/sellaxe [player]", "give a Sell Axe"},
                    {"/rank set <player> <rank>", "give a rank"},
                    {"/scoreboard list|title|add|set|remove", "edit the sidebar"},
                    {"/setspawn  |  /setafk", "set spawn and the AFK zone"},
                    {"/hopperspeed <ticks>", "change hopper speed (restart needed)"}
            };
            for (String[] row : admin) s.sendMessage(Util.color("&e" + row[0] + " &7- " + row[1]));
        }
    }

    // ---------- tab completion ----------

    private List<String> players() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
        return names;
    }

    private void addItemNames(List<String> out, String prefix) {
        for (Material m : Material.values()) {
            if (out.size() >= 50) break;
            String name = m.name().toLowerCase();
            if (!name.startsWith("legacy_") && m.isItem() && !m.isAir() && name.startsWith(prefix)) out.add(name);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        String c = cmd.getName().toLowerCase();
        int n = args.length; // position of the argument being typed (1 = first)
        String cur = n == 0 ? "" : args[n - 1].toLowerCase();
        boolean isAdmin = sender.hasPermission("economysmp.admin");
        List<String> out = new ArrayList<>();
        List<String> moneyAmounts = List.of("100", "1k", "10k", "100k", "1m");

        switch (c) {
            case "balance" -> { if (n == 1) out.addAll(players()); }
            case "pay" -> {
                if (n == 1) out.addAll(players());
                else if (n == 2) out.addAll(moneyAmounts);
            }
            case "payshards" -> {
                if (n == 1) out.addAll(players());
                else if (n == 2) out.addAll(List.of("1", "10", "50", "100", "500"));
            }
            case "ah" -> {
                if (n == 1) out.add("sell");
                else if (n == 2 && args[0].equalsIgnoreCase("sell")) out.addAll(moneyAmounts);
            }
            case "orders" -> {
                if (n == 1) out.add("create");
                else if (args[0].equalsIgnoreCase("create")) {
                    if (n == 2) addItemNames(out, cur);
                    else if (n == 3) out.addAll(List.of("1", "16", "64", "576", "2304"));
                    else if (n == 4) out.addAll(List.of("10", "100", "1k", "10k"));
                }
            }
            case "sellprice" -> {
                if (n == 1) out.addAll(List.of("set", "remove", "default", "info", "list"));
                else {
                    String sub = args[0].toLowerCase();
                    if (n == 2 && (sub.equals("set") || sub.equals("remove") || sub.equals("info"))) {
                        out.add("hand");
                        addItemNames(out, cur);
                    } else if (n == 3 && sub.equals("set")) {
                        out.addAll(List.of("0", "1", "10", "100", "1k"));
                    } else if (n == 2 && sub.equals("default")) {
                        out.addAll(List.of("0", "1", "5", "10"));
                    }
                }
            }
            case "rank" -> {
                if (n == 1) { out.add("list"); if (isAdmin) out.add("set"); }
                else if (isAdmin && args[0].equalsIgnoreCase("set")) {
                    if (n == 2) out.addAll(players());
                    else if (n == 3) out.addAll(plugin.ranks().ids());
                }
            }
            case "scoreboard" -> {
                if (n == 1) out.addAll(List.of("list", "title", "add", "set", "remove"));
                else if (n == 2 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("remove"))) {
                    for (int i = 1; i <= plugin.sidebar().lines().size(); i++) out.add(String.valueOf(i));
                }
            }
            case "eco" -> {
                if (n == 1) out.addAll(List.of("give", "take", "set", "reload"));
                else if (!args[0].equalsIgnoreCase("reload")) {
                    if (n == 2) out.addAll(List.of("money", "shards"));
                    else if (n == 3) out.addAll(players());
                    else if (n == 4) out.addAll(moneyAmounts);
                }
            }
            case "hopperspeed" -> {
                if (n == 1) out.addAll(List.of("transfer", "check", "amount", "1", "2", "4", "8"));
                else if (n == 2) out.addAll(List.of("1", "2", "4", "8", "20"));
            }
            case "home", "delhome" -> {
                if (n == 1 && sender instanceof Player p) out.addAll(plugin.homes().of(p.getUniqueId()).keySet());
            }
            case "sellaxe" -> { if (n == 1 && isAdmin) out.addAll(players()); }
            case "sethome" -> { if (n == 1) out.addAll(List.of("home", "base", "farm", "mine")); }
            case "kit" -> { if (n == 1) out.addAll(plugin.kits().ids()); }
            case "ranks" -> { if (n == 1) out.addAll(plugin.rankShop().ids()); }
            default -> { }
        }

        List<String> result = new ArrayList<>();
        for (String s : out) {
            if (s.toLowerCase().startsWith(cur)) result.add(s);
        }
        return result;
    }
}
