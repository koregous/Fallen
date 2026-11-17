package dev.fallen.covenant;

import com.fallenserver.fallencovenant.api.Covenant;
import dev.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.ServicePriority;

/**
 * The only place that touches the FallenCovenant API. Nothing else may reference Covenant classes, so Fallen still
 * loads when Covenant is absent (callers check {@link #present()} first and never link this class otherwise).
 */
public final class CovenantBridge {
    private CovenantBridge() {}

    public static boolean present() {
        return Bukkit.getPluginManager().isPluginEnabled("FallenCovenant");
    }

    /** Adversary's night for this world, as published through Covenant. */
    public static boolean isNight(World w) { return Covenant.isNight(w); }

    /** Publishes Fallen's FormService so Covenant and Adversary can ask who is a monster, and registers event listeners. */
    public static void register(FallenPlugin plugin) {
        registerFormService(plugin);
        Bukkit.getPluginManager().registerEvents(new CovenantNightListener(plugin), plugin);
    }

    /** Publishes Fallen's FormService so Covenant and Adversary can ask who is a monster. */
    public static void registerFormService(FallenPlugin plugin) {
        Bukkit.getServicesManager().register(com.fallenserver.fallencovenant.api.service.FormService.class,
                new FallenFormService(plugin), plugin, ServicePriority.Normal);
    }
}
