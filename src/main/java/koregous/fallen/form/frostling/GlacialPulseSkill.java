package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Skill 2, Glacial Pulse (the shatter): a pulse of frost around the caster. Enemies that are frozen shatter for big burst damage;
 * everything else is chilled, slowed and lightly hurt, so the pulse also sets the next shatter up. An optional root
 * before the pulse ({@code root-seconds}, off by default) is still supported.
 */
public final class GlacialPulseSkill implements ActiveSkill {
    private static final Skill SK = Skill.GLACIAL_PULSE;
    private final FallenPlugin plugin;
    private final FrostEffects frost;

    public GlacialPulseSkill(FallenPlugin plugin, FrostEffects frost) {
        this.plugin = plugin;
        this.frost = frost;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        int rootTicks = (int) Math.round(plugin.tuning().val(SK, "root-seconds", tier) * 20);
        Location c = p.getLocation();
        c.getWorld().playSound(c, Sound.BLOCK_POWDER_SNOW_STEP, 1f, 0.6f);
        // no root while Frostborn's immunity is on (snow or your own Winter Storm): you cannot be slowed then
        if (rootTicks <= 0 || plugin.passives().snowProtected(p)) {
            pulse(p, tier, choice, ticket);
            return;
        }
        Session s = plugin.forms().peek(p);
        if (s != null) s.rootUntil = System.currentTimeMillis() + rootTicks * 50L;
        // the caster is the one rooted: this is our own effect, so Frostborn's cleanse must let it through
        plugin.passives().bypassCleanse(() ->
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, rootTicks, 6, false, false, false)));
        p.setVelocity(new Vector(0, Math.min(0, p.getVelocity().getY()), 0));
        FrostEffects.ring(c, 1.2, 16, 0.2);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || p.isDead()) return;
            pulse(p, tier, choice, ticket);
        }, rootTicks);
    }

    private void pulse(Player p, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        ChillManager chill = plugin.skills().chill();
        double radius = t.val(SK, "radius", tier);
        double shatter = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.5);
        if (tier >= 2 && choice == 1) shatter *= t.flat(SK, "burst-branch-a-mult", 1.5);
        double chilledDamage = t.flat(SK, "chilled-damage", 3);
        int stacks = (int) t.flat(SK, "chill-stacks", 1);
        boolean spread = tier >= 2 && choice == 2;
        int spreadStacks = (int) t.flat(SK, "spread-stacks", 2);
        double spreadRadius = t.flat(SK, "spread-radius", 4);
        int slowTicks = (int) (t.flat(SK, "slow-seconds", 3) * 20);
        int slowAmp = (int) t.flat(SK, "slow-amplifier", 0);
        double refundEach = t.val(SK, "refund-per-burst", tier);
        double refundMax = t.flat(SK, "refund-max-seconds", 9);

        Location c = p.getLocation();
        World w = c.getWorld();
        w.playSound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.8f);
        w.playSound(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.9f);
        for (double r = 1; r <= radius; r += Math.max(1, radius / 4)) FrostEffects.ring(c, r, (int) (12 + r * 6), 0.3);
        w.spawnParticle(Particle.SNOWFLAKE, c.clone().add(0, 1, 0), 40, radius / 3, 0.5, radius / 3, 0.05);

        // who is frozen is decided before anything happens, so a Glacial Pulse cannot make a chain of shatters in one pulse
        List<LivingEntity> targets = new ArrayList<>();
        Set<UUID> frozenAtStart = new HashSet<>();
        for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            targets.add(e);
            if (chill.isFrozen(e)) frozenAtStart.add(e.getUniqueId());
        }

        int bursts = 0;
        List<Location> shattered = new ArrayList<>();
        for (LivingEntity e : targets) {
            e.setNoDamageTicks(0); // an instant hit must not be swallowed by a hit a moment ago
            if (frozenAtStart.contains(e.getUniqueId())) {
                Location at = e.getLocation().add(0, e.getHeight() / 2, 0);
                plugin.skills().deal(p, SK, e, shatter);
                chill.shatter(e);
                w.spawnParticle(Particle.SNOWFLAKE, at, 30, 0.3, 0.4, 0.3, 0.12);
                w.spawnParticle(Particle.ITEM_SNOWBALL, at, 16, 0.3, 0.4, 0.3, 0.06);
                w.playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
                shattered.add(at);
                bursts++;
            } else {
                plugin.skills().deal(p, SK, e, chilledDamage);
                chill.addStacks(p, e, stacks);
                frost.slow(e, slowTicks, slowAmp);
            }
        }

        if (spread && !shattered.isEmpty()) {
            Set<UUID> seen = new HashSet<>(frozenAtStart);
            for (Location at : shattered) {
                for (LivingEntity e : w.getNearbyLivingEntities(at, spreadRadius)) {
                    if (!plugin.targeting().isTarget(p, e) || !seen.add(e.getUniqueId())) continue;
                    chill.addStacks(p, e, spreadStacks);
                }
            }
        }

        if (bursts > 0) {
            ticket.commit(); // Frenzy is spent on a shatter
            plugin.skills().grantFullCharge(p);
            plugin.skills().addFrenzy(p, plugin.getConfig().getInt("frenzy.frostling-sources.pulse-burst", 1));
            if (refundEach > 0) plugin.skills().reduceCooldown(p, SK, Math.min(refundMax, refundEach * bursts));
        }
    }
}
