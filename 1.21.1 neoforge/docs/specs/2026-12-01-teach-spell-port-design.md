# Design: Port Spell Teaching (1.4.0) to NeoForge 1.21.1

**Date:** 2026-12-01
**Branch:** `feature/teach-spell-1.21.1`
**Source of truth for behaviour:** `1.20.1 forge+neoforge/docs/superpowers/specs/2026-09-04-teach-spell-design.md`
and the 1.20.1 code at `develop`.

## Goal

Make the 1.21.1 NeoForge build 1.4.0: the same teaching feature, popups and paging that 1.20.1
shipped in 1.4.0, behaving identically for players, plus one rule that only 1.21.1 needs (the ink
guard below).

## Non-goals

- No change to how teaching behaves. Rules, messages, timings (30 s offer, 10 s decline cooldown,
  default range 8) and UI are exactly the 1.20.1 ones. Anything not restated here follows the 1.20.1
  spec.
- No shared source between the two projects. They target different Minecraft versions with
  different networking, so each keeps its own copy.
- No back-port of 1.21.1-only features (ink refund, the Incantation compat mixin) to 1.20.1.

## Approach

Translate the 1.20.1 implementation onto 1.21.1's APIs file by file. Pure logic and its tests are
copied unchanged; screens are copied with the 1.21 drawing API applied; everything touching
networking, player data or events is rewritten in the style 1.21.1 already uses.

## What moves, and how

### Copied unchanged

| 1.20.1 file | Notes |
|---|---|
| `logic/TeachRules.java` + `TeachRulesTest` | Pure Java |
| `logic/PopupLayout.java` + `PopupLayoutTest` | Pure Java |
| `data/TeachOffers.java` | Server-only memory store, no Minecraft API beyond `ResourceLocation` |

### Copied with the 1.21 GUI API

`client/ui/TeachTargetScreen`, `TeachOfferScreen`, `BookButton`, `PopupTheme`. 1.21 changed the
screen-drawing calls (for example `renderBackground` now takes the mouse position and partial tick),
so these get mechanical fixes only. Layout, paging (5 per page) and the `uiStyle` theming are
unchanged.

### Translated to 1.21.1's systems

**`SpellTask`** gains the `TEACH` and `STUDY` kinds and an optional `partner` UUID, as in 1.20.1.
Save codec: `partner` is an `optionalFieldOf`, so existing saved tasks load unchanged. Network
codec: `StreamCodec.composite` takes at most six components on 1.21.1 and the record now has seven,
so it becomes hand-written with `StreamCodec.of`, the pattern `SyncSettings` already uses.

**Packets.** Three new `CustomPacketPayload` records in `NmsPayloads`, registered in
`NoMoreSpellbooks` beside the existing ones:

| Payload | Direction | Fields |
|---|---|---|
| `TeachRequest` | to server | target UUID, spellId, level |
| `TeachOffer` | to client | teacher UUID, teacher name, spellId, level, ticks |
| `TeachAnswer` | to server | accept flag |

`CancelTask` is reused for ending a session from either side. `SyncSettings` gains `teachEnabled`
and `teachRange`, appended to its hand-written codec and filled in by `NmsSettings.sendTo`. The
payload registrar version goes from `"1"` to `"2"`, so a 1.3.0 client and a 1.4.0 server refuse
each other at login instead of failing mid-game.

**Game rules.** `nmsSpellTeachEnabled` (default `true`) and `nmsSpellTeachRange` (default `8`,
`0` = unlimited) in `NmsGameRules`, with readers and a settings re-sync on change, as for the
existing rules.

**Server.** `NmsServerHandler` gets the 1.20.1 teaching section: `teachRequest`, `teachAnswer`,
the instant grant, the paired `TEACH`/`STUDY` tick in `tickTask` / `stillValid`, both-sided abort,
both-sided cancel, and logout handling. Handlers follow 1.21.1's style: `IPayloadContext`,
`ctx.enqueueWork`, `PacketDistributor.sendToPlayer`. Logout is wired through the existing
`PlayerEvent` listeners in `NoMoreSpellbooks`.

**Client.** `NmsClientData` holds the pending offer and the two settings; the client tick in
`NmsClient` opens `TeachOfferScreen` under the same rules as 1.20.1 (no other screen open, player
alive) and clears the offer on logout. `CodexController`, `CodexScreen` and `BookCodexScreen` get
the fourth Teach tab, its `-`/`+` level control, the Teach button and the running-session row, in
both UI styles, hidden when teaching is disabled.

## New for 1.21.1: the ink guard

### Problem

1.21.1 refunds scroll ink when a spell is unlearned (`refundInkOnUnlearn`, on by default), sized by
the level the spell was learned at. Teaching costs nothing, so without a guard two players could
loop teach → unlearn → refund and create ink from nothing.

### Rule

Unlearning refunds only what was paid for. Per spell, the refund is based on the highest level
the player reached by a paid route; a spell that was only ever taught refunds nothing.

| Route | Counts as paid |
|---|---|
| Codex Learn from a scroll (instant or timed) | yes |
| `/nomorespellbooks_learn_spell` from held scrolls | yes |
| Op `/nomorespellbooks_learn_spell` (no scroll) | yes — an op can create ink anyway |
| Being taught | no |

Example: taught at Lv 3, later learned from a Lv 5 scroll → refunds as Lv 5. Taught at Lv 8 after
learning Lv 5 from a scroll → refunds as Lv 5.

### Storage

A new player attachment, `unpaid_levels`: a map from spell id to the **paid level**, holding an entry
only when the paid level is **below** the learned level. No entry means fully paid.

This shape needs no migration: every spell learned before 1.4.0 came from a scroll or a command, has
no entry, and keeps its full refund. Saved with a codec and copied on death like the other
attachments.

Updates:
- **Taught** to level `L`: paid stays what it was (the existing entry, or the current learned
  level when there is none); if paid < `L`, write the entry.
- **Paid learn** at level `L`: paid becomes `max(paid, L)`; if that reaches the learned level,
  delete the entry.
- **Unlearn** (one spell or all): refund `InkRefund.halfLevel(paid)` only when `paid > 0`, then
  delete the entry.

The arithmetic lives in a new pure class `logic/PaidLevels` with unit tests; `NmsServerHandler`
calls it from `finishLearn`, `scrollLearn`, `opLearn`, the teaching grant, `unlearnSpell` and
`unlearnAllSpells`.

## Build and release

- **Version 1.4.0, one source.** `mod_version` in `gradle.properties` stays the single source:
  `build.gradle` reads it instead of its own `version = '1.3.0'`, and `neoforge.mods.toml` gets
  `${mod_version}` filled in by `processResources`, as 1.20.1 now does.
- **Two-client dev runs.** `-PnmsUser` (username) and `-PnmsRunDir` (game directory) on the client
  run, matching 1.20.1, so one server and two clients can run side by side.
- **CHANGELOG** `## 1.4.0`: the 1.20.1 entry, plus a line on the ink guard.

## Testing

Automated:
- `TeachRulesTest`, `PopupLayoutTest` (copied), new `PaidLevelsTest`, and the existing 19 tests.
- `./gradlew build` and a dedicated-server boot with no errors from our mod.

Manual, with `runServer` and two `runClient`s:
- The 1.20.1 9-step script (1.20.1 plan, Task 12 step 5): instant teach, timed teach, walking out
  of range, cancel from the teacher, teacher logout, an ignored offer expiring, disabling the rule,
  and both UI styles.
- Ink guard: teach Lv 3 → learner unlearns → **no ink**. Then learn the same spell from a scroll →
  unlearn → ink at that scroll's tier.
- A world saved by 1.3.0 loads under 1.4.0, keeps its learned spells, and still refunds on unlearn.

## Files

New: `logic/TeachRules`, `logic/PopupLayout`, `logic/PaidLevels`, `data/TeachOffers`,
`client/ui/TeachTargetScreen`, `TeachOfferScreen`, `BookButton`, `PopupTheme`, and the three tests.

Changed: `data/SpellTask`, `data/NmsAttachments`, `network/NmsPayloads`, `network/NmsServerHandler`,
`network/NmsSettings`, `world/NmsGameRules`, `NoMoreSpellbooks`, `client/NmsClient`,
`client/NmsClientData`, `client/ui/CodexController`, `CodexScreen`, `BookCodexScreen`,
`lang/en_us.json`, `neoforge.mods.toml`, `build.gradle`, `gradle.properties`, `CHANGELOG.md`.
