# Permanent forms, the Forms screen and switch cost (3 Dec 2026)

Replaces the old "Sigils and the Vendor" notes. Nothing here was compiled or run: the working environment has no Paper jar and no
network. The sources parse, the pure rules (`SwitchRules`, `UnlockRules`) pass `src/test/java/dev/fallen/core/SwitchRulesCheck.java`
(19 checks, plain `javac` + `java`, no framework), and every `plugin.xxx()` accessor was checked against `FallenPlugin`. Method bodies
that use Paper, Adventure or Brigadier were **not** type-checked. Build with `gradle build`, expect small compile fixes, then run the checklist.

## What it does
- `form.mode: permanent` (default): you carry your form all the time. No dusk, dawn, switch window or night check.
  `form.mode: night` is the lore mode (dusk choice, switch window, dawn). `/forms admin reload` applies a mode change at once.
- **Vendor and Sigils are retired.** Forms are unlocked and changed in the **Forms screen** (`/forms`).
- **First choice** is free (`!introSeen || form == null`). **Becoming human** and **re-selecting the current form** are free.
- **Changing form** (permanent mode) costs Essence by the *target* form's price tier: `switch.cost-by-tier: [5, 10, 15]`, paid from
  the pooled balance (worn form first, then the largest balance, `UnlockRules.plan`), then `switch.cooldown-seconds` (30).
  Not enough Essence: price and balance are shown, nothing changes. Night mode never charges for switching.
- **Unlocking** is the same Essence price as before (`unlock.tier-costs`). In the Forms screen the first click arms a locked form and
  a second click within 5 seconds buys it. If you cannot afford it the first click only shows the price and balance.
- **Forms screen:** 7 x 3 grid per page (21 forms), arrows at the bottom corners, icons from `Form.icon()`, tooltips from
  `messages.forms-*` and `messages.dialog-role-<id>`. A new form needs a `Form` entry, an icon and its strings.
- **Upgrades screen:** tabs are the forms you own (slots 1-7, arrows in slots 0 and 8 past 7 forms). The Essence tooltip is moved to
  slot 51 and shows the viewed form plus the pooled total. Permanent mode: slot 47 "Change form" opens the Forms screen. Night mode:
  slot 47 is still "Ask every dusk" and slot 46 opens the Forms screen.
- **Commands:** `/forms` = Forms screen, `/forms upgrades` and `/skills` = Upgrades screen. **Shift + F** still opens Upgrades.
- **First-join dialog (both modes):** permanent mode lists every form: owned forms are buttons, locked forms are plain text lines
  with role, price and "unlock it in /forms". Night mode keeps its "Unlock" buttons.
- **Night source:** `night.source: world` (default) or `covenant` (opt-in, needs FallenCovenant). `/time set night` and
  `/forms admin night on` work again with `world`.

## Decisions I made where the plan left a choice (change any of them)
- Shift + F stays on Upgrades; `/forms` and the "Change form" slot open Forms (the plan's proposal).
- Covenant night support is kept as an opt-in, not removed. Covenant's `FormService` is still registered whenever Covenant is installed.
- Switch cost numbers 5 / 10 / 15 and no charge in night mode (the plan's proposal).
- `/forms unlock <form>` is kept as a shortcut to the same code (no confirm click).
- `/forms upgrades` is new. The old `/skills` alias of `/forms` is now its own command that opens Upgrades, so it keeps its old meaning.
- `switch.first-choice-free` from the plan's config sketch is **not** a key: with `false` a new player with 0 Essence could never pick a
  form. The first choice is always free.
- Cooldown also applies to becoming human (it did for the Sigil of Humanity); only the first choice skips it.
- Old Sigils found in an inventory on join are removed and paid back as Essence (`switch.refund-legacy-sigils`, default true): the
  target form's switch price per sigil, credited to that form if owned, else to the first owned form; a Sigil of Humanity pays the
  cheapest price. Only the inventory is checked (not ender chests). `LegacySigils` can be deleted once nobody holds one.
- The first-join dialog now colours form buttons with `Form.color()` instead of per-button named colours (Wraith, Draugr, Hollow and
  Ghoul change shade slightly).
- Locked icons are the form's icon with a dark-grey "(locked)" name and no glint (an item cannot be dimmed).

## Left in place on purpose
- Old player files still load: `Session.sigilReadyAt` was renamed `switchReadyAt`, but it was runtime-only. Nothing persisted changed.
- `vendors.yml` in the plugin folder is no longer read; delete it. Vendor entities were never saved to chunks, so none remain.
- Old `config.yml` files: the `sigil:` / `vendor:` blocks and their strings are simply ignored. A missing `switch:` block or
  `night.source` falls back to the defaults above. Delete or regenerate `config.yml` to see the new strings, otherwise the new
  `forms-*` / `switch-*` messages show as their raw key.

## Test checklist
- [ ] `gradle build` and a clean boot; startup log shows "Fallen by koregous" first and a "Night source: ..." line.
- [ ] Unlock by clicking an icon: first click arms, second confirms, balance drops by the tier price; short on Essence: price and balance shown, nothing spent.
- [ ] Switch to an owned form (permanent): charged by target tier, cooldown holds, becoming human is free, re-selecting the current form is free.
- [ ] Not enough Essence for a switch: price and balance shown, nothing changes.
- [ ] Pooled payment takes the worn form's Essence first, then the largest other balance.
- [ ] More than 21 forms in a test list: the Forms screen pages. More than 7 owned forms: the Upgrades tabs page.
- [ ] First-join dialog lists every form; locked ones are not clickable; only the free forms can be picked.
- [ ] `night.source: world`: `/time set night` and `/forms admin night on` start night; `/time set day` ends it (with `form.mode: night`).
- [ ] Night mode: dusk dialog, switch window, unlock buttons and `/forms unlock` work. No vendor, no sigils, no switch charge.
- [ ] Relog, death (keepInventory on and off) and restart keep form, unlocks and Essence.
- [ ] `/forms admin reset <you>` goes back to human and re-offers the free first choice.
- [ ] A leftover Sigil in the inventory on join becomes Essence once, with the `legacy-sigil-refund` message.
- [ ] `/skills` and Shift + F open Upgrades; `/forms` opens Forms; the two screens link to each other.
- [ ] `grep -ri "vendor\|sigil\|adversary" src README.md` returns only `LegacySigils` and its message.
