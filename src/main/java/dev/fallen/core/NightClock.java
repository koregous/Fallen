package dev.fallen.core;

import dev.fallen.covenant.CovenantBridge;
import dev.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.List;

/**
 * Night as Adversary defines it when FallenCovenant is installed (Covenant {@code EventService.isNight}).
 * Without Covenant, night is plain world time: sunset (tick 12000) to the end of the day (tick 24000).
 * Adversary's night uses the same range; with Covenant present it stays the single source of truth.
 */
public final class NightClock {
    private static final long DAY_TICKS = 24000L;
    private static final long NIGHT_START = 12000L;
    /** Moves the id boundary to mid-day, so the id stays the same through Adversary's few seconds of lag at dawn. */
    private static final long ID_OFFSET = 6000L;

    private final FallenPlugin plugin;

    public NightClock(FallenPlugin plugin) { this.plugin = plugin; }

    /** Re-checked each call (cheap), so a Covenant that enables later or is reloaded is picked up. */
    private boolean covenant() { return CovenantBridge.present(); }

    public World reference() {
        World w = Bukkit.getWorld(plugin.getConfig().getString("night.reference-world", "world"));
        if (w == null && !Bukkit.getWorlds().isEmpty()) w = Bukkit.getWorlds().get(0);
        return w;
    }

    public boolean isNight() {
        World w = reference();
        if (w == null) return false;
        if (covenant()) return CovenantBridge.isNight(w);
        return w.getTime() >= NIGHT_START;
    }

    /** Stable id for the current night (changes once per day, well after dawn). Survives restarts. */
    public long nightId() {
        World w = reference();
        if (w == null) return 0;
        return Math.floorDiv(w.getFullTime() - ID_OFFSET, DAY_TICKS);
    }

    public long nightLength() { return DAY_TICKS - NIGHT_START; }

    /** Ticks until dawn; 0 when it is not night (or in the moment Adversary has not yet ended it). */
    public long remainingTicks() {
        World w = reference();
        if (w == null || !isNight()) return 0;
        long t = w.getTime();
        return t < NIGHT_START ? 0 : DAY_TICKS - t;
    }

    public boolean worldEnabled(World w) {
        List<String> list = plugin.getConfig().getStringList("night.enabled-worlds");
        return list.contains(w.getName());
    }
}
