# Design: Spell Loadout Presets (1.6.0)

**Date:** 2026-12-09
**Branch:** `feature/spell-presets` (from `develop` at v1.5.1)
**Applies to:** both projects — `1.21.1 neoforge` first, then `1.20.1 forge+neoforge`.

## Why

Players want several spell loadouts ready — fire for one fight, healing for another, a dungeon set,
a PvP set — and to change the whole installed loadout at once when the situation changes, including
in the middle of a fight. Today there is one loadout, rebuilt spell by spell.

## Goals

- A **preset** is a saved loadout: the installed spells, their levels and their order (the order is
  the spell wheel order). Each player has an ordered **list of up to 8** presets, each with a name.
  The player can **reorder** the list; the quick swap wheel shows presets in list order. Deleting a
  preset closes the gap; "Save current as new" adds to the end.
- **Swap in the codex:** the Installed tab gets a preset button that opens a small list of presets;
  clicking a name replaces the whole installed loadout with that preset at once.
- **Quick swap wheel:** an optional key binding (`Quick swap preset`, **unbound by default**, set in
  Minecraft's Controls screen). Holding it shows a radial wheel of preset names over the game, like
  Iron's spell wheel; the player can keep moving with WASD, points the mouse at a name, and releasing
  the key swaps to that preset.
- Presets are saved only when the player presses **Save**: new or overwrite, with a name. Rename,
  delete and reorder are available. Changing the loadout afterwards never edits a preset by itself.
  Saving an empty loadout is refused (a preset with no spells could never be swapped to).

## Non-goals

- No editing a preset's spells except by building the loadout and saving it.
- No sharing presets between players, no import/export.
- No change to how single installs, slot costs, teaching or learning work.

## Anti-goals

- A swap must never leave a half-applied loadout: it is all or nothing (apart from skipped unlearned
  spells, below).
- Choosing in the quick swap wheel must not stop the player moving.

## Rules

### Time

- If the world's `nmsSpellInstallTakesTime` is off: a swap is instant.
- If it is on: a swap takes `nmsSpellInstallTimeTicks` × the number of spells in the preset that are
  **not already installed**. Re-ordering and level changes of spells already installed cost nothing,
  so swapping between similar presets is quick; a swap with nothing new is instant.
- New game rule **`nmsPresetSwapTakesTime`** (default `true`). `false` makes every swap instant
  even while single installs take time.
- While a timed swap runs, the current loadout stays installed and castable; when the timer ends the
  whole loadout is replaced at once. The swap shows a progress bar on the Installed tab's preset bar
  and can be cancelled (existing Cancel). Only one task at a time: a swap is refused while learning,
  installing, teaching or another swap is running, as today.

### Checks (server is authority; checked when the swap starts and again when it finishes)

- **What is applied:** the preset's entries minus spells the player no longer knows or has not
  unlocked (skipped, and the player is told which), at their saved levels clamped to what the player
  can install now. Every check and the swap time use this applied set, not the preset as saved. If
  nothing would be applied, the swap is refused and the loadout is left alone.
- **Slots** (when `enableSpellSlots` is on): the applied set's total cost must fit the budget; if it
  does not, the swap is refused with a reason and nothing changes. At finish, if it no longer fits,
  the swap is cancelled with a message, as for a timed install.
- **Teaching lock:** while `nmsSpellTeachLocksCodex` blocks the codex, swapping (from the codex or
  the wheel) and saving/renaming/deleting presets are refused.
- A swap also updates each applied spell's chosen level to the preset's level.
- **Iron's spell selection after a swap:** keep the same selected position; if the new loadout is
  shorter than that position, select its last spell.

## Player data

A new per-player store, saved and kept on death: an ordered list of up to 8 presets, each
`{ name (1–24 chars), entries: [ { spell id, level } ... ] }` in loadout order (at least one entry). Spells learned before 1.6.0 are unaffected; a player with no presets sees an empty bar.

## Screens

### Installed tab preset bar and quick list

```
[Installed] [Learned] [Learn] [Teach]
[Preset: Fire ▾]                 [Presets…]
Slots 4 / 10
 ▣ ▣ ▣ ▣
        ┌─────────────────┐
        │ ▲▼  Fire      ← │   ← the last preset swapped to
        │ ▲▼  Heal        │
        │ ▲▼  Dungeon     │
        │ ▲▼  PvP         │
        └─────────────────┘
```

- The bar has one selector button, `Preset: <name> ▾` (the last preset swapped to, or "Presets"
  when none has been used yet), and `Presets…`.
- Pressing the selector opens a **small window** anchored under it: the list of presets in order.
  **Clicking a name swaps to that preset at once** and closes the window — there is no separate
  Swap button. A name that would be refused right now (slots, task running, teaching lock, nothing
  to apply) is greyed, with the reason on hover. `▲`/`▼` in front of each name move it up or down;
  this order is the quick swap wheel's order. The last preset swapped to is marked `←`. Clicking
  outside the window or Escape closes it.
- `Presets…` opens the management popup (themed like the other popups): **Save current as new**,
  **Overwrite with current**, **Rename**, **Delete**, with each preset's loadout shown as icons.
  Naming uses a text box; the default name is "Preset N".
- With no presets the selector reads "No presets" and the window says to use `Presets…` to save one.
- In the book style the same bar sits under the tabs, drawn in ink, and the window uses the
  parchment theme.
- The "last preset swapped to" is stored with the presets (it follows the preset through reorders
  and renames, and is cleared when that preset is deleted).

### Quick swap wheel (HUD overlay)

```
          [Fire]
 [Heal]      ●      [Dungeon]
          [PvP]
```

- Pressing and holding the key (with no screen open) shows the wheel: up to 8 slices with preset
  names; the mouse is released so the player can point while still moving; the slice under the
  pointer is highlighted. Releasing the key swaps to that preset (or does nothing if the pointer is in
  the centre). The mouse is grabbed again afterwards.
- With no presets, holding the key shows a short "No presets saved" hint instead.
- The swap from the wheel follows every rule above (time, slots, lock); a refusal shows in the action
  bar.

## Network and versions

New payloads: save/overwrite, rename, delete, swap (to server) and the preset list sync (to client).
The running swap is a new task kind on the existing task sync. Protocol version goes from `"4"` to
`"5"`. Both projects become **1.6.0**, with a CHANGELOG entry.

## Testing

Automated (pure logic, unit-tested): swap cost in ticks (only new spells count), the slot fit for a
whole preset, which entries are applied/skipped, name validation and the 8-preset cap.

In game, both versions, both UI styles: save/overwrite/rename/delete; swap instant and timed (only
new spells cost time; cancel; finishing replaces the loadout at once); `nmsPresetSwapTakesTime false`;
refused when slots do not fit and when another task runs; unlearned spell skipped with a message;
teaching lock refuses; quick swap key unbound by default, binding it in Controls, wheel shows names,
moving while choosing, release swaps, centre does nothing; presets survive relog and death.

## Constraints

- 1.20.1 is loaded alongside TCOE Core, whose mixin targets `BookCodexScreen.controlsFor(Row,int,int,int)`
  and the `CodexController.Tab` enum: both must keep their exact signatures/values (adding the preset
  bar must not rename, remove or reorder them), or the game crashes at launch.

## Left to the builder

Exact pixel layout of the bar, popup and wheel; message wording; how the swap task stores which
preset it applies; the wheel's slice geometry and dead-zone size.
