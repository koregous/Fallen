package dev.fallen.core;

import dev.fallen.FallenPlugin;
import dev.fallen.model.Form;
import dev.fallen.model.PlayerData;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Sigils no longer exist. Anyone still carrying one gets Essence back instead of an item that does nothing:
 * the target form's switch price per sigil (the cheapest price for a Sigil of Humanity), credited to that form if
 * the player owns it, otherwise to the first form they own. Only the inventory is checked, once per join.
 * Switch off with {@code switch.refund-legacy-sigils: false}.
 */
public final class LegacySigils {
    private final FallenPlugin plugin;
    private final NamespacedKey key;

    public LegacySigils(FallenPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "sigil"); // the key the old Sigil items carried
    }

    /** Removes old sigils from the player's inventory and refunds them. Returns the Essence refunded. */
    public int refund(Player p) {
        if (!plugin.getConfig().getBoolean("switch.refund-legacy-sigils", true)) return 0;
        PlayerData d = plugin.store().get(p);
        ItemStack[] all = p.getInventory().getContents();
        int total = 0;
        boolean any = false;
        for (int i = 0; i < all.length; i++) {
            ItemStack it = all[i];
            if (it == null || !it.hasItemMeta()) continue;
            String id = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
            if (id == null) continue;
            Form f = Form.byId(id);
            int each = f != null && f.isMonster() ? plugin.switches().cost(f) : cheapest();
            Form credit = f != null && f.isMonster() && plugin.unlocks().owns(d, f) ? f : firstOwned(d);
            if (credit == null) continue;
            int n = each * it.getAmount();
            d.addEssence(credit, n);
            p.getInventory().setItem(i, null);
            total += n;
            any = true;
        }
        if (any) {
            plugin.store().save(p);
            p.saveData();
            plugin.msg().send(p, "legacy-sigil-refund", Msg.n("essence", total));
        }
        return total;
    }

    private int cheapest() {
        List<Integer> costs = plugin.getConfig().getIntegerList("switch.cost-by-tier");
        return costs.isEmpty() ? 5 : Math.max(0, costs.get(0));
    }

    private Form firstOwned(PlayerData d) {
        List<Form> owned = plugin.unlocks().owned(d);
        return owned.isEmpty() ? null : owned.get(0);
    }
}
