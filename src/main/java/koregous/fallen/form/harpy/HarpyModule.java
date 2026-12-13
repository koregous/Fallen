package koregous.fallen.form.harpy;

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

public final class HarpyModule implements FormModule {
    private final FallenPlugin plugin;
    private HarpyManager harpy;
    private UpdraftSkill updraft;
    private GaleSkill gale;
    private SkyfallSkill skyfall;

    public HarpyModule(FallenPlugin plugin) { this.plugin = plugin; }

    public HarpyManager manager() { return harpy; }
    public SkyfallSkill skyfall() { return skyfall; }

    @Override public Form form() { return Form.HARPY; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        harpy = new HarpyManager(plugin);
        updraft = new UpdraftSkill(plugin, harpy);
        gale = new GaleSkill(plugin, harpy);
        skyfall = new SkyfallSkill(plugin, harpy, gale);
        ex.put(Skill.UPDRAFT, updraft);
        ex.put(Skill.GALE, gale);
        ex.put(Skill.SKYFALL, skyfall);
        harpy.start();
        gale.start();
    }

    @Override public void abort(Player p, Session s) {
        skyfall.abort(p, s);
        updraft.abort(p);
        gale.abort(p);
        harpy.abort(p, s);
    }

    /** Updraft and Skyfall are refused under a roof, before anything is spent. */
    @Override public boolean preCast(Player p, Session s, Skill sk, long now) {
        if ((sk != Skill.UPDRAFT && sk != Skill.SKYFALL) || !harpy.roofed(p)) return false;
        p.sendActionBar(plugin.msg().raw("harpy-roof"));
        return true;
    }

    @Override public Component hudLine(Player p, Session s, long now) { return harpy.hudLine(p, s, now); }

    @Override public void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                                     double charge, double fullCharge) {
        // a raised spear (vanilla charge attack) counts whatever the attack meter says
        boolean charging = p.isHandRaised() && plugin.hotbar().isSkyspear(p.getInventory().getItemInMainHand());
        if (charging || charge >= fullCharge) harpy.strike(p, s, target, e);
    }
}
