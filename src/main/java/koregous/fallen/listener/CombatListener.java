package koregous.fallen.listener;

import koregous.fallen.core.PassiveEffects;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.entity.Fireball;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

public final class CombatListener implements Listener {
    private final FallenPlugin plugin;

    public CombatListener(FallenPlugin plugin) { this.plugin = plugin; }

    /**
     * Lycan claws sit on top of the held weapon: weapon damage (enchants, crits and attack charge already in it)
     * plus a form bonus that is scaled by charge the same way. Bare hands get a floor so an unarmed wolf is still
     * viable. Full-charge hits build Frenzy, so spam-clicking pays less than timed swings.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent e) {
        if (plugin.skills().isDealing()) return;
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || !s.form.isMonster()) return;

        double charge = plugin.skills().chargeScale(p, s);
        boolean holdingClaws = s.form == Form.LYCAN && plugin.hotbar().isClaws(p.getInventory().getItemInMainHand());
        if (s.form == Form.LYCAN) {
            PlayerData d = plugin.store().get(p);
            double k = 0.2 + 0.8 * charge * charge;
            double claw = plugin.skills().huntingGround().clawMultiplier(s); // Hunting Ground: bigger claws
            if (holdingClaws && !plugin.getConfig().getBoolean("skills.feral_instinct.weapon-includes-claw-bonus", false)) {
                // the Claws already are the claws: their listed damage is the whole hit (Hunting Ground still enlarges it)
                e.setDamage(e.getDamage() * claw);
            } else {
                double withGear = e.getDamage() + plugin.passives().clawBonus(d) * k * claw;
                double floor = plugin.passives().clawFloor(d) * k * claw;
                e.setDamage(Math.max(withGear, floor));
            }
            // Hunter's Howl tier 3: an enemy this wolf marked takes extra damage
            e.setDamage(e.getDamage() * plugin.skills().huntersHowl().markMultiplier(p, e.getEntity()));
        }

        boolean validTarget = plugin.targeting().isTarget(p, e.getEntity());
        double fullCharge = plugin.getConfig().getDouble("frenzy.full-charge", 0.9);

        // Lycan: remember whether the target was already bleeding BEFORE this hit adds its own bleed (see onBleedHeal)
        s.bleedHeal = s.form == Form.LYCAN && validTarget && charge >= fullCharge
                && plugin.skills().isBleeding(e.getEntity());

        // Hunting Ground: every Nth full-charge hit Rends (cashes in the target's bleed).
        // The bleed is consumed here, BEFORE this hit's own claws bleed refreshes below, so the loop keeps going.
        s.hgStrike = false;
        s.rendDamage = 0;
        s.rendSaved = null;
        if (s.form == Form.LYCAN && validTarget && charge >= fullCharge
                && plugin.skills().huntingGround().buffed(s) && e.getEntity() instanceof LivingEntity struck) {
            s.hgStrike = true;
            s.rendCountBefore = s.rendCount;
            s.rendCount++;
            if (s.rendCount >= (int) plugin.tuning().flat(Skill.HUNTING_GROUND, "rend-every", 3)) {
                // a Rend needs the wolf's own bleed on the target; otherwise it waits for the next hit.
                // onRendSettled gives the bleed back if another plugin cancels the hit after this point.
                var saved = plugin.skills().bleed().consume(p, struck);
                if (saved != null && saved.remaining() > 0) {
                    var t = plugin.tuning();
                    s.rendCount = 0;
                    s.rendSaved = saved;
                    s.rendDamage = Math.min(t.flat(Skill.HUNTING_GROUND, "rend-max-damage", 8.0),
                            saved.remaining() * t.flat(Skill.HUNTING_GROUND, "rend-bleed-multiplier", 2.0)
                                    + t.flat(Skill.HUNTING_GROUND, "rend-flat-damage", 2.0));
                } else if (saved != null) {
                    plugin.skills().bleed().restore(saved); // nothing left to cash in: leave the bleed alone
                }
            }
        }

        // Wraith: a full-charge hit from behind (or out of a cloak / Shadowstep) is a backstab
        boolean wraith = s.form == Form.WRAITH;
        boolean backstab = false;
        if (wraith && validTarget && e.getEntity() instanceof LivingEntity stabbed) {
            var wm = plugin.skills().wraith();
            long nowMs = System.currentTimeMillis();
            if (charge >= fullCharge) {
                boolean dagger = plugin.hotbar().isShadowDagger(p.getInventory().getItemInMainHand());
                if (wm.isBackstab(p, s, stabbed, dagger, nowMs)) {
                    backstab = true;
                    e.setDamage(e.getDamage() * (1.0 + wm.backstabBonus(plugin.store().get(p))));
                    wm.consumeBackstab(p, s, stabbed);
                    s.backstabHit = true;
                }
            }
            if (!backstab && wm.cloaked(s, nowMs)) wm.breakCloak(p, s, false); // attacking always ends the cloak
        }

        if (charge >= fullCharge && validTarget) {
            // a Fiend's melee hit is worth the same as anyone's: its bonus Frenzy comes from skills (see Hexfire, Hellcircle).
            // A Wraith only feeds Frenzy and hit-chains with backstabs: the dagger is too fast for plain hits to count.
            if (!wraith || backstab) {
                plugin.skills().addFrenzy(p, plugin.getConfig().getInt("frenzy.per-hit", 1));
                plugin.skills().onHit(p, s); // hit-chain: each full-charge hit shaves skill cooldowns
            }
            s.fullChargeHit = true;
            if (e.getEntity() instanceof LivingEntity le) {
                double poise = plugin.getConfig().getDouble("stagger.hit-poise", 1.0);
                if (wraith && !backstab) poise *= plugin.getConfig().getDouble("stagger.wraith-front-hit-multiplier", 0.5);
                plugin.stagger().hit(p, le, poise);
            }
        }

        // Per-form weapon hits (Bone Maul, Soul Scythe, Venom Fang, Frostblade) live in the form modules
        if (validTarget && e.getEntity() instanceof LivingEntity hitTarget) {
            var fm = plugin.skills().module(s.form);
            if (fm != null) fm.onMeleeHit(p, s, hitTarget, e, charge, fullCharge);
        }

        // Claws: a full-charge hit makes the target bleed (spam-clicks do not, or the bleed would be free damage)
        if (holdingClaws && validTarget && e.getEntity() instanceof LivingEntity victim
                && charge >= plugin.getConfig().getDouble("frenzy.full-charge", 0.9)) {
            plugin.passives().clawsHit(p, victim);
        }

        // Frenzy threshold: with enough stacks a Lycan's claws leave a bleed
        if (s.form == Form.LYCAN && validTarget
                && plugin.skills().frenzy(p) >= plugin.getConfig().getInt("frenzy.thresholds.lycan-bleed.stacks", 3)) {
            plugin.skills().clawBleed(p, e.getEntity());
        }
    }

    /**
     * Hit feedback: a sound that rises with Frenzy, a slash and sparks, and a floating damage number only the
     * attacker sees. Runs after damage is final, and only for full-charge hits (spam-clicks stay quiet).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHitFeedback(EntityDamageByEntityEvent e) {
        if (plugin.skills().isDealing()) return;
        if (!(e.getDamager() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.fullChargeHit) return;
        s.fullChargeHit = false;
        if (!(e.getEntity() instanceof LivingEntity target)) return;
        var cfg = plugin.getConfig();
        boolean wolf = s.form == Form.LYCAN;
        boolean frost = s.form == Form.FROSTLING;
        boolean shade = s.form == Form.WRAITH;
        boolean draugrForm = s.form == Form.DRAUGR;
        boolean hollowForm = s.form == Form.HOLLOW;
        boolean ghoulForm = s.form == Form.GHOUL;
        boolean harpyForm = s.form == Form.HARPY;
        boolean stab = s.backstabHit;
        s.backstabHit = false;
        int fz = plugin.skills().frenzy(p);
        int max = plugin.skills().frenzyMax();
        if (cfg.getBoolean("feedback.hit-effects", true)) {
            float pitch = 0.85f + 0.75f * fz / Math.max(1, max);
            var w = target.getWorld();
            var chest = target.getLocation().add(0, target.getHeight() * 0.6, 0);
            w.playSound(chest, wolf ? org.bukkit.Sound.ENTITY_PLAYER_ATTACK_CRIT
                    : frost ? org.bukkit.Sound.BLOCK_GLASS_BREAK
                    : shade ? (stab ? org.bukkit.Sound.ENTITY_PHANTOM_BITE : org.bukkit.Sound.ENTITY_PLAYER_ATTACK_SWEEP)
                    : draugrForm ? org.bukkit.Sound.BLOCK_BONE_BLOCK_BREAK
                    : hollowForm ? org.bukkit.Sound.ENTITY_SKELETON_HURT
                    : ghoulForm ? org.bukkit.Sound.ENTITY_SLIME_ATTACK
                    : harpyForm ? org.bukkit.Sound.ITEM_TRIDENT_HIT
                    : org.bukkit.Sound.ENTITY_EVOKER_FANGS_ATTACK, 0.7f, pitch);
            if (wolf) {
                w.spawnParticle(org.bukkit.Particle.SWEEP_ATTACK, chest, 1, 0, 0, 0, 0);
                w.spawnParticle(org.bukkit.Particle.DUST, chest, 4 + fz * 2, 0.25, 0.3, 0.25, 0,
                        new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(170, 15, 15), 1.1f));
            } else if (frost) {
                w.spawnParticle(org.bukkit.Particle.SNOWFLAKE, chest, 6 + fz * 2, 0.25, 0.3, 0.25, 0.03);
                w.spawnParticle(org.bukkit.Particle.DUST, chest, 4, 0.25, 0.3, 0.25, 0,
                        new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(110, 190, 255), 1.1f));
            } else if (shade) {
                w.spawnParticle(org.bukkit.Particle.SMOKE, chest, 4 + fz, 0.25, 0.3, 0.25, 0.02);
                if (stab) {
                    w.spawnParticle(org.bukkit.Particle.CRIT, chest, 14, 0.25, 0.3, 0.25, 0.35);
                    w.spawnParticle(org.bukkit.Particle.DUST, chest, 8, 0.25, 0.3, 0.25, 0,
                            new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(60, 20, 100), 1.3f));
                }
            } else if (draugrForm) {
                w.spawnParticle(org.bukkit.Particle.BLOCK, chest, 6 + fz, 0.25, 0.3, 0.25, 0.05,
                        org.bukkit.Material.BONE_BLOCK.createBlockData());
            } else if (hollowForm) {
                w.spawnParticle(org.bukkit.Particle.SCULK_SOUL, chest, 4 + fz, 0.25, 0.3, 0.25, 0.03);
            } else if (ghoulForm) {
                w.spawnParticle(org.bukkit.Particle.DUST, chest, 6 + fz, 0.25, 0.3, 0.25, 0,
                        new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(127, 160, 42), 1.2f));
            } else if (harpyForm) {
                w.spawnParticle(org.bukkit.Particle.DUST, chest, 6 + fz, 0.25, 0.3, 0.25, 0,
                        new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(242, 235, 184), 1.2f));
                w.spawnParticle(org.bukkit.Particle.CRIT, chest, 3, 0.2, 0.2, 0.2, 0.15);
            } else {
                w.spawnParticle(org.bukkit.Particle.SOUL_FIRE_FLAME, chest, 4 + fz * 2, 0.25, 0.3, 0.25, 0.03);
            }
            if (fz >= max) w.spawnParticle(org.bukkit.Particle.CRIT, chest, 12, 0.3, 0.3, 0.3, 0.3);
        }
        plugin.stagger().damageNumber(p, target, e.getFinalDamage(),
                fz >= max ? net.kyori.adventure.text.format.NamedTextColor.GOLD
                        : wolf ? net.kyori.adventure.text.format.NamedTextColor.RED
                        : frost ? net.kyori.adventure.text.format.NamedTextColor.AQUA
                        : shade ? (stab ? net.kyori.adventure.text.format.NamedTextColor.DARK_PURPLE : net.kyori.adventure.text.format.NamedTextColor.GRAY)
                        : draugrForm ? net.kyori.adventure.text.format.NamedTextColor.DARK_AQUA
                        : hollowForm ? net.kyori.adventure.text.format.NamedTextColor.YELLOW
                        : ghoulForm ? net.kyori.adventure.text.format.NamedTextColor.GREEN
                        : harpyForm ? net.kyori.adventure.text.format.NamedTextColor.WHITE
                        : net.kyori.adventure.text.format.NamedTextColor.LIGHT_PURPLE,
                fz >= max || stab);
        if (stab) {
            plugin.stagger().floatText(p, target.getLocation().add(0, target.getHeight() + 0.9, 0),
                    net.kyori.adventure.text.Component.text("BACKSTAB", net.kyori.adventure.text.format.NamedTextColor.DARK_PURPLE), 18);
        }
    }

    /**
     * Lycan Feral Instinct: a full-charge hit on an already-bleeding target heals the Lycan
     * (Ferocity: skills.feral_instinct.bleed-heal-min/max, overflow becomes Gorge). Runs after the hit is final, so cancelled hits never heal.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBleedHeal(EntityDamageByEntityEvent e) {
        if (plugin.skills().isDealing()) return; // bleed and skill damage do not heal
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.bleedHeal) return;
        s.bleedHeal = false;
        if (!s.effectsApplied || s.form != Form.LYCAN) return;
        // Ferocity: the lower the wolf is, the more a bleeding hit heals; overflow past full health becomes Gorge
        double heal = plugin.passives().bleedHeal(p, s);
        if (heal <= 0) return;
        if (plugin.passives().healGorge(p, s, heal) > 0) {
            p.getWorld().spawnParticle(org.bukkit.Particle.HEART, p.getLocation().add(0, 1.8, 0), 1, 0.3, 0.1, 0.3, 0);
        }
    }

    /**
     * Rend takes the bleed while the hit is still being worked out (so this hit's own claws bleed starts a fresh one).
     * If another plugin cancels the hit afterwards, no Rend happens, so the bleed and the counter go back.
     * ignoreCancelled is off on purpose: this is the one handler that has to see cancelled hits.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRendSettled(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || s.rendSaved == null) return;
        var saved = s.rendSaved;
        s.rendSaved = null;
        if (!e.isCancelled()) return;
        plugin.skills().bleed().restore(saved);
        s.rendCount = s.rendCountBefore;
        s.rendDamage = 0;
    }

    /**
     * Hunting Ground strikes, after the hit is final: Rend deals the cashed-in bleed at once. It goes through
     * burst, which sets isDealing(), so it never heals the wolf, builds Frenzy or triggers another strike.
     * Applied next tick so the hit has landed first.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHuntingGroundStrike(EntityDamageByEntityEvent e) {
        if (plugin.skills().isDealing()) return;
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.hgStrike) return;
        double rend = s.rendDamage;
        s.hgStrike = false;
        s.rendDamage = 0;
        if (!s.effectsApplied || s.form != Form.LYCAN || !(e.getEntity() instanceof LivingEntity target)) return;
        final double hit = e.getFinalDamage();
        final Location at = target.getLocation();
        Bukkit.getScheduler().runTask(plugin, () -> huntingGroundStrike(p, target, at, hit, rend));
    }

    private void huntingGroundStrike(Player p, LivingEntity target, Location at, double hit, double rend) {
        if (!p.isOnline()) return;
        var t = plugin.tuning();
        var w = at.getWorld();
        var chest = at.clone().add(0, target.getHeight() * 0.6, 0);
        var blood = new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(170, 15, 15), 1.5f);

        if (rend > 0 && target.isValid() && !target.isDead()) {
            plugin.skills().bleed().burst(p, target, rend);
            w.spawnParticle(org.bukkit.Particle.SWEEP_ATTACK, chest, 3, 0.4, 0.3, 0.4, 0);
            w.spawnParticle(org.bukkit.Particle.DUST, chest, 36, 0.4, 0.5, 0.4, 0, blood);
            w.spawnParticle(org.bukkit.Particle.CRIT, chest, 18, 0.3, 0.4, 0.3, 0.35);
            w.playSound(chest, org.bukkit.Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.6f);
            w.playSound(chest, org.bukkit.Sound.ENTITY_RAVAGER_ATTACK, 0.8f, 1.1f);
            plugin.stagger().damageNumber(p, target, rend, net.kyori.adventure.text.format.NamedTextColor.DARK_RED, true);
            plugin.stagger().floatText(p, at.clone().add(0, target.getHeight() + 0.9, 0),
                    plugin.msg().raw("rend-text"), 18);
        }
    }

    /** Hunting Ground lifesteal: a share of the final melee damage dealt comes back as health. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLifesteal(EntityDamageByEntityEvent e) {
        if (plugin.skills().isDealing()) return; // skill and bleed damage does not heal
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        Session s = plugin.forms().peek(p);
        if (s == null || s.form != Form.LYCAN) return;
        double share = plugin.skills().huntingGround().lifesteal(p, s);
        if (share <= 0 || !plugin.targeting().isTarget(p, e.getEntity())) return;
        double dealt = e.getFinalDamage();
        if (dealt <= 0) return;
        if (plugin.passives().healGorge(p, s, dealt * share) > 0) { // overflow becomes Gorge
            p.getWorld().spawnParticle(org.bukkit.Particle.HEART, p.getLocation().add(0, 1.8, 0), 1, 0.3, 0.1, 0.3, 0);
        }
    }

    /** Enemies standing in a Hunting Ground receive less healing (potions, regeneration, golden apples, Gorge excluded). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFieldHealing(org.bukkit.event.entity.EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof LivingEntity healed)) return;
        double mult = plugin.skills().huntingGround().healingMultiplier(healed);
        if (mult < 1.0) e.setAmount(e.getAmount() * mult);
    }

    /** Cataclysm channel and Hexfire charge: too much damage taken while channeling breaks it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChannelDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || (s.channelUntil == 0 && s.hexChargeUntil == 0 && s.snapChargeUntil == 0)) return;
        if (s.channelUntil != 0) plugin.skills().cataclysm().onDamaged(p, e.getFinalDamage());
        if (s.hexChargeUntil != 0) plugin.skills().hexbolt().onDamaged(p, e.getFinalDamage());
        if (s.snapChargeUntil != 0) plugin.skills().coldSnap().onDamaged(p, e.getFinalDamage());
    }

    /** Harpy: no fall damage from her own flight. Cancelled before anything else reads the event. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHarpyFall(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.HARPY) return;
        if (plugin.skills().harpy().fallSafe(s)) e.setCancelled(true);
    }

    /** Harpy: being hit in the air locks Lift and can break a hovering Skyfall. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarpyHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getFinalDamage() <= 0) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.HARPY) return;
        plugin.skills().harpy().grounded(p, s);
        plugin.skills().skyfall().onDamaged(p, e.getFinalDamage());
    }

    /** Arm swings feed the attack-charge timer (a miss resets charge just like a hit). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Session s = plugin.forms().peek(e.getPlayer());
        if (s != null) s.noteSwing(System.currentTimeMillis());
    }

    /** Fiend fire immunity and Hexfire mark bonus. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Entity ent = e.getEntity();
        if (ent instanceof Player ep) {
            Session es = plugin.forms().peek(ep);
            if (es != null && plugin.skills().wraith().inEclipse(es, System.currentTimeMillis())) {
                e.setCancelled(true); // Eclipse: untouchable while you blink between targets
                return;
            }
        }
        if (ent instanceof Player dp) {
            Session ds = plugin.forms().peek(dp);
            if (ds != null && ds.effectsApplied && ds.form == Form.DRAUGR) plugin.skills().draugr().modifyIncoming(dp, ds, e);
        }
        if (ent instanceof Player p) {
            Session s = plugin.forms().peek(p);
            if (s != null && s.effectsApplied && s.form == Form.FIEND) {
                switch (e.getCause()) {
                    case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> {
                        e.setCancelled(true);
                        p.setFireTicks(0);
                        return;
                    }
                    default -> { }
                }
            }
        }
        if (ent instanceof Player fp) {
            Session fs = plugin.forms().peek(fp);
            if (fs != null && fs.effectsApplied && fs.form == Form.FROSTLING && isFireDamage(e)) {
                // Frostborn's price: every source of fire hurts more
                e.setDamage(e.getDamage() * plugin.passives().fireVulnerability());
            }
        }
        double bonus = plugin.marks().bonus(ent);
        double stagger = plugin.stagger().bonus(ent);
        if (bonus > 0 || stagger > 0) e.setDamage(e.getDamage() * (1.0 + bonus + stagger));
    }

    private static boolean isFireDamage(EntityDamageEvent e) {
        switch (e.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> { return true; }
            default -> { }
        }
        return e instanceof EntityDamageByEntityEvent be && be.getDamager() instanceof Fireball; // blaze and ghast fire
    }

    /** Frostborn: while it snows (or in your own Winter Storm) negative effects cannot be applied. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        var added = e.getNewEffect();
        if (added == null) return;
        if (e.getAction() != EntityPotionEffectEvent.Action.ADDED && e.getAction() != EntityPotionEffectEvent.Action.CHANGED) return;
        if (plugin.passives().cleanseBlocks(p, added.getType())) e.setCancelled(true);
    }

    /** Draugr: damage taken is banked as Grudge and builds Frenzy (after armor, the Bonewall and Reckoning). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDraugrHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.DRAUGR) return;
        plugin.skills().draugr().onHurt(p, s, e);
    }

    /** Draugr price: natural regeneration is slower. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.DRAUGR) return;
        switch (e.getRegainReason()) {
            case SATIATED, REGEN, EATING ->
                    e.setAmount(e.getAmount() * plugin.tuning().flat(Skill.GRUDGE, "regen-multiplier", 0.5));
            default -> { }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity victim = e.getEntity();
        Player killer = victim.getKiller();

        if (plugin.targeting().isImp(victim)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            if (victim instanceof org.bukkit.entity.Vex vex) plugin.skills().hollow().onThrallDied(vex);
            return;
        }
        plugin.skills().venom().onDeath(victim, killer); // Ghoul: Rot Fields, kill heal, stacked-kill Frenzy
        plugin.skills().hollow().onDeath(victim, killer); // marks, Thrall raising, Thrall kills
        boolean wasMarked = plugin.marks().bonus(victim) > 0;
        plugin.marks().onDeath(victim, killer);
        if (killer == null) return;

        plugin.skills().onKill(killer, victim, wasMarked);
        plugin.essence().onKill(killer, victim);

        // Fiend: Soul Siphon heal on kill
        Session s = plugin.forms().peek(killer);
        if (s != null && s.effectsApplied && s.form == Form.FIEND && victim instanceof org.bukkit.entity.Enemy) {
            PlayerData d = plugin.store().get(killer);
            double heal = plugin.tuning().val(Skill.SOUL_SIPHON, "heal-on-kill", d.tier(Skill.SOUL_SIPHON));
            AttributeInstance max = killer.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) killer.setHealth(Math.min(max.getValue(), killer.getHealth() + heal));
        }
    }

    /** Lycan price: catching fire slows you. (PassiveEffects.tick keeps it up while you burn.) */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s != null && s.effectsApplied && s.form == Form.LYCAN) plugin.passives().fireSlow(p);
    }

    /** Imps never target players. A Wraith is only noticed from close by, and never while cloaked. */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (plugin.targeting().isImp(e.getEntity()) && e.getTarget() instanceof Player) {
            e.setCancelled(true);
            return;
        }
        if (e.getTarget() instanceof Player p && e.getEntity() instanceof org.bukkit.entity.Enemy
                && plugin.skills().wraith().hidesFrom(p, e.getEntity())) {
            e.setCancelled(true);
        }
    }

    /** Hollow Cloak breaks when the Wraith takes damage (unless tier 3). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWraithHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Session s = plugin.forms().peek(p);
        if (s == null || s.form != Form.WRAITH) return;
        plugin.skills().wraith().onDamaged(p, s);
    }

    /** Ghoul price (Tainted Blood): potions, milk, golden apples, honey and normal food are refused. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        Session s = plugin.forms().peek(p);
        if (s == null || !s.effectsApplied || s.form != Form.GHOUL) return;
        if (plugin.passives().ghoulMayConsume(e.getItem().getType())) return;
        e.setCancelled(true);
        p.sendActionBar(plugin.msg().raw("ghoul-tainted"));
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 0.4f, 0.6f);
    }

    /** Mobs from spawners / eggs give no Essence. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (plugin.essence().ignoredSpawnReason(e.getSpawnReason().name())) {
            e.getEntity().getPersistentDataContainer().set(plugin.targeting().noEssenceKey(), PersistentDataType.BYTE, (byte) 1);
        }
    }
}
