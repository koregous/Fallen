package koregous.fallen.skill;

import koregous.fallen.model.Form;
import koregous.fallen.core.Session;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Training dummies: show a checkmark when each skill hits them. */
public final class DummyManager {
    private final FallenPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, EnumSet<Skill>> progress = new HashMap<>();

    public DummyManager(FallenPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "dummy");
    }

    public boolean isDummy(Entity e) {
        return e.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public void spawn(Location loc) {
        loc.getWorld().spawn(loc, ArmorStand.class, a -> {
            a.setArms(true);
            a.setBasePlate(false);
            a.setGravity(false);
            a.setPersistent(true);
            a.setInvulnerable(true);
            a.customName(Component.text("Training Dummy", NamedTextColor.GOLD));
            a.setCustomNameVisible(true);
            a.getEquipment().setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
            a.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
    }

    public int removeNear(Location loc, double radius) {
        int n = 0;
        for (Entity e : loc.getWorld().getNearbyEntities(loc, radius, radius, radius)) {
            if (isDummy(e)) { e.remove(); n++; }
        }
        return n;
    }

    public void notifyHit(Player p, Skill skill) {
        EnumSet<Skill> done = progress.computeIfAbsent(p.getUniqueId(), id -> EnumSet.noneOf(Skill.class));
        boolean fresh = done.add(skill);
        Entity looked = p.getTargetEntity(20);
        Location at = looked != null ? looked.getLocation().add(0, 2, 0) : p.getLocation().add(0, 2, 0);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at, 8, 0.3, 0.3, 0.3, 0);

        net.kyori.adventure.text.TextComponent.Builder b = Component.text();
        b.append(Component.text("Training  ", NamedTextColor.GOLD));
        int total = 0, got = 0;
        koregous.fallen.core.Session cur = plugin.forms().peek(p);
        koregous.fallen.model.Form shown = cur != null && cur.form.isMonster() ? cur.form : skill.form();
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
        koregous.fallen.core.Session sess = plugin.forms().peek(p);
        if (sess != null) {
            sess.actionText = text;
            sess.actionUntil = System.currentTimeMillis() + 3000;
        }
        if (sess == null || !plugin.skills().hudShowing(sess)) p.sendActionBar(text);
        if (fresh && got == total) plugin.milestones().grant(p, "training_complete");
    }
}
