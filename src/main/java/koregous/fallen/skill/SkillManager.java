package koregous.fallen.skill;

import koregous.fallen.form.lycan.BleedManager;
import koregous.fallen.form.fiend.CataclysmSkill;
import koregous.fallen.form.hollow.HollowManager;
import koregous.fallen.form.wraith.WraithManager;
import koregous.fallen.form.ghoul.VenomManager;
import koregous.fallen.form.lycan.HuntingGroundSkill;
import koregous.fallen.form.fiend.InfernalOrb;
import koregous.fallen.form.draugr.DraugrManager;
import koregous.fallen.FallenPlugin;
import koregous.fallen.api.RestrictionProvider;
import koregous.fallen.api.SkillCastEvent;
import koregous.fallen.form.FormModule;
import koregous.fallen.form.draugr.DraugrModule;
import koregous.fallen.form.fiend.FiendModule;
import koregous.fallen.form.frostling.FrostlingModule;
import koregous.fallen.form.ghoul.GhoulModule;
import koregous.fallen.form.harpy.HarpyModule;
import koregous.fallen.form.hollow.HollowModule;
import koregous.fallen.form.lycan.LycanModule;
import koregous.fallen.form.wraith.WraithModule;
import koregous.fallen.core.Msg;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Skill bar mode, cooldowns/charges, casting. */
public final class SkillManager {
    private final FallenPlugin plugin;
    private final EnumMap<Skill, ActiveSkill> executors = new EnumMap<>(Skill.class);
    private boolean dealing;
    /** One module per form: skills, managers and every form-specific hook of the shared pipeline. */
    private final EnumMap<Form, FormModule> modules = new EnumMap<>(Form.class);
    private LycanModule lycan;
    private FiendModule fiend;
    private WraithModule wraith;
    private DraugrModule draugr;
    private HollowModule hollow;
    private GhoulModule ghoul;
    private FrostlingModule frostling;
    private HarpyModule harpy;

    public SkillManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() {
        lycan = new LycanModule(plugin);
        fiend = new FiendModule(plugin);
        wraith = new WraithModule(plugin);
        draugr = new DraugrModule(plugin);
        hollow = new HollowModule(plugin);
        ghoul = new GhoulModule(plugin);
        frostling = new FrostlingModule(plugin);
        harpy = new HarpyModule(plugin);
        // Registry: the only place that names every form. Order = start order = abort order.
        for (FormModule m : new FormModule[]{lycan, fiend, frostling, wraith, draugr, hollow, ghoul, harpy}) {
            modules.put(m.form(), m);
            m.start(executors);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::hud, 10L, 4L);
    }

    public boolean isDealing() { return dealing; }

    public HuntingGroundSkill huntingGround() { return lycan.huntingGround(); }
    public koregous.fallen.form.lycan.HuntersHowlSkill huntersHowl() { return lycan.huntersHowl(); }
    public CataclysmSkill cataclysm() { return fiend.cataclysm(); }
    public koregous.fallen.form.fiend.HexboltSkill hexbolt() { return fiend.hexbolt(); }
    public InfernalOrb orb() { return fiend.orb(); }
    public koregous.fallen.form.harpy.HarpyManager harpy() { return harpy.manager(); }
    public koregous.fallen.form.harpy.SkyfallSkill skyfall() { return harpy.skyfall(); }
    public BleedManager bleed() { return lycan.bleed(); }
    public WraithManager wraith() { return wraith.manager(); }
    public DraugrManager draugr() { return draugr.manager(); }
    public HollowManager hollow() { return hollow.manager(); }
    public VenomManager venom() { return ghoul.venom(); }
    public koregous.fallen.form.frostling.ChillManager chill() { return frostling.chill(); }
    public koregous.fallen.form.frostling.ColdSnapSkill coldSnap() { return frostling.coldSnap(); }

    /** The module for a form, or null for forms without one. */
    public FormModule module(Form f) { return modules.get(f); }
    private FormModule mod(Form f) { return modules.get(f); }

    /** Ultimates are flagged in config (skills.<id>.ultimate) and need full Frenzy to cast. */
    public boolean isUltimate(Skill sk) {
        return plugin.getConfig().getBoolean("skills." + sk.id() + ".ultimate", false);
    }

    // ------------------------------------------------------------------ damage helpers

    /** Damage credited to the caster (kills give Essence). Skips the Lycan claw override. */
    public void deal(Player caster, Skill skill, LivingEntity target, double amount) {
        touch(caster, skill, target);
        amount *= huntersHowl().markMultiplier(caster, target); // Hunter's Howl tier 3: marked enemies take extra damage from this wolf
        dealing = true;
        try {
            target.damage(amount, caster);
        } finally {
            dealing = false;
        }
        if (plugin.targeting().isTarget(caster, target) && !skill.isPassive()) {
            plugin.stagger().damageNumber(caster, target, amount, net.kyori.adventure.text.format.NamedTextColor.GOLD, true);
            // only direct skill hits break poise, not damage-over-time pulses (those come through here too with small amounts)
            if (amount >= plugin.getConfig().getDouble("stagger.skill-min-damage", 3)) {
                plugin.stagger().hit(caster, target, plugin.stagger().skillPoise(skill));
            }
        }
    }

    public void touch(Player caster, Skill skill, Entity target) {
        if (plugin.dummies().isDummy(target)) plugin.dummies().notifyHit(caster, skill, target);
    }

    // ------------------------------------------------------------------ skill mode

    private boolean usable(Player p, Session s) {
        return s != null && s.effectsApplied && s.form.isMonster() && !p.isDead()
                && p.getGameMode() != GameMode.SPECTATOR;
    }

    /** Shift + Space: swaps the hotbar into skill mode and back. Debounced so a held combo cannot flicker it. */
    public void toggleSkillMode(Player p) {
        Session s = plugin.forms().peek(p);
        if (!usable(p, s)) return;
        long now = System.currentTimeMillis();
        if (now - s.toggleAt < plugin.getConfig().getLong("controls.toggle-cooldown-ms", 400)) return;
        s.toggleAt = now;
        plugin.hotbar().toggle(p, s);
    }

    /** Leaves skill mode and puts the player's real items back. */
    public void exitSkillMode(Player p, Session s) {
        plugin.hotbar().exit(p, s, true);
    }

    private boolean isRestricted(Player p) {
        RestrictionProvider rp = plugin.api().restrictions();
        return rp != null && rp.isCastingRestricted(p);
    }

    // ------------------------------------------------------------------ pane status

    public enum State { READY, COOLDOWN, LOCKED }

    /** What one skill pane shows. note is the lore line; remaining is seconds left on a cooldown. */
    public record SlotStatus(State state, double remaining, String note, boolean ultimate) {
        String signature() { return state + "|" + (int) Math.ceil(remaining) + "|" + note + "|" + ultimate; }
    }

    /**
     * Locked (gray) = nothing in the slot, or an ultimate while Frenzy is not full. Cooldown (red) wins over locked
     * so a spent ultimate shows its timer. Also keeps the charges/ready-ping bookkeeping current.
     */
    public SlotStatus slotStatus(Player p, Session s, PlayerData d, Skill sk, long now) {
        if (sk == null) return new SlotStatus(State.LOCKED, 0, "Nothing here", false);
        boolean ult = isUltimate(sk);
        int tier = d.tier(sk);
        int max = plugin.tuning().maxCharges(sk, tier);
        Session.Cd cd = s.cd(sk);
        refresh(cd, max, cooldownMs(s, sk, tier, now), now);
        if (cd.charges <= 0 || cd.held) cd.wasEmpty = true;
        else if (cd.wasEmpty) { // came off cooldown: quiet ping so you can look at the fight, not the hotbar
            cd.wasEmpty = false;
            if (plugin.getConfig().getBoolean("feedback.ready-ping", true)) {
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.35f, ult ? 1.9f : 1.5f);
            }
        }
        FormModule fm = mod(s.form);
        if (fm != null) {
            SlotStatus override = fm.slotStatus(sk, s, cd, now, ult);
            if (override != null) return override;
        }
        if (cd.charges <= 0) {
            double rem = Math.max(0, (cd.rechargeEndMs - now) / 1000.0);
            return new SlotStatus(State.COOLDOWN, rem, String.format(Locale.ROOT, "Recharging %.0fs", Math.ceil(rem)), ult);
        }
        if (ult && frenzyNow(s, now) < frenzyMax()) return new SlotStatus(State.LOCKED, 0, "Needs full Frenzy", true);
        String note = max > 1 ? "Ready x" + cd.charges : "Ready";
        if (sk == Skill.HELLCIRCLE && s.emberStepUntil > now) note = "Recast: Ember Step";
        return new SlotStatus(State.READY, 0, note, ult);
    }

    // ------------------------------------------------------------------ casting

    /** slot is 1-based (hotbar key 1..3). */
    public void tryCast(Player p, int slot) {
        Session s = plugin.forms().session(p);
        if (!usable(p, s)) return;
        PlayerData d = plugin.store().get(p);
        long now = System.currentTimeMillis();

        Skill sk = Skill.active(s.form, slot);
        if (sk == null) {
            p.sendActionBar(plugin.msg().raw("skill-empty"));
            return;
        }
        if (isRestricted(p)) {
            p.sendActionBar(plugin.msg().raw("skill-restricted"));
            return;
        }
        if (now < s.globalCdEnd) return;
        if (s.channelUntil > now || s.hexChargeUntil > now || s.snapChargeUntil > now || s.skyfallUntil > now || (s.braceUntil > now && sk != Skill.GRAVE_SLAM && sk != Skill.SAVAGE_LEAP)) {
            p.sendActionBar(plugin.msg().raw("skill-channeling"));
            return;
        }

        FormModule castMod = mod(s.form);
        if (castMod != null && castMod.preCast(p, s, sk, now)) return;

        int tier = d.tier(sk);

        // Ultimates need a full Frenzy bar. Refused casts cost nothing.
        if (isUltimate(sk) && frenzyNow(s, now) < frenzyMax()) {
            p.sendActionBar(plugin.msg().raw("skill-needs-frenzy"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            return;
        }

        int max = plugin.tuning().maxCharges(sk, tier);
        long cdMs = cooldownMs(s, sk, tier, now);
        Session.Cd cd = s.cd(sk);
        refresh(cd, max, cdMs, now);
        if (cd.charges <= 0) {
            if (cd.held) {
                p.sendActionBar(plugin.msg().raw("skill-active", Msg.t("skill", sk.display())));
                return;
            }
            double rem = Math.max(0, (cd.rechargeEndMs - now) / 1000.0);
            p.sendActionBar(plugin.msg().raw("skill-recharging", Msg.t("skill", sk.display()),
                    Msg.t("time", String.format(Locale.ROOT, "%.1f", rem))));
            return;
        }
        SkillCastEvent ev = new SkillCastEvent(p, sk, tier);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) return;

        cd.charges--;
        if (cd.rechargeEndMs == 0) cd.rechargeEndMs = now + cdMs;
        cd.lastCdMs = cdMs;
        s.globalCdEnd = now + plugin.getConfig().getLong("controls.global-cooldown-ms", 250);
        s.lastCast = sk;

        // The skill decides when the Frenzy is actually spent (commit on hit, or on cast if it always resolves).
        FrenzyTicket ticket = new FrenzyTicket(this, p, frenzyNow(s, now));
        executors.get(sk).cast(p, d, tier, d.choice(sk), ticket);
        plugin.milestones().grant(p, "use_skill_" + slot);
        if (s.skillMode) plugin.hotbar().refresh(p, s, now); // panes react at once, not on the next tick
    }

    /** Cooldown in ms, with any form-specific multiplier (e.g. Hunting Ground's Savage Leap discount) applied. */
    private long cooldownMs(Session s, Skill sk, int tier, long now) {
        double v = plugin.tuning().val(sk, "cooldown", tier);
        FormModule fm = s != null ? mod(s.form) : null;
        if (fm != null) v *= fm.cooldownMultiplier(s, sk, now);
        return (long) (v * 1000);
    }

    /** Pauses a skill's cooldown until {@link #releaseHold} (used by Hunting Ground: the cooldown starts when it ends). */
    public void holdCooldown(Player p, Skill sk) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        Session.Cd cd = s.cd(sk);
        cd.held = true;
        cd.charges = 0;
        cd.rechargeEndMs = Long.MAX_VALUE / 4;
    }

    /** Ends a hold and starts the full cooldown from now. */
    public void releaseHold(Player p, Session s, Skill sk) {
        if (s == null) return;
        Session.Cd cd = s.cd(sk);
        if (!cd.held) return;
        long now = System.currentTimeMillis();
        int tier = plugin.store().get(p).tier(sk);
        long cdMs = cooldownMs(s, sk, tier, now);
        cd.held = false;
        cd.charges = 0;
        cd.rechargeEndMs = now + cdMs;
        cd.lastCdMs = cdMs;
    }

    /** Called when the transformation ends or the player dies: stops every timed ultimate state without rewards. */
    public void endTransientStates(Player p, Session s) {
        if (s == null) return;
        plugin.passives().clearGorge(p, s); // Gorge never outlives the form (also covers death and quit)
        for (FormModule m : modules.values()) m.abort(p, s);
        s.rootUntil = 0;
        s.emberStepUntil = 0;
        s.emberStepCenter = null;
    }

    private void refresh(Session.Cd cd, int max, long cdMs, long now) {
        if (cd.held) return;
        if (cd.charges < 0) {
            cd.charges = max;
            cd.rechargeEndMs = 0;
            return;
        }
        if (cd.charges > max) cd.charges = max;
        while (cd.charges < max && cd.rechargeEndMs > 0 && now >= cd.rechargeEndMs) {
            cd.charges++;
            cd.rechargeEndMs = cd.charges < max ? cd.rechargeEndMs + cdMs : 0;
        }
        if (cd.charges >= max) cd.rechargeEndMs = 0;
        else if (cd.rechargeEndMs == 0) cd.rechargeEndMs = now + cdMs;
    }

    // ------------------------------------------------------------------ Frenzy

    public int frenzyMax() { return Math.max(1, plugin.getConfig().getInt("frenzy.max", 6)); }

    /** Current stacks, after decay. Reset when the form changes. */
    private int frenzyNow(Session s, long now) {
        if (s.frenzy <= 0) return 0;
        long decay = (long) (plugin.getConfig().getDouble("frenzy.decay-seconds", 6) * 1000);
        if (s.frenzyForm != s.form || (decay > 0 && now - s.frenzyAt > decay)) s.frenzy = 0;
        return s.frenzy;
    }

    public int frenzy(Player p) {
        Session s = plugin.forms().peek(p);
        return s == null ? 0 : frenzyNow(s, System.currentTimeMillis());
    }

    public void addFrenzy(Player p, int n) {
        Session s = plugin.forms().peek(p);
        if (s == null || n <= 0 || !s.effectsApplied || !s.form.isMonster()) return;
        long now = System.currentTimeMillis();
        FormModule fm = mod(s.form);
        if (fm != null) {
            n = fm.frenzyGain(s, n, now);
            if (n <= 0) return;
        }
        int cur = frenzyNow(s, now);
        int max = frenzyMax();
        s.frenzy = Math.min(max, cur + n);
        s.frenzyAt = now;
        s.frenzyForm = s.form;
        if (cur < max && s.frenzy >= max) primed(p, s);
    }

    /** Frenzy just reached its maximum: the ultimate is castable. Fires once per fill, not on every extra gain. */
    private void primed(Player p, Session s) {
        Location loc = p.getLocation();
        World w = p.getWorld();
        w.playSound(loc, primeSound(s.form), 0.7f, 1.6f);
        Location chest = loc.clone().add(0, 1, 0);
        w.spawnParticle(Particle.CRIT, chest, 30, 0.5, 0.7, 0.5, 0.3);
        w.spawnParticle(accentParticle(s.form), chest, 20, 0.4, 0.6, 0.4, 0.05);
        if (!hasUltimate(s.form)) return; // nothing to announce: Frostling's Frenzy is only spent on damage
        Component line = plugin.msg().raw("primed", Msg.t("button", ultimateKeyLabel(s.form)));
        flash(s, line, 2500);
        p.sendActionBar(line);
    }

    private static Sound primeSound(Form f) {
        return switch (f) {
            case LYCAN -> Sound.ENTITY_WOLF_GROWL;
            case FROSTLING -> Sound.BLOCK_AMETHYST_BLOCK_CHIME;
            case WRAITH -> Sound.ENTITY_PHANTOM_AMBIENT;
            case DRAUGR -> Sound.ENTITY_WITHER_SKELETON_AMBIENT;
            case HOLLOW -> Sound.ENTITY_VEX_AMBIENT;
            case GHOUL -> Sound.ENTITY_ZOMBIE_AMBIENT;
            case HARPY -> Sound.ENTITY_PHANTOM_FLAP;
            default -> Sound.ENTITY_EVOKER_CAST_SPELL;
        };
    }

    private static Particle accentParticle(Form f) {
        return switch (f) {
            case LYCAN -> Particle.FLAME;
            case FROSTLING -> Particle.SNOWFLAKE;
            case WRAITH -> Particle.SQUID_INK;
            case DRAUGR -> Particle.SOUL;
            case HOLLOW -> Particle.SCULK_SOUL;
            case GHOUL -> Particle.HAPPY_VILLAGER;
            case HARPY -> Particle.END_ROD;
            default -> Particle.SOUL_FIRE_FLAME;
        };
    }

    private static Color auraColor(Form f) {
        return switch (f) {
            case LYCAN -> Color.fromRGB(190, 20, 20);
            case FROSTLING -> Color.fromRGB(120, 200, 255);
            case WRAITH -> Color.fromRGB(40, 20, 70);
            case DRAUGR -> Color.fromRGB(70, 140, 140);
            case HOLLOW -> Color.fromRGB(201, 179, 126);
            case GHOUL -> Color.fromRGB(127, 160, 42);
            case HARPY -> Color.fromRGB(242, 235, 184);
            default -> Color.fromRGB(130, 30, 190);
        };
    }

    private boolean hasUltimate(Form f) {
        for (int slot = 1; slot <= 3; slot++) {
            Skill sk = Skill.active(f, slot);
            if (sk != null && isUltimate(sk)) return true;
        }
        return false;
    }

    private String ultimateKeyLabel(Form f) {
        for (int slot = 1; slot <= 3; slot++) {
            Skill sk = Skill.active(f, slot);
            if (sk != null && isUltimate(sk)) return String.valueOf(slot);
        }
        return "3";
    }

    /** Called by a skill when it lands: removes the stacks the cast was offered. */
    public void spendFrenzy(Player p, int n) {
        Session s = plugin.forms().peek(p);
        if (s == null || n <= 0) return;
        int cur = frenzyNow(s, System.currentTimeMillis());
        s.frenzy = Math.max(0, cur - n);
        flash(s, Component.text("Frenzy x" + n + " unleashed", NamedTextColor.DARK_RED), 1500);
    }

    /** The next melee swing counts as fully charged (called when a skill lands, so skills do not break the rhythm). */
    public void grantFullCharge(Player p) {
        Session s = plugin.forms().peek(p);
        if (s != null) s.grantFullCharge(System.currentTimeMillis());
    }

    /** True if the target is bleeding from any source (Claws, Savage Leap, Eclipse, or the Frenzy claw threshold). */
    public boolean isBleeding(Entity target) {
        if (!(target instanceof LivingEntity le)) return false;
        return lycan.bleed().isBleeding(le);
    }

    /** Frenzy threshold: claw hits make the target bleed (a BleedManager bleed, so Ferocity and Rend see it). */
    public void clawBleed(Player p, Entity target) {
        if (!(target instanceof LivingEntity le)) return;
        var cfg = plugin.getConfig();
        int pulses = Math.max(1, cfg.getInt("frenzy.thresholds.lycan-bleed.pulses", 2));
        double dmg = cfg.getDouble("frenzy.thresholds.lycan-bleed.damage", 1.0);
        lycan.bleed().apply(p, le, pulses * 20, dmg, 20);
    }

    /** Like deal(), without the training-dummy checkmark (passive effects are not skills to be ticked off). */
    public void dealQuiet(Player caster, LivingEntity target, double amount) {
        dealing = true;
        try {
            target.damage(amount, caster);
        } finally {
            dealing = false;
        }
    }

    public void flash(Session s, Component text, long ms) {
        s.actionText = text;
        s.actionUntil = System.currentTimeMillis() + ms;
    }

    // ------------------------------------------------------------------ attack charge

    /**
     * Attack charge 0..1 for the melee hit being handled, the way vanilla reads it (swing time against attack
     * speed). Own timer, because by the time the damage event fires the server may already have reset its own.
     */
    public double chargeScale(Player p, Session s) {
        long now = System.currentTimeMillis();
        long ref = s.hitReference(now);
        AttributeInstance sp = p.getAttribute(Attribute.ATTACK_SPEED);
        double speed = sp == null ? 4.0 : Math.max(0.1, sp.getValue());
        double period = 20.0 / speed;
        double ticks = (now - ref) / 50.0;
        return Math.max(0.0, Math.min(1.0, (ticks + 0.5) / period));
    }

    // ------------------------------------------------------------------ kill chains

    /** Seconds off a running cooldown. Returns false if the skill was not recharging. */
    public boolean reduceCooldown(Player p, Skill sk, double seconds) {
        Session s = plugin.forms().peek(p);
        if (s == null || seconds <= 0) return false;
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(sk);
        int max = plugin.tuning().maxCharges(sk, tier);
        long now = System.currentTimeMillis();
        long cdMs = cooldownMs(s, sk, tier, now);
        Session.Cd cd = s.cd(sk);
        if (cd.held) return false;
        refresh(cd, max, cdMs, now);
        if (cd.charges >= max) return false;
        cd.rechargeEndMs -= (long) (seconds * 1000);
        refresh(cd, max, cdMs, now);
        return true;
    }

    /** Gives back one charge immediately. Returns false if the skill was already full. */
    public boolean refundCharge(Player p, Skill sk) {
        Session s = plugin.forms().peek(p);
        if (s == null) return false;
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(sk);
        int max = plugin.tuning().maxCharges(sk, tier);
        long now = System.currentTimeMillis();
        long cdMs = cooldownMs(s, sk, tier, now);
        Session.Cd cd = s.cd(sk);
        if (cd.held) return false;
        refresh(cd, max, cdMs, now);
        if (cd.charges >= max) return false;
        cd.charges++;
        if (cd.charges >= max) cd.rechargeEndMs = 0;
        return true;
    }

    /**
     * A full-charge melee hit landed on a valid target: shaves a little off each skill's cooldown
     * (config {@code hit-chain:}). Only full-charge hits count, so spam-clicking gains nothing.
     */
    public void onHit(Player p, Session s) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("hit-chain.enabled", true)) return;
        String root = "hit-chain." + s.form.id() + ".";
        FormModule fm = mod(s.form);
        double mult = fm != null ? fm.hitChainMultiplier(s, System.currentTimeMillis()) : 1.0;
        for (Skill sk : Skill.forForm(s.form)) {
            if (!sk.isActive()) continue;
            double sec = cfg.getDouble(root + sk.id() + "-seconds", 0) * mult;
            if (sec > 0) reduceCooldown(p, sk, sec);
        }
    }

    /**
     * A transformed player killed a hostile. Feeds the kill chain: Frenzy, shorter cooldowns, and for a Fiend a
     * full Hexfire refund when the kill was a marked enemy. wasMarked must be read before the mark is removed.
     */
    public void onKill(Player killer, LivingEntity victim, boolean wasMarked) {
        Session s = plugin.forms().peek(killer);
        if (s == null || !s.effectsApplied || !s.form.isMonster()) return;
        if (!(victim instanceof Enemy) || plugin.targeting().isImp(victim)) return;
        long nowMs = System.currentTimeMillis();
        FormModule fm = mod(s.form);
        if (fm != null) fm.onKillPre(killer, s, nowMs);
        if (s.channelUntil > nowMs) s.channelKilled = true; // Cataclysm tier 3: a kill during the channel refunds cooldown
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("kill-chain.enabled", true)) return;

        boolean chained = false;
        String root = "kill-chain." + s.form.id() + ".";
        for (Skill sk : Skill.forForm(s.form)) {
            if (!sk.isActive()) continue;
            double sec = cfg.getDouble(root + sk.id() + "-seconds", 0);
            if (sec > 0 && reduceCooldown(killer, sk, sec)) chained = true;
        }
        addFrenzy(killer, cfg.getInt("kill-chain.frenzy", 1));
        if (fm != null && fm.onKillPost(killer, s, nowMs, wasMarked)) chained = true;
        if (chained) {
            if (s.actionText == null || System.currentTimeMillis() >= s.actionUntil) {
                flash(s, Component.text("Kill chain", NamedTextColor.GOLD), 1500);
            }
            killer.playSound(killer.getLocation(), org.bukkit.Sound.ENTITY_ARROW_HIT_PLAYER, 0.6f, 1.8f);
        }
    }

    // ------------------------------------------------------------------ HUD

    /** Runs every 4 ticks: aura, cooldown bookkeeping, hotbar panes (skill mode), flash text, XP-bar cooldown. */
    private void hud() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = plugin.forms().peek(p);
            if (s == null) continue;
            if (!usable(p, s)) {
                if (s.skillMode || s.xpModified) exitSkillMode(p, s);
                continue;
            }
            aura(p, s, now);
            PlayerData d = plugin.store().get(p);
            if (s.skillMode) plugin.hotbar().refresh(p, s, now);
            else for (int slot = 1; slot <= 3; slot++) { // keeps ready pings working outside skill mode
                Skill sk = Skill.active(s.form, slot);
                if (sk != null) slotStatus(p, s, d, sk, now);
            }
            if (s.actionText != null && now < s.actionUntil) p.sendActionBar(s.actionText);
            else {
                FormModule fm = mod(s.form);
                Component line = fm != null ? fm.hudLine(p, s, now) : null;
                if (line != null) p.sendActionBar(line);
            }
            xpCooldown(p, s, now);
        }
    }

    private void xpCooldown(Player p, Session s, long now) {
        if (!s.skillMode || !plugin.getConfig().getBoolean("controls.xp-bar-cooldown", true) || s.lastCast == null) return;
        Session.Cd cd = s.cd(s.lastCast);
        if (cd.charges == 0 && cd.lastCdMs > 0) {
            float prog = 1f - (float) Math.max(0, cd.rechargeEndMs - now) / cd.lastCdMs;
            p.sendExperienceChange(Math.max(0f, Math.min(0.999f, prog)), 0);
            s.xpModified = true;
        } else if (s.xpModified) {
            p.sendExperienceChange(p.getExp(), p.getLevel());
            s.xpModified = false;
        }
    }

    /** Particles that grow with Frenzy, so everyone nearby can read how charged a transformed player is. */
    private void aura(Player p, Session s, long now) {
        if (!plugin.getConfig().getBoolean("feedback.frenzy-aura", true)) return;
        int fz = frenzyNow(s, now);
        if (fz <= 0) return;
        FormModule fm = mod(s.form);
        if (fm != null && fm.auraSuppressed(s, now)) return;
        Location chest = p.getLocation().add(0, 1, 0);
        World w = p.getWorld();
        w.spawnParticle(Particle.DUST, chest, fz * 2, 0.45, 0.7, 0.45, 0, new Particle.DustOptions(auraColor(s.form), 1.0f));
        if (fz >= frenzyMax()) w.spawnParticle(accentParticle(s.form), chest, 3, 0.35, 0.6, 0.35, 0.01);
    }

    /** True while flash text owns the action bar for a transformed player. */
    public boolean hudShowing(Session s) {
        return s != null && s.effectsApplied && s.form.isMonster();
    }
}
