package koregous.fallen.form.harpy;

import koregous.fallen.FallenPlugin;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** The Harpy's look: feather-gold wings and moving air. Base tiers included; Fx adds more from effects.min-tier. */
final class HarpyEffects {
    static final Color FEATHER = Color.fromRGB(242, 235, 184);
    static final Color GOLD = Color.fromRGB(255, 200, 70);
    static final Color WHITE = Color.WHITE;

    private HarpyEffects() { }

    /** A pair of wings behind the player. span scales them, raise (-1..1) lifts or lowers the tips. */
    static void wings(Player p, double span, double raise) {
        World w = p.getWorld();
        Vector f = p.getLocation().getDirection().setY(0);
        if (f.lengthSquared() < 1.0e-4) f = new Vector(0, 0, 1);
        f.normalize();
        Vector side = new Vector(-f.getZ(), 0, f.getX());
        Location root = p.getLocation().add(0, 1.3, 0).subtract(f.clone().multiply(0.35));
        Particle.DustOptions bone = new Particle.DustOptions(GOLD, 1.0f);
        Particle.DustOptions plume = new Particle.DustOptions(FEATHER, 0.8f);
        for (int dir = -1; dir <= 1; dir += 2) {
            for (int i = 1; i <= 9; i++) {
                double t = i / 9.0;
                double out = 2.1 * span * t;
                double up = Math.sin(t * Math.PI * 0.75) * 0.8 * span + raise * t * 0.7;
                Location top = root.clone().add(side.clone().multiply(dir * out)).add(0, up, 0);
                w.spawnParticle(Particle.DUST, top, 1, 0, 0, 0, 0, bone);
                double len = (0.35 + 0.75 * t) * span; // flight feathers, longest near the tip
                for (double d = 0.22; d <= len; d += 0.22) {
                    w.spawnParticle(Particle.DUST, top.clone().add(0, -d, 0), 1, 0, 0, 0, 0, plume);
                }
            }
        }
    }

    /** Light wake while airborne. */
    static void drift(Player p) {
        p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 0.6, 0), 2, 0.3, 0.3, 0.3, 0,
                new Particle.DustOptions(FEATHER, 0.9f));
    }

    /** A rising spiral of wind. */
    static void column(Location base, double radius, double height, int tick) {
        World w = base.getWorld();
        for (int arm = 0; arm < 3; arm++) {
            for (int i = 0; i < 8; i++) {
                double y = (i * (height / 8) + tick * 0.25) % height;
                double a = arm * (Math.PI * 2 / 3) + y * 1.2 + tick * 0.2;
                Location at = base.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius);
                w.spawnParticle(Particle.CLOUD, at, 0, 0, 0.25, 0, 1.0);
                if (i % 2 == 0) w.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, new Particle.DustOptions(FEATHER, 1.2f));
            }
        }
    }

    static void diveStrike(FallenPlugin plugin, int tier, LivingEntity target) {
        World w = target.getWorld();
        Location at = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        w.spawnParticle(Particle.SWEEP_ATTACK, at, 3, 0.4, 0.3, 0.4, 0);
        w.spawnParticle(Particle.CRIT, at, 20, 0.3, 0.4, 0.3, 0.4);
        w.spawnParticle(Particle.GUST, at, 1, 0, 0, 0, 0);
        w.playSound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.3f);
        w.playSound(at, Sound.ENTITY_BREEZE_WIND_BURST, 0.6f, 1.4f);
        plugin.fx().feathers(tier, at, 6);
        plugin.fx().sphereBurst(tier, at, 2.0, GOLD, WHITE, 6);
    }
}
