package koregous.fallen.form.ghoul;

import koregous.fallen.form.frostling.FrostEffects;
import koregous.fallen.form.lycan.BleedManager;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Bukkit;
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
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Ghoul's Venom: a damage over time built from stacks, modelled on {@link BleedManager}. One record per target.
 * Every stack adds damage per pulse, the pulses come faster the more stacks there are, and the longer a target stays
 * continuously poisoned the harder it is hit (Virulence). Pulses take health directly (no armor, no hurt flash, no
 * poise); a lethal pulse goes through {@code dealQuiet} so the kill and its Essence are credited to the Ghoul.
 *
 * <p>Also owns Rot Fields (left by enemies that die badly poisoned) and the Toxic Vial field. Both are particles
 * only, so there is nothing to grief or restore.
 */
public final class VenomManager {
    static final Color GREEN = Color.fromRGB(127, 160, 42);
    static final Color ROT = Color.fromRGB(78, 105, 24);
    static final Particle.DustOptions VENOM_DUST = new Particle.DustOptions(GREEN, 1.1f);
    static final Particle.DustOptions ROT_DUST = new Particle.DustOptions(ROT, 1.3f);
    private static final TextColor HUD_GREEN = TextColor.color(0x7FA02A);

    private static final class Venom {
        Player source;
        final LivingEntity target;
        int stacks;
        long expireTick;
        long nextPulse;
        /** Ticks spent continuously poisoned (Blight makes them count double). Resets when the Venom fully expires. */
        long virulence;
        /** The target counts as inside a Blight zone until this tick. */
        long blightUntil;
        /** Pestilence 2B: this enemy leaves a Rot Field when it dies, whatever its stacks. */
        boolean carrier;
        /** Pestilence tier 3: keeps passing a stack to its neighbors until spreadUntil. */
        long spreadUntil;
        long spreadNext;

        Venom(Player source, LivingEntity target) {
            this.source = source;
            this.target = target;
        }
    }

    private static final class Field {
        final Player owner;
        final Location center;
        final double radius;
        final long endTick;
        final boolean rot;
        final boolean weakness;
        long nextStack;

        Field(Player owner, Location center, double radius, long endTick, boolean rot, boolean weakness) {
            this.owner = owner;
            this.center = center;
            this.radius = radius;
            this.endTick = endTick;
            this.rot = rot;
            this.weakness = weakness;
        }
    }

    private final FallenPlugin plugin;
    private final Map<UUID, Venom> records = new HashMap<>();
    private final List<Field> fields = new ArrayList<>();
    private final Map<UUID, Deque<Field>> rotFields = new HashMap<>();
    private BukkitTask task;
    private long tick;
    private int blightVirulence = 2;

    public VenomManager(FallenPlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ helpers

    private boolean isGhoul(Player p) {
        Session s = plugin.forms().peek(p);
        return s != null && s.effectsApplied && s.form == Form.GHOUL;
    }

    /** A Contagion number, at the Ghoul's current Contagion tier. */
    private double c(Player p, String key) {
        return plugin.tuning().val(Skill.CONTAGION, key, plugin.store().get(p).tier(Skill.CONTAGION));
    }

    private void ensureTask() {
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::run, 1L, 1L);
    }

    private void heal(Player p, double amount) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max == null || amount <= 0 || p.isDead()) return;
        p.setHealth(Math.min(max.getValue(), p.getHealth() + amount));
    }

    /** Slowness that never weakens a stronger slow (Stagger's) the target already has. */
    public static void slow(LivingEntity e, int ticks, int amplifier) {
        PotionEffect cur = e.getPotionEffect(PotionEffectType.SLOWNESS);
        if (cur != null && cur.getAmplifier() > amplifier && cur.getDuration() >= ticks) return;
        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amplifier, false, true, false));
    }

    private static void weaken(LivingEntity e, int ticks, int amplifier) {
        PotionEffect cur = e.getPotionEffect(PotionEffectType.WEAKNESS);
        if (cur != null && cur.getAmplifier() > amplifier && cur.getDuration() >= ticks) return;
        e.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ticks, amplifier, false, true, false));
    }

    // ------------------------------------------------------------------ queries

    public int stacksOf(Entity e) {
        Venom v = e == null ? null : records.get(e.getUniqueId());
        return v == null ? 0 : v.stacks;
    }

    public boolean isPoisoned(Entity e) { return stacksOf(e) > 0; }

    // ------------------------------------------------------------------ stacks

    /** Stack cap for this target: Contagion's, or Blight's Plague cap inside the zone. */
    private int capFor(Player src, LivingEntity target) {
        int cap = (int) c(src, "stack-cap");
        Session s = plugin.forms().peek(src);
        if (s != null && s.blightUntil > System.currentTimeMillis() && s.blightTier >= 2 && s.blightChoice == 1
                && s.blightRadius > 0 && target.getWorld().equals(src.getWorld())
                && target.getLocation().distanceSquared(src.getLocation()) <= s.blightRadius * s.blightRadius) {
            cap = Math.max(cap, (int) plugin.tuning().flat(Skill.BLIGHT, "branch-a-stack-cap", 20));
        }
        return cap;
    }

    /**
     * Adds Venom stacks. Returns the target's stacks afterwards, or 0 if nothing was applied (not a Ghoul, or not a
     * valid target). via is the skill that caused it (for the training dummy checkmark), or null.
     */
    public int addStacks(Player src, LivingEntity target, int n, Skill via) {
        if (n <= 0 || src == null || target == null || !src.isOnline() || !isGhoul(src)) return 0;
        if (!plugin.targeting().isTarget(src, target)) return 0;
        if (via != null) plugin.skills().touch(src, via, target);
        int cap = Math.max(1, capFor(src, target));
        int duration = Math.max(1, (int) Math.round(c(src, "venom-seconds") * 20));
        Venom v = records.get(target.getUniqueId());
        if (v == null) {
            v = new Venom(src, target);
            v.stacks = Math.min(cap, n);
            v.nextPulse = tick + intervalTicks(src, v);
            records.put(target.getUniqueId(), v);
        } else {
            v.source = src;
            // never trims stacks that are already above the cap (a Plague zone that ended), never adds past it
            v.stacks = Math.min(Math.max(cap, v.stacks), v.stacks + n);
            v.nextPulse = Math.min(v.nextPulse, tick + intervalTicks(src, v));
        }
        v.expireTick = tick + duration;
        ensureTask();
        target.getWorld().spawnParticle(Particle.DUST, target.getLocation().add(0, target.getHeight() * 0.6, 0),
                4, 0.2, 0.3, 0.2, 0, VENOM_DUST);
        return v.stacks;
    }

    /** Venom Fang: a full-charge hit adds stacks (2 at Contagion tier 3). */
    public void fangHit(Player p, LivingEntity victim) {
        int n = (int) c(p, "fang-stacks");
        if (n <= 0) return;
        addStacks(p, victim, n, null);
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_SPIDER_HURT, 0.5f, 1.4f);
    }

    // ------------------------------------------------------------------ pulses

    private int intervalTicks(Player src, Venom v) {
        double sec = Math.max(c(src, "pulse-min-seconds"),
                c(src, "pulse-base-seconds") - c(src, "pulse-per-stack") * v.stacks);
        if (tick < v.blightUntil) sec *= plugin.tuning().flat(Skill.BLIGHT, "pulse-multiplier", 0.5);
        return Math.max(1, (int) Math.round(sec * 20.0));
    }

    /** Extra damage share from Virulence: +step every step-seconds of continuous poison, up to max. */
    private double virulenceBonus(Player src, Venom v) {
        double stepTicks = Math.max(1.0, c(src, "virulence-step-seconds") * 20.0);
        int steps = (int) Math.floor(v.virulence / stepTicks);
        return Math.min(c(src, "virulence-max"), steps * c(src, "virulence-step"));
    }

    private void run() {
        tick++;
        blightVirulence = (int) Math.max(1, Math.round(plugin.tuning().flat(Skill.BLIGHT, "virulence-multiplier", 2)));
        if (!records.isEmpty()) {
            for (Venom v : new ArrayList<>(records.values())) step(v); // a copy: kills and spreading change the map
        }
        if (!fields.isEmpty()) {
            for (Field f : new ArrayList<>(fields)) stepField(f);
        }
        if (records.isEmpty() && fields.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private void step(Venom v) {
        LivingEntity t = v.target;
        Player src = v.source;
        if (records.get(t.getUniqueId()) != v) return; // already gone (died to another record's kill)
        if (!t.isValid() || t.isDead() || !src.isOnline() || !isGhoul(src) || tick >= v.expireTick) {
            records.remove(t.getUniqueId());
            return;
        }
        v.virulence += tick < v.blightUntil ? blightVirulence : 1;
        if (v.spreadUntil > tick && tick >= v.spreadNext) {
            v.spreadNext = tick + 20;
            passOn(v);
        }
        if (tick >= v.nextPulse) pulse(v);
    }

    private void pulse(Venom v) {
        Player src = v.source;
        LivingEntity t = v.target;
        v.nextPulse = tick + intervalTicks(src, v);

        double flat = v.stacks * c(src, "stack-damage");
        double pct = 0;
        AttributeInstance mh = t.getAttribute(Attribute.MAX_HEALTH);
        if (mh != null) {
            // keeps a flat DoT from being useless against 300+ HP bosses, without letting stacks melt them
            pct = Math.min(c(src, "percent-cap"), v.stacks * c(src, "percent-max-health") * mh.getValue());
        }
        double dmg = (flat + pct) * (1.0 + virulenceBonus(src, v));
        double resist = c(src, "undead-resist");
        if (resist > 0 && plugin.getConfig().getStringList("skills.contagion.undead-types")
                .contains(t.getType().getKey().getKey())) {
            dmg *= Math.max(0, 1.0 - resist);
        }

        t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, t.getHeight() * 0.5, 0),
                3 + Math.min(6, v.stacks), 0.2, 0.3, 0.2, 0, VENOM_DUST);
        if (plugin.dummies().isDummy(t)) return; // dummies show the cloud but are never worn down (and never feed you)

        double hp = t.getHealth();
        if (hp - dmg <= 0) {
            plugin.skills().dealQuiet(src, t, hp + 1000); // lethal: real damage, so the kill and its Essence count
            if (t.isDead() || !t.isValid()) records.remove(t.getUniqueId());
            return;
        }
        t.setHealth(hp - dmg);
        if (v.stacks >= (int) c(src, "feast-min-stacks")) feast(src, c(src, "feast-heal"));
    }

    /** Feast: poisoned enemies feed the Ghoul a little, at most feast-max-per-second. */
    private void feast(Player src, double amount) {
        Session s = plugin.forms().peek(src);
        if (s == null || amount <= 0) return;
        long ms = System.currentTimeMillis();
        if (ms - s.feastWindowAt >= 1000) {
            s.feastWindowAt = ms;
            s.feastHealed = 0;
        }
        double h = Math.min(amount, c(src, "feast-max-per-second") - s.feastHealed);
        if (h <= 0) return;
        s.feastHealed += h;
        heal(src, h);
    }

    // ------------------------------------------------------------------ deaths

    /**
     * Any hostile died. A poisoned one heals its Ghoul a little and, with enough stacks (to anyone), leaves a Rot
     * Field. Called before the kill chain, so the Frenzy for a heavily stacked kill is added here.
     */
    public void onDeath(LivingEntity victim, Player killer) {
        Venom v = records.remove(victim.getUniqueId());
        if (!(victim instanceof Enemy) || plugin.targeting().isImp(victim)) return;
        Player owner = v != null ? v.source : killer;
        if (owner == null || !owner.isOnline() || !isGhoul(owner)) return;
        Session s = plugin.forms().peek(owner);
        long ms = System.currentTimeMillis();
        boolean inBlight3 = s != null && s.blightUntil > ms && s.blightTier >= 3 && s.blightRadius > 0
                && victim.getWorld().equals(owner.getWorld())
                && victim.getLocation().distanceSquared(owner.getLocation()) <= s.blightRadius * s.blightRadius;

        if (v != null && v.stacks > 0) {
            heal(owner, c(owner, "feast-kill-heal"));
            owner.getWorld().spawnParticle(Particle.HEART, owner.getLocation().add(0, 1.8, 0), 1, 0.3, 0.1, 0.3, 0);
            var cfg = plugin.getConfig();
            if (killer != null && killer.equals(owner)
                    && v.stacks >= cfg.getInt("frenzy.ghoul-sources.stacked-kill-min-stacks", 5)) {
                int gain = cfg.getInt("frenzy.ghoul-sources.stacked-kill", 1);
                if (gain > 0) plugin.skills().addFrenzy(owner, gain);
            }
        }
        if (inBlight3) heal(owner, plugin.tuning().flat(Skill.BLIGHT, "kill-heal", 2));
        boolean rot = v != null && (v.stacks >= (int) c(owner, "rot-min-stacks") || v.carrier);
        if (rot || inBlight3) rotField(owner, victim.getLocation());
    }

    // ------------------------------------------------------------------ fields

    private void rotField(Player owner, Location at) {
        int ticks = (int) Math.round(c(owner, "rot-field-seconds") * 20);
        int max = Math.max(1, (int) c(owner, "rot-field-max"));
        Deque<Field> mine = rotFields.computeIfAbsent(owner.getUniqueId(), k -> new ArrayDeque<>());
        while (mine.size() >= max) { // the oldest fades
            Field old = mine.pollFirst();
            fields.remove(old);
        }
        Location center = FrostEffects.ground(at).add(0, 0.1, 0);
        Field f = new Field(owner, center, c(owner, "rot-field-radius"), tick + ticks, true, false);
        f.nextStack = tick + 10;
        mine.addLast(f);
        fields.add(f);
        ensureTask();
        World w = center.getWorld();
        w.playSound(center, Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 0.5f, 0.6f);
        w.spawnParticle(Particle.DUST, center.clone().add(0, 0.4, 0), 24, f.radius * 0.4, 0.3, f.radius * 0.4, 0, ROT_DUST);
    }

    /** A poison field that adds a stack every second to the enemies inside (Toxic Vial). */
    public void field(Player owner, Location center, double radius, int ticks, boolean weakness) {
        if (owner == null || ticks <= 0) return;
        Field f = new Field(owner, center.clone(), radius, tick + ticks, false, weakness);
        f.nextStack = tick + 10;
        fields.add(f);
        ensureTask();
    }

    private void removeField(Field f) {
        fields.remove(f);
        if (!f.rot) return;
        Deque<Field> mine = rotFields.get(f.owner.getUniqueId());
        if (mine == null) return;
        mine.remove(f);
        if (mine.isEmpty()) rotFields.remove(f.owner.getUniqueId());
    }

    private void stepField(Field f) {
        Player owner = f.owner;
        World w = f.center.getWorld();
        if (w == null || tick >= f.endTick || !owner.isOnline() || !isGhoul(owner)) {
            removeField(f);
            return;
        }
        if (tick % 4 == 0) drawField(f, w);
        if (tick < f.nextStack) return;
        f.nextStack = tick + 20; // one stack per second
        double r2 = f.radius * f.radius;
        for (LivingEntity e : w.getNearbyLivingEntities(f.center, f.radius, 2.5, f.radius)) {
            double dx = e.getLocation().getX() - f.center.getX();
            double dz = e.getLocation().getZ() - f.center.getZ();
            if (dx * dx + dz * dz > r2) continue;
            if (!plugin.targeting().isTarget(owner, e)) continue; // enemies only, never other players
            addStacks(owner, e, 1, null);
            if (f.weakness) weaken(e, 40, 0);
        }
    }

    private void drawField(Field f, World w) {
        int n = Math.max(12, (int) (f.radius * 5));
        double spin = tick * 0.04;
        Particle.DustOptions opt = f.rot ? ROT_DUST : VENOM_DUST;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + spin;
            w.spawnParticle(Particle.DUST, f.center.clone().add(Math.cos(a) * f.radius, 0.15, Math.sin(a) * f.radius),
                    1, 0, 0, 0, 0, opt);
        }
        w.spawnParticle(Particle.DUST, f.center.clone().add(0, 0.4, 0), 4, f.radius * 0.4, 0.3, f.radius * 0.4, 0, opt);
    }

    // ------------------------------------------------------------------ Pestilence

    /**
     * Copies half of the origin's stacks (all of them if all is set, plus bonus) to every enemy within radius of it,
     * syncing the Venom clocks. Returns how many enemies were infected (the origin itself is not counted).
     */
    public int pestilence(Player src, LivingEntity origin, double radius, boolean all, int bonus,
                          boolean carrier, int passTicks) {
        Venom o = records.get(origin.getUniqueId());
        if (o == null) return 0;
        int copy = all ? o.stacks : (o.stacks + 1) / 2;
        int reached = 0;
        Location from = origin.getEyeLocation();
        for (LivingEntity e : origin.getWorld().getNearbyLivingEntities(origin.getLocation(), radius)) {
            if (e.equals(origin) || !plugin.targeting().isTarget(src, e)) continue;
            boolean fresh = !records.containsKey(e.getUniqueId());
            if (addStacks(src, e, copy + Math.max(0, bonus), Skill.PESTILENCE) <= 0) continue;
            Venom t = records.get(e.getUniqueId());
            if (t == null) continue;
            if (fresh) { // synced clocks: a newly infected enemy pulses and expires together with the one it caught it from
                t.expireTick = o.expireTick;
                t.nextPulse = Math.max(tick + 1, o.nextPulse);
            }
            if (carrier) t.carrier = true;
            if (passTicks > 0) {
                t.spreadUntil = tick + passTicks;
                t.spreadNext = tick + 20;
            }
            line(from, e.getEyeLocation());
            reached++;
        }
        return reached;
    }

    /** Tier 3: an infected enemy hands one stack to each neighbor. */
    private void passOn(Venom v) {
        double r = plugin.tuning().flat(Skill.PESTILENCE, "pass-radius", 4);
        for (LivingEntity e : v.target.getWorld().getNearbyLivingEntities(v.target.getLocation(), r)) {
            if (e.equals(v.target) || !plugin.targeting().isTarget(v.source, e)) continue;
            addStacks(v.source, e, 1, null);
        }
    }

    private static void line(Location a, Location b) {
        Vector v = b.toVector().subtract(a.toVector());
        double len = v.length();
        if (len < 0.1) return;
        v.normalize();
        for (double s = 0; s < len; s += 0.5) {
            a.getWorld().spawnParticle(Particle.DUST, a.clone().add(v.clone().multiply(s)), 1, 0, 0, 0, 0, VENOM_DUST);
        }
    }

    // ------------------------------------------------------------------ Blight

    /**
     * Blight touched this enemy: it counts as inside the zone for a few ticks (Venom pulses faster and Virulence
     * builds faster), and gains a stack when addStack is set.
     */
    public void blightTouch(Player src, LivingEntity target, boolean addStack, int graceTicks) {
        if (addStack) addStacks(src, target, 1, null);
        Venom v = records.get(target.getUniqueId());
        if (v == null || !v.source.equals(src)) return;
        v.blightUntil = tick + graceTicks;
        v.nextPulse = Math.min(v.nextPulse, tick + intervalTicks(src, v));
    }

    // ------------------------------------------------------------------ state

    /** Transformation ends or the Ghoul dies: every Venom they own, every field and Blight stop. */
    public void abort(Player p, Session s) {
        records.values().removeIf(v -> v.source.equals(p));
        fields.removeIf(f -> f.owner.equals(p));
        rotFields.remove(p.getUniqueId());
        if (s != null) {
            s.blightUntil = 0;
            s.blightRadius = 0;
        }
    }

    /** Action bar while nothing else is being said: the Blight timer, or the Venom on whatever you are looking at. */
    public Component hudLine(Player p, Session s, long now) {
        if (s == null || !s.effectsApplied || s.form != Form.GHOUL) return null;
        if (s.blightUntil > now) {
            double left = Math.max(0, (s.blightUntil - now) / 1000.0);
            return Component.text("BLIGHT ", HUD_GREEN)
                    .append(Component.text(String.format(Locale.ROOT, "%.1fs", left), NamedTextColor.WHITE));
        }
        Entity looked = p.getTargetEntity(20);
        if (looked == null) return null;
        Venom v = records.get(looked.getUniqueId());
        if (v == null || v.stacks <= 0) return null;
        long bonus = Math.round(virulenceBonus(v.source, v) * 100);
        return Component.text("Venom x" + v.stacks, HUD_GREEN)
                .append(Component.text("  Virulence +" + bonus + "%", NamedTextColor.GRAY));
    }
}
