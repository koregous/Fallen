package koregous.fallen.form.wraith;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.Map;

public final class WraithModule implements FormModule {
    private final FallenPlugin plugin;
    private WraithManager wraith;

    public WraithModule(FallenPlugin plugin) { this.plugin = plugin; }

    public WraithManager manager() { return wraith; }

    @Override public Form form() { return Form.WRAITH; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        wraith = new WraithManager(plugin);
        ex.put(Skill.SHADOWSTEP, new ShadowstepSkill(plugin, wraith));
        ex.put(Skill.HOLLOW_CLOAK, new HollowCloakSkill(plugin, wraith));
        ex.put(Skill.ECLIPSE, new EclipseSkill(plugin, wraith));
        wraith.start();
    }

    @Override public void abort(Player p, Session s) { wraith.abort(p, s); }

    @Override public boolean auraSuppressed(Session s, long now) { return s.cloakUntil > now; } // a cloaked Wraith leaves no trail

    /**
     * A kill made soon after a Shadowstep builds extra Frenzy. Tier 3 also gives the Shadowstep charge back
     * (once per Shadowstep). Kill-chain cooldown cuts and the base Frenzy already came from the shared kill path.
     */
    @Override public boolean onKillPost(Player killer, Session s, long now, boolean wasMarked) {
        if (s.shadowstepKillUntil <= now) return false;
        int gain = plugin.getConfig().getInt("frenzy.wraith-sources.shadowstep-kill", 1);
        if (gain > 0) plugin.skills().addFrenzy(killer, gain);
        if (plugin.store().get(killer).tier(Skill.SHADOWSTEP) >= 3 && plugin.skills().refundCharge(killer, Skill.SHADOWSTEP)) {
            s.shadowstepKillUntil = 0;
            plugin.skills().flash(s, Component.text("Shadowstep refunded", NamedTextColor.GRAY), 1500);
        }
        return false;
    }
}
