package koregous.fallen.skill;

import koregous.fallen.FallenPlugin;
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

    /**
     * Friend for Howl's buffs and heal share. Uses the registered AllyProvider; without one, skills.howl.ally-fallback
     * decides: "all" (default, every nearby player, as before) or "team" (same scoreboard team only).
     */
    public boolean isAlly(Player caster, Player other) {
        if (caster.equals(other)) return true;
        var provider = plugin.api().allies();
        if (provider != null) return provider.isAlly(caster, other);
        if ("team".equalsIgnoreCase(plugin.getConfig().getString("skills.howl.ally-fallback", "all"))) {
            var team = caster.getScoreboard().getEntryTeam(caster.getName());
            return team != null && team.hasEntry(other.getName());
        }
        return true;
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
