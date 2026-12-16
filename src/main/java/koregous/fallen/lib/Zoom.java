package koregous.fallen.lib;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Slowness on the caster: it pinches the field of view (the "zoom in" of a wind-up) and holds them still.
 * A negative amplifier means "turned off in config", so both methods do nothing.
 */
public final class Zoom {
    private Zoom() { }

    public static void in(Player p, int ticks, int amplifier) {
        if (amplifier < 0) return;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amplifier, false, false, false));
    }

    /** Ends a zoom, but only if the Slowness has our amplifier (a mob's Slowness is left alone). */
    public static void out(Player p, int amplifier) {
        if (amplifier < 0) return;
        PotionEffect pe = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (pe != null && pe.getAmplifier() == amplifier) p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    /** Removes any Slowness, whatever its amplifier. For wind-ups whose strength changes while they run. */
    public static void clear(Player p) {
        p.removePotionEffect(PotionEffectType.SLOWNESS);
    }
}
