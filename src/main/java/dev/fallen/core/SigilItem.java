package dev.fallen.core;

import dev.fallen.FallenPlugin;
import dev.fallen.model.Form;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * Sigils: the consumable that changes a player's form in permanent mode. One item type for every form; the form id
 * lives in the item's PDC ({@code fallen:sigil}), so renaming or changing {@code sigil.material} never breaks old
 * sigils. "human" is a form id too (the Sigil of Humanity).
 */
public final class SigilItem {
    private final FallenPlugin plugin;
    private final NamespacedKey key;
    private final MiniMessage mm = MiniMessage.miniMessage();

    public SigilItem(FallenPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "sigil");
    }

    /** The material new sigils are made of ({@code sigil.material}); an invalid value falls back to ECHO_SHARD. */
    public Material material() {
        Material m = Material.matchMaterial(plugin.getConfig().getString("sigil.material", "ECHO_SHARD"));
        return m != null && m.isItem() && !m.isAir() ? m : Material.ECHO_SHARD;
    }

    /** Display name, for the item and for chat ("Frostling Sigil", "Sigil of Humanity"). */
    public Component name(Form f) {
        String msgKey = f == Form.HUMAN ? "sigil-name-human" : "sigil-name";
        return plugin.msg().raw(msgKey, Msg.form(f)).decoration(TextDecoration.ITALIC, false);
    }

    private List<Component> lore(Form f) {
        List<Component> out = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("messages.sigil-lore")) {
            out.add(mm.deserialize(line, Msg.form(f)).decoration(TextDecoration.ITALIC, false));
        }
        return out;
    }

    public ItemStack create(Form f, int amount) {
        ItemStack it = new ItemStack(material(), Math.max(1, Math.min(64, amount)));
        it.editMeta(meta -> {
            meta.displayName(name(f));
            meta.lore(lore(f));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, f.id());
        });
        return it;
    }

    /** The form a sigil item is for, or null if this is not a sigil. */
    public Form formOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return id == null ? null : Form.byId(id);
    }

    public int count(Player p, Form f) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (formOf(it) == f) n += it.getAmount();
        }
        return n;
    }

    /** Whether a sigil of {@code f} is available: in the given hand, or anywhere in the inventory when hand is null. */
    public boolean has(Player p, Form f, EquipmentSlot hand) {
        if (hand != null) return formOf(p.getInventory().getItem(hand)) == f;
        return count(p, f) > 0;
    }

    /**
     * Spends one sigil of {@code f}: from the given hand, or from the first stack found when hand is null.
     * Returns false (and spends nothing) if there is none.
     */
    public boolean consume(Player p, Form f, EquipmentSlot hand) {
        PlayerInventory inv = p.getInventory();
        if (hand != null) {
            ItemStack it = inv.getItem(hand);
            if (formOf(it) != f) return false;
            inv.setItem(hand, shrunk(it));
            return true;
        }
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) {
            if (formOf(all[i]) == f) {
                inv.setItem(i, shrunk(all[i]));
                return true;
            }
        }
        return false;
    }

    private static ItemStack shrunk(ItemStack it) {
        if (it.getAmount() <= 1) return null;
        ItemStack c = it.clone();
        c.setAmount(it.getAmount() - 1);
        return c;
    }

    /** Gives sigils to a player; whatever does not fit is dropped at their feet. */
    public void give(Player p, Form f, int amount) {
        int left = Math.max(0, amount);
        while (left > 0) {
            int n = Math.min(64, left);
            for (ItemStack rest : p.getInventory().addItem(create(f, n)).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), rest);
            }
            left -= n;
        }
    }
}
