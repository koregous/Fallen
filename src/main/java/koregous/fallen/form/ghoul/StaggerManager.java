package koregous.fallen.form.ghoul;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Stagger (poise) meter. Full-charge hits and skill hits fill a hidden poise bar on the target. When it breaks the
 * target is staggered: it is slowed, weakened and takes bonus damage for a short window, and the attacker gains
 * Frenzy. Timed swings now change how a fight plays out, not just a number. Bosses are immune.
 */
public final class StaggerManager {
    private static final class Poise {
        double value;
        long lastGain;
        long staggerUntil;
        long immuneUntil;
        UUID by;
    }

    private final FallenPlugin plugin;
    private final Map<UUID, Poise> poise = new HashMap<>();

    public StaggerManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    public boolean enabled() { return plugin.getConfig().getBoolean("stagger.enabled", true); }

    /** Damage multiplier bonus while the entity is staggered (0 if not). */
    public double bonus(Entity e) {
        Poise p = poise.get(e.getUniqueId());
        if (p == null || System.currentTimeMillis() >= p.staggerUntil) return 0;
        return plugin.getConfig().getDouble("stagger.damage-bonus", 0.3);
    }

    public boolean isStaggered(Entity e) { return bonus(e) > 0; }

    /** Adds poise damage from the attacker. A hit that breaks the bar staggers the target. */
    public void hit(Player attacker, LivingEntity target, double amount) {
        if (!enabled() || amount <= 0 || !plugin.targeting().isTarget(attacker, target)) return;
        var cfg = plugin.getConfig();
        AttributeInstance mh = target.getAttribute(Attribute.MAX_HEALTH);
        if (mh != null && mh.getValue() >= cfg.getDouble("stagger.immune-max-health", 100)) return; // bosses
        long now = System.currentTimeMillis();
        Poise p = poise.computeIfAbsent(target.getUniqueId(), k -> new Poise());
        if (now < p.staggerUntil || now < p.immuneUntil) return;
        p.by = attacker.getUniqueId();
        double threshold = Math.max(1, cfg.getDouble("stagger.threshold", 5));
        p.value = Math.min(threshold, p.value + amount);
        p.lastGain = now;

        World w = target.getWorld();
        Location top = target.getLocation().add(0, target.getHeight() + 0.2, 0);
        if (p.value >= threshold) {
            breakPoise(attacker, target, p, now);
        } else if (p.value >= threshold * 0.6) {
            // cue that the next hits will break it
            w.spawnParticle(Particle.CRIT, top, 4, 0.2, 0.1, 0.2, 0.05);
        }
    }

    /**
     * A short stagger that does not wait for the poise bar (Hunter's Howl inside Hunting Ground). Slowed, weakened and
     * taking bonus damage for the given time. It never shortens a stagger that is already running, gives the attacker
     * no Frenzy and starts no immunity window, so it cannot lock a target down. Bosses are immune.
     */
    public void force(Player attacker, LivingEntity target, double seconds) {
        if (!enabled() || seconds <= 0 || !plugin.targeting().isTarget(attacker, target)) return;
        AttributeInstance mh = target.getAttribute(Attribute.MAX_HEALTH);
        if (mh != null && mh.getValue() >= plugin.getConfig().getDouble("stagger.immune-max-health", 100)) return; // bosses
        long now = System.currentTimeMillis();
        Poise p = poise.computeIfAbsent(target.getUniqueId(), k -> new Poise());
        long until = now + (long) (seconds * 1000);
        if (until <= p.staggerUntil) return;
        p.by = attacker.getUniqueId();
        p.staggerUntil = until;
        int ticks = Math.max(1, (int) (seconds * 20));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, false, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ticks, 3, false, false, false));
        target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, target.getHeight() * 0.6, 0), 12, 0.3, 0.3, 0.3, 0.2);
    }

    private void breakPoise(Player attacker, LivingEntity target, Poise p, long now) {
        var cfg = plugin.getConfig();
        double secs = cfg.getDouble("stagger.seconds", 1.5);
        p.value = 0;
        p.staggerUntil = now + (long) (secs * 1000);
        p.immuneUntil = p.staggerUntil + (long) (cfg.getDouble("stagger.immune-seconds", 4) * 1000);
        int ticks = (int) (secs * 20);
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, false, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ticks, 3, false, false, false));

        World w = target.getWorld();
        Location c = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        w.playSound(c, Sound.ITEM_SHIELD_BREAK, 1f, 1.1f);
        w.spawnParticle(Particle.CRIT, c, 30, 0.4, 0.4, 0.4, 0.3);
        w.spawnParticle(Particle.DUST, c, 20, 0.4, 0.4, 0.4, 0, new Particle.DustOptions(Color.fromRGB(255, 200, 60), 1.4f));
        attacker.playSound(attacker.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.9f);
        floatText(attacker, c.clone().add(0, 0.6, 0), Component.text("STAGGER", NamedTextColor.GOLD), 20);

        int fz = cfg.getInt("stagger.frenzy", 1);
        if (fz > 0) plugin.skills().addFrenzy(attacker, fz);
    }

    /** Ranged poise value for skills: how much one skill hit counts, by skill. */
    public double skillPoise(Skill sk) {
        return plugin.getConfig().getDouble("stagger.skill-poise." + sk.id(), 2.0);
    }

    // ------------------------------------------------------------------ floating numbers

    /** A short-lived text above a hit, visible only to the attacker, so it never clutters other players' screens. */
    public void floatText(Player viewer, Location at, Component text, int lifeTicks) {
        if (!plugin.getConfig().getBoolean("feedback.damage-numbers", true)) return;
        TextDisplay td = at.getWorld().spawn(at, TextDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.text(text);
            d.setBillboard(Display.Billboard.CENTER);
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setShadowed(true);
            d.setViewRange(0.4f);
        });
        viewer.showEntity(plugin, td);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!td.isValid() || ++t > lifeTicks) { td.remove(); cancel(); return; }
                td.teleport(td.getLocation().add(0, 0.04, 0));
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    public void damageNumber(Player viewer, LivingEntity target, double dmg, TextColor color, boolean big) {
        if (dmg <= 0) return;
        Location at = target.getLocation().add(0, target.getHeight() + 0.3, 0)
                .add((Math.random() - 0.5) * 0.6, 0, (Math.random() - 0.5) * 0.6);
        String s = String.format(Locale.ROOT, dmg >= 10 ? "%.0f" : "%.1f", dmg);
        Component c = Component.text(s, color);
        floatText(viewer, at, big ? c.decorate(net.kyori.adventure.text.format.TextDecoration.BOLD) : c, big ? 18 : 14);
    }

    // ------------------------------------------------------------------ housekeeping

    private void tick() {
        long now = System.currentTimeMillis();
        long decay = (long) (plugin.getConfig().getDouble("stagger.decay-seconds", 3) * 1000);
        Iterator<Map.Entry<UUID, Poise>> it = poise.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Poise> en = it.next();
            Poise p = en.getValue();
            Entity e = Bukkit.getEntity(en.getKey());
            if (e == null || !e.isValid()) { it.remove(); continue; }
            if (now < p.staggerUntil) {
                e.getWorld().spawnParticle(Particle.CRIT, e.getLocation().add(0, e.getHeight() + 0.3, 0), 3, 0.2, 0.05, 0.2, 0.02);
            } else if (p.value > 0 && decay > 0 && now - p.lastGain > decay) {
                p.value = 0;
            }
            if (p.value <= 0 && now >= p.immuneUntil && now >= p.staggerUntil) it.remove();
        }
    }
}
