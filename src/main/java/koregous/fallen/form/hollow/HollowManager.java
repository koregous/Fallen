package koregous.fallen.form.hollow;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vex;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Everything the Hollow shares between its passive, weapon and skills: Thralls (Vexes tagged like imps, so they are
 * never valid targets and never give Essence), Soulpiercer marks, and the focus a Soul Scythe hit gives them.
 */
public final class HollowManager {
    private static final class Thrall {
        final UUID id;
        final UUID owner;
        final boolean legion;
        long expiresAt;
        boolean reborn;
        boolean burst;

        Thrall(UUID id, UUID owner, boolean legion, long expiresAt) {
            this.id = id;
            this.owner = owner;
            this.legion = legion;
            this.expiresAt = expiresAt;
        }
    }

    private final FallenPlugin plugin;
    /** Every living Thrall by entity id, in the order they were raised. */
    private final Map<UUID, Thrall> thralls = new java.util.LinkedHashMap<>();
    private final Map<UUID, UUID> focus = new HashMap<>();
    private final Map<UUID, Long> marked = new HashMap<>();

    public HollowManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    private static boolean live(Session s) {
        return s != null && s.effectsApplied && s.form == Form.HOLLOW;
    }

    // ------------------------------------------------------------------ queries

    /** The player who raised this entity, or null if it is not a Thrall. */
    public Player ownerOf(Entity e) {
        Thrall t = thralls.get(e.getUniqueId());
        return t == null ? null : Bukkit.getPlayer(t.owner);
    }

    /** Ordinary Thralls (not Legion's) count toward the limit. */
    public int count(Player p) {
        int n = 0;
        for (Thrall t : thralls.values()) if (t.owner.equals(p.getUniqueId()) && !t.legion) n++;
        return n;
    }

    public int cap(PlayerData d) {
        return (int) plugin.tuning().val(Skill.SOULBOUND, "thrall-cap", d.tier(Skill.SOULBOUND));
    }

    public List<Vex> thrallsOf(Player p) {
        List<Vex> out = new ArrayList<>();
        for (Thrall t : thralls.values()) {
            if (!t.owner.equals(p.getUniqueId())) continue;
            if (Bukkit.getEntity(t.id) instanceof Vex v && v.isValid()) out.add(v);
        }
        return out;
    }

    public boolean isMarked(Entity e) {
        Long until = marked.get(e.getUniqueId());
        return until != null && until > System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ summoning

    /** Raises one Thrall at a location. A full ordinary roster loses its oldest Thrall to make room. */
    public Vex summon(Player p, Location at, boolean legion, double lifeSeconds) {
        Session s = plugin.forms().peek(p);
        if (!live(s)) return null;
        PlayerData d = plugin.store().get(p);
        var t = plugin.tuning();
        if (!legion) {
            int cap = cap(d);
            while (count(p) >= cap) {
                Thrall oldest = null;
                for (Thrall th : thralls.values()) {
                    if (th.owner.equals(p.getUniqueId()) && !th.legion) { oldest = th; break; }
                }
                if (oldest == null) break;
                dismiss(oldest, false);
            }
        }
        World w = at.getWorld();
        Location loc = at.clone().add(ThreadLocalRandom.current().nextDouble(-0.6, 0.6), 1.2,
                ThreadLocalRandom.current().nextDouble(-0.6, 0.6));
        double health = t.flat(Skill.SOULBOUND, "thrall-health", 10);
        double dmg = t.flat(Skill.SOULBOUND, "thrall-damage", 4);
        if (legion) dmg *= t.flat(Skill.LEGION, "damage-multiplier", 1.5);
        final double fdmg = dmg;
        Vex v = w.spawn(loc, Vex.class, x -> {
            x.customName(Component.text(legion ? "Hollow Legionnaire" : "Thrall", TextColor.color(0xC9B37E)));
            x.setPersistent(false);
            x.getPersistentDataContainer().set(plugin.targeting().impKey(), PersistentDataType.STRING,
                    p.getUniqueId().toString());
            AttributeInstance hp = x.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(health);
            x.setHealth(health);
            AttributeInstance ad = x.getAttribute(Attribute.ATTACK_DAMAGE);
            if (ad != null) ad.setBaseValue(fdmg);
        });
        double life = lifeSeconds > 0 ? lifeSeconds : t.val(Skill.SOULBOUND, "thrall-seconds", d.tier(Skill.SOULBOUND));
        Thrall th = new Thrall(v.getUniqueId(), p.getUniqueId(), legion,
                System.currentTimeMillis() + (long) (life * 1000));
        thralls.put(v.getUniqueId(), th);
        w.spawnParticle(Particle.SOUL, loc, 14, 0.3, 0.4, 0.3, 0.03);
        w.playSound(loc, Sound.ENTITY_VEX_AMBIENT, 0.8f, 0.6f);
        return v;
    }

    private void dismiss(Thrall th, boolean quiet) {
        thralls.remove(th.id);
        Entity e = Bukkit.getEntity(th.id);
        if (e != null && e.isValid()) {
            if (!quiet) e.getWorld().spawnParticle(Particle.SMOKE, e.getLocation(), 12, 0.3, 0.3, 0.3, 0.02);
            e.remove();
        }
    }

    /** Soul Harvest: removes one Thrall (the caller handles the blast). */
    public void consume(Vex v) {
        Thrall th = thralls.get(v.getUniqueId());
        if (th != null) dismiss(th, true);
        else if (v.isValid()) v.remove();
    }

    /** The Thrall is gone (killed, or its time ran out): Legion tier 3 may bring it back once. */
    public void onThrallDied(Vex v) {
        Thrall th = thralls.remove(v.getUniqueId());
        if (th == null) return;
        Player owner = Bukkit.getPlayer(th.owner);
        Session s = owner == null ? null : plugin.forms().peek(owner);
        if (!th.legion || th.reborn || !live(s) || s.legionUntil <= System.currentTimeMillis()) return;
        if (plugin.store().get(owner).tier(Skill.LEGION) < 3) return;
        long left = Math.max(2000, s.legionUntil - System.currentTimeMillis());
        Vex again = summon(owner, v.getLocation(), true, left / 1000.0);
        Thrall nt = again == null ? null : thralls.get(again.getUniqueId());
        if (nt != null) nt.reborn = true;
    }

    /** Legion tier 2B: marks Thralls so they burst when their time runs out. */
    public void markBurst(Vex v) {
        Thrall th = thralls.get(v.getUniqueId());
        if (th != null) th.burst = true;
    }

    // ------------------------------------------------------------------ marks and focus

    public void mark(LivingEntity e, double seconds) {
        marked.put(e.getUniqueId(), System.currentTimeMillis() + (long) (seconds * 1000));
        e.getWorld().spawnParticle(Particle.SOUL, e.getLocation().add(0, e.getHeight() + 0.4, 0), 8, 0.2, 0.2, 0.2, 0.02);
    }

    /** A Soul Scythe hit: every Thrall goes for this target. */
    public void focus(Player p, LivingEntity target) {
        focus.put(p.getUniqueId(), target.getUniqueId());
        for (Vex v : thrallsOf(p)) v.setTarget(target);
    }

    // ------------------------------------------------------------------ deaths

    /**
     * Any hostile died. Feeds the Hollow: a kill by the player raises a Thrall, a kill by a Thrall builds Frenzy
     * (one stack per few kills), and a marked kill builds Frenzy and, from Soulpiercer 2B, raises a free Thrall.
     */
    public void onDeath(LivingEntity victim, Player killer) {
        boolean wasMarked = marked.remove(victim.getUniqueId()) != null;
        if (!(victim instanceof Enemy) || plugin.targeting().isImp(victim)) return;
        Player who = killer;
        boolean byThrall = false;
        if (who == null && victim.getLastDamageCause() instanceof EntityDamageByEntityEvent be) {
            Player owner = ownerOf(be.getDamager());
            if (owner != null) { who = owner; byThrall = true; }
        }
        if (who == null) return;
        Session s = plugin.forms().peek(who);
        if (!live(s)) return;
        var t = plugin.tuning();
        PlayerData d = plugin.store().get(who);

        if (!byThrall) {
            int per = Math.max(1, (int) t.flat(Skill.SOULBOUND, "kills-per-thrall", 1));
            s.hollowPlayerKills++;
            if (s.hollowPlayerKills % per == 0) summon(who, victim.getLocation(), false, 0);
        } else {
            int per = Math.max(1, (int) plugin.getConfig().getDouble("frenzy.hollow-sources.thrall-kills-per-frenzy", 2));
            s.hollowThrallKills++;
            if (s.hollowThrallKills % per == 0) plugin.skills().addFrenzy(who, 1);
        }
        if (wasMarked) {
            int gain = plugin.getConfig().getInt("frenzy.hollow-sources.marked-kill", 1);
            if (gain > 0) plugin.skills().addFrenzy(who, gain);
            if (d.tier(Skill.SOULPIERCER) >= 2 && d.choice(Skill.SOULPIERCER) == 2) {
                summon(who, victim.getLocation(), false, 0);
            }
        }
    }

    // ------------------------------------------------------------------ upkeep

    /** Twice a second: expiry, retargeting, drawing aggro, keeping Thralls near their owner. */
    private void tick() {
        long now = System.currentTimeMillis();
        marked.values().removeIf(until -> until <= now);
        var t = plugin.tuning();
        double aggro = t.flat(Skill.SOULBOUND, "aggro-radius", 8);
        double leash = t.flat(Skill.SOULBOUND, "leash-radius", 10);

        Iterator<Thrall> it = thralls.values().iterator();
        List<Thrall> done = new ArrayList<>();
        while (it.hasNext()) {
            Thrall th = it.next();
            Player owner = Bukkit.getPlayer(th.owner);
            Entity ent = Bukkit.getEntity(th.id);
            Session s = owner == null ? null : plugin.forms().peek(owner);
            if (!(ent instanceof Vex v) || !v.isValid() || !live(s) || owner.isDead()
                    || !owner.getWorld().equals(v.getWorld())) {
                done.add(th);
                continue;
            }
            if (now >= th.expiresAt) { done.add(th); continue; }

            // target: the focus, then marked enemies, then the nearest enemy
            LivingEntity pick = null;
            UUID fid = focus.get(owner.getUniqueId());
            if (fid != null && Bukkit.getEntity(fid) instanceof LivingEntity f && f.isValid() && !f.isDead()
                    && plugin.targeting().isTarget(owner, f) && f.getLocation().distanceSquared(owner.getLocation()) < 900) {
                pick = f;
            }
            double best = Double.MAX_VALUE;
            if (pick == null) {
                for (LivingEntity c : v.getWorld().getNearbyLivingEntities(v.getLocation(), 16)) {
                    if (!plugin.targeting().isAutoTarget(owner, c)) continue;
                    double dist = c.getLocation().distanceSquared(v.getLocation()) / (isMarked(c) ? 4.0 : 1.0);
                    if (dist < best) { best = dist; pick = c; }
                }
            }
            v.setTarget(pick);

            if (pick == null) {
                double dist = v.getLocation().distance(owner.getLocation());
                if (dist > 32) v.teleport(owner.getLocation().add(0, 1.5, 0));
                else if (dist > leash) {
                    Vector toward = owner.getLocation().add(0, 1.5, 0).toVector().subtract(v.getLocation().toVector());
                    v.setVelocity(toward.normalize().multiply(0.45));
                }
            }
            // price: enemies close to a Thrall turn on it instead of you
            if (aggro > 0) {
                int pulled = 0;
                for (LivingEntity c : v.getWorld().getNearbyLivingEntities(v.getLocation(), aggro)) {
                    if (pulled >= 3) break;
                    if (c instanceof Mob m && c instanceof Enemy && !plugin.targeting().isImp(c)
                            && owner.equals(m.getTarget())) {
                        m.setTarget(v);
                        pulled++;
                    }
                }
            }
        }
        for (Thrall th : done) {
            Entity ent = Bukkit.getEntity(th.id);
            if (th.burst && ent instanceof Vex v && v.isValid() && now >= th.expiresAt) {
                Player owner = Bukkit.getPlayer(th.owner);
                if (owner != null) legionBurst(owner, v.getLocation());
            }
            dismiss(th, false);
        }
        // mark particles
        for (Map.Entry<UUID, Long> en : marked.entrySet()) {
            Entity e = Bukkit.getEntity(en.getKey());
            if (e instanceof LivingEntity le && le.isValid()) {
                le.getWorld().spawnParticle(Particle.SOUL, le.getLocation().add(0, le.getHeight() + 0.5, 0), 1, 0.1, 0.1, 0.1, 0.01);
            }
        }
    }

    private void legionBurst(Player owner, Location at) {
        var t = plugin.tuning();
        double radius = t.flat(Skill.LEGION, "burst-radius", 3);
        double dmg = t.flat(Skill.LEGION, "burst-damage", 4);
        World w = at.getWorld();
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, at, 25, radius / 3, 0.4, radius / 3, 0.05);
        w.playSound(at, Sound.ENTITY_VEX_DEATH, 1f, 0.6f);
        for (LivingEntity e : w.getNearbyLivingEntities(at, radius)) {
            if (plugin.targeting().isTarget(owner, e)) plugin.skills().deal(owner, Skill.LEGION, e, dmg);
        }
    }

    // ------------------------------------------------------------------ state

    /** Transformation ends or the player dies: the Thralls go with it. */
    public void abort(Player p, Session s) {
        if (s != null) { s.legionUntil = 0; s.hollowThrallKills = 0; s.hollowPlayerKills = 0; }
        focus.remove(p.getUniqueId());
        List<Thrall> mine = new ArrayList<>();
        for (Thrall th : thralls.values()) if (th.owner.equals(p.getUniqueId())) mine.add(th);
        for (Thrall th : mine) dismiss(th, false);
    }

    public void clearAll() {
        for (Thrall th : new ArrayList<>(thralls.values())) dismiss(th, true);
        marked.clear();
        focus.clear();
    }

    public Component hudLine(Player p, Session s, long now) {
        if (!live(s)) return null;
        PlayerData d = plugin.store().get(p);
        int cap = cap(d);
        int n = count(p);
        Component line = Component.text("Thralls ", TextColor.color(0xC9B37E));
        for (int i = 0; i < cap; i++) {
            line = line.append(Component.text(i < n ? "\u25C6 " : "\u25C7 ", i < n ? NamedTextColor.WHITE : NamedTextColor.DARK_GRAY));
        }
        if (s.legionUntil > now) {
            line = line.append(Component.text(String.format(java.util.Locale.ROOT, " LEGION %.0fs",
                    Math.max(0, (s.legionUntil - now) / 1000.0)), NamedTextColor.GOLD));
        }
        return line;
    }
}
