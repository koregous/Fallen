package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Map;

public final class FrostlingModule implements FormModule {
    private final FallenPlugin plugin;
    private WinterStormSkill winterStorm;

    public FrostlingModule(FallenPlugin plugin) { this.plugin = plugin; }

    @Override public Form form() { return Form.FROSTLING; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        FrostEffects frost = new FrostEffects(plugin);
        winterStorm = new WinterStormSkill(plugin, frost);
        ex.put(Skill.ICEDUST, new IcedustSkill(plugin, frost));
        ex.put(Skill.GLACIAL_PULSE, new GlacialPulseSkill(plugin, frost));
        ex.put(Skill.WINTER_STORM, winterStorm);
    }

    @Override public void abort(Player p, Session s) { winterStorm.abort(p); }

    @Override public void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                                     double charge, double fullCharge) {
        // Frostblade: from Frostborn tier 1 its hits chill the target
        if (plugin.hotbar().isFrostblade(p.getInventory().getItemInMainHand())) {
            plugin.passives().frostbladeHit(p, target);
        }
    }
}
