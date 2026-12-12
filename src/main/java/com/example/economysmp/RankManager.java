package com.example.economysmp;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Ranks and chat prefixes (ranks.yml). Order in the file = low to high. */
public class RankManager implements Listener {
    private final EconomySMP plugin;
    private final Map<String, Rank> ranks = new LinkedHashMap<>();

    private record Rank(String id, String display, String prefix) {}

    public RankManager(EconomySMP plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        ranks.clear();
        File f = Util.resource(plugin, "ranks.yml", 2);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection sec = yaml.getConfigurationSection("ranks");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection r = sec.getConfigurationSection(id);
            if (r == null) continue;
            String rid = id.toLowerCase();
            ranks.put(rid, new Rank(rid, r.getString("display", id), r.getString("chat-prefix", "")));
        }
    }

    public Set<String> ids() { return ranks.keySet(); }
    public boolean exists(String id) { return ranks.containsKey(id.toLowerCase()); }

    public String display(String id) {
        Rank r = ranks.get(id);
        return r == null ? id : r.display();
    }

    /** Position in ranks.yml (0 = lowest). Unknown ranks count as 0. */
    public int level(String id) {
        int i = 0;
        for (String key : ranks.keySet()) {
            if (key.equals(id)) return i;
            i++;
        }
        return 0;
    }

    /** Shows the player's rank prefix in the tab list. */
    public void updateTab(Player p) {
        if (!plugin.getConfig().getBoolean("tab.show-rank", true)) {
            p.playerListName(null);
            return;
        }
        Rank r = ranks.get(plugin.data().get(p.getUniqueId()).rank);
        String prefix = r == null ? "" : r.prefix();
        p.playerListName(Util.color(prefix).append(Component.text(p.getName())));
    }

    public void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) updateTab(p);
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Rank r = ranks.get(plugin.data().get(e.getPlayer().getUniqueId()).rank);
        String prefix = r == null ? "" : r.prefix();
        e.renderer((source, name, message, viewer) ->
                Util.color(prefix).append(name).append(Component.text(": ")).append(message));
    }
}
