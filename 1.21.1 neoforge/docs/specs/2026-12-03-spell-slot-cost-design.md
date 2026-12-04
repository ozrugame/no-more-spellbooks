# Design: Spell Slot Cost and the Spell Slots Attribute (1.5.0)

**Date:** 2026-12-03
**Branch:** `feature/spell-icon-grid` (ships with the icon grid codex in 1.5.0)
**Applies to:** both projects — `1.21.1 neoforge` first, then `1.20.1 forge+neoforge`.
**Companion:** `2026-12-03-spell-icon-grid-design.md`.

## Why

Modpack makers want the loadout to be a budget rather than a head count: a strong spell should take
more room than a weak one, and its cost may grow with its level. They also want the budget itself
to be something gear, potions, quests or commands can change for one player during play, without
a reload. Today the only limit is a world-wide count, the same for every player.

## Goals

- Each spell has a **slot cost**: either one cost for every level, or a cost per level range.
  Spells a pack does not list cost **1**, so without a pack, slots behave like the old count.
- Each player has a **slot budget**: a new attribute, **`nomorespellbooks:spell_slots`**, that
  items, curios, effects and `/attribute` can change at any time.
- The installed spells' total cost must fit the budget when installing or raising a level.

## Non-goals

- No per-player override files, no commands of our own: `/attribute` and attribute modifiers are
  the interface.
- No change to learning, teaching, timing or ink rules.

## Anti-goals

- Nothing a player installed ever disappears or stops working on its own because the budget fell.

## The game rule goes away

`nmsMaxInstalledSpells` is removed from both projects. **Upgrade note:** a world that had set it
loses that limit on 1.5.0 (the game no longer reads an unregistered rule); the pack or server sets
`defaultSpellSlots` (below) instead. The CHANGELOG says this prominently.

## The budget

- **Switch**: a new common-config value **`enableSpellSlots`** (default `false`). While it is
  off, there is no limit at all: the attribute, the cost table and the slot line are ignored and
  hidden, and any number of spells can be installed. Pack makers turn it on to use slots. A change
  to the config while the server runs is re-synced to every player (config reload event).
- **Attribute** `nomorespellbooks:spell_slots`: ranged, default `0`, min `0`, max `1024`, synced to
  the owning client, registered on players.
- **Server default**: a new common-config value **`defaultSpellSlots`** (default `10`). The first
  time a player joins a world on 1.5.0 or later, their attribute **base** is set to this value and a
  marker is saved on the player so it is never applied again — later `/attribute ... base set` and
  config changes do not overwrite players who already joined. (Changing the config affects new
  players only; the CHANGELOG says how to reset existing players with `/attribute`.)
- **Budget** (only while `enableSpellSlots` is on) = the attribute's current value (base plus
  modifiers), rounded down, never below 0. **`0` means zero slots**: nothing with a cost above 0 can
  be installed. There is no "unlimited" value; unlimited is `enableSpellSlots = false`.
- **Respawn**: vanilla resets attribute base values on respawn, so the clone handler copies the
  base from the old player (the marker is copied too).

### When the budget falls below what is installed

Installed spells stay installed and castable. Until the total fits again, the player cannot
install another spell or raise a level that would raise the total; lowering levels, reordering and
uninstalling stay allowed. The slot count line shows the overflow (e.g. `Slots 7 / 5`, in the
warning colour).

## The cost table (datapack)

Same mechanism as the learn-time table (`nms_spell_times`): world data, shipped with packs,
reloaded by `/reload`, later packs win per spell id, synced to clients.

`data/<namespace>/nms_spell_costs/*.json`:

```json
{ "values": {
  "irons_spellbooks:fireball":    { "cost": 2 },
  "irons_spellbooks:blood_slash": { "costs": { "1": 1, "4": 2, "7": 3 } }
} }
```

- `cost`: the same cost at every level.
- `costs`: level → cost; each key is the first level of a range, which lasts until the next key.
  Above the last key, the last cost applies; **below the first key, the cost is 1**.
- An entry with both: `costs` wins. Costs are whole numbers ≥ 0 (0 = free). Invalid entries are
  logged and skipped; the spell keeps cost 1.
- The mod ships no cost file of its own (every spell costs 1 by default).

## Where cost is checked (server is authority, only while `enableSpellSlots` is on)

- **Install** (button or drag, at the chosen level): `used + cost(spell, level) <= budget`.
- **Timed install**: while the install task runs, its cost counts as used (so the client and
  server checks see it). When it finishes, the fit is checked again; if it no longer fits (an item
  came off, a potion ran out, `/reload` raised costs), the install is cancelled with a refusal
  message and the time is lost. It is never silently dropped.
- **Level change** on an installed spell: allowed if the new total fits, or if it does not raise
  the total.
- **Teaching, learning** are unaffected (they do not install).
- Refusals answer with one message naming the numbers (e.g. `Not enough spell slots: needs 2,
  3 free.`; wording builder's call). The client pre-checks the same rule for the footer line and
  greyed buttons.

## What the player sees (in the icon grid codex)

- Installed tab: `Slots used / budget` line while slots are enabled (overflow in warning colour).
  Nothing shown while they are off.
- Detail popups (Installed and Learned): a `Slot cost: n` line for the level shown, updating with
  `-`/`+`; Install and `+` grey out when the result would not fit.
- Drop on the Installed tab that would not fit: refused with the footer reason.

## Code shape

- **`logic/SlotCost`** (new, pure): cost for a level from an entry (flat or ranges, defaults),
  total for a loadout, and the fit rules (install, level change, overflow) — unit-tested.
- **`data/SpellCosts`** + reload listener, mirroring `SpellTimes` / `SpellTimesReload`; synced in
  the settings sync payload next to the times table.
- **Attribute registration** for players in both loaders; join handler applying
  `defaultSpellSlots` once, with the marker saved on the player.
- `NmsServerHandler` install and set-level paths switch from the game-rule count check to the slot
  check. `NmsGameRules.MAX_INSTALLED`, its reader and its sync field are removed.
- The registrar/protocol version bump from the icon grid design covers these sync changes too.

## Testing

Automated: `SlotCostTest` (flat cost, ranges, below-first-key = 1, above-last-key, invalid
entries, totals, install fit, level-change fit including lowering while over budget,
zero budget, disabled = unlimited, pending timed-install cost), the codec parse of a sample file, and existing suites.

In game, both versions:
- `enableSpellSlots = false` (default): unlimited, no slot line, even with a cost pack and slot
  items present;
- turning it on while the server runs takes effect without a restart;
- base 0 with slots on: nothing with a cost can be installed; a `+2` item then allows 2;
- dying and respawning keeps the base;
- `defaultSpellSlots = 5`, a new player gets base 5, an existing one too on first 1.5.0 join, and a
  later `/attribute ... base set 8` survives relog;
- a pack with flat and ranged costs: install refused when it would not fit; `+` refused when the
  next range costs more and does not fit; `/reload` with a changed file takes effect;
- an item with a `+2` modifier raises the budget immediately; taking it off leaves the loadout
  installed, shows the overflow, and blocks installs until it fits.

## Left to the builder

Message wording, the warning colour, the marker's storage shape, and how the attribute is exposed
to the client UI (read from the local player).
