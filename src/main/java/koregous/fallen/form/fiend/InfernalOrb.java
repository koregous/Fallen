package koregous.fallen.form.fiend;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * The Fiend's signature weapon. Right click shoots a bolt of fire (a lighter Hexfire: no mark, no Frenzy).
 * Numbers live under skills.soul_siphon.orb-* and follow the Soul Siphon tier.
 */
public final class InfernalOrb {
    private final FallenPlugin plugin;

    public InfernalOrb(FallenPlugin plugin) { this.plugin = plugin; }

    public void fire(Player p) {
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.FIEND || p.isDead()
                || p.getGameMode() == GameMode.SPECTATOR) return;
        long now = System.currentTimeMillis();
        if (now < s.orbReadyAt || s.channelUntil > now || s.hexChargeUntil > now) return;

        var t = plugin.tuning();
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(Skill.SOUL_SIPHON);
        final double cooldown = t.flat(Skill.SOUL_SIPHON, "orb-cooldown", 1.7);
        final double speed = t.flat(Skill.SOUL_SIPHON, "orb-speed", 1.4);
        final double range = t.flat(Skill.SOUL_SIPHON, "orb-range", 24);
        final double damage = t.val(Skill.SOUL_SIPHON, "orb-damage", tier);
        final int igniteTicks = (int) t.val(Skill.SOUL_SIPHON, "orb-ignite-ticks", tier);
        final int frenzyPerHit = plugin.getConfig().getInt("frenzy.fiend-sources.orb-hit", 1);

        s.orbReadyAt = now + (long) (cooldown * 1000);
        p.setCooldown(Material.FIRE_CHARGE, (int) Math.ceil(cooldown * 20)); // the item greys out for the cooldown

        final Vector dir = p.getEyeLocation().getDirection().normalize();
        final Location cur = p.getEyeLocation().add(dir.clone().multiply(0.8));
        final ItemDisplay visual = FireChargeVisual.spawn(cur, 0.45f);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.9f, 1.1f);

        new BukkitRunnable() {
            double travelled = 0;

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
                    w.spawnParticle(Particle.FLAME, cur, 2, 0.05, 0.05, 0.05, 0.005);
                    w.spawnParticle(Particle.SMOKE, cur, 1, 0.03, 0.03, 0.03, 0);
                    if (cur.getBlock().getType().isSolid()) { impact(w); cancel(); return; }
                    for (LivingEntity e : w.getNearbyLivingEntities(cur, 0.9)) {
                        if (!plugin.targeting().isTarget(p, e)) continue;
                        hit(e);
                        impact(w);
                        cancel();
                        return;
                    }
                    if (travelled >= range) { cancel(); return; }
                }
                FireChargeVisual.move(visual, cur);
            }

            private void impact(World w) {
                w.spawnParticle(Particle.FLAME, cur, 14, 0.25, 0.25, 0.25, 0.04);
                w.spawnParticle(Particle.LAVA, cur, 3, 0.2, 0.2, 0.2, 0);
                w.playSound(cur, Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.4f);
            }

            private void hit(LivingEntity e) {
                plugin.skills().dealQuiet(p, e, damage);
                plugin.stagger().damageNumber(p, e, damage, NamedTextColor.GOLD, false);
                if (e.isValid() && !e.isDead() && igniteTicks > 0) e.setFireTicks(Math.max(e.getFireTicks(), igniteTicks));
                // the Orb is the Fiend's steady Frenzy source: every bolt that lands builds some
                if (frenzyPerHit > 0) plugin.skills().addFrenzy(p, frenzyPerHit);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
