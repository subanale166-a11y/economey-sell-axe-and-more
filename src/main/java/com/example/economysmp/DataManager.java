package com.example.economysmp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DataManager {
    private final EconomySMP plugin;
    private final File file;
    private final YamlConfiguration yaml;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();

    public DataManager(EconomySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "players.yml");
        plugin.getDataFolder().mkdirs();
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    public PlayerData get(UUID id) {
        return cache.computeIfAbsent(id, k -> {
            String path = "players." + k;
            PlayerData d = new PlayerData(
                    yaml.getDouble(path + ".money", plugin.getConfig().getDouble("starting-balance", 0)),
                    yaml.getLong(path + ".shards", 0),
                    yaml.getLong(path + ".playtime", 0));
            d.rank = yaml.getString(path + ".rank", "default");
            d.kitClaimed = yaml.getLong(path + ".kit-claimed", 0);
            d.extraHomes = yaml.getInt(path + ".extra-homes", 0);
            ConfigurationSection ks = yaml.getConfigurationSection(path + ".kits");
            if (ks != null) {
                for (String kit : ks.getKeys(false)) d.kitTimes.put(kit, ks.getLong(kit));
            }
            return d;
        });
    }

    /** Adds money to a player who may be offline. */
    public void addMoney(UUID id, double amount) {
        get(id).money += amount;
        if (Bukkit.getPlayer(id) == null) unload(id);
    }

    public void unload(UUID id) {
        PlayerData d = cache.remove(id);
        if (d != null) write(id, d);
        flush();
    }

    public void saveAll() {
        cache.forEach(this::write);
        flush();
    }

    private void write(UUID id, PlayerData d) {
        String path = "players." + id;
        yaml.set(path + ".money", d.money);
        yaml.set(path + ".shards", d.shards);
        yaml.set(path + ".playtime", d.playtime);
        yaml.set(path + ".rank", d.rank);
        yaml.set(path + ".kit-claimed", d.kitClaimed);
        yaml.set(path + ".extra-homes", d.extraHomes);
        d.kitTimes.forEach((kit, time) -> yaml.set(path + ".kits." + kit, time));
    }

    private void flush() {
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save players.yml: " + e.getMessage());
        }
    }
}
