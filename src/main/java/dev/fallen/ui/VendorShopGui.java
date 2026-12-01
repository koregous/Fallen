package dev.fallen.ui;

import dev.fallen.FallenPlugin;
import dev.fallen.core.Msg;
import dev.fallen.core.UnlockService;
import dev.fallen.model.Form;
import dev.fallen.model.PlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Vendor's shop. Everything is paid in Essence, pooled over every form the player owns (the form they wear
 * first). Row 1 buys form unlocks, row 2 buys Sigils of those forms, and the Sigil of Humanity sits below.
 */
public final class VendorShopGui implements Listener {
    private enum Kind { UNLOCK, SIGIL, HUMANITY, CLOSE }

    private record Buy(Kind kind, Form form) {}

    static final class Holder implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Buy> buys = new HashMap<>();

        @Override public Inventory getInventory() { return inv; }
    }

    private static final int SLOT_INFO = 4;
    private static final int ROW_UNLOCK = 10;   // slots 10..16, one per form in Form.monsters() order
    private static final int ROW_SIGIL = 19;    // slots 19..25, the same columns
    private static final int SLOT_HUMANITY = 31;
    private static final int SLOT_CLOSE = 49;

    private final FallenPlugin plugin;

    public VendorShopGui(FallenPlugin plugin) { this.plugin = plugin; }

    public void open(Player p) {
        Holder h = new Holder();
        h.inv = plugin.getServer().createInventory(h, 54, plugin.msg().raw("vendor-title"));
        render(p, h);
        p.openInventory(h.inv);
        p.sendMessage(plugin.msg().raw("vendor-greeting"));
    }

    // ------------------------------------------------------------------ rendering

    private void render(Player p, Holder h) {
        PlayerData d = plugin.store().get(p);
        UnlockService unlocks = plugin.unlocks();
        Inventory inv = h.inv;
        inv.clear();
        h.buys.clear();
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 0; i < 54; i++) inv.setItem(i, filler);

        inv.setItem(SLOT_INFO, item(Material.AMETHYST_SHARD, line("Essence: " + unlocks.spendable(d), NamedTextColor.GOLD),
                List.of(line("Spent from the form you wear first, then your others.", NamedTextColor.GRAY),
                        line("Unlock a form once, then buy Sigils to change into it.", NamedTextColor.GRAY)), false));
        inv.setItem(9, item(Material.BOOK, line("Forms", NamedTextColor.YELLOW),
                List.of(line("Unlock once.", NamedTextColor.GRAY)), false));
        inv.setItem(18, item(Material.BOOK, line("Sigils", NamedTextColor.YELLOW),
                List.of(line("One per change of form.", NamedTextColor.GRAY)), false));

        Form[] forms = Form.monsters();
        for (int i = 0; i < forms.length; i++) {
            Form f = forms[i];
            boolean owned = unlocks.owns(d, f);
            int unlockSlot = ROW_UNLOCK + i;
            int sigilSlot = ROW_SIGIL + i;
            inv.setItem(unlockSlot, unlockItem(f, owned, d));
            if (!owned) h.buys.put(unlockSlot, new Buy(Kind.UNLOCK, f));
            inv.setItem(sigilSlot, sigilItem(p, f, owned));
            h.buys.put(sigilSlot, new Buy(Kind.SIGIL, f));
        }
        inv.setItem(SLOT_HUMANITY, humanityItem(p));
        h.buys.put(SLOT_HUMANITY, new Buy(Kind.HUMANITY, Form.HUMAN));
        inv.setItem(SLOT_CLOSE, item(Material.RED_STAINED_GLASS_PANE, line("Close", NamedTextColor.RED), List.of(), false));
        h.buys.put(SLOT_CLOSE, new Buy(Kind.CLOSE, Form.HUMAN));
    }

    private ItemStack unlockItem(Form f, boolean owned, PlayerData d) {
        Material icon = icon(f);
        if (owned) {
            return item(icon, Component.text(f.display(), f.color()).decoration(TextDecoration.ITALIC, false),
                    List.of(plugin.msg().raw("vendor-owned").decoration(TextDecoration.ITALIC, false)), true);
        }
        int cost = plugin.unlocks().cost(f);
        boolean affordable = plugin.unlocks().spendable(d) >= cost;
        return item(icon,
                plugin.msg().raw("vendor-unlock", Msg.form(f), Msg.n("cost", cost)).decoration(TextDecoration.ITALIC, false),
                List.of(line("Click to unlock.", affordable ? NamedTextColor.GREEN : NamedTextColor.RED)), false);
    }

    private ItemStack sigilItem(Player p, Form f, boolean owned) {
        int cost = plugin.vendors().sigilPrice(f);
        List<Component> lore = new ArrayList<>();
        if (owned) {
            lore.add(line("You hold " + plugin.sigils().count(p, f) + ".", NamedTextColor.GRAY));
            lore.add(line("Click to buy one.", NamedTextColor.GREEN));
        } else {
            lore.add(plugin.msg().raw("vendor-need-unlock", Msg.form(f)).decoration(TextDecoration.ITALIC, false));
        }
        return item(plugin.sigils().material(),
                plugin.msg().raw("vendor-sigil", Msg.form(f), Msg.n("cost", cost)).decoration(TextDecoration.ITALIC, false),
                lore, owned);
    }

    private ItemStack humanityItem(Player p) {
        int cost = plugin.vendors().humanityPrice();
        return item(plugin.sigils().material(),
                plugin.msg().raw("vendor-humanity", Msg.n("cost", cost)).decoration(TextDecoration.ITALIC, false),
                List.of(line("You hold " + plugin.sigils().count(p, Form.HUMAN) + ".", NamedTextColor.GRAY),
                        line("Click to buy one.", NamedTextColor.GREEN)), true);
    }

    /** Same icons as the upgrade screen's tabs. */
    public static Material icon(Form f) {
        return switch (f) {
            case WEREWOLF -> Material.BONE;
            case FIEND -> Material.SOUL_LANTERN;
            case FROSTLING -> Material.PACKED_ICE;
            case WRAITH -> Material.PHANTOM_MEMBRANE;
            case DRAUGR -> Material.BONE_BLOCK;
            case HOLLOW -> Material.SKELETON_SKULL;
            case GHOUL -> Material.ROTTEN_FLESH;
            default -> Material.PAPER;
        };
    }

    private static Component line(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material m, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.displayName(name);
            if (!lore.isEmpty()) meta.lore(lore);
            if (glow) meta.setEnchantmentGlintOverride(true);
        });
        return it;
    }

    // ------------------------------------------------------------------ clicks

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (!plugin.vendors().shopOpen()) { // the mode was switched while the shop was open
            p.closeInventory();
            return;
        }
        Buy b = h.buys.get(e.getSlot());
        if (b == null) return;
        switch (b.kind()) {
            case CLOSE -> { p.closeInventory(); return; }
            case UNLOCK -> buyUnlock(p, b.form());
            case SIGIL, HUMANITY -> buySigil(p, b.form());
        }
        render(p, h);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ buying

    private void buyUnlock(Player p, Form f) {
        Msg m = plugin.msg();
        var o = plugin.unlocks().unlock(p, f);
        switch (o.result()) {
            case OK -> bought(p, Component.text("Unlock ").append(f.displayName()), o.cost());
            case NOT_ENOUGH -> notEnough(p, o.cost(), o.have());
            case ALREADY, NOT_A_FORM -> m.send(p, "unlock-already", Msg.form(f));
            case DISABLED -> m.send(p, "unlock-off");
        }
    }

    private void buySigil(Player p, Form f) {
        Msg m = plugin.msg();
        PlayerData d = plugin.store().get(p);
        if (f.isMonster() && !plugin.unlocks().owns(d, f)) {
            m.send(p, "vendor-need-unlock", Msg.form(f));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return;
        }
        int cost = f == Form.HUMAN ? plugin.vendors().humanityPrice() : plugin.vendors().sigilPrice(f);
        int have = plugin.unlocks().spendable(d);
        if (plugin.unlocks().charge(d, cost) == null) {
            notEnough(p, cost, have);
            return;
        }
        plugin.sigils().give(p, f, 1);
        plugin.store().save(p);
        p.saveData(); // the Essence and the sigil must reach disk together
        bought(p, plugin.sigils().name(f), cost);
    }

    private void bought(Player p, Component what, int cost) {
        plugin.msg().send(p, "vendor-bought", Msg.c("item", what), Msg.n("cost", cost));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.8f, 1.1f);
    }

    private void notEnough(Player p, int cost, int have) {
        plugin.msg().send(p, "vendor-short", Msg.n("cost", cost), Msg.n("have", have));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
    }
}
