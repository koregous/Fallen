package koregous.fallen.form.ghoul;

import koregous.fallen.form.frostling.FrostEffects;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Skill 1: throw a vial that arcs through the air. A direct hit adds Venom stacks; wherever it lands it bursts into
 * a poison field. The vial is an ItemDisplay moved by this code, so it can never break or ignite a block. Frenzy is
 * only spent when the vial hits an enemy directly (a vial that lands on the ground keeps it).
 */
public final class ToxicVialSkill implements ActiveSkill {
    private static final Skill SK = Skill.TOXIC_VIAL;
    private static final Color VENOM = Color.fromRGB(110, 190, 60);
    private static final Color VENOM_DARK = Color.fromRGB(30, 70, 20);
    private final FallenPlugin plugin;
    private final VenomManager venom;

    public ToxicVialSkill(FallenPlugin plugin, VenomManager venom) {
        this.plugin = plugin;
        this.venom = venom;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        final double range = t.flat(SK, "range", 14);
        final double speed = t.flat(SK, "speed", 1.0);
        final double gravity = t.flat(SK, "gravity", 0.045);
        final double radius = t.val(SK, "field-radius", tier);
        final boolean lingering = tier >= 2 && choice == 1;
        final boolean weeping = tier >= 2 && choice == 2;
        final int fieldTicks = (int) Math.round((t.flat(SK, "field-seconds", 5)
                + (lingering ? t.flat(SK, "branch-a-field-bonus-seconds", 3) : 0)) * 20);
        final int direct = (int) t.flat(SK, "direct-stacks", 3)
                + (int) Math.ceil(ticket.stacks() * t.flat(SK, "frenzy-stack-ratio", 0.5));

        final Location eye = p.getEyeLocation();
        final Vector dir = eye.getDirection().normalize();
        final Vector vel = dir.clone().multiply(speed).add(new Vector(0, t.flat(SK, "lift", 0.1), 0));
        final Location cur = eye.clone().add(dir.clone().multiply(0.8));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITCH_THROW, 1f, 0.9f);
        final ItemDisplay visual = spawnVisual(cur);

        new BukkitRunnable() {
            double travelled = 0;

            @Override
            public void cancel() throws IllegalStateException {
                if (visual != null && visual.isValid()) visual.remove();
                super.cancel();
            }

            @Override
            public void run() {
                if (!p.isOnline() || visual == null || !visual.isValid()) { cancel(); return; }
                World w = cur.getWorld();
                for (int sub = 0; sub < 2; sub++) {
                    Vector step = vel.clone().multiply(0.5);
                    cur.add(step);
                    travelled += step.length();
                    w.spawnParticle(Particle.DUST, cur, 2, 0.05, 0.05, 0.05, 0, VenomManager.VENOM_DUST);
                    plugin.fx().trail(tier, cur, VENOM, VENOM_DARK); // effects.enhanced

                    if (!cur.getBlock().isPassable()) {
                        burst(w, cur.clone().subtract(step)); // lands where it was before the wall
                        cancel();
                        return;
                    }
                    for (LivingEntity e : w.getNearbyLivingEntities(cur, 0.8)) {
                        if (!plugin.targeting().isTarget(p, e)) continue;
                        ticket.commit(); // a direct hit: Frenzy is spent, for extra stacks
                        venom.addStacks(p, e, direct, SK);
                        plugin.skills().grantFullCharge(p);
                        burst(w, e.getLocation());
                        cancel();
                        return;
                    }
                    if (travelled >= range) {
                        burst(w, cur);
                        cancel();
                        return;
                    }
                }
                vel.setY(vel.getY() - gravity);
                if (visual.isValid()) visual.teleport(cur);
            }

            private void burst(World w, Location where) {
                Location at = FrostEffects.ground(where).add(0, 0.1, 0);
                w.playSound(at, Sound.ENTITY_SPLASH_POTION_BREAK, 1f, 0.8f);
                w.spawnParticle(Particle.DUST, at.clone().add(0, 0.5, 0), 40, radius * 0.4, 0.4, radius * 0.4, 0, VenomManager.VENOM_DUST);
                plugin.fx().sphereBurst(tier, at.clone().add(0, 0.6, 0), radius * 0.7, VENOM, VENOM_DARK, 5); // effects.enhanced
                plugin.fx().rise(tier, at, radius * 0.8, fieldTicks, Particle.HAPPY_VILLAGER, 3);
                plugin.fx().levelUp(tier, at, Math.min(1.6, radius * 0.4), 16, VENOM, Color.WHITE); // a level-up burst of sparks
                venom.field(p, at, radius, fieldTicks, weeping);
                for (LivingEntity e : w.getNearbyLivingEntities(at, radius, 2.5, radius)) {
                    if (plugin.targeting().isTarget(p, e)) plugin.skills().touch(p, SK, e); // training dummy checkmark
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static ItemDisplay spawnVisual(Location at) {
        return at.getWorld().spawn(at, ItemDisplay.class, disp -> {
            ItemStack vial = new ItemStack(Material.SPLASH_POTION);
            vial.editMeta(PotionMeta.class, m -> m.setColor(Color.fromRGB(127, 160, 42)));
            disp.setItemStack(vial);
            disp.setBillboard(Display.Billboard.CENTER);
            disp.setTeleportDuration(1);
            disp.setPersistent(false); // never saved with the chunk, so a crash cannot leave one behind
            disp.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(0.6f, 0.6f, 0.6f), new AxisAngle4f()));
        });
    }
}
