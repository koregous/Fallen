package koregous.fallen.core;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Optional LibsDisguises integration. Runs configurable console commands, no compile dependency. */
public final class DisguiseHook {
    private final FallenPlugin plugin;
    private final Set<UUID> disguised = new HashSet<>();

    public DisguiseHook(FallenPlugin plugin) { this.plugin = plugin; }

    private boolean available() {
        return plugin.getConfig().getBoolean("disguises.enabled", true)
                && Bukkit.getPluginManager().isPluginEnabled("LibsDisguises");
    }

    private void run(String template, Player p) {
        if (template == null || template.isBlank()) return;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), template.replace("{player}", p.getName()));
    }

    public void apply(Player p, Form form) {
        if (!available()) return;
        String cmd = plugin.getConfig().getString("disguises.apply." + form.id());
        if (cmd == null) return;
        remove(p);
        run(cmd, p);
        disguised.add(p.getUniqueId());
    }

    public void remove(Player p) {
        if (!disguised.remove(p.getUniqueId())) return;
        if (!available()) return;
        run(plugin.getConfig().getString("disguises.remove"), p);
    }
}
