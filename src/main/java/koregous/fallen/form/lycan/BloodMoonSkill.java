package koregous.fallen.form.lycan;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.skill.Telegraph;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Msg;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Duration;
import java.util.Locale;

/**
 * Lycan ultimate. Needs full Frenzy and spends all of it. For a short window the wolf is larger, faster, heals
 * from its hits and cannot be slowed or knocked back; kills extend the window. The cooldown starts when it ends,
 * and a wolf that ran out of enemies pays with a short Exhaustion.
 */
public final class BloodMoonSkill implements ActiveSkill {
    private static final Skill SK = Skill.BLOOD_MOON;
    private static final Color BLOOD = Color.fromRGB(170, 10, 10);

    private final FallenPlugin plugin;

    public BloodMoonSkill(FallenPlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ queries used by the combat listener

    public boolean active(Session s) {
        return s != null && s.bloodMoonUntil > System.currentTimeMillis();
    }

    /** Multiplier on the claw bonus while Blood Moon is active (1.0 otherwise). */
    public double clawMultiplier(Session s) {
        return active(s) ? plugin.tuning().flat(SK, "claw-multiplier", 1.5) : 1.0;
    }

    /** Fraction of final melee damage healed (0 when inactive). Tier 2A raises it. */
    public double lifesteal(Player p, Session s) {
        if (!active(s)) return 0;
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(SK);
        if (tier >= 2 && d.choice(SK) == 1) return plugin.tuning().flat(SK, "lifesteal-branch-a", 0.35);
        return plugin.tuning().flat(SK, "lifesteal", 0.20);
    }

    // ------------------------------------------------------------------ cast

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        ticket.commit(); // ultimates always spend on cast
        plugin.skills().grantFullCharge(p);

        long now = System.currentTimeMillis();
        long dur = (long) (t.val(SK, "duration-seconds", tier) * 1000);
        long cap = (long) (t.flat(SK, "max-duration-seconds", 20) * 1000);
        s.bloodMoonUntil = now + Math.min(dur, cap);
        s.bloodMoonMaxUntil = now + cap;
        s.bloodMoonKills = 0;
        s.rendCount = 0;
        s.exhaustedUntil = 0;
        plugin.passives().applyBloodMoon(p);
        plugin.skills().holdCooldown(p, SK); // the cooldown starts when Blood Moon ends, not now
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        p.removePotionEffect(PotionEffectType.WEAKNESS);

        // feedback: everyone nearby hears it and sees why this wolf is suddenly huge
        World w = p.getWorld();
        Location at = p.getLocation();
        w.playSound(at, Sound.ENTITY_WOLF_AMBIENT, 2.5f, 0.6f);
        w.playSound(at, Sound.ENTITY_RAVAGER_ROAR, 1.5f, 0.7f);
        w.spawnParticle(Particle.DUST, at.clone().add(0, 1, 0), 80, 0.8, 1.0, 0.8, 0, new Particle.DustOptions(BLOOD, 1.8f));
        w.spawnParticle(Particle.CRIT, at.clone().add(0, 1, 0), 40, 0.8, 1.0, 0.8, 0.4);
        p.showTitle(Title.title(Component.text("BLOOD MOON", NamedTextColor.DARK_RED),
                Component.text("The hunt is on", NamedTextColor.RED),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(900), Duration.ofMillis(400))));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks++;
                Session cur = plugin.forms().peek(p);
                if (!p.isOnline() || cur != s) { cancel(); return; }
                if (cur.bloodMoonUntil == 0) { cancel(); return; } // ended elsewhere (dawn, form change, death)
                long n = System.currentTimeMillis();
                if (p.isDead() || !cur.effectsApplied || cur.form != Form.LYCAN) {
                    end(p, cur, false);
                    cancel();
                    return;
                }
                if (n >= cur.bloodMoonUntil) {
                    end(p, cur, true);
                    cancel();
                    return;
                }
                // unstoppable: slows and weakness are stripped every tick
                p.removePotionEffect(PotionEffectType.SLOWNESS);
                p.removePotionEffect(PotionEffectType.WEAKNESS);

                World pw = p.getWorld();
                Location loc = p.getLocation();
                if (ticks % 4 == 0) { // red aura others can read
                    pw.spawnParticle(Particle.DUST, loc.clone().add(0, 1.2, 0), 6, 0.5, 0.9, 0.5, 0,
                            new Particle.DustOptions(BLOOD, 1.4f));
                }
                if (ticks % 20 == 0) {
                    Telegraph.ring(loc, 1.6, BLOOD, 1.5f);
                    Session sess = cur;
                    if (!plugin.skills().hudShowing(sess)) { // the skill bar HUD already shows the timer when it is open
                        double left = Math.max(0, (sess.bloodMoonUntil - n) / 1000.0);
                        p.sendActionBar(plugin.msg().raw("blood-moon-timer",
                                Msg.t("time", String.format(Locale.ROOT, "%.0f", left))));
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // ------------------------------------------------------------------ kills and ending

    /** A hostile died to the wolf while Blood Moon is active. */
    public void onKill(Player p, Session s) {
        var t = plugin.tuning();
        PlayerData d = plugin.store().get(p);
        int tier = d.tier(SK);
        int choice = d.choice(SK);

        long extend = (long) (t.flat(SK, "kill-extend-seconds", 2) * 1000);
        s.bloodMoonUntil = Math.min(s.bloodMoonMaxUntil, s.bloodMoonUntil + extend);
        s.bloodMoonKills++;
        float pitch = Math.min(2.0f, 0.8f + 0.1f * s.bloodMoonKills);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, pitch);

        // tier 2B: kills also shorten Pounce and Howl
        if (tier >= 2 && choice == 2) {
            double sec = t.flat(SK, "kill-cooldown-refund-seconds", 1);
            plugin.skills().reduceCooldown(p, Skill.POUNCE, sec);
            plugin.skills().reduceCooldown(p, Skill.HOWL, sec);
        }
        // tier 3: kills restore Frenzy (doubled by the Blood Moon gain bonus like any other Frenzy)
        int frenzy = (int) t.val(SK, "kill-frenzy", tier);
        if (frenzy > 0) plugin.skills().addFrenzy(p, frenzy);
    }

    /**
     * Ends Blood Moon: removes the modifiers and starts the cooldown. natural = the timer ran out, which is the
     * only case that exhausts the wolf (death, quit, form change and dawn just stop it).
     */
    public void end(Player p, Session s, boolean natural) {
        plugin.passives().removeBloodMoon(p);
        if (s == null || s.bloodMoonUntil == 0) return;
        s.bloodMoonUntil = 0;
        s.bloodMoonMaxUntil = 0;
        s.gorgeAt = System.currentTimeMillis(); // Gorge held during the phase starts its fade now (death/quit clear it elsewhere)
        if (!p.isOnline()) return;
        plugin.skills().releaseHold(p, s, SK);
        if (!natural || p.isDead()) return;

        PlayerData d = plugin.store().get(p);
        double ex = plugin.tuning().val(SK, "exhaustion-seconds", d.tier(SK));
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_WOLF_WHINE, 1.2f, 0.6f);
        w.spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1, 0), 25, 0.5, 0.8, 0.5, 0.02);
        if (ex > 0) {
            int ticks = (int) (ex * 20);
            s.exhaustedUntil = System.currentTimeMillis() + (long) (ex * 1000);
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 0, false, true, true));
            p.sendActionBar(plugin.msg().raw("blood-moon-exhausted"));
        } else {
            p.sendActionBar(plugin.msg().raw("blood-moon-ended"));
        }
    }
}
