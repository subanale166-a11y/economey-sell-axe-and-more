package com.example.economysmp;

import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** /rules - opens the server rules as a book (rules.yml). */
public class RulesManager {
    private final EconomySMP plugin;
    private Component title = Component.text("Rules");
    private Component author = Component.text("Staff");
    private final List<Component> pages = new ArrayList<>();

    public RulesManager(EconomySMP plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        pages.clear();
        File f = Util.resource(plugin, "rules.yml", 1);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
        title = Util.color(yaml.getString("title", "Server Rules"));
        author = Util.color(yaml.getString("author", "Staff"));
        for (String page : yaml.getStringList("pages")) pages.add(Util.color(page));
        if (pages.isEmpty()) pages.add(Util.color("&0No rules have been set yet."));
    }

    public void open(Player p) {
        p.openBook(Book.book(title, author, pages));
    }
}
