package koregous.fallen.form.fiend;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.SkillManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.Map;

public final class FiendModule implements FormModule {
    private final FallenPlugin plugin;
    private HexboltSkill hexbolt;
    private HellcircleSkill hellcircle;
    private CataclysmSkill cataclysm;
    private InfernalOrb orb;

    public FiendModule(FallenPlugin plugin) { this.plugin = plugin; }

    public CataclysmSkill cataclysm() { return cataclysm; }
    public InfernalOrb orb() { return orb; }
    public HexboltSkill hexbolt() { return hexbolt; }

    @Override public Form form() { return Form.FIEND; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        hexbolt = new HexboltSkill(plugin);
        ex.put(Skill.HEXBOLT, hexbolt);
        hellcircle = new HellcircleSkill(plugin);
        orb = new InfernalOrb(plugin);
        cataclysm = new CataclysmSkill(plugin);
        ex.put(Skill.HELLCIRCLE, hellcircle);
        ex.put(Skill.CATACLYSM, cataclysm);
    }

    @Override public void abort(Player p, Session s) {
        cataclysm.abort(p, s);
        hexbolt.abort(p, s);
    }

    /** Ember Step: recasting Hellcircle inside its window teleports to the circle. No charge, no cooldown. */
    @Override public boolean preCast(Player p, Session s, Skill sk, long now) {
        if (sk != Skill.HELLCIRCLE || s.emberStepUntil <= now) return false;
        if (hellcircle.emberStep(p, s)) {
            s.globalCdEnd = now + plugin.getConfig().getLong("controls.global-cooldown-ms", 250);
        }
        return true;
    }

    @Override public SkillManager.SlotStatus slotStatus(Skill sk, Session s, Session.Cd cd, long now, boolean ult) {
        if (sk == Skill.CATACLYSM && s.channelUntil > now) {
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, 1, "Channeling", ult);
        }
        if (sk == Skill.HEXBOLT && s.hexChargeUntil > now) {
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, 1, "Charging", ult);
        }
        return null;
    }

    /** A marked enemy's kill refunds a full Hexfire. */
    @Override public boolean onKillPost(Player killer, Session s, long now, boolean wasMarked) {
        String root = "kill-chain." + s.form.id() + ".";
        if (wasMarked && plugin.getConfig().getBoolean(root + "hexbolt-refund-on-marked-kill", true)
                && plugin.skills().refundCharge(killer, Skill.HEXBOLT)) {
            plugin.skills().flash(s, Component.text("Marked kill: Hexfire refunded", NamedTextColor.LIGHT_PURPLE), 1800);
            return true;
        }
        return false;
    }
}
