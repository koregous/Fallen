package koregous.fallen.form;

import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.SkillManager;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Map;

/**
 * Everything one form contributes to the shared skill pipeline. SkillManager owns one module per form and calls
 * these hooks instead of branching on {@link Form}. Every hook has a neutral default, so a form only overrides
 * what it actually changes. Adding a form also needs its Form and Skill entries, a signature weapon and config.
 */
public interface FormModule {

    Form form();

    /** Build this form's managers and skills, register its executors, start its tasks. Called once. */
    void start(Map<Skill, ActiveSkill> executors);

    /** Transformation ended or the player died: stop timed states without rewards. Called for every module. */
    default void abort(Player p, Session s) {}

    /** A hostile died to this form, before kill-chain bookkeeping (runs even if kill-chain is disabled). */
    default void onKillPre(Player killer, Session s, long now) {}

    /** Same kill, after the kill chain and base Frenzy. Return true if it refunded/shortened something (chain flash). */
    default boolean onKillPost(Player killer, Session s, long now, boolean wasMarked) { return false; }

    /** Extra action-bar line when no flash text is showing, or null. */
    default Component hudLine(Player p, Session s, long now) { return null; }

    /** True to hide the Frenzy aura (e.g. a cloaked Wraith). */
    default boolean auraSuppressed(Session s, long now) { return false; }

    /** Multiplier on a skill's cooldown for this session. */
    default double cooldownMultiplier(Session s, Skill sk, long now) { return 1.0; }

    /** Multiplier on hit-chain cooldown reduction. */
    default double hitChainMultiplier(Session s, long now) { return 1.0; }

    /** Adjust Frenzy gained; return 0 or less to block the gain. */
    default int frenzyGain(Session s, int n, long now) { return n; }

    /** Override what a skill pane shows, or null for the default. */
    default SkillManager.SlotStatus slotStatus(Skill sk, Session s, Session.Cd cd, long now, boolean ultimate) { return null; }

    /** Handle a cast before the normal path (e.g. a recast that is not a new cast). Return true if consumed. */
    default boolean preCast(Player p, Session s, Skill sk, long now) { return false; }

    /**
     * A transformed player's melee hit landed on a valid target (already past the shared damage handling).
     * charge is the attack-charge scale, fullCharge the config threshold for a "full-charge" hit.
     */
    default void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                            double charge, double fullCharge) {}
}
