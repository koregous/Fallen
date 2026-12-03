package koregous.fallen.form.fiend;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class HexboltSkill implements ActiveSkill {
    private final FallenPlugin plugin;

    public HexboltSkill(FallenPlugin plugin) { this.plugin = plugin; }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        final double speed = t.val(Skill.HEXBOLT, "speed", tier);
        final double range = t.flat(Skill.HEXBOLT, "range", 32);
        final int frenzy = ticket.stacks();
        final double damage = t.flat(Skill.HEXBOLT, "damage", 5) + frenzy * t.flat(Skill.HEXBOLT, "frenzy-damage", 1.0);
        final int igniteTicks = (int) t.val(Skill.HEXBOLT, "ignite-ticks", tier);
        final int slowTicks = (int) t.val(Skill.HEXBOLT, "slow-ticks", tier);
        // Frenzy threshold: spending enough stacks makes the marks last longer
        final boolean longMark = frenzy >= plugin.getConfig().getInt("frenzy.thresholds.fiend-mark-bonus.stacks", 3);
        final long markMs = (long) ((t.flat(Skill.HEXBOLT, "mark-seconds", 8)
                + (longMark ? plugin.getConfig().getDouble("frenzy.thresholds.fiend-mark-bonus.seconds", 2) : 0)) * 1000);
        final double bonus = t.val(Skill.HEXBOLT, "mark-bonus", tier);
        final boolean pierce = tier >= 2 && choice == 1;
        final boolean chain = tier >= 2 && choice == 2;
        final boolean spread = tier >= 3;
        final int pierceMax = pierce ? Math.max(1, (int) t.flat(Skill.HEXBOLT, "pierce-max", 3)) : 1;

        final Vector dir = p.getEyeLocation().getDirection().normalize();
        final Location cur = p.getEyeLocation().add(dir.clone().multiply(0.8));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.8f);
        // the bolt is a Fire Charge, shown as an ItemDisplay moved by this code: it can never burn or break a block
        final ItemDisplay visual = FireChargeVisual.spawn(cur, 0.6f);

        new BukkitRunnable() {
            double travelled = 0;
            int hits = 0;
            final Set<UUID> hitSet = new HashSet<>();

            @Override
            public void cancel() throws IllegalStateException {
                FireChargeVisual.remove(visual);
                super.cancel();
            }

            @Override
            public void run() {
                if (!p.isOnline() || !visual.isValid()) { cancel(); return; }
                World w = cur.getWorld();
                for (int sub = 0; sub < 2; sub++) {
                    double step = speed / 2.0;
                    cur.add(dir.clone().multiply(step));
                    travelled += step;
                    w.spawnParticle(Particle.FLAME, cur, 3, 0.06, 0.06, 0.06, 0.005);
                    w.spawnParticle(Particle.SMOKE, cur, 1, 0.02, 0.02, 0.02, 0);

                    if (cur.getBlock().getType().isSolid()) {
                        impact(w);
                        cancel();
                        return;
                    }
                    for (LivingEntity e : w.getNearbyLivingEntities(cur, 0.9)) {
                        if (hitSet.contains(e.getUniqueId()) || !plugin.targeting().isTarget(p, e)) continue;
                        hitSet.add(e.getUniqueId());
                        hit(e);
                        hits++;
                        if (hits >= pierceMax) {
                            impact(w);
                            cancel();
                            return;
                        }
                    }
                    if (travelled >= range) { cancel(); return; }
                }
                FireChargeVisual.move(visual, cur);
            }

            private void impact(World w) {
                w.spawnParticle(Particle.FLAME, cur, 18, 0.3, 0.3, 0.3, 0.05);
                w.spawnParticle(Particle.LAVA, cur, 3, 0.2, 0.2, 0.2, 0);
                w.playSound(cur, Sound.ENTITY_GENERIC_BURN, 0.8f, 0.9f);
            }

            private void hit(LivingEntity e) {
                // read before the bolt changes the target: a Fiend builds Frenzy from range off burning/marked targets
                boolean wasMarked = plugin.marks().bonus(e) > 0;
                boolean wasBurning = e.getFireTicks() > 0;
                ticket.commit(); // the bolt landed: spend the Frenzy (a bolt that hits a wall or expires keeps it)
                plugin.skills().deal(p, Skill.HEXBOLT, e, damage);
                plugin.marks().mark(e, markMs, bonus, spread);
                plugin.skills().grantFullCharge(p);
                int gain = 0;
                if (wasBurning) gain += plugin.getConfig().getInt("frenzy.fiend-sources.hexbolt-burning-target", 1);
                if (wasMarked) gain += plugin.getConfig().getInt("frenzy.fiend-sources.hexbolt-marked-target", 1);
                if (gain > 0) plugin.skills().addFrenzy(p, gain);
                // tier 1+: the bolt sears and slows what it hits
                if (e.isValid() && !e.isDead()) {
                    if (igniteTicks > 0) e.setFireTicks(Math.max(e.getFireTicks(), igniteTicks));
                    if (slowTicks > 0) e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, 1, false, true, false));
                }
                if (chain) chainFrom(e);
            }

            private void chainFrom(LivingEntity origin) {
                int count = (int) t.flat(Skill.HEXBOLT, "chain-count", 2);
                double radius = t.flat(Skill.HEXBOLT, "chain-radius", 6);
                double chainDmg = t.flat(Skill.HEXBOLT, "chain-damage", 2);
                List<LivingEntity> near = new ArrayList<>();
                for (LivingEntity e : origin.getWorld().getNearbyLivingEntities(origin.getLocation(), radius)) {
                    if (!e.equals(origin) && plugin.targeting().isTarget(p, e)) near.add(e);
                }
                near.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(origin.getLocation())));
                for (int i = 0; i < Math.min(count, near.size()); i++) {
                    LivingEntity e = near.get(i);
                    line(origin.getEyeLocation(), e.getEyeLocation());
                    plugin.skills().deal(p, Skill.HEXBOLT, e, chainDmg);
                    plugin.marks().mark(e, markMs, bonus, spread);
                }
            }

            private void line(Location a, Location b) {
                Vector v = b.toVector().subtract(a.toVector());
                double len = v.length();
                if (len < 0.1) return;
                v.normalize();
                for (double s = 0; s < len; s += 0.4) {
                    a.getWorld().spawnParticle(Particle.FLAME, a.clone().add(v.clone().multiply(s)), 1, 0, 0, 0, 0);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
