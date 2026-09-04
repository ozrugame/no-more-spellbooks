# Design: Teaching a Learned Spell to Another Player

**Date:** 2026-09-04
**Mod:** No More Spellbooks (1.20.1 Forge+NeoForge source set)

## Goal

A player who has learned a spell can teach it to another player who has not. The teacher picks
the spell and the level (up to their own learned cap), the learner must accept, and — when the
world's `nmsSpellLearnTakesTime` rule is on — the two must stay close together for the whole
research time. The teacher pays nothing and keeps their own learned cap.

## Non-goals

- No cost of any kind for the teacher: no XP, no ink, no scroll consumed, no cap reduction.
- No teaching to or from non-player entities (no villager tutors).
- No new commands. Teaching is UI-only.
- No offline/queued teaching: an offer is a live, short-lived handshake between two online
  players in the same dimension.
- No port to `1.21.1 neoforge` in this work. That is a follow-up downport, mirroring how the
  existing features were carried across.

## Rules

- **Consent required.** The learner sees an offer and must accept it.
- **Level.** The teacher chooses any level in `[spellMin, min(teacherCap, spellMax)]`. The
  default offered level is their own cap.
- **Worth teaching.** The offer is refused if the learner already knows the spell at that level
  or higher.
- **Unlock gate.** A spell the learner has not unlocked (Eldritch research, or an addon gated
  the same way — `IronsSpellsBridge.isLockedFor`) cannot be taught to them, even though the
  teacher knows it. Same rule as learning from a scroll.
- **Timing.** Research time comes from the existing rules: `nmsSpellLearnTakesTime` decides
  whether it takes time at all; the datapack learn-time table for that spell (falling back to
  `nmsSpellLearnTimeTicks` / `...PerLevel`) decides how long, at the level being taught.
- **Proximity.** While a timed teaching runs, both players must stay within
  `nmsSpellTeachRange` blocks in the same dimension. Breaking that aborts the session for both,
  forfeiting the elapsed research — the same forfeit rule the existing tasks already use.
- **One task per player.** Teaching occupies both players' single task slot: neither can learn,
  install, or start another teaching while it runs.

## Game rules

Two new rules, registered in `NmsGameRules` alongside the existing ones, each with the same
change callback that re-broadcasts the settings snapshot:

| Rule | Type | Default | Meaning |
|---|---|---|---|
| `nmsSpellTeachEnabled` | boolean | `true` | Whether players may teach each other at all |
| `nmsSpellTeachRange` | integer | `8` | Blocks the pair may be apart during a timed teaching |

Both are appended to the `SyncSettings` payload and mirrored on `NmsClientData`, so the codex
can hide the Teach tab on a server that disabled it and can list only in-range players.

## Data model

### `SpellTask` (extended)

Two new kinds and one new field:

- `Kind.TEACH` — the teacher's side of a running session.
- `Kind.STUDY` — the learner's side.
- `@Nullable UUID partner` — the other player in the session; `null` for `LEARN` / `INSTALL`.

`slot` stays `-1` for both new kinds (no scroll is involved).

Serialization:

- `CODEC`: `Codec.STRING.optionalFieldOf("partner")` mapped to `UUID`, absent for the old kinds.
  An existing saved `LEARN` / `INSTALL` task decodes unchanged.
- Network: `NmsNetwork`'s hand-written `SyncTask` codec writes `boolean present` then the UUID.
  1.20.1 has no `StreamCodec` component limit to work around.

### The learner drives, the teacher mirrors

Only the learner's `STUDY` task counts toward completion. When it finishes, the server grants
the spell to the learner and clears **both** tasks. The teacher's `TEACH` task exists to show
progress and to occupy their task slot; its countdown is cosmetic and it never grants anything,
so the two sides can never disagree about who completed first.

### `TeachOffers` (new, server-side, not persisted)

A static map `learner UUID -> Offer(teacher UUID, spellId, level, expiryTick)`, TTL 30 seconds
(600 ticks). One pending offer per learner; a second offer to the same learner while one is
pending is refused. Entries are dropped on accept, decline, expiry, and logout. Nothing here
survives a restart, which is correct: an offer is a live handshake.

### `TeachRules` (new, pure logic, unit-tested)

No Minecraft imports, matching `InstallRules` / `LearnTime`:

- `clampTeachLevel(requested, spellMin, spellMax, teacherCap)` — the level actually taught.
- `canTeach(teacherCap, learnerCap, level)` — teacher must know it at `level` or better and the
  learner must actually gain something (`level > learnerCap`).
- `inRange(distanceSq, range)` — proximity check, squared distance so the caller does no
  `sqrt`; `range <= 0` means unlimited.

## Network

Three new messages on the existing `SimpleChannel` (`NmsNetwork`), ids 11–13, plus two fields
appended to `SyncSettings`:

| Id | Message | Direction | Payload |
|---|---|---|---|
| 11 | `TeachRequest` | to server | target UUID, spellId, level |
| 12 | `TeachOffer` | to client | teacher UUID, teacher name, spellId, level, ticks |
| 13 | `TeachAnswer` | to server | accept flag |

`CancelTask` (id 8) is reused for aborting a running session from either side.

`TeachOffer` carries the teacher's display name so the learner's screen needs no entity lookup,
and the resolved `ticks` so the offer states its own cost.

## Server flow

`NmsServerHandler` gains the teaching half:

1. **`teachRequest(teacher, msg)`** validates, in order: the rule is enabled; the spell exists;
   the teacher's learned cap covers the level; the target is online, in the same dimension, and
   in range; neither player has an active task; the target has no pending offer; the spell is
   not locked for the target; `TeachRules.canTeach` passes. Each failure sends the teacher a
   reason (action-bar message), never a silent drop. On success it stores the offer and sends
   `TeachOffer` to the target.
2. **`teachAnswer(learner, msg)`** looks up the offer, drops it, and — on accept — re-runs the
   whole validation (the players may have moved or started something in the meantime). Then:
   - `learnTicks == 0` → grant immediately: `learned.learn(id, level)`,
     `IronsSpellsBridge.markIronsLearned`, sync the learner, tell both players.
   - `learnTicks > 0` → set `STUDY` on the learner and `TEACH` on the teacher, same
     `totalTicks`, each pointing at the other; sync both.
   A decline (or a `TeachAnswer` for an expired offer) just tells the teacher.
3. **`tickTask`** (existing, per-player) is extended:
   - `STUDY`: abort unless the partner is online, in the same dimension, in range, and carrying
     a matching `TEACH` task; the spell is still unlocked for the learner; and the learner still
     stands to gain the level. On completion, grant to the learner, clear both tasks, message
     both.
   - `TEACH`: the same partner checks; never completes on its own — at `ticksLeft == 0` it
     holds and waits for the learner's task to finish it.
   - Aborting either side always clears both and messages both.
4. **`cancelTask`** (existing) clears the partner's task too when the cancelled task is a
   `TEACH` / `STUDY`.
5. **Logout** clears any pending offer for that player and aborts a session they were in; the
   partner's `stillValid` check catches the offline partner on the next tick and reports it.

## Client and UI

### Codex: a fourth tab

`CodexController.Tab` gains `TEACH`. Its rows are every learned spell (installed or not), with
the same name/icon/search treatment as the other tabs and a detail line showing the teaching
level and the quoted research time. The tab is hidden when `nmsSpellTeachEnabled` is off.

The existing rows in `INSTALLED` and `LEARNED` are already crowded with grip / `-` / `+` /
`Remove` / `Install` / `Unlearn` controls, so a separate tab is the honest place for a control
that also needs a level picker and a target picker.

Both screens carry the change: `CodexScreen` (tab bar goes from three to four columns) and
`BookCodexScreen`.

Per row: `-` / `+` to choose the level (clamped to `min(teacherCap, spellMax)`, default the
cap) and a `Teach` button, disabled while any task is running.

### `TeachTargetScreen` (new)

Opened by the `Teach` button. Lists the players from `mc.level.players()` within
`NmsClientData.teachRange` (excluding self), each with a `Teach` button that sends
`TeachRequest` and closes back to the codex. Shows an empty-state line when nobody is near.

### `TeachOfferScreen` (new)

Opened on the learner when a `TeachOffer` arrives: teacher name, spell name and icon, level,
the research time (or "instant"), a 30-second countdown, and `Accept` / `Decline`. It does not
pause the game and it replaces whatever screen the learner had open — an offer is rare and
short-lived, and it closes itself when the countdown runs out.

### Progress and cancel

No new progress UI: a `STUDY` or `TEACH` task renders through the existing row progress bar and
`Cancel` button in the codex, once `CodexController.taskFor` maps the `TEACH` tab to the new
kinds.

## Messages

New `en_us.json` keys, following the existing `message.nomorespellbooks.*` naming:
offer sent, offer received, offer declined, offer expired, teaching started, teaching finished
(one wording for the teacher, one for the learner), partner too far, partner left, teaching
disabled, target busy, target already knows the spell, and the screen/tab labels.

## Testing

This source set has no test source or JUnit dependency today (only `1.21.1 neoforge` does), so
the work adds JUnit 5 (`testImplementation` + `test { useJUnitPlatform() }`) to `build.gradle`
and the first test directory. Nothing else about the build changes.

- `TeachRulesTest` (new), mirroring the 1.21.1 `InstallRulesTest`: level clamping against
  teacher cap and spell bounds, `canTeach` rejecting a learner who already knows it at that
  level or better, and the range check including the `range <= 0` case.
- Manual two-client check in the dev world: instant path with the timing rule off; timed path
  with it on, including walking out of range mid-session, cancelling from each side, and the
  teacher logging out mid-session.

## Files

Changed: `data/SpellTask.java`, `world/NmsGameRules.java`, `network/NmsPayloads.java`,
`network/NmsNetwork.java`, `network/NmsServerHandler.java`, `client/NmsClientData.java`,
`client/NmsClient.java`, `client/ui/CodexController.java`, `client/ui/CodexScreen.java`,
`client/ui/BookCodexScreen.java`, `resources/assets/nomorespellbooks/lang/en_us.json`,
`build.gradle` (JUnit only), `CHANGELOG.md`.

New: `logic/TeachRules.java`, `data/TeachOffers.java`, `client/ui/TeachTargetScreen.java`,
`client/ui/TeachOfferScreen.java`, `src/test/java/.../logic/TeachRulesTest.java`.
