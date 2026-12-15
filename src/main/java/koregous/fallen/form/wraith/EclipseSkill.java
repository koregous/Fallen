package koregous.fallen.form.wraith;

import koregous.fallen.model.Form;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Skill 3, the Wraith ultimate. A zone of darkness blinds enemies around you, then you blink between up to N of them
 * and strike each one from behind. You cannot be hurt while it runs. Needs full Frenzy and spends all of it.
 */
public final class EclipseSkill implements ActiveSkill {
    private static final Skill SK = Skill.ECLIPSE;
    private static final Color VIOLET = Color.fromRGB(140, 60, 220);
    private static final Color PURPLE = Color.fromRGB(100, 30, 150);  // deep purple instead of crimson red
    private static final Color DARK = Color.fromRGB(25, 5, 45);
    private final FallenPlugin plugin;
    private final WraithManager wraith;

    public EclipseSkill(FallenPlugin plugin, WraithManager wraith) {
        this.plugin = plugin;
        this.wraith = wraith;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();

        double radius = t.val(SK, "radius", tier);
        if (tier >= 2 && choice == 2) radius *= t.flat(SK, "radius-branch-b-mult", 1.4);
        int count = (int) t.val(SK, "targets", tier);

        List<LivingEntity> targets = new ArrayList<>();
        Location from = p.getLocation();
        for (LivingEntity e : from.getWorld().getNearbyLivingEntities(from, radius)) {
            if (plugin.targeting().isTarget(p, e)) targets.add(e);
        }
        targets.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(from)));
        if (targets.isEmpty()) {
            plugin.skills().refundCharge(p, SK); // refused casts cost nothing
            p.sendActionBar(plugin.msg().raw("eclipse-no-target"));
            p.playSound(from, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            return;
        }
        ticket.commit(); // Eclipse always resolves: the Frenzy is spent now
        final int stacks = ticket.stacks();

        wraith.breakCloak(p, s, true);
        s.backstabUntil = 0;
        s.cloakBackstab = false;

        double dark = t.val(SK, "blind-seconds", tier);
        if (tier >= 2 && choice == 2) dark *= t.flat(SK, "blind-branch-b-mult", 1.5);
        final int blindTicks = (int) (dark * 20);
        final double hitDamage = t.flat(SK, "damage", 6) + stacks * t.flat(SK, "frenzy-damage", 1.0);
        final double mult = 1.0 + wraith.backstabBonus(d);
        final boolean bleed = tier >= 2 && choice == 1;
        final boolean refundOnKill = tier >= 3;
        final int startDelay = (int) t.flat(SK, "telegraph-ticks", 10);
        final int stepTicks = Math.max(2, (int) t.flat(SK, "step-ticks", 5));
        final List<LivingEntity> pool = targets; // nearest first; extra strikes can reach the ones past the count
        final int maxStrikes = Math.max(count, (int) t.flat(SK, "max-strikes", 10));
        final double repeatMult = t.flat(SK, "repeat-damage-mult", 0.5);
        final double zone = radius;

        // darkness first: everything in the zone is blinded, slowed, and forgets about you
        World w = from.getWorld();
        w.playSound(from, Sound.ENTITY_WARDEN_SONIC_CHARGE, 0.9f, 1.6f);
        w.playSound(from, Sound.ENTITY_ENDERMAN_STARE, 0.7f, 0.5f);
        darken(p, from, zone, blindTicks);

        long total = startDelay + (long) stepTicks * count + 10;
        s.eclipseUntil = System.currentTimeMillis() + total * 50L;
        plugin.fx().dome(tier, from, zone, (int) total, PURPLE, VIOLET); // effects.enhanced: a shadow dome over the zone

        new BukkitRunnable() {
            int ticks = 0;
            int i = 0;                 // strikes made so far
            int planned = count;       // grows with kills, up to maxStrikes
            boolean hitMob = false;
            final Map<UUID, Integer> hits = new HashMap<>();

            /** The living target struck least often, nearest first. Players are never struck twice. */
            private LivingEntity next() {
                LivingEntity best = null;
                int fewest = Integer.MAX_VALUE;
                for (LivingEntity c : pool) {
                    if (!c.isValid() || c.isDead() || !c.getWorld().equals(p.getWorld())) continue;
                    int n = hits.getOrDefault(c.getUniqueId(), 0);
                    if (n > 0 && c instanceof Player) continue;
                    if (n < fewest) {
                        best = c;
                        fewest = n;
                    }
                }
                return best;
            }

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || !s.effectsApplied || s.form != koregous.fallen.model.Form.WRAITH) {
                    s.eclipseUntil = 0;
                    cancel();
                    return;
                }
                ticks++;
                if (ticks < startDelay) {
                    ring(from, zone * Math.min(1.0, ticks / (double) Math.max(1, startDelay)));
                    return;
                }
                if ((ticks - startDelay) % stepTicks != 0) return;
                LivingEntity e = i < planned ? next() : null;
                if (e == null) {
                    s.eclipseUntil = System.currentTimeMillis() + 300;
                    if (hitMob) plugin.skills().refundCharge(p, Skill.SHADOWSTEP); // the follow-up, PvE only
                    cancel();
                    return;
                }
                s.eclipseUntil = System.currentTimeMillis() + (stepTicks + 10) * 50L; // kills can lengthen the chain
                strike(e);
            }

            private void strike(LivingEntity e) {
                boolean repeat = hits.merge(e.getUniqueId(), 1, Integer::sum) > 1;
                i++;
                Location spot = WraithManager.behindTarget(e);
                Location here = p.getLocation();
                WraithManager.puff(here);
                if (spot != null) { // effects.enhanced: the blink leaves a purple trace and a spark where it lands
                    plugin.fx().afterimage(tier, here, spot, PURPLE);
                    plugin.fx().pillar(tier, spot, 0.5, 3.0, 8, PURPLE, DARK);
                }
                if (spot != null) {
                    spot.setPitch(here.getPitch());
                    p.teleport(spot);
                    p.setFallDistance(0);
                    WraithManager.puff(spot);
                }
                World ww = e.getWorld();
                ww.playSound(e.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.5f + 0.1f * i);
                ww.playSound(e.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.9f, 0.8f + 0.1f * i);
                ww.spawnParticle(Particle.SWEEP_ATTACK, e.getLocation().add(0, e.getHeight() * 0.6, 0), 1, 0, 0, 0, 0);
                ww.spawnParticle(Particle.DUST, e.getLocation().add(0, e.getHeight() * 0.6, 0), 14, 0.3, 0.4, 0.3, 0,
                        new Particle.DustOptions(Color.fromRGB(35, 10, 60), 1.5f));
                if (e instanceof Mob m) m.setTarget(null);
                if (!(e instanceof Player)) {
                    hitMob = true;
                    e.setNoDamageTicks(0); // strikes land faster than damage immunity wears off
                }
                plugin.skills().deal(p, SK, e, hitDamage * mult * (repeat ? repeatMult : 1.0));
                if (bleed) {
                    plugin.skills().bleed().apply(p, e, (int) (plugin.tuning().flat(SK, "bleed-seconds", 3) * 20),
                            plugin.tuning().flat(SK, "bleed-damage", 0.5), 20);
                }
                boolean killed = e.isDead() || !e.isValid();
                if (killed && !(e instanceof Player) && planned < maxStrikes) planned++;
                if (killed && refundOnKill) {
                    plugin.skills().addFrenzy(p, (int) plugin.tuning().flat(SK, "kill-frenzy", 1));
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Blind and slow every enemy in the zone, and make mobs forget the Wraith. */
    private void darken(Player p, Location center, double radius, int blindTicks) {
        World w = center.getWorld();
        for (LivingEntity e : w.getNearbyLivingEntities(center, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().touch(p, SK, e);
            e.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blindTicks, 0, false, false, false));
            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, blindTicks, 1, false, true, false));
            if (e instanceof Mob m) m.setTarget(null);
        }
        w.spawnParticle(Particle.SQUID_INK, center.clone().add(0, 1, 0), 60, radius / 3, 0.8, radius / 3, 0.02);
    }

    private void ring(Location c, double r) {
        World w = c.getWorld();
        int pts = Math.max(12, (int) (r * 6));
        for (int k = 0; k < pts; k++) {
            double a = 2 * Math.PI * k / pts;
            Location at = c.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r);
            w.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(25, 5, 45), 1.6f));
        }
    }
}
