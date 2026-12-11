package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.SkillManager;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Map;

public final class FrostlingModule implements FormModule {
    private final FallenPlugin plugin;
    private WinterStormSkill winterStorm;
    private ColdSnapSkill coldSnap;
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
        coldSnap = new ColdSnapSkill(plugin, frost);
        ex.put(Skill.COLD_SNAP, coldSnap);
        ex.put(Skill.WINTER_STORM, winterStorm);
    }

    public ChillManager chill() { return chill; }
    public ColdSnapSkill coldSnap() { return coldSnap; }

    @Override public void abort(Player p, Session s) {
        coldSnap.abort(p, s);
        winterStorm.abort(p);
        skater.clear(p);
    }

    @Override public SkillManager.SlotStatus slotStatus(Skill sk, Session s, Session.Cd cd, long now, boolean ult) {
        if (sk == Skill.COLD_SNAP && s.snapChargeUntil > now) {
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, 1, "Charging", ult);
        }
        return null;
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
