package koregous.fallen.core;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/** Passive skills: attribute modifiers, night vision, hostile-mob glow. */
public final class PassiveEffects {
    private final FallenPlugin plugin;
    private final NamespacedKey speedKey;
    private final NamespacedKey healthKey;
    private final NamespacedKey scaleKey;
    private final NamespacedKey hgSpeedKey;
    private final NamespacedKey hgAllyKey;
    private final NamespacedKey hgAttackKey;
    private final NamespacedKey hgKnockbackKey;
    private final NamespacedKey sneakKey;
    private final NamespacedKey gorgeKey;
    private final Set<UUID> lightSlowed = new HashSet<>();
    private final Set<UUID> glowed = new HashSet<>();
    private final Set<UUID> nightVision = new HashSet<>();

    public PassiveEffects(FallenPlugin plugin) {
        this.plugin = plugin;
        this.speedKey = new NamespacedKey(plugin, "form_speed");
        this.healthKey = new NamespacedKey(plugin, "form_health");
        this.scaleKey = new NamespacedKey(plugin, "form_scale");
        this.hgSpeedKey = new NamespacedKey(plugin, "hunting_ground_speed");
        this.hgAllyKey = new NamespacedKey(plugin, "hunting_ground_ally_speed");
        this.hgAttackKey = new NamespacedKey(plugin, "hunting_ground_attack_speed");
        this.hgKnockbackKey = new NamespacedKey(plugin, "hunting_ground_knockback");
        this.sneakKey = new NamespacedKey(plugin, "form_sneak_speed");
        this.gorgeKey = new NamespacedKey(plugin, "gorge_max_absorption");
    }

    public void apply(Player p, Form form, PlayerData d) {
        removeForm(p);
        Tuning t = plugin.tuning();
        switch (form) {
            case LYCAN -> {
                double speed = t.val(Skill.FERAL_INSTINCT, "speed", d.tier(Skill.FERAL_INSTINCT));
                addMod(p, Attribute.MOVEMENT_SPEED, speedKey, speed);
            }
            case FIEND -> {
                double pen = t.val(Skill.SOUL_SIPHON, "health-penalty", d.tier(Skill.SOUL_SIPHON));
                addMod(p, Attribute.MAX_HEALTH, healthKey, -pen);
            }
            case WRAITH -> {
                // fast sneak-ups: sneaking is much less of a crawl
                double sneak = t.val(Skill.VEILWALK, "sneak-speed-bonus", d.tier(Skill.VEILWALK));
                if (sneak > 0) addMod(p, Attribute.SNEAKING_SPEED, sneakKey, sneak, AttributeModifier.Operation.ADD_NUMBER);
            }
            case HOLLOW -> {
                // price: fewer hearts (3 at tier 0, fewer lost as Soulbound improves)
                double pen = t.val(Skill.SOULBOUND, "health-penalty", d.tier(Skill.SOULBOUND));
                if (pen > 0) addMod(p, Attribute.MAX_HEALTH, healthKey, -pen, AttributeModifier.Operation.ADD_NUMBER);
            }
            case HARPY -> addMod(p, Attribute.MAX_HEALTH, healthKey,
                    -t.flat(Skill.WINDBORN, "health-penalty", 4), AttributeModifier.Operation.ADD_NUMBER);
            default -> { }
        }
        double scale = plugin.getConfig().getDouble("forms.scale." + form.id(), 1.0);
        if (scale != 1.0) addMod(p, Attribute.SCALE, scaleKey, scale - 1.0);
    }

    /** Removes every modifier this plugin applies, including Hunting Ground's. */
    public void remove(Player p) {
        removeForm(p);
        removeHuntingGround(p);
        removeHuntingGroundAlly(p);
    }

    /** Hunting Ground, on the wolf while it stands in its field: faster, faster swings, harder to knock back. */
    public void applyHuntingGround(Player p) {
        Tuning t = plugin.tuning();
        addMod(p, Attribute.MOVEMENT_SPEED, hgSpeedKey, t.flat(Skill.HUNTING_GROUND, "speed-bonus", 0.20), AttributeModifier.Operation.ADD_SCALAR);
        addMod(p, Attribute.ATTACK_SPEED, hgAttackKey, t.flat(Skill.HUNTING_GROUND, "attack-speed-bonus", 0.30), AttributeModifier.Operation.ADD_SCALAR);
        addMod(p, Attribute.KNOCKBACK_RESISTANCE, hgKnockbackKey, t.flat(Skill.HUNTING_GROUND, "knockback-resistance", 0.5), AttributeModifier.Operation.ADD_NUMBER);
    }

    public void removeHuntingGround(Player p) {
        removeMod(p, Attribute.MOVEMENT_SPEED, hgSpeedKey);
        removeMod(p, Attribute.ATTACK_SPEED, hgAttackKey);
        removeMod(p, Attribute.KNOCKBACK_RESISTANCE, hgKnockbackKey);
    }

    /** An ally standing in someone's Hunting Ground is a little faster. */
    public void applyHuntingGroundAlly(Player ally, double amount) {
        if (amount <= 0) return;
        AttributeInstance inst = ally.getAttribute(Attribute.MOVEMENT_SPEED);
        if (inst == null) return;
        for (AttributeModifier m : inst.getModifiers()) {
            if (m.getKey().equals(hgAllyKey)) return; // already wearing it
        }
        addMod(ally, Attribute.MOVEMENT_SPEED, hgAllyKey, amount, AttributeModifier.Operation.ADD_SCALAR);
    }

    public void removeHuntingGroundAlly(Player ally) {
        removeMod(ally, Attribute.MOVEMENT_SPEED, hgAllyKey);
    }

    private void removeForm(Player p) {
        removeMod(p, Attribute.MOVEMENT_SPEED, speedKey);
        removeMod(p, Attribute.MAX_HEALTH, healthKey);
        removeMod(p, Attribute.SCALE, scaleKey);
        removeMod(p, Attribute.SNEAKING_SPEED, sneakKey);
        removeMod(p, Attribute.MAX_ABSORPTION, gorgeKey);
        clearLightSlow(p);
        clearRoofSlow(p);
        if (nightVision.remove(p.getUniqueId())) p.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    private void addMod(Player p, Attribute attr, NamespacedKey key, double amount) {
        addMod(p, attr, key, amount, AttributeModifier.Operation.ADD_SCALAR);
    }

    private void addMod(Player p, Attribute attr, NamespacedKey key, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        removeMod(p, attr, key);
        inst.addTransientModifier(new AttributeModifier(key, amount, op));
    }

    private void removeMod(Player p, Attribute attr, NamespacedKey key) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        for (AttributeModifier m : new HashSet<>(inst.getModifiers())) {
            if (m.getKey().equals(key)) inst.removeModifier(m);
        }
    }

    /** Called once per second while the form is active. */
    private static final Set<PotionEffectType> NEGATIVE = Set.of(
            PotionEffectType.SLOWNESS, PotionEffectType.MINING_FATIGUE, PotionEffectType.NAUSEA,
            PotionEffectType.BLINDNESS, PotionEffectType.HUNGER, PotionEffectType.WEAKNESS, PotionEffectType.POISON,
            PotionEffectType.WITHER, PotionEffectType.LEVITATION, PotionEffectType.DARKNESS, PotionEffectType.UNLUCK,
            PotionEffectType.INFESTED, PotionEffectType.OOZING, PotionEffectType.WEAVING, PotionEffectType.BAD_OMEN,
            PotionEffectType.RAID_OMEN, PotionEffectType.TRIAL_OMEN);
    private boolean bypassCleanse;

    /** Runs an action that gives the player one of their OWN negative effects (e.g. Cold Snap's root). */
    public void bypassCleanse(Runnable action) {
        bypassCleanse = true;
        try { action.run(); } finally { bypassCleanse = false; }
    }

    /** Snowing on the player (cold biome, open sky), or inside their own Winter Storm. */
    public boolean snowProtected(Player p) {
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.FROSTLING) return false;
        var cfg = plugin.getConfig();
        if (cfg.getBoolean("frostborn.storm-counts-as-snow", true) && s.stormUntil > System.currentTimeMillis()) return true;
        var loc = p.getLocation();
        var w = loc.getWorld();
        if (!w.hasStorm()) return false;
        if (loc.getBlock().getTemperature() > cfg.getDouble("frostborn.max-snow-temperature", 0.15)) return false; // rain, not snow
        if (!cfg.getBoolean("frostborn.require-open-sky", true)) return true;
        return w.getHighestBlockYAt(loc, HeightMap.MOTION_BLOCKING) < p.getEyeLocation().getBlockY();
    }

    /** Takes every negative effect off a Frostling (except their own Cold Snap root while it lasts). */
    public void cleanseNow(Player p) {
        Session s = plugin.forms().peek(p);
        boolean rooted = s != null && s.rootUntil > System.currentTimeMillis();
        for (PotionEffectType t : NEGATIVE) {
            if (rooted && t == PotionEffectType.SLOWNESS) continue;
            if (p.hasPotionEffect(t)) p.removePotionEffect(t);
        }
    }

    /** True when this effect must not land on the player right now. */
    public boolean cleanseBlocks(Player p, PotionEffectType type) {
        if (ghoulBlocks(p, type)) return true;
        return !bypassCleanse && NEGATIVE.contains(type) && snowProtected(p);
    }

    /** Ghoul (Contagion): immune to vanilla Poison, Wither and Hunger. */
    private boolean ghoulBlocks(Player p, PotionEffectType type) {
        if (!PotionEffectType.POISON.equals(type) && !PotionEffectType.WITHER.equals(type)
                && !PotionEffectType.HUNGER.equals(type)) return false;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.GHOUL) return false;
        // rotten-flesh-hunger: true lifts the Hunger immunity again (Poison and Wither stay blocked)
        return !(PotionEffectType.HUNGER.equals(type)
                && plugin.getConfig().getBoolean("skills.contagion.rotten-flesh-hunger", false));
    }

    /** Tainted Blood (Ghoul price): only the configured foods (rotten flesh, spider eye, ...) may be consumed. */
    public boolean ghoulMayConsume(org.bukkit.Material m) {
        for (String name : plugin.getConfig().getStringList("skills.contagion.allowed-food")) {
            org.bukkit.Material allowed = org.bukkit.Material.matchMaterial(name);
            if (allowed == m) return true;
        }
        return false;
    }

    /** Damage multiplier for every source of fire damage a Frostling takes. */
    public double fireVulnerability() {
        return Math.max(1.0, plugin.getConfig().getDouble("skills.frostborn.fire-damage-multiplier", 1.5));
    }

    /** Frostblade hit: Slowness from Frostborn tier 1 on. */
    public void frostbladeHit(Player p, LivingEntity victim) {
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(Skill.FROSTBORN);
        int amp = (int) plugin.tuning().val(Skill.FROSTBORN, "weapon-slow-amplifier", tier);
        if (amp < 0) return;
        int ticks = (int) (plugin.tuning().val(Skill.FROSTBORN, "weapon-slow-seconds", tier) * 20);
        PotionEffect cur = victim.getPotionEffect(PotionEffectType.SLOWNESS);
        if (cur != null && cur.getAmplifier() > amp) return;
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amp, false, true, false));
    }

    /** Claws hit: bleed for the tier's duration (damage per tick is flat). */
    public void clawsHit(Player p, LivingEntity victim) {
        PlayerData d = plugin.store().get(p);
        double secs = plugin.tuning().val(Skill.FERAL_INSTINCT, "weapon-bleed-seconds", d.tier(Skill.FERAL_INSTINCT));
        double perPulse = plugin.tuning().flat(Skill.FERAL_INSTINCT, "weapon-bleed-damage", 0.25);
        double every = plugin.tuning().flat(Skill.FERAL_INSTINCT, "weapon-bleed-interval-seconds", 1.0);
        plugin.skills().bleed().apply(p, victim, (int) Math.round(secs * 20), perPulse, (int) Math.round(every * 20));
    }

    // ------------------------------------------------------------------ Ferocity and Gorge (Lycan)

    /** 0..1: how wounded the wolf counts as. Hunting Ground sets a floor so it heals as if already hurt. */
    public double ferocity(Player p, Session s) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max == null || max.getValue() <= 0) return 0;
        double missing = 1.0 - p.getHealth() / max.getValue();
        double low = Math.min(0.95, Math.max(0, plugin.getConfig().getDouble("skills.feral_instinct.bleed-heal-low-health", 0.25)));
        double f = missing / (1.0 - low); // full ferocity once health is at or below "low"
        if (s != null && plugin.skills().huntingGround().buffed(s)) {
            f = Math.max(f, plugin.tuning().flat(Skill.HUNTING_GROUND, "ferocity-floor", 0.5));
        }
        return Math.max(0, Math.min(1, f));
    }

    /** HP a full-charge hit on a bleeding target heals: bleed-heal-min when ferocity is 0, bleed-heal-max when it is 1, capped per hit. */
    public double bleedHeal(Player p, Session s) {
        var cfg = plugin.getConfig();
        double min = cfg.getDouble("skills.feral_instinct.bleed-heal-min", 1.0);
        double max = cfg.getDouble("skills.feral_instinct.bleed-heal-max", 3.0);
        double cap = cfg.getDouble("skills.feral_instinct.bleed-heal-cap", 4.0);
        double heal = min + (max - min) * ferocity(p, s);
        return Math.max(0, cap > 0 ? Math.min(heal, cap) : heal);
    }

    private double gorgeCap(Session s) {
        if (plugin.skills().huntingGround().buffed(s)) return plugin.tuning().flat(Skill.HUNTING_GROUND, "gorge-cap", 10.0);
        return plugin.getConfig().getDouble("skills.feral_instinct.gorge-cap", 6.0);
    }

    /**
     * Heals the wolf; whatever does not fit under max health becomes Gorge (absorption) up to the cap.
     * Returns the HP gained in total (health plus Gorge), 0 if nothing changed.
     */
    public double healGorge(Player p, Session s, double amount) {
        if (amount <= 0) return 0;
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max == null) return 0;
        double toHealth = Math.max(0, Math.min(max.getValue() - p.getHealth(), amount));
        if (toHealth > 0) p.setHealth(p.getHealth() + toHealth);
        double over = amount - toHealth;
        double added = 0;
        if (over > 0 && s != null && s.form == Form.LYCAN) {
            double cap = gorgeCap(s);
            double abs = p.getAbsorptionAmount();
            s.gorge = Math.min(s.gorge, abs); // damage may have eaten into it
            added = Math.min(over, cap - s.gorge);
            if (added > 0) {
                s.gorge += added;
                // absorption is clamped to the MAX_ABSORPTION attribute (default 0), so raise it first
                addMod(p, Attribute.MAX_ABSORPTION, gorgeKey, cap, AttributeModifier.Operation.ADD_NUMBER);
                p.setAbsorptionAmount(abs + added);
                s.gorgeAt = System.currentTimeMillis();
            } else {
                added = 0;
            }
        }
        return toHealth + added;
    }

    /** Fades Gorge once the wolf has been out of combat for gorge-fade-seconds. Hunting Ground holds it. Called from tick(). */
    private void gorgeTick(Player p, Session s) {
        if (s == null || s.gorge <= 0) return;
        long now = System.currentTimeMillis();
        double abs = p.getAbsorptionAmount();
        s.gorge = Math.min(s.gorge, abs);
        if (s.gorge <= 0.01) { s.gorge = 0; removeMod(p, Attribute.MAX_ABSORPTION, gorgeKey); return; }
        if (plugin.skills().huntingGround().buffed(s)) { s.gorgeFadeAt = now; return; }
        long grace = (long) (plugin.getConfig().getDouble("skills.feral_instinct.gorge-fade-seconds", 5.0) * 1000);
        long start = Math.max(s.gorgeAt, s.lastHit) + grace;
        if (now > start) {
            double rate = plugin.getConfig().getDouble("skills.feral_instinct.gorge-fade-rate", 2.0); // HP per second
            double dt = (now - Math.max(start, s.gorgeFadeAt)) / 1000.0;
            double drop = Math.min(s.gorge, Math.max(0, dt * rate));
            p.setAbsorptionAmount(Math.max(0, abs - drop));
            s.gorge -= drop;
            if (s.gorge <= 0.01) {
                s.gorge = 0;
                removeMod(p, Attribute.MAX_ABSORPTION, gorgeKey);
            }
        }
        s.gorgeFadeAt = now;
    }

    /** Removes the absorption Gorge granted (death, quit, form change, dawn). Absorption from other sources stays. */
    public void clearGorge(Player p, Session s) {
        if (s == null) return;
        if (s.gorge > 0) p.setAbsorptionAmount(Math.max(0, p.getAbsorptionAmount() - s.gorge));
        removeMod(p, Attribute.MAX_ABSORPTION, gorgeKey);
        s.gorge = 0;
        s.gorgeAt = 0;
        s.gorgeFadeAt = 0;
    }

    /** Lycan price: Slowness while on fire. Short effect, refreshed by tick() for as long as the fire lasts. */
    private final Set<UUID> fireSlowed = new HashSet<>();

    public void fireSlow(Player p) {
        int amp = plugin.getConfig().getInt("skills.feral_instinct.fire-slow-amplifier", 0);
        int ticks = plugin.getConfig().getInt("skills.feral_instinct.fire-slow-ticks", 30);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amp, false, true, true));
        fireSlowed.add(p.getUniqueId());
    }

    private void clearFireSlow(Player p) {
        if (!fireSlowed.remove(p.getUniqueId())) return;
        PotionEffect cur = p.getPotionEffect(PotionEffectType.SLOWNESS);
        int amp = plugin.getConfig().getInt("skills.feral_instinct.fire-slow-amplifier", 0);
        // only drop the short effect we gave: a longer Slowness from a mob or a skill stays
        if (cur != null && cur.getAmplifier() == amp && cur.getDuration() <= plugin.getConfig().getInt("skills.feral_instinct.fire-slow-ticks", 30)) {
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    /** Wraith price: Slowness while standing in bright light. Short effect, refreshed by tick() while the light lasts. */
    private int lightThreshold(PlayerData d) {
        return (int) plugin.tuning().val(Skill.VEILWALK, "light-threshold", d.tier(Skill.VEILWALK));
    }

    private void lightSlow(Player p) {
        int amp = plugin.getConfig().getInt("skills.veilwalk.light-slow-amplifier", 0);
        int ticks = plugin.getConfig().getInt("skills.veilwalk.light-slow-ticks", 40);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amp, false, true, true));
        lightSlowed.add(p.getUniqueId());
    }

    private void clearLightSlow(Player p) {
        if (!lightSlowed.remove(p.getUniqueId())) return;
        PotionEffect cur = p.getPotionEffect(PotionEffectType.SLOWNESS);
        int amp = plugin.getConfig().getInt("skills.veilwalk.light-slow-amplifier", 0);
        // only drop the short effect we gave: a longer Slowness from a mob or a skill stays
        if (cur != null && cur.getAmplifier() == amp && cur.getDuration() <= plugin.getConfig().getInt("skills.veilwalk.light-slow-ticks", 40)) {
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    /** Harpy price: Slowness I under a roof. Short effect, refreshed by tick() while the roof is there. */
    private final Set<UUID> roofSlowed = new HashSet<>();
    private static final int ROOF_SLOW_TICKS = 40;

    private void roofSlow(Player p) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ROOF_SLOW_TICKS, 0, false, true, true));
        roofSlowed.add(p.getUniqueId());
    }

    private void clearRoofSlow(Player p) {
        if (!roofSlowed.remove(p.getUniqueId())) return;
        PotionEffect cur = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (cur != null && cur.getAmplifier() == 0 && cur.getDuration() <= ROOF_SLOW_TICKS) {
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    /** Light level at the Wraith's head (what a mob would see), 0..15. */
    private int lightAt(Player p) {
        return p.getEyeLocation().getBlock().getLightLevel();
    }

    public void tick(Player p, Form form, PlayerData d) {
        if (form == Form.WRAITH) {
            if (lightAt(p) >= lightThreshold(d)) lightSlow(p);
            else clearLightSlow(p);
            // mobs that had noticed the Wraith from too far away let go
            plugin.skills().wraith().dropTargets(p, plugin.getConfig().getDouble("skills.veilwalk.drop-scan-radius", 40), false);
        }
        if (form == Form.FROSTLING && snowProtected(p)) {
            // cleanse what was already on the player when the snow started
            cleanseNow(p);
        }
        if (form == Form.GHOUL) {
            // cleanse what was already on the player (the effect event only stops new ones)
            for (PotionEffectType type : new PotionEffectType[]{PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.HUNGER}) {
                if (ghoulBlocks(p, type) && p.hasPotionEffect(type)) p.removePotionEffect(type);
            }
        }
        if (form == Form.HARPY) {
            if (plugin.skills().harpy().roofed(p)) roofSlow(p);
            else clearRoofSlow(p);
        }
        if (form == Form.LYCAN) {
            gorgeTick(p, plugin.forms().peek(p));
            if (p.getFireTicks() > 0) fireSlow(p);
            else clearFireSlow(p);
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 600, 0, false, false, false));
            nightVision.add(p.getUniqueId());
        }
    }

    /** Flat damage added on top of the held weapon's hit. */
    public double clawBonus(PlayerData d) {
        return plugin.tuning().val(Skill.FERAL_INSTINCT, "claw-bonus", d.tier(Skill.FERAL_INSTINCT));
    }

    /** Minimum total damage of a full-charge hit, so bare hands are not useless. */
    public double clawFloor(PlayerData d) {
        return plugin.tuning().val(Skill.FERAL_INSTINCT, "claw-floor", d.tier(Skill.FERAL_INSTINCT));
    }

    public void updateGlow(Collection<Player> lycans) {
        Set<UUID> desired = new HashSet<>();
        // The always-on glow moved to Hunter's Howl (a potion effect on the enemies). This only removes glow set by older builds.
        Iterator<UUID> it = glowed.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            if (desired.contains(id)) continue;
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.setGlowing(false);
            it.remove();
        }
    }

    public void clearGlow() {
        for (UUID id : glowed) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.setGlowing(false);
        }
        glowed.clear();
    }
}
