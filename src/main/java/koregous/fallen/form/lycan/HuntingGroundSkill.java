package koregous.fallen.form.lycan;

import koregous.fallen.lib.TimeText;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.lib.Telegraph;
import koregous.fallen.FallenPlugin;
import koregous.fallen.config.Msg;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lycan ultimate. Needs full Frenzy and spends all of it. It claims the ground where the wolf stands: for a short
 * window the field is anchored there, and the wolf is faster, heals from its hits and hits harder while it stays
 * inside. Enemies inside glow, bleed harder and heal less; allies inside are a little faster. Leaving the field
 * is the counterplay: the wolf's buffs drop after a short grace period. Kills extend the field. The cooldown starts
 * when it ends.
 */
public final class HuntingGroundSkill implements ActiveSkill {
    private static final Skill SK = Skill.HUNTING_GROUND;
    private static final Color BLOOD = Color.fromRGB(170, 10, 10);

    /** One running field: where it is and how far it reaches. */
    private record Field(Location center, double radius) {
        boolean contains(Location at) {
            return at.getWorld() != null && at.getWorld().equals(center.getWorld())
                    && at.distanceSquared(center) <= radius * radius;
        }
    }

    private final FallenPlugin plugin;
    private final Map<UUID, Field> fields = new HashMap<>();
    /** Allies currently wearing this wolf's field speed, so it can be taken off again. */
    private final Map<UUID, Set<UUID>> allyBuffs = new HashMap<>();

    public HuntingGroundSkill(FallenPlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ queries

    /** The field is running (the wolf may be standing outside it). */
    public boolean active(Session s) {
        return s != null && s.huntingGroundUntil > System.currentTimeMillis();
    }

    /**
     * The wolf's own buffs are on: the field is running and the wolf is inside it, or left it less than the grace
     * period ago. Every "while Hunting Ground is active" bonus asks this.
     */
    public boolean buffed(Session s) {
        if (!active(s)) return false;
        long now = System.currentTimeMillis();
        long grace = (long) (plugin.tuning().flat(SK, "grace-seconds", 1.5) * 1000);
        return now - s.huntingGroundInsideAt <= grace;
    }

    /** Multiplier on the claw bonus while the wolf is buffed (1.0 otherwise). */
    public double clawMultiplier(Session s) {
        return buffed(s) ? plugin.tuning().flat(SK, "claw-multiplier", 1.25) : 1.0;
    }

    /** Fraction of final melee damage healed (0 when not buffed). Tier 2A (Bloodlust) raises it. */
    public double lifesteal(Player p, Session s) {
        if (!buffed(s)) return 0;
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(SK);
        if (tier >= 2 && d.choice(SK) == 1) return plugin.tuning().flat(SK, "lifesteal-branch-a", 0.20);
        return plugin.tuning().flat(SK, "lifesteal", 0.12);
    }

    /** True when the point lies inside this wolf's own running field. */
    public boolean inField(Session s, Location at) {
        if (!active(s) || s.huntingGroundCenter == null || at.getWorld() == null) return false;
        return at.getWorld().equals(s.huntingGroundCenter.getWorld())
                && at.distanceSquared(s.huntingGroundCenter) <= s.huntingGroundRadius * s.huntingGroundRadius;
    }

    /** Savage Leap inside the field: damage and radius multipliers and the shorter crouch (neutral when not buffed). */
    public double leapDamageMultiplier(Session s) {
        return buffed(s) ? 1.0 + plugin.tuning().flat(SK, "leap-damage-bonus", 0.30) : 1.0;
    }

    public double leapRadiusMultiplier(Session s) {
        return buffed(s) ? 1.0 + plugin.tuning().flat(SK, "leap-radius-bonus", 0.40) : 1.0;
    }

    /** Crouch length in seconds, or the given one when the wolf is not buffed. */
    public double leapCrouchSeconds(Session s, double normal) {
        return buffed(s) ? plugin.tuning().flat(SK, "leap-crouch-seconds", 0.2) : normal;
    }

    /** Bonus bleed damage (0.5 = +50%) an enemy takes from this wolf's bleeds while it stands in this wolf's field. */
    public double bleedBonus(Player source, LivingEntity target) {
        Field f = fields.get(source.getUniqueId());
        if (f == null || !f.contains(target.getLocation())) return 0;
        if (target.getUniqueId().equals(source.getUniqueId()) || !plugin.targeting().isTarget(source, target)) return 0;
        return plugin.tuning().flat(SK, "enemy-bleed-bonus", 0.50);
    }

    /** Multiplier on healing an entity receives: below 1.0 while it is an enemy inside someone's field. */
    public double healingMultiplier(LivingEntity e) {
        if (fields.isEmpty()) return 1.0;
        double cut = plugin.tuning().flat(SK, "enemy-healing-reduction", 0.25);
        for (Map.Entry<UUID, Field> en : fields.entrySet()) {
            if (en.getKey().equals(e.getUniqueId()) || !en.getValue().contains(e.getLocation())) continue;
            Player owner = Bukkit.getPlayer(en.getKey());
            if (owner != null && plugin.targeting().isTarget(owner, e)) return Math.max(0, 1.0 - cut);
        }
        return 1.0;
    }

    // ------------------------------------------------------------------ cast

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        ticket.commit(); // ultimates always spend on cast
        plugin.skills().grantFullCharge(p);

        // tier 1+: one extra stack on entry. Given before the field exists, so the Frenzy gain bonus does not double it.
        int entry = (int) t.val(SK, "entry-frenzy", tier);
        if (entry > 0) plugin.skills().addFrenzy(p, entry);

        long now = System.currentTimeMillis();
        long dur = (long) (t.val(SK, "duration-seconds", tier) * 1000);
        long cap = (long) (t.flat(SK, "max-duration-seconds", 20) * 1000);
        double radius = t.val(SK, "radius", tier);
        Location center = p.getLocation().clone();
        s.huntingGroundUntil = now + Math.min(dur, cap);
        s.huntingGroundMaxUntil = now + cap;
        s.huntingGroundKills = 0;
        s.huntingGroundCenter = center;
        s.huntingGroundRadius = radius;
        s.huntingGroundInsideAt = now;
        s.huntingGroundRefunded = 0;
        s.rendCount = 0;
        fields.put(p.getUniqueId(), new Field(center, radius));
        plugin.passives().applyHuntingGround(p);
        plugin.skills().holdCooldown(p, SK); // the cooldown starts when Hunting Ground ends, not now

        // feedback: everyone nearby hears it and sees where the hunt is
        World w = p.getWorld();
        w.playSound(center, Sound.ENTITY_WOLF_AMBIENT, 2.5f, 0.6f);
        w.playSound(center, Sound.ENTITY_RAVAGER_ROAR, 1.5f, 0.7f);
        w.spawnParticle(Particle.DUST, center.clone().add(0, 1, 0), 80, 0.8, 1.0, 0.8, 0, new Particle.DustOptions(BLOOD, 1.8f));
        w.spawnParticle(Particle.CRIT, center.clone().add(0, 1, 0), 40, 0.8, 1.0, 0.8, 0.4);
        Telegraph.ring(center, radius, BLOOD, 1.6f);
        p.showTitle(Title.title(Component.text("HUNTING GROUND", NamedTextColor.DARK_RED),
                Component.text("The hunt is on", NamedTextColor.RED),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(900), Duration.ofMillis(400))));

        new BukkitRunnable() {
            int ticks = 0;
            boolean modsOn = true;

            @Override
            public void run() {
                ticks++;
                Session cur = plugin.forms().peek(p);
                if (!p.isOnline() || cur != s) { cancel(); return; }
                if (cur.huntingGroundUntil == 0) { cancel(); return; } // ended elsewhere (dawn, form change, death)
                long n = System.currentTimeMillis();
                if (p.isDead() || !cur.effectsApplied || cur.form != Form.LYCAN) {
                    end(p, cur, false);
                    cancel();
                    return;
                }
                if (n >= cur.huntingGroundUntil) {
                    end(p, cur, true);
                    cancel();
                    return;
                }

                Field f = fields.get(p.getUniqueId());
                if (f == null) { cancel(); return; }
                World pw = p.getWorld();
                Location loc = p.getLocation();
                if (f.contains(loc)) cur.huntingGroundInsideAt = n;

                // the wolf's own buffs follow whether it is inside (or still in its grace period)
                boolean on = buffed(cur);
                if (on && !modsOn) {
                    plugin.passives().applyHuntingGround(p);
                    modsOn = true;
                } else if (!on && modsOn) {
                    plugin.passives().removeHuntingGround(p);
                    modsOn = false;
                    p.sendActionBar(plugin.msg().raw("hunting-ground-left"));
                }

                if (on && ticks % 4 == 0) { // red aura others can read
                    pw.spawnParticle(Particle.DUST, loc.clone().add(0, 1.2, 0), 6, 0.5, 0.9, 0.5, 0,
                            new Particle.DustOptions(BLOOD, 1.4f));
                }
                if (ticks % 10 == 0) fieldPulse(p, f, tier, choice);
                // effects.enhanced: a blood-red sigil lifted off the ground, motes hanging in the air, and claw slashes at head height
                if (ticks % 5 == 0) {
                    plugin.fx().sigil(tier, f.center().clone().add(0, 1.0, 0), f.radius(), ticks, BLOOD, Color.fromRGB(90, 0, 10), Particle.FLAME);
                    plugin.fx().mist(tier, f.center(), f.radius(), 10, BLOOD, Color.fromRGB(90, 0, 10), 0.6, 3.4);
                }
                if (ticks % 20 == 0) plugin.fx().claws(tier, f.center(), f.radius(), BLOOD);
                if (ticks % 20 == 0) {
                    Telegraph.ring(f.center(), f.radius(), BLOOD, 1.2f);
                    if (!plugin.skills().hudShowing(cur)) { // the skill bar HUD already shows the timer when it is open
                        double left = TimeText.left(cur.huntingGroundUntil, n);
                        p.sendActionBar(plugin.msg().raw("hunting-ground-timer",
                                Msg.t("time", String.format(Locale.ROOT, "%.0f", left))));
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /**
     * Twice a second: enemies inside keep glowing, allies inside keep their speed (and Strength with Pack Hunt),
     * and allies that walked out lose it.
     */
    private void fieldPulse(Player p, Field f, int tier, int choice) {
        var t = plugin.tuning();
        World w = f.center().getWorld();
        if (w == null || !w.equals(p.getWorld())) return;
        int glow = Math.max(1, (int) (t.flat(SK, "enemy-glow-seconds", 2) * 20));
        double allySpeed = t.flat(SK, "ally-speed-bonus", 0.10);
        boolean packHunt = tier >= 2 && choice == 2;
        int strength = (int) (t.flat(SK, "pack-hunt-strength-seconds", 4) * 20);

        Set<UUID> inside = new HashSet<>();
        for (LivingEntity e : w.getNearbyLivingEntities(f.center(), f.radius())) {
            if (!f.contains(e.getLocation()) || e.equals(p)) continue;
            if (e instanceof Player ally && plugin.targeting().isAlly(p, ally)) {
                if (ally.isDead() || ally.getGameMode() == GameMode.SPECTATOR) continue;
                inside.add(ally.getUniqueId());
                plugin.passives().applyHuntingGroundAlly(ally, allySpeed);
                if (packHunt) ally.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, strength, 0, false, true, true));
            } else if (!plugin.targeting().isImp(e) && plugin.targeting().isTarget(p, e)) {
                e.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, glow, 0, false, false, false));
            }
        }
        Set<UUID> had = allyBuffs.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
        for (UUID id : new HashSet<>(had)) {
            if (inside.contains(id)) continue;
            Player gone = Bukkit.getPlayer(id);
            if (gone != null) plugin.passives().removeHuntingGroundAlly(gone);
        }
        had.clear();
        had.addAll(inside);
    }

    // ------------------------------------------------------------------ kills and ending

    /** A hostile died to the wolf while its Hunting Ground buffs were on. */
    public void onKill(Player p, Session s) {
        var t = plugin.tuning();
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(SK);
        int choice = d.choice(SK);

        long extend = (long) (t.flat(SK, "kill-extend-seconds", 2) * 1000);
        s.huntingGroundUntil = Math.min(s.huntingGroundMaxUntil, s.huntingGroundUntil + extend);
        s.huntingGroundKills++;
        float pitch = Math.min(2.0f, 0.8f + 0.1f * s.huntingGroundKills);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, pitch);

        // tier 2B (Pack Hunt): kills also shorten Savage Leap and Hunter's Howl, up to a cap per field
        if (tier >= 2 && choice == 2) {
            double sec = t.flat(SK, "kill-cooldown-refund-seconds", 1);
            double cap = t.flat(SK, "kill-cooldown-refund-cap-seconds", 8);
            double give = Math.min(sec, cap - s.huntingGroundRefunded);
            if (give > 0) {
                s.huntingGroundRefunded += give;
                plugin.skills().reduceCooldown(p, Skill.SAVAGE_LEAP, give);
                plugin.skills().reduceCooldown(p, Skill.HUNTERS_HOWL, give);
            }
        }
        // tier 3: kills restore Frenzy (doubled by the Hunting Ground gain bonus like any other Frenzy)
        int frenzy = (int) t.val(SK, "kill-frenzy", tier);
        if (frenzy > 0) plugin.skills().addFrenzy(p, frenzy);
    }

    /**
     * Ends the field: removes every modifier, takes the speed off allies and starts the cooldown. natural = the timer
     * ran out (death, quit, form change and dawn just stop it). There is no exhaustion penalty.
     */
    public void end(Player p, Session s, boolean natural) {
        plugin.passives().removeHuntingGround(p);
        fields.remove(p.getUniqueId());
        Set<UUID> allies = allyBuffs.remove(p.getUniqueId());
        if (allies != null) {
            for (UUID id : allies) {
                Player a = Bukkit.getPlayer(id);
                if (a != null) plugin.passives().removeHuntingGroundAlly(a);
            }
        }
        if (s == null || s.huntingGroundUntil == 0) return;
        s.huntingGroundUntil = 0;
        s.huntingGroundMaxUntil = 0;
        s.huntingGroundCenter = null;
        s.huntingGroundRadius = 0;
        s.gorgeAt = System.currentTimeMillis(); // Gorge held during the field starts its fade now (death/quit clear it elsewhere)
        if (!p.isOnline()) return;
        plugin.skills().releaseHold(p, s, SK);
        if (!natural || p.isDead()) return;
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WOLF_WHINE, 1.2f, 0.6f);
        p.sendActionBar(plugin.msg().raw("hunting-ground-ended"));
    }
}
