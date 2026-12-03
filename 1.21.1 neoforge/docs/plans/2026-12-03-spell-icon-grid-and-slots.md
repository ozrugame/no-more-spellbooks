# Spell Icon Grid Codex + Spell Slot Cost (1.5.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship 1.5.0 in both projects: every codex tab becomes a 10-per-row icon grid with drag
actions and a detail popup, teaching can lock the codex, each spell remembers a chosen level, and the
loadout becomes a slot budget driven by a new attribute and a datapack cost table.

**Architecture:** Pure rules (`IconGrid`, `DropRules`, `SlotCost`, `InstallRules.installLevel`)
carry the arithmetic and are unit-tested; one shared `SpellGrid` helper draws and drives the grid
for both UI styles; one `SpellDetailScreen` serves all tabs. Server-side, new player data
(`chosen_levels`, slot marker), a `spell_slots` attribute, a `nms_spell_costs` reload listener and a
`nmsSpellTeachLocksCodex` game rule replace the `nmsMaxInstalledSpells` count. Built on
`1.21.1 neoforge` first, then ported to `1.20.1 forge+neoforge`.

**Tech Stack:** Java 21 / NeoForge 21.1.268 (ModDevGradle) and Java 17 / Forge 47.4.x
(ForgeGradle 6), Iron's Spells 'n Spellbooks 3.16.x, JUnit 5.

**Specs:** `1.21.1 neoforge/docs/specs/2026-12-03-spell-icon-grid-design.md` and
`1.21.1 neoforge/docs/specs/2026-12-03-spell-slot-cost-design.md`.

## Global Constraints

- Branch `feature/spell-icon-grid`; Conventional Commit messages ending with
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`; never publish the user's gmail.
- Both projects become **1.5.0**; payload/protocol version **`"3"`** in both.
- Grid: **10 columns, 24 px pitch, 16 px icons, no grid lines or slot boxes**; a press becomes a
  drag after moving **more than 3 GUI px**.
- Drops: Installed→grid = reorder (not while searching); Installed→Learned tab or outside the codex
  panel = uninstall; Learned→Installed tab = install (appended, at the chosen level); Learn→Learned
  tab = learn; Teach = no drag; anything else does nothing.
- `nmsSpellTeachLocksCodex` game rule, default `true`: during a TEACH/STUDY session only viewing and
  Cancel are allowed, for both players; enforced by the server.
- `nmsMaxInstalledSpells` is removed. Config `enableSpellSlots` (default `false`) and
  `defaultSpellSlots` (default `10`, range 0–1024, applied once per player on first join).
  Attribute `nomorespellbooks:spell_slots` (default 0, 0–1024, syncable). Budget = floor(attribute
  value), never below 0, **0 = zero slots**; disabled = unlimited.
- Cost table `data/<ns>/nms_spell_costs/*.json`, `{"values": {"<id>": {"cost": n}}}` or
  `{"costs": {"<fromLevel>": n, ...}}`; `costs` wins; unlisted spells and levels below the first key
  cost 1; costs ≥ 0; invalid entries logged and skipped.
- Over budget: installed spells stay and cast; installing and cost-raising level changes are refused
  until it fits. A pending timed install counts as used; if it no longer fits when it finishes it is
  cancelled with a message.
- Chosen level per spell: saved on the player, copied on death, kept on uninstall, removed on
  unlearn; absent = effective cap.

## Review Focus

1. Returning to the codex from `SpellDetailScreen` or `TeachTargetScreen` must keep the tab, search
   text and scroll/page — `Screen.init()` reruns on `setScreen(parent)`. (Task 8 step: in-game check.)
2. A sync arriving mid-drag must not retarget the drag: the drag holds the spell id (and scroll slot
   on Learn); if it vanishes the drag is cancelled. (Task 7 test on `DragState`.)
3. Timed install that stops fitting must end with a refusal and must not print "install finished".
   (Task 3 tests on `SlotCost.fitsInstall` with pending cost + Task 5 in-game step.)
4. Toggling `enableSpellSlots` in the config file while the server runs must re-sync every player
   and show/hide the slot line live. (Task 5 in-game step.)
5. Learn tab with two scrolls of the same spell: two icons, popup bound to the inventory slot; if
   that slot's scroll changes, the popup closes. (Task 8 in-game step.)

---

## Part A — NeoForge 1.21.1 (`1.21.1 neoforge/`)

All commands run in `1.21.1 neoforge/`. Paths below are under
`src/main/java/com/nms/nomorespellbooks/` and `src/test/java/com/nms/nomorespellbooks/`.

### Task 1: `IconGrid` — grid arithmetic

**Files:** Create `logic/IconGrid.java`, `logic/IconGridTest.java` (test dir).

**Interfaces — Produces** (all `public static`, coordinates relative to the grid origin, `y`
already includes scroll):
`int COLUMNS = 10, PITCH = 24, ICON = 16, DRAG_THRESHOLD = 3`;
`int rows(int count)`; `int cellX(int index)`; `int cellY(int index)`;
`int indexAt(double x, double y, int count)` (−1 outside `[0, 240)` or past `count`);
`int insertionGap(double x, double y, int count)` (0..count; left half of cell i → i, right half →
i+1, below/after the last icon → count);
`int contentHeight(int count)`; `int maxScroll(int count, int viewH)`;
`int clampScroll(int scroll, int count, int viewH)`; `boolean isDrag(double dx, double dy)`;
`int rowsPerPage(int viewH)` (≥1); `int pageCount(int count, int rowsPerPage)` (≥1);
`int pageStart(int page, int rowsPerPage)`; `int pageEnd(int page, int count, int rowsPerPage)`.

- [ ] **Step 1: Write the failing tests**

```java
@Test void rowsWrapAtTen() { assertEquals(0, IconGrid.rows(0)); assertEquals(1, IconGrid.rows(10)); assertEquals(2, IconGrid.rows(11)); }
@Test void cellPositions() { assertEquals(72, IconGrid.cellX(13)); assertEquals(24, IconGrid.cellY(13)); }
@Test void indexUnderPoint() {
    assertEquals(1, IconGrid.indexAt(30, 5, 13)); assertEquals(11, IconGrid.indexAt(30, 30, 13));
    assertEquals(-1, IconGrid.indexAt(100, 30, 13)); assertEquals(-1, IconGrid.indexAt(245, 5, 13));
    assertEquals(-1, IconGrid.indexAt(-1, 5, 13)); }
@Test void insertionGapSplitsCellsInHalf() {
    assertEquals(0, IconGrid.insertionGap(5, 5, 13)); assertEquals(1, IconGrid.insertionGap(20, 5, 13));
    assertEquals(13, IconGrid.insertionGap(230, 200, 13)); assertEquals(13, IconGrid.insertionGap(100, 30, 13)); }
@Test void scrollRange() { assertEquals(24, IconGrid.maxScroll(60, 120)); assertEquals(0, IconGrid.maxScroll(10, 120));
    assertEquals(24, IconGrid.clampScroll(99, 60, 120)); assertEquals(0, IconGrid.clampScroll(-5, 60, 120)); }
@Test void dragNeedsMoreThanThreePixels() { assertFalse(IconGrid.isDrag(2, 2)); assertFalse(IconGrid.isDrag(3, 0)); assertTrue(IconGrid.isDrag(3, 1)); }
@Test void paging() { assertEquals(5, IconGrid.rowsPerPage(130)); assertEquals(3, IconGrid.pageCount(120, 5));
    assertEquals(1, IconGrid.pageCount(0, 5)); assertEquals(50, IconGrid.pageStart(1, 5)); assertEquals(120, IconGrid.pageEnd(2, 120, 5)); }
```

- [ ] **Step 2:** Run `./gradlew test --tests '*IconGridTest'` — Expected: compile FAIL (`IconGrid` missing).
- [ ] **Step 3:** Implement `IconGrid` in `logic/IconGrid.java` (pure Java, no imports beyond `java.lang`).
- [ ] **Step 4:** Run `./gradlew test --tests '*IconGridTest'` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(1.21.1): add icon grid arithmetic`.

### Task 2: `DropRules` — what a drop does

**Files:** Create `logic/DropRules.java`, `logic/DropRulesTest.java`.

**Interfaces — Produces:** nested enums `Source { INSTALLED, LEARNED, LEARN, TEACH }`,
`Target { GRID, TAB_INSTALLED, TAB_LEARNED, TAB_LEARN, TAB_TEACH, OUTSIDE, NONE }`,
`Action { REORDER, INSTALL, UNINSTALL, LEARN, NONE }`;
`static Action of(Source source, Target target, boolean searching)`.

- [ ] **Step 1: Write the failing tests** — one assertion per row of the spec table plus the negatives:

```java
assertEquals(REORDER, of(INSTALLED, GRID, false));   assertEquals(NONE, of(INSTALLED, GRID, true));
assertEquals(UNINSTALL, of(INSTALLED, TAB_LEARNED, false)); assertEquals(UNINSTALL, of(INSTALLED, OUTSIDE, true));
assertEquals(INSTALL, of(LEARNED, TAB_INSTALLED, false));   assertEquals(LEARN, of(LEARN, TAB_LEARNED, false));
assertEquals(NONE, of(LEARNED, OUTSIDE, false)); assertEquals(NONE, of(LEARNED, GRID, false));
assertEquals(NONE, of(INSTALLED, TAB_INSTALLED, false)); assertEquals(NONE, of(LEARN, TAB_INSTALLED, false));
for (Target t : Target.values()) assertEquals(NONE, of(TEACH, t, false));
assertEquals(NONE, of(INSTALLED, NONE, false));
```

- [ ] **Step 2:** `./gradlew test --tests '*DropRulesTest'` — Expected: compile FAIL.
- [ ] **Step 3:** Implement `DropRules.of` as a `switch` on source.
- [ ] **Step 4:** Same command — Expected: PASS.
- [ ] **Step 5: Commit** `feat(1.21.1): add drop rules for the icon grid`.

### Task 3: `SlotCost` and chosen-level rule

**Files:** Create `logic/SlotCost.java`, `logic/SlotCostTest.java`; modify `logic/InstallRules.java`,
`logic/InstallRulesTest.java`.

**Interfaces — Produces:**
`static int SlotCost.costAt(@Nullable Integer flat, @Nullable java.util.NavigableMap<Integer,Integer> ranges, int level)`;
`static int SlotCost.budget(double attributeValue)` (floor, min 0);
`static boolean SlotCost.fitsInstall(boolean enabled, int budget, int used, int cost)`;
`static boolean SlotCost.fitsLevelChange(boolean enabled, int budget, int used, int oldCost, int newCost)`
(`used` always includes the cost of a pending timed install);
`static int InstallRules.installLevel(@Nullable Integer chosen, int spellMin, int spellMax, int learnedCap)`
(null → effective cap; otherwise `clampLevel(chosen, …)`).

- [ ] **Step 1: Write the failing tests**

```java
// costAt
assertEquals(1, SlotCost.costAt(null, null, 5));
assertEquals(2, SlotCost.costAt(2, null, 1));     assertEquals(2, SlotCost.costAt(2, null, 9));
NavigableMap<Integer,Integer> r = new TreeMap<>(Map.of(1, 1, 4, 2, 7, 3));
assertEquals(1, SlotCost.costAt(null, r, 3)); assertEquals(2, SlotCost.costAt(null, r, 4));
assertEquals(3, SlotCost.costAt(null, r, 10)); assertEquals(3, SlotCost.costAt(5, r, 8)); // ranges win
assertEquals(1, SlotCost.costAt(null, new TreeMap<>(Map.of(3, 4)), 2));                   // below first key
assertEquals(0, SlotCost.costAt(0, null, 4));
// budget
assertEquals(2, SlotCost.budget(2.9)); assertEquals(0, SlotCost.budget(-3));
// fits
assertTrue(SlotCost.fitsInstall(false, 0, 99, 5));                 // disabled = unlimited
assertTrue(SlotCost.fitsInstall(true, 5, 3, 2)); assertFalse(SlotCost.fitsInstall(true, 5, 4, 2));
assertFalse(SlotCost.fitsInstall(true, 0, 0, 1)); assertTrue(SlotCost.fitsInstall(true, 0, 0, 0));
assertFalse(SlotCost.fitsInstall(true, 5, 3 + 2, 1));             // pending install counted in used
assertTrue(SlotCost.fitsLevelChange(true, 5, 7, 2, 1));            // lowering while over budget
assertTrue(SlotCost.fitsLevelChange(true, 5, 7, 2, 2));            // same cost while over budget
assertFalse(SlotCost.fitsLevelChange(true, 5, 5, 1, 2)); assertTrue(SlotCost.fitsLevelChange(true, 6, 5, 1, 2));
// installLevel
assertEquals(5, InstallRules.installLevel(null, 1, 10, 5));
assertEquals(3, InstallRules.installLevel(3, 1, 10, 5)); assertEquals(5, InstallRules.installLevel(9, 1, 10, 5));
assertEquals(2, InstallRules.installLevel(1, 2, 10, 5));
```

- [ ] **Step 2:** `./gradlew test --tests '*SlotCostTest' --tests '*InstallRulesTest'` — Expected: compile FAIL.
- [ ] **Step 3:** Implement. `costAt`: `ranges` non-empty → `floorEntry(level)` value, or 1 when none; else `flat` or 1.
- [ ] **Step 4:** Same command — Expected: PASS.
- [ ] **Step 5: Commit** `feat(1.21.1): add slot cost and chosen level rules`.

### Task 4: Data, config, attribute, game rules, payloads

**Files:**
- Create `data/SpellCosts.java`, `data/SpellCostsReload.java`, `data/ChosenLevels.java`,
  `world/NmsAttributes.java`; test `data/SpellCostsTest.java` (codec only, uses `JsonOps`).
- Modify `data/NmsAttachments.java`, `world/NmsGameRules.java`, `Config.java`,
  `network/NmsPayloads.java`, `network/NmsSettings.java`, `NoMoreSpellbooks.java`.

**Interfaces — Produces:**
- `SpellCosts`: `record Entry(Optional<Integer> cost, Map<Integer,Integer> costs)` with `CODEC`
  (`"cost"` optional int ≥ 0; `"costs"` optional `unboundedMap(String→int)` with numeric keys ≥ 1 and
  values ≥ 0, parse failures → `DataResult.error`) and `STREAM_CODEC`; `static final Codec<SpellCosts> CODEC`
  over `"values"`; `int costAt(ResourceLocation id, int level)` (delegates to `SlotCost.costAt`);
  `Map<ResourceLocation, Entry> view()`; `static SpellCosts EMPTY`.
- `SpellCostsReload` mirrors `SpellTimesReload`: `DIRECTORY = "nms_spell_costs"`, `static SpellCosts active()`,
  skips and logs an entry whose decode fails (other entries in the file still load), later packs win per id,
  calls `NmsSettings.sendToAll` after apply.
- `ChosenLevels`: `CODEC` (`unboundedMap(ResourceLocation, int)`), `@Nullable Integer get(id)`,
  `void set(id, int)`, `void remove(id)`, `void clear()`, `Map<ResourceLocation,Integer> view()`.
- `NmsAttachments.CHOSEN` (`"chosen_levels"`, serialize, `copyOnDeath`) + `chosen(Player)`;
  `NmsAttachments.SLOTS_INIT` (`"spell_slots_initialized"`, `Codec.BOOL`, default false, copyOnDeath)
  + `slotsInitialized(Player)` / `markSlotsInitialized(Player)`.
- `NmsAttributes.ATTRIBUTES` (`DeferredRegister<Attribute>` on `Registries.ATTRIBUTE`),
  `SPELL_SLOTS = register("spell_slots", () -> new RangedAttribute("attribute.nomorespellbooks.spell_slots", 0, 0, 1024).setSyncable(true))`,
  mod-bus `onAttributeModify(EntityAttributeModificationEvent e)` adding it to `EntityType.PLAYER`.
- `NmsGameRules`: remove `MAX_INSTALLED` and `maxInstalled`; add `TEACH_LOCKS_CODEX`
  (`nmsSpellTeachLocksCodex`, default true, change callback → `NmsSettings.sendToAll`) and
  `static boolean teachLocksCodex(@Nullable Level)`.
- `Config`: `enableSpellSlots()` (default false), `defaultSpellSlots()` (default 10, 0..1024); replace
  the old cap comment with a note that the cap is now the `spell_slots` attribute.
- `NmsPayloads`: `SyncSettings` drops `maxInstalled`, adds `boolean slotsEnabled`, `boolean teachLocksCodex`,
  `Map<ResourceLocation, SpellCosts.Entry> costs` (hand-written codec, field order documented);
  new `SetChosenLevel(ResourceLocation spellId, int level)` (to server) and
  `SyncChosenLevels(Map<ResourceLocation,Integer> levels)` (to client).
- `NoMoreSpellbooks`: registrar `"3"` (update its comment), register the two payloads, the attribute
  register and modify-event, the `SpellCostsReload` listener, and a `ModConfigEvent.Reloading`
  listener that calls `NmsSettings.sendToAll(ServerLifecycleHooks.getCurrentServer())`.

- [ ] **Step 1: Write the failing codec test** `SpellCostsTest`: parse the spec's sample JSON
  (`fireball` → `cost 2`; `blood_slash` → `costs {1:1,4:2,7:3}`), assert `costAt(fireball, 9) == 2`,
  `costAt(blood_slash, 5) == 2`, an unlisted id → 1, and that `{"costs":{"x":2}}` and `{"cost":-1}`
  fail to decode.
- [ ] **Step 2:** `./gradlew test --tests '*SpellCostsTest'` — Expected: compile FAIL.
- [ ] **Step 3:** Implement the files above. To keep the build green until later tasks:
  remove `NmsClientData.maxInstalled`, store `slotsEnabled`, `teachLocksCodex`, `costs` in
  `NmsClientData.onSettings`, and delete the two screens' title/footer count reads (Task 7 replaces
  the screens). On the server, `requestInstall`/`applyInstall` drop the count check; Task 5 adds the
  slot check.
- [ ] **Step 4:** `./gradlew build` — Expected: BUILD SUCCESSFUL, all tests pass.
- [ ] **Step 5: Commit** `feat(1.21.1): add slot cost table, spell_slots attribute, chosen levels and teach lock rule`.

### Task 5: Server behaviour

**Files:** Modify `network/NmsServerHandler.java`, `NoMoreSpellbooks.java`, `lang/en_us.json`.

**Interfaces — Consumes:** Task 3 rules, Task 4 data. **Produces:** `static int NmsServerHandler.slotsUsed(ServerPlayer)`
(installed total + pending INSTALL task cost), `static int slotBudget(ServerPlayer)`,
`static boolean codexLocked(ServerPlayer)`, handler `setChosenLevel(SetChosenLevel, IPayloadContext)`.

No new pure logic: the rules are the Task 3 functions, already tested. At finish time the task
re-checks with `used` = installed total only (its own pending cost excluded).

- [ ] **Step 1: Implement the server rules**
  - `codexLocked(p)` = `NmsGameRules.teachLocksCodex(level) && task != null && task.isSession()`. Call it
    first in `learn`, `install`, `setLevel`, `setChosenLevel`, `reorder`, `uninstall`, `unlearn`,
    `teachRequest`; refuse with `message.nomorespellbooks.teach_locked`.
  - Slot check replaces the count check in `requestInstall` (with pending) and `applyInstall`
    (`used` = installed total excluding the spell itself, no pending). In `setLevel`, use
    `fitsLevelChange`. Refusal key `message.nomorespellbooks.slots_full` with args (needed, free).
  - Install level: `InstallRules.installLevel(chosen.get(id), min, max, cap)`; on success write
    the level to `chosen`. `setLevel` writes `chosen` too. `unlearnSpell` removes, `unlearnAllSpells`
    clears.
  - Timed install finishing (`tickTask` INSTALL branch): if `applyInstall` refuses, send
    `message.nomorespellbooks.install_cancelled_slots` and do **not** send the "finished" message —
    make `applyInstall` return `boolean`.
  - `setChosenLevel`: clamp to `[min, effective cap]`, store, sync.
  - `syncTo` also sends `SyncChosenLevels`.
  - `NoMoreSpellbooks.onLogin`: if `!slotsInitialized` → set attribute base to `Config.defaultSpellSlots()`,
    mark. Add `PlayerEvent.Clone` listener: when `isWasDeath()`, copy the `spell_slots` base from the
    original player.
  - Lang: `teach_locked`, `slots_full`, `install_cancelled_slots`, `attribute.nomorespellbooks.spell_slots`,
    remove `install_cap`.
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Dedicated-server smoke:** `./gradlew runServer`, then over RCON:
  `attribute <player> nomorespellbooks:spell_slots base get` after first join → `10`;
  `gamerule nmsSpellTeachLocksCodex` → `true`; no errors from our mod in the log. (Needs a client
  join; if none is available, defer this check to Task 10 and say so in the ledger.)
- [ ] **Step 4: Commit** `feat(1.21.1): enforce slot budget, teaching lock and chosen levels on the server`.

### Task 6: Client data and controller

**Files:** Modify `client/NmsClientData.java`, `client/NmsClient.java`, `client/ui/CodexController.java`.

**Interfaces — Produces:**
- `NmsClientData`: `slotsEnabled`, `teachLocksCodex`, `costs` (`SpellCosts`), `CHOSEN` map, `onChosen(SyncChosenLevels)`.
- `CodexController`: `int slotBudget()` (local player attribute via `SlotCost.budget`), `int slotsUsed()`
  (same formula as server, from `NmsClientData`), `int costOf(ResourceLocation, int level)`,
  `int chosenLevel(ResourceLocation, int min, int max, int cap)` (via `InstallRules.installLevel`),
  `void setChosenLevel(ResourceLocation, int)` (local update + `SetChosenLevel`),
  `boolean locked()` (teach lock active for this client),
  `@Nullable Component drop(Row row, DropRules.Target target, boolean searching, int gap)` — returns a
  refusal reason (shown in the footer) or null after sending the action; reorder uses the existing
  `applyReorder(from, gap)`.
- Install from the Learned tab sends `InstallSpell(id, chosenLevel)`.

- [ ] **Step 1:** Implement; no pure logic is added here beyond Task 1–3 calls.
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(1.21.1): client state for slots, chosen levels and drops`.

### Task 7: `SpellGrid` and the panel codex

**Files:** Create `client/ui/SpellGrid.java`, `client/ui/GridStyle.java`, `logic/DragState.java`,
`logic/DragStateTest.java`; modify `client/ui/CodexScreen.java`, `client/ui/Palette.java`.

**Interfaces — Produces:**
- `logic/DragState` (pure): `press(String key, double x, double y)`, `move(double x, double y)` →
  `boolean dragging()`, `release()` → `Result { CLICK, DROP, NONE }`, `String key()`,
  `void retain(java.util.Set<String> liveKeys)` (cancels when the key is gone). Key = spell id, or
  `slot:<n>` on the Learn tab.
- `GridStyle` (interface): colours for hover, badge text, lock tint, progress overlay, insertion
  marker, valid-target highlight, warning; `Palette` and `BookPalette` provide one each.
- `SpellGrid`: constructed with a `GridStyle` and a mode (`SCROLL` or `PAGED`); `setArea(x,y,w,h)`;
  `render(GuiGraphics, Font, List<Row>, Tab, int mx, int my)`; `mouseClicked/Dragged/Released/Scrolled`;
  callbacks `onClick(Row)` and `onDrop(Row, double mx, double my, int gap)`; `scroll()` / `page()`
  getters and setters so the screen can keep them across `init()`.
- `CodexScreen`: tabs, search, slot line (`label.nomorespellbooks.slots`, warning colour when over),
  footer reason line (fades after 3 s), grid in `SCROLL` mode. Maps a drop point to
  `DropRules.Target` (tab button rects, panel rect → `OUTSIDE`, list rect → `GRID`). Highlights tab
  buttons that are valid targets for the active drag. Removes the `≡` grip, row controls, row
  tooltip and the title-bar count.

- [ ] **Step 1: Write the failing `DragStateTest`**: press+move 2 px → release = CLICK; press+move 4 px →
  dragging, release = DROP; press, move 4 px, `retain(Set.of())` → not dragging, release = NONE.
- [ ] **Step 2:** `./gradlew test --tests '*DragStateTest'` — Expected: compile FAIL.
- [ ] **Step 3:** Implement `DragState`, then `GridStyle`, `SpellGrid`, the `CodexScreen` rewrite.
  Icon decorations per spec: level badge (Installed, Learn), lock tint (Learn), progress overlay
  (task for that row via `CodexController.taskFor`), hover highlight, dragged icon following the
  cursor with its home faded, insertion bar. Hover tooltip = name + `Lv n`. `nmsRefresh` calls
  `drag.retain(...)` with the rebuilt row keys.
- [ ] **Step 4:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(1.21.1): icon grid panel codex with drag and drop`.

### Task 8: `SpellDetailScreen`

**Files:** Create `client/ui/SpellDetailScreen.java`; modify `client/ui/CodexScreen.java` (open it on
click), `client/ui/TeachTargetScreen.java` (no change expected; parent passed in), `lang/en_us.json`.

**Interfaces — Consumes:** `CodexController`, `PopupTheme`, `PopupLayout.fitWidth`.
**Produces:** `SpellDetailScreen(Screen codex, CodexController controller, CodexController.Tab tab, String rowKey)`
implementing `NmsRefreshable` (forwards to `codex` if it is `NmsRefreshable`, then re-finds its row by
key; closes to `codex` when gone).

- [ ] **Step 1:** Implement per the spec's table: info block from `IronsSpellsBridge.spellTooltip` at the
  shown level; `Slot cost: n` line when slots are enabled (Installed, Learned); `-`/`+` per tab
  (Installed → `setLevel`, Learned → `setChosenLevel`, Teach → `setTeachLevel`); buttons Remove /
  Install + Unlearn / Learn / Teach (→ `TeachTargetScreen(id, level, codex)`); Cancel instead of the
  action while that row's task runs; everything greyed with the lock message while `controller.locked()`;
  Install and `+` greyed when the slot rule would refuse. Back/Escape → `codex`.
- [ ] **Step 2:** Make `CodexScreen.init()` preserve tab, search text, scroll (Review Focus 1).
- [ ] **Step 3:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 4: Commit** `feat(1.21.1): spell detail popup for every codex tab`.

### Task 9: Book codex

**Files:** Modify `client/ui/BookCodexScreen.java`, `client/ui/BookPalette.java`.

- [ ] **Step 1:** Replace rows with `SpellGrid` in `PAGED` mode (`IconGrid.rowsPerPage` of the page
  area), keep page arrows and `Page x/y`; holding a drag over an arrow for 0.5 s turns the page; slot
  line, footer reasons, drop targets and popup opening as in Task 7–8; keep `restoreTab`.
- [ ] **Step 2:** `./gradlew build` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(1.21.1): icon grid book codex`.

### Task 10: Release metadata and in-game test (1.21.1)

**Files:** `gradle.properties` (`mod_version=1.5.0`), `CHANGELOG.md` (`## 1.5.0`: icon grid, detail
popup, drag actions, teaching lock rule, chosen level, slot cost + attribute + config, **upgrade note
for the removed `nmsMaxInstalledSpells`** and how to reset existing players' base with `/attribute`).

- [ ] **Step 1:** Edit metadata; `./gradlew build` — Expected: jar `nomorespellbooks-1.5.0-neoforge+1.21.1.jar`.
- [ ] **Step 2: In game** (server + two clients, both UI styles), check every item of both specs'
  Testing sections plus Review Focus 1–5. Record results in the ledger.
- [ ] **Step 3: Commit** `chore(1.21.1): release metadata for 1.5.0`.

---

## Part B — Forge 1.20.1 (`1.20.1 forge+neoforge/`)

Same behaviour; translate per the teaching-port conventions: `NmsAttachments` caches + persistent
NBT keys (`nms_chosen`, `nms_slots_init`) instead of attachments (both survive death through the
cache), `SimpleChannel` messages with `VERSION = "3"`, `ForgeConfigSpec`, `DeferredRegister<Attribute>`
on `ForgeRegistries.ATTRIBUTES` with `RegistryObject`, Forge `EntityAttributeModificationEvent`,
`PlayerEvent.Clone` (`event.getOriginal().reviveCaps()` not needed for attributes), 1.20 GUI API
(`renderBackground(g)`, 3-argument `mouseScrolled`).

### Task 11: Pure logic and tests (1.20.1)

- [ ] Copy `IconGrid`, `DropRules`, `SlotCost`, `DragState`, `InstallRules.installLevel` and their
  tests unchanged; `./gradlew test` — Expected: all pass. Commit `feat(1.20.1): icon grid, drop, slot and drag rules`.

### Task 12: Data, server and network (1.20.1)

- [ ] Port Task 4 and Task 5 (cost reload listener, chosen levels, slot marker, attribute, config,
  game rules, payloads, server rules, lang). `./gradlew build` — Expected: BUILD SUCCESSFUL.
  Commit `feat(1.20.1): slot budget, teaching lock and chosen levels`.

### Task 13: Client UI (1.20.1)

- [ ] Port Tasks 6–9. `./gradlew build` — Expected: BUILD SUCCESSFUL.
  Commit `feat(1.20.1): icon grid codex and spell detail popup`.

### Task 14: Release metadata and in-game test (1.20.1)

- [ ] `build.gradle` `version = '1.5.0'` (and its jar-name comment), `CHANGELOG.md` `## 1.5.0` (same
  text as 1.21.1 minus 1.21.1-only lines). `./gradlew build` — Expected:
  `nomorespellbooks-1.5.0-forge+neoforge1.20.1.jar`. Same in-game checklist. Commit
  `chore(1.20.1): release metadata for 1.5.0`.
