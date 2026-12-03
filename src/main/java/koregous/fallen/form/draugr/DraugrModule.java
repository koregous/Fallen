package koregous.fallen.form.draugr;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Map;

public final class DraugrModule implements FormModule {
    private final FallenPlugin plugin;
    private DraugrManager draugr;

    public DraugrModule(FallenPlugin plugin) { this.plugin = plugin; }

    public DraugrManager manager() { return draugr; }

    @Override public Form form() { return Form.DRAUGR; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        draugr = new DraugrManager(plugin);
        ex.put(Skill.BONEWALL, new BonewallSkill(plugin, draugr));
        ex.put(Skill.GRAVE_SLAM, new GraveSlamSkill(plugin, draugr));
        ex.put(Skill.RECKONING, new ReckoningSkill(plugin, draugr));
        draugr.start();
    }

    @Override public void abort(Player p, Session s) { draugr.abort(p, s); }

    @Override public boolean onKillPost(Player killer, Session s, long now, boolean wasMarked) {
        draugr.onKill(killer, s);
        return false;
    }

    @Override public Component hudLine(Player p, Session s, long now) { return draugr.hudLine(s, now); }

    @Override public void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                                     double charge, double fullCharge) {
        // Bone Maul: a full-charge hit spends part of the Grudge bank as bonus damage
        if (charge >= fullCharge && plugin.hotbar().isBoneMaul(p.getInventory().getItemInMainHand())) {
            draugr.maulHit(p, s, target, e);
        }
    }
}
