# Spell Teaching Port (1.4.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the 1.21.1 NeoForge build 1.4.0 with the same spell teaching, popups and paging as 1.20.1, plus a guard so teaching cannot be turned into ink.

**Architecture:** The 1.20.1 code on `develop` is the reference implementation. Pure logic and tests are copied verbatim; screens are copied with 1.21 drawing calls; networking, player data and events are rewritten in the style 1.21.1 already uses (`CustomPacketPayload`, `IPayloadContext`, data attachments). One new pure class, `PaidLevels`, plus one attachment, `UnpaidLevels`, carry the ink guard.

**Tech Stack:** Java 21, NeoForge 21.1.268 (ModDevGradle 2.0.141), Minecraft 1.21.1, Iron's Spells 3.16.4, JUnit 5.

**Spec:** `1.21.1 neoforge/docs/specs/2026-12-01-teach-spell-port-design.md`. Behaviour not restated there follows `1.20.1 forge+neoforge/docs/superpowers/specs/2026-09-04-teach-spell-design.md`.

## Global Constraints

- Work only in `1.21.1 neoforge/`, on branch `feature/teach-spell-1.21.1`. Never edit `1.20.1 forge+neoforge/`; read it as the reference.
- Paths below are relative to `1.21.1 neoforge/src/main/java/com/nms/nomorespellbooks/` (`A/` means the same path under `1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/`).
- Behaviour, messages and numbers are the 1.20.1 ones: offer TTL 600 ticks, decline cooldown 200 ticks, `nmsSpellTeachEnabled` default `true`, `nmsSpellTeachRange` default `8` (`0` = unlimited), 5 players per picker page.
- 1.20.1 → 1.21.1 translation rules, used by every task:
  - `NmsNetwork.toServer(msg)` → `PacketDistributor.sendToServer(msg)`; `NmsNetwork.toPlayer(p, msg)` → `PacketDistributor.sendToPlayer(p, msg)`.
  - Server handler `(Msg p, ServerPlayer player)` → `(Msg p, IPayloadContext ctx)` that does `ctx.enqueueWork(() -> { ServerPlayer player = (ServerPlayer) ctx.player(); ... })`, as `NmsServerHandler.learn` does.
  - Client handler `(Msg p)` → `(Msg p, IPayloadContext ctx)`, as `NmsClientData.onSyncTask` does.
  - Screens: `renderBackground(g)` → `renderBackground(g, mx, my, pt)`, and draw widgets with `for (var w : this.renderables) w.render(g, mx, my, pt);` instead of `super.render(...)`; that is how `CodexScreen.render` avoids drawing the background twice. `mouseScrolled` gains a `dx` parameter.
  - `ResourceLocation` construction: `NoMoreSpellbooks.loc(path)`.
- Commit messages are Conventional Commits, ending with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Push after each commit (`git push`).
- Build/test command, from `1.21.1 neoforge/`: `./gradlew build --console=plain`. Expected: `BUILD SUCCESSFUL`.

## Review Focus

1. **A world saved by 1.3.0** (tasks without `partner`, no `unpaid_levels` attachment) must load with every learned spell and full ink refunds. Owned by Task 2 (optional codec field) and Task 5 (attachment default); checked in Task 9.
2. **The teacher logs out or dies mid-session**: the learner's `STUDY` must end on the next tick with the interrupted message, never grant. Owned by Task 4; checked in Task 9.
3. **Unlearn all** with a mix of taught and scroll-learned spells refunds only the paid ones. Owned by Task 5; `PaidLevelsTest` pins the arithmetic, Task 9 checks it in game.
4. **A 1.3.0 client joining a 1.4.0 server** is refused at login (payload version `"2"`), not dropped mid-game on an unknown packet. Owned by Task 3.
5. **The offer prompt arrives while another screen is open** (chest, chat, death screen): it waits and opens later, or lapses; it never replaces that screen. Owned by Task 6; checked in Task 9.

---

### Task 1: Pure logic — copy teaching and popup rules, add `PaidLevels`

**Files:**
- Create (copy): `logic/TeachRules.java`, `logic/PopupLayout.java`, and `1.21.1 neoforge/src/test/java/com/nms/nomorespellbooks/logic/TeachRulesTest.java`, `PopupLayoutTest.java`
- Create: `logic/PaidLevels.java`
- Test: `1.21.1 neoforge/src/test/java/com/nms/nomorespellbooks/logic/PaidLevelsTest.java`

**Interfaces:**
- Produces: `TeachRules` and `PopupLayout`, identical to `A/logic/`. `PaidLevels` (all `public static`; `Integer entry == null` means "fully paid"):
  - `int paid(Integer entry, int learnedCap)`: the paid level.
  - `Integer afterTaught(Integer entry, int capBefore, int capAfter)`: the entry to store after being taught up to `capAfter`.
  - `Integer afterPaidLearn(Integer entry, int capBefore, int level, int capAfter)`: the entry after learning `level` by a paid route.

- [ ] **Step 1: Copy the four files**

```bash
cd "1.21.1 neoforge"
A="../1.20.1 forge+neoforge/src"
cp "$A/main/java/com/nms/nomorespellbooks/logic/TeachRules.java" "$A/main/java/com/nms/nomorespellbooks/logic/PopupLayout.java" src/main/java/com/nms/nomorespellbooks/logic/
cp "$A/test/java/com/nms/nomorespellbooks/logic/TeachRulesTest.java" "$A/test/java/com/nms/nomorespellbooks/logic/PopupLayoutTest.java" src/test/java/com/nms/nomorespellbooks/logic/
```

- [ ] **Step 2: Write the failing test `PaidLevelsTest`**

```java
@Test void noEntryMeansFullyPaid()        { assertEquals(5, PaidLevels.paid(null, 5)); }
@Test void entryIsThePaidLevel()          { assertEquals(3, PaidLevels.paid(3, 5)); }
@Test void taughtANewSpellPaysNothing()   { assertEquals(0, PaidLevels.afterTaught(null, 0, 3)); }
@Test void taughtAboveAScrollKeepsScroll(){ assertEquals(5, PaidLevels.afterTaught(null, 5, 8)); }
@Test void taughtTwiceKeepsFirstPaid()    { assertEquals(5, PaidLevels.afterTaught(5, 8, 10)); }
@Test void scrollAfterTeachFullyPays()    { assertNull(PaidLevels.afterPaidLearn(0, 3, 5, 5)); }
@Test void scrollBelowTaughtPartlyPays()  { assertEquals(5, PaidLevels.afterPaidLearn(0, 8, 5, 8)); }
@Test void paidLearnWithoutEntryStays()   { assertNull(PaidLevels.afterPaidLearn(null, 5, 7, 7)); }
@Test void lowerScrollNeverLowersPaid()   { assertEquals(6, PaidLevels.afterPaidLearn(6, 9, 4, 9)); }
```

- [ ] **Step 3: Run it to see it fail**

Run: `./gradlew test --console=plain`
Expected: compile failure, `cannot find symbol ... PaidLevels`.

- [ ] **Step 4: Implement `PaidLevels`**

Pure Java, no Minecraft imports. `afterTaught`: `p = paid(entry, capBefore); return p < capAfter ? p : null`. `afterPaidLearn`: `p = max(paid(entry, capBefore), level); return p < capAfter ? p : null`.

- [ ] **Step 5: Run the tests**

Run: `./gradlew test --console=plain`
Expected: `BUILD SUCCESSFUL`. Test count is 19 existing + 12 `TeachRulesTest` + 10 `PopupLayoutTest` + 9 `PaidLevelsTest` = 50 (`grep -h "<testsuite " build/test-results/test/*.xml`).

- [ ] **Step 6: Commit** — `feat(1.21.1): add teaching, popup and paid-level rules`

---

### Task 2: `SpellTask` gains teaching sessions

**Files:**
- Modify: `data/SpellTask.java`

**Interfaces:**
- Produces (matching `A/data/SpellTask.java`):
  - `record SpellTask(Kind kind, ResourceLocation spellId, int level, int slot, int ticksLeft, int totalTicks, @Nullable UUID partner)`.
  - The old six-argument constructor kept (`partner = null`).
  - `Kind` gains `TEACH("teach")` and `STUDY("study")`, appended after `INSTALL`, so saved ordinals and names stay valid.
  - `boolean isSession()`.
  - `withTicksLeft` keeps `partner`.

- [ ] **Step 1: Port the record from `A/data/SpellTask.java:24-70`**

Save `CODEC`: add `UUIDUtil.CODEC.optionalFieldOf("partner")` mapped to/from `@Nullable UUID`, so a task saved by 1.3.0 loads with `partner = null`. `STREAM_CODEC`: replace `StreamCodec.composite` with `StreamCodec.of` (seven components exceed composite's limit of six), writing the existing six fields in their current order, then `partner` as a boolean presence flag followed by `UUIDUtil.STREAM_CODEC` when present.

- [ ] **Step 2: Build**

Run: `./gradlew build --console=plain`
Expected: `BUILD SUCCESSFUL`. Existing `switch` statements on `Kind` that now fail to compile get the 1.20.1 treatment: `A/network/NmsServerHandler.java` and `A/client/ui/CodexController.java:219` show what each new kind maps to.

- [ ] **Step 3: Commit** — `feat(1.21.1): let a spell task be one half of a teaching session`

---

### Task 3: Game rules, settings sync and the three teaching payloads

**Files:**
- Modify: `world/NmsGameRules.java`, `network/NmsPayloads.java`, `network/NmsSettings.java`, `NoMoreSpellbooks.java`, `client/NmsClientData.java`
- Create (copy): `data/TeachOffers.java` from `A/data/TeachOffers.java`

**Interfaces:**
- Consumes: `SpellTask` (Task 2), `TeachRules` (Task 1).
- Produces:
  - `NmsGameRules.TEACH_ENABLED`, `TEACH_RANGE`, `teachEnabled(Level)`, `teachRange(Level)`: as `A/world/NmsGameRules.java:46-47,68-71,103-112`.
  - `NmsPayloads.SyncSettings` gains trailing `boolean teachEnabled, int teachRange`.
  - Three `CustomPacketPayload` records:
    - `TeachRequest(UUID target, ResourceLocation spellId, int level)`, type `loc("teach_request")`.
    - `TeachOffer(UUID teacher, String teacherName, ResourceLocation spellId, int level, int ticks)`, type `loc("teach_offer")`.
    - `TeachAnswer(boolean accept)`, type `loc("teach_answer")`.
  - `NmsClientData`: `teachEnabled` (default `true`), `teachRange` (default `8`), `pendingOffer`, `pendingOfferTicks`, `onTeachOffer(TeachOffer, IPayloadContext)`, `tickOffer()`, `clearOffer()`: as `A/client/NmsClientData.java:32-45,97-115`.

- [ ] **Step 1: Add the two game rules**, with the same change callback (`broadcast`) as the existing rules.
- [ ] **Step 2: Extend `SyncSettings`**: append the two fields to the end of the record and of both halves of its hand-written codec (after `times`: `writeBoolean` + `writeVarInt`, read back in the same order). Fill them in `NmsSettings.sendTo` from the two readers.
- [ ] **Step 3: Add the three payload records** in the existing style (`TYPE`, `CODEC` via `StreamCodec.composite`, `type()`); string field via `ByteBufCodecs.STRING_UTF8`, UUID via `UUIDUtil.STREAM_CODEC`.
- [ ] **Step 4: Register them in `NoMoreSpellbooks`**:
  - Change `e.registrar("1")` to `e.registrar("2")`.
  - Add `playToServer(TeachRequest…, NmsServerHandler::teachRequest)`, `playToClient(TeachOffer…, NmsClientData::onTeachOffer)` and `playToServer(TeachAnswer…, NmsServerHandler::teachAnswer)`.
  - Until Task 4 lands, the two server handlers are empty `ctx.enqueueWork(() -> {})` stubs in `NmsServerHandler`.
- [ ] **Step 5: Client state**: add the `NmsClientData` fields and methods above; set the two settings in `onSyncSettings`.
- [ ] **Step 6: Copy `TeachOffers.java`** unchanged.
- [ ] **Step 7: Build** — `./gradlew build --console=plain` → `BUILD SUCCESSFUL`.
- [ ] **Step 8: Commit** — `feat(1.21.1): add the teaching game rules and payloads`

---

### Task 4: Server — offers, answers and paired sessions

**Files:**
- Modify: `network/NmsServerHandler.java`, `NoMoreSpellbooks.java`, `assets/nomorespellbooks/lang/en_us.json`

**Interfaces:**
- Consumes: everything from Tasks 1–3.
- Produces (ported from `A/network/NmsServerHandler.java`, same names):
  - `teachRequest(TeachRequest, IPayloadContext)` ← `:273-336`.
  - `teachAnswer(TeachAnswer, IPayloadContext)` ← `:337-405`.
  - `static void finishTeach(ServerPlayer teacher, ServerPlayer learner, ResourceLocation id, int level)` ← `:417-439`.
  - `static void endSession(ServerPlayer, SpellTask)` ← `:134-147`.
  - `public static void onLogout(ServerPlayer)` ← `:406-416`.
  - The helpers `inform` ← `:572`, `partner` ← `:578`, and `nameOf` ← `:586`.

- [ ] **Step 1: Port the teaching section** (`teachRequest`, `teachAnswer`, `finishTeach`, helpers), applying the translation rules. `finishTeach` must not refund or record anything yet; Task 5 adds the ink bookkeeping.
- [ ] **Step 2: Make the existing flow session-aware**, matching 1.20.1 line for line:
  - `cancelTask` ← `A:148-163`: cancelling a session ends the partner's half too.
  - `tickTask` ← `A:164-224`: an abort calls `endSession`; a `TEACH` half holds at zero; a `STUDY` half finishes through `finishTeach`.
  - `stillValid` ← `A:225-255`: partner online, same dimension, in `teachRange`, carrying the matching half.
- [ ] **Step 3: Logout**: add a `PlayerEvent.PlayerLoggedOutEvent` listener in `NoMoreSpellbooks`, registered beside `onLogin`, that calls `NmsServerHandler.onLogout(sp)`.
- [ ] **Step 4: Strings**: copy every key whose name contains `teach`, plus `button.nomorespellbooks.accept`, `button.nomorespellbooks.decline` and `gamerule.nmsSpellTeach*`, from `A/../../../../resources/assets/nomorespellbooks/lang/en_us.json` (32 keys) into the 1.21.1 file.
  - Check: `grep -rho '"[a-z_]*\.nomorespellbooks\.[a-z_]*"' src/main/java | sort -u | tr -d '"' | while read k; do grep -q "\"$k\"" src/main/resources/assets/nomorespellbooks/lang/en_us.json || echo "MISSING: $k"; done` prints nothing.
- [ ] **Step 5: Build and boot** — `./gradlew build --console=plain` → `BUILD SUCCESSFUL`; `./gradlew runServer` reaches `Done (` with no `ERROR` from `nomorespellbooks`; stop it.
- [ ] **Step 6: Commit** — `feat(1.21.1): handle teaching offers and paired sessions on the server`

---

### Task 5: The ink guard

**Files:**
- Create: `data/UnpaidLevels.java`
- Modify: `data/NmsAttachments.java`, `network/NmsServerHandler.java`

**Interfaces:**
- Consumes: `PaidLevels` (Task 1), `finishTeach` (Task 4).
- Produces:
  - `UnpaidLevels` (shaped like `data/LearnedSpells.java`): `CODEC` = `Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT)`, `Integer get(ResourceLocation)` (null = fully paid), `void set(ResourceLocation, Integer)` (null removes), `void clear()`.
  - `NmsAttachments.UNPAID` (`"unpaid_levels"`, `.serialize(UnpaidLevels.CODEC).copyOnDeath()`) and `NmsAttachments.unpaid(Player)`.

- [ ] **Step 1: Add `UnpaidLevels` and the attachment.**
- [ ] **Step 2: Record paid learns**: in `finishLearn`, `scrollLearn` and `opLearn`, read `capBefore = learned.cap(id)` before `learned.learn(...)`, then `unpaid.set(id, PaidLevels.afterPaidLearn(unpaid.get(id), capBefore, level, learned.cap(id)))`.
- [ ] **Step 3: Record taught learns**: in `finishTeach`, the same around the learner's `learn`, with `PaidLevels.afterTaught(unpaid.get(id), capBefore, learned.cap(id))`.
- [ ] **Step 4: Refund only the paid level**:
  - Rename `refundInk`'s last parameter to `paidLevel`. In `unlearnSpell` and `unlearnAllSpells`, compute `paid = PaidLevels.paid(unpaid.get(id), cap)`.
  - Call `refundInk` only when `paid > 0`, then `unpaid.set(id, null)` (`unpaid.clear()` for all).
- [ ] **Step 5: Build** — `./gradlew build --console=plain` → `BUILD SUCCESSFUL`, 50 tests pass.
- [ ] **Step 6: Commit** — `feat(1.21.1): refund ink only for spell levels a scroll paid for`

---

### Task 6: Popups — player picker and offer prompt

**Files:**
- Create (copy, then adapt): `client/ui/BookButton.java`, `PopupTheme.java`, `TeachTargetScreen.java`, `TeachOfferScreen.java` from `A/client/ui/`
- Modify: `client/NmsClient.java`

**Interfaces:**
- Consumes: `PopupLayout` (Task 1); `NmsClientData` offer state and `TeachRequest`/`TeachAnswer` (Task 3); `Palette`, `BookPalette`, `PanelButton`, `Config.uiStyle()` (existing).
- Produces: `TeachTargetScreen(ResourceLocation spellId, int level, Screen parent)` and `TeachOfferScreen(NmsPayloads.TeachOffer offer)`, as in 1.20.1.

- [ ] **Step 1: Copy the four files and apply the screen translation rules.** Sends become `PacketDistributor.sendToServer(...)`. Nothing else in their layout or logic changes.
- [ ] **Step 2: Open the prompt from the client tick**:
  - Port `A/client/NmsClient.java:47-57` into 1.21.1's `onClientTick`: `tickOffer()`, then open `TeachOfferScreen` only when `mc.screen == null` and the player is not dead.
  - Port the `LoggingOut` handler (`A:69-77`) as a `ClientPlayerNetworkEvent.LoggingOut` subscriber that calls `clearOffer()`.
- [ ] **Step 3: Build** — `./gradlew build --console=plain` → `BUILD SUCCESSFUL`.
- [ ] **Step 4: Commit** — `feat(1.21.1): add the teaching popups in both UI styles`

---

### Task 7: Codex Teach tab in both UI styles

**Files:**
- Modify: `client/ui/CodexController.java`, `CodexScreen.java`, `BookCodexScreen.java`

**Interfaces:**
- Consumes: `TeachTargetScreen` (Task 6), `SpellTask.isSession()` (Task 2), `NmsClientData.teachEnabled` (Task 3).
- Produces: `CodexController.Tab.TEACH`, `static Tab[] visibleTabs()`, `static String tabLabel(Tab)`, `int teachLevel(ResourceLocation, int lo, int hi)`, `void setTeachLevel(ResourceLocation, int)`, as in `A/client/ui/CodexController.java`.

- [ ] **Step 1: Controller**: port the `TEACH` tab, `buildTeach` and the session row (`A/client/ui/CodexController.java:45-46,61,140-196,203,219`).
- [ ] **Step 2: `CodexScreen`**: tab row built from `visibleTabs()` with the fall-back to Installed (`A:75-90,116-119`), the `TEACH` cases (`A:263`, `A:337-354`).
- [ ] **Step 3: `BookCodexScreen`**: four-slot tab arrays and `visibleTabs()` layout (`A:43-44,115-130,208-220,458`), the `TEACH` cases (`A:306`, `A:367-384`).
- [ ] **Step 4: Build** — `./gradlew build --console=plain` → `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** — `feat(1.21.1): add the Teach tab to the codex`

---

### Task 8: Version 1.4.0, dev runs and changelog

**Files:**
- Modify: `1.21.1 neoforge/build.gradle`, `gradle.properties`, `src/main/resources/META-INF/neoforge.mods.toml`, `CHANGELOG.md`

- [ ] **Step 1: One version source**:
  - Set `mod_version=1.4.0` in `gradle.properties`.
  - In `build.gradle`, replace `version = '1.3.0'` with `version = project.mod_version`.
  - Add a `processResources` block that expands `mod_version` into `META-INF/neoforge.mods.toml`, as `../1.20.1 forge+neoforge/build.gradle` does.
  - Set the toml's `version = "${mod_version}"`.
- [ ] **Step 2: Two-client runs**: on `runs.client`, set `gameDirectory = project.file(project.findProperty('nmsRunDir') ?: 'run')` and `programArguments.addAll('--username', project.findProperty('nmsUser') ?: 'Dev')`. Comment the why in one line each, as 1.20.1 does.
- [ ] **Step 3: CHANGELOG**: a `## 1.4.0` section above `## 1.3.0` containing the 1.20.1 `## 1.4.0` text verbatim, plus one paragraph:

  > **Unlearning refunds only what you paid for.** Ink comes back for the levels you learned from a scroll; levels you were taught refund nothing, so teaching cannot be turned into ink. Spells learned before 1.4.0 keep their full refund.

- [ ] **Step 4: Verify**:
  - `./gradlew build --console=plain` → `BUILD SUCCESSFUL`, `build/libs/nomorespellbooks-1.4.0-neoforge+1.21.1.jar` exists.
  - `unzip -p build/libs/nomorespellbooks-1.4.0-neoforge+1.21.1.jar META-INF/neoforge.mods.toml | grep -m1 '^version'` prints `version = "1.4.0"`.
- [ ] **Step 5: Commit** — `chore(1.21.1): release metadata for 1.4.0`

---

### Task 9: Two-player verification (manual)

Run from `1.21.1 neoforge/`, each in its own terminal: `./gradlew runServer`, `./gradlew runClient -PnmsUser=Teacher -PnmsRunDir=run/teacher`, `./gradlew runClient -PnmsUser=Learner -PnmsRunDir=run/learner`. Connect both to `localhost`; op both players from the server console.

- [ ] The 9 steps of `1.20.1 forge+neoforge/docs/superpowers/plans/2026-09-04-teach-spell.md`, Task 12 Step 5, all as expected there.
- [ ] Teacher logs out mid-session; the learner's task ends with the interrupted message and nothing is granted.
- [ ] Teacher dies mid-session (`/kill Teacher`); the learner's task ends at once with the interrupted message, nothing is granted, and after respawning the teacher has no task. Same with the learner dying.
- [ ] Ink: teach Lv 3 → learner unlearns → **no ink**. Learner learns the same spell from a Lv 5 scroll → unlearns → ink at the Lv 2 tier (`halfLevel(5)`).
- [ ] Unlearn all with one taught and one scroll spell refunds only the scroll spell.
- [ ] A world saved by the 1.3.0 build loads; learned spells are intact and unlearning one still refunds ink.
- [ ] The prompt does not open over an open chest; it opens after the chest closes, or lapses.

Anything that misbehaves is fixed in the owning task's files with a `fix(1.21.1): ...` commit.
