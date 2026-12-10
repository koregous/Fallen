package koregous.fallen.form.draugr;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.SkillManager;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Map;

public final class DraugrModule implements FormModule {
    private final FallenPlugin plugin;
    private DraugrManager draugr;
    private GraveSlamSkill graveSlam;

    public DraugrModule(FallenPlugin plugin) { this.plugin = plugin; }

    public DraugrManager manager() { return draugr; }

    @Override public Form form() { return Form.DRAUGR; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        draugr = new DraugrManager(plugin);
        ex.put(Skill.BONEWALL, new BonewallSkill(plugin, draugr));
        graveSlam = new GraveSlamSkill(plugin, draugr);
        ex.put(Skill.GRAVE_SLAM, graveSlam);
        ex.put(Skill.RECKONING, new ReckoningSkill(plugin, draugr));
        draugr.start();
    }

    @Override public void abort(Player p, Session s) {
        graveSlam.abort(p, s); // before the manager wipes the session's brace fields
        draugr.abort(p, s);
    }

    /** Grave Slam while bracing: the press is the release, not a new cast. */
    @Override public boolean preCast(Player p, Session s, Skill sk, long now) {
        if (sk != Skill.GRAVE_SLAM || s.braceUntil <= now) return false;
        graveSlam.release(p);
        return true;
    }

    @Override public SkillManager.SlotStatus slotStatus(Skill sk, Session s, Session.Cd cd, long now, boolean ultimate) {
        if (sk == Skill.GRAVE_SLAM && s.braceUntil > now) {
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, 1, "Bracing: press to slam", ultimate);
        }
        return null;
    }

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
