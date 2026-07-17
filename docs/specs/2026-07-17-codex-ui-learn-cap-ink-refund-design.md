# Vanilla Codex UI, Learned-Spell Cap, and Ink Refund — Design

Date: 2026-07-17
Status: approved

Three independent features for No More Spellbooks (NeoForge 1.21.1, Iron's Spells 'n Spellbooks
3.16.2):

1. A third Spell Codex skin drawn in the vanilla inventory style.
2. A server config capping how many spells a player may have learned.
3. Refunding scroll-crafting ink when a spell is unlearned.

They share no state and can be built in any order.

---

## Feature 1 — Vanilla-style Codex (`uiStyle = 2`)

### Goal

Offer a Codex skin that looks like the vanilla player inventory, alongside the existing Tensura
(`uiStyle = 0`) and book (`uiStyle = 1`) skins.

### Scope

The screen only *looks* like the inventory. It does not expose real inventory slots, so it stays a
plain `Screen` with no `Menu`, no `MenuType`, and no new networking. This was an explicit decision:
a real container screen would need a registered menu type and a server-side open payload for a
purely cosmetic gain.

### Design

New `client/ui/VanillaCodexScreen extends Screen implements NmsRefreshable`.

It owns a `CodexController` and reuses it wholesale — tabs (`INSTALLED` / `LEARNED` / `LEARN`),
search filtering, row building, and the install/uninstall/setLevel/learn/unlearn actions all come
from the controller exactly as the two existing screens use it. Only rendering and input handling
are new.

Rendering:

- **Panel**: 9-slice blit from the vanilla texture
  `ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png")`, giving the
  authentic raised grey border.
- **Slots**: 18×18 region blitted from the same texture at `u=7, v=17`.
- **Rows**: one 18×18 slot holding the spell icon, then the spell name, then the detail string the
  controller already produces (`Lv 3 / 5`, `max Lv 5`, `Scroll Lv 2`).
- **Text**: vanilla dark grey `0x404040` for labels on the panel; white for tooltips.
- **Scrollbar**: vanilla style, matching the creative/chest scrollbar.

Config and dispatch:

- `Config.uiStyle` range widens from `0..1` to `0..2`; comment gains `2 = Vanilla inventory style`.
- `Config.uiStyle()` keeps its defensive fallback: any value outside `0..2` returns `0`.
- `NmsClient.codexScreen()` becomes a `switch` over the three styles.

### Testing

Rendering is not unit-testable here. Verification is manual: set `uiStyle` to each of `0`, `1`, `2`
and confirm the keybind opens the matching screen, and that install / uninstall / level change /
learn / unlearn all work from the vanilla skin.

---

## Feature 2 — `maxLearnedSpells`

### Goal

Cap how many distinct spells a player may know, mirroring the existing `maxInstalledSpells` cap on
the installed loadout.

### Config

`maxLearnedSpells` (COMMON spec), default `0`, range `0..1024`, where `0` means unlimited — the same
convention `maxInstalledSpells` already uses.

### Rule

New pure method in `logic/InstallRules`:

```java
public static boolean canLearnNew(int learnedCount, int maxLearned, boolean alreadyKnown)
```

- `alreadyKnown == true` → always `true`. Raising the level of a spell already known does not
  consume a quota slot; the cap counts distinct spells, not levels.
- `maxLearned <= 0` → always `true` (unlimited).
- otherwise → `learnedCount < maxLearned`.

### Enforcement

Applied on the player-facing learn paths only:

- `NmsServerHandler.learn` (the Codex "Learn" button payload)
- `NmsServerHandler.scrollLearn` (the non-op `/nms learn` path)

`NmsServerHandler.opLearn` **bypasses the cap**. It is an op cheat command that grants spells with no
scroll; making `/nms learn all` stop partway would be more confusing than useful.

Both enforced paths currently `return` silently when they reject a learn. When rejection is caused by
the cap, the player now receives a chat message instead, so a Learn button that does nothing is not
mistaken for a bug. A cap-rejected scroll is not consumed.

### Client feedback

`maxLearnedSpells` lives on the COMMON spec, so on a dedicated server the client's own value can
differ from the server's. To let the UI show an honest counter, a new payload
`NmsPayloads.SyncCaps(int maxLearned, int maxInstalled)` is sent from `NmsServerHandler.syncTo`
alongside the existing `SyncLearned` / `SyncInstalled`. The client stores it in `NmsClientData`.

All three codex screens show `Learned X/Y` (or `Learned X` when unlimited). Once the cap is reached,
the Learn button is greyed out **only on rows whose spell is not already known** — a scroll that
upgrades the level of a known spell stays learnable, matching `canLearnNew`. The server remains
authoritative; the client display is advisory.

### Testing

Unit tests in `InstallRulesTest` for `canLearnNew`:

- unlimited (`maxLearned = 0`) allows a new spell at any count
- at cap, a new spell is rejected
- at cap, a spell already known is still allowed (level upgrade)
- below cap, a new spell is allowed
- boundary: `learnedCount == maxLearned - 1` allowed, `== maxLearned` rejected

---

## Feature 3 — Ink refund on unlearn

### Goal

Unlearning a spell returns scroll-crafting ink, at a tier corresponding to half the level the spell
was learned at.

### Config

`refundInkOnUnlearn` (COMMON spec), default `true`.

### Rule

Iron's ink is tiered by rarity (Common / Uncommon / Rare / Epic / Legendary) and has no level, so
"half the spell's level" is expressed through the spell's own rarity curve:

```
halfLevel = max(1, learnedLevel / 2)      // integer division
inkItem   = InkItem.getInkForRarity(spell.getRarity(halfLevel))
refund    = 1 × inkItem
```

Example: a Fireball learned at level 6 → `halfLevel = 3` → `getRarity(3)` → one Rare Ink. A spell
learned at level 1 → `halfLevel = 1` → one ink of that spell's level-1 rarity.

Using `spell.getRarity(int)` means the rarity curve stays Iron's business, including its rarity
config, rather than being duplicated here.

New pure helper `logic/InkRefund`:

```java
public static int halfLevel(int learnedLevel)   // Math.max(1, learnedLevel / 2)
```

New bridge method in `IronsSpellsBridge`:

```java
@Nullable public static ItemStack inkForSpellAtLevel(AbstractSpell spell, int level)
```

wrapped in `try/catch` returning `null` on failure, consistent with every other Iron's call in that
class.

### Where it hooks in

Both refund sites are the existing mutators, so all three unlearn entry points (the Codex Unlearn
button, `/nms unlearn <spell>`, `/nms unlearn all`) are covered with no per-caller changes:

- `NmsServerHandler.unlearnSpell(player, id)` — reads `learned.cap(id)` **before** removing the
  entry, computes the ink, gives it.
- `NmsServerHandler.unlearnAllSpells(player)` — same per spell, iterating a snapshot of the learned
  ids before clearing.

Delivery uses `ItemHandlerHelper.giveItemToPlayer(player, stack)`, which inserts into the inventory
and drops at the player's feet when it is full. A full inventory therefore never blocks an unlearn.

When an op unlearns another player, the ink goes to that target player, not to the command caller.

Unlearning a spell that was not learned (`cap == 0`) refunds nothing — the existing `had` return
value already distinguishes this.

### Testing

Unit tests for `InkRefund.halfLevel`: level 1 → 1, level 2 → 1, level 3 → 1, level 6 → 3,
level 10 → 5, and level 0 / negative → 1 (defensive).

Rarity mapping and item delivery need a running game; verified manually.

---

## Files touched

Modified:

- `Config.java` — `uiStyle` range 0..2; new `maxLearnedSpells`, `refundInkOnUnlearn`
- `client/NmsClient.java` — three-way screen switch
- `client/NmsClientData.java` — store synced caps
- `logic/InstallRules.java` — `canLearnNew`
- `bridge/IronsSpellsBridge.java` — `inkForSpellAtLevel`
- `network/NmsPayloads.java` — `SyncCaps`
- `network/NmsServerHandler.java` — cap enforcement, ink refund, send `SyncCaps`
- `client/ui/CodexScreen.java`, `client/ui/BookCodexScreen.java` — learned counter, Learn button state
- `src/test/java/com/nms/nomorespellbooks/logic/InstallRulesTest.java` — `canLearnNew` tests
- `assets/nomorespellbooks/lang/en_us.json` — cap-reached chat message

New:

- `client/ui/VanillaCodexScreen.java`
- `logic/InkRefund.java`
- `src/test/java/com/nms/nomorespellbooks/logic/InkRefundTest.java`
