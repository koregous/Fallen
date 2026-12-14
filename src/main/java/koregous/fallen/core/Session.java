package koregous.fallen.core;

import koregous.fallen.model.Form;
import koregous.fallen.model.Skill;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.EnumMap;

/** Runtime-only per-player state. */
public final class Session {
    public boolean resumed;
    public Form form = Form.HUMAN;
    public boolean effectsApplied;
    public boolean lockNotified;
    public BossBar bar;
    /** Tracks if we've already shown the choice UI this night to prevent spam. */
    public boolean choiceShown;
    /** Permanent mode: earliest time (epoch ms) the next form change is allowed. Runtime only. */
    public long switchReadyAt;

    // skill mode (Shift + Space): hotbar slots 1-3 = skill panes, 4 = signature weapon, 5 = Frenzy pane
    public boolean skillMode;
    public long toggleAt;
    /** Shift and Space were both held at the last input update (so a held combo toggles only once). */
    public boolean inputCombo;
    /** What each pane in slots 0..4 last showed, so panes are only re-sent when something changed. */
    public final String[] paneSig = new String[5];
    public long globalCdEnd;
    public Skill lastCast;
    public boolean xpModified;
    /** Last time the player's data was forced to disk after an Essence gain (epoch ms). */
    public long lastDiskSaveMs;
    public long lastHeldMs;
    public int heldBurst;
    public Component actionText;
    public long actionUntil;

    // Frenzy: built by full-charge hits, spent by skills. Decays after a few seconds without a hit.
    public int frenzy;
    public long frenzyAt;
    public Form frenzyForm = Form.HUMAN;

    // Hunting Ground (Lycan ultimate). Until-times are epoch ms, 0 = not active.
    public long huntingGroundUntil;
    public long huntingGroundMaxUntil;
    public int huntingGroundKills;
    /** Where the field was cast (it never moves) and how far it reaches. */
    public Location huntingGroundCenter;
    public double huntingGroundRadius;
    /** Last time the wolf stood inside the field; the buffs fade a grace period after this. */
    public long huntingGroundInsideAt;
    /** Cooldown seconds Blood Hunt has refunded during this field (capped). */
    public double huntingGroundRefunded;

    // Cataclysm (fiend ultimate) channel. channelUntil = 0 means not channeling.
    public long channelUntil;
    public double channelDamageTaken;
    public boolean channelKilled;

    // Hexfire (fiend skill 1) charge. hexChargeUntil = 0 means not charging. Separate from the Cataclysm channel
    // so each one's fizzle rules and refunds stay its own.
    public long hexChargeUntil;
    public double hexChargeDamage;

    // Ember Step (Hellcircle tier 3): recast Hellcircle before emberStepUntil to teleport to the circle's center.
    public long emberStepUntil;
    public Location emberStepCenter;

    // Swing timing, so attack charge can be read without relying on when the server resets it.
    public long lastSwing;
    public long prevSwing;
    public long lastHit;
    /** The melee hit being handled was a full-charge hit on a valid target (read by the feedback handler). */
    public boolean fullChargeHit;
    /** Lycan: the melee hit being handled landed on a target that was ALREADY bleeding (snapshotted before this hit's own bleed). */
    public boolean bleedHeal;

    // Hunting Ground strikes (Lycan): every full-charge hit sends an arc, every Nth hit is a Rend.
    public int rendCount;
    /** The hit being handled is a full-charge Hunting Ground hit on a valid target (read by the strike handler). */
    public boolean hgStrike;
    /** Damage Rend adds on this hit (0 = not a Rend), worked out before the hit's own bleed refreshes. */
    public double rendDamage;
    /** The bleed Rend took on this hit, and the Rend counter before it, so a cancelled hit can give both back. */
    public koregous.fallen.form.lycan.BleedManager.Saved rendSaved;
    public int rendCountBefore;

    // Gorge (Lycan): healing past full health becomes absorption. Only the part WE granted is tracked, so absorption
    // from golden apples or other plugins is never removed. Times are epoch ms.
    public double gorge;
    /** Last time Gorge grew (or Hunting Ground ended); the fade starts a grace period after this or after the last hit. */
    public long gorgeAt;
    /** Last fade step, so the fade is by elapsed time and does not depend on how often the form tick runs. */
    public long gorgeFadeAt;

    /** An arm swing packet arrived. Ignored when it is the swing paired with a hit we just handled. */
    public void noteSwing(long now) {
        if (now - lastHit <= 60) return;
        prevSwing = lastSwing;
        lastSwing = now;
    }

    /**
     * A melee hit is being handled. Returns when the previous swing happened (the charge the hit was made with).
     * Works whichever of attack packet and swing packet arrives first.
     */
    public long hitReference(long now) {
        boolean swingFirst = now - lastSwing < 60;
        long ref = swingFirst ? prevSwing : lastSwing;
        lastHit = now;
        if (!swingFirst) {
            prevSwing = lastSwing;
            lastSwing = now;
        }
        return ref;
    }

    /**
     * Makes the next melee swing count as fully charged (skills must not break the attack rhythm). Both reference
     * swings are moved back, so it works whichever of the attack and swing packets arrives first.
     */
    public void grantFullCharge(long now) {
        lastSwing = now - 10_000L;
        prevSwing = now - 10_000L;
    }

    // Wraith: Shadowstep's guaranteed backstab window, Hollow Cloak and Eclipse (epoch ms, 0 = not active).
    public long backstabUntil;
    public long cloakUntil;
    /** Cloak breaks on damage unless the tier 3 upgrade says otherwise. */
    public boolean cloakSurvivesDamage;
    /** A cloak or Shadowstep is why the next hit is a backstab; consumed by that hit. */
    public boolean cloakBackstab;
    public long eclipseUntil;
    /** A kill made within this window of a Shadowstep refunds a charge (tier 3). */
    public long shadowstepKillUntil;
    /** The melee hit being handled was a backstab (read by the feedback handler). */
    public boolean backstabHit;

    // Fiend: Infernal Orb right-click cooldown (epoch ms)
    public long orbReadyAt;

    // Frostling: Winter Storm (counts as snow weather) and Cold Snap's short self-root.
    public long stormUntil;
    public long rootUntil;
    // Cold Snap wind-up (frostling skill 2). snapChargeUntil = 0 means not charging.
    public long snapChargeUntil;
    public double snapChargeDamage;

    // Draugr: Grudge bank, Bonewall ward and Reckoning (epoch ms, 0 = not active).
    public double grudge;
    public long grudgeAt;
    public long grudgeFrenzyAt;
    /** Base damage of the hit being handled: before armor, Bonewall and Reckoning (EntityDamageEvent.getDamage()). */
    public double lastRawDamage;
    /** Damage of the same hit after armor and resistance, before Bonewall / Reckoning (getFinalDamage() at HIGH priority). */
    public double lastArmoredDamage;
    /** Frenzy the Draugr has earned from damage taken but not yet received (fractions carry over between hits). */
    public double grudgeFrenzyFraction;
    /** Damage the Bonewall soaked up in the hit being handled; half of it becomes Grudge. */
    public double wallAbsorbed;
    public long wallUntil;
    public Location wallCenter;
    public Vector wallNormal;
    public double wallHalfWidth;
    public long reckoningUntil;
    public long reckoningMaxUntil;
    public int reckoningStacks;
    public int reckoningTier;
    public int reckoningChoice;
    /** Grave Slam brace (charge). braceUntil = 0 means not bracing. braceBonus is Grudge from hits taken while bracing. */
    public long braceUntil;
    public int braceStage;
    public double braceBonus;
    /** Bone Maul slam: earliest time the next one may trigger (epoch ms). */
    public long maulSlamAt;

    // Hollow: Legion window and the Thrall kill counter that feeds Frenzy.
    public long legionUntil;
    public int hollowThrallKills;
    public int hollowPlayerKills;

    // Ghoul: Blight zone (epoch ms, 0 = not active) and the limiter on Feast healing.
    public long blightUntil;
    public int blightTier;
    public int blightChoice;
    public double blightRadius;
    public long feastWindowAt;
    public double feastHealed;

    // Harpy: Windborn (Lift charges, -1 = full), the airborne state and the Skyfall cast (0 = not casting).
    public boolean jumpHeld;
    public int liftCharges = -1;
    public long liftRefillAt;
    public long liftLockUntil;
    public boolean lifted;
    public long liftedAt;
    public long fallSafeUntil;
    public boolean diveReady;
    /** Highest Y reached since leaving the ground (Harpy Altitude). */
    public double peakY;
    public long skyfallUntil;
    public double skyfallDamageTaken;

    /** Saved hotbar items (slots 0..4) replaced by skill-mode items. Null = nothing was saved. */
    public ItemStack[] savedHotbar;

    private final EnumMap<Skill, Cd> cds = new EnumMap<>(Skill.class);

    public Cd cd(Skill s) { return cds.computeIfAbsent(s, k -> new Cd()); }
    public void resetCd(Skill s) { cds.remove(s); }

    public static final class Cd {
        public int charges = -1;       // -1 = not initialised (full)
        public long rechargeEndMs;
        public long lastCdMs;
        /** Cooldown is paused (an ultimate whose cooldown starts when its effect ends). */
        public boolean held;
        /** Was out of charges last HUD tick, so the next time it has one we ping "ready". */
        public boolean wasEmpty;
    }
}
