package koregous.fallen.form.hollow;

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

public final class HollowModule implements FormModule {
    private final FallenPlugin plugin;
    private HollowManager hollow;

    public HollowModule(FallenPlugin plugin) { this.plugin = plugin; }

    public HollowManager manager() { return hollow; }

    @Override public Form form() { return Form.HOLLOW; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        hollow = new HollowManager(plugin);
        ex.put(Skill.SOULPIERCER, new SoulpiercerSkill(plugin, hollow));
        ex.put(Skill.SOUL_HARVEST, new SoulHarvestSkill(plugin, hollow));
        ex.put(Skill.LEGION, new LegionSkill(plugin, hollow));
        hollow.start();
    }

    @Override public void abort(Player p, Session s) { hollow.abort(p, s); }

    @Override public Component hudLine(Player p, Session s, long now) { return hollow.hudLine(p, s, now); }

    @Override public void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                                     double charge, double fullCharge) {
        // Soul Scythe: any hit sends every Thrall after the target
        if (plugin.hotbar().isSoulScythe(p.getInventory().getItemInMainHand())) hollow.focus(p, target);
    }
}
