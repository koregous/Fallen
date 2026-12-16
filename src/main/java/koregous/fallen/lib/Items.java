package koregous.fallen.lib;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** Item building for menus and the hotbar. */
public final class Items {
    private Items() { }

    /** A lore or name line without Minecraft's default italics. */
    public static Component line(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    public static ItemStack item(Material m, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.displayName(name);
            if (!lore.isEmpty()) meta.lore(lore);
            if (glow) meta.setEnchantmentGlintOverride(true);
        });
        return it;
    }
}
