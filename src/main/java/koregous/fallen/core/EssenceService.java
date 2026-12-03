package koregous.fallen.core;

import koregous.fallen.FallenPlugin;
import koregous.fallen.api.BannerZoneProvider;
import koregous.fallen.api.EssenceEarnEvent;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class EssenceService {
    private final FallenPlugin plugin;

    public EssenceService(FallenPlugin plugin) { this.plugin = plugin; }

    /** Awards Essence to the active monster form. Closes the form switch window. */
    public void award(Player p, int amount, String reason) {
        if (amount <= 0 || !plugin.forms().isActive(p)) return;
        Session s = plugin.forms().peek(p);
        Form f = s.form;
        EssenceEarnEvent ev = new EssenceEarnEvent(p, f, amount, reason);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled() || ev.getAmount() <= 0) return;
        int n = ev.getAmount();

        PlayerData d = plugin.store().get(p);
        d.addEssence(f, n);
        d.lifetimeEssence += n;
        d.nightEssence += n;
        d.windowClosed = true;
        persist(p, s);

        Component text = plugin.msg().raw("essence-gain", Msg.n("n", n));
        s.actionText = text;
        s.actionUntil = System.currentTimeMillis() + 2500;
        if (!plugin.skills().hudShowing(s)) p.sendActionBar(text);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.5f, 1.5f);
    }

    /**
     * Writes the new balance into the player's data right away, so a crash does not lose it. The PDC write only
     * changes the in-memory player data; saveData() puts it on disk, at most once per interval to keep it cheap.
     */
    private void persist(Player p, Session s) {
        plugin.store().save(p);
        long now = System.currentTimeMillis();
        long every = plugin.getConfig().getLong("essence.disk-save-interval-seconds", 30) * 1000L;
        if (every >= 0 && now - s.lastDiskSaveMs >= every) {
            s.lastDiskSaveMs = now;
            p.saveData();
        }
    }

    /** Called when a transformed player kills something. */
    public void onKill(Player killer, LivingEntity victim) {
        if (!plugin.forms().isActive(killer)) return;
        if (!(victim instanceof Enemy)) return;
        if (plugin.targeting().isImp(victim) || plugin.targeting().noEssence(victim)) return;

        PlayerData d = plugin.store().get(killer);
        d.nightKills++;
        d.lifetimeKills++;

        double chance = plugin.getConfig().getDouble("essence.chance", 0.35);
        int min = plugin.getConfig().getInt("essence.min", 1);
        int max = plugin.getConfig().getInt("essence.max", 3);
        ConfigurationSection over = plugin.getConfig()
                .getConfigurationSection("essence.types." + victim.getType().getKey().getKey());
        if (over != null) {
            chance = over.getDouble("chance", chance);
            min = over.getInt("min", min);
            max = over.getInt("max", max);
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (r.nextDouble() > chance) return;
        int amount = min >= max ? min : r.nextInt(min, max + 1);

        BannerZoneProvider bz = plugin.api().bannerZones();
        if (bz != null && bz.isInBannerZone(killer)) {
            amount = (int) Math.round(amount * plugin.getConfig().getDouble("essence.banner-zone-multiplier", 1.5));
        }
        award(killer, amount, "kill:" + victim.getType().getKey().getKey());
    }

    public boolean ignoredSpawnReason(String reason) {
        List<String> list = plugin.getConfig().getStringList("essence.ignore-spawn-reasons");
        return list.contains(reason);
    }
}
