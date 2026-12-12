package com.example.economysmp;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** The Sell Axe: right-click a chest, barrel or shulker box to sell what's inside. */
public class SellAxeManager implements Listener {
    private final EconomySMP plugin;

    public SellAxeManager(EconomySMP plugin) {
        this.plugin = plugin;
    }

    private boolean isContainer(Block b) {
        Material m = b.getType();
        return m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL
                || m.name().endsWith("SHULKER_BOX");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        if (!Items.isSellAxe(held)) return;

        if (e.getAction() == Action.RIGHT_CLICK_AIR) {
            e.setCancelled(true);
            plugin.sell().open(p);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null || !isContainer(b)) return;

        e.setCancelled(true); // don't open the chest
        if (!(b.getState() instanceof Container c)) return;

        SellManager.Result r = plugin.sell().sellInventory(p, c.getInventory());
        if (r.sold() > 0) {
            String extra = r.toOrders() > 0 ? " &7(&f" + r.toOrders() + " &7went to player orders)" : "";
            plugin.msg(p, "Sold &f" + r.sold() + " &7items for &a$" + Util.money(r.total()) + "&7." + extra);
            Sound s = Items.constant(Sound.class, "ENTITY_EXPERIENCE_ORB_PICKUP");
            if (s != null) p.playSound(p.getLocation(), s, 0.6f, 1.2f);
        } else {
            plugin.msg(p, "&cNothing sellable in there.");
        }
    }

    /** The Sell Axe never breaks blocks. */
    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (Items.isSellAxe(e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }
}
