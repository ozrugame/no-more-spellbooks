# Spell Loadout Presets (1.6.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Players save up to 8 named loadout presets and swap the whole installed loadout to one —
from a quick list window on the codex's Installed tab, or from a hold-to-open quick swap wheel —
with swap time following the install-timing rules.

**Architecture:** Pure rules in `logic/PresetRules` (unit-tested); a per-player `SpellPresets`
store; a new `SpellTask.Kind.SWAP` reusing the existing task timer, Cancel and one-task-at-a-time
rule; new payloads; a client HUD wheel driven from the client tick; a preset bar + quick-list
popup + management popup in both codex styles. Built on `1.21.1 neoforge` first, then ported to
`1.20.1 forge+neoforge`.

**Tech Stack:** Java 21 / NeoForge 21.1.268 and Java 17 / Forge 47.4.x, Iron's Spells 3.16.x, JUnit 5.

**Spec:** `1.21.1 neoforge/docs/specs/2026-12-09-spell-presets-design.md`

## Global Constraints

- Branch `feature/spell-presets`; Conventional Commits ending `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Both projects become **1.6.0**; protocol version `"4"` → **`"5"`** in both.
- Up to **8** presets per player, ordered list, names 1–24 chars, default "Preset N"; saving an empty
  loadout is refused; "save as new" appends; delete closes the gap; reorder by ▲/▼.
- Applied set = preset entries minus unknown/locked spells, levels clamped; checks and time use it;
  nothing to apply → refused.
- Swap time = `nmsSpellInstallTimeTicks` × applied spells not currently installed, only when
  `nmsSpellInstallTakesTime` is on **and** new game rule `nmsPresetSwapTakesTime` (default `true`) is on.
- Slots (when `enableSpellSlots`): applied set must fit; re-checked at finish (cancel with message).
- Teaching lock (`nmsSpellTeachLocksCodex`) refuses swaps and preset edits; preset edits are also
  refused while a SWAP task runs (the task refers to a preset by index).
- After a swap: Iron's selection keeps its position, clamped to the new loadout's last spell.
- Quick swap key unbound by default; the wheel is a HUD overlay (player keeps moving).
- 1.20.1: do not rename/remove/reorder `BookCodexScreen.controlsFor(Row,int,int,int)` or the
  `CodexController.Tab` enum (TCOE Core mixin).

## Review Focus

1. Reordering/deleting presets while a timed swap runs must not apply the wrong preset (Task 4 refuses edits; in-game step in Task 7).
2. A swap whose applied set is empty, or that skips spells, must report and never clear the loadout (Task 1 tests + Task 7).
3. Iron's selection after a swap to a shorter loadout lands on the last spell; after other loadout changes it is untouched (Task 5 + Task 7).
4. The wheel must release and re-grab the mouse cleanly, including when the key is released over a screen opening or on focus loss (Task 5 + Task 7).
5. `stillValid` and other code that reads `task.spellId()` as a spell must handle SWAP's placeholder id (Task 4).

---

## Part A — NeoForge 1.21.1 (`1.21.1 neoforge/`)

Paths under `src/main/java/com/nms/nomorespellbooks/` and `src/test/java/com/nms/nomorespellbooks/`.

### Task 1: `PresetRules`

**Files:** Create `logic/PresetRules.java`, `logic/PresetRulesTest.java`.

**Interfaces — Produces** (pure; spell ids as `String`):
- `int MAX_PRESETS = 8`, `int MAX_NAME = 24`
- `boolean validName(String name)` (trimmed length 1..24)
- `String defaultName(int existingCount)` → `"Preset " + (existingCount + 1)`
- `int swapTicks(boolean installTakesTime, boolean swapTakesTime, int installTicks, List<String> appliedIds, Collection<String> installedIds)`
- `int selectionAfterSwap(int previousIndex, int newSize)` (clamp to `newSize - 1`, min 0)
- `<T> List<T> move(List<T> list, int index, int delta)` (returns a new list; out-of-range → unchanged copy)

- [ ] **Step 1: Write the failing tests**

```java
assertTrue(PresetRules.validName("Fire")); assertFalse(PresetRules.validName("  "));
assertFalse(PresetRules.validName("x".repeat(25))); assertTrue(PresetRules.validName(" " + "x".repeat(24) + " "));
assertEquals("Preset 3", PresetRules.defaultName(2));
assertEquals(0, PresetRules.swapTicks(false, true, 100, List.of("a","b"), List.of()));
assertEquals(0, PresetRules.swapTicks(true, false, 100, List.of("a","b"), List.of()));
assertEquals(200, PresetRules.swapTicks(true, true, 100, List.of("a","b","c"), List.of("c")));
assertEquals(0, PresetRules.swapTicks(true, true, 100, List.of("a"), List.of("a")));
assertEquals(2, PresetRules.selectionAfterSwap(2, 5)); assertEquals(1, PresetRules.selectionAfterSwap(4, 2));
assertEquals(0, PresetRules.selectionAfterSwap(3, 0));
assertEquals(List.of("b","a","c"), PresetRules.move(List.of("a","b","c"), 0, 1));
assertEquals(List.of("a","b","c"), PresetRules.move(List.of("a","b","c"), 0, -1));
assertEquals(List.of("a","c","b"), PresetRules.move(List.of("a","b","c"), 2, -1));
```

- [ ] **Step 2:** `./gradlew test --tests '*PresetRulesTest'` — Expected: compile FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command — Expected: PASS.
- [ ] **Step 5: Commit** `feat(1.21.1): preset rules`.

### Task 2: Preset store, task kind, game rule

**Files:** Create `data/SpellPresets.java`; modify `data/NmsAttachments.java`, `data/SpellTask.java`,
`world/NmsGameRules.java`, `network/NmsSettings.java`, `network/NmsPayloads.java` (SyncSettings field).

**Interfaces — Produces:**
- `SpellPresets`: `record Preset(String name, List<InstalledEntry> entries)` with `CODEC`; store has
  `List<Preset> list()`, `int active()` (-1 none), `Optional<Preset> get(int)`, `boolean add(Preset)`
  (false at 8), `void set(int, Preset)`, `void rename(int, String)`, `void remove(int)` (fixes
  `active`), `void move(int, int delta)` (via `PresetRules.move`, keeps `active` on the same preset),
  `void setActive(int)`, `CODEC` (`{presets:[...], active:int}`), `STREAM_CODEC`.
- `NmsAttachments.PRESETS` (`"spell_presets"`, serialize, copyOnDeath) + `presets(Player)`.
- `SpellTask.Kind.SWAP("swap")`; a SWAP task uses `spellId = NoMoreSpellbooks.loc("preset")`, `slot` = preset index,
  `level` = 0. Add `boolean isSwap()`.
- `NmsGameRules.PRESET_SWAP_TAKES_TIME` (`nmsPresetSwapTakesTime`, default true, broadcast) + reader;
  `SyncSettings` gains trailing `boolean presetSwapTakesTime`.

- [ ] **Step 1:** Implement (no new pure logic; `SpellPresets` delegates ordering to `PresetRules`).
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(1.21.1): preset store, swap task kind and nmsPresetSwapTakesTime`.

### Task 3: Payloads

**Files:** `network/NmsPayloads.java`, `NoMoreSpellbooks.java` (registrar `"5"`, register handlers).

**Interfaces — Produces:** to server `SavePreset(int index /* -1 = new */, String name)`,
`RenamePreset(int index, String name)`, `DeletePreset(int index)`, `MovePreset(int index, int delta)`,
`SwapPreset(int index)`; to client `SyncPresets(List<Preset> presets, int active)`;
`SyncInstalled` gains trailing `boolean presetSwap`.

- [ ] **Step 1:** Implement; stub server handlers that only `refuse` until Task 4 (build must stay green).
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(1.21.1): preset payloads, protocol 5`.

### Task 4: Server rules

**Files:** `network/NmsServerHandler.java`, `lang/en_us.json`.

- [ ] **Step 1: Implement**
  - Applied set: entries whose spell is known (`learned.cap > 0`), exists and is not locked; level =
    `InstallRules.clampLevel(level, min, max, cap)`; collect skipped names for the message.
  - `SavePreset`: refuse when locked / SWAP running / installed empty / name invalid / 8 reached
    (new); store the current `installed.entries()`; index -1 appends; sync.
  - `RenamePreset`, `DeletePreset`, `MovePreset`: same refusals (lock, SWAP running, bad index/name); sync.
  - `SwapPreset`: refuse when locked, another task runs, bad index, applied set empty, or slots do
    not fit (`SlotCost.fitsInstall` with `used = 0` against the applied total). Ticks via
    `PresetRules.swapTicks`; 0 → `applySwap`, else `startTask(SWAP)`.
  - `applySwap(player, index, finishing)`: recompute the applied set; re-check slots (finishing →
    `swap_cancelled_slots`); replace `installed` with the applied entries in order; set each chosen
    level; `presets.setActive(index)`; send `SyncInstalled(..., presetSwap=true)`; message
    `preset_swapped` (+ `preset_skipped` with names when any).
  - `tickTask`: SWAP timed by install rules + `nmsPresetSwapTakesTime`; on done call `applySwap(..., true)`.
    `stillValid`: SWAP stays valid while its preset index exists (skip the spell lookup).
  - `syncTo` also sends `SyncPresets`.
  - Lang keys: `preset_swapped`, `preset_skipped`, `preset_refused_*` (locked, busy, empty, slots,
    full, name, swap_running), `swap_cancelled_slots`, `preset_swap_started`, `gamerule.nmsPresetSwapTakesTime(.description)`,
    `key.nomorespellbooks.quick_swap`, `label.nomorespellbooks.presets*`.
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL; duplicate-lang-key check passes
  (python `object_pairs_hook` as in 1.5.0).
- [ ] **Step 3: Commit** `feat(1.21.1): save, edit and swap presets on the server`.

### Task 5: Client data, Iron's selection, quick swap wheel

**Files:** `client/NmsClientData.java`, `client/NmsClient.java`, create `client/PresetWheel.java`.

**Interfaces — Produces:** `NmsClientData.PRESETS` / `activePreset` / `onSyncPresets`;
`NmsClient.QUICK_SWAP` (`KeyMapping`, `InputConstants.UNKNOWN`, category same as codex key);
`PresetWheel.tick(Minecraft)`, `PresetWheel.render(GuiGraphics, DeltaTracker)` registered as a GUI layer
(`RegisterGuiLayersEvent.registerAboveAll`).

- [ ] **Step 1: Implement**
  - `onSyncInstalled`: if `presetSwap`, read `SpellSelectionManager.getGlobalSelectionIndex()` before
    rebuilding, then `makeSelection(PresetRules.selectionAfterSwap(prev, newCount))` after.
  - Wheel: while `QUICK_SWAP.isDown()` and `mc.screen == null` → open (release mouse once); slice =
    angle of cursor from centre (dead zone ~20 px); on key up → send `SwapPreset(slice)` if any,
    grab mouse; also close (grab) when a screen opens or the window loses focus. No presets → hint text.
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(1.21.1): quick swap wheel and selection after a swap`.

### Task 6: Codex preset bar, quick list, management popup

**Files:** `client/ui/CodexScreen.java`, `client/ui/BookCodexScreen.java`, create
`client/ui/PresetListPopup.java`, `client/ui/PresetsScreen.java`; `CodexController` (preset actions).

- [ ] **Step 1: Implement** per the spec's sketch: selector button `Preset: <active> ▾` + `Presets…`
  on the Installed tab above the slot line (grid area shrinks by one line); `PresetListPopup` (small
  window under the selector: rows `▲ ▼ name ←`, click name → `SwapPreset` + close, greyed when the
  client pre-check would refuse with reason on hover, Escape/outside click closes);
  `PresetsScreen` (PopupTheme; list with loadout icons; Save as new / Overwrite / Rename / Delete;
  `EditBox` for names, default `PresetRules.defaultName`). Both styles.
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(1.21.1): preset bar, quick list and preset manager in the codex`.

### Task 7: Release metadata and in-game test (1.21.1)

- [ ] `gradle.properties` `mod_version=1.6.0`; `CHANGELOG.md` `## 1.6.0`; `./gradlew build` → `nomorespellbooks-1.6.0-neoforge+1.21.1.jar`.
- [ ] In game: every item of the spec's Testing section and Review Focus 1–5. Commit `chore(1.21.1): release metadata for 1.6.0`.

---

## Part B — Forge 1.20.1 (`1.20.1 forge+neoforge/`)

Same behaviour, 1.20.1 conventions: `NmsAttachments` cache + `ForgeData` key `nms_presets`,
`SimpleChannel` messages (next free ids) with version `"5"`, `KeyMapping` via `RegisterKeyMappingsEvent`,
HUD via `RegisterGuiOverlaysEvent.registerAboveAll`, 1.20 GUI API. Respect the TCOE constraint.

### Task 8: Pure logic (1.20.1)
- [ ] Copy `PresetRules` + test; `./gradlew test` → PASS. Commit `feat(1.20.1): preset rules`.

### Task 9: Data, server, network (1.20.1)
- [ ] Port Tasks 2–4. `./gradlew build` → BUILD SUCCESSFUL. Commit `feat(1.20.1): presets on the server`.

### Task 10: Client (1.20.1)
- [ ] Port Tasks 5–6. `./gradlew build` → BUILD SUCCESSFUL. Commit `feat(1.20.1): quick swap wheel and preset UI`.

### Task 11: Release metadata and in-game test (1.20.1)
- [ ] `build.gradle` `version = '1.6.0'`; CHANGELOG `## 1.6.0`; build → `nomorespellbooks-1.6.0-forge+neoforge1.20.1.jar`;
  in-game checklist (TCOE Core present if available). Commit `chore(1.20.1): release metadata for 1.6.0`.
