# Fallen - Night Forms (Paper 1.21.4 to 26.x)

**A Minecraft transformation plugin with supernatural forms, combat abilities, and RPG progression.**

Transform into one of eight mythical creatures: Lycan, Fiend, Frostling, Wraith, Draugr, Hollow, Ghoul, or Harpy. Each form comes with its own passive ability, signature weapon, three active skills (including an ultimate), a Frenzy system, and tiered upgrades you purchase with Essence earned from combat.

**🔗 Download:** [CurseForge - Fallen Plugin](https://www.curseforge.com/minecraft/bukkit-plugins/fallen)

Planned, not implemented: Raiju and Siren.

## Requirements
- Paper **1.21.4 or newer**, including 26.x. The server needs the Java version its Minecraft version requires (Java 21 for 1.21.x, Java 25 for 26.x). The jar itself is built for Java 21 and runs on both
- Build: JDK 21 or newer and Gradle 8.5+. No wrapper is included: run `gradle build`
- Optional: LibsDisguises (visual disguises, driven by console commands in `config.yml`). **Disguises are off by default** (`disguises.enabled: false`): they were annoying to play with. Nothing else depends on them
- Night is plain world time (tick 12000 to 24000 in `night.reference-world`), so `/time set night` works
- Fallen bundles no third-party code or assets. Paper API is `compileOnly`

## Build
```
gradle build
```
Jar: `build/libs/Fallen-<version>.jar`. The main code is compiled against the oldest supported Paper API (`paperApi` in `gradle.properties`), so it cannot use newer API by accident, and the same jar runs on newer servers. The dusk-choice Dialog UI (`src/dialog`) needs a newer API (`dialogPaperApi`, Paper 1.21.7+) and is loaded by reflection: on older servers, or if it fails to load, the choice falls back to clickable chat buttons automatically.

**Status.** The plugin runs on the author's server. The death-bug fix and the Essence form unlocks were added after the last server test and are
untested in game. The per-form "tuning notes" below list
what is most likely to need a tweak. If `src/dialog` does not compile against your `dialogPaperApi`, delete the folder: the dusk choice falls back to
clickable chat buttons automatically.

## Project layout

Under `src/main/java/koregous/fallen/`:

| Package | What lives there |
| --- | --- |
| `form/<name>/` | One folder per form: its module, skills and managers |
| `form/FormModule` | The hooks a form plugs into |
| `lib/` | Shared helpers for any form (zoom, timer text, HUD pieces, circles, directions, menu items). Check here first |
| `skill/` | The casting pipeline, hotbar and targeting |
| `core/` | Sessions, saved player data, form switching on and off, passives, the night clock |
| `progression/` | Essence, unlocks, upgrades and switching rules |
| `config/` | Config loading and editing, tuning values, messages |
| `api/`, `model/` | Types other plugins use. Moving these breaks them |
| `command/`, `listener/`, `ui/`, `fx/` | Commands, events, menus and visual effects |

A new form's wind-up usually looks like this:

```java
Zoom.in(p, windupTicks, amp);
// in the task, each tick:
if (Casters.interrupted(p, session, plugin.forms().peek(p), Form.MYFORM)) { Zoom.out(p, amp); cancel(); return; }
```

## Effects
Two independent switches in `config.yml` (`enhanced` is on by default, `destructive` is off), both only from `effects.min-tier` (default 3) up, so low tiers keep their original look:

- `effects.enhanced` (on by default): extra visuals (funnels, fire pillars, orbiting shards, rotating sigils), made of particles and display entities. Never touches terrain.
- `effects.destructive`: a **temporary** crater around big hits. Every block is offered to protection plugins as a `BlockBreakEvent` by the caster, chests / spawners / bedrock / anything harder than `effects.destruction.max-hardness` are never touched, nothing drops, and blocks come back after `effects.destruction.restore-seconds` (pending restores are saved to `restore.yml`, so a crash repairs itself on the next start). `effects.destructive-worlds` limits where it may break blocks.

Wired into the second or third skill of every form (and Hollow's Soulpiercer, which also draws back with a short Slowness, the "zoom in"; `soulpiercer.windup-seconds: 0` turns that off). Other skills call `plugin.fx()` to join in.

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

In permanent mode the first choice can be any form (`unlock.starter-any`) and is kept. Every other form is bought once with Essence earned as any form you
already have. The price comes from a tier (`unlock.tiers`, `unlock.tier-costs` in `config.yml`; defaults 40 / 90 / 160).
Essence is taken from your current form first, then from your other forms, largest balance first.

- Click a locked form in the Forms screen (`/forms`) to buy it. `/forms unlock` lists every form with its price and `/forms unlock <form>` buys one without confirmation. The dusk dialog and the chat buttons
  show locked forms with their price.
- Players who used a form before this existed keep it (the form they chose, or any form with Essence or upgrades).
- `/forms admin unlock <player> <form>` grants a form for free; `/forms admin setform` also unlocks it.
- `unlock.enabled: false` turns the whole thing off and every form is open again.
- Default tiers: Lycan and Fiend 1 (free), Frostling, Ghoul and Draugr 2, Wraith and Hollow 3. Forms not listed in `unlock.tiers` are tier 2.
- Stored data: the `unlocked` list on the player. Free forms are never listed there.

## Forms

Eight forms are implemented: **Lycan**, **Fiend**, **Frostling**, **Wraith**, **Draugr**, **Hollow**, **Ghoul**, and **Harpy**. Two more are planned (Raiju, Siren) but not yet built.

Each form has:
- A **passive ability** with a tradeoff (power for a price)
- A **signature weapon** (hotbar slot 4 in skill mode)
- **Three skills** (slots 1, 2, 3) - skill 3 is always an ultimate that requires full Frenzy
- A **Frenzy system** that builds from combat (full-charge hits, kills, and form-specific actions)
- **Tiered upgrades** (tier 1, tier 2 with A/B branch choices, tier 3) purchased with Essence

**For detailed form documentation** including skills, upgrade paths, mechanics, and strategies, see the **[Fallen Wiki](https://github.com/koregous/Fallen/wiki)**.

**Quick form identities:**
- **Lycan:** Melee bleed with sustain. Fast, aggressive, heals from bleeding targets. Ultimate: Hunting Ground rampage.
- **Fiend:** Ranged fire damage. Mark enemies, summon imps, rain fire. Ultimate: Cataclysm blast.
- **Frostling:** Skate and chill. Build Chill stacks to freeze, then shatter for burst. Ultimate: Winter Storm.
- **Wraith:** Hit-and-run assassin. Backstabs, blinks, invisibility. Ultimate: Eclipse (chain backstabs).
- **Draugr:** Tank and retaliate. Bank damage taken, spend it back. Ultimate: Reckoning (invulnerable window + shockwave).
  - **Bone Maul slam:** a full-charge Maul hit with 8+ Grudge also slams the ground around the target (heavy slam at 16+), spending a little extra Grudge. The Grudge bar shows `SLAM` / `HEAVY SLAM` when the next hit will do it. Tune under `skills.grudge.slam-*`.
  - **Grave Slam (brace and slam):** cast to start charging, press again to release early. You are slowed and take 30% less damage; hits you take feed the slam instead of breaking it. Three stages (`stage-seconds`) make it bigger and harder, and stage 3 slows. The cooldown starts at the release.
- **Hollow:** Fragile summoner. Raise thrall minions from kills. Ultimate: Legion (empowered thralls).
- **Ghoul:** Patient poison. Stack Venom over time for escalating damage. Ultimate: Blight (poison zone).
- **Harpy:** Aerial diver. Double jump, hit harder from height, throw enemies and drop them. Ultimate: Skyfall.
## What is implemented
- Night comes from world time, per-night state persisted (relog cannot reset the switch window)
- First-night dialog, "ask every dusk", last-form auto-apply with switch / stay-human buttons, opt-out
- Essence form unlocks: free forms, tiered prices, the Forms screen and `/forms unlock`, locked forms shown with their price, existing players grandfathered
- Forms screen (paged, both modes), permanent-mode switch cost and cooldown, data-driven Upgrades tabs (paged past 7 forms)
- **Eight complete forms** with passives, signature weapons, three skills each, Frenzy systems, and tiered upgrades. See the [wiki](https://github.com/koregous/Fallen/wiki) for details.
- Switch window (config) that closes early when Essence is earned
- Combat loop (see below): Frenzy meter, kill chains, attack charge tracking, tier-1 upgrades with new effects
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
  hit on a Hexfire-marked enemy). Casting any skill spends all stacks: Savage Leap and Hexfire gain damage per stack, Hellcircle
  gains damage per pulse, Hunter's Howl heals you per stack (more the lower your health). Stacks fall off after `decay-seconds` without a gain. Shown in the action bar.
- **Hit chains** (`hit-chain:`): every full-charge hit on a valid target takes a little off each skill's cooldown (default 0.3-0.5 s). Spam-clicks do nothing. Kill chains stack on top.
- **Stagger** (`stagger:`): full-charge hits and direct skill hits fill a hidden poise bar. Break it and the target is slowed, weakened and takes +30% damage for 1.5 s, and you gain 1 Frenzy. Sparks warn at 60% poise; bosses are immune; a 4 s immunity follows so nothing is stun-locked.
- **Hit feedback** (`feedback:`): sound pitch rises with Frenzy, slash and sparks per full-charge hit, damage numbers only you can see, a quiet ping when a skill is ready.
- **Kill chains** (`kill-chain:`): every hostile kill takes seconds off the form's skill cooldowns and adds a Frenzy stack.
  A Fiend killing a marked enemy gets a Hexfire charge back immediately.
- **Tier 1 now changes the feel:** Savage Leap landing grants 2 Frenzy and a Speed burst; Hunter's Howl cows every hostile in range;
  Hexfire ignites and slows its target; Hellcircle erupts on cast and throws enemies into the air.
- Base skill numbers were raised and cooldowns shortened so skills carry weight in a fight (Savage Leap 8, Hexbolt 5, cooldowns 7-20s).
  All of it is in `config.yml`; `/forms admin reload` applies it.
- **Not in this plugin:** group spawns and elites at night. Fallen's AoE (Hunter's Howl, Hellcircle) needs packs
  to shine, so that has to be tuned there.

## Integration
- **Hooks for other plugins** (set at runtime, nothing else is required):
  - `FallenAPI.awardEssence(player, amount, reason)` (bosses, directives)
- Events: `FormChangeEvent`, `SkillCastEvent` (cancellable), `EssenceEarnEvent` (cancellable).
- Mobs count as hostile if they implement `Enemy`; add other ids to `targeting.extra-types`.

## Targeting: what skills can hit
Hostile mobs are always valid targets. Two switches in `config.yml` (`targeting:`, near the top) widen that, both **off** by default:

| Setting | Effect | Things to know |
|---|---|---|
| `targeting.players` | skills can hit other players | World **PvP must be on**. Creative / spectator players, NPCs and players on your scoreboard team are skipped. |
| `targeting.animals` | skills can hit untamed animals | Tamed pets and mounts are never hit. Minions (imps, Thralls) never pick players or animals on their own. |
| `targeting.extra-types` | extra entity ids, e.g. `[pig, villager]` | Lowercase ids without `minecraft:`. |

These switches also decide who counts for Frenzy, stagger and hit chains on your melee hits, not only who skills damage.

Change them without editing the file: `/forms admin targeting players on|off` and `/forms admin targeting animals on|off`. This applies at once and
rewrites only that line of `config.yml`, so your comments survive. `/forms admin targeting` shows the current state. The server log prints it on
startup and on reload, and warns if `players` is on while a world has PvP off.

`config.yml` is split in two: **Part 1 Essentials** (form mode, targeting, unlocks, UI, effects) at the top, **Part 2 Advanced** (combat systems, every skill's numbers) below.

## Class signatures (Class Signature Plan)
- **Frenzy is spent on hit, not on cast.** Skills receive a `FrenzyTicket` and `commit()` it when they land: a missed Savage Leap or a Hexfire that hits a wall keeps your stacks. Hunter's Howl, Hellcircle and ultimates commit on cast.
- Skills that land call `Session.grantFullCharge`, so the next swing is a full-charge hit.
- Fiends build Frenzy from range (`frenzy.fiend-sources`). Thresholds (`frenzy.thresholds`): 3 stacks = Lycan claw bleed / longer Hexfire marks; max = **Primed** (ultimate castable, cue + pulsing HUD star).
- **Skill 3 = ultimate**, config flag `skills.<id>.ultimate`, needs max Frenzy, refused casts cost nothing.
- **Hunting Ground** (Lycan): an anchored field. While you stand in it (buffs fade 1.5 s after you leave): +20% speed, +30% attack speed, 50% knockback resistance, 12% lifesteal, x1.25 claws, x2 Frenzy gain, stronger Savage Leap, and a sonic blast on Hunter's Howl. Enemies inside glow, bleed +50% and heal 25% less; allies get +10% speed. Bleed heal scales as if you were at least `ferocity-floor` wounded. No exhaustion.
- **Hunt** (Savage Leap tier 3): a landed Savage Leap chains up to 2 more leaps with no crouch, each a mini-slam (60% damage, +1 Frenzy each).
- **Cataclysm** (fiend): rooted channel with a shrinking telegraph, then a blast. Marked enemies take x1.5 and detonate on neighbours. More than 6 damage taken while channeling fizzles it (50% cooldown refund). Leaves burning ground.
- **Ember Step** (Hellcircle tier 3): recast within 4 s to teleport to the circle; no charge or cooldown used.
- A/B-specific numbers (Hunting Ground 20% lifesteal, Cataclysm radius/damage/ground) are separate `...-branch-a/-b` keys, because tier arrays cannot express a branch.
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
   push and Chill; Cold Snap shatters a frozen dummy; speed on snow/ice and the sprint trail (circle a mob); Storm follows you and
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
7. Kill chain: kill a hostile right after Savage Leap/Hexfire and watch the cooldown timers drop; kill a marked mob as Fiend for the refund.
8. Ultimates: Frenzy to max (Primed cue once), key 3 below max refuses without cooldown, Hunting Ground field/grace/cap and cleanup on death, relog, form change, dawn; Cataclysm telegraph, marked detonation, fizzle at 7+ damage; Ember Step window and blocked destinations; Hunt chain stops when no target is near.
9. Warblocks: confirm monster players can place and own them (no restriction by design).

## License
Fallen Source License (see `LICENSE`). You may modify and redistribute Fallen, but you must keep the name "Fallen" and the credit
"Fallen by koregous", and mark your changes as yours. This is a custom license, not an open-source one. Fallen bundles no third-party
code or assets.
