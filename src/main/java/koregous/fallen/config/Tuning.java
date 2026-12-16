package koregous.fallen.config;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Skill;

import java.util.List;

/** Reads skill numbers from config. Arrays are indexed by tier (0..3). */
public final class Tuning {
    private final FallenPlugin plugin;

    public Tuning(FallenPlugin plugin) { this.plugin = plugin; }

    public double val(Skill s, String key, int tier) {
        String path = "skills." + s.id() + "." + key;
        List<Double> list = plugin.getConfig().getDoubleList(path);
        if (list.isEmpty()) return plugin.getConfig().getDouble(path, 0);
        return list.get(Math.min(Math.max(tier, 0), list.size() - 1));
    }

    public double flat(Skill s, String key, double def) {
        return plugin.getConfig().getDouble("skills." + s.id() + "." + key, def);
    }

    public int maxCharges(Skill s, int tier) {
        return Math.max(1, (int) val(s, "max-charges", tier));
    }
}
