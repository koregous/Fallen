package dev.fallen.form.wraith;

import dev.fallen.FallenPlugin;
import dev.fallen.core.Session;
import dev.fallen.model.Form;
import dev.fallen.model.PlayerData;
import dev.fallen.model.Skill;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.EnumMap;
import java.util.Map;

/**
 * Everything the Wraith shares between its passive, weapon and skills: what counts as a backstab, the Hollow Cloak
 * state, how far mobs notice a Wraith, and a few position helpers for Shadowstep and Eclipse.
 */
public final class WraithManager {
    private final FallenPlugin plugin;

    public WraithManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() {
        // every 5 ticks: keeps a cloak honest (mobs that re-acquired the player let go again) and ends it on time
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickCloaks, 5L, 5L);
    }

    // ------------------------------------------------------------------ state

    private static boolean live(Session s) {
        return s != null && s.effectsApplied && s.form == Form.WRAITH;
    }

    public boolean cloaked(Session s, long now) {
        return live(s) && s.cloakUntil > now;
    }

    public boolean inEclipse(Session s, long now) {
        return live(s) && s.eclipseUntil > now;
    }

    // ------------------------------------------------------------------ notice range (Veilwalk)

    /** How far (blocks) hostile mobs can notice this Wraith. Sneaking shrinks it further. */
    public double noticeRange(Player p, PlayerData d) {
        var t = plugin.tuning();
        double r = t.val(Skill.VEILWALK, "notice-range", d.tier(Skill.VEILWALK));
        if (p.isSneaking()) r *= t.flat(Skill.VEILWALK, "sneak-notice-multiplier", 0.6);
        return Math.max(1.0, r);
    }

    /** True when this mob must not (or no longer) target this Wraith: cloaked, or too far to have noticed them. */
    public boolean hidesFrom(Player p, org.bukkit.entity.Entity mob) {
        Session s = plugin.forms().peek(p);
        if (!live(s)) return false;
        long now = System.currentTimeMillis();
        if (s.cloakUntil > now) return true;
        if (s.eclipseUntil > now) return false; // the darkness zone handles its own targets
        PlayerData d = plugin.store().get(p);
        if (!mob.getWorld().equals(p.getWorld())) return false;
        double r = noticeRange(p, d);
        return mob.getLocation().distanceSquared(p.getLocation()) > r * r;
    }

    /** Makes hostile mobs within the radius let go of this player if they should not be able to see them. */
    public void dropTargets(Player p, double radius, boolean all) {
        for (LivingEntity e : p.getWorld().getNearbyLivingEntities(p.getLocation(), radius)) {
            if (!(e instanceof Mob m) || !p.equals(m.getTarget())) continue;
            if (all || hidesFrom(p, m)) m.setTarget(null);
        }
    }

    // ------------------------------------------------------------------ backstab

    /** Bonus damage share for a backstab (0.5 = +50%). */
    public double backstabBonus(PlayerData d) {
        return plugin.tuning().val(Skill.VEILWALK, "backstab-bonus", d.tier(Skill.VEILWALK));
    }

    /** True when the attacker stands in the cone behind the victim. */
    public boolean behind(Player attacker, LivingEntity victim) {
        Vector facing = victim.getLocation().getDirection().setY(0);
        if (facing.lengthSquared() < 1.0e-4) return false;
        Vector toAttacker = attacker.getLocation().toVector().subtract(victim.getLocation().toVector()).setY(0);
        if (toAttacker.lengthSquared() < 1.0e-4) return true; // standing inside them: close enough
        double half = Math.toRadians(plugin.tuning().flat(Skill.VEILWALK, "backstab-half-angle-degrees", 70));
        return facing.normalize().dot(toAttacker.normalize()) <= -Math.cos(half);
    }

    /**
     * Decides whether this full-charge melee hit is a backstab. A Shadowstep window or a cloak makes it one without
     * a facing check; otherwise the attacker must be behind the victim while holding the Shadow Dagger.
     */
    public boolean isBackstab(Player p, Session s, LivingEntity victim, boolean holdingDagger, long now) {
        if (!live(s)) return false;
        if (s.backstabUntil > now || s.cloakBackstab || s.cloakUntil > now) return true;
        return holdingDagger && behind(p, victim);
    }

    /** A backstab landed: the guaranteed windows are used up and the cloak (if any) is broken by the attack. */
    public void consumeBackstab(Player p, Session s, LivingEntity victim) {
        boolean fromCloak = s.cloakUntil > System.currentTimeMillis();
        s.backstabUntil = 0;
        s.cloakBackstab = false;
        if (fromCloak) {
            breakCloak(p, s, true);
            PlayerData d = plugin.store().get(p);
            if (d.tier(Skill.HOLLOW_CLOAK) >= 2 && d.choice(Skill.HOLLOW_CLOAK) == 2) stun(victim);
        }
        int gain = plugin.getConfig().getInt("frenzy.wraith-sources.backstab", 1);
        if (gain > 0) plugin.skills().addFrenzy(p, gain);
    }

    /** Hollow Cloak tier 2B: breaking the cloak with a hit stuns the target. */
    private void stun(LivingEntity victim) {
        int ticks = (int) (plugin.tuning().flat(Skill.HOLLOW_CLOAK, "stun-seconds", 1.0) * 20);
        if (ticks <= 0) return;
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, false, false));
        victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, victim.getHeight() + 0.2, 0), 10, 0.2, 0.1, 0.2, 0.05);
    }

    // ------------------------------------------------------------------ cloak

    /** Starts Hollow Cloak for the given time. */
    public void startCloak(Player p, Session s, int ticks, boolean survivesDamage, int speedTicks) {
        long now = System.currentTimeMillis();
        s.cloakUntil = now + ticks * 50L;
        s.cloakSurvivesDamage = survivesDamage;
        s.cloakBackstab = true;
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, ticks + 10, 0, false, false, false));
        if (speedTicks > 0) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 1, false, false, true));
        }
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_SWOOP, 0.8f, 0.6f);
        w.spawnParticle(Particle.LARGE_SMOKE, p.getLocation().add(0, 1, 0), 25, 0.3, 0.6, 0.3, 0.02);
        dropTargets(p, plugin.getConfig().getDouble("skills.hollow_cloak.lose-track-radius", 24), true);
        hideArmor(p);
    }

    // The Invisibility effect alone leaves worn armor visible, so the cloak also sends every viewer a fake
    // "nothing equipped" packet for the Wraith's armor slots (client-side only: the real inventory is untouched).
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

    /** Hides the Wraith's armor from everyone else. Re-sent every cloak tick: the server re-sends the real armor whenever it changes or a viewer walks into range. */
    private void hideArmor(Player p) {
        if (!plugin.getConfig().getBoolean("skills.hollow_cloak.hide-armor", true)) return;
        Map<EquipmentSlot, ItemStack> bare = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : ARMOR_SLOTS) bare.put(slot, new ItemStack(Material.AIR));
        sendArmor(p, bare);
    }

    /** Shows the Wraith's real armor again (always sent when a cloak ends, even if hide-armor was switched off meanwhile). */
    private void showArmor(Player p) {
        Map<EquipmentSlot, ItemStack> real = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack item = p.getInventory().getItem(slot);
            real.put(slot, item == null ? new ItemStack(Material.AIR) : item);
        }
        sendArmor(p, real);
    }

    private void sendArmor(Player p, Map<EquipmentSlot, ItemStack> items) {
        for (Player viewer : p.getWorld().getPlayers()) {
            if (viewer.equals(p) || !viewer.canSee(p)) continue;
            viewer.sendEquipmentChange(p, items);
        }
    }

    /** Ends the cloak. quiet = no sound (used when something else already made noise). */
    public void breakCloak(Player p, Session s, boolean quiet) {
        if (s == null || s.cloakUntil == 0) return;
        s.cloakUntil = 0;
        s.cloakSurvivesDamage = false;
        p.removePotionEffect(PotionEffectType.INVISIBILITY); // only reached when a cloak was running (see the guard above)
        showArmor(p);
        World w = p.getWorld();
        if (!quiet) w.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_AMBIENT, 0.7f, 1.4f);
        w.spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1, 0), 18, 0.3, 0.6, 0.3, 0.02);
    }

    /** The Wraith took damage: the cloak breaks unless tier 3 says otherwise. */
    public void onDamaged(Player p, Session s) {
        if (!live(s) || s.cloakUntil == 0 || s.cloakSurvivesDamage) return;
        breakCloak(p, s, false);
    }

    private void tickCloaks() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = plugin.forms().peek(p);
            if (s == null || s.cloakUntil == 0) continue;
            if (!live(s) || p.isDead() || now >= s.cloakUntil) {
                breakCloak(p, s, p.isDead());
                // the guaranteed backstab from the cloak is not kept once it fades: only a Shadowstep window outlives it
                s.cloakBackstab = false;
                continue;
            }
            dropTargets(p, plugin.getConfig().getDouble("skills.hollow_cloak.lose-track-radius", 24), true);
            hideArmor(p);
            p.getWorld().spawnParticle(Particle.SMOKE, p.getLocation().add(0, 0.8, 0), 3, 0.25, 0.5, 0.25, 0.005);
        }
    }

    /** The transformation ended or the player died: every timed Wraith state stops without rewards. */
    public void abort(Player p, Session s) {
        if (s == null) return;
        breakCloak(p, s, true);
        s.cloakBackstab = false;
        s.backstabUntil = 0;
        s.eclipseUntil = 0;
        s.shadowstepKillUntil = 0;
    }

    // ------------------------------------------------------------------ positions

    /** Feet and head blocks are free to stand in and the feet are not inside a liquid. */
    public static boolean safe(Location feet) {
        if (feet.getWorld() == null) return false;
        Block a = feet.getBlock();
        Block b = feet.clone().add(0, 1, 0).getBlock();
        return a.isPassable() && b.isPassable() && !a.isLiquid();
    }

    /** First safe spot at or just above the wanted location, or null. */
    public static Location settle(Location want) {
        Location l = want.clone();
        if (safe(l)) return l;
        l.add(0, 1, 0);
        if (safe(l)) return l;
        return null;
    }

    /**
     * A spot right behind the target (opposite to the way it faces), tried at a few distances.
     * The yaw is set so the Wraith looks at the target.
     */
    public static Location behindTarget(LivingEntity target) {
        Vector facing = target.getLocation().getDirection().setY(0);
        if (facing.lengthSquared() < 1.0e-4) facing = new Vector(0, 0, 1);
        facing.normalize();
        Location tl = target.getLocation();
        for (double dist : new double[]{1.3, 0.9, 1.8}) {
            Location spot = settle(tl.clone().subtract(facing.clone().multiply(dist)));
            if (spot == null) continue;
            Vector look = tl.toVector().subtract(spot.toVector()).setY(0);
            if (look.lengthSquared() > 1.0e-4) spot.setDirection(look);
            return spot;
        }
        return null;
    }

    /** Smoke where the Wraith vanished or appeared. */
    public static void puff(Location at) {
        World w = at.getWorld();
        if (w == null) return;
        w.spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 18, 0.3, 0.6, 0.3, 0.02);
        w.spawnParticle(Particle.DUST, at.clone().add(0, 1, 0), 14, 0.35, 0.6, 0.35, 0,
                new Particle.DustOptions(Color.fromRGB(20, 10, 35), 1.4f));
    }
}
