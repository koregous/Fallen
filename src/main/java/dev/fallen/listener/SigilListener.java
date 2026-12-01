package dev.fallen.listener;

import dev.fallen.FallenPlugin;
import dev.fallen.model.Form;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Right-click a Sigil to become its form (permanent mode). The sigil in the clicking hand is the one that is spent. */
public final class SigilListener implements Listener {
    private final FallenPlugin plugin;

    public SigilListener(FallenPlugin plugin) { this.plugin = plugin; }

    // Not ignoreCancelled: a right-click on air arrives with the block side already "denied", so it would never run.
    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        EquipmentSlot hand = e.getHand();
        if (hand == null || e.useItemInHand() == Event.Result.DENY) return;
        ItemStack item = e.getItem();
        Form f = plugin.sigils().formOf(item);
        if (f == null) return;

        Player p = e.getPlayer();
        // Let people open chests and doors with a sigil in hand; sneak to use it on one anyway.
        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) return;

        e.setCancelled(true);
        if (!plugin.forms().permanent()) {
            plugin.msg().send(p, "sigil-disabled");
            return;
        }
        plugin.forms().useSigil(p, f, hand);
    }
}
