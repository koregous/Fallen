package koregous.fallen.skill;

import koregous.fallen.FallenPlugin;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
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
     * Friend for Hunter's Howl's buffs and heal share. Uses the registered AllyProvider; without one, skills.hunters_howl.ally-fallback
     * decides: "all" (default, every nearby player, as before) or "team" (same scoreboard team only).
     */
    public boolean isAlly(Player caster, Player other) {
        if (caster.equals(other)) return true;
        var provider = plugin.api().allies();
        if (provider != null) return provider.isAlly(caster, other);
        // with player targeting on, "all" would make every enemy an ally, so only teammates count
        if (plugin.getConfig().getBoolean("targeting.players", false)
                || "team".equalsIgnoreCase(plugin.getConfig().getString("skills.hunters_howl.ally-fallback", "all"))) {
            var team = caster.getScoreboard().getEntryTeam(caster.getName());
            return team != null && team.hasEntry(other.getName());
        }
        return true;
    }

    /** One line for the log and the admin command, e.g. "players: ON, animals: off, extra types: 0". */
    public String summary() {
        var c = plugin.getConfig();
        return "players: " + (c.getBoolean("targeting.players", false) ? "ON" : "off")
                + ", animals: " + (c.getBoolean("targeting.animals", false) ? "ON" : "off")
                + ", extra types: " + c.getStringList("targeting.extra-types").size();
    }

    /** Worlds where skills cannot hit players even though targeting.players is on (world PvP is off). */
    public List<String> pvpOffWorlds() {
        return org.bukkit.Bukkit.getWorlds().stream().filter(w -> !w.getPVP()).map(org.bukkit.World::getName).toList();
    }

    /** Valid skill target: hostile mobs, configured extra types, and players or animals if toggled on. */
    public boolean isTarget(Player caster, Entity e) {
        if (e == null || e.equals(caster)) return false;
        if (!(e instanceof LivingEntity) || e.isDead() || !e.isValid()) return false;
        if (isImp(e)) return false;
        if (e instanceof Player other) {
            GameMode mode = other.getGameMode();
            return plugin.getConfig().getBoolean("targeting.players", false)
                    && other.getWorld().getPVP()
                    && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)
                    && !other.hasMetadata("NPC")
                    && !isAlly(caster, other);
        }
        if (e instanceof Animals && plugin.getConfig().getBoolean("targeting.animals", false)) {
            return !(e instanceof Tameable pet && pet.isTamed()); // never someone's pet or mount
        }
        if (e instanceof Enemy) return true;
        List<String> extra = plugin.getConfig().getStringList("targeting.extra-types");
        return extra.contains(e.getType().getKey().getKey());
    }

    /** What minions may pick by themselves: never players or animals just because those toggles are on. */
    public boolean isAutoTarget(Player owner, Entity e) {
        if (e instanceof Player) return false;
        if (e instanceof Animals
                && !plugin.getConfig().getStringList("targeting.extra-types").contains(e.getType().getKey().getKey())) return false;
        return isTarget(owner, e);
    }
}
