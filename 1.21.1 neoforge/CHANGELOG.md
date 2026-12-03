# Changelog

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
