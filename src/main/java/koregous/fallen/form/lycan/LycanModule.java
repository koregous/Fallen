package koregous.fallen.form.lycan;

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

    public LycanModule(FallenPlugin plugin) { this.plugin = plugin; }

    public BleedManager bleed() { return bleed; }
    public HuntingGroundSkill huntingGround() { return huntingGround; }
    public HuntersHowlSkill huntersHowl() { return huntersHowl; }

    @Override public Form form() { return Form.LYCAN; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        ex.put(Skill.SAVAGE_LEAP, new SavageLeapSkill(plugin));
        huntersHowl = new HuntersHowlSkill(plugin);
        ex.put(Skill.HUNTERS_HOWL, huntersHowl);
        bleed = new BleedManager(plugin);
        huntingGround = new HuntingGroundSkill(plugin);
        ex.put(Skill.HUNTING_GROUND, huntingGround);
    }

    @Override public void abort(Player p, Session s) {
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
        if (cd.held && sk == Skill.HUNTING_GROUND) {
            double left = Math.max(0, (s.huntingGroundUntil - now) / 1000.0);
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, left,
                    String.format(java.util.Locale.ROOT, "Active %.0fs", left), ult);
        }
        return null;
    }
}
