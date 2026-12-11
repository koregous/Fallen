package koregous.fallen.form.lycan;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.api.BannerZoneProvider;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import org.bukkit.entity.Entity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class HowlSkill implements ActiveSkill {
    /** Tier 3 Hunter's Mark: who marked this enemy and until when (epoch ms). */
    private record Mark(UUID caster, long until) {}

    private final FallenPlugin plugin;
    private final Map<UUID, Mark> marks = new HashMap<>();

    public HowlSkill(FallenPlugin plugin) { this.plugin = plugin; }

    /**
     * Hunter's Mark (Howl tier 3): damage multiplier the caster deals to an enemy their Howl marked, 1.0 when it is not
     * marked (or marked by someone else, or the mark ran out). Applies to the Lycan's melee hits and skill damage.
     */
    public double markMultiplier(Player caster, Entity target) {
        if (marks.isEmpty()) return 1.0;
        Mark m = marks.get(target.getUniqueId());
        if (m == null) return 1.0;
        if (m.until() <= System.currentTimeMillis() || !target.isValid()) {
            marks.remove(target.getUniqueId());
            return 1.0;
        }
        if (!m.caster().equals(caster.getUniqueId())) return 1.0;
        return 1.0 + Math.max(0, plugin.tuning().flat(Skill.HOWL, "mark-bonus", 0.15));
    }

    /** Drops every mark this wolf placed (form ended, death, quit). */
    public void clearMarks(Player caster) {
        marks.values().removeIf(m -> m.caster().equals(caster.getUniqueId()));
    }

    private void mark(Player caster, LivingEntity e, int ticks) {
        marks.put(e.getUniqueId(), new Mark(caster.getUniqueId(), System.currentTimeMillis() + ticks * 50L));
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        final int frenzy = ticket.stacks();
        ticket.commit(); // Howl always resolves: spend on cast
        double radius = t.val(Skill.HOWL, "radius", tier);
        int buff = (int) (t.flat(Skill.HOWL, "buff-seconds", 8) * 20);
        double weak = t.flat(Skill.HOWL, "weak-mob-max-health", 30);
        World w = p.getWorld();
        Location c = p.getLocation();

        w.playSound(c, Sound.ENTITY_WOLF_GROWL, 1.5f, 0.7f);
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            w.spawnParticle(Particle.CLOUD, c.clone().add(Math.cos(a) * radius, 0.3, Math.sin(a) * radius), 1, 0, 0, 0, 0);
        }

        // allies: every nearby player, caster included
        for (Player ally : w.getNearbyPlayers(c, radius)) {
            if (ally.getGameMode() == GameMode.SPECTATOR) continue;
            if (!ally.equals(p) && !plugin.targeting().isAlly(p, ally)) continue; // never buff an enemy player
            ally.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, buff, 0, false, true, true));
            if (tier >= 2 && choice == 1) {
                ally.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, buff, 1, false, true, true));
            } else if (tier >= 2 && choice == 2) {
                ally.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, buff, 0, false, true, true));
            }
        }

        // Panic button: every Frenzy stack spent heals more the lower the wolf is (Blood Moon counts as already wounded),
        // and allies in range get a share. Overflow past full health becomes Gorge for the caster.
        if (frenzy > 0) {
            Session ws = plugin.forms().peek(p);
            double lo = t.flat(Skill.HOWL, "heal-per-frenzy-min", 1.0);
            double hi = t.flat(Skill.HOWL, "heal-per-frenzy-max", 2.0);
            double heal = frenzy * (lo + (hi - lo) * plugin.passives().ferocity(p, ws)); // read BEFORE healing
            if (plugin.passives().healGorge(p, ws, heal) > 0) {
                w.spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), Math.min(6, frenzy), 0.4, 0.2, 0.4, 0);
            }
            double share = t.flat(Skill.HOWL, "ally-heal-share", 0.5);
            if (share > 0) {
                for (Player ally : w.getNearbyPlayers(c, radius)) {
                    if (ally.equals(p) || ally.isDead() || ally.getGameMode() == GameMode.SPECTATOR) continue;
                    if (!plugin.targeting().isAlly(p, ally)) continue;
                    AttributeInstance am = ally.getAttribute(Attribute.MAX_HEALTH);
                    if (am == null) continue;
                    double give = Math.min(am.getValue() - ally.getHealth(), heal * share);
                    if (give <= 0) continue;
                    ally.setHealth(ally.getHealth() + give);
                    w.spawnParticle(Particle.HEART, ally.getLocation().add(0, 1.8, 0), 3, 0.3, 0.2, 0.3, 0);
                }
            }
        }

        // tier 1+: cow every hostile in range
        double cow = t.val(Skill.HOWL, "cow-seconds", tier);
        if (cow > 0) {
            int ct = (int) (cow * 20);
            for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
                if (!(e instanceof Enemy) || !plugin.targeting().isTarget(p, e)) continue;
                e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ct, 1, false, true, false));
                e.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ct, 0, false, true, false));
            }
        }

        // pull weak hostile mobs onto the caster
        for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
            plugin.skills().touch(p, Skill.HOWL, e);
            if (e instanceof Mob m && e instanceof Enemy && plugin.targeting().isTarget(p, e)) {
                AttributeInstance max = m.getAttribute(Attribute.MAX_HEALTH);
                if (max != null && max.getValue() <= weak) m.setTarget(p);
            }
        }

        // every tier: hostile mobs near you glow through walls for a while
        double glowRadius = t.val(Skill.HOWL, "reveal-radius", tier);
        int glowTicks = (int) (t.flat(Skill.HOWL, "reveal-seconds", 8) * 20);
        for (LivingEntity e : w.getNearbyLivingEntities(c, glowRadius)) {
            if (!(e instanceof Enemy) || plugin.targeting().isImp(e) || !plugin.targeting().isTarget(p, e)) continue;
            glow(e, glowTicks);
        }

        // tier 3 (Hunter's Mark): reveal enemies in a wider radius and mark them for extra damage from this wolf
        if (tier >= 3) {
            long now = System.currentTimeMillis();
            marks.values().removeIf(m -> m.until() <= now);
            double reveal = radius * t.flat(Skill.HOWL, "reveal-multiplier", 2.0);
            int ticks = (int) (t.flat(Skill.HOWL, "reveal-seconds", 8) * 20);
            for (LivingEntity e : w.getNearbyLivingEntities(c, reveal)) {
                if (!plugin.targeting().isTarget(p, e)) continue;
                glow(e, ticks);
                mark(p, e, ticks);
            }
            BannerZoneProvider bz = plugin.api().bannerZones();
            if (bz != null) {
                for (LivingEntity e : bz.capturingEnemies(p)) {
                    glow(e, ticks);
                    mark(p, e, ticks);
                }
            }
        }
    }

    private void glow(LivingEntity e, int ticks) {
        e.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, false, false, false));
    }
}
