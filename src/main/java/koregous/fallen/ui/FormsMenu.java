package koregous.fallen.ui;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Msg;
import koregous.fallen.core.Session;
import koregous.fallen.core.SwitchRules;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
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

/**
 * The Forms screen: one icon per form, paged (7 columns by 3 rows = 21 forms a page), driven by
 * {@link Form#monsters()} so a new form only needs a {@link Form} entry and its config strings.
 * <ul>
 *   <li>An owned form is lit. Click to become it (permanent mode: costs {@code switch.cost-by-tier} Essence and
 *       starts the cooldown; night mode: follows the switch window and is free).</li>
 *   <li>A locked form is dim. Click to arm it, click again within a few seconds to spend the Essence and unlock it.</li>
 *   <li>"Become human" is free. The corner slot shows the pooled Essence.</li>
 * </ul>
 * All wording lives in config.yml ({@code messages.forms-*}); roles reuse {@code messages.dialog-role-<id>}.
 */
public final class FormsMenu implements Listener {
    static final int COLS = 7;
    static final int ROWS = 3;
    static final int PER_PAGE = COLS * ROWS;
    /** The grid sits in rows 1-3 and columns 1-7 of the 54-slot inventory. */
    private static final int FIRST_ROW = 1;
    private static final int SLOT_INFO = 0;
    private static final int SLOT_PREV = 45;
    private static final int SLOT_UPGRADES = 47;
    private static final int SLOT_HUMAN = 49;
    private static final int SLOT_CLOSE = 51;
    private static final int SLOT_NEXT = 53;
    private static final long CONFIRM_MS = 5000L;

    static final class Holder implements InventoryHolder {
        int page;
        Form confirm;
        long confirmAt;
        Inventory inv;

        @Override public Inventory getInventory() { return inv; }
    }

    private final FallenPlugin plugin;

    public FormsMenu(FallenPlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ paging helpers (pure, no Bukkit)

    static int pages(int forms) { return Math.max(1, (forms + PER_PAGE - 1) / PER_PAGE); }

    /** Slot of the {@code i}-th form on its page (i is the index within the page, 0..PER_PAGE-1). */
    static int slotOf(int i) { return (FIRST_ROW + i / COLS) * 9 + 1 + i % COLS; }

    /** The index within the page shown in {@code slot}, or -1 if the slot is not part of the grid. */
    static int indexOfSlot(int slot) {
        int row = slot / 9 - FIRST_ROW;
        int col = slot % 9 - 1;
        if (row < 0 || row >= ROWS || col < 0 || col >= COLS) return -1;
        return row * COLS + col;
    }

    // ------------------------------------------------------------------ open / render

    public void open(Player p) {
        Holder h = new Holder();
        Session s = plugin.forms().peek(p);
        Form cur = s != null ? s.form : Form.HUMAN;
        int idx = List.of(Form.monsters()).indexOf(cur);
        h.page = idx < 0 ? 0 : idx / PER_PAGE; // open on the page that shows the current form
        h.inv = plugin.getServer().createInventory(h, 54, plugin.msg().raw("forms-title"));
        render(p, h);
        p.openInventory(h.inv);
    }

    private void render(Player p, Holder h) {
        PlayerData d = plugin.store().get(p);
        Session s = plugin.forms().session(p);
        Form[] forms = Form.monsters();
        int pages = pages(forms.length);
        h.page = Math.max(0, Math.min(h.page, pages - 1));
        Inventory inv = h.inv;
        inv.clear();
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 0; i < 54; i++) inv.setItem(i, filler);

        inv.setItem(SLOT_INFO, infoItem(d, s));
        for (int i = 0; i < PER_PAGE; i++) {
            int n = h.page * PER_PAGE + i;
            if (n >= forms.length) break;
            inv.setItem(slotOf(i), formItem(forms[n], d, s, h));
        }
        inv.setItem(SLOT_HUMAN, humanItem(s));
        inv.setItem(SLOT_UPGRADES, item(Material.ENCHANTED_BOOK, text("forms-upgrades"), List.of(text("forms-upgrades-lore")), false));
        inv.setItem(SLOT_CLOSE, item(Material.RED_STAINED_GLASS_PANE, text("forms-close"), List.of(), false));
        if (pages > 1) {
            if (h.page > 0) inv.setItem(SLOT_PREV, item(Material.ARROW, text("forms-prev", Msg.n("page", h.page), Msg.n("pages", pages)), List.of(), false));
            if (h.page < pages - 1) inv.setItem(SLOT_NEXT, item(Material.ARROW, text("forms-next", Msg.n("page", h.page + 2), Msg.n("pages", pages)), List.of(), false));
        }
    }

    private ItemStack infoItem(PlayerData d, Session s) {
        List<Component> lore = new ArrayList<>();
        Form cur = s.form;
        if (cur.isMonster()) {
            lore.add(text("forms-info-current", Msg.form(cur), Msg.n("essence", d.essence(cur))));
        }
        lore.add(text("forms-info-pool"));
        lore.add(text("forms-info-earn"));
        return item(Material.AMETHYST_SHARD, text("forms-info", Msg.n("essence", plugin.unlocks().spendable(d))), lore, false);
    }

    private ItemStack formItem(Form f, PlayerData d, Session s, Holder h) {
        List<Component> lore = new ArrayList<>();
        String role = plugin.getConfig().getString("messages.dialog-role-" + f.id(), "");
        if (!role.isEmpty()) lore.add(Component.text(role, f.color()).decoration(TextDecoration.ITALIC, false));

        if (plugin.unlocks().available(d, f)) {
            boolean current = f == s.form;
            if (current) {
                lore.add(text("forms-current"));
            } else {
                lore.add(text("forms-click-become", Msg.form(f)));
                if (plugin.forms().permanent()) {
                    int cost = plugin.switches().cost(f);
                    lore.add(text("forms-switch-cost", Msg.n("cost", cost), Msg.n("have", plugin.unlocks().spendable(d))));
                    long now = System.currentTimeMillis();
                    if (now < s.switchReadyAt) lore.add(text("forms-cooldown", Msg.n("seconds", plugin.switches().secondsLeft(s, now))));
                } else {
                    lore.add(text("forms-night-switch"));
                }
            }
            return item(f.icon(), Component.text(f.display(), f.color()).decoration(TextDecoration.ITALIC, false), lore, current);
        }

        int cost = plugin.unlocks().cost(f);
        int have = plugin.unlocks().spendable(d);
        lore.add(text("forms-locked-click", Msg.n("cost", cost), Msg.n("have", have)));
        if (h.confirm == f && System.currentTimeMillis() - h.confirmAt <= CONFIRM_MS) lore.add(text("forms-locked-confirm"));
        return item(f.icon(), text("forms-locked-name", Msg.form(f)), lore, false);
    }

    private ItemStack humanItem(Session s) {
        boolean current = s.form == Form.HUMAN;
        List<Component> lore = new ArrayList<>();
        lore.add(text(current ? "forms-current" : "forms-human-lore"));
        return item(Material.PAPER, text("forms-human"), lore, current);
    }

    private Component text(String key, TagResolver... r) {
        return plugin.msg().raw(key, r).decoration(TextDecoration.ITALIC, false);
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

        switch (slot) {
            case SLOT_PREV -> { if (h.page > 0) { h.page--; h.confirm = null; render(p, h); } return; }
            case SLOT_NEXT -> { if (h.page < pages(Form.monsters().length) - 1) { h.page++; h.confirm = null; render(p, h); } return; }
            case SLOT_UPGRADES -> { plugin.menu().open(p); return; }
            case SLOT_CLOSE -> { p.closeInventory(); return; }
            case SLOT_HUMAN -> { change(p, Form.HUMAN); render(p, h); return; }
            default -> { }
        }
        int i = indexOfSlot(slot);
        if (i < 0) return;
        Form[] forms = Form.monsters();
        int n = h.page * PER_PAGE + i;
        if (n >= forms.length) return;
        Form f = forms[n];
        if (plugin.unlocks().available(plugin.store().get(p), f)) {
            change(p, f);
        } else {
            unlock(p, h, f);
        }
        render(p, h);
    }

    /** Becoming a form the player owns (or human). Cooldown and price are checked here so the answer shows in the action bar. */
    private void change(Player p, Form f) {
        if (plugin.forms().permanent()) {
            PlayerData d = plugin.store().get(p);
            Session s = plugin.forms().session(p);
            long now = System.currentTimeMillis();
            boolean first = f.isMonster() && plugin.forms().firstChoicePending(d);
            SwitchRules.Decision dec = plugin.switches().decide(s, d, f, first, now);
            switch (dec) {
                case SAME -> { return; }
                case COOLDOWN -> {
                    p.sendActionBar(plugin.msg().raw("switch-cooldown", Msg.n("seconds", plugin.switches().secondsLeft(s, now))));
                    deny(p);
                    return;
                }
                case NOT_ENOUGH -> {
                    p.sendActionBar(plugin.msg().raw("switch-short", Msg.form(f), Msg.n("cost", plugin.switches().cost(f)),
                            Msg.n("have", plugin.unlocks().spendable(d))));
                    deny(p);
                    return;
                }
                default -> { }
            }
        }
        plugin.forms().choose(p, f); // the chat message comes from FormManager
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    /** First click arms the form, a second click within a few seconds buys it. Short on Essence: nothing is armed or spent. */
    private void unlock(Player p, Holder h, Form f) {
        PlayerData d = plugin.store().get(p);
        long now = System.currentTimeMillis();
        int cost = plugin.unlocks().cost(f);
        int have = plugin.unlocks().spendable(d);
        if (h.confirm != f || now - h.confirmAt > CONFIRM_MS) {
            if (have < cost) {
                p.sendActionBar(plugin.msg().raw("unlock-short", Msg.form(f), Msg.n("cost", cost), Msg.n("have", have)));
                deny(p);
                return;
            }
            h.confirm = f;
            h.confirmAt = now;
            p.sendActionBar(plugin.msg().raw("forms-confirm-bar", Msg.form(f), Msg.n("cost", cost)));
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            return;
        }
        h.confirm = null;
        var o = plugin.unlocks().unlock(p, f);
        switch (o.result()) {
            case OK -> {
                p.sendActionBar(plugin.msg().raw("unlocked", Msg.form(f), Msg.n("cost", o.cost())));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
            }
            case NOT_ENOUGH -> {
                p.sendActionBar(plugin.msg().raw("unlock-short", Msg.form(f), Msg.n("cost", o.cost()), Msg.n("have", o.have())));
                deny(p);
            }
            case ALREADY, NOT_A_FORM -> p.sendActionBar(plugin.msg().raw("unlock-already", Msg.form(f)));
            case DISABLED -> p.sendActionBar(plugin.msg().raw("unlock-off"));
        }
    }

    private void deny(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
