package koregous.fallen.form.lycan;

import koregous.fallen.lib.TimeText;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.form.FormModule;
import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.SkillManager;
import org.bukkit.entity.Player;

import java.util.Map;

public final class LycanModule implements FormModule {
    private final FallenPlugin plugin;
    private BleedManager bleed;
    private HuntingGroundSkill huntingGround;
    private HuntersHowlSkill huntersHowl;
    private SavageLeapSkill savageLeap;

    public LycanModule(FallenPlugin plugin) { this.plugin = plugin; }

    public BleedManager bleed() { return bleed; }
    public HuntingGroundSkill huntingGround() { return huntingGround; }
    public HuntersHowlSkill huntersHowl() { return huntersHowl; }

    @Override public Form form() { return Form.LYCAN; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        savageLeap = new SavageLeapSkill(plugin);
        ex.put(Skill.SAVAGE_LEAP, savageLeap);
        huntersHowl = new HuntersHowlSkill(plugin);
        ex.put(Skill.HUNTERS_HOWL, huntersHowl);
        bleed = new BleedManager(plugin);
        huntingGround = new HuntingGroundSkill(plugin);
        ex.put(Skill.HUNTING_GROUND, huntingGround);
    }

    @Override public boolean preCast(Player p, Session s, Skill sk, long now) {
        if (sk != Skill.SAVAGE_LEAP || s.braceUntil <= now) return false;
        return savageLeap.release(p);
    }

    @Override public void abort(Player p, Session s) {
        // Clean up Savage Leap charge state
        savageLeap.abort(p, s);
        huntingGround.end(p, s, false);
        huntersHowl.clearMarks(p);
    }

    @Override public void onKillPre(Player killer, Session s, long now) {
        if (huntingGround.buffed(s)) huntingGround.onKill(killer, s);
    }

    @Override public double hitChainMultiplier(Session s, long now) {
        return huntingGround.buffed(s) ? plugin.getConfig().getDouble("hit-chain.hunting-ground-multiplier", 1.0) : 1.0;
    }

    @Override public int frenzyGain(Session s, int n, long now) {
        if (huntingGround.buffed(s)) {
            n = Math.max(1, (int) Math.round(n * plugin.tuning().flat(Skill.HUNTING_GROUND, "frenzy-gain-multiplier", 2)));
        }
        return n;
    }

    @Override public SkillManager.SlotStatus slotStatus(Skill sk, Session s, Session.Cd cd, long now, boolean ult) {
        // Savage Leap charge display (like Grave Slam brace)
        if (sk == Skill.SAVAGE_LEAP && s.braceUntil > now) {
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, 1, "Charging: press to leap", ult);
        }
        if (cd.held && sk == Skill.HUNTING_GROUND) {
            double left = TimeText.left(s.huntingGroundUntil, now);
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, left,
                    "Active " + TimeText.whole(left) + "s", ult);
        }
        return null;
    }
}
