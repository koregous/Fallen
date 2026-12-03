# Fallen: open items and fixes

Status as of 3 Dec 2026, version 1.7.2. The Vendor and Sigils were retired and replaced by the Forms screen (section 9); the Lycan redesign (Ferocity, Gorge, Rend, Howl) is covered below.

## Where things stand

The fix pass below is **not compiled or run** (no Paper jar and no network in the working environment). All sources parse cleanly; nothing else was verified. Build it first, then work through what is still open.

## 1. Must fix or verify before release

- [ ] **Build and boot.** Run `gradle build`, start a Paper 26.2 server, and watch the log for errors on enable. Expect compile errors to be possible in any code written without the API.
- [x] **Gorge probably does nothing (Lycan). Fixed in code, needs the in-game test.** Recent Minecraft clamps `setAbsorptionAmount` to the `MAX_ABSORPTION` attribute, which defaults to 0, and `PassiveEffects` never sets it. Test: get hurt, then heal past full on a bleeding dummy. No yellow hearts means it is broken. Fix applied: `PassiveEffects` adds a `MAX_ABSORPTION` modifier equal to the Gorge cap when granting, and removes it when Gorge fades, is cleared, or the form is removed. Still run the test above.
- [x] **Startup credit line.** It was missing. `FallenPlugin.onEnable` now logs "Fallen by koregous" first thing. Confirm it shows in the log.
- [ ] **Run the checklist in `NOTES-Permanent.md`** (Forms screen, switch cost, unlock by click, night source, pinned night, mode switch and reload, relog/death/restart).

## 2. Lycan: flagged issues

- [x] **Rend can lose the bleed on a cancelled hit.** Fixed: `BleedManager.consume` now returns a snapshot and `CombatListener.onRendSettled` (MONITOR, sees cancelled hits) restores the bleed and the Rend counter if the hit ends cancelled. Original problem: The bleed is consumed in the pre-hit handler. If another plugin cancels the hit afterward, the bleed is gone, the counter resets, and no Rend damage happens. Fix: consume in the damage handler that applies the hit, or restore the bleed if the event ends cancelled.
- [x] **Bleed damage only ratchets up.** Fixed: each bleed keeps its sources separately with their own timers and pulses for the strongest one still running, so a Pounce bleed falls back to the claw bleed when it ends. Original problem: `BleedManager.apply` keeps the highest damage per pulse. After a Pounce or a 3+ Frenzy bleed (1.0 per pulse), later claw bleed keeps that damage while you keep hitting. `rend-max-damage` caps the burst only. Decide whether bleeds should keep separate sources or decay back.
- [ ] **Pounce bleed now ignores armor. Decision for you, code unchanged.** It moved from a normal skill hit to `BleedManager`. Confirm that is intended.
- [x] **`ferocity-floor` does not touch Blood Moon lifesteal.** Accepted as is (lifesteal is a flat share of damage dealt). The config comment now says so. Say if you want the floor applied to it instead.
- [ ] **`bleed-heal-cap` never binds. Left as a safety net for config changes; lower it or set 0 if you prefer.** The cap is 4.0 but the maximum heal is 3.0 at default settings.
- [x] **Hard-coded text.** The description now says "every few full-charge hits" and the floating text comes from `messages.rend-text`.
- [ ] **Howl ally default. Config decision, unchanged.** `skills.howl.ally-fallback: all` buffs and heals every nearby player. Fine for PvE; set `team` or register an `AllyProvider` if players can fight each other.

## 3. Balance (needs testing, not code)

- [ ] **Blood Moon sustain.** My rough estimate is 6 to 7 HP per second against a bleeding mob (about 1.7 hits/s, 3 to 4 HP per hit), before Gorge. Measure it on the `DummyManager` at full health, at 20% health and during Blood Moon, then tune `bleed-heal-*`, `lifesteal`, `ferocity-floor` and `blood-moon-gorge-cap`.
- [ ] **Pull the Ferocity curve into a pure function** and unit-test it like `UnlockRules` (full health gives min, 25% health gives max, floor applies in Blood Moon, cap respected).

## 4. Not built yet

- [x] **Wandering vendor, warden guard, `/forms vendor ...` and the FallenRealm claim check for wandering spawns.** Dropped with the Vendor (3 Dec 2026). Nothing to build.
- [ ] **Fortification: change `depend` to `softdepend`.** Lives in that other repo and has not been touched.
- [ ] **Parity pass on the other forms.** Only Wraith and Fiend feel showcase-ready. For Frostling, Draugr, Hollow and Ghoul, answer: what is the loop, where is the skill, what beats it, what does doing it well pay out? Hollow Thrall AI and the Ghoul's potion and food restrictions deserve the closest look.

## 5. Permanent mode: decisions to review

- A missing `form.mode` key means **permanent**, so an old `config.yml` flips to permanent on upgrade. Set `night` to keep the lore mode.
- The free first choice is `!introSeen || form == null`, so someone who chose "Stay human tonight" is not stuck as human.
- `CovenantNightListener` returns early on dawn, but night start still advances the stored night id so switching back to night mode cannot resume an old night. With `night.source: world` both Covenant handlers do nothing and `tickClock()` advances the id.
- The boss bar shows the current form's Essence, not the pooled total the Forms screen spends from.
- The Vendor, Sigils and `vendors.yml` are gone (see `NOTES-Permanent.md`). Leftover Sigils are refunded as Essence on join.

## 6. Publishing (Modrinth and X)

- [ ] **Fix the wording.** Players keep their own skin, so replace "become a monster", "transform" and "turns players into" with form-based language. Owner's preferred framing: players slowly drift toward gaining a monster's abilities rather than becoming a monster. Not done yet; do it after the code items above.
- [ ] **LibsDisguises line.** Confirm what the plugin still does with it; if nothing visual, remove "disguises for forms" from the description.
- [ ] **Unverified claims in the draft description:** the Java requirement and the "keys 1-5" skill-mode line were taken from the config text, not a running server.
- [ ] **Loaders:** keep Paper only. Purpur is untested (note it or uncheck it). Leave Folia, Spigot, Bukkit and proxies unchecked.
- [ ] **License fields:** name `Fallen Source License`, and a public URL to the `LICENSE` file.
- [ ] **Third-party distribution:** allowed by the license, so leave it on; say "download from Modrinth" in the description.
- [ ] **Showcase clip** of Wraith and Fiend for the X post, with one or two tags (`#Minecraft`, `#PaperMC`).

## 7. Housekeeping

- `.gitignore` excludes `NOTES-*.md`, so notes files need `git add -f` to be tracked.
- Apply `fallen-open-items.patch` with `git apply` from the project root.

## 8. Newly flagged: gameplay and UX

### 8.1 The form-choice dialog reads like a wall of text

- [ ] **Problem.** `DialogChoiceUi.show` prints all seven form descriptions as body text (about 1,160 characters), plus the intro, plus the controls paragraph on first show (about 1,450 characters in total). Locked forms add a price suffix to each line. In night mode the dialog is then followed by the `pending` line and a row of chat buttons every dusk, so the same choice appears twice.
- [x] **Fix (recommended), done.** Body is one line, each button reads `Form · Role` (`messages.dialog-role-<id>`), the long description is the tooltip, controls go out once as their own chat message on first show, and the chat buttons only follow if the dialog fails to open. Not seen on screen yet. Plan was: keep the body to one line. Make each button the form name plus a short role (for example "Wraith · Assassin"), and move the long description into the button tooltip so it only shows on hover. Show the controls once, on first join, as a separate message or a "How to play" button. Send the chat fallback only if the dialog fails to open.
- [ ] **Suggested one-line taglines:**
  - Lycan: Melee. Bleed enemies and heal by hitting them.
  - Fiend: Ranged. Fire curses and area control. Low health.
  - Frostling: Control. Slow enemies, then burst them.
  - Wraith: Assassin. Blink, cloak and backstab.
  - Draugr: Tank. Turn damage taken into damage dealt.
  - Hollow: Summoner. Every kill raises a Thrall.
  - Ghoul: Poison. Stack venom and win long fights.
- [x] **Later option, built (3 Dec 2026): the Forms screen** (`/forms`, `ui/FormsMenu.java`): one icon per form from `Form.icon()`, coloured name, role line, price or switch cost in the tooltip, locked forms dim with their price, paged past 21 forms.

* **Where:** `DialogChoiceUi.show` and `button`, `ChoiceUi.show` and `chat`, the `dialog-*` strings in `config.yml`.
* **Done when:** the dialog fits one screen at the default GUI scale and the details appear on hover (needs a look in game).

### 8.2 Wraith cloak does not hide held items

- [ ] **What the code did.** `WraithManager.startCloak` applied Invisibility and sent each viewer a fake equipment packet for the four armor slots only. Main hand and off hand were never included, and the server re-sent the real items on change, so armor and a held sword stayed visible.
- [x] **Decision: vanish. Note: the code and `wraith-vanish.patch` were not in the upload, so this pass implemented it.** Fake equipment packets did not work, so that code is removed. While cloaked, the Wraith is hidden from every other player with `hideEntity`, and shown again with `showEntity` when the cloak ends (`WraithManager.vanish` and `reveal`). Invisibility stays for the Wraith's own view. Now in `WraithManager`, **not yet tested in game**.
- [ ] **Cases handled.** The hide is re-applied every 5 ticks, which covers players who join, respawn or change world mid-cloak (they may see the Wraith for up to a quarter of a second). The reveal runs through `breakCloak`, which death, quit, form change and plugin disable already reach via `abort`. The cloak's smoke particles are now sent to the Wraith only, so they no longer show other players where the Wraith is.
- [ ] **Config:** `skills.hollow_cloak.hide-armor` is replaced by `skills.hollow_cloak.vanish: true`. The README line is updated.
- [x] **Verified by reading the code (3 Dec 2026): working as designed.** `WraithManager.startCloak` calls `hideEntity` on every other player and repeats it every 5 ticks, so other players see nothing, armor and held items included. The cloaked player only has Invisibility for their own view, which hides the skin but not armor or items, and the server cannot change the local client's own equipment: seeing your own armor in third person is expected. Still run the two-client check.

* **Watch out for:** a hidden player can still be hit and can still hit, floating damage text and particles may reveal position, and allies cannot see them either. Test with two clients.

### 8.3 Draugr Grudge scales too hard with armor

- **Answer to the question:** yes. `EntityDamageEvent.getDamage()` is the damage before armor and resistance, and `getFinalDamage()` is what is left after them. The code uses only the second one.
- **Where it happens (`DraugrManager`):**
  - `onHurt` banks `getFinalDamage() × grudge-per-damage`, capped by `per-hit-cap` (6). More armor means less Grudge.
  - Frenzy from taking hits is `(int)(damage ÷ damage-per-frenzy)` with `damage-per-frenzy: 4` on the same after-armor number. Any hit under 4 gives no Frenzy and the fraction is thrown away, so an armored Draugr barely builds Frenzy for its ultimate.
  - `modifyIncoming` stores `lastRawDamage = getFinalDamage()`. The name and the config comment say "raw (unreduced)", but it is already after armor, so Reckoning banks less than it claims.

* [x] **Fix, done (needs testing).** New key `skills.grudge.armor-grudge-share`, default 0.7 rather than the 0.5 suggested: for a hit of 3 reduced to 1.1 by armor, 0.5 banks about 68% of the bare-hit Grudge and 0.7 about 81%, which fits the 25% target. Plan was: In `modifyIncoming` (HIGH priority, before the Bonewall or Reckoning call `setDamage`) store the base damage from `getDamage()`. Then bank `gain = final + (base − final) × armor-grudge-share`. A share of about 0.5 lets armor help without letting it erase Grudge. Use the base damage for Frenzy too, with a running fraction instead of `(int)` truncation.
* [x] **`lastRawDamage`** is now truly raw (`getDamage()`); a new `lastArmoredDamage` holds the after-armor value.
* [x] **Check the fade.** No change needed: every banked hit refreshes `grudgeAt`, so the decay already waits while the Draugr keeps taking hits. Original note: Armored players bank less and the bank then decays after `decay-delay-seconds`. Consider holding the decay while the Draugr is still taking hits.

- **Avoid** banking base damage with no armor term at all: armor would then be a pure bonus and a fully armored Draugr becomes too strong.
- **Done when:** the same hit banks similar Grudge (within about 25%) with and without armor, and an armored Draugr can still reach full Frenzy in a normal fight.

### 8.4 The Vendor never spawns by itself

- [x] **Closed (3 Dec 2026).** The Vendor was retired, so there is nothing to spawn. The wandering-vendor warning on enable was removed with it.


## 9. Forms screen, Vendor retirement and night source (3 Dec 2026)

Built from `Fallen_plan_forms_gui_and_cleanup.md`, stages 1 to 5, **unbuilt and untested** against the Paper API. Details and the test checklist: `NOTES-Permanent.md`.

Open items:
- [ ] **Shift + F.** Kept on Upgrades; Forms opens from `/forms` and the "Change form" slot. Swap them if you prefer.
- [ ] **FallenCovenant night support.** Kept as an opt-in (`night.source: covenant`). Remove `CovenantNightListener`, the night branch in `NightClock` and `CovenantBridge.isNight` if Covenant is dropped; the `FormService` registration is separate.
- [ ] **Switch-cost numbers.** 5 / 10 / 15 Essence for tiers 1 / 2 / 3, 30 s cooldown. Tune from play. If players swap per fight, raise the cooldown before the cost.
- [ ] **Night mode switch charge.** None (the switch window already limits swaps).
- [ ] **`/forms unlock <form>`.** Kept as a shortcut to the same code, with no confirm click.
- [ ] **Optional, not built:** open the switch window right after a fresh unlock in night mode (a form unlocked mid-night can only be used at the next dusk or inside an open window).
- [ ] **Optional, not built:** stash and restore the Wraith's own armor during the cloak (risk: lost items on crash or quit).
- [ ] **`LegacySigils`** can be deleted once nobody holds an old Sigil.