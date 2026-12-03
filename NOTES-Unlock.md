# Essence form unlocks (2026-11-15)

Nothing here was run on a server: this environment has no Paper jar. The pure pricing rules (`UnlockRules`) were compiled and
tested on their own (15 checks pass); every other file was only parse-checked, so build it with `gradle build` first.

## What it does
- Free forms (`unlock.free`, default `werewolf` and `fiend`) are always open. Every other monster form is bought once.
- Price = `unlock.tier-costs[tier]`, with the tier per form in `unlock.tiers` (a form not listed is tier 2).
- Paid in Essence from any form the player owns: the current form first, then the rest, largest balance first.
- Existing players keep every form they used (chosen form, Essence in it, or an upgraded skill). Checked on join.
- Admin: `/forms admin unlock <player> <form>` grants one; `/forms admin setform` also unlocks.

## Files
New: `core/UnlockRules.java` (pure), `core/UnlockService.java`.
Changed: `model/PlayerData.java` (`unlocked` set), `FallenPlugin.java`, `core/FormManager.java`, `ui/ChoiceUi.java`,
`ui/DialogChoiceUi.java`, `command/FallenCommand.java`, `resources/config.yml`, `README.md`.

## My guesses, please check
- Free forms are Lycan and Fiend (you said "the starter form"; one free form would make the first choice no choice).
- Tiers: Lycan/Fiend 1, Frostling/Ghoul/Draugr 2, Wraith/Hollow 3. A kill gives about 0.7 Essence on average
  (35% chance, 1-3 each), so 40 / 90 / 160 is roughly 60 / 130 / 230 kills. Tune from real earn rates.
- Which Essence pays: any owned form's. The alternative (a separate unlock pool) was not built.

## Update (3 Dec 2026): the Forms screen
Unlocking now happens by clicking a locked form in the Forms screen (`/forms`): first click arms it, a second click within 5 seconds
pays. `/forms unlock <form>` is kept as a shortcut (no confirm). The Vendor no longer sells unlocks. See `NOTES-Permanent.md`.

## Test checklist
- [ ] New player, first join: the dialog shows 2 open forms; the locked ones are text lines with role and price (permanent mode) or "Unlock" buttons (night mode).
- [ ] Player with Essence: click a locked form twice in `/forms`; the worn form's Essence is charged first, then the others; `/forms status` shows the right balance.
- [ ] Not enough Essence: price and balance shown in the action bar, nothing is armed or spent. `/forms unlock <form>` says the same in chat.
- [ ] Unlock during a pending night-mode choice: the choice dialog reopens with the new form open.
- [ ] Existing player (before this build): every form they used is still open after joining; others show as locked.
- [ ] `unlock.enabled: false`: all forms open, no locked text, no locked icons.
- [ ] `/forms admin unlock <player> <form>` and `/forms admin setform` grant a form; clicking it in `/forms` works afterwards.
- [ ] Chat fallback (`ui.use-dialog: false`): descriptions show the locked suffix; permanent mode adds the "unlock in /forms" hint.
- [ ] Quit and rejoin after buying: still unlocked (data saved).
