package com.example.economysmp;

import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** /spawn, /afk zone (1 shard per minute) and spawn protection. */
public class SpawnManager implements Listener {
    private final EconomySMP plugin;
    private final File file;
    private final YamlConfiguration yaml;
    private Location spawnLoc;
    private Location afkLoc;
    private final Map<UUID, Integer> afkSeconds = new HashMap<>();

    public SpawnManager(EconomySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "locations.yml");
        this.yaml = YamlConfiguration.loadConfiguration(file);
        this.spawnLoc = read("spawn");
        this.afkLoc = read("afk");
    }

    private Location read(String key) {
        try {
            return yaml.getLocation(key);
        } catch (Exception e) {
            return null;
        }
    }

    private void save() {
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save locations.yml: " + e.getMessage());
        }
    }

    public Location spawn() { return spawnLoc; }

    public void setSpawn(Location l) {
        spawnLoc = l.clone();
        yaml.set("spawn", l);
        save();
    }

    public void setAfk(Location l) {
        afkLoc = l.clone();
        yaml.set("afk", l);
        save();
    }

    public void goSpawn(Player p) {
        if (spawnLoc == null) { plugin.msg(p, "&cSpawn has not been set yet."); return; }
        p.teleport(spawnLoc);
        plugin.msg(p, "Teleported to spawn.");
    }

    public void goAfk(Player p) {
        if (afkLoc == null) { plugin.msg(p, "&cThe AFK zone has not been set yet."); return; }
        p.teleport(afkLoc);
        plugin.msg(p, "Welcome to the AFK zone! You earn shards while you stay here.");
    }

    /** Called once per second for every online player. */
    public void tick(Player p) {
        UUID id = p.getUniqueId();
        if (afkLoc == null || afkLoc.getWorld() == null || !p.getWorld().equals(afkLoc.getWorld())) {
            afkSeconds.remove(id);
            return;
        }
        double r = plugin.getConfig().getDouble("afk.radius", 20);
        if (p.getLocation().distanceSquared(afkLoc) > r * r) {
            afkSeconds.remove(id);
            return;
        }
        int interval = Math.max(1, plugin.getConfig().getInt("afk.seconds-per-shard", 60));
        int secs = afkSeconds.merge(id, 1, Integer::sum);
        if (secs >= interval) {
            afkSeconds.put(id, 0);
            long amount = plugin.getConfig().getLong("afk.shards", 1);
            plugin.data().get(id).shards += amount;
            plugin.msg(p, "&d+" + amount + " shard(s) &7for being AFK!");
        }
    }

    private boolean inSpawn(Location l) {
        if (spawnLoc == null || spawnLoc.getWorld() == null || !spawnLoc.getWorld().equals(l.getWorld())) return false;
        double r = plugin.getConfig().getDouble("spawn.protection-radius", 60);
        if (r <= 0) return false;
        double dx = l.getX() - spawnLoc.getX();
        double dz = l.getZ() - spawnLoc.getZ();
        return dx * dx + dz * dz <= r * r;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!p.hasPlayedBefore() && spawnLoc != null
                && plugin.getConfig().getBoolean("spawn.teleport-on-first-join", true)) {
            p.teleport(spawnLoc);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        afkSeconds.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (spawnLoc != null && !e.isBedSpawn() && !e.isAnchorSpawn()) {
            e.setRespawnLocation(spawnLoc);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (!e.getPlayer().hasPermission("economysmp.admin") && inSpawn(e.getBlock().getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (!e.getPlayer().hasPermission("economysmp.admin") && inSpawn(e.getBlock().getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p
                && e.getCause() != EntityDamageEvent.DamageCause.VOID
                && inSpawn(p.getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && inSpawn(p.getLocation())) e.setCancelled(true);
    }
}
