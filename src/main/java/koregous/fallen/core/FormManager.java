package koregous.fallen.core;

import koregous.fallen.FallenPlugin;
import koregous.fallen.api.FormChangeEvent;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Owns the player's form. Two modes ({@code form.mode}):
 * <ul>
 *   <li>{@code night}: the night cycle. Dusk, form choice, switch window, dawn.</li>
 *   <li>{@code permanent}: the chosen form is carried at all times. The first choice is free; changing it later
 *       costs a little Essence ({@link SwitchService}). Nothing here depends on night or day.</li>
 * </ul>
 */
public final class FormManager {
    private final FallenPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private boolean permanentMode;

    public FormManager(FallenPlugin plugin) {
        this.plugin = plugin;
        this.permanentMode = readMode();
    }

    /** Reads {@code form.mode}. A missing key means permanent (the shipped default); an unknown value falls back to night. */
    private boolean readMode() {
        String v = plugin.getConfig().getString("form.mode", "permanent");
        if (v == null || v.isBlank() || v.equalsIgnoreCase("permanent")) return true;
        if (v.equalsIgnoreCase("night")) return false;
        plugin.getLogger().warning("form.mode must be 'permanent' or 'night', got '" + v + "'. Using night.");
        return false;
    }

    /** True while forms are permanent (no dusk, no dawn, no switch window). */
    public boolean permanent() { return permanentMode; }

    public String modeName() { return permanentMode ? "permanent" : "night"; }

    public Session session(Player p) { return sessions.computeIfAbsent(p.getUniqueId(), id -> new Session()); }
    public Session peek(Player p) { return sessions.get(p.getUniqueId()); }

    public boolean isActive(Player p) {
        Session s = peek(p);
        return s != null && s.effectsApplied && s.form.isMonster();
    }

    public void start() {
        long interval = Math.max(5, plugin.getConfig().getLong("night.check-interval-ticks", 20));
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, interval);
    }

    // ------------------------------------------------------------------ lifecycle

    public void onJoin(Player p) {
        PlayerData d = plugin.store().get(p);
        plugin.unlocks().grandfather(p);
        Session s = session(p);
        plugin.passives().remove(p);
        if (permanentMode) {
            enterPermanent(p, s, d); // the stored form is applied straight away
            // The first-choice dialog waits a few ticks so the client has finished joining.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) promptFirstChoice(p);
            }, 10L);
        }
    }

    public void onQuit(Player p) {
        Session s = sessions.remove(p.getUniqueId());
        if (s != null) {
            if (s.effectsApplied) removeEffects(p, s);
            hideBar(p, s);
        }
        plugin.store().saveAndUnload(p);
    }

    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = peek(p);
            if (s == null) continue;
            if (s.effectsApplied) removeEffects(p, s);
            hideBar(p, s);
        }
        plugin.passives().clearGlow();
    }

    public void onDawn() {
        if (permanentMode) return; // forms do not end at dawn
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = session(p);
            PlayerData d = plugin.store().get(p);
            if (d.nightActive) {
                endNight(p, s, d, true);
            }
        }
    }

    // ------------------------------------------------------------------ main loop

    private void tick() {
        NightClock clock = plugin.clock();
        clock.tickClock();
        boolean night = clock.isNight();
        long nid = clock.nightId();
        List<Player> lycans = new ArrayList<>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = session(p);
            PlayerData d = plugin.store().get(p);
            boolean enabled = clock.worldEnabled(p.getWorld());
            if (permanentMode) {
                // No night branches. Only players in enabled worlds are maintained; someone who walked into a
                // disabled world still gets sync() so their effects come off (and go back on when they return).
                if (!s.resumed) enterPermanent(p, s, d);
                if (enabled) {
                    promptFirstChoice(p);
                    maintain(p, s, d);
                } else if (s.effectsApplied) {
                    sync(p, s, d);
                }
            } else if (night) {
                if (d.nightId != nid) {
                    if (enabled) beginNight(p, s, d, nid);
                } else if (!s.resumed) {
                    if (enabled) resumeNight(p, s, d);
                } else {
                    maintain(p, s, d);
                }
            } else if (d.nightActive) {
                endNight(p, s, d, true);
            }
            if (isActive(p) && s.form == Form.LYCAN) lycans.add(p);
        }
        plugin.passives().updateGlow(lycans);
    }

    private void beginNight(Player p, Session s, PlayerData d, long nid) {
        if (d.nightActive) endNight(p, s, d, false);
        d.nightId = nid;
        d.nightActive = true;
        d.nightPending = false;
        d.nightForm = Form.HUMAN.id();
        d.nightEssence = 0;
        d.nightKills = 0;
        d.windowClosed = false;
        d.windowEndMs = 0;
        s.resumed = true;
        s.lockNotified = false;
        s.choiceShown = false;  // Reset for new night
        s.form = Form.HUMAN;

        Form pref = d.preferred();
        // "human" can be stored in permanent mode; it is not a night form
        if (pref != null && (!pref.isMonster() || !plugin.unlocks().owns(d, pref))) pref = null;

        if (d.optOut) {
            startWindow(d);
            p.sendMessage(plugin.msg().prefixed("optout"));
        } else if (!d.introSeen) {
            d.nightPending = true;
            s.choiceShown = true;  // Mark as shown
            plugin.choiceUi().show(p, true);
        } else if (d.alwaysAsk) {
            d.nightPending = true;
            s.choiceShown = true;  // Mark as shown
            plugin.choiceUi().show(p, false);
        } else if (pref == null) {
            startWindow(d);
            p.sendMessage(plugin.msg().prefixed("no-form"));
            p.sendMessage(plugin.choiceUi().chatButtons(p));
        } else {
            Form f = pref;
            startWindow(d);
            setTonight(p, s, d, f);
            p.sendMessage(plugin.msg().prefixed("night-auto", Msg.form(f)));
            Component buttons = Component.empty();
            for (Form other : Form.monsters()) {
                if (other == f || !plugin.unlocks().owns(d, other)) continue;
                buttons = buttons.append(button("btn-switch", "/forms choose " + other.id(), Msg.form(other)))
                        .append(Component.text("  "));
            }
            buttons = buttons.append(button("btn-human", "/forms choose human"));
            p.sendMessage(buttons);
        }
        plugin.store().save(p);
    }

    private void resumeNight(Player p, Session s, PlayerData d) {
        s.resumed = true;
        Form f = Form.byId(d.nightForm);
        s.form = f == null ? Form.HUMAN : f;
        if (d.nightPending && !s.choiceShown) {
            s.choiceShown = true;  // Mark as shown to prevent spam
            plugin.choiceUi().show(p, !d.introSeen);
            return;
        }
        sync(p, s, d);
        if (s.form.isMonster()) p.sendMessage(plugin.msg().prefixed("welcome-back", Msg.form(s.form)));
    }

    private void maintain(Player p, Session s, PlayerData d) {
        sync(p, s, d);
        if (!permanentMode && d.windowEndMs > 0 && !s.lockNotified && !windowOpen(d) && !d.nightPending) {
            s.lockNotified = true;
            p.sendMessage(plugin.msg().prefixed("window-notice"));
        }
        if (s.effectsApplied) {
            plugin.passives().tick(p, s.form, d);
            updateBar(p, s, d);
        }
    }

    private void endNight(Player p, Session s, PlayerData d, boolean summary) {
        Form f = Form.byId(d.nightForm);
        if (f == null) f = Form.HUMAN;
        if (s.effectsApplied) removeEffects(p, s);
        hideBar(p, s);
        if (summary && f.isMonster()) {
            int balance = d.essence(f);
            p.sendMessage(plugin.msg().prefixed("dawn", Msg.form(f), Msg.n("kills", d.nightKills),
                    Msg.n("essence", d.nightEssence), Msg.n("balance", balance)));
            p.sendMessage(button("btn-upgrades", "/forms upgrades"));
        }
        d.nightActive = false;
        d.nightPending = false;
        s.form = Form.HUMAN;
        s.resumed = false;
        s.lockNotified = false;
        plugin.store().save(p);
    }

    // ------------------------------------------------------------------ choosing

    public boolean windowOpen(PlayerData d) {
        return !d.windowClosed && d.windowEndMs > 0 && System.currentTimeMillis() < d.windowEndMs;
    }

    private void startWindow(PlayerData d) {
        d.windowClosed = false;
        d.windowEndMs = System.currentTimeMillis() + plugin.getConfig().getLong("switch-window-seconds", 180) * 1000L;
    }

    /** Player-driven form choice (dialog, chat button or command). */
    public void choose(Player p, Form f) {
        if (permanentMode) {
            choosePermanent(p, f);
            return;
        }
        Session s = session(p);
        PlayerData d = plugin.store().get(p);
        Msg m = plugin.msg();
        if (f.isMonster() && !plugin.unlocks().owns(d, f)) {
            m.send(p, "form-locked", Msg.form(f), Msg.n("cost", plugin.unlocks().cost(f)));
            p.sendMessage(button("btn-unlock", "/forms unlock " + f.id(), Msg.form(f), Msg.n("cost", plugin.unlocks().cost(f))));
            return;
        }
        boolean live = d.nightActive && plugin.clock().isNight() && d.nightId == plugin.clock().nightId();

        if (!live) {
            if (!f.isMonster()) { m.send(p, "human-day"); return; }
            d.form = f.id();
            plugin.store().save(p);
            m.send(p, "pref-set", Msg.form(f));
            return;
        }
        if (d.nightPending) {
            d.nightPending = false;
            d.introSeen = true;
            if (f.isMonster()) d.form = f.id();
            startWindow(d);
            s.lockNotified = false;
            s.choiceShown = false;  // Allow unlock() to show updated UI if needed
            setTonight(p, s, d, f);
            m.send(p, f.isMonster() ? "became" : "now-human", Msg.form(f));
            if (f.isMonster()) {
                for (String line : plugin.getConfig().getStringList("messages.tutorial")) {
                    p.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(line));
                }
            }
            plugin.store().save(p);
            return;
        }
        if (f.id().equals(d.nightForm)) { m.send(p, "already", Msg.form(f)); return; }
        if (!windowOpen(d)) { m.send(p, "locked"); return; }
        if (f.isMonster()) d.form = f.id();
        setTonight(p, s, d, f);
        m.send(p, f.isMonster() ? "became" : "now-human", Msg.form(f));
        plugin.store().save(p);
    }

    /** Player-driven unlock of a form with Essence (dialog button, chat button or /forms unlock). */
    public void unlock(Player p, Form f) {
        Msg m = plugin.msg();
        var o = plugin.unlocks().unlock(p, f);
        switch (o.result()) {
            case OK -> {
                m.send(p, "unlocked", Msg.form(f), Msg.n("cost", o.cost()));
                PlayerData d = plugin.store().get(p);
                if (d.nightPending) {
                    // After unlocking, show updated UI with the new form available
                    plugin.choiceUi().show(p, !d.introSeen);
                } else {
                    p.sendMessage(button("btn-become", "/forms choose " + f.id(), Msg.form(f)));
                }
            }
            case ALREADY -> m.send(p, "unlock-already", Msg.form(f));
            case NOT_ENOUGH -> m.send(p, "unlock-short", Msg.form(f), Msg.n("cost", o.cost()), Msg.n("have", o.have()));
            case DISABLED -> m.send(p, "unlock-off");
            case NOT_A_FORM -> m.send(p, "unlock-already", Msg.form(f));
        }
    }

    /** Admin: force a form regardless of the window. Also unlocks it for that player. */
    public void force(Player p, Form f) {
        Session s = session(p);
        PlayerData d = plugin.store().get(p);
        plugin.unlocks().grant(d, f);
        if (permanentMode) {
            d.introSeen = true;
            d.form = f.id(); // "human" is a valid permanent form
            s.choiceShown = false;
            applyPermanent(p, s, d, f);
            plugin.store().save(p);
            return;
        }
        if (f.isMonster()) d.form = f.id();
        if (d.nightActive && plugin.clock().isNight()) {
            d.nightPending = false;
            d.introSeen = true;
            setTonight(p, s, d, f);
        }
        plugin.store().save(p);
    }

    private void setTonight(Player p, Session s, PlayerData d, Form form) {
        Form from = s.form;
        if (s.effectsApplied) removeEffects(p, s);
        s.form = form;
        d.nightForm = form.id();
        sync(p, s, d);
        Bukkit.getPluginManager().callEvent(new FormChangeEvent(p, from, form));
    }

    /** Re-apply passives after an upgrade. */
    public void refreshPassives(Player p) {
        Session s = peek(p);
        if (s != null && s.effectsApplied) plugin.passives().apply(p, s.form, plugin.store().get(p));
        if (s != null && s.skillMode) java.util.Arrays.fill(s.paneSig, null); // tiers changed: rebuild panes and weapon
    }

    // ------------------------------------------------------------------ permanent mode

    /** Whether this player still owes the free first choice (never held a permanent form). */
    public boolean firstChoicePending(PlayerData d) {
        return !d.introSeen || d.form == null;
    }

    /** Puts the player into their stored form. Anything left over from night mode is cleared. */
    private void enterPermanent(Player p, Session s, PlayerData d) {
        d.nightActive = false;
        d.nightPending = false;
        s.resumed = true;
        s.choiceShown = false;
        s.lockNotified = false;
        Form f = d.preferred(); // "human" is a valid stored form here
        if (f == null || (f.isMonster() && !plugin.unlocks().owns(d, f))) f = Form.HUMAN;
        applyPermanent(p, s, d, f);
    }

    /** Shows the free first-choice dialog once per join, in enabled worlds, to players who have no form yet. */
    private void promptFirstChoice(Player p) {
        if (!permanentMode) return;
        Session s = session(p);
        PlayerData d = plugin.store().get(p);
        if (!firstChoicePending(d) || d.optOut || s.choiceShown || p.isDead()) return;
        if (!plugin.clock().worldEnabled(p.getWorld())) return;
        s.choiceShown = true;
        plugin.choiceUi().show(p, true);
    }

    /** Makes {@code f} the form this session is in and re-syncs the effects. Fires FormChangeEvent on a change. */
    private void applyPermanent(Player p, Session s, PlayerData d, Form f) {
        Form from = s.form;
        if (from != f && s.effectsApplied) removeEffects(p, s);
        s.form = f;
        sync(p, s, d);
        if (from != f) Bukkit.getPluginManager().callEvent(new FormChangeEvent(p, from, f));
    }

    /**
     * Permanent-mode form change. The first choice is free (and only for monster forms). After that it costs
     * Essence by the target form's price tier ({@code switch.cost-by-tier}), paid from the pooled balance, and starts
     * the cooldown ({@code switch.cooldown-seconds}). Becoming human and re-selecting the current form are free.
     */
    private void choosePermanent(Player p, Form f) {
        Session s = session(p);
        PlayerData d = plugin.store().get(p);
        Msg m = plugin.msg();

        if (f.isMonster() && !plugin.unlocks().available(d, f)) {
            m.send(p, "perm-locked", Msg.form(f), Msg.n("cost", plugin.unlocks().cost(f)));
            return;
        }

        SwitchService sw = plugin.switches();
        long now = System.currentTimeMillis();
        boolean first = f.isMonster() && firstChoicePending(d);
        SwitchRules.Decision dec = sw.decide(s, d, f, first, now);
        int cost = sw.cost(f);
        switch (dec) {
            case SAME -> {
                m.send(p, "perm-already", Msg.form(f));
                return;
            }
            case COOLDOWN -> {
                m.send(p, "switch-cooldown", Msg.n("seconds", sw.secondsLeft(s, now)));
                return;
            }
            case NOT_ENOUGH -> {
                m.send(p, "switch-short", Msg.form(f), Msg.n("cost", cost), Msg.n("have", plugin.unlocks().spendable(d)));
                return;
            }
            default -> { }
        }
        // Pay before d.form changes: the worn form's Essence is spent first.
        if (dec == SwitchRules.Decision.PAY && !sw.pay(d, cost)) {
            m.send(p, "switch-short", Msg.form(f), Msg.n("cost", cost), Msg.n("have", plugin.unlocks().spendable(d)));
            return;
        }
        if (dec != SwitchRules.Decision.FIRST_FREE) sw.startCooldown(s, now);
        if (first) plugin.unlocks().grant(d, f); // the starter stays owned after switching away
        d.introSeen = true;
        d.form = f.id(); // "human" is a valid permanent form
        s.choiceShown = false;
        applyPermanent(p, s, d, f);
        if (dec == SwitchRules.Decision.PAY) m.send(p, "switch-paid", Msg.form(f), Msg.n("cost", cost));
        else m.send(p, "perm-became", Msg.form(f));
        plugin.store().save(p);
        p.saveData(); // the spent Essence and the new form must reach disk together
    }

    /** Re-reads the stored form (admin reset or data edits) and re-asks the first-choice question if needed. */
    public void reloadStoredForm(Player p) {
        if (!permanentMode) return;
        enterPermanent(p, session(p), plugin.store().get(p));
        promptFirstChoice(p);
    }

    /**
     * Called after the config was reloaded. If {@code form.mode} changed, every effect is removed and every player is
     * re-synced for the new mode. Returns true when the mode changed.
     */
    public boolean onConfigReload() {
        boolean now = readMode();
        if (now == permanentMode) return false;
        permanentMode = now;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = session(p);
            PlayerData d = plugin.store().get(p);
            if (s.effectsApplied) removeEffects(p, s); // everything off first
            // night-mode state is meaningless in permanent mode, and a stale night id must not resume an old night
            d.nightActive = false;
            d.nightPending = false;
            d.nightForm = Form.HUMAN.id();
            d.nightId = Long.MIN_VALUE;
            d.windowClosed = false;
            d.windowEndMs = 0;
            s.form = Form.HUMAN;
            s.resumed = false;
            s.choiceShown = false;
            s.lockNotified = false;
            if (permanentMode) {
                enterPermanent(p, s, d);
                promptFirstChoice(p);
            } else {
                sync(p, s, d); // human in night mode: a no-op. The next tick begins the night if it is night
            }
            plugin.store().save(p);
        }
        return true;
    }

    // ------------------------------------------------------------------ effects

    public void sync(Player p, Session s, PlayerData d) {
        // Permanent mode has no night check. Opting out of transforming still turns the form off.
        boolean timeOk = permanentMode ? !d.optOut : plugin.clock().isNight();
        boolean desired = s.form.isMonster() && timeOk
                && plugin.clock().worldEnabled(p.getWorld()) && !p.isDead();
        if (desired && !s.effectsApplied) applyEffects(p, s, d);
        else if (!desired && s.effectsApplied) removeEffects(p, s);
    }

    private void applyEffects(Player p, Session s, PlayerData d) {
        plugin.passives().apply(p, s.form, d);
        plugin.disguises().apply(p, s.form);
        s.effectsApplied = true;
        showBar(p, s);
        updateBar(p, s, d);
        p.getWorld().spawnParticle(Particle.SOUL, p.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.02);
        p.playSound(p.getLocation(), s.form == Form.LYCAN ? Sound.ENTITY_WOLF_GROWL
                : s.form == Form.FROSTLING ? Sound.ENTITY_PLAYER_HURT_FREEZE
                : s.form == Form.WRAITH ? Sound.ENTITY_PHANTOM_AMBIENT
                : s.form == Form.DRAUGR ? Sound.ENTITY_WITHER_SKELETON_AMBIENT
                : s.form == Form.HOLLOW ? Sound.ENTITY_VEX_AMBIENT
                : s.form == Form.GHOUL ? Sound.ENTITY_ZOMBIE_AMBIENT
                : s.form == Form.HARPY ? Sound.ENTITY_PHANTOM_FLAP : Sound.ENTITY_EVOKER_CAST_SPELL, 1f, 0.8f);
    }

    private void removeEffects(Player p, Session s) {
        plugin.skills().exitSkillMode(p, s); // real hotbar items back before anything else changes
        plugin.skills().endTransientStates(p, s); // Hunting Ground, Cataclysm channel, Ember Step
        plugin.passives().remove(p);
        plugin.disguises().remove(p);
        s.effectsApplied = false;
        hideBar(p, s);
    }

    // ------------------------------------------------------------------ boss bar

    private void showBar(Player p, Session s) {
        if (!plugin.getConfig().getBoolean("bossbar.enabled", true)) return;
        if (s.bar == null) s.bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        p.showBossBar(s.bar);
    }

    private void hideBar(Player p, Session s) {
        if (s.bar != null) p.hideBossBar(s.bar);
    }

    private void updateBar(Player p, Session s, PlayerData d) {
        if (s.bar == null) return;
        if (permanentMode) {
            // No countdown: the form and the Essence balance of that form. The bar stays full.
            s.bar.name(plugin.msg().raw("bossbar-permanent", Msg.form(s.form), Msg.n("essence", d.essence(s.form))));
            s.bar.progress(1f);
        } else {
            NightClock clock = plugin.clock();
            long ticks = clock.remainingTicks();
            int secs = (int) (ticks / 20);
            String time = String.format("%d:%02d", secs / 60, secs % 60);
            float prog = (float) Math.max(0.0, Math.min(1.0, ticks / (double) Math.max(1, clock.nightLength())));
            s.bar.name(plugin.msg().raw("bossbar", Msg.form(s.form), Msg.n("essence", d.nightEssence), Msg.t("time", time)));
            s.bar.progress(prog);
        }
        s.bar.color(s.form == Form.LYCAN ? BossBar.Color.RED : s.form == Form.FROSTLING ? BossBar.Color.BLUE
                : s.form == Form.WRAITH ? BossBar.Color.WHITE
                : s.form == Form.DRAUGR ? BossBar.Color.GREEN
                : s.form == Form.HOLLOW ? BossBar.Color.YELLOW
                : s.form == Form.GHOUL ? BossBar.Color.GREEN
                : s.form == Form.HARPY ? BossBar.Color.WHITE : BossBar.Color.PURPLE);
    }

    // ------------------------------------------------------------------ helpers

    public Component button(String key, String command, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... r) {
        return plugin.msg().raw(key, r).color(NamedTextColor.GOLD)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(command, NamedTextColor.GRAY)));
    }
}
