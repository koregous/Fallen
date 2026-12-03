# Permanent forms, Sigils and the Vendor (2026-12-01)

Nothing here was compiled or run: this environment has no Paper jar and no network. All sources parse, and the only
unresolved symbols are Paper / Adventure / Brigadier classes (checked by diffing javac's errors against the previous
commit). The pure spending rules were tested on their own (11 checks pass). Build with `gradle build`, then run the
checklist below.

## What it does
- `form.mode: permanent` (default): you carry your form all the time. No dusk, dawn, switch window or night check. Works
  under a pinned night. `form.mode: night` is the old behaviour. `/forms admin reload` applies a mode change at
  once (all effects removed, everyone re-synced) and tells the sender `mode-changed`.
- First choice is free (only Lycan/Fiend unless more are unlocked). After that, changing form costs one Sigil of the
  target form: right-click it, or `/forms choose <form>` with one in the inventory. Cooldown `sigil.cooldown-seconds`.
- `human` is a storable form in this mode (Sigil of Humanity).
- Vendor: a fixed vendor (`/forms vendor set`, saved in `vendors.yml`) sells form unlocks, Sigils and the Sigil of Humanity
  for Essence, paid from the form you wear first, then largest balance.
- `/forms unlock` redirects to the vendor. The upgrade screen's "Ask every dusk" slot becomes "Change form".

## Phases
1. Mode switch and permanent core: done. 2. Sigils: done. 3. Essence shop and fixed vendor: done.
4. Wandering vendor and warden guard: **not built**. It says to copy Fortification's spawn/follow/announce/cleanup, and
   Fortification is not in the zip. The config keys (`vendor.wandering.*`, `guard*`) and strings (`vendor-arrive-*`,
   `vendor-leave`, `vendor-where-active`, `vendor-spawned`, `vendor-skip`) are already in `config.yml`; `vendor.mode`
   `wandering`/`both` currently only enables the fixed vendor. `/forms vendor spawn|despawn` do not exist yet.
5. Polish: `UpgradeMenu` "Change form", `/forms vendor` and `status`, docs: done. Fortification `depend` -> `softdepend`
   is in that other repo and is untouched.

## Decisions you may want to change
- **Missing `form.mode` key means permanent**, so an old `config.yml` flips to permanent on upgrade. Set `night` to keep the
  old behaviour. New message keys fall back to the jar's text, so an old `messages:` block still works.
- **"First choice" = `!introSeen || form == null`**, not just `!introSeen`. Someone who picked "Stay human tonight" on
  their first night has `introSeen` but no form, and would otherwise be stuck as human with no Essence to buy a Sigil.
- **`CovenantNightListener`**: the dawn event returns early in permanent mode as asked. The night-start event still
  advances the stored night id (pure bookkeeping), otherwise switching back to `night` could resume an old night.
- **`tick()`** only maintains players in enabled worlds, but still calls `sync()` for someone who left to a disabled world
  so their effects come off.
- `opt-out` still means "do not transform" in permanent mode (`sync` checks it).
- Boss bar shows the *current form's* Essence, not the pooled total the shop spends from.
- The vendor is a Wandering Trader with no AI, invulnerable, and **not persistent**: it is never saved with the chunk, so a
  crash cannot leave an orphan. It is respawned when its chunk's entities load; any tagged duplicate or stray is removed.
- Added one string, `sigil-name-human` ("Sigil of Humanity"), for the item name. `vendor-greeting` is sent to chat on open.
- Sigil use is blocked on interactable blocks (chests, doors) unless sneaking, so holding one does not stop you opening things.

## Test checklist
- [ ] Pinned night (`/time set night` and a daylight-cycle lock): form persists through every fake dawn; boss bar shows form and Essence, no countdown.
- [ ] `form.mode: night` + `/forms admin reload`: dusk/dawn flow is back. Back to `permanent`: forms return, no leftovers.
- [ ] Relog, death (keepInventory on and off) and server restart keep the form and the sigils.
- [ ] New player: dialog lists only owned forms, no human button; picking one is free and sticks.
- [ ] Sigil: consumed once, cooldown holds, wrong-form and already-that-form messages, no use in `night` mode.
- [ ] `/forms vendor give <you> frostling 2` then `/forms admin unlock <you> frostling`, then use one.
- [ ] Shop: buying spends the worn form's Essence first; short on Essence changes nothing; full inventory drops the sigil.
- [ ] `/forms vendor set` here, relog and restart: exactly one vendor; `remove` clears it; no vendor when `vendor.enabled: false`.
- [ ] Right-click the vendor opens the shop, not the vanilla trade screen; it cannot be hurt, even in creative.
- [ ] `/forms admin reset <you>` goes back to human and re-offers the free first choice.
