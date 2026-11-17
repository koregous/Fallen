package dev.fallen.core;

import dev.fallen.covenant.CovenantBridge;
import dev.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Night as Adversary defines it when FallenCovenant is installed (Covenant {@code EventService.isNight}).
 * Without Covenant, night is plain world time: sunset (tick 12000) to the end of the day (tick 24000).
 * Adversary's night uses the same range; with Covenant present it stays the single source of truth.
 *
 * <p>To prevent rapid setTime() cycles (e.g. Adversary's fixed night pinning 12800) from jumping
 * {@code getFullTime()} and causing rapid nightId increments, the nightId is tracked independently
 * and persisted in the world's PersistentDataContainer.
 */
public final class NightClock {
    private static final long DAY_TICKS = 24000L;
    private static final long NIGHT_START = 12000L;
    private static final long ID_OFFSET = 6000L;
    private static final NamespacedKey KEY_NIGHT_ID = new NamespacedKey("fallen", "night_id");

    private final FallenPlugin plugin;

    private long currentNightId = Long.MIN_VALUE;
    private boolean wasNight;
    private boolean initialized;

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

    private void ensureInitialized() {
        if (initialized) return;
        World w = reference();
        if (w == null) return;

        Long saved = w.getPersistentDataContainer().get(KEY_NIGHT_ID, PersistentDataType.LONG);
        if (saved != null) {
            currentNightId = saved;
        } else {
            currentNightId = Math.floorDiv(w.getFullTime() - ID_OFFSET, DAY_TICKS);
            w.getPersistentDataContainer().set(KEY_NIGHT_ID, PersistentDataType.LONG, currentNightId);
        }
        wasNight = isNight();
        initialized = true;
    }

    /** Stable id for the current night (persisted across restarts and fixed against setTime jumps). */
    public long nightId() {
        ensureInitialized();
        return currentNightId;
    }

    private void advanceNightId(World w) {
        currentNightId++;
        if (w != null) {
            w.getPersistentDataContainer().set(KEY_NIGHT_ID, PersistentDataType.LONG, currentNightId);
        }
    }

    /** Called when FallenCovenant fires NightStartEvent. */
    public void onCovenantNightStart(World w) {
        ensureInitialized();
        advanceNightId(w);
        wasNight = true;
    }

    /** Called when FallenCovenant fires NightEndEvent. */
    public void onCovenantNightEnd(World w) {
        ensureInitialized();
        wasNight = false;
        plugin.forms().onDawn();
    }

    /** Polled by FormManager tick for standalone/vanilla mode without Covenant. */
    public void tickClock() {
        if (covenant()) return;
        ensureInitialized();
        World w = reference();
        if (w == null) return;
        boolean night = isNight();
        if (night && !wasNight) {
            advanceNightId(w);
            wasNight = true;
        } else if (!night && wasNight) {
            wasNight = false;
        }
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
