# Changelog

## 1.7.0

Restyle the interface with a resource pack.

### Added

- **Resource packs can restyle the interface.** A pack can replace the images of the codex, the pop-ups,
  the preset manager and the quick swap wheel, in both the panel and the book style, and set the
  colours in `assets/nomorespellbooks/ui_colors.json`. Every image and colour is optional: what a pack
  leaves out keeps the mod's own look, and without a pack nothing changes. Mistakes in a pack are
  written to the log with the pack's name. A pack changes the look only, not where things are.
- **Carved Stone**, a resource pack for this mod, is available as a separate download. One file works on
  both 1.20.1 and 1.21.1.

## 1.6.1

### Fixed

- **Preset clicks right after a reorder or delete** no longer land on the wrong preset. ▲/▼ and Delete
  now update the list at once instead of waiting for the server.
- **Overwrite asks first**, like Delete: click once for "Overwrite?", again to confirm.
- **Rename** with nothing typed in the box puts that preset's name there to edit (the button reads
  Apply) instead of renaming it to "Preset N".
- **Quick swap wheel:** clicking while the wheel is open now swaps to the preset under the pointer.
  Before, the click grabbed the mouse and left the wheel stuck. The wheel also closes when you leave
  a world.
- **Quick list:** ▲/▼ are greyed while a swap runs, matching the preset names.
- **Disconnect while learning or unlearning many spells at once** ("Failed encoding custom payload
  irons_spellbooks:sync_player_data"). Unlearn and `/nomorespellbooks_learn_spell <player> all` could
  kick the player.
- **Book style:** the title and the text boxes no longer have a drop shadow that smudged the ink, and
  the page number no longer sits on the page's bottom edge.
- **Panel style:** the search text no longer sits on the search box's border.
- **Preset limits on load:** saved names longer than 24 characters and lists longer than 8 presets are
  cut to the limit when a world loads.

## 1.6.0

Save loadouts as presets and swap between them — from the codex or, mid-fight, from a quick swap
wheel.

> A 1.5.x client cannot join a 1.6.0 server.

### Added

**Loadout presets.** Up to 8 named presets per player, each a saved loadout (spells, levels and
wheel order). On the Installed tab, `Presets…` saves the current loadout as a new preset, overwrites,
renames or deletes one. The `Preset: … ▾` button opens a small list: click a name to swap the whole
loadout to it at once, or use ▲/▼ to reorder the list. Names that cannot be swapped to right now are
greyed, with the reason on hover. Presets are kept on death.

**Quick swap wheel.** A new key, **Quick swap preset** (unbound — set it in Controls). Hold it to
show a wheel of your presets over the game; you can keep moving while you point at one, and
releasing the key swaps to it. Releasing in the centre does nothing.

**How a swap works.** Spells you no longer know, or have not unlocked, are skipped (you are told
which); levels are fitted to what you can install now. With spell slots on, the preset must fit your
budget. Iron's spell wheel keeps its selected position, or the last spell if the new loadout is
shorter. Swaps are refused while you are busy with other research and, with
`nmsSpellTeachLocksCodex` on, during a lesson.

**Swap time.** With `nmsSpellInstallTakesTime` on, a swap takes the install time of each spell it
adds (spells already installed are free) and can be cancelled; your current loadout stays usable
until it finishes. New game rule `nmsPresetSwapTakesTime` (default `true`): set it to `false` to make
swaps instant while single installs still take time.

## 1.5.1

> **Upgrading:** client and server must both run 1.5.1; a 1.5.0 client cannot join a 1.5.1 server.

### Added

**Turn codex features off for a whole server or pack.** A new `[features]` section in
`config/nomorespellbooks-common.toml`:

- `allowUnlearn = false` removes the Unlearn button. The server refuses unlearning too, and
  `/nomorespellbooks_unlearn` only works for ops.
- `allowTeaching = false` turns teaching off in every world and hides the Teach tab, whatever the
  `nmsSpellTeachEnabled` game rule says.

Both default to `true`.

## 1.5.0

The Spell Codex is rebuilt around spell icons, and the loadout limit becomes a per-player slot
budget that modpacks can shape.

> **Upgrading:** the `nmsMaxInstalledSpells` game rule is gone. A world that used it has no
> install limit after updating until you turn on `enableSpellSlots` in
> `config/nomorespellbooks-common.toml` (see below). A 1.4.x client cannot join a 1.5.0 server.

### Changed

**Every codex tab is a grid of spell icons**, ten to a row with no grid lines; more rows scroll
(panel style) or turn pages (book style). Hover an icon for its name and level; click it for a
detail popup with the full spell stats and that tab's actions — Remove, Install and Unlearn, Learn,
or Teach. The per-row buttons and the `≡` grip are gone.

**Drag icons to act.** On Installed, drag an icon to a new place to reorder the spell wheel. Drag an
installed spell onto the Learned tab, or out of the codex, to unequip it. Drag a learned spell onto
the Installed tab to install it, or a scroll from the Learn tab onto the Learned tab to learn it. A
tab that accepts the icon you are holding is outlined; a drop that cannot happen says why at the
bottom of the codex.

**Each spell remembers its level.** The level you pick for a spell — in its Learned popup or with
`-`/`+` on an installed spell — is saved, used when you install it, and kept if you unequip and
re-install it.

### Added

**Teaching locks the codex.** New game rule `nmsSpellTeachLocksCodex` (default `true`): while you
are teaching or being taught, you can look at the codex and cancel the lesson, but nothing else
until it finishes. Set it to `false` to allow other changes during a lesson.

**Spell slots.** With `enableSpellSlots = true` in the common config, each installed spell costs
slots and a player's budget is the new `nomorespellbooks:spell_slots` attribute — items, curios,
effects and `/attribute` can raise or lower it during play. Players start with `defaultSpellSlots`
(default 10), applied once on their first join; for players who already joined, use
`/attribute <player> nomorespellbooks:spell_slots base set <n>`. If the budget drops below what is
installed, nothing is removed, but nothing more can be installed until it fits again.

**Spell costs from datapacks.** `data/<namespace>/nms_spell_costs/*.json` sets how many slots a
spell takes — one cost for every level, or a cost per level range. Spells not listed cost 1.

```json
{ "values": {
  "irons_spellbooks:fireball":    { "cost": 2 },
  "irons_spellbooks:blood_slash": { "costs": { "1": 1, "4": 2, "7": 3 } }
} }
```

### Removed

The `nmsMaxInstalledSpells` game rule (replaced by spell slots).

## 1.4.0

Spells can now be passed from one player to another. Anyone who knows a spell can teach it, and it
costs the teacher nothing but time.

### Added

**Teach a spell to another player.** A new "Teach" tab in the Spell Codex lists every spell you have
learned. Pick one, set the level with `-` and `+` — anything up to the level you know it at — press
"Teach", and choose a player standing nearby. They get a prompt of their own and decide whether to
accept. The teacher keeps the spell at their own level and pays nothing: no scroll, no ink.

**Teaching takes the same time as learning.** With `nmsSpellLearnTakesTime` on, an accepted offer
starts paired research on both sides: the learner studies, the teacher teaches, and both see the
countdown and a Cancel button on that row of the codex. The two must stay within
`nmsSpellTeachRange` blocks of each other until it finishes. Walking too far apart, cancelling, or
logging out ends it for both, and nothing is granted. With timing off, accepting grants the spell
instantly.

**Choosing who to teach.** The player list only offers players who are already in range, five at a
time, with page arrows when more are nearby. The prompt tells the learner who is offering what, at
which level, how long it will take and how long they have to answer — 30 seconds, after which it
closes itself and nothing happens. Declining puts that teacher on a 10 second cooldown, so an
unwanted offer cannot be repeated endlessly. Both screens follow your `uiStyle` setting, so they
match the panel codex or the written-book codex.

**What a teaching offer has to pass.** Teaching must be enabled in the world; the two must be in
range and neither already busy with other research; the learner must not know the spell that well
already; and any unlock the spell requires still applies to the learner — knowing an Eldritch spell
does not let you hand it to someone who has not researched it. A refused offer says which rule
stopped it.

**Two new game rules.**

| Game rule | Default | What it does |
|---|---|---|
| `nmsSpellTeachEnabled` | `true` | Players can teach spells; off hides the Teach tab entirely |
| `nmsSpellTeachRange` | `8` | Blocks a teacher and learner may be apart (0 = unlimited) |

### Changed

**Unlearning refunds only what you paid for.** Ink comes back for the levels you learned from a
scroll; levels you were taught refund nothing, so teaching cannot be turned into ink. Spells learned
before 1.4.0 keep their full refund.

## 1.3.0

Learning and installing spells can now cost time, configured per world instead of per install — and
spells that are meant to be unlocked first, like the Eldritch ones, finally respect that.

### Added

**Timed spell research.** Turn it on and learning a spell from a scroll starts a research timer
instead of granting it instantly. The codex shows a progress bar and a Cancel button, research
survives logging out, and it is abandoned if you get rid of the scroll you were studying.

**Timed installing.** Adding a spell to your loadout can cost time the same way. Changing the level
of a spell you already have installed stays instant.

**Per-world settings, as game rules.** Everything above is a vanilla game rule, so it lives in the
save rather than in a config file, can be set on the world-creation screen, and is changeable in game
with `/gamerule` — including the loadout cap, which used to be config-only.

| Game rule | Default | What it does |
|---|---|---|
| `nmsSpellLearnTakesTime` | `false` | Learning a spell starts timed research |
| `nmsSpellLearnTimeTicks` | `400` | Research ticks for a level 1 spell |
| `nmsSpellLearnTimeTicksPerLevel` | `200` | Extra ticks per level above 1 |
| `nmsSpellInstallTakesTime` | `false` | Installing a spell takes time |
| `nmsSpellInstallTimeTicks` | `100` | Ticks to install a spell |
| `nmsMaxInstalledSpells` | `0` | Spells installable at once (0 = unlimited) |

All timing is off by default, so an existing world plays exactly as it did before until you turn it
on.

**Per-spell learn times, as a datapack.** Individual spells can override the global timing from
`data/<pack>/nms_spell_times/*.json`, so a modpack or a single save can make the dangerous spells
take longer:

```json
{
  "values": {
    "irons_spellbooks:eldritch_blast": { "base_ticks": 2400, "ticks_per_level": 1200 }
  }
}
```

A spell costs `base_ticks + ticks_per_level × (level − 1)`. Leave a field out — or leave a spell out
entirely — and it inherits the game rules above, which is why spells from Iron's addons work without
being listed. Several files merge, later packs win per spell, and `/reload` applies edits without a
restart.

**Codex additions.** Learn and Install buttons show what an action will cost before you commit,
locked spells are listed with the reason in their tooltip rather than quietly missing, and the
loadout usage (`3/5`) is shown when a cap is set. Both UI styles were updated.

### Fixed

**Spells that require unlocking could be learned without unlocking them.** A scroll for an Eldritch
spell could be learned straight from the codex, skipping the research those spells are gated behind.
They are now refused until unlocked, in the codex, in the learn command, and on install.

This works through the Iron's API rather than a hard-coded list of Eldritch spells, so spells from
any Iron's Spellbooks addon that gate themselves the same way — including whole schools marked as
requiring learning — are covered without needing per-addon support.

**Unlearning a spell wiped your Eldritch research.** Unlearning rebuilt the Iron's spell list from
scratch, which silently discarded unlocks earned elsewhere. Combined with the fix above that would
have locked you out of a spell permanently. Unlocks are now preserved.

### Changed

- **`maxInstalledSpells` moved out of the config file** into the `nmsMaxInstalledSpells` game rule.
  It is a per-world, op-tunable setting, and having two places to set one value was asking for
  trouble. A leftover value in `nomorespellbooks-common.toml` is ignored — set the game rule instead.
- `/nomorespellbooks_learn_spell` is refused for non-ops while timed learning is on, so the command
  cannot be used to skip your own world's research time. Ops are unaffected; that path is the admin
  cheat. Learning goes through the codex in those worlds, where it can be tracked and cancelled.

### Notes

- `consumeScrollOnLearn`, `refundInkOnUnlearn` and `uiStyle` are unchanged and still in the config
  file.
- Ink refund on unlearn (`refundInkOnUnlearn`) is present in this NeoForge 1.21.1 build and not in
  the 1.20.1 build.
- Requires Iron's Spells 'n Spellbooks 3.16+ and Curios.

## 1.2.0

- Added a second codex UI style (Minecraft guidebook look) selectable with the `uiStyle` config
  option, alongside the original style.
- Refund scroll-crafting ink when a spell is unlearned, at the tier matching the spell's rarity at
  half the level it was learned at. Controlled by `refundInkOnUnlearn`.
