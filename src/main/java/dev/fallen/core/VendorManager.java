package dev.fallen.core;

import dev.fallen.FallenPlugin;
import dev.fallen.model.Form;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Vendor (permanent mode only). This class owns the fixed vendor: where it stands ({@code vendors.yml}) and the
 * entity that represents it.
 *
 * <p>The entity is deliberately NOT persistent: it is never written to the chunk, so a crash or a missed cleanup
 * cannot leave an orphan behind. It is respawned whenever its chunk's entities load. Every vendor entity carries a
 * PDC tag ({@code fallen:vendor}); anything tagged that is not where it belongs, and any duplicate, is removed.
 */
public final class VendorManager {
    public static final String FIXED = "fixed";

    private record Spot(String world, double x, double y, double z, float yaw) {
        Location toLocation() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, 0f);
        }
    }

    private final FallenPlugin plugin;
    private final NamespacedKey tagKey;
    private final File file;
    private Spot fixed;
    /** Entities this manager spawned and still believes are alive. */
    private final Set<UUID> live = new HashSet<>();
    /** Chunks that already have an {@link #ensureFixed()} queued, so a burst of load events spawns once. */
    private final Set<String> queued = new HashSet<>();

    public VendorManager(FallenPlugin plugin) {
        this.plugin = plugin;
        this.tagKey = new NamespacedKey(plugin, "vendor");
        this.file = new File(plugin.getDataFolder(), "vendors.yml");
    }

    // ------------------------------------------------------------------ lifecycle

    public void start() {
        load();
        // Chunks around spawn are already loaded when the plugin enables, so no load event will come for them.
        Bukkit.getScheduler().runTask(plugin, this::refresh);
    }

    /** Removes every vendor entity this instance spawned (plugin disable or /reload). */
    public void shutdown() {
        for (UUID id : new ArrayList<>(live)) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        live.clear();
    }

    /** After a config reload or any change that may add or remove the fixed vendor. */
    public void refresh() {
        ensureFixed();
    }

    // ------------------------------------------------------------------ rules

    /** Vendors exist at all: permanent mode and {@code vendor.enabled}. */
    public boolean shopOpen() {
        return plugin.forms().permanent() && plugin.getConfig().getBoolean("vendor.enabled", true);
    }

    private boolean fixedWanted() {
        if (!shopOpen()) return false;
        String mode = plugin.getConfig().getString("vendor.mode", "both");
        return "fixed".equalsIgnoreCase(mode) || "both".equalsIgnoreCase(mode);
    }

    /** Price of a sigil of {@code f}, by the form's unlock tier. */
    public int sigilPrice(Form f) {
        List<Integer> prices = plugin.getConfig().getIntegerList("vendor.price-by-tier");
        if (prices.isEmpty()) prices = List.of(10, 20, 35);
        return UnlockRules.costForTier(prices, plugin.unlocks().tier(f));
    }

    public int humanityPrice() {
        return Math.max(0, plugin.getConfig().getInt("vendor.price-humanity", 5));
    }

    // ------------------------------------------------------------------ identity

    public boolean isVendor(Entity e) {
        return e != null && e.getPersistentDataContainer().has(tagKey, PersistentDataType.STRING);
    }

    private String tagOf(Entity e) {
        return e.getPersistentDataContainer().get(tagKey, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------------ fixed vendor

    public boolean hasFixed() { return fixed != null; }

    /** Places the fixed vendor at {@code where}, replacing any earlier one. */
    public void setFixed(Location where) {
        removeFixedEntities();
        float yaw = (where.getYaw() + 180f) % 360f; // face the admin who placed it
        fixed = new Spot(where.getWorld().getName(), Math.floor(where.getX()) + 0.5, where.getY(),
                Math.floor(where.getZ()) + 0.5, yaw);
        save();
        ensureFixed();
    }

    /** Removes the fixed vendor. Returns false if there was none. */
    public boolean clearFixed() {
        if (fixed == null) return false;
        removeFixedEntities();
        fixed = null;
        save();
        return true;
    }

    private void removeFixedEntities() {
        if (fixed == null) return;
        Location loc = fixed.toLocation();
        if (loc == null) return;
        World w = loc.getWorld();
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        if (!w.isChunkLoaded(cx, cz)) return; // unloaded: the entity is not saved, so nothing is left behind
        for (Entity e : w.getChunkAt(cx, cz).getEntities()) {
            if (isVendor(e)) {
                live.remove(e.getUniqueId());
                e.remove();
            }
        }
    }

    /**
     * Makes sure exactly one fixed vendor stands at the saved spot if its chunk is loaded (and none if the vendor is
     * not wanted any more). Safe to call at any time.
     */
    public void ensureFixed() {
        if (fixed == null) return;
        Location loc = fixed.toLocation();
        if (loc == null) return;
        World w = loc.getWorld();
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        if (!w.isChunkLoaded(cx, cz)) return;

        boolean wanted = fixedWanted();
        Entity keep = null;
        for (Entity e : w.getChunkAt(cx, cz).getEntities()) {
            if (!isVendor(e)) continue;
            if (wanted && keep == null && FIXED.equals(tagOf(e))) {
                keep = e;
            } else {
                live.remove(e.getUniqueId()); // duplicate, or no longer wanted
                e.remove();
            }
        }
        if (keep != null) {
            live.add(keep.getUniqueId());
        } else if (wanted) {
            spawnFixed(loc);
        }
    }

    private void spawnFixed(Location loc) {
        WanderingTrader v = loc.getWorld().spawn(loc, WanderingTrader.class, t -> {
            t.setAI(false);
            t.setInvulnerable(true);
            t.setPersistent(false);          // never saved with the chunk: no orphans after a crash
            t.setRemoveWhenFarAway(false);
            t.setCanPickupItems(false);
            t.setCollidable(false);
            t.customName(plugin.msg().raw("vendor-title"));
            t.setCustomNameVisible(true);
            t.getPersistentDataContainer().set(tagKey, PersistentDataType.STRING, FIXED);
        });
        live.add(v.getUniqueId());
    }

    /** A chunk's entities just loaded: sweep stray vendors and (re)spawn the fixed vendor if this is its chunk. */
    public void onEntitiesLoad(World w, int cx, int cz, List<Entity> entities) {
        boolean fixedChunk = isFixedChunk(w, cx, cz);
        List<Entity> strays = new ArrayList<>();
        for (Entity e : entities) {
            if (isVendor(e) && !fixedChunk && !live.contains(e.getUniqueId())) strays.add(e);
        }
        if (!strays.isEmpty()) {
            // not inside the load event itself: the chunk is not fully settled yet
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (Entity e : strays) if (e.isValid()) e.remove();
            });
        }
        if (fixedChunk && queued.add(w.getName() + ":" + cx + ":" + cz)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                queued.remove(w.getName() + ":" + cx + ":" + cz);
                ensureFixed();
            });
        }
    }

    private boolean isFixedChunk(World w, int cx, int cz) {
        if (fixed == null || !fixed.world().equals(w.getName())) return false;
        return ((int) Math.floor(fixed.x()) >> 4) == cx && ((int) Math.floor(fixed.z()) >> 4) == cz;
    }

    // ------------------------------------------------------------------ player-facing

    /** {@code /forms vendor}: where can I find one? */
    public void tellWhere(Player p) {
        Msg m = plugin.msg();
        if (fixedWanted() && fixed != null) {
            m.send(p, "vendor-where-fixed", Msg.n("x", (int) Math.floor(fixed.x())),
                    Msg.n("y", (int) Math.floor(fixed.y())), Msg.n("z", (int) Math.floor(fixed.z())));
        } else {
            m.send(p, "vendor-where-none");
        }
    }

    /** Plain lines for {@code /forms vendor status}. */
    public List<String> statusLines() {
        List<String> out = new ArrayList<>();
        out.add("Form mode: " + plugin.forms().modeName() + ", vendors "
                + (plugin.getConfig().getBoolean("vendor.enabled", true) ? "enabled" : "disabled")
                + " (mode " + plugin.getConfig().getString("vendor.mode", "both") + ")");
        if (fixed == null) {
            out.add("Fixed vendor: not placed (/forms vendor set)");
        } else {
            Location loc = fixed.toLocation();
            boolean loaded = loc != null && loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
            int entities = 0;
            if (loaded) {
                for (Entity e : loc.getWorld().getChunkAt(loc.getBlockX() >> 4, loc.getBlockZ() >> 4).getEntities()) {
                    if (isVendor(e)) entities++;
                }
            }
            out.add("Fixed vendor: " + fixed.world() + " " + (int) Math.floor(fixed.x()) + " "
                    + (int) Math.floor(fixed.y()) + " " + (int) Math.floor(fixed.z())
                    + (loc == null ? " (world not loaded)" : loaded ? ", chunk loaded, " + entities + " entity" : ", chunk not loaded"));
        }
        return out;
    }

    // ------------------------------------------------------------------ vendors.yml

    private void load() {
        fixed = null;
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection c = y.getConfigurationSection("fixed");
        if (c == null) return;
        String world = c.getString("world");
        if (world == null || world.isBlank()) return;
        fixed = new Spot(world, c.getDouble("x"), c.getDouble("y"), c.getDouble("z"), (float) c.getDouble("yaw"));
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (fixed != null) {
            y.set("fixed.world", fixed.world());
            y.set("fixed.x", fixed.x());
            y.set("fixed.y", fixed.y());
            y.set("fixed.z", fixed.z());
            y.set("fixed.yaw", (double) fixed.yaw());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save vendors.yml: " + ex.getMessage());
        }
    }
}
