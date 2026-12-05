# Fallen - Night Forms (Paper 26.2)

Lycan, Fiend, Frostling, Wraith, Draugr, Hollow and Ghoul night transformations, skill mode hotbar, Essence, an upgrade screen, and Essence-priced form unlocks.

Planned, not implemented: Harpy, Käiju and Siren.

## Requirements
- Paper 26.2+ and **Java 25** (server and build)
- Gradle 9.1+ (Java 25 support). No wrapper is included: run `gradle build`
- **FallenCovenant** (soft dependency). Whenever it is installed Fallen provides Covenant's `FormService`. Night itself comes from `night.source`: `world` (default) is the plain world clock (tick 12000 to 24000, world `night.reference-world`), so `/time set night` works; `covenant` is opt-in and uses what Covenant says (`EventService.isNight`). Fallen is built against `fallencovenant-api` 1.9.0
- Optional: LibsDisguises (visual disguises, driven by console commands in `config.yml`). **Disguises are off by default** (`disguises.enabled: false`): they were annoying to play with. Nothing else depends on them
- Fallen bundles no third-party code or assets. Paper API and Covenant API are `compileOnly`

## Build
Run `mvn install` in the FallenCovenant project first, so `fallencovenant-api` resolves from your local Maven repository. Then:
```
gradle build
```
Jar: `build/libs/Fallen-1.7.0.jar`. The Paper API version is set in `gradle.properties`
(`paperApi=26.2.build.+`). Pin it to an exact published build once you have one working. To build against a newer Covenant API,
change the version in `build.gradle.kts` (Fallen uses nothing added after 1.9.0).

**Status.** The plugin runs on the author's server. The death-bug fix and the Essence form unlocks were added after the last server test and are
untested in game. The per-form "tuning notes" below list
what is most likely to need a tweak. If `ui/DialogChoiceUi.java` does not compile on your Paper build, delete it: the dusk choice falls back to
clickable chat buttons automatically.

## Controls
**Shift + Space** toggles *skill mode* (tap both; holding them does not re-toggle). While it is on:
- Hotbar **1 2 3** = skill panes: green ready, red on cooldown (stack size = seconds left), gray locked
  (empty slot, or an ultimate while Frenzy is not full). Press the number to cast; the click is swallowed, you keep your weapon in hand.
- Hotbar **4** = signature weapon, one per form: Lycan **Claws**, Fiend **Infernal Orb**, Frostling **Frostblade**, Wraith **Shadow Dagger**, Draugr **Bone Maul**, Hollow **Soul Scythe**, Ghoul **Venom Fang**. Each one scales with the form's passive tier.
- Hotbar **5** = magenta pane showing the Frenzy count (not selectable).
- Your real items from slots 1-5 are saved and come back when you toggle off, change form, die or log out. If the server
  crashes mid-mode, they are restored from the player's data on next join. On death with keepInventory on they are put back into
  their slots at once; with keepInventory off they drop with the rest of your items.
- Panes and the weapon cannot be dropped, moved, swapped to the off hand or placed.
- `Shift + F` (`ui.sneak-swap-opens-upgrades`), `/skills` or `/forms upgrades` opens the **Upgrades** screen. `/forms` opens the **Forms** screen (unlock forms and change form). The Forms screen has an Upgrades button and the Upgrades screen has a Change form / Forms button. Plain `F` is vanilla again.
- The old F-then-click scheme, the F-toggled skill bar, Q / number-key bar casting and every `controls.scheme` / `skill-bar.*` key are gone.
- `/forms` (Forms screen), `/forms upgrades`, `/forms choose <lycan|fiend|frostling|wraith|draugr|hollow|ghoul|human>`, `/forms unlock [form]`, `/forms ask on|off`, `/forms optout on|off`, `/forms status`, `/forms help` (prints `messages.tutorial`)
- Admin (`fallen.admin`): `/forms admin essence give|set <player> <form> <n>`, `reset`, `respec`,
  `setform`, `unlock <player> <form>`, `night on|off` (moves the world clock), `dummy spawn|remove`, `reload`

## Form modes and the Forms screen
`form.mode` in `config.yml`:
- `permanent` (default): you carry your form all the time, day or night. The first choice is free. Changing later costs a little Essence by the target form's price tier (`switch.cost-by-tier`, default 5 / 10 / 15), with a cooldown (`switch.cooldown-seconds`, default 30). Becoming human, re-selecting your current form and the first choice are free.
- `night`: the lore mode: choose a form at dusk, it ends at dawn. Switching follows the switch window and is free. Forms are still unlocked with Essence.

`/forms admin reload` applies a mode change immediately.

**The Forms screen (`/forms`)** shows one icon per form, paged (21 a page), in both modes. An owned form is lit: click to become it (permanent mode charges the switch price and starts the cooldown). A locked form is dim: click once to arm, click again within 5 seconds to spend the Essence and unlock it. "Become human" is free. The corner shows your pooled Essence. Essence is paid from the form you wear first, then your largest balance. The first-join dialog lists every form; locked ones are text lines with their role and price.

The Vendor and Sigils are gone. Sigils still in an inventory on join are turned into Essence (`switch.refund-legacy-sigils`). `vendors.yml` is no longer read and can be deleted.

## Unlocking forms

Two forms are free (Lycan and Fiend by default). Every other form is bought once with Essence earned as any form you
already have. The price comes from a tier (`unlock.tiers`, `unlock.tier-costs` in `config.yml`; defaults 40 / 90 / 160).
Essence is taken from your current form first, then from your other forms, largest balance first.

- Click a locked form in the Forms screen (`/forms`) to buy it. `/forms unlock` lists every form with its price and `/forms unlock <form>` buys one without confirmation. The dusk dialog and the chat buttons
  show locked forms with their price.
- Players who used a form before this existed keep it (the form they chose, or any form with Essence or upgrades).
- `/forms admin unlock <player> <form>` grants a form for free; `/forms admin setform` also unlocks it.
- `unlock.enabled: false` turns the whole thing off and every form is open again.
- Default tiers: Lycan and Fiend 1 (free), Frostling, Ghoul and Draugr 2, Wraith and Hollow 3. Forms not listed in `unlock.tiers` are tier 2.
- Stored data: the `unlocked` list on the player. Free forms are never listed there.

## Frostling
Third night form. Identity: skate around, chill enemies until they freeze, then shatter them.
- **Frostborn (passive).** While it snows on you (cold biome, open sky) or you stand in your own Winter Storm: immune to every
  negative effect, and existing ones are cleansed (the storm re-checks every quarter second). Price: every fire source (fire, lava,
  magma, blaze and ghast fire) deals `skills.frostborn.fire-damage-multiplier` (1.5, set 2.0 for the harsh version).
  **Skater:** faster on snow, snow layers, ice and your own frost trail (`skater-speed` by tier). Sprinting on the ground lays a
  frost trail (4 s, particles only, no blocks); enemies standing on it are slowed and get a Chill stack every second, so skating
  circles around a mob chills it. The boost is read before the trail is laid, so a straight sprint over bare ground is not
  boosted by its own trail.
- **Frostblade (signature weapon, slot 4).** 6 damage, 1.6 attack speed. Tier 1: hits apply Slowness I. Tier 2: +2 damage.
  Tier 3: Slowness II, longer. Every **full-charge** hit adds a Chill stack.
- **Chill.** Stacks fade 4 s after the last one; at 4 stacks the enemy freezes for 1.6 s (bosses are only slowed, but can still be
  shattered). A thawed or shattered enemy cannot be chilled again for a few seconds. All numbers: `chill:` in `config.yml`.
- **1 Icedust (Dust Burst).** Instant cone of frost dust, 5 blocks, 80 degrees: damage, Slowness I, a small push and 1 Chill stack
  (2 from tier 1). Cooldown 3 s. Needs line of sight. 2A: 50% farther. 2B: Hoarfrost, +1 stack on already chilled enemies.
- **2 Glacial Pulse (shatter).** Pulse around you. **Frozen enemies shatter** for big burst damage; everything else takes light
  damage, a Chill stack and a slow. No root by default (`root-seconds`). 2A: bigger shatter. 2B: Cold Snap, a shatter spreads 2
  Chill stacks to enemies near it. Tier 3: each shattered enemy refunds cooldown.
- **3 Winter Storm (ultimate).** Needs full Frenzy, spends it all (each stack adds 0.5 s). A storm follows you, slows and chills
  every enemy inside, and counts as snow weather for you, so Frostborn immunity is on while it lasts.
- Frenzy builds from full-charge hits, kills, freezing an enemy and shatters, and adds damage to Icedust and the shatter.
- Upgrade tiers 1-3 (and the 2A/2B branches) for all four skills are suggestions: all numbers are in `config.yml`.

## Wraith
Fourth night form. Identity: hit-and-run assassin. Position behind the target, strike, vanish. Lycan is melee bleed, Fiend is
ranged fire, Frostling is slow and burst; the Wraith is the one that rewards *where* you stand.
- **Veilwalk (passive).** Hostile mobs only notice you from `notice-range` blocks (10 at base, 6 at tier 3; sneaking shrinks it by
  x0.6). A mob that already targets you from farther away lets go within a second. Sneaking is faster (sneaking-speed attribute
  bonus), so creeping up is viable. Price: **Slowness I while the light level at your head is 12 or higher** (14 at tier 3), so
  torch-lit bases hurt.
- **Shadow Dagger (signature weapon, slot 4, Iron Sword texture).** 4 damage, 2.4 attack speed. A full-charge hit from behind
  (inside a 70 degree cone around directly behind the target) is a **backstab**: +50% damage (65% at tier 1, 90% at tier 3).
  Backstabs build Frenzy and shorten cooldowns. **Hits from the front build neither**: at 2.4 attack speed a full-charge hit is
  available about every 0.4 s, so letting plain hits feed Frenzy, hit-chains and stagger would run those systems roughly twice
  as fast as Lycan's. (A front hit still adds half a poise point: `stagger.wraith-front-hit-multiplier`.)
- **1 Shadowstep.** Blink up to 8 blocks along your aim, or **behind the enemy you are looking at**. Your next hit within 3 s is a
  guaranteed backstab (no facing check) and counts as fully charged. A cast with nowhere to land costs nothing.
  Tier 1: longer blink, Speed on arrival. 2A: the guaranteed window lasts 5 s. 2B: enemies where you vanished lose track of you and
  are slowed. Tier 3: second charge; a kill soon after a Shadowstep gives the charge back.
- **2 Hollow Cloak.** 2 s of invisibility; you are hidden from other players completely, armor and held items included (`skills.hollow_cloak.vanish`). Mobs lose track of you and cannot retarget while it lasts. **Attacking breaks it, and
  that hit is a guaranteed backstab.** Taking damage breaks it too (not at tier 3). Tier 1: longer, shorter cooldown.
  2A: Speed II while cloaked. 2B: the hit that breaks it stuns the target for 1 s.
- **3 Eclipse (ultimate).** Needs full Frenzy, spends all of it. A zone of darkness spreads around you (blinds and slows every
  enemy in it, mobs forget you), then you blink between up to 5 of them, nearest first, backstabbing each one. Each Frenzy stack
  adds damage. **You cannot be hurt while it runs.** 2A: each hit also bleeds. 2B: larger zone, longer blindness.
  Tier 3: up to 6 targets, each kill restores Frenzy. With no enemy in the zone the cast is refused and costs nothing.
- **Frenzy.** Backstabs build it (`frenzy.per-hit` plus `frenzy.wraith-sources.backstab`), and so does every kill made within 4 s of a
  Shadowstep (`frenzy.wraith-sources.shadowstep-kill` (default 1, not in the shipped config)). Kills also feed the normal kill chain.
- **Why it feels different.** Shadowstep to a target's back, backstab (Frenzy and cooldown cuts), cloak, backstab again from the
  cloak. Standing in front of something and trading hits is the one thing it is bad at.
- All numbers are in `config.yml` (`skills.veilwalk`, `shadowstep`, `hollow_cloak`, `eclipse`, `frenzy.wraith-sources`,
  `hit-chain.wraith`, `kill-chain.wraith`). Upgrade tiers are suggestions.

## Lycan
- **Claws (signature weapon, slot 4, Shears texture).** 7 damage, 1.2 attack speed. Full-charge hits make the target bleed
  (0.25 damage every second, ignores armor, refreshed by the next hit). Pack Instinct tier 1: longer bleed. Tier 2: +2 damage. Tier 3: longest bleed.
  By default the Claws' damage is the whole hit (`weapon-includes-claw-bonus: false`).
- **Bleed heal (Ferocity).** A full-charge hit on a target that is *already* bleeding (Claws, Pounce, Eclipse or the Frenzy claw bleed) heals you
  `bleed-heal-min` HP at full health, rising to `bleed-heal-max` once you are at or below `bleed-heal-low-health` of your health, capped per hit by
  `bleed-heal-cap` (all under `skills.pack_instinct`). The hit that applies the bleed does not heal. Spam-clicks, bleed ticks and skill
  damage never heal. Stacks with Blood Moon lifesteal.
- **Gorge.** Healing past full health becomes absorption up to `gorge-cap` HP. It starts fading at `gorge-fade-rate` HP/s after `gorge-fade-seconds`
  without a hit. In Blood Moon the cap is `blood_moon.blood-moon-gorge-cap` and nothing fades until the phase ends. Only the absorption Gorge granted is
  removed (death, relog, form change, dawn), never golden-apple absorption.
- **New downside:** Slowness I while you are on fire (`skills.pack_instinct.fire-slow-*`).

## Draugr
Fifth night form. Identity: take the hit, bank it, give it back. The only form that wants to be in the middle of the pack, and the
only one whose Frenzy comes mostly from being hit. Every number below is a first suggestion in `config.yml`.
- **Grudge (passive).** Damage you take after armor (attacks, projectiles, explosions, magic; not falls, fire or starvation) is
  banked as Grudge (cap 20, at most 6 per hit). It fades 1/s after 5 s without a gain. Kills heal you (1 health at base). **Price:
  natural regeneration is halved** (`skills.grudge.regen-multiplier`). Tier 1: Grudge fades more slowly. Tier 2: Maul +2 damage.
  Tier 3: Grudge the Maul spends also heals you.
- **Bone Maul (signature weapon, slot 4, Stone Axe texture).** 9 damage, 0.8 attack speed, knockback. A **full-charge** hit spends 25%
  of the bank as bonus damage (1 per Grudge spent). With no Grudge it is slow and plain. Right click does not strip logs.
- **Bonewall (skill 1).** A ward of bone 2.5 blocks in front of you (5 wide, 3 high, 3 s). It stops enemy projectiles, shoves enemies
  off its plane and absorbs 60% of blows that come from its front while you stand behind it. Half of what it absorbs becomes Grudge,
  and a soaked hit builds Frenzy. **It is a ward, not a solid wall:** it uses no blocks, so there is nothing to grief or restore, and
  a mob that is already past it is only pushed. 2A: wider, throws enemies harder. 2B: bursts into shards when it expires. Tier 3:
  longest wall, blocked hits bank more Grudge.
- **Grave Slam (skill 2).** Slam the ground around you (radius 4), throwing enemies up. Spends up to half the bank for extra damage;
  Grudge is only spent if it hits something. Hitting 3+ enemies builds Frenzy. 2A: +2 radius. 2B: leaves a slowing patch for 4 s.
  Tier 3: a smaller aftershock 0.8 s later.
- **Reckoning (skill 3, ultimate).** 5 s of 70% less damage in which **every blow is banked at its raw, unreduced value** (cap doubles),
  then the whole bank is released in a shockwave (radius 7). The cooldown starts on cast. 2A (Dread): +50% shockwave damage. 2B (Grave
  Quake): wider, slows what it hits. Tier 3: kills extend the window by 1 s (up to +5 s). Dying or the night ending cancels it with no shockwave.
- **Frenzy:** 1 per 4 damage taken in one hit (1.5 s apart, max 3), a Bonewall block, a Grave Slam that hits 3+, plus normal full-charge
  hits and kills.

## Hollow
Sixth night form. Identity: fragile, but never alone. A hollowed shell that raises the dead. (Not to be confused with the Wraith's
skill *Hollow Cloak*; rename one if the overlap bothers you.)
- **Soulbound (passive).** Every hostile **you** kill raises a **Thrall** (a Vex, 10 health, 4 damage, 25 s), up to 3 at once. Raising a
  fourth replaces the oldest. Thralls are tagged like Hellcircle imps, so they are never valid targets, drop nothing and give no Essence.
  **Price:** -6 max health (3 hearts; 4 lost at tier 3), and hostile mobs within 8 blocks of a Thrall that were targeting you switch to
  it (up to 3 per Thrall per half second). Tier 1: Thralls last 32 s. Tier 2: Scythe +2 damage. Tier 3: cap 4, only 2 hearts lost, 40 s.
- **Soul Scythe (signature weapon, slot 4, Netherite Hoe texture).** 5 damage, 1.4 attack speed, +1 reach. **Any** hit sends every Thrall
  after its target. Right click does not till soil.
- **Bone Spear (skill 1).** A piercing line (14 blocks) that damages and **marks** every enemy it crosses (8 s). Thralls prefer marked
  enemies. A marked enemy dying (to you or a Thrall) builds Frenzy. Spends Frenzy for damage. 2A: passes through walls. 2B: a marked
  enemy that dies raises a free Thrall. Tier 3: longer marks, harder hit.
- **Soul Harvest (skill 2).** Consume your nearest Thrall: you heal 3 and it explodes (radius 4). With no Thrall the cast is refused and
  costs nothing. 2A: consume every Thrall. 2B: the blast leaves an 8 s Thrall behind. Tier 3: larger blast, double heal.
- **Legion (skill 3, ultimate).** Six empowered Thralls (x1.5 damage) that **do not count toward your limit**, for 10 s plus 0.5 s per
  Frenzy stack. 2A: +2 Thralls. 2B: Thralls burst when their time runs out. Tier 3: a Thrall that falls during Legion returns once.
- **Frenzy:** every 2 enemies killed by your Thralls, a marked kill, plus normal full-charge hits and kills.

## Ghoul
Seventh night form (form id `ghoul`, display name "Ghoul", color `0x7FA02A`). Identity: **no burst, all patience.** Weak in the
first seconds of a fight, then the poison snowballs. Where the Lycan has one flat bleed, the Ghoul builds *stacks* that tick faster
and hit harder the longer a target stays sick. Every number is a first suggestion in `config.yml` (`skills.contagion`, `toxic_vial`,
`pestilence`, `blight`).
- **Venom (core mechanic, `VenomManager`).** A custom DoT modelled on `BleedManager` (vanilla Poison cannot kill): one record per
  target, damage takes health directly (no armor, no hurt flash, no poise), and a lethal pulse goes through `dealQuiet` so the kill
  and its Essence are credited to the Ghoul. Each stack adds 0.2 per pulse (cap 10, 12 at tier 3). Pulse interval is
  `max(0.4, 1.0 - 0.06 x stacks)` s. Lasts 6 s, refreshed by every new stack, all stacks expire together. **Virulence:** every
  1.5 s of continuous poison the Venom deals +10% more, up to +100% at 15 s; it resets when the Venom expires. **Boss scaling:** each
  pulse also deals 0.2% of max health per stack, capped at 1.5 per pulse. Applies to every valid hostile target (undead too; see
  `undead-resist`). Venom pulses never build Frenzy or poise, and never feed lifesteal effects.
- **Contagion (passive).** Immune to Poison, Wither and Hunger. **Price, Tainted Blood:** only rotten flesh, spider eye, poisonous
  potato and pufferfish can be consumed (`allowed-food`); potions, milk, golden apples, honey and normal food are refused with a
  message. **Feast (the only healing):** a pulse on a target with 5+ stacks heals 0.15 HP (at most 1 HP/s); a poisoned enemy dying
  heals 1 HP. Training dummies never feed you. **Rot:** an enemy that dies with 3+ stacks (to anyone) leaves a Rot Field (radius 2.5,
  6 s) that adds 1 stack per second to enemies inside and to nobody else (never other players). Max 4 per Ghoul, oldest fades.
  Particles only. Tier 1: Venom lasts 8 s. Tier 2: Fang +2 damage. Tier 3: stack cap 12, Rot Fields last 9 s, Fang hits add 2 stacks.
- **Venom Fang (signature weapon, slot 4, Golden Sword texture).** 4 damage, 1.4 attack speed. Only a **full-charge** hit adds a stack.
- **1 Toxic Vial.** An arcing vial (range 14, an ItemDisplay, so it never breaks blocks). A direct hit adds 3 stacks, and wherever it
  lands it bursts into a poison field (radius 3, 5 s, 1 stack per second). Frenzy is spent only on a direct hit, for extra stacks.
  Cooldown 10 s. Tier 1: larger field, shorter cooldown. 2A Lingering: 8 s field. 2B Weeping: Weakness I inside. Tier 3: second charge.
- **2 Pestilence.** Aim at an enemy with 2+ stacks (or it takes the nearest poisoned one): half its stacks (rounded up) are copied to
  every enemy within 6 blocks, newly infected enemies share its Venom clock. Refused with no cost if nothing is poisoned or nobody is
  near. Tier 1: radius 8, shorter cooldown. 2A Epidemic: copies all stacks. 2B Carrier: enemies infected this way leave a Rot Field
  on death whatever their stacks. Tier 3: infected enemies keep passing 1 stack per second to neighbors for 6 s.
- **3 Blight (ultimate).** Needs full Frenzy, spends all (each stack adds 0.5 s). A radius 8 zone follows you for 8 s: enemies inside
  gain 1 stack per 0.5 s, their Venom pulses at **twice the speed** and Virulence builds twice as fast. It adds no burst. Cooldown 90 s
  from cast. 2A Plague: stack cap 20 inside. 2B Miasma: Slowness I inside. Tier 3: kills inside heal 2 HP and leave a Rot Field, shorter cooldown.
- **Frenzy:** full-charge Fang hits, kills, +1 for a kill on a target with 5+ stacks, +1 for a Pestilence that reaches 3+ enemies.
  Hit-chain: Vial 0.5 s, Pestilence 0.3 s, Blight 0.5 s. Kill-chain: Vial and Pestilence 2 s.
- **Assumptions the design left open:** Blight tier 1 is "longer zone (10 s) and shorter cooldown (80 s)", tier 3 cooldown 70 s;
  Pestilence cooldown 14/12/10 s; Vial extra stacks are 1 per 2 Frenzy (rounded up); Virulence multiplies flat and percent damage
  together (after the percent cap); the action bar shows the Venom stacks and Virulence of the enemy you look at.
- Not built: Ghoul allies/co-op immunity to fields (fields never affect other players, as the design assumed).

## Fiend
- **Infernal Orb (signature weapon, slot 4, Fire Charge texture).** Right click (1.7 s cooldown) shoots a bolt of fire: 3 damage and ignites. Soul Siphon tier 1: longer burn. Tier 2: +2 damage. Tier 3: longest burn. No mark. Each bolt that lands builds Frenzy (`frenzy.fiend-sources.orb-hit`, default 1).
- **Hexbolt is now Hexfire (skill 1), a charged volley.** (Internal id, config keys and saved data keep the `hexbolt` name.) Casting starts a slowed 2.5 s charge: three Fire Charges form and orbit you, then fire in a tight fan (the cooldown starts at the release). Taking more than `fizzle-damage-threshold` damage while charging fizzles it and refunds half the cooldown. Fire Charges are ItemDisplays moved by the plugin, so they cannot break or ignite blocks. The volley is one cast: Frenzy is spent on the first bolt that lands, the Frenzy for burning/marked targets and the chain (tier 2 B) are paid once per volley, per-bolt damage is 3.5 (about 12 total) and per-bolt poise is 1. Tier 1 shortens the charge (2.3 s), tier 3 to 2.0 s.

## What is implemented
- Night comes from `night.source` (`world` by default, `covenant` opt-in via FallenCovenant), per-night state persisted (relog cannot reset the switch window). Fallen provides Covenant's `FormService` (`isMonster`)
- First-night dialog, "ask every dusk", last-form auto-apply with switch / stay-human buttons, opt-out
- Essence form unlocks: free forms, tiered prices, the Forms screen and `/forms unlock`, locked forms shown with their price, existing players grandfathered
- Forms screen (paged, both modes), permanent-mode switch cost and cooldown, data-driven Upgrades tabs (paged past 7 forms)
- Frostling: Frostborn (snow immunity, fire price, Skater), Frostblade, Chill, Icedust (Dust Burst), Glacial Pulse (shatter), Winter Storm
- Switch window (config) that closes early when Essence is earned
- Wraith: Veilwalk (notice range, sneak speed, light price), Shadow Dagger backstabs, Shadowstep, Hollow Cloak, Eclipse
- Draugr: Grudge bank, Bone Maul, Bonewall, Grave Slam, Reckoning
- Hollow: Soulbound Thralls, Soul Scythe, Bone Spear, Soul Harvest, Legion
- Ghoul: Contagion (Venom, Virulence, Feast, Rot Fields, Tainted Blood), Venom Fang, Toxic Vial, Pestilence, Blight
- Lycan: Pack Instinct (speed, night vision, hostile glow, claw bonus on top of your weapon, Claws weapon, slowed while burning), Pounce, Howl
- Fiend: Soul Siphon (heal on kill, fire immunity, low max health), Hexfire, Hellcircle (+ imps)
- Combat loop (see below): Frenzy meter, kill chains, claws that respect gear, tier-1 upgrades with a new effect
- Tier 1 / 2 (A or B) / 3 upgrades, Essence per form, all numbers in `config.yml`
- Essence from hostile kills (chance, ranges, per-mob overrides, spawner/egg exclusion)
- Boss bar (Essence tonight + dawn timer), dawn summary, XP-bar cooldown display
- Training dummy (a Husk with a live DPS / effects panel), milestone rewards (stand-in for advancements)
- Events: `FormChangeEvent`, `SkillCastEvent`, `EssenceEarnEvent`; service `FallenAPI`

## Combat loop
- **Claws respect gear.** Lycan hit = held weapon's damage (enchants, crits, charge already in it) + `claw-bonus`,
  scaled by attack charge. Bare hands get `claw-floor`. Trading for weapons matters again.
- **Attack charge is tracked by the plugin** (arm-swing timestamps against the attack-speed attribute), not read from the
  server, because the server may reset its own charge before the damage event fires. Spam-clicking deals weak hits and
  builds no Frenzy.
- **Frenzy** (every form, `frenzy:` in config): fully charged hits on a valid target add stacks (Fiend gets +1 for a
  hit on a Hexfire-marked enemy). Casting any skill spends all stacks: Pounce and Hexfire gain damage per stack, Hellcircle
  gains damage per pulse, Howl heals you per stack (more the lower your health; allies in range get `ally-heal-share` of it). Stacks fall off after `decay-seconds` without a gain. Shown in the action bar.
- **Hit chains** (`hit-chain:`): every full-charge hit on a valid target takes a little off each skill's cooldown (default 0.3-0.5 s). Spam-clicks do nothing. Kill chains stack on top.
- **Stagger** (`stagger:`): full-charge hits and direct skill hits fill a hidden poise bar. Break it and the target is slowed, weakened and takes +30% damage for 1.5 s, and you gain 1 Frenzy. Sparks warn at 60% poise; bosses are immune; a 4 s immunity follows so nothing is stun-locked.
- **Hit feedback** (`feedback:`): sound pitch rises with Frenzy, slash and sparks per full-charge hit, damage numbers only you can see, a quiet ping when a skill is ready.
- **Kill chains** (`kill-chain:`): every hostile kill takes seconds off the form's skill cooldowns and adds a Frenzy stack.
  A Fiend killing a marked enemy gets a Hexfire charge back immediately.
- **Tier 1 now changes the feel:** Pounce landing grants 2 Frenzy and a Speed burst; Howl cows every hostile in range;
  Hexfire ignites and slows its target; Hellcircle erupts on cast and throws enemies into the air.
- Base skill numbers were raised and cooldowns shortened so skills carry weight in a fight (Pounce 6, Hexbolt 5, cooldowns 7-20s).
  All of it is in `config.yml`; `/forms admin reload` applies it.
- **Not in this plugin:** group spawns and elites at night. Fallen's AoE (Howl, Hellcircle) needs packs
  to shine, so that has to be tuned there.

## Integration
- **FallenCovenant** (soft dependency): `FallenFormService` provides Covenant's `FormService` (a player is a monster only while transformed). With `night.source: covenant`, night also comes from Covenant.
- **Hooks for other plugins** (set at runtime, nothing else is required):
  - `FallenAPI.setBannerZoneProvider(...)` (Essence multiplier in zones, Howl tier 3 reveal and mark)
  - `FallenAPI.setRestrictionProvider(...)` (block casting during sieges)
  - `FallenAPI.setAllyProvider(...)` (who Howl buffs and heals; without one, `skills.howl.ally-fallback` is `all` nearby players or `team` for the same scoreboard team)
  - `FallenAPI.awardEssence(player, amount, reason)` (bosses, directives)
- Events: `FormChangeEvent`, `SkillCastEvent` (cancellable), `EssenceEarnEvent` (cancellable).
- Mobs count as hostile if they implement `Enemy`; add other ids to `targeting.extra-types`.

## Class signatures (Class Signature Plan)
- **Frenzy is spent on hit, not on cast.** Skills receive a `FrenzyTicket` and `commit()` it when they land: a missed Pounce or a Hexfire that hits a wall keeps your stacks. Howl, Hellcircle and ultimates commit on cast.
- Skills that land call `Session.grantFullCharge`, so the next swing is a full-charge hit.
- Fiends build Frenzy from range (`frenzy.fiend-sources`). Thresholds (`frenzy.thresholds`): 3 stacks = Lycan claw bleed / longer Hexfire marks; max = **Primed** (ultimate castable, cue + pulsing HUD star).
- **Skill 3 = ultimate**, config flag `skills.<id>.ultimate`, needs max Frenzy, refused casts cost nothing.
- **Blood Moon** (Lycan): scale, attack speed, knockback immunity, lifesteal, x1.5 claws, x2 Frenzy gain, halved Pounce cooldown, slows/weakness stripped. Bleed heal scales as if you were at least `ferocity-floor` wounded and Gorge is larger and does not fade. Every `rend-every`th full-charge hit is a Rend (the target's remaining bleed times `rend-bleed-multiplier` plus `rend-flat-damage`, capped by `rend-max-damage`, then the bleed restarts), and every full-charge hit arcs `arc-damage-fraction` of its damage to one more enemy behind the target. Kills extend it (cap 20 s). Cooldown starts when it ends; natural end exhausts the wolf (tier 3 removes it).
- **Hunt** (Pounce tier 3): a landed Pounce chains up to 2 more leaps (60% damage, +1 Frenzy each).
- **Cataclysm** (fiend): rooted channel with a shrinking telegraph, then a blast. Marked enemies take x1.5 and detonate on neighbours. More than 6 damage taken while channeling fizzles it (50% cooldown refund). Leaves burning ground.
- **Ember Step** (Hellcircle tier 3): recast within 4 s to teleport to the circle; no charge or cooldown used.
- A/B-specific numbers (Blood Moon 35% lifesteal, Cataclysm radius/damage/ground) are separate `...-branch-a/-b` keys, because tier arrays cannot express a branch.
- Training dummies ignore ultimates for `training_complete` unless `dummies.count-ultimates: true`.

## Draugr and Hollow: tuning notes
- Most likely to need a tweak on a real server: `Attribute.ENTITY_INTERACTION_RANGE` on the Soul Scythe if the name differs on your build; Thrall behaviour (Vexes fly through
  walls and their charge AI may ignore a `setTarget` for a tick or two); Bonewall feel (it is a particle ward plus pushes, not blocks);
  and the Grudge numbers, which have never been playtested.
- Thralls are Vexes so they inherit Vex AI. If they feel wrong, the only place that creates them is `HollowManager.summon`.
- Hollow Cloak (Wraith) and the Hollow form share a word. Skill ids are unaffected (`hollow_cloak` vs form `hollow`).

## Wraith: tuning notes
- The pieces most likely to need a tweak on a real server: the backstab facing cone on mobs that turn their heads without turning their bodies; custom mobs that retarget
  through their own AI instead of the target event (the once-a-second drop in `PassiveEffects.tick` covers Veilwalk, and Hollow Cloak
  re-drops every 5 ticks); and `Attribute.SNEAKING_SPEED` if the attribute name differs on your Paper build.
- No LibsDisguises command is configured for the Wraith (`disguises.apply.wraith` is unset): add one if you want a visual.

## Ghoul: tuning notes
- Most likely to need a tweak: particle and sound
  constant names on your build, `Player#getTargetEntity` for the action bar, and the vial arc feel (`speed`, `lift`, `gravity`).
- Boss-scaling and Virulence numbers are untested. If a long fight has no way out, raise Feast or shorten Rot Field delays.

## Not built (from the original plan's open questions)
Hearth respec, death penalty, real advancement toasts (needs a datapack). Backlog from the plan: wall-climb, Ashen Wings, Pack Call, Infernal Pact.

## Test checklist
1. Skill mode on a real client: Shift+Space toggles once per press; keys 1-3 cast and mouse-wheel scrolling does not (tune `controls.scroll-guard`);
   items return on toggle-off, death (with and without keepInventory), form change, dawn, relog; `kill -9` the server in skill mode and rejoin.
   Panes turn green/red/gray correctly; Frenzy pane count follows hits.
1b. Frostling: Frostblade stats and Slowness on hit; full-charge hits build Chill (check on the dummy panel), 4 stacks freeze; Dust Burst cone,
   push and Chill; Glacial Pulse shatters a frozen dummy; speed on snow/ice and the sprint trail (circle a mob); Storm follows you and
   grants immunity (try a potion of poison and a Husk hit inside it); `/weather thunder` in a snowy biome for natural snow; lava/fire hurts 1.5x.
2. `/forms admin night on`, join fresh: dialog appears, escape then `/forms choose` reopens it.
3. Relog mid-night: same form, window not reset.
4. Dummy: `/forms admin dummy spawn` (a no-AI Husk, topped up so it never runs out). Its panel shows DPS, last/peak hit, fight total and the effects on it (bleed, venom, marks, stagger, frost, burn); hit it with every skill for the action bar checkmarks. Old armor-stand dummies are swapped for Husks when they load.
5. LibsDisguises: disguises are off by default; set `disguises.enabled: true` and confirm the apply/remove commands if you want them back.
5b. Draugr: let zombies hit you and watch the Grudge bar; Maul hit spends 25%; Bonewall vs skeleton arrows; Reckoning end shockwave; halved regen.
5c. Hollow: kill 4 mobs (the oldest Thrall is replaced); Scythe hit makes Thralls focus; Soul Harvest with no Thrall costs nothing; Legion does not evict ordinary Thralls; night ending removes every Thrall.
5d. Ghoul: Fang full-charge hits add stacks and spam-clicks do not; Venom pulses speed up with stacks and Virulence shows on the action bar; potions, milk and golden apples are refused while rotten flesh works; kill a 3+ stack mob for a Rot Field (max 4); Pestilence with nothing poisoned costs nothing; Blight doubles pulse speed and cleans up on death, relog and dawn.
6. Combat feel (Lycan): spam-click vs timed swings on a mob: timed swings must hit harder and build Frenzy, spam must not.
   If Frenzy never builds or charge always reads full/empty, the swing-vs-attack packet order assumption in
   `Session.hitReference` is the thing to check.
7. Kill chain: kill a hostile right after Pounce/Hexfire and watch the cooldown timers drop; kill a marked mob as Fiend for the refund.
8. Ultimates: Frenzy to max (Primed cue once), key 3 below max refuses without cooldown, Blood Moon timer/cap/exhaustion and cleanup on death, relog, form change, dawn; Cataclysm telegraph, marked detonation, fizzle at 7+ damage; Ember Step window and blocked destinations; Hunt chain stops when no target is near.
9. Warblocks: confirm monster players can place and own them (no restriction by design).

## License
Fallen Source License (see `LICENSE`). You may modify and redistribute Fallen, but you must keep the name "Fallen" and the credit
"Fallen by koregous", and mark your changes as yours. This is a custom license, not an open-source one. Fallen bundles no third-party
code or assets.
