package koregous.fallen.form.harpy;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.skill.Telegraph;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Ultimate: rise, hover while the target circle spreads at your aim, then slam down. */
public final class SkyfallSkill implements ActiveSkill {
    private static final Skill SK = Skill.SKYFALL;

    private final FallenPlugin plugin;
    private final HarpyManager harpy;
    private final GaleSkill gale;
    private final Map<UUID, BukkitTask> casts = new HashMap<>();

    public SkyfallSkill(FallenPlugin plugin, HarpyManager harpy, GaleSkill gale) {
        this.plugin = plugin;
        this.harpy = harpy;
        this.gale = gale;
    }

    private enum Phase { RISE, HOVER, DIVE }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        final int stacks = ticket.stacks();
        ticket.commit(); // ultimates always spend on cast, even if the hover is broken
        final double radius = tier >= 2 && choice == 1 ? t.flat(SK, "radius-branch-a", 9) : t.flat(SK, "radius", 7);
        final int hoverTicks = (int) Math.round(t.val(SK, "hover-seconds", tier) * 20);
        final double startY = p.getLocation().getY();

        harpy.takeOff(s);
        s.skyfallUntil = System.currentTimeMillis() + 10_000L;
        s.skyfallDamageTaken = 0;
        p.setVelocity(new Vector(0, t.flat(SK, "rise-power", 1.65), 0));
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 2f, 0.7f);
        w.playSound(p.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_3, 1.5f, 0.8f);
        w.spawnParticle(Particle.GUST_EMITTER_LARGE, p.getLocation(), 1, 0, 0, 0, 0);
        p.showTitle(Title.title(Component.text("SKYFALL", NamedTextColor.YELLOW),
                Component.text("Aim...", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(700), Duration.ofMillis(300))));

        BukkitTask task = new BukkitRunnable() {
            Phase phase = Phase.RISE;
            int ticks = 0;
            double lastY = startY;
            double peakY = startY;
            Location target = p.getLocation();

            @Override
            public void run() {
                Session cur = plugin.forms().peek(p);
                if (cur != s || !p.isOnline() || p.isDead() || !cur.effectsApplied || cur.form != Form.HARPY
                        || p.getWorld() != w || cur.skyfallUntil == 0) {
                    abort(p, cur == s ? s : null);
                    cancel();
                    return;
                }
                ticks++;
                Location here = p.getLocation();
                peakY = Math.max(peakY, here.getY());
                switch (phase) {
                    case RISE -> {
                        HarpyEffects.column(here.clone().subtract(0, 2, 0), 1.0, 3, ticks);
                        boolean topped = ticks > 6 && here.getY() <= lastY + 0.05;
                        lastY = here.getY();
                        if (topped || ticks >= 24) {
                            phase = Phase.HOVER;
                            ticks = 0;
                        }
                    }
                    case HOVER -> {
                        p.setVelocity(new Vector(0, 0.04, 0));
                        double prog = Math.min(1.0, ticks / (double) hoverTicks);
                        target = onGround(Telegraph.aimPoint(p, t.flat(SK, "cast-range", 40), 12));
                        if (ticks % 2 == 0) {
                            Telegraph.ring(target, Math.max(0.6, radius * prog), HarpyEffects.GOLD, 2.0f);
                            Telegraph.ring(target, radius, HarpyEffects.FEATHER, 1.0f);
                            HarpyEffects.wings(p, 2.0, 0.35 * Math.sin(ticks * 0.4));
                        }
                        plugin.fx().vortex(tier, target, radius, prog, ticks, HarpyEffects.GOLD, HarpyEffects.WHITE);
                        if (ticks % 8 == 0) w.playSound(here, Sound.ENTITY_PHANTOM_FLAP, 1.5f, (float) (0.7 + prog));
                        if (ticks >= hoverTicks) {
                            phase = Phase.DIVE;
                            ticks = 0;
                            w.playSound(here, Sound.ITEM_TRIDENT_THROW, 2f, 0.6f);
                            w.playSound(target, Sound.ENTITY_PHANTOM_SWOOP, 2f, 0.8f);
                        }
                    }
                    case DIVE -> {
                        Vector to = target.toVector().subtract(here.toVector());
                        @SuppressWarnings("deprecation")
                        boolean down = ticks > 2 && p.isOnGround();
                        if (down || to.length() < 2.0 || ticks >= 30) {
                            casts.remove(p.getUniqueId());
                            cancel();
                            s.skyfallUntil = 0;
                            p.setVelocity(new Vector(0, 0, 0));
                            impact(p, s, here, radius, tier, choice, stacks, peakY - here.getY());
                            return;
                        }
                        p.setVelocity(to.normalize().multiply(t.flat(SK, "dive-speed", 1.9)));
                        w.spawnParticle(Particle.END_ROD, here.clone().add(0, 1, 0), 4, 0.2, 0.2, 0.2, 0.02);
                        w.spawnParticle(Particle.CLOUD, here.clone().add(0, 1.5, 0), 6, 0.3, 0.3, 0.3, 0.02);
                        HarpyEffects.wings(p, 0.9, 1.0); // wings swept back
                        if (ticks % 2 == 0) Telegraph.ring(target, radius, HarpyEffects.GOLD, 2.0f);
                    }
                }
            }
        }.runTaskTimer(plugin, 2L, 1L);

        BukkitTask old = casts.put(p.getUniqueId(), task);
        if (old != null) old.cancel();
    }

    /** Aiming at open sky returns a point in mid-air: drop it to the surface below. */
    private static Location onGround(Location at) {
        for (int i = 0; i < 48 && at.getBlock().getRelative(0, -1, 0).isPassable(); i++) at.subtract(0, 1, 0);
        return at.add(0, 0.1, 0);
    }

    private void impact(Player p, Session s, Location c, double radius, int tier, int choice, int stacks, double height) {
        var t = plugin.tuning();
        World w = c.getWorld();
        harpy.land(s, System.currentTimeMillis());
        s.diveReady = false;

        double damage = t.flat(SK, "damage", 8)
                + Math.min(Math.max(0, height), t.flat(SK, "max-height", 14)) * t.flat(SK, "damage-per-block", 0.5)
                + stacks * t.flat(SK, "frenzy-damage", 1.0);
        double refund = tier >= 3 ? t.val(SK, "cooldown", tier) * t.flat(SK, "kill-refund", 0.2) : 0;

        for (LivingEntity e : w.getNearbyLivingEntities(c, radius, 4.0, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            Vector out = e.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (out.lengthSquared() > radius * radius) continue;
            if (out.lengthSquared() < 1.0e-4) out = new Vector(0, 0, 1);
            e.setNoDamageTicks(0);
            plugin.skills().deal(p, SK, e, damage);
            if (e.isDead() || e.getHealth() <= 0) {
                if (refund > 0) plugin.skills().reduceCooldown(p, SK, refund);
                continue;
            }
            e.setVelocity(out.normalize().multiply(0.6).setY(t.flat(SK, "knock-up", 0.9)));
            if (tier >= 2 && choice == 2) gale.lift(p, e, tier, 0, null); // Cloudbreak
        }

        w.spawnParticle(Particle.EXPLOSION_EMITTER, c, 2, 1, 0.3, 1, 0);
        w.spawnParticle(Particle.GUST_EMITTER_LARGE, c, 3, radius / 3, 0.2, radius / 3, 0);
        w.spawnParticle(Particle.CLOUD, c, 120, radius / 3, 0.3, radius / 3, 0.25);
        for (double r = 1.5; r <= radius; r += 1.8) Telegraph.ring(c.clone(), r, HarpyEffects.GOLD, 2.0f);
        HarpyEffects.wings(p, 2.6, -0.8);
        w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 2.5f, 0.7f);
        w.playSound(c, Sound.ENTITY_BREEZE_WIND_BURST, 2.5f, 0.6f);
        w.playSound(c, Sound.ITEM_TRIDENT_THUNDER, 1.5f, 1.2f);
        plugin.fx().pillar(tier, c, 2.5, 16, 14, HarpyEffects.GOLD, HarpyEffects.WHITE);
        plugin.fx().cracks(tier, c, radius, 8, Material.STONE);
        plugin.fx().feathers(tier, c.clone().add(0, 1.5, 0), 24);
        plugin.fx().blast(tier, p, c, radius * 0.6);
    }

    /** Called with the final damage taken. Only the rise and hover can be broken. */
    public void onDamaged(Player p, double amount) {
        Session s = plugin.forms().peek(p);
        if (s == null || s.skyfallUntil == 0) return;
        s.skyfallDamageTaken += amount;
        if (s.skyfallDamageTaken <= plugin.tuning().flat(SK, "fizzle-damage-threshold", 8)) return;
        abort(p, s);
        int tier = plugin.store().get(p).tier(SK);
        plugin.skills().reduceCooldown(p, SK,
                plugin.tuning().val(SK, "cooldown", tier) * plugin.tuning().flat(SK, "fizzle-refund", 0.5));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PHANTOM_HURT, 1.5f, 0.7f);
        p.sendActionBar(plugin.msg().raw("skyfall-fizzle"));
    }

    /** Stops the cast. The Harpy stays lifted, so the way down is still safe. */
    public void abort(Player p, Session s) {
        BukkitTask task = casts.remove(p.getUniqueId());
        if (task != null) task.cancel();
        if (s != null) {
            s.skyfallUntil = 0;
            s.skyfallDamageTaken = 0;
        }
    }
}
