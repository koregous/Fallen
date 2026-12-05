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
    private ChillManager chill;
    private SkaterManager skater;

    public FrostlingModule(FallenPlugin plugin) { this.plugin = plugin; }

    @Override public Form form() { return Form.FROSTLING; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        FrostEffects frost = new FrostEffects(plugin);
        chill = new ChillManager(plugin, frost);
        chill.start();
        skater = new SkaterManager(plugin, frost, chill);
        skater.start();
        winterStorm = new WinterStormSkill(plugin, frost);
        ex.put(Skill.ICEDUST, new IcedustSkill(plugin, frost));
        ex.put(Skill.GLACIAL_PULSE, new GlacialPulseSkill(plugin, frost));
        ex.put(Skill.WINTER_STORM, winterStorm);
    }

    public ChillManager chill() { return chill; }

    @Override public void abort(Player p, Session s) {
        winterStorm.abort(p);
        skater.clear(p);
    }

    @Override public void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                                     double charge, double fullCharge) {
        // Frostblade: from Frostborn tier 1 its hits slow the target, and every full-charge hit builds Chill
        if (plugin.hotbar().isFrostblade(p.getInventory().getItemInMainHand())) {
            plugin.passives().frostbladeHit(p, target);
            if (charge >= fullCharge) {
                int stacks = (int) plugin.tuning().flat(Skill.FROSTBORN, "weapon-chill-stacks", 1);
                chill.addStacks(p, target, stacks);
            }
        }
    }
}
