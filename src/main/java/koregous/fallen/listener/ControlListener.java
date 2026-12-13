package koregous.fallen.listener;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.skill.HotbarManager;
import org.bukkit.Input;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

/**
 * Shift + Space toggles skill mode. In it: keys 1-3 cast, key 4 holds the signature weapon, key 5 is the Frenzy pane.
 * Shift + F still opens the upgrade screen. Plain F is vanilla again (except in skill mode, to protect the panes).
 */
public final class ControlListener implements Listener {
    private final FallenPlugin plugin;

    public ControlListener(FallenPlugin plugin) { this.plugin = plugin; }

    private boolean inSkillMode(Player p) {
        Session s = plugin.forms().peek(p);
        return s != null && s.skillMode;
    }

    /** Shift + Space: fires once when both become held (a held combo does not re-toggle). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInput(PlayerInputEvent e) {
        Player p = e.getPlayer();
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        Input in = e.getInput();
        // Harpy Lift: a fresh jump press without sneak (sneak + jump is the skill mode combo)
        boolean jumped = in.isJump() && !s.jumpHeld;
        s.jumpHeld = in.isJump();
        if (jumped && !in.isSneak()) plugin.skills().harpy().jump(p, s);
        boolean combo = in.isSneak() && in.isJump();
        boolean rising = combo && !s.inputCombo;
        s.inputCombo = combo;
        if (rising) plugin.skills().toggleSkillMode(p);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (p.isSneaking() && plugin.getConfig().getBoolean("ui.sneak-swap-opens-upgrades", true)) {
            e.setCancelled(true);
            plugin.menu().open(p);
            return;
        }
        if (inSkillMode(p)) e.setCancelled(true); // would push a pane or the weapon into the off hand
    }

    /** Keys 1-3 cast. Key 4 (the weapon) is a normal selection. Key 5 (Frenzy pane) is not selectable. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        if (!inSkillMode(p)) return;
        Session s = plugin.forms().peek(p);
        int slot = e.getNewSlot();
        if (slot == HotbarManager.WEAPON_SLOT) return;
        if (slot > HotbarManager.WEAPON_SLOT) { // Frenzy pane and plain hotbar slots 6-9 stay out of reach
            if (slot == HotbarManager.FRENZY_SLOT) e.setCancelled(true);
            return;
        }
        if (plugin.getConfig().getBoolean("controls.scroll-guard", true)) {
            long now = System.currentTimeMillis();
            long window = plugin.getConfig().getLong("controls.scroll-window-ms", 120);
            s.heldBurst = now - s.lastHeldMs < window ? s.heldBurst + 1 : 1;
            s.lastHeldMs = now;
            if (s.heldBurst >= 2) return; // looks like mouse-wheel scrolling: let it through, no cast
        }
        e.setCancelled(true);
        plugin.skills().tryCast(p, slot + 1);
    }

    /** Infernal Orb: right click shoots. The Fire Charge's own use (lighting fire) and the block click are denied. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onOrb(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        if (!plugin.hotbar().isInfernalOrb(e.getItem())) return;
        e.setUseItemInHand(Event.Result.DENY);
        e.setUseInteractedBlock(Event.Result.DENY);
        plugin.skills().orb().fire(e.getPlayer());
    }

    /** The Bone Maul is an axe and the Soul Scythe a hoe: right clicking must not strip logs or till soil. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onToolBlockUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!plugin.hotbar().isBoneMaul(e.getItem()) && !plugin.hotbar().isSoulScythe(e.getItem())) return;
        e.setUseItemInHand(Event.Result.DENY);
        e.setUseInteractedBlock(Event.Result.DENY);
    }

    /** The Skyspear wears a trident: it must never be thrown. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSpearUse(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        // only the Trident fallback is blocked: a real spear must be raisable
        if (plugin.hotbar().isSkyspear(e.getItem()) && e.getItem().getType() == org.bukkit.Material.TRIDENT) e.setUseItemInHand(Event.Result.DENY);
    }

    /** Backstop for the rule above. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpearThrow(org.bukkit.event.entity.ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Trident trident)) return;
        if (!(trident.getShooter() instanceof Player p)) return;
        var inv = p.getInventory();
        if (plugin.hotbar().isSkyspear(inv.getItemInMainHand()) || plugin.hotbar().isSkyspear(inv.getItemInOffHand())) {
            e.setCancelled(true);
        }
    }

    // ---- keeping our items where they belong

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (plugin.hotbar().isPluginItem(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    /** Item frames and armor stands would keep a copy of the weapon after skill mode ends. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        var inv = e.getPlayer().getInventory();
        var held = e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND ? inv.getItemInMainHand() : inv.getItemInOffHand();
        if (plugin.hotbar().isPluginItem(held)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (plugin.hotbar().isPluginItem(e.getPlayerItem()) || plugin.hotbar().isPluginItem(e.getArmorStandItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (plugin.hotbar().isPluginItem(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        var hb = plugin.hotbar();
        boolean ours = hb.isPluginItem(e.getCurrentItem()) || hb.isPluginItem(e.getCursor());
        // number-key and off-hand swaps pull a different item into one of our slots
        boolean swapIntoOurs = inSkillMode(p) && (e.getClick() == ClickType.NUMBER_KEY
                && e.getHotbarButton() >= 0 && e.getHotbarButton() <= HotbarManager.FRENZY_SLOT
                || e.getClick() == ClickType.SWAP_OFFHAND);
        if (swapIntoOurs && e.getClickedInventory() == p.getInventory()) ours = true;
        if (e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0
                && hb.isPluginItem(p.getInventory().getItem(e.getHotbarButton()))) ours = true;
        if (ours) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !inSkillMode(p)) return;
        for (int slot : e.getInventorySlots()) {
            if (slot >= 0 && slot <= HotbarManager.FRENZY_SLOT) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
