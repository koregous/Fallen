package koregous.fallen.model;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;

public enum Form {
    HUMAN("human", "Human", NamedTextColor.GRAY),
    LYCAN("lycan", "Lycan", NamedTextColor.RED),
    FIEND("fiend", "Fiend", NamedTextColor.DARK_PURPLE),
    FROSTLING("frostling", "Frostling", NamedTextColor.AQUA),
    WRAITH("wraith", "Wraith", TextColor.color(0x7F8FA6)),
    DRAUGR("draugr", "Draugr", TextColor.color(0x4F8A8B)),
    HOLLOW("hollow", "Hollow", TextColor.color(0xC9B37E)),
    GHOUL("ghoul", "Ghoul", TextColor.color(0x7FA02A)),
    HARPY("harpy", "Harpy", TextColor.color(0xF2EBB8));

    private final String id;
    private final String display;
    private final TextColor color;

    Form(String id, String display, TextColor color) {
        this.id = id;
        this.display = display;
        this.color = color;
    }

    public String id() { return id; }
    public String display() { return display; }
    public TextColor color() { return color; }
    public Component displayName() { return Component.text(display, color); }
    public boolean isMonster() { return this != HUMAN; }

    /** The icon shared by the Forms screen and the Upgrades tabs. */
    public Material icon() {
        return switch (this) {
            case LYCAN -> Material.BONE;
            case FIEND -> Material.SOUL_LANTERN;
            case FROSTLING -> Material.PACKED_ICE;
            case WRAITH -> Material.PHANTOM_MEMBRANE;
            case DRAUGR -> Material.BONE_BLOCK;
            case HOLLOW -> Material.SKELETON_SKULL;
            case GHOUL -> Material.ROTTEN_FLESH;
            case HARPY -> Material.FEATHER;
            default -> Material.PAPER;
        };
    }

    /** Every transformable form (everything except HUMAN), in menu order. */
    public static Form[] monsters() {
        return new Form[]{LYCAN, FIEND, FROSTLING, WRAITH, DRAUGR, HOLLOW, GHOUL, HARPY};
    }

    /** Extra ids accepted from players and admins, in addition to {@link #id()}. None at the moment. */
    public String[] aliases() {
        return new String[0];
    }

    /** The stored id first, then every alias: one command literal each. */
    public String[] commandIds() {
        String[] a = aliases();
        String[] all = new String[a.length + 1];
        all[0] = id;
        System.arraycopy(a, 0, all, 1, a.length);
        return all;
    }

    public static Form byId(String id) {
        if (id == null) return null;
        for (Form f : values()) {
            for (String name : f.commandIds()) if (name.equalsIgnoreCase(id)) return f;
        }
        return null;
    }
}
