package koregous.fallen.ui;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Msg;
import koregous.fallen.core.Session;
import koregous.fallen.core.UpgradeService;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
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
import java.util.List;

public final class UpgradeMenu implements Listener {
    /** The tab row is slots 1-7 (7 forms a page); slots 0 and 8 page through the tabs when there are more. */
    private static final int SLOT_TAB_PREV = 0;
    private static final int SLOT_TAB_FIRST = 1;
    private static final int TABS_PER_PAGE = 7;
    private static final int SLOT_TAB_NEXT = 8;
    private static final int SLOT_HELP = 45;
    private static final int SLOT_FORMS = 46;   // night mode only: permanent mode has "Change form" in SLOT_ASK
    private static final int SLOT_ASK = 47;
    private static final int SLOT_OPTOUT = 49;
    private static final int SLOT_INFO = 51;
    private static final int SLOT_CLOSE = 53;
    private static final int COL_ICON = 0, COL_T1 = 2, COL_T2A = 4, COL_T2B = 5, COL_T3 = 7;

    static final class Holder implements InventoryHolder {
        Form tab;
        int tabPage;
        Inventory inv;
        int confirmSlot = -1;
        long confirmAt;

        @Override public Inventory getInventory() { return inv; }
    }

    private final FallenPlugin plugin;

    public UpgradeMenu(FallenPlugin plugin) { this.plugin = plugin; }

    public void open(Player p) {
        PlayerData d = plugin.store().get(p);
        Session s = plugin.forms().peek(p);
        Form pref = d.preferred(); // may be "human" in permanent mode, which has no tab
        List<Form> tabs = plugin.unlocks().owned(d);
        Form tab = s != null && s.effectsApplied && s.form.isMonster() ? s.form : pref;
        if (tab == null || !tabs.contains(tab)) tab = tabs.isEmpty() ? null : tabs.get(0);
        Holder h = new Holder();
        h.tab = tab;
        h.tabPage = tab == null ? 0 : tabs.indexOf(tab) / TABS_PER_PAGE;
        h.inv = plugin.getServer().createInventory(h, 54, Component.text("Fallen: Upgrades"));
        render(p, h);
        p.openInventory(h.inv);
        plugin.milestones().grant(p, "open_upgrades");
    }

    // ------------------------------------------------------------------ rendering

    private void render(Player p, Holder h) {
        PlayerData d = plugin.store().get(p);
        Inventory inv = h.inv;
        inv.clear();
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 0; i < 54; i++) inv.setItem(i, filler);

        // Tabs come from the forms the player owns, so a new form needs no menu code. Paged past 7.
        List<Form> tabs = plugin.unlocks().owned(d);
        int pages = Math.max(1, (tabs.size() + TABS_PER_PAGE - 1) / TABS_PER_PAGE);
        h.tabPage = Math.max(0, Math.min(h.tabPage, pages - 1));
        if (h.tab != null && !tabs.contains(h.tab)) h.tab = tabs.isEmpty() ? null : tabs.get(0);
        for (int i = 0; i < TABS_PER_PAGE; i++) {
            int n = h.tabPage * TABS_PER_PAGE + i;
            if (n >= tabs.size()) break;
            Form f = tabs.get(n);
            inv.setItem(SLOT_TAB_FIRST + i, tabItem(f, f == h.tab, d));
        }
        if (pages > 1) {
            if (h.tabPage > 0) inv.setItem(SLOT_TAB_PREV, item(Material.ARROW, line("Previous forms", NamedTextColor.WHITE), List.of(), false));
            if (h.tabPage < pages - 1) inv.setItem(SLOT_TAB_NEXT, item(Material.ARROW, line("More forms", NamedTextColor.WHITE), List.of(), false));
        }
        List<Component> info = new ArrayList<>();
        if (h.tab != null) info.add(line(h.tab.display() + ": " + d.essence(h.tab), h.tab.color()));
        info.add(line("All forms: " + plugin.unlocks().spendable(d), NamedTextColor.GOLD));
        info.add(line("Skills are bought with the Essence of the form you are viewing.", NamedTextColor.GRAY));
        info.add(line("Earn Essence from kills while transformed.", NamedTextColor.GRAY));
        inv.setItem(SLOT_INFO, item(Material.AMETHYST_SHARD, line("Essence", NamedTextColor.GOLD), info, false));

        if (h.tab == null) { // owns no form (every form is locked and none is free)
            inv.setItem(SLOT_CLOSE, item(Material.RED_STAINED_GLASS_PANE, line("Close", NamedTextColor.RED), List.of(), false));
            return;
        }
        List<Skill> skills = Skill.forForm(h.tab);
        // order: passive first, then actives
        List<Skill> ordered = new ArrayList<>();
        Skill passive = Skill.passive(h.tab);
        if (passive != null) ordered.add(passive);
        for (Skill sk : skills) if (sk.isActive()) ordered.add(sk);

        for (int row = 0; row < ordered.size() && row < 4; row++) {
            Skill sk = ordered.get(row);
            int base = 9 * (row + 1);
            inv.setItem(base + COL_ICON, skillIcon(sk, d));
            inv.setItem(base + COL_T1, tierItem(d, sk, 1, 0, h.tab));
            inv.setItem(base + COL_T2A, tierItem(d, sk, 2, 1, h.tab));
            if (sk.isActive()) inv.setItem(base + COL_T2B, tierItem(d, sk, 2, 2, h.tab));
            inv.setItem(base + COL_T3, tierItem(d, sk, 3, 0, h.tab));
        }
        inv.setItem(SLOT_HELP, item(Material.BOOK, line("How it works", NamedTextColor.YELLOW),
                List.of(line("Shift + Space toggles skill mode: keys 1-3 cast, key 4 = signature weapon.", NamedTextColor.GRAY),
                        line("Skill 3 is every form's ultimate and needs full Frenzy.", NamedTextColor.GRAY),
                        line("Shift + F opens this screen. /forms opens your forms.", NamedTextColor.GRAY),
                        line("Tier 2 is a permanent A/B choice.", NamedTextColor.GRAY)), false));
        if (plugin.forms().permanent()) {
            // "Ask every dusk" means nothing without dusk: this slot opens the Forms screen instead
            Session cs = plugin.forms().peek(p);
            Form cur = cs != null ? cs.form : Form.HUMAN;
            inv.setItem(SLOT_ASK, item(Material.NETHER_STAR, line("Change form", NamedTextColor.GOLD),
                    List.of(line("Current: " + cur.display(), cur.color()),
                            line("Changing costs a little Essence.", NamedTextColor.GRAY),
                            line("Click to open the Forms screen.", NamedTextColor.GRAY)), false));
        } else {
            inv.setItem(SLOT_ASK, item(Material.COMPARATOR, line("Ask every dusk: " + (d.alwaysAsk ? "ON" : "OFF"),
                    d.alwaysAsk ? NamedTextColor.GREEN : NamedTextColor.RED),
                    List.of(line("Click to toggle.", NamedTextColor.GRAY)), d.alwaysAsk));
            inv.setItem(SLOT_FORMS, item(Material.NETHER_STAR, line("Forms", NamedTextColor.GOLD),
                    List.of(line("Unlock forms with Essence.", NamedTextColor.GRAY),
                            line("Click to open the Forms screen.", NamedTextColor.GRAY)), false));
        }
        inv.setItem(SLOT_OPTOUT, item(Material.BARRIER, line("Opt out of transforming: " + (d.optOut ? "ON" : "OFF"),
                d.optOut ? NamedTextColor.RED : NamedTextColor.GREEN),
                List.of(line("Click to toggle.", NamedTextColor.GRAY)), d.optOut));
        inv.setItem(SLOT_CLOSE, item(Material.RED_STAINED_GLASS_PANE, line("Close", NamedTextColor.RED), List.of(), false));
    }

    private ItemStack tabItem(Form f, boolean selected, PlayerData d) {
        return item(f.icon(), Component.text(f.display(), f.color()).decoration(TextDecoration.ITALIC, false),
                List.of(line(selected ? "Viewing" : "Click to view", NamedTextColor.GRAY),
                        line("Essence: " + d.essence(f), NamedTextColor.GOLD)), selected);
    }

    private ItemStack skillIcon(Skill sk, PlayerData d) {
        List<Component> lore = new ArrayList<>();
        lore.add(line(sk.description(), NamedTextColor.GRAY));
        lore.add(line(!sk.isActive() ? "Passive" : plugin.skills().isUltimate(sk) ? "Ultimate: needs full Frenzy" : "Active skill",
                NamedTextColor.DARK_GRAY));
        lore.add(line("Tier " + d.tier(sk) + " / 3", NamedTextColor.YELLOW));
        return item(sk.icon(), Component.text(sk.display(), sk.form().color()).decoration(TextDecoration.ITALIC, false), lore, false);
    }

    private ItemStack tierItem(PlayerData d, Skill sk, int tier, int choice, Form tab) {
        int cur = d.tier(sk);
        boolean branching = sk.isActive() && tier == 2;
        int shownChoice = branching ? choice : 0;
        boolean owned = cur >= tier && (!branching || d.choice(sk) == choice);
        boolean other = branching && cur >= 2 && d.choice(sk) != choice;
        boolean available = cur == tier - 1;
        int cost = plugin.upgrades().cost(sk, tier);
        boolean affordable = d.essence(tab) >= cost;

        String label = tier == 2 && sk.isActive() ? "Tier 2" + (choice == 1 ? "A" : "B") : "Tier " + tier;
        Component name;
        Material mat;
        List<Component> lore = new ArrayList<>();
        lore.add(line(sk.tierText(tier, shownChoice == 0 ? 1 : shownChoice), NamedTextColor.WHITE));
        if (owned) {
            mat = Material.LIME_STAINED_GLASS_PANE;
            name = line(label + ": owned", NamedTextColor.GREEN);
        } else if (other) {
            mat = Material.RED_STAINED_GLASS_PANE;
            name = line(label + ": not chosen", NamedTextColor.RED);
        } else if (available) {
            mat = affordable ? Material.YELLOW_STAINED_GLASS_PANE : Material.ORANGE_STAINED_GLASS_PANE;
            name = line(label, affordable ? NamedTextColor.YELLOW : NamedTextColor.GOLD);
            lore.add(line("Cost: " + cost + " Essence", affordable ? NamedTextColor.GREEN : NamedTextColor.RED));
            if (branching) lore.add(line("Permanent choice. Click twice to confirm.", NamedTextColor.GRAY));
            else lore.add(line("Click to buy.", NamedTextColor.GRAY));
        } else {
            mat = Material.GRAY_STAINED_GLASS_PANE;
            name = line(label + ": locked", NamedTextColor.DARK_GRAY);
            lore.add(line("Cost: " + cost + " Essence", NamedTextColor.DARK_GRAY));
            lore.add(line("Requires the previous tier.", NamedTextColor.DARK_GRAY));
        }
        return item(mat, name, lore, owned);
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
        int slot = e.getSlot();
        PlayerData d = plugin.store().get(p);

        switch (slot) {
            case SLOT_TAB_PREV -> {
                if (h.tabPage > 0) { h.tabPage--; render(p, h); }
                return;
            }
            case SLOT_TAB_NEXT -> {
                List<Form> all = plugin.unlocks().owned(d);
                if ((h.tabPage + 1) * TABS_PER_PAGE < all.size()) { h.tabPage++; render(p, h); }
                return;
            }
            case SLOT_FORMS -> {
                if (!plugin.forms().permanent()) plugin.formsMenu().open(p);
                return;
            }
            case SLOT_ASK -> {
                if (plugin.forms().permanent()) {
                    plugin.formsMenu().open(p);
                    return;
                }
                d.alwaysAsk = !d.alwaysAsk;
                plugin.store().save(p);
                render(p, h);
                return;
            }
            case SLOT_OPTOUT -> {
                d.optOut = !d.optOut;
                plugin.store().save(p);
                render(p, h);
                return;
            }
            case SLOT_HELP -> {
                p.closeInventory();
                for (String line : plugin.getConfig().getStringList("messages.tutorial")) {
                    p.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(line));
                }
                return;
            }
            case SLOT_CLOSE -> { p.closeInventory(); return; }
            default -> { }
        }

        if (slot >= SLOT_TAB_FIRST && slot < SLOT_TAB_FIRST + TABS_PER_PAGE) { // a form tab
            List<Form> tabs = plugin.unlocks().owned(d);
            int n = h.tabPage * TABS_PER_PAGE + (slot - SLOT_TAB_FIRST);
            if (n < tabs.size()) {
                h.tab = tabs.get(n);
                h.confirmSlot = -1;
                render(p, h);
            }
            return;
        }

        // skill rows
        if (h.tab == null) return;
        int row = slot / 9 - 1;
        int col = slot % 9;
        if (row < 0 || row > 3) return;
        List<Skill> ordered = new ArrayList<>();
        Skill passive = Skill.passive(h.tab);
        if (passive != null) ordered.add(passive);
        for (Skill sk : Skill.forForm(h.tab)) if (sk.isActive()) ordered.add(sk);
        if (row >= ordered.size()) return;
        Skill sk = ordered.get(row);

        int tier, choice = 0;
        switch (col) {
            case COL_T1 -> tier = 1;
            case COL_T2A -> { tier = 2; choice = 1; }
            case COL_T2B -> { tier = 2; choice = 2; }
            case COL_T3 -> tier = 3;
            default -> { return; }
        }
        if (sk.isPassive() && col == COL_T2B) return;

        boolean branching = sk.isActive() && tier == 2;
        long now = System.currentTimeMillis();
        if (branching && d.tier(sk) == 1) {
            if (h.confirmSlot != slot || now - h.confirmAt > 5000) {
                h.confirmSlot = slot;
                h.confirmAt = now;
                p.sendActionBar(plugin.msg().raw("up-confirm"));
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                return;
            }
        }
        h.confirmSlot = -1;

        UpgradeService.Result r = plugin.upgrades().buy(p, sk, tier, choice);
        switch (r) {
            case OK -> {
                p.sendActionBar(plugin.msg().raw("up-ok", Msg.t("skill", sk.display())));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
            }
            case NOT_ENOUGH -> p.sendActionBar(plugin.msg().raw("up-need", Msg.form(h.tab),
                    Msg.n("cost", plugin.upgrades().cost(sk, tier))));
            case NEED_PREVIOUS -> p.sendActionBar(plugin.msg().raw("up-prev"));
            case ALREADY_OWNED -> p.sendActionBar(plugin.msg().raw("up-max"));
            case NEED_CHOICE -> p.sendActionBar(plugin.msg().raw("up-choice"));
            default -> { }
        }
        render(p, h);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
