package koregous.fallen.form.fiend;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * A Fire Charge you can see flying. It is only an ItemDisplay moved by the skill's own code, never a real
 * Fireball: it cannot ignite or break blocks, whatever the world's mob-griefing rules say.
 */
public final class FireChargeVisual {
    private FireChargeVisual() { }

    public static ItemDisplay spawn(Location at, float scale) {
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(Material.FIRE_CHARGE));
            d.setBillboard(Display.Billboard.CENTER);
            d.setTeleportDuration(1);
            d.setPersistent(false); // never saved with the chunk, so a crash cannot leave one behind
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(scale, scale, scale), new AxisAngle4f()));
        });
    }

    public static void move(ItemDisplay d, Location to) {
        if (d != null && d.isValid()) d.teleport(to);
    }

    public static void remove(ItemDisplay d) {
        if (d != null && d.isValid()) d.remove();
    }
}
