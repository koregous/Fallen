package koregous.fallen.skill;

import koregous.fallen.lib.Items;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Skill mode (Shift + Space). While on:
 * slots 1-3 = skill panes (green ready, red cooldown, gray locked), slot 4 = signature weapon (forms that have one),
 * slot 5 = magenta Frenzy pane. The player's real items in those slots are saved and put back when the mode ends.
 */
public final class HotbarManager {
    public static final int SKILL_SLOTS = 3;
    public static final int WEAPON_SLOT = 3;
    public static final int FRENZY_SLOT = 4;
    private static final int SAVED = 5;

    private final FallenPlugin plugin;
    private final NamespacedKey itemKey;
    private final NamespacedKey savedKey;

    public HotbarManager(FallenPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "hotbar_item");
        this.savedKey = new NamespacedKey(plugin, "saved_hotbar");
    }

    // ------------------------------------------------------------------ identity

    public boolean isPluginItem(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.STRING);
    }

    private boolean isWeapon(ItemStack item, String id) {
        if (item == null || !item.hasItemMeta()) return false;
        return id.equals(item.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING));
    }

    public boolean isFrostblade(ItemStack item) { return isWeapon(item, "frostblade"); }
    public boolean isClaws(ItemStack item) { return isWeapon(item, "claws"); }
    public boolean isInfernalOrb(ItemStack item) { return isWeapon(item, "infernal_orb"); }
    public boolean isShadowDagger(ItemStack item) { return isWeapon(item, "shadow_dagger"); }
    public boolean isBoneMaul(ItemStack item) { return isWeapon(item, "bone_maul"); }
    public boolean isSoulScythe(ItemStack item) { return isWeapon(item, "soul_scythe"); }
    public boolean isSkyspear(ItemStack item) { return isWeapon(item, "skyspear"); }
    public boolean isVenomFang(ItemStack item) { return isWeapon(item, "venom_fang"); }

    /** Every monster form has a signature weapon on slot 4. */
    public boolean hasSignatureWeapon(Form f) { return f != null && f.isMonster(); }

    /** The skill whose upgrade tier drives the form's signature weapon. */
    public static Skill weaponSkill(Form f) {
        return switch (f) {
            case FROSTLING -> Skill.FROSTBORN;
            case LYCAN -> Skill.FERAL_INSTINCT;
            case FIEND -> Skill.SOUL_SIPHON;
            case WRAITH -> Skill.VEILWALK;
            case DRAUGR -> Skill.GRUDGE;
            case HOLLOW -> Skill.SOULBOUND;
            case GHOUL -> Skill.CONTAGION;
            case HARPY -> Skill.WINDBORN;
            default -> null;
        };
    }

    // ------------------------------------------------------------------ toggle

    public void toggle(Player p, Session s) {
        if (s.skillMode) exit(p, s, true);
        else enter(p, s);
    }

    public void enter(Player p, Session s) {
        if (s.skillMode) return;
        long now = System.currentTimeMillis();
        PlayerData d = plugin.store().get(p);
        ItemStack[] saved = new ItemStack[SAVED];
        for (int i = 0; i < SAVED; i++) {
            ItemStack cur = p.getInventory().getItem(i);
            saved[i] = cur == null ? null : cur.clone();
        }
        s.savedHotbar = saved;
        persistSaved(p, saved);
        s.skillMode = true;
        for (int i = 0; i < SAVED; i++) s.paneSig[i] = null;

        // slot 4 only changes for forms with a signature weapon: otherwise the player's own item stays there
        if (hasSignatureWeapon(s.form)) p.getInventory().setItem(WEAPON_SLOT, signatureWeapon(s.form, d));
        refresh(p, s, now);
        p.getInventory().setHeldItemSlot(WEAPON_SLOT);
        p.sendActionBar(plugin.msg().raw("skillmode-on"));
        p.playSound(p.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 0.5f, 1.6f);
    }

    /** Ends skill mode. restore=false is for death, where the saved items are handed to the death event instead. */
    public void exit(Player p, Session s, boolean restore) {
        if (!s.skillMode && !s.xpModified) return;
        boolean was = s.skillMode;
        s.skillMode = false;
        if (restore) restore(p, s.savedHotbar);
        s.savedHotbar = null;
        clearPersisted(p);
        if (s.xpModified) {
            p.sendExperienceChange(p.getExp(), p.getLevel());
            s.xpModified = false;
        }
        if (was && restore) p.sendActionBar(plugin.msg().raw("skillmode-off"));
    }

    private void restore(Player p, ItemStack[] saved) {
        if (saved == null) return;
        for (int i = 0; i < SAVED; i++) {
            ItemStack cur = p.getInventory().getItem(i);
            // only touch slots that still hold one of our items (or nothing)
            if (cur == null || cur.getType().isAir() || isPluginItem(cur)) p.getInventory().setItem(i, saved[i]);
        }
    }

    /** Items for the death event: the player's real items (not ours). Clears skill mode without touching the inventory. */
    public List<ItemStack> takeForDeath(Player p, Session s) {
        List<ItemStack> out = new ArrayList<>();
        if (s.savedHotbar != null) for (ItemStack it : s.savedHotbar) if (it != null && !it.getType().isAir()) out.add(it);
        s.savedHotbar = null;
        s.skillMode = false;
        clearPersisted(p);
        return out;
    }

    /**
     * Death with keepInventory on: the inventory (our panes included) carries through death, and respawn scrubs the panes,
     * so the player's real items must go back into the slots they came from now. A slot that holds something else by now
     * is left alone and its saved item goes to the inventory or, if it is full, to the ground: it is never discarded.
     */
    public void restoreOnKeptDeath(Player p, Session s) {
        ItemStack[] saved = s.savedHotbar;
        s.savedHotbar = null;
        s.skillMode = false;
        clearPersisted(p);
        if (saved == null) return;
        for (int i = 0; i < SAVED; i++) {
            ItemStack it = saved[i];
            boolean real = it != null && !it.getType().isAir();
            ItemStack cur = p.getInventory().getItem(i);
            if (cur == null || cur.getType().isAir() || isPluginItem(cur)) {
                p.getInventory().setItem(i, real ? it : null);
            } else if (real) {
                for (ItemStack rest : p.getInventory().addItem(it).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), rest);
                }
            }
        }
    }

    // ------------------------------------------------------------------ crash recovery

    private void persistSaved(Player p, ItemStack[] saved) {
        try {
            ItemStack[] copy = new ItemStack[SAVED];
            for (int i = 0; i < SAVED; i++) copy[i] = saved[i] == null ? new ItemStack(Material.AIR) : saved[i];
            p.getPersistentDataContainer().set(savedKey, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(copy));
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not persist saved hotbar for " + p.getName() + ": " + t);
        }
    }

    private void clearPersisted(Player p) {
        p.getPersistentDataContainer().remove(savedKey);
    }

    /** On join: if the server went down in skill mode, our items are still in the hotbar. Put the real ones back. */
    public void recover(Player p) {
        byte[] bytes = p.getPersistentDataContainer().get(savedKey, PersistentDataType.BYTE_ARRAY);
        ItemStack[] saved = null;
        if (bytes != null) {
            try { saved = ItemStack.deserializeItemsFromBytes(bytes); }
            catch (Throwable t) { plugin.getLogger().warning("Saved hotbar of " + p.getName() + " is unreadable: " + t); }
        }
        if (saved != null) {
            for (int i = 0; i < Math.min(SAVED, saved.length); i++) {
                ItemStack cur = p.getInventory().getItem(i);
                if (isPluginItem(cur)) {
                    ItemStack it = saved[i];
                    p.getInventory().setItem(i, it == null || it.getType().isAir() ? null : it);
                }
            }
        }
        clearPersisted(p);
        scrub(p);
    }

    /** Removes any of our items left anywhere in the inventory. */
    public void scrub(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            if (isPluginItem(p.getInventory().getItem(i))) p.getInventory().setItem(i, null);
        }
    }

    // ------------------------------------------------------------------ panes

    /** Called every few ticks while skill mode is on. Only re-sends a pane when what it shows changed. */
    public void refresh(Player p, Session s, long now) {
        if (!s.skillMode) return;
        PlayerData d = plugin.store().get(p);
        SkillManager sm = plugin.skills();
        for (int i = 0; i < SKILL_SLOTS; i++) {
            Skill sk = Skill.active(s.form, i + 1);
            SkillManager.SlotStatus st = sm.slotStatus(p, s, d, sk, now);
            String sig = st.signature() + "|" + (sk == null ? "-" : d.tier(sk));
            if (sig.equals(s.paneSig[i])) continue;
            s.paneSig[i] = sig;
            p.getInventory().setItem(i, skillPane(i + 1, sk, st, d));
        }
        // weapon slot: rebuild only when the upgrade tier changed (damage and on-hit effect depend on it)
        if (hasSignatureWeapon(s.form)) {
            int tier = d.tier(weaponSkill(s.form));
            String sig = "w" + tier;
            if (!sig.equals(s.paneSig[WEAPON_SLOT])) {
                s.paneSig[WEAPON_SLOT] = sig;
                ItemStack cur = p.getInventory().getItem(WEAPON_SLOT);
                if (cur == null || isPluginItem(cur)) p.getInventory().setItem(WEAPON_SLOT, signatureWeapon(s.form, d));
            }
        }
        int fz = sm.frenzy(p);
        int max = sm.frenzyMax();
        String fsig = "f" + fz + "/" + max;
        if (!fsig.equals(s.paneSig[FRENZY_SLOT])) {
            s.paneSig[FRENZY_SLOT] = fsig;
            p.getInventory().setItem(FRENZY_SLOT, frenzyPane(fz, max, s.form));
        }
    }

    private ItemStack skillPane(int slot, Skill sk, SkillManager.SlotStatus st, PlayerData d) {
        Material mat = switch (st.state()) {
            case READY -> Material.LIME_STAINED_GLASS_PANE;
            case COOLDOWN -> Material.RED_STAINED_GLASS_PANE;
            case LOCKED -> Material.GRAY_STAINED_GLASS_PANE;
        };
        NamedTextColor color = switch (st.state()) {
            case READY -> NamedTextColor.GREEN;
            case COOLDOWN -> NamedTextColor.RED;
            case LOCKED -> NamedTextColor.DARK_GRAY;
        };
        String name = sk == null ? "Empty slot" : sk.display();
        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Press " + slot + " to cast", NamedTextColor.GRAY));
        if (sk != null) lore.add(Items.line(st.note(), color));
        if (sk != null) lore.add(Items.line("Tier " + d.tier(sk) + " / 3", NamedTextColor.YELLOW));
        int amount = st.state() == SkillManager.State.COOLDOWN ? (int) Math.max(1, Math.min(64, Math.ceil(st.remaining()))) : 1;
        return make(mat, Items.line(name, color), lore, amount, "skill_" + slot, st.state() == SkillManager.State.READY && st.ultimate());
    }

    private ItemStack frenzyPane(int fz, int max, Form form) {
        boolean primed = fz >= max;
        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Fully charged hits build Frenzy.", NamedTextColor.GRAY));
        lore.add(Items.line("Skills spend it when they land.", NamedTextColor.GRAY));
        if (primed) lore.add(Items.line("Full: ultimates are ready", NamedTextColor.GOLD));
        return make(Material.MAGENTA_STAINED_GLASS_PANE,
                Items.line("Frenzy " + fz + " / " + max, primed ? NamedTextColor.GOLD : NamedTextColor.LIGHT_PURPLE),
                lore, Math.max(1, Math.min(64, fz)), "frenzy", primed);
    }

    // ------------------------------------------------------------------ signature weapon

    public ItemStack signatureWeapon(Form f, PlayerData d) {
        return switch (f) {
            case LYCAN -> claws(d);
            case FIEND -> infernalOrb(d);
            case WRAITH -> shadowDagger(d);
            case DRAUGR -> boneMaul(d);
            case HOLLOW -> soulScythe(d);
            case GHOUL -> venomFang(d);
            case HARPY -> skyspear(d);
            default -> frostblade(d);
        };
    }

    private static Component flavor(String text) {
        return Component.text(text, NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, true);
    }

    private void meleeStats(ItemStack it, String idPrefix, double dmg, double speed) {
        it.editMeta(meta -> {
            meta.setUnbreakable(true);
            // player base damage is 1 and base attack speed is 4: the modifiers bring the totals to the configured values
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                    new NamespacedKey(plugin, idPrefix + "_damage"), dmg - 1.0,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                    new NamespacedKey(plugin, idPrefix + "_speed"), speed - 4.0,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        });
    }

    private ItemStack frostblade(PlayerData d) {
        int tier = d.tier(Skill.FROSTBORN);
        var t = plugin.tuning();
        double dmg = t.val(Skill.FROSTBORN, "weapon-damage", tier);
        double speed = t.flat(Skill.FROSTBORN, "weapon-attack-speed", 1.6);
        int amp = (int) t.val(Skill.FROSTBORN, "weapon-slow-amplifier", tier);
        double secs = t.val(Skill.FROSTBORN, "weapon-slow-seconds", tier);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.DARK_AQUA));
        lore.add(flavor("Forged from a winter that never ended."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%.0f damage, %.1f attack speed", dmg, speed), NamedTextColor.GRAY));
        if (amp >= 0) lore.add(Items.line("Hits apply Slowness " + (amp + 1) + " for " + String.format(Locale.ROOT, "%.0f", secs) + "s", NamedTextColor.AQUA));
        else lore.add(Items.line("Upgrade Frostborn to chill what you hit", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Frostborn)", NamedTextColor.YELLOW));

        ItemStack it = make(Material.DIAMOND_SWORD, Items.line("Frostblade", NamedTextColor.AQUA), lore, 1, "frostblade", true);
        meleeStats(it, "frostblade", dmg, speed);
        return it;
    }

    private ItemStack claws(PlayerData d) {
        int tier = d.tier(Skill.FERAL_INSTINCT);
        var t = plugin.tuning();
        double dmg = t.val(Skill.FERAL_INSTINCT, "weapon-damage", tier);
        double speed = t.flat(Skill.FERAL_INSTINCT, "weapon-attack-speed", 1.2);
        double bleedSecs = t.val(Skill.FERAL_INSTINCT, "weapon-bleed-seconds", tier);
        double perPulse = t.flat(Skill.FERAL_INSTINCT, "weapon-bleed-damage", 0.25);
        double every = t.flat(Skill.FERAL_INSTINCT, "weapon-bleed-interval-seconds", 1.0);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.DARK_RED));
        lore.add(flavor("Worn down by every moon it has hunted under."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%.0f damage, %.1f attack speed", dmg, speed), NamedTextColor.GRAY));
        lore.add(Items.line(String.format(Locale.ROOT, "Full-charge hits make the target bleed: %s damage every %s s for %s s",
                trim(perPulse), trim(every), trim(bleedSecs)), NamedTextColor.RED));
        lore.add(Items.line("Bleed ignores armor. A new hit refreshes it.", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Price: Slowness I while you are on fire", NamedTextColor.GOLD));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Feral Instinct)", NamedTextColor.YELLOW));

        ItemStack it = make(Material.SHEARS, Items.line("Claws", NamedTextColor.DARK_RED), lore, 1, "claws", true);
        meleeStats(it, "claws", dmg, speed);
        return it;
    }

    private ItemStack shadowDagger(PlayerData d) {
        int tier = d.tier(Skill.VEILWALK);
        var t = plugin.tuning();
        double dmg = t.val(Skill.VEILWALK, "weapon-damage", tier);
        double speed = t.flat(Skill.VEILWALK, "weapon-attack-speed", 2.4);
        double bonus = t.val(Skill.VEILWALK, "backstab-bonus", tier);
        int light = (int) t.val(Skill.VEILWALK, "light-threshold", tier);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.GRAY));
        lore.add(flavor("It only cuts what is not looking."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%s damage, %.1f attack speed", trim(dmg), speed), NamedTextColor.GRAY));
        lore.add(Items.line(String.format(Locale.ROOT, "Hits from behind are backstabs: +%.0f%% damage", bonus * 100), NamedTextColor.DARK_AQUA));
        lore.add(Items.line("Backstabs build Frenzy and shorten cooldowns.", NamedTextColor.LIGHT_PURPLE));
        lore.add(Items.line("Hits from the front build neither.", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Price: Slowness in light level " + light + " or higher", NamedTextColor.GOLD));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Veilwalk)", NamedTextColor.YELLOW));

        ItemStack it = make(Material.IRON_SWORD, Items.line("Shadow Dagger", NamedTextColor.GRAY), lore, 1, "shadow_dagger", true);
        meleeStats(it, "shadow_dagger", dmg, speed);
        return it;
    }

    private ItemStack boneMaul(PlayerData d) {
        int tier = d.tier(Skill.GRUDGE);
        var t = plugin.tuning();
        double dmg = t.val(Skill.GRUDGE, "weapon-damage", tier);
        double speed = t.flat(Skill.GRUDGE, "weapon-attack-speed", 0.8);
        double frac = t.flat(Skill.GRUDGE, "maul-spend-fraction", 0.25);
        double heal = t.val(Skill.GRUDGE, "maul-heal-per-grudge", tier);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.DARK_AQUA));
        lore.add(flavor("Every grudge has a weight. This is how you carry it."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%s damage, %.1f attack speed, heavy knockback", trim(dmg), speed), NamedTextColor.GRAY));
        lore.add(Items.line(String.format(Locale.ROOT, "Full-charge hits spend %.0f%% of your Grudge as bonus damage", frac * 100), NamedTextColor.AQUA));
        if (heal > 0) lore.add(Items.line("Spent Grudge also heals you", NamedTextColor.GREEN));
        lore.add(Items.line("Slow and plain without any Grudge to spend.", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Price: natural regeneration is halved", NamedTextColor.GOLD));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Grudge)", NamedTextColor.YELLOW));

        ItemStack it = make(Material.STONE_AXE, Items.line("Bone Maul", NamedTextColor.DARK_AQUA), lore, 1, "bone_maul", true);
        meleeStats(it, "bone_maul", dmg, speed);
        return it;
    }

    private ItemStack soulScythe(PlayerData d) {
        int tier = d.tier(Skill.SOULBOUND);
        var t = plugin.tuning();
        double dmg = t.val(Skill.SOULBOUND, "weapon-damage", tier);
        double speed = t.flat(Skill.SOULBOUND, "weapon-attack-speed", 1.4);
        double reach = t.flat(Skill.SOULBOUND, "weapon-reach-bonus", 1.0);
        int cap = (int) t.val(Skill.SOULBOUND, "thrall-cap", tier);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.GOLD));
        lore.add(flavor("It does not cut flesh. It cuts what holds the soul in."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%s damage, %.1f attack speed, +%s reach", trim(dmg), speed, trim(reach)), NamedTextColor.GRAY));
        lore.add(Items.line("Every hit sends your Thralls after its target", NamedTextColor.YELLOW));
        lore.add(Items.line("Kills raise Thralls, up to " + cap + " at once", NamedTextColor.WHITE));
        lore.add(Items.line("Price: 3 hearts less health, and enemies turn on your Thralls", NamedTextColor.GOLD));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Soulbound)", NamedTextColor.YELLOW));

        ItemStack it = make(Material.NETHERITE_HOE, Items.line("Soul Scythe", NamedTextColor.GOLD), lore, 1, "soul_scythe", true);
        meleeStats(it, "soul_scythe", dmg, speed);
        if (reach > 0) {
            it.editMeta(meta -> meta.addAttributeModifier(Attribute.ENTITY_INTERACTION_RANGE, new AttributeModifier(
                    new NamespacedKey(plugin, "soul_scythe_reach"), reach,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND)));
        }
        return it;
    }

    private ItemStack venomFang(PlayerData d) {
        int tier = d.tier(Skill.CONTAGION);
        var t = plugin.tuning();
        double dmg = t.val(Skill.CONTAGION, "weapon-damage", tier);
        double speed = t.flat(Skill.CONTAGION, "weapon-attack-speed", 1.4);
        int stacks = (int) t.val(Skill.CONTAGION, "fang-stacks", tier);
        double venomSecs = t.val(Skill.CONTAGION, "venom-seconds", tier);
        int cap = (int) t.val(Skill.CONTAGION, "stack-cap", tier);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.DARK_GREEN));
        lore.add(flavor("A little rot goes a long way. Give it time."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%s damage, %.1f attack speed", trim(dmg), speed), NamedTextColor.GRAY));
        lore.add(Items.line("Full-charge hits add " + stacks + " Venom stack" + (stacks == 1 ? "" : "s") + " (cap " + cap + ", lasts "
                + trim(venomSecs) + " s)", NamedTextColor.GREEN));
        lore.add(Items.line("Venom ticks faster and hits harder the longer it stays on.", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Weak at the start of a fight. Do not expect a burst.", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Price: you cannot drink potions or milk, or eat anything but rotten food", NamedTextColor.GOLD));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Contagion)", NamedTextColor.YELLOW));

        ItemStack it = make(Material.GOLDEN_SWORD, Items.line("Venom Fang", NamedTextColor.GREEN), lore, 1, "venom_fang", true);
        meleeStats(it, "venom_fang", dmg, speed);
        return it;
    }

    private ItemStack skyspear(PlayerData d) {
        int tier = d.tier(Skill.WINDBORN);
        var t = plugin.tuning();
        double dmg = t.val(Skill.WINDBORN, "weapon-damage", tier);
        double speed = t.flat(Skill.WINDBORN, "weapon-attack-speed", 1.1);
        double reach = t.flat(Skill.WINDBORN, "weapon-reach-bonus", 1.0);

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.YELLOW));
        lore.add(flavor("It was never meant to leave the hand. Only the ground."));
        lore.add(Component.empty());
        lore.add(Items.line(String.format(Locale.ROOT, "%s damage, %.1f attack speed, long reach", trim(dmg), speed), NamedTextColor.GRAY));
        lore.add(Items.line("Hold right click and fall onto a foe: Dive Strike", NamedTextColor.WHITE));
        lore.add(Items.line("Cannot be thrown", NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Price: 2 hearts less health, weak under roofs", NamedTextColor.GOLD));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Windborn)", NamedTextColor.YELLOW));

        Material spear = Material.matchMaterial("IRON_SPEAR"); // null before 1.21.11
        ItemStack it = make(spear != null ? spear : Material.TRIDENT, Items.line("Skyspear", NamedTextColor.YELLOW), lore, 1, "skyspear", true);
        meleeStats(it, "skyspear", dmg, speed);
        if (spear == null) { // a real spear has its own, longer range
            it.editMeta(meta -> meta.addAttributeModifier(Attribute.ENTITY_INTERACTION_RANGE, new AttributeModifier(
                    new NamespacedKey(plugin, "skyspear_reach"), reach,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND)));
        }
        return it;
    }

    private ItemStack infernalOrb(PlayerData d) {
        int tier = d.tier(Skill.SOUL_SIPHON);
        var t = plugin.tuning();
        double dmg = t.val(Skill.SOUL_SIPHON, "orb-damage", tier);
        double cd = t.flat(Skill.SOUL_SIPHON, "orb-cooldown", 1.7);
        double burn = t.val(Skill.SOUL_SIPHON, "orb-ignite-ticks", tier) / 20.0;

        List<Component> lore = new ArrayList<>();
        lore.add(Items.line("Signature weapon", NamedTextColor.DARK_PURPLE));
        lore.add(flavor("A coal from the pit, still hungry."));
        lore.add(Component.empty());
        lore.add(Items.line("Right click: shoot a bolt of fire", NamedTextColor.GOLD));
        lore.add(Items.line(String.format(Locale.ROOT, "%s damage, sets the target ablaze for %s s", trim(dmg), trim(burn)), NamedTextColor.GRAY));
        lore.add(Items.line("Each bolt that lands builds Frenzy", NamedTextColor.LIGHT_PURPLE));
        lore.add(Items.line(String.format(Locale.ROOT, "Cooldown %s s. Never breaks or burns blocks.", trim(cd)), NamedTextColor.DARK_GRAY));
        lore.add(Items.line("Tier " + tier + " / 3 (upgrade Soul Siphon)", NamedTextColor.YELLOW));

        return make(Material.FIRE_CHARGE, Items.line("Infernal Orb", NamedTextColor.GOLD), lore, 1, "infernal_orb", true);
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    // ------------------------------------------------------------------ helpers

    private ItemStack make(Material m, Component name, List<Component> lore, int amount, String id, boolean glow) {
        ItemStack it = new ItemStack(m, Math.max(1, amount));
        it.editMeta(meta -> {
            meta.displayName(name);
            meta.lore(lore);
            if (glow) meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        });
        return it;
    }
}
