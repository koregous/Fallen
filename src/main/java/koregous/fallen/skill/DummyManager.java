package koregous.fallen.skill;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Training dummies. A dummy is a real Husk with no AI, so every form's effects (bleed, venom, marks, frost, stagger,
 * thralls) treat it like any hostile mob, and it can be hit by melee and skills alike. Its health is topped up
 * continuously so it never runs out; the damage it loses between two top-ups is what gets measured, which means
 * direct hits and damage-over-time are both counted. A floating panel above it shows DPS, the last and biggest
 * hit, the fight total and the effects currently on it. Hitting it with each skill still ticks off the
 * {@code training_complete} checklist on the action bar.
 */
public final class DummyManager implements Listener {
    private static final long LOOP_TICKS = 2L;
    private static final long RENDER_EVERY_MS = 250L;
    private static final long SKILL_LABEL_MS = 300L;
    /** How far above the Husk's passenger point the panel is centred. Raise it if the panel overlaps the head. */
    private static final float PANEL_LIFT = 0.8f;

    private final FallenPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, EnumSet<Skill>> progress = new HashMap<>();
    private final Map<UUID, Dummy> live = new HashMap<>();

    /** Per-dummy measurement state. */
    private static final class Dummy {
        final Husk husk;
        final Deque<double[]> window = new ArrayDeque<>(); // {timeMs, damage}
        double lastHp;
        double total, peak, last;
        int hits;
        long fightStart, lastHitAt, lastRender;
        Skill lastSkill;
        long lastSkillAt;
        String lastSource = "";
        Component shown;
        boolean dirty = true;

        Dummy(Husk husk) {
            this.husk = husk;
            this.lastHp = husk.getHealth();
        }

        void resetFight(long now) {
            total = 0;
            peak = 0;
            last = 0;
            hits = 0;
            window.clear();
            fightStart = now;
        }
    }

    public DummyManager(FallenPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "dummy");
    }

    /** Picks up dummies that are already loaded (plugin enable, /reload) and starts the measuring loop. */
    public void start() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) adopt(e);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::loop, LOOP_TICKS, LOOP_TICKS);
    }

    public boolean isDummy(Entity e) {
        return e.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    // ------------------------------------------------------------------ lifecycle

    public void spawn(Location loc) {
        double hp = Math.max(1.0, plugin.getConfig().getDouble("dummies.health", 80));
        Husk h = loc.getWorld().spawn(loc, Husk.class, false, z -> {
            z.setAI(false);
            z.setGravity(false);
            z.setSilent(true);
            z.setCollidable(false);
            z.setPersistent(true);
            z.setRemoveWhenFarAway(false);
            z.setCanPickupItems(false);
            z.getEquipment().clear();
            AttributeInstance max = z.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) max.setBaseValue(hp);
            AttributeInstance kb = z.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (kb != null) kb.setBaseValue(1.0);
            z.setHealth(hp);
            z.customName(Component.text("Training Dummy", NamedTextColor.GOLD));
            z.setCustomNameVisible(false);
            z.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            z.getPersistentDataContainer().set(plugin.targeting().noEssenceKey(), PersistentDataType.BYTE, (byte) 1);
        });
        adopt(h);
        ensurePanel(h);
    }

    public int removeNear(Location loc, double radius) {
        int n = 0;
        for (Entity e : loc.getWorld().getNearbyEntities(loc, radius, radius, radius)) {
            if (!isDummy(e)) continue;
            live.remove(e.getUniqueId());
            if (e instanceof LivingEntity) n++;
            e.remove();
        }
        return n;
    }

    private void adopt(Entity e) {
        if (!isDummy(e)) return;
        if (e instanceof ArmorStand old) {
            // The old armor-stand dummy: swap it for the Husk version. Deferred, entities cannot be added mid-load.
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!old.isValid()) return;
                Location at = old.getLocation();
                old.remove();
                spawn(at);
            });
            return;
        }
        if (e instanceof Husk h && !live.containsKey(h.getUniqueId())) {
            live.put(h.getUniqueId(), new Dummy(h));
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent ev) {
        for (Entity e : ev.getEntities()) adopt(e);
    }

    /** A hit lands on a full-health dummy, whatever else happened since the last top-up. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent ev) {
        Dummy d = live.get(ev.getEntity().getUniqueId());
        if (d != null) settle(d, System.currentTimeMillis());
    }

    /** A dummy that is killed anyway (a huge hit, the void) gives nothing and comes back where it stood. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent ev) {
        Dummy d = live.remove(ev.getEntity().getUniqueId());
        if (d == null) return;
        ev.getDrops().clear();
        ev.setDroppedExp(0);
        TextDisplay panel = panelOf(d.husk);
        if (panel != null) panel.remove();
        Location at = d.husk.getLocation();
        Bukkit.getScheduler().runTask(plugin, () -> spawn(at));
    }

    // ------------------------------------------------------------------ measuring

    private void loop() {
        long now = System.currentTimeMillis();
        Iterator<Dummy> it = live.values().iterator();
        while (it.hasNext()) {
            Dummy d = it.next();
            if (!d.husk.isValid()) { it.remove(); continue; }
            settle(d, now);
            d.husk.setVelocity(new Vector(0, 0, 0)); // knockback shows, but it never walks off its spot
            if (d.dirty || now - d.lastRender >= RENDER_EVERY_MS) render(d, now);
        }
    }

    /** Counts the health lost since the last top-up as damage taken, then tops the dummy up. */
    private void settle(Dummy d, long now) {
        Husk h = d.husk;
        double hp = h.getHealth();
        double lost = d.lastHp - hp;
        if (lost > 0.001) record(d, lost, now);
        AttributeInstance max = h.getAttribute(Attribute.MAX_HEALTH);
        double full = max == null ? hp : max.getValue();
        if (hp < full) h.setHealth(full);
        d.lastHp = full;
    }

    private void record(Dummy d, double dmg, long now) {
        long idle = (long) (plugin.getConfig().getDouble("dummies.idle-reset-seconds", 8) * 1000);
        if (d.hits == 0 || now - d.lastHitAt > idle) d.resetFight(now);
        d.window.addLast(new double[]{now, dmg});
        d.total += dmg;
        d.hits++;
        d.last = dmg;
        d.peak = Math.max(d.peak, dmg);
        d.lastHitAt = now;
        d.lastSource = d.lastSkill != null && now - d.lastSkillAt <= SKILL_LABEL_MS ? d.lastSkill.display() : "Melee / effect";
        d.dirty = true;
    }

    // ------------------------------------------------------------------ panel

    private TextDisplay panelOf(Husk h) {
        for (Entity p : h.getPassengers()) {
            if (p instanceof TextDisplay t) return t;
        }
        return null;
    }

    private TextDisplay ensurePanel(Husk h) {
        TextDisplay t = panelOf(h);
        if (t != null) return t;
        t = h.getWorld().spawn(h.getLocation(), TextDisplay.class, d -> {
            d.setBillboard(Display.Billboard.CENTER);
            d.setBackgroundColor(Color.fromARGB(120, 0, 0, 0));
            d.setShadowed(true);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setViewRange(0.4f);
            d.setPersistent(true);
            d.setTransformation(new Transformation(new Vector3f(0f, PANEL_LIFT, 0f), new AxisAngle4f(),
                    new Vector3f(1f, 1f, 1f), new AxisAngle4f()));
            d.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
        h.addPassenger(t);
        return t;
    }

    private void render(Dummy d, long now) {
        d.dirty = false;
        d.lastRender = now;
        TextDisplay panel = ensurePanel(d.husk);
        Component text = panelText(d, now);
        if (text.equals(d.shown)) return;
        d.shown = text;
        panel.text(text);
    }

    private static String n1(double v) { return String.format(Locale.ROOT, "%.1f", v); }

    private Component panelText(Dummy d, long now) {
        double windowSec = Math.max(1.0, plugin.getConfig().getDouble("dummies.dps-window-seconds", 5));
        long windowMs = (long) (windowSec * 1000);
        while (!d.window.isEmpty() && now - (long) d.window.peekFirst()[0] > windowMs) d.window.removeFirst();
        double inWindow = 0;
        for (double[] w : d.window) inWindow += w[1];
        double span = d.hits == 0 ? 1.0 : Math.min(windowSec, Math.max(1.0, (now - d.fightStart) / 1000.0));
        double dps = inWindow / span;
        double fightSec = d.hits == 0 ? 0 : Math.max(1.0, (d.lastHitAt - d.fightStart) / 1000.0);
        double avg = d.hits == 0 ? 0 : d.total / fightSec;

        List<Component> lines = new ArrayList<>();
        lines.add(Component.text("Training Dummy", NamedTextColor.GOLD, TextDecoration.BOLD));
        if (d.hits == 0) {
            lines.add(Component.text("Hit me with your skills", NamedTextColor.GRAY));
        } else {
            lines.add(Component.text("DPS ", NamedTextColor.GRAY)
                    .append(Component.text(n1(dps), NamedTextColor.WHITE))
                    .append(Component.text("   avg ", NamedTextColor.GRAY))
                    .append(Component.text(n1(avg), NamedTextColor.WHITE)));
            lines.add(Component.text("Last ", NamedTextColor.GRAY)
                    .append(Component.text(n1(d.last), NamedTextColor.WHITE))
                    .append(Component.text(" (" + d.lastSource + ")", NamedTextColor.DARK_GRAY))
                    .append(Component.text("   Peak ", NamedTextColor.GRAY))
                    .append(Component.text(n1(d.peak), NamedTextColor.WHITE)));
            lines.add(Component.text("Total ", NamedTextColor.GRAY)
                    .append(Component.text(n1(d.total), NamedTextColor.WHITE))
                    .append(Component.text(" in " + n1(fightSec) + "s, " + d.hits + " hits", NamedTextColor.GRAY)));
        }
        lines.add(effectsLine(d.husk));
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    /** What the forms have currently put on the dummy. */
    private Component effectsLine(Husk h) {
        List<Component> fx = new ArrayList<>();
        if (plugin.skills().bleed().isBleeding(h)) fx.add(Component.text("Bleeding", NamedTextColor.RED));
        int venom = plugin.skills().venom().stacksOf(h);
        if (venom > 0) fx.add(Component.text("Venom x" + venom, NamedTextColor.GREEN));
        if (plugin.marks().bonus(h) > 0) fx.add(Component.text("Marked", NamedTextColor.GOLD));
        if (plugin.skills().hollow().isMarked(h)) fx.add(Component.text("Soul-marked", NamedTextColor.LIGHT_PURPLE));
        if (plugin.stagger().isStaggered(h)) fx.add(Component.text("Staggered", NamedTextColor.YELLOW));
        var chill = plugin.skills().chill();
        int chilled = chill.stacksOf(h);
        if (chill.isFrozen(h)) fx.add(Component.text("Frozen", NamedTextColor.AQUA));
        else if (chilled > 0) fx.add(Component.text("Chill " + chilled + "/" + chill.threshold(), NamedTextColor.AQUA));
        if (!chill.isFrozen(h) && h.hasPotionEffect(PotionEffectType.SLOWNESS)) fx.add(Component.text("Slowed", NamedTextColor.AQUA));
        if (h.getFireTicks() > 0) fx.add(Component.text("Burning", NamedTextColor.GOLD));
        if (fx.isEmpty()) return Component.text("No effects", NamedTextColor.DARK_GRAY);
        return Component.join(JoinConfiguration.separator(Component.text(" · ", NamedTextColor.DARK_GRAY)), fx);
    }

    // ------------------------------------------------------------------ skill checklist

    /** A skill touched this dummy: tick it off for the caster (action bar), and remember it as the last source. */
    public void notifyHit(Player p, Skill skill, Entity target) {
        Dummy dummy = live.get(target.getUniqueId());
        if (dummy != null) {
            dummy.lastSkill = skill;
            dummy.lastSkillAt = System.currentTimeMillis();
        }
        EnumSet<Skill> done = progress.computeIfAbsent(p.getUniqueId(), id -> EnumSet.noneOf(Skill.class));
        boolean fresh = done.add(skill);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, target.getLocation().add(0, target.getHeight() + 0.3, 0),
                8, 0.3, 0.3, 0.3, 0);

        net.kyori.adventure.text.TextComponent.Builder b = Component.text();
        b.append(Component.text("Training  ", NamedTextColor.GOLD));
        int total = 0, got = 0;
        Session cur = plugin.forms().peek(p);
        Form shown = cur != null && cur.form.isMonster() ? cur.form : skill.form();
        for (Skill s : Skill.forForm(shown)) { // the current form's skills: every form's skills together could never all be hit in one night
            if (!s.isActive()) continue;
            if (plugin.skills().isUltimate(s) && !plugin.getConfig().getBoolean("dummies.count-ultimates", false)) continue;
            total++;
            boolean has = done.contains(s);
            if (has) got++;
            b.append(Component.text((has ? "\u2714 " : "\u2718 ") + s.display() + "  ",
                    has ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY));
        }
        Component text = b.build();
        Session sess = plugin.forms().peek(p);
        if (sess != null) {
            sess.actionText = text;
            sess.actionUntil = System.currentTimeMillis() + 3000;
        }
        if (sess == null || !plugin.skills().hudShowing(sess)) p.sendActionBar(text);
        if (fresh && got == total) plugin.milestones().grant(p, "training_complete");
    }
}
