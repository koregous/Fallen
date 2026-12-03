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
    private BloodMoonSkill bloodMoon;
    private HowlSkill howl;

    public LycanModule(FallenPlugin plugin) { this.plugin = plugin; }

    public BleedManager bleed() { return bleed; }
    public BloodMoonSkill bloodMoon() { return bloodMoon; }
    public HowlSkill howl() { return howl; }

    @Override public Form form() { return Form.LYCAN; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        ex.put(Skill.POUNCE, new PounceSkill(plugin));
        howl = new HowlSkill(plugin);
        ex.put(Skill.HOWL, howl);
        bleed = new BleedManager(plugin);
        bloodMoon = new BloodMoonSkill(plugin);
        ex.put(Skill.BLOOD_MOON, bloodMoon);
    }

    @Override public void abort(Player p, Session s) {
        bloodMoon.end(p, s, false);
        howl.clearMarks(p);
    }

    @Override public void onKillPre(Player killer, Session s, long now) {
        if (s.bloodMoonUntil > now) bloodMoon.onKill(killer, s);
    }

    @Override public double cooldownMultiplier(Session s, Skill sk, long now) {
        if (sk == Skill.POUNCE && s.bloodMoonUntil > now) {
            return plugin.tuning().flat(Skill.BLOOD_MOON, "pounce-cooldown-multiplier", 0.5);
        }
        return 1.0;
    }

    @Override public double hitChainMultiplier(Session s, long now) {
        return s.bloodMoonUntil > now ? plugin.getConfig().getDouble("hit-chain.blood-moon-multiplier", 1.0) : 1.0;
    }

    @Override public int frenzyGain(Session s, int n, long now) {
        if (s.exhaustedUntil > now) return 0; // Exhausted after Blood Moon: no Frenzy gain
        if (s.bloodMoonUntil > now) {
            n = Math.max(1, (int) Math.round(n * plugin.tuning().flat(Skill.BLOOD_MOON, "frenzy-gain-multiplier", 2)));
        }
        return n;
    }

    @Override public SkillManager.SlotStatus slotStatus(Skill sk, Session s, Session.Cd cd, long now, boolean ult) {
        if (cd.held && sk == Skill.BLOOD_MOON) {
            double left = Math.max(0, (s.bloodMoonUntil - now) / 1000.0);
            return new SkillManager.SlotStatus(SkillManager.State.COOLDOWN, left,
                    String.format(java.util.Locale.ROOT, "Active %.0fs", left), ult);
        }
        return null;
    }
}
