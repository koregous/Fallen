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
import java.util.List;

/**
 * Skill 3, the Wraith ultimate. A zone of darkness blinds enemies around you, then you blink between up to N of them
 * and strike each one from behind. You cannot be hurt while it runs. Needs full Frenzy and spends all of it.
 */
public final class EclipseSkill implements ActiveSkill {
    private static final Skill SK = Skill.ECLIPSE;
    private static final Color VIOLET = Color.fromRGB(140, 60, 220);
    private static final Color CRIMSON = Color.fromRGB(215, 20, 45);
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
        if (targets.size() > count) targets = new ArrayList<>(targets.subList(0, count));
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
        final List<LivingEntity> chain = targets;
        final double zone = radius;

        // darkness first: everything in the zone is blinded, slowed, and forgets about you
        World w = from.getWorld();
        w.playSound(from, Sound.ENTITY_WARDEN_SONIC_CHARGE, 0.9f, 1.6f);
        w.playSound(from, Sound.ENTITY_ENDERMAN_STARE, 0.7f, 0.5f);
        darken(p, from, zone, blindTicks);

        long total = startDelay + (long) stepTicks * chain.size() + 10;
        s.eclipseUntil = System.currentTimeMillis() + total * 50L;
        plugin.fx().dome(tier, from, zone, (int) total, CRIMSON, VIOLET); // effects.enhanced: a shadow dome over the zone

        new BukkitRunnable() {
            int ticks = 0;
            int i = 0;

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
                if (i >= chain.size()) {
                    s.eclipseUntil = System.currentTimeMillis() + 300;
                    cancel();
                    return;
                }
                LivingEntity e = chain.get(i++);
                if (!e.isValid() || e.isDead()) return; // already gone: the next step follows on the next beat
                strike(e);
            }

            private void strike(LivingEntity e) {
                Location spot = WraithManager.behindTarget(e);
                Location here = p.getLocation();
                WraithManager.puff(here);
                if (spot != null) { // effects.enhanced: the blink leaves a red trace and a spark of red where it lands
                    plugin.fx().afterimage(tier, here, spot, CRIMSON);
                    plugin.fx().pillar(tier, spot, 0.5, 3.0, 8, CRIMSON, DARK);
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
                plugin.skills().deal(p, SK, e, hitDamage * mult);
                if (bleed) {
                    plugin.skills().bleed().apply(p, e, (int) (plugin.tuning().flat(SK, "bleed-seconds", 3) * 20),
                            plugin.tuning().flat(SK, "bleed-damage", 0.5), 20);
                }
                if ((e.isDead() || !e.isValid()) && refundOnKill) {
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
