package koregous.fallen.model;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/** Tier texts are ordered: tier1, tier2 (A), tier2 B (null for passives), tier3. */
public enum Skill {
    FERAL_INSTINCT(Form.LYCAN, false, Material.BONE, "Feral Instinct",
            "Speed and night vision. Claws add damage on top of your weapon. Signature weapon: Claws (slot 4), their hits make enemies bleed. Full-charge hits on a bleeding enemy heal you, more the lower your health; healing past full health becomes a temporary shield. Price: Slowness I while you are on fire.",
            "More speed. Bleed lasts longer", "Faster still. Claws hit harder (+2 damage)", null, "Peak speed and claw damage. The longest bleed"),
    SAVAGE_LEAP(Form.LYCAN, true, Material.RABBIT_FOOT, "Savage Leap",
            "Crouch (slowed, a crack spreads on the ground), then leap at the first enemy you hit. Only a landed leap counts: it slams the main target (damage and knockdown) and knocks down everyone close to it. Spends Frenzy for extra damage.",
            "Shorter crouch and cooldown. Landing grants 2 Frenzy and a burst of Speed", "Rend: struck enemies bleed harder", "Quake: a wider slam that hits harder",
            "Hunt: a landed leap chains to up to 2 more enemies with no crouch, each a mini-slam (60% damage, +1 Frenzy each)"),
    HUNTERS_HOWL(Form.LYCAN, true, Material.GOAT_HORN, "Hunter's Howl",
            "Buffs nearby allies, pulls weak mobs onto you and makes nearby hostile mobs glow through walls. Spends all Frenzy to heal you, more the lower your health, and heals allies in range for a share. Inside your Hunting Ground it also deals sonic damage that scales with the Frenzy spent.",
            "Cows every hostile in range (Slowness and Weakness). Larger radius", "Allies gain Speed", "Allies gain Strength", "Reveals enemies in a much wider radius and marks them: you deal extra damage to them for a few seconds"),
    HUNTING_GROUND(Form.LYCAN, true, Material.REDSTONE, "Hunting Ground",
            "Ultimate. Needs full Frenzy. Claim the ground where you stand. Inside it you are faster, heal from your hits, hit harder and gain Frenzy twice as fast, your Savage Leap and Hunter's Howl are stronger and every third full-charge hit Rends the target's bleed. Enemies inside glow, bleed harder and heal less; allies move faster. Step outside and your buffs fade after a moment. Kills extend it.",
            "Longer duration. Entering gives 1 extra Frenzy", "Bloodlust: lifesteal rises to 20%", "Pack Hunt: allies gain Strength, and each kill takes 1s off Savage Leap and Hunter's Howl", "Wider field. Kills restore Frenzy"),
    SOUL_SIPHON(Form.FIEND, false, Material.SOUL_LANTERN, "Soul Siphon",
            "Kills restore health. Immune to fire. Low maximum health. Signature weapon: Infernal Orb (slot 4), right click shoots a bolt of fire.",
            "More healing, sturdier body. Orb fire burns longer", "More healing, sturdier body. Orb bolts hit harder (+2 damage)", null, "Peak healing and health. Orb fire burns longest"),
    HEXBOLT(Form.FIEND, true, Material.FIRE_CHARGE, "Hexfire",
            "Charge three Fire Charges (they never break blocks) while slowed, then fire them in a volley that damages and marks enemies to take extra damage. Heavy damage while charging breaks it. Spends Frenzy for extra damage. Killing a marked enemy refunds it.",
            "The bolts set the target ablaze and slow it. Faster bolts, shorter charge and cooldown", "Bolts pierce through enemies", "The volley chains to nearby enemies", "Mark spreads when the target dies"),
    HELLCIRCLE(Form.FIEND, true, Material.MAGMA_BLOCK, "Hellcircle",
            "Ground circle that burns and slows enemies inside. Spends Frenzy for hotter pulses.",
            "The circle erupts on cast, hurling enemies into the air. Larger circle", "Lingers longer", "Summons an imp",
            "Pulls enemies to the center. Ember Step: recast within 4s to teleport into the circle"),
    CATACLYSM(Form.FIEND, true, Material.NETHER_STAR, "Cataclysm",
            "Ultimate. Needs full Frenzy. Channel, then bring the sky down on a target area. Marked enemies take extra damage and detonate. Taking a hit while channeling can break it.",
            "Shorter channel and cooldown", "Larger blast radius", "More damage and the burning ground lasts twice as long", "Kills refund 25% of the cooldown. Survivors are marked"),

    // ---- Frostling (entries restored: other classes already reference them)
    FROSTBORN(Form.FROSTLING, false, Material.BLUE_ICE, "Frostborn",
            "While it snows on you (or inside your own Winter Storm): immune to every negative effect. Fire burns you harder. Skater: faster on snow and ice, and sprinting leaves a frost trail that slows and chills enemies. Signature weapon: Frostblade (slot 4), full-charge hits build Chill.",
            "Frostblade hits apply Slowness I. Faster on snow and ice", "Frostblade hits harder (+2 damage)", null, "Slowness II, and it lasts longer. Even faster on snow and ice"),
    ICEDUST(Form.FROSTLING, true, Material.SNOWBALL, "Icedust",
            "Plant your feet and exhale a wide cone of frost dust: it hits hard, slows, pushes back and chills what it touches, and deals 50% more to enemies that are already slowed. Spends Frenzy for extra damage.",
            "Two Chill stacks per burst. Shorter cooldown", "Longer reach: the cone goes 50% farther", "Hoarfrost: enemies that are already chilled gain an extra stack", "Skate: you slide forward while you cast instead of planting"),
    COLD_SNAP(Form.FROSTLING, true, Material.POWDER_SNOW_BUCKET, "Cold Snap",
            "Gather the cold for a moment (you are slowed, and enemies in the ring are slowed harder as it closes in), then pulse frost around you. Frozen enemies shatter for big burst damage; everything else is chilled and slowed. Damage while gathering can fizzle it. In snow the ring is larger.",
            "Larger radius. Shorter cooldown", "Bigger shatter damage", "Creeping Frost: a shatter spreads 2 Chill stacks to enemies near it", "Each shattered enemy refunds cooldown"),
    WINTER_STORM(Form.FROSTLING, true, Material.SNOW_BLOCK, "Winter Storm",
            "Ultimate. Needs full Frenzy. A storm follows you, slows and chills every enemy inside, and keeps you clean of negative effects. Counts as snow for Frostborn.",
            "Longer storm, larger radius", "Enemies inside take damage every second", "Slowness II inside the storm", "Longest storm, shortest cooldown"),

    // ---- Wraith
    VEILWALK(Form.WRAITH, false, Material.PHANTOM_MEMBRANE, "Veilwalk",
            "Mobs notice you from a shorter range. Signature weapon: Shadow Dagger (slot 4), hits from behind are backstabs. Price: Slowness while standing in bright light.",
            "Mobs notice you from even less far. Backstabs hit harder", "Faster still. The dagger hits harder (+1 damage)", null, "Peak stealth and backstab damage. Only very bright light slows you"),
    SHADOWSTEP(Form.WRAITH, true, Material.ENDER_PEARL, "Shadowstep",
            "Blink about 8 blocks, behind the target if you aim at one. Your next hit within 3 seconds is a guaranteed backstab.",
            "Longer blink and a Speed burst on arrival. Shorter cooldown", "The guaranteed backstab window lasts longer", "Enemies where you vanished lose track of you and are slowed",
            "Second charge. Kills made after a Shadowstep refund it"),
    HOLLOW_CLOAK(Form.WRAITH, true, Material.GLASS, "Hollow Cloak",
            "Turn invisible and make mobs lose track of you. Attacking breaks it, and that first hit is a guaranteed backstab. Taking damage breaks it too.",
            "Longer cloak. Shorter cooldown", "Cloaked movement speed bonus", "Breaking the cloak with a hit stuns the target briefly", "Longest cloak. Taking damage no longer breaks it"),
    ECLIPSE(Form.WRAITH, true, Material.BLACK_DYE, "Eclipse",
            "Ultimate. Needs full Frenzy. A zone of darkness blinds enemies, then you blink between several of them, hitting each one.",
            "Larger zone and a shorter cooldown", "Each hit also makes the target bleed", "Larger darkness zone and longer blindness", "Up to 6 targets. Each kill during Eclipse restores Frenzy"),

    // ---- Draugr (tank / retaliation)
    GRUDGE(Form.DRAUGR, false, Material.CRYING_OBSIDIAN, "Grudge",
            "Damage you take is banked as Grudge. Signature weapon: Bone Maul (slot 4), a full-charge hit spends a quarter of your Grudge as bonus damage. With 8+ Grudge the hit also slams the ground around the target (heavy slam at 16+). Kills heal you. Price: natural regeneration is halved.",
            "Grudge fades more slowly", "The Bone Maul hits harder (+2 damage)", null, "Spent Grudge also heals you. Peak Grudge patience"),
    BONEWALL(Form.DRAUGR, true, Material.BONE_BLOCK, "Bonewall",
            "Raise a ward of bone in front of you. It blocks projectiles, repels enemies and softens blows from the front. Half the damage it absorbs becomes Grudge.",
            "Lasts longer. Shorter cooldown", "Wider wall that throws enemies back harder", "The wall bursts into shards when it expires", "Longest wall. Blocked hits build more Grudge"),
    GRAVE_SLAM(Form.DRAUGR, true, Material.MACE, "Grave Slam",
            "Brace and slam. Cast to start charging (slowed, 30% less damage taken), press again to release early. Three charge stages: the longer you hold, the bigger and harder the slam. Hits you take while bracing feed it. Spends up to half your Grudge. Hitting three or more builds Frenzy.",
            "Charges faster and hits harder. Shorter cooldown", "Larger radius", "Leaves a patch of grave soil that slows enemies", "A second, smaller aftershock follows the slam"),
    RECKONING(Form.DRAUGR, true, Material.WITHER_SKELETON_SKULL, "Reckoning",
            "Ultimate. Needs full Frenzy. Take far less damage while every blow you take is banked as Grudge, then release all of it in a shockwave.",
            "Longer window and shorter cooldown", "Dread: the shockwave deals 50% more damage", "Grave Quake: wider shockwave that slows everything it hits", "Kills during the window extend it"),

    // ---- Hollow (summoner)
    SOULBOUND(Form.HOLLOW, false, Material.SOUL_CAMPFIRE, "Soulbound",
            "Every hostile you kill raises a Thrall to fight for you (up to 3). Signature weapon: Soul Scythe (slot 4), a hit tells your Thralls to focus its target. Price: 3 hearts less maximum health, and enemies near your Thralls turn on them.",
            "Thralls last longer", "The Soul Scythe hits harder (+2 damage)", null, "Up to 4 Thralls at once. Less health lost"),
    BONE_SPEAR(Form.HOLLOW, true, Material.SPECTRAL_ARROW, "Bone Spear",
            "Hurl a piercing spear that damages and marks every enemy in its line. Thralls go for marked enemies first. Spends Frenzy for extra damage.",
            "Longer reach and a shorter cooldown", "The spear passes through walls", "A marked enemy that dies raises a free Thrall", "Marks last longer and the spear hits harder"),
    SOUL_HARVEST(Form.HOLLOW, true, Material.WITHER_ROSE, "Soul Harvest",
            "Consume your nearest Thrall: you heal and it explodes, hurting nearby enemies. Spends Frenzy for extra damage.",
            "More healing and a shorter cooldown", "Consume every Thrall at once", "The blast leaves a weakened Thrall behind", "Larger blast and the heal is doubled"),
    LEGION(Form.HOLLOW, true, Material.SKELETON_SKULL, "Legion",
            "Ultimate. Needs full Frenzy. Summon a horde of empowered Thralls that ignores your Thrall limit. Spends all Frenzy and each stack adds time.",
            "Longer horde and shorter cooldown", "Two more Thralls", "Thralls burst when their time runs out", "A Thrall that falls during Legion returns once"),

    // ---- Ghoul (poison: no burst, all patience)
    CONTAGION(Form.GHOUL, false, Material.SPIDER_EYE, "Contagion",
            "Venom stacks that tick faster and hit harder the longer a target stays sick. Immune to Poison, Wither and Hunger. Enemies that die badly poisoned leave Rot Fields, and poisoned enemies feed you. Signature weapon: Venom Fang (slot 4), a full-charge hit adds a Venom stack. Price: tainted blood, you cannot drink potions or milk or eat anything but rotten food.",
            "Venom lasts longer (8 s)", "The Venom Fang hits harder (+2 damage)", null,
            "Stack cap 12, Rot Fields last longer and a full-charge Fang hit adds 2 stacks"),
    TOXIC_VIAL(Form.GHOUL, true, Material.SPLASH_POTION, "Toxic Vial",
            "Throw a vial that arcs through the air. A direct hit adds Venom stacks and it bursts into a poison field that adds a stack every second to enemies inside. Spends Frenzy for extra stacks on the direct hit.",
            "Larger field and a shorter cooldown", "Lingering: the field lasts longer", "Weeping: enemies in the field are weakened", "A second charge"),
    PESTILENCE(Form.GHOUL, true, Material.FERMENTED_SPIDER_EYE, "Pestilence",
            "Aim at a poisoned enemy (or the nearest one): half its Venom stacks are copied to every enemy around it, with the Venom clocks synced. Refused with no cost if nothing is poisoned. Spends Frenzy for extra stacks.",
            "Larger radius and a shorter cooldown", "Epidemic: every stack is copied", "Carrier: enemies infected this way leave a Rot Field when they die",
            "Infected enemies keep passing a stack to their neighbors for a while"),
    BLIGHT(Form.GHOUL, true, Material.POISONOUS_POTATO, "Blight",
            "Ultimate. Needs full Frenzy. A zone follows you: enemies inside gain a Venom stack every half second, their Venom pulses twice as fast and Virulence builds twice as fast. It speeds up the poison, it adds no burst.",
            "Longer zone and a shorter cooldown", "Plague: the stack cap is 20 inside the zone", "Miasma: enemies inside are slowed",
            "Kills inside heal you and leave a Rot Field. Shorter cooldown"),

    // ---- Harpy (aerial diver)
    WINDBORN(Form.HARPY, false, Material.FEATHER, "Windborn",
            "Lift: press jump again in the air to double jump. While lifted, full-charge hits deal more damage the higher you are above the target, and you take no fall damage. Lifts refill only on the ground, and being hit while airborne locks them briefly. Signature weapon: Skyspear (slot 4), a full-charge hit while falling on it is a Dive Strike. Price: 2 hearts less health, slowed under a roof and unable to lift there.",
            "Lifts refill faster. More damage per block of height", "The Skyspear hits harder (+2 damage)", null,
            "3 Lifts, a higher Altitude cap and a shorter lock after being hit"),
    UPDRAFT(Form.HARPY, true, Material.WIND_CHARGE, "Updraft",
            "Launch high into the air, carrying nearby allies a little way with you. Spends Frenzy for extra height. Refused under a roof.",
            "Higher launch and shorter cooldown", "Thermal: leaves a rising column of air (sneak to stay out of it)", "Gale Force: enemies around you are thrown away and slowed",
            "Second charge. A Dive Strike gives a charge back"),
    GALE(Form.HARPY, true, Material.BREEZE_ROD, "Gale",
            "A cone of wind that throws enemies into the air, holds them there and drops them. The further they fall the more it hurts, through armor. Bosses and fliers are only struck by the gust.",
            "Wider cone and shorter cooldown", "Cyclone: lifted enemies are drawn together", "Downdraft: double fall damage and a stagger on landing",
            "Second charge"),
    SKYFALL(Form.HARPY, true, Material.TRIDENT, "Skyfall",
            "Ultimate. Needs full Frenzy. Rise far above the battlefield, mark a circle where you aim, then dive into it. Height and Frenzy raise the damage. Too much damage while hovering breaks it.",
            "Shorter cooldown", "Wide Impact: larger radius", "Cloudbreak: survivors are lifted as by Gale",
            "Kills refund part of the cooldown. Longer hover");

    private final Form form;
    private final boolean active;
    private final Material icon;
    private final String display;
    private final String description;
    private final String[] tiers;

    Skill(Form form, boolean active, Material icon, String display, String description,
          String t1, String t2a, String t2b, String t3) {
        this.form = form;
        this.active = active;
        this.icon = icon;
        this.display = display;
        this.description = description;
        this.tiers = new String[]{t1, t2a, t2b, t3};
    }

    public String id() { return name().toLowerCase(); }
    public Form form() { return form; }
    public boolean isActive() { return active; }
    public boolean isPassive() { return !active; }
    public Material icon() { return icon; }
    public String display() { return display; }
    public String description() { return description; }

    /** tier 1..3, choice 0/1/2 (1=A, 2=B). */
    public String tierText(int tier, int choice) {
        if (tier == 1) return tiers[0];
        if (tier == 3) return tiers[3];
        return choice == 2 ? tiers[2] : tiers[1];
    }

    public static List<Skill> forForm(Form f) {
        List<Skill> out = new ArrayList<>();
        for (Skill s : values()) if (s.form == f) out.add(s);
        return out;
    }

    public static Skill passive(Form f) {
        for (Skill s : values()) if (s.form == f && s.isPassive()) return s;
        return null;
    }

    /** slot is 1-based. */
    public static Skill active(Form f, int slot) {
        int i = 0;
        for (Skill s : values()) {
            if (s.form == f && s.isActive()) {
                i++;
                if (i == slot) return s;
            }
        }
        return null;
    }
}
