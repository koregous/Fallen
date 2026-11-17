package dev.fallen.skill;

import dev.fallen.FallenPlugin;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class Targeting {
    private final FallenPlugin plugin;
    private final NamespacedKey impKey;
    private final NamespacedKey noEssenceKey;

    public Targeting(FallenPlugin plugin) {
        this.plugin = plugin;
        this.impKey = new NamespacedKey(plugin, "imp");
        this.noEssenceKey = new NamespacedKey(plugin, "no_essence");
    }

    public NamespacedKey impKey() { return impKey; }
    public NamespacedKey noEssenceKey() { return noEssenceKey; }

    public boolean isImp(Entity e) {
        return e.getPersistentDataContainer().has(impKey, PersistentDataType.STRING);
    }

    public boolean noEssence(Entity e) {
        return e.getPersistentDataContainer().has(noEssenceKey, PersistentDataType.BYTE);
    }

    /** Valid skill target: hostile mobs, training dummies, or configured extra types. Never players. */
    public boolean isTarget(Player caster, Entity e) {
        if (e == null || e.equals(caster) || e instanceof Player) return false;
        if (!(e instanceof LivingEntity) || e.isDead() || !e.isValid()) return false;
        if (isImp(e)) return false;
        if (e instanceof ArmorStand) return plugin.dummies().isDummy(e);
        if (e instanceof Enemy) return true;
        List<String> extra = plugin.getConfig().getStringList("targeting.extra-types");
        return extra.contains(e.getType().getKey().getKey());
    }
}
