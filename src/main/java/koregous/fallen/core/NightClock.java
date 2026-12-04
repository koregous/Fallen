package koregous.fallen.core;

import koregous.fallen.covenant.CovenantBridge;
import koregous.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Where night comes from ({@code night.source}):
 * <ul>
 *   <li>{@code world} (default): plain world time, sunset (tick 12000) to the end of the day (tick 24000).
 *       {@code /time set night} and {@code /forms admin night on} work as expected.</li>
 *   <li>{@code covenant}: whatever FallenCovenant says (Covenant {@code EventService.isNight}). Opt-in, and only
 *       used while FallenCovenant is actually enabled; otherwise world time is used.</li>
 * </ul>
 *
 * <p>To prevent rapid setTime() cycles (e.g. a pinned night clock at 12800) from jumping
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

    /** The configured source: {@code "covenant"} or {@code "world"} (anything unrecognised counts as world). */
    public String configuredSource() {
        String v = plugin.getConfig().getString("night.source", "world");
        return v != null && v.equalsIgnoreCase("covenant") ? "covenant" : "world";
    }

    /**
     * Whether Covenant is the night source right now: asked for in the config AND installed. Re-checked each call
     * (cheap), so a Covenant that enables later, a reload or a config change is picked up.
     */
    public boolean covenantSource() { return configuredSource().equals("covenant") && CovenantBridge.present(); }

    private boolean covenant() { return covenantSource(); }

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
        if (!covenant()) return; // world time is the source: tickClock() advances the id
        ensureInitialized();
        advanceNightId(w);
        wasNight = true;
    }

    /** Called when FallenCovenant fires NightEndEvent. */
    public void onCovenantNightEnd(World w) {
        if (!covenant()) return;
        ensureInitialized();
        wasNight = false;
        plugin.forms().onDawn();
    }

    /** Polled by the FormManager tick when world time is the night source. */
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

    /** Ticks until dawn; 0 when it is not night (or in the moment the night source has not yet ended it). */
    public long remainingTicks() {
        World w = reference();
        if (w == null || !isNight()) return 0;
        long t = w.getTime();
        return t < NIGHT_START ? 0 : DAY_TICKS - t;
    }

    public boolean worldEnabled(World w) {
        List<String> list = plugin.getConfig().getStringList("night.enabled-worlds");
        // An empty list or "*" means every world, so the Nether, the End and any extra dimension work too.
        if (list.isEmpty() || list.contains("*")) return true;
        return list.contains(w.getName());
    }
}
