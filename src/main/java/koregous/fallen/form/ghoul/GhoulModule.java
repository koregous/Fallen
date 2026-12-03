package koregous.fallen.form.ghoul;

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

public final class GhoulModule implements FormModule {
    private final FallenPlugin plugin;
    private VenomManager venom;
    private BlightSkill blight;

    public GhoulModule(FallenPlugin plugin) { this.plugin = plugin; }

    public VenomManager venom() { return venom; }

    @Override public Form form() { return Form.GHOUL; }

    @Override public void start(Map<Skill, ActiveSkill> ex) {
        venom = new VenomManager(plugin);
        blight = new BlightSkill(plugin, venom);
        ex.put(Skill.TOXIC_VIAL, new ToxicVialSkill(plugin, venom));
        ex.put(Skill.PESTILENCE, new PestilenceSkill(plugin, venom));
        ex.put(Skill.BLIGHT, blight);
    }

    @Override public void abort(Player p, Session s) {
        blight.abort(p);
        venom.abort(p, s);
    }

    @Override public Component hudLine(Player p, Session s, long now) { return venom.hudLine(p, s, now); }

    @Override public void onMeleeHit(Player p, Session s, LivingEntity target, EntityDamageByEntityEvent e,
                                     double charge, double fullCharge) {
        // Venom Fang: a full-charge hit adds Venom (spam-clicks add nothing)
        if (charge >= fullCharge && plugin.hotbar().isVenomFang(p.getInventory().getItemInMainHand())) {
            venom.fangHit(p, target);
        }
    }
}
