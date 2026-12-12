package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class EconomySMP extends JavaPlugin {
    private DataManager data;
    private SidebarManager sidebar;
    private SellManager sell;
    private ShardShop shardShop;
    private ShardShop spawnerShop;
    private ShopManager shop;
    private RankManager ranks;
    private KitManager kits;
    private RankShop rankShop;
    private SpawnManager spawn;
    private AuctionManager auctions;
    private OrderManager orders;
    private HomeManager homes;
    private SpawnerManager spawners;
    private RulesManager rules;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        data = new DataManager(this);
        ranks = new RankManager(this);
        kits = new KitManager(this);
        rankShop = new RankShop(this);
        sidebar = new SidebarManager(this);
        sell = new SellManager(this);
        shardShop = new ShardShop(this, "shardshop.yml", 3, "&5Shard Shop");
        spawnerShop = new ShardShop(this, "spawnershop.yml", 1, "&5Spawner Shop");
        shop = new ShopManager(this);
        spawn = new SpawnManager(this);
        auctions = new AuctionManager(this);
        orders = new OrderManager(this);
        homes = new HomeManager(this);
        spawners = new SpawnerManager(this);
        rules = new RulesManager(this);

        Bukkit.getPluginManager().registerEvents(new PlayerListener(this), this);
        Bukkit.getPluginManager().registerEvents(sell, this);
        Bukkit.getPluginManager().registerEvents(shardShop, this);
        Bukkit.getPluginManager().registerEvents(spawnerShop, this);
        Bukkit.getPluginManager().registerEvents(shop, this);
        Bukkit.getPluginManager().registerEvents(ranks, this);
        Bukkit.getPluginManager().registerEvents(kits, this);
        Bukkit.getPluginManager().registerEvents(rankShop, this);
        Bukkit.getPluginManager().registerEvents(spawn, this);
        Bukkit.getPluginManager().registerEvents(auctions, this);
        Bukkit.getPluginManager().registerEvents(orders, this);
        Bukkit.getPluginManager().registerEvents(spawners, this);
        Bukkit.getPluginManager().registerEvents(homes, this);
        Bukkit.getPluginManager().registerEvents(new SellAxeManager(this), this);

        Commands commands = new Commands(this);
        String[] names = {"balance", "pay", "payshards", "sell", "sellaxe", "sellprice", "worth", "shop", "shardshop",
                "spawnershop", "ah", "orders", "kit", "ranks", "rank", "spawn", "setspawn", "afk", "setafk",
                "sethome", "home", "delhome", "homes", "buyhome", "scoreboard", "hopperspeed",
                "commands", "rules", "eco"};
        for (String name : names) {
            if (getCommand(name) != null) {
                getCommand(name).setExecutor(commands);
                getCommand(name).setTabCompleter(commands);
            }
        }

        long interval = Math.max(1, getConfig().getLong("shards.seconds-per-shard", 600));
        long amount = getConfig().getLong("shards.amount", 1);

        // Runs every second: playtime, shard rewards, AFK zone, spawner production, sidebar
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerData d = data.get(p.getUniqueId());
                d.playtime++;
                if (d.playtime % interval == 0) {
                    d.shards += amount;
                    msg(p, "You earned &d" + amount + " shard(s) &7for playing!");
                }
                spawn.tick(p);
                sidebar.update(p);
            }
            spawners.tick();
        }, 20L, 20L);

        // Autosave every 5 minutes
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            data.saveAll();
            spawners.save();
        }, 6000L, 6000L);
    }

    @Override
    public void onDisable() {
        if (data != null) data.saveAll();
        if (spawners != null) spawners.save();
    }

    public void msg(CommandSender to, String text) {
        to.sendMessage(Util.color(getConfig().getString("messages.prefix", "") + text));
    }

    public void reloadAll() {
        reloadConfig();
        sell.reload();
        shop.reload();
        shardShop.reload();
        spawnerShop.reload();
        sidebar.reload();
        ranks.reload();
        ranks.refreshAll();
        kits.reload();
        rankShop.reload();
        spawners.reload();
        rules.reload();
    }

    public DataManager data() { return data; }
    public SidebarManager sidebar() { return sidebar; }
    public SellManager sell() { return sell; }
    public ShardShop shardShop() { return shardShop; }
    public ShardShop spawnerShop() { return spawnerShop; }
    public ShopManager shop() { return shop; }
    public RankManager ranks() { return ranks; }
    public KitManager kits() { return kits; }
    public RankShop rankShop() { return rankShop; }
    public SpawnManager spawn() { return spawn; }
    public AuctionManager auctions() { return auctions; }
    public OrderManager orders() { return orders; }
    public HomeManager homes() { return homes; }
    public SpawnerManager spawners() { return spawners; }
    public RulesManager rules() { return rules; }
}
