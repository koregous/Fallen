package koregous.fallen.progression;

import koregous.fallen.config.Msg;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** One-time rewards (stand-in for advancements; no datapack needed). */
public final class Milestones {
    private final FallenPlugin plugin;

    public Milestones(FallenPlugin plugin) { this.plugin = plugin; }

    public void grant(Player p, String id) {
        PlayerData d = plugin.store().get(p);
        if (!d.milestones.add(id)) return;
        int reward = plugin.getConfig().getInt("milestones." + id, 0);
        if (reward > 0) {
            Form bucket = plugin.forms().isActive(p) ? plugin.forms().peek(p).form
                    : (d.preferred() != null ? d.preferred() : Form.LYCAN);
            d.addEssence(bucket, reward);
            d.lifetimeEssence += reward;
        }
        String name = plugin.getConfig().getString("milestone-names." + id, id);
        p.sendMessage(plugin.msg().raw("milestone", Msg.t("name", name), Msg.n("reward", reward)));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        plugin.store().save(p);
    }
}
