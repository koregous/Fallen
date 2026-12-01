package dev.fallen.listener;

import dev.fallen.FallenPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Vendor entities: open the shop on right-click, take no damage, respawn when their chunk's entities load. */
public final class VendorListener implements Listener {
    private final FallenPlugin plugin;

    public VendorListener(FallenPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent e) {
        if (!plugin.vendors().isVendor(e.getRightClicked())) return;
        e.setCancelled(true);                         // never the vanilla trading screen
        if (e.getHand() != EquipmentSlot.HAND) return; // one open per click, not one per hand
        if (plugin.vendors().shopOpen()) plugin.vendorShop().open(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (plugin.vendors().isVendor(e.getEntity())) e.setCancelled(true); // also stops creative-mode kills
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        plugin.vendors().onEntitiesLoad(e.getWorld(), e.getChunk().getX(), e.getChunk().getZ(), e.getEntities());
    }
}
