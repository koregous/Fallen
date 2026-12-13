package koregous.fallen.form.harpy;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Windborn: the Lift (double jump), the lifted state, Altitude damage and the Dive Strike. */
public final class HarpyManager {
    private static final Skill PASSIVE = Skill.WINDBORN;
    /** Right after a launch the server still reports the player as on the ground. */
    private static final long TAKEOFF_GRACE_MS = 350;

    private final FallenPlugin plugin;

    public HarpyManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() { Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L); }

    private boolean isHarpy(Session s) { return s != null && s.effectsApplied && s.form == Form.HARPY; }

    private int tier(Player p) { return plugin.store().get(p).tier(PASSIVE); }

    public int maxLifts(Player p) { return (int) plugin.tuning().val(PASSIVE, "lift-charges", tier(p)); }

    /** Any solid block within N above the head. */
    public boolean roofed(Player p) {
        Block head = p.getEyeLocation().getBlock();
        int height = (int) plugin.tuning().flat(PASSIVE, "roof-height", 4);
        for (int dy = 1; dy <= height; dy++) {
            if (!head.getRelative(0, dy, 0).isPassable()) return true;
        }
        return false;
    }

    /** A fresh press of jump (without sneak: that combo is skill mode). In the air it is a Lift. */
    @SuppressWarnings("deprecation") // client-reported ground state is good enough for a double jump
    public void jump(Player p, Session s) {
        if (!isHarpy(s) || p.isOnGround() || p.isFlying() || p.isGliding() || p.isInWater()
                || p.isClimbing() || p.isInsideVehicle() || p.getGameMode() == GameMode.SPECTATOR) return;
        long now = System.currentTimeMillis();
        if (s.skyfallUntil > now || now < s.liftLockUntil) return;
        int max = maxLifts(p);
        if (s.liftCharges < 0 || s.liftCharges > max) s.liftCharges = max;
        if (s.liftCharges == 0) return;
        if (roofed(p)) {
            p.sendActionBar(plugin.msg().raw("harpy-roof"));
            return;
        }
        s.liftCharges--;
        Vector v = p.getEyeLocation().getDirection().setY(0);
        if (v.lengthSquared() > 1.0e-4) v.normalize().multiply(plugin.tuning().flat(PASSIVE, "lift-forward", 0.5));
        v.setY(plugin.tuning().flat(PASSIVE, "lift-power", 0.9));
        p.setVelocity(v);
        takeOff(s);
        HarpyEffects.wings(p, 1.0, 1.0);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 0.6f, 1.6f);
    }

    /** Marks the player airborne by their own power: Altitude applies, falls are safe, one Dive Strike is armed. */
    public void takeOff(Session s) {
        if (!s.lifted) s.peakY = -Double.MAX_VALUE; // a second Lift keeps the peak
        s.lifted = true;
        s.liftedAt = System.currentTimeMillis();
        s.diveReady = true;
        s.liftRefillAt = 0;
    }

    @SuppressWarnings("deprecation")
    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = plugin.forms().peek(p);
            if (!isHarpy(s) || p.isDead()) continue;
            if (s.lifted && s.skyfallUntil <= now && now - s.liftedAt > TAKEOFF_GRACE_MS
                    && (p.isOnGround() || p.isInWater() || p.isClimbing() || p.isGliding() || p.isInsideVehicle())) {
                land(s, now);
            }
            if (s.lifted) {
                s.peakY = Math.max(s.peakY, p.getLocation().getY());
                HarpyEffects.drift(p);
                continue;
            }
            refill(p, s, now);
        }
    }

    public void land(Session s, long now) {
        s.lifted = false;
        s.diveReady = false;
        s.fallSafeUntil = now + 400;
    }

    /** One Lift at a time, only while standing. */
    @SuppressWarnings("deprecation")
    private void refill(Player p, Session s, long now) {
        int max = maxLifts(p);
        if (s.liftCharges < 0 || s.liftCharges >= max) {
            s.liftCharges = max;
            s.liftRefillAt = 0;
            return;
        }
        if (!p.isOnGround()) {
            s.liftRefillAt = 0;
            return;
        }
        long every = (long) (plugin.tuning().val(PASSIVE, "lift-refill-seconds", tier(p)) * 1000);
        if (s.liftRefillAt == 0) s.liftRefillAt = now + every;
        else if (now >= s.liftRefillAt) {
            s.liftCharges++;
            s.liftRefillAt = s.liftCharges < max ? now + every : 0;
        }
    }

    /** Damage while airborne locks Lift. */
    public void grounded(Player p, Session s) {
        if (!s.lifted) return;
        s.liftLockUntil = System.currentTimeMillis()
                + (long) (plugin.tuning().val(PASSIVE, "grounded-lock-seconds", tier(p)) * 1000);
        p.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_HURT, 0.5f, 1.5f);
    }

    public boolean fallSafe(Session s) { return s.lifted || System.currentTimeMillis() < s.fallSafeUntil; }

    /** Altitude bonus as a fraction (0.32 = +32%). Only while lifted, so pillars and cliffs do nothing. */
    public double altitudeBonus(Player p, Session s, LivingEntity target) {
        if (!s.lifted) return 0;
        double blocks = Math.max(s.peakY, p.getLocation().getY()) - target.getLocation().getY();
        if (blocks <= 0) return 0;
        int t = tier(p);
        return Math.min(plugin.tuning().val(PASSIVE, "altitude-cap", t),
                blocks * plugin.tuning().val(PASSIVE, "altitude-per-block", t));
    }

    /** A full-charge melee hit or a raised-spear charge: Altitude, the Dive Strike, then the damage cap. */
    public void strike(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e) {
        double bonus = altitudeBonus(p, s, target);
        if (bonus > 0) e.setDamage(e.getDamage() * (1.0 + bonus));
        if (!plugin.hotbar().isSkyspear(p.getInventory().getItemInMainHand())) return;
        dive(p, s, target);
        overflow(p, target, e);
    }

    /** Damage above the direct cap bursts out around the target instead. */
    private void overflow(Player p, LivingEntity target, EntityDamageByEntityEvent e) {
        double cap = plugin.tuning().flat(PASSIVE, "direct-damage-cap", 16);
        double extra = e.getDamage() - cap;
        if (extra <= 0) return;
        e.setDamage(cap);
        double splash = Math.min(extra, plugin.tuning().flat(PASSIVE, "splash-damage-cap", 12));
        double radius = plugin.tuning().flat(PASSIVE, "splash-radius", 3);
        Location at = target.getLocation();
        // next tick: dealing damage from inside a damage event would nest the listeners
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || !at.getWorld().equals(p.getWorld())) return;
            at.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, at.clone().add(0, 0.5, 0), 1);
            at.getWorld().playSound(at, Sound.ENTITY_BREEZE_WIND_BURST, 0.8f, 1.2f);
            for (LivingEntity other : at.getWorld().getNearbyLivingEntities(at, radius)) {
                if (other.equals(target) || !plugin.targeting().isTarget(p, other)) continue;
                plugin.skills().deal(p, PASSIVE, other, splash);
                plugin.stagger().damageNumber(p, other, splash, NamedTextColor.YELLOW, false);
            }
        });
    }

    private void dive(Player p, Session s, LivingEntity target) {
        if (!s.diveReady || !s.lifted) return;
        double minFall = plugin.tuning().flat(PASSIVE, "dive-min-fall", 3);
        if (p.getFallDistance() < minFall || p.getLocation().getY() <= target.getLocation().getY()) return;
        s.diveReady = false;
        plugin.skills().addFrenzy(p, plugin.getConfig().getInt("frenzy.harpy-sources.dive-strike", 1));
        plugin.skills().reduceCooldown(p, Skill.UPDRAFT, plugin.tuning().flat(PASSIVE, "dive-updraft-seconds", 1));
        if (plugin.store().get(p).tier(Skill.UPDRAFT) >= 3) plugin.skills().refundCharge(p, Skill.UPDRAFT);
        HarpyEffects.diveStrike(plugin, tier(p), target);
        plugin.stagger().floatText(p, target.getLocation().add(0, target.getHeight() + 0.9, 0),
                Component.text("DIVE STRIKE", NamedTextColor.YELLOW), 18);
    }

    /** "Lift ◆◆◇", plus the current Altitude reading while airborne. */
    public Component hudLine(Player p, Session s, long now) {
        if (!isHarpy(s)) return null;
        int max = maxLifts(p);
        int have = s.liftCharges < 0 ? max : Math.min(s.liftCharges, max);
        Component line = Component.text("Lift ", NamedTextColor.GRAY)
                .append(Component.text("◆".repeat(have) + "◇".repeat(max - have), Form.HARPY.color()));
        if (now < s.liftLockUntil) return line.append(Component.text("  GROUNDED", NamedTextColor.RED));
        if (s.lifted) {
            double below = Math.max(s.peakY, p.getLocation().getY()) - groundBelow(p);
            int t = tier(p);
            double pct = Math.min(plugin.tuning().val(PASSIVE, "altitude-cap", t),
                    below * plugin.tuning().val(PASSIVE, "altitude-per-block", t));
            line = line.append(Component.text("  Altitude +" + Math.round(pct * 100) + "%", NamedTextColor.YELLOW));
        }
        return line;
    }

    private double groundBelow(Player p) {
        Block b = p.getLocation().getBlock();
        for (int i = 0; i < 16 && b.getRelative(0, -1, 0).isPassable(); i++) b = b.getRelative(0, -1, 0);
        return b.getY();
    }

    /** Form ended mid-air (dawn, form change): come down softly instead of dying to your own jump. */
    public void abort(Player p, Session s) {
        if (s == null) return;
        if (s.lifted && p.isOnline() && !p.isDead()) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, true, false, false));
        }
        s.lifted = false;
        s.diveReady = false;
        s.liftCharges = -1;
        s.liftRefillAt = 0;
        s.liftLockUntil = 0;
    }
}
