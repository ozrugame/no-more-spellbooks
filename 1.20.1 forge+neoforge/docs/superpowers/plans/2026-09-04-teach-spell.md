# Teach a Learned Spell to Another Player — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A player who knows a spell can offer to teach it to a nearby player who does not; the learner accepts, and (when the world's learn-timing rule is on) both must stay close together until the research finishes.

**Architecture:** Reuse the existing per-player task machinery. `SpellTask` gains two kinds — `TEACH` (teacher) and `STUDY` (learner) — plus a `partner` UUID. Only the learner's `STUDY` task completes a session; the teacher's `TEACH` task is a mirror that occupies their task slot and shows progress. A short-lived, non-persisted offer map handles the consent handshake. The codex gets a fourth "Teach" tab and two small screens.

**Tech Stack:** Java 17, Minecraft 1.20.1, Forge 47.4.9 (ForgeGradle), Iron's Spells 3.16.1 (compileOnly), Forge `SimpleChannel` networking, Mojang `Codec` for persistence, JUnit 5 (added by this plan).

**Spec:** `docs/superpowers/specs/2026-09-04-teach-spell-design.md`

## Global Constraints

- Work only in `/Users/sengsourath/minecraft/mod-dev/no-more-spellbooks/1.20.1 forge+neoforge`. Do **not** touch `1.21.1 neoforge` or `1.20.1 modrith` — the port is separate follow-up work.
- The repo is at `/Users/sengsourath/minecraft/mod-dev/no-more-spellbooks` (branch `feature/nms-implementation`). Its working tree already has 54 unrelated pending deletions at the repo root — **never** run `git add -A` or `git commit -a`; always `git add` the exact paths you changed.
- Package root: `com.nms.nomorespellbooks`. Source root: `src/main/java`. Resources: `src/main/resources`.
- Teacher pays nothing: no XP, no ink, no scroll consumed, no reduction to their learned cap.
- Teaching time comes from the existing rules only: `nmsSpellLearnTakesTime` + the datapack learn-time table (fallback `nmsSpellLearnTimeTicks` / `nmsSpellLearnTimeTicksPerLevel`). No separate teach-timing rule.
- New game rules, exact names and defaults: `nmsSpellTeachEnabled` (boolean, `true`), `nmsSpellTeachRange` (integer, `8`).
- New network message ids, exactly: `TeachRequest` = 11 (to server), `TeachOffer` = 12 (to client), `TeachAnswer` = 13 (to server). Ids 0–10 are taken.
- Offer TTL: 600 ticks (30 seconds).
- Unit tests cover pure logic only (no Minecraft imports), matching `logic/InstallRules.java`. Everything touching `ResourceLocation`, `ServerPlayer` or screens is verified by compiling and by the manual run in Task 12.
- Build commands run from the `1.20.1 forge+neoforge` directory: `./gradlew compileJava`, `./gradlew test`. The first Gradle run in a fresh checkout may take several minutes (Minecraft decompile); later runs are fast.
- Commit messages: imperative, sentence case, no `feat:`-style prefix (match the existing log), and end with the trailer:
  ```
  Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
  ```

---

## File Structure

**Created**

| File | Responsibility |
|---|---|
| `src/main/java/com/nms/nomorespellbooks/logic/TeachRules.java` | Pure teaching arithmetic: level clamp, "is this worth teaching", range check |
| `src/test/java/com/nms/nomorespellbooks/logic/TeachRulesTest.java` | Unit tests for the above |
| `src/main/java/com/nms/nomorespellbooks/data/TeachOffers.java` | Live, non-persisted offer map keyed by learner UUID |
| `src/main/java/com/nms/nomorespellbooks/client/ui/TeachTargetScreen.java` | Nearby-player picker opened from the Teach tab |
| `src/main/java/com/nms/nomorespellbooks/client/ui/TeachOfferScreen.java` | The learner's accept/decline prompt |

**Modified**

| File | Change |
|---|---|
| `build.gradle` | JUnit 5 test dependency + `test { useJUnitPlatform() }` |
| `data/SpellTask.java` | `TEACH` / `STUDY` kinds, `partner` UUID field, codec |
| `world/NmsGameRules.java` | The two new rules + readers |
| `network/NmsPayloads.java` | `TeachRequest`, `TeachOffer`, `TeachAnswer`; two new `SyncSettings` fields |
| `network/NmsNetwork.java` | Codecs + registration for ids 11–13, `SyncTask` partner, `SyncSettings` fields |
| `network/NmsServerHandler.java` | Request/answer/tick/abort/cancel for teaching |
| `NoMoreSpellbooks.java` | Logout hook clears offers and aborts a live session |
| `client/NmsClientData.java` | `teachEnabled` / `teachRange`, pending-offer state |
| `client/NmsClient.java` | Ticks the offer countdown, opens `TeachOfferScreen` |
| `client/ui/CodexController.java` | `Tab.TEACH`, teach rows, per-spell chosen level, teach action |
| `client/ui/CodexScreen.java` | Fourth tab + teach row controls |
| `client/ui/BookCodexScreen.java` | Fourth tab + teach row controls |
| `src/main/resources/assets/nomorespellbooks/lang/en_us.json` | Game-rule, screen, button and message strings |
| `CHANGELOG.md` | Feature entry |

---

### Task 1: Pure teaching rules + JUnit setup

**Files:**
- Modify: `build.gradle` (dependencies block, ends line 65)
- Create: `src/main/java/com/nms/nomorespellbooks/logic/TeachRules.java`
- Test: `src/test/java/com/nms/nomorespellbooks/logic/TeachRulesTest.java`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `TeachRules.clampTeachLevel(int requested, int spellMin, int spellMax, int teacherCap) -> int`
  - `TeachRules.canTeach(int teacherCap, int learnerCap, int level) -> boolean`
  - `TeachRules.inRange(double distanceSq, int range) -> boolean`

- [ ] **Step 1: Add JUnit 5 to the build**

This source set has no tests yet. Append to the `dependencies { ... }` block in `build.gradle` (after the `runtimeOnly fg.deobf('libs:player-animation-lib-forge:1.0.2-rc1+1.20')` line, still inside the braces):

```groovy
    // Unit tests for the pure-logic classes (no Minecraft on the test classpath).
    testImplementation platform('org.junit:junit-bom:5.10.2')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
```

And after the existing `tasks.withType(JavaCompile).configureEach { ... }` block, add:

```groovy
tasks.named('test') {
    useJUnitPlatform()
}
```

- [ ] **Step 2: Write the failing test**

Create `src/test/java/com/nms/nomorespellbooks/logic/TeachRulesTest.java`:

```java
package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeachRulesTest {

    @Test
    void clampsToTheTeachersOwnCap() {
        // Teacher knows it at 3, spell allows 10: asking for 7 teaches 3.
        assertEquals(3, TeachRules.clampTeachLevel(7, 1, 10, 3));
    }

    @Test
    void clampsToTheSpellsMaxLevel() {
        assertEquals(5, TeachRules.clampTeachLevel(9, 1, 5, 8));
    }

    @Test
    void clampsUpToTheSpellsMinLevel() {
        assertEquals(3, TeachRules.clampTeachLevel(1, 3, 10, 8));
    }

    @Test
    void capWinsWhenItIsBelowTheSpellMinimum() {
        // Degenerate: teacher's cap is under the spell's own minimum level.
        assertEquals(2, TeachRules.clampTeachLevel(5, 4, 10, 2));
    }

    @Test
    void teachesWhenTheLearnerGainsALevel() {
        assertTrue(TeachRules.canTeach(5, 2, 5));
    }

    @Test
    void refusesWhenTheLearnerAlreadyKnowsItThatWell() {
        assertFalse(TeachRules.canTeach(5, 5, 5));
        assertFalse(TeachRules.canTeach(5, 6, 5));
    }

    @Test
    void refusesWhenTheTeacherDoesNotKnowItThatWell() {
        assertFalse(TeachRules.canTeach(2, 0, 3));
    }

    @Test
    void refusesLevelZero() {
        assertFalse(TeachRules.canTeach(5, 0, 0));
    }

    @Test
    void rangeIncludesTheBoundary() {
        assertTrue(TeachRules.inRange(64.0, 8));   // exactly 8 blocks
        assertFalse(TeachRules.inRange(64.01, 8));
    }

    @Test
    void nonPositiveRangeMeansUnlimited() {
        assertTrue(TeachRules.inRange(1_000_000.0, 0));
        assertTrue(TeachRules.inRange(1_000_000.0, -1));
    }
}
```

- [ ] **Step 3: Run the test to verify it fails**

Run: `./gradlew test`
Expected: compilation failure — `cannot find symbol: class TeachRules`.

- [ ] **Step 4: Write the implementation**

Create `src/main/java/com/nms/nomorespellbooks/logic/TeachRules.java`:

```java
package com.nms.nomorespellbooks.logic;

/**
 * Pure decision logic for teaching a spell to another player. No Minecraft dependencies, so the
 * rules are unit-testable; {@code NmsServerHandler} looks the players up and delegates here.
 */
public final class TeachRules {
    private TeachRules() {}

    /**
     * The level actually taught: the teacher's request clamped to the spell's own bounds and to
     * what the teacher knows. A cap below the spell's minimum level wins, mirroring
     * {@link InstallRules#clampLevel}.
     */
    public static int clampTeachLevel(int requested, int spellMin, int spellMax, int teacherCap) {
        int hi = Math.min(spellMax, teacherCap);
        int lo = Math.max(1, spellMin);
        if (lo > hi) return hi; // degenerate; cap wins
        return Math.max(lo, Math.min(requested, hi));
    }

    /**
     * Whether this teaching is allowed at all: the teacher must know the spell at least this well
     * and the learner must actually gain something from it.
     */
    public static boolean canTeach(int teacherCap, int learnerCap, int level) {
        return level >= 1 && teacherCap >= level && level > learnerCap;
    }

    /**
     * Whether the pair are close enough, in squared blocks so the caller never needs a {@code sqrt}.
     * A range of 0 or less means unlimited.
     */
    public static boolean inRange(double distanceSq, int range) {
        if (range <= 0) return true;
        return distanceSq <= (double) range * (double) range;
    }
}
```

- [ ] **Step 5: Run the tests to verify they pass**

Run: `./gradlew test`
Expected: PASS, 10 tests.

- [ ] **Step 6: Commit**

```bash
git add "1.20.1 forge+neoforge/build.gradle" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/logic/TeachRules.java" "1.20.1 forge+neoforge/src/test/java/com/nms/nomorespellbooks/logic/TeachRulesTest.java"
git commit -m "$(cat <<'EOF'
Add TeachRules pure logic and JUnit to the 1.20.1 build

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 2: `SpellTask` gains the TEACH/STUDY kinds and a partner

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/data/SpellTask.java` (whole file)

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `SpellTask.Kind.TEACH`, `SpellTask.Kind.STUDY`
  - Canonical constructor `SpellTask(Kind, ResourceLocation, int level, int slot, int ticksLeft, int totalTicks, @Nullable UUID partner)`
  - Six-argument convenience constructor (partner `null`) — keeps every existing `new SpellTask(...)` call compiling
  - `SpellTask.partner() -> @Nullable UUID`, `SpellTask.isSession() -> boolean`

- [ ] **Step 1: Rewrite the record**

Replace the whole of `data/SpellTask.java` with:

```java
package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * A learn, install or teaching action a player is part-way through, when the world's game rules make
 * those actions take time. One task per player at a time: research is something you finish or
 * abandon, not something you queue.
 *
 * @param slot    for {@link Kind#LEARN}, the inventory slot the scroll was read from, so the task can
 *                be abandoned if the player gets rid of it mid-research; unused ({@code -1}) for
 *                installs and for both teaching kinds.
 * @param partner for {@link Kind#TEACH} and {@link Kind#STUDY}, the other player in the session;
 *                {@code null} for the solo kinds.
 */
public record SpellTask(Kind kind, ResourceLocation spellId, int level, int slot,
                        int ticksLeft, int totalTicks, @Nullable UUID partner) {

    /** Solo task: no partner. */
    public SpellTask(Kind kind, ResourceLocation spellId, int level, int slot,
                     int ticksLeft, int totalTicks) {
        this(kind, spellId, level, slot, ticksLeft, totalTicks, null);
    }

    public enum Kind implements StringRepresentable {
        LEARN("learn"), INSTALL("install"), TEACH("teach"), STUDY("study");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) { this.name = name; }

        @Override public String getSerializedName() { return name; }
    }

    public static final Codec<SpellTask> CODEC = RecordCodecBuilder.create(i -> i.group(
        Kind.CODEC.fieldOf("kind").forGetter(SpellTask::kind),
        ResourceLocation.CODEC.fieldOf("spell").forGetter(SpellTask::spellId),
        Codec.INT.fieldOf("level").forGetter(SpellTask::level),
        Codec.INT.optionalFieldOf("slot", -1).forGetter(SpellTask::slot),
        Codec.INT.fieldOf("ticks_left").forGetter(SpellTask::ticksLeft),
        Codec.INT.fieldOf("total_ticks").forGetter(SpellTask::totalTicks),
        UUIDUtil.STRING_CODEC.optionalFieldOf("partner")
            .forGetter(t -> Optional.ofNullable(t.partner()))
    ).apply(i, (kind, spell, level, slot, left, total, partner) ->
        new SpellTask(kind, spell, level, slot, left, total, partner.orElse(null))));

    /** True for the two halves of a teaching session, which are driven as a pair. */
    public boolean isSession() { return kind == Kind.TEACH || kind == Kind.STUDY; }

    public SpellTask withTicksLeft(int ticks) {
        return new SpellTask(kind, spellId, level, slot, Math.max(0, ticks), totalTicks, partner);
    }

    public boolean done() { return ticksLeft <= 0; }

    /** Completion fraction in {@code [0,1]}, for progress bars. */
    public float progress() {
        if (totalTicks <= 0) return 1f;
        return Math.max(0f, Math.min(1f, 1f - (float) ticksLeft / totalTicks));
    }
}
```

- [ ] **Step 2: Verify it compiles**

Run: `./gradlew compileJava`
Expected: BUILD SUCCESSFUL. (The `SyncTask` network codec still round-trips only the six old fields; Task 4 fixes that. An old saved `LEARN` task decodes unchanged because `partner` is optional.)

- [ ] **Step 3: Run the tests**

Run: `./gradlew test`
Expected: PASS, 10 tests (unchanged).

- [ ] **Step 4: Commit**

```bash
git add "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/data/SpellTask.java"
git commit -m "$(cat <<'EOF'
Add teach/study task kinds and a partner to SpellTask

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 3: The two teaching game rules

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/world/NmsGameRules.java`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `NmsGameRules.teachEnabled(@Nullable Level) -> boolean` (default `true`)
  - `NmsGameRules.teachRange(@Nullable Level) -> int` (default `8`, never negative)

- [ ] **Step 1: Declare the keys**

In `NmsGameRules`, after the existing `MAX_INSTALLED` field declaration, add:

```java
    public static GameRules.Key<GameRules.BooleanValue> TEACH_ENABLED;
    public static GameRules.Key<GameRules.IntegerValue> TEACH_RANGE;
```

- [ ] **Step 2: Register them**

In `register()`, after the `MAX_INSTALLED = GameRules.register(...)` statement, add:

```java
        TEACH_ENABLED = GameRules.register("nmsSpellTeachEnabled", GameRules.Category.PLAYER,
            GameRules.BooleanValue.create(true, (server, v) -> broadcast(server)));
        TEACH_RANGE = GameRules.register("nmsSpellTeachRange", GameRules.Category.PLAYER,
            GameRules.IntegerValue.create(8, (server, v) -> broadcast(server)));
```

- [ ] **Step 3: Add the readers**

After the existing `maxInstalled(...)` method, add:

```java
    /** Whether players may teach each other spells in this world. */
    public static boolean teachEnabled(@Nullable Level level) {
        return bool(level, TEACH_ENABLED, true);
    }

    /** How far apart a teacher and learner may be during a timed teaching; 0 = unlimited. */
    public static int teachRange(@Nullable Level level) {
        return Math.max(0, integer(level, TEACH_RANGE, 8));
    }
```

Also extend the class javadoc's `<pre>` block with the two new rules:

```
 *   /gamerule nmsSpellTeachEnabled true
 *   /gamerule nmsSpellTeachRange 8
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/world/NmsGameRules.java"
git commit -m "$(cat <<'EOF'
Add per-world teaching enable and range game rules

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 4: Payloads, settings fields and network registration

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsPayloads.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsNetwork.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/client/NmsClientData.java`

**Interfaces:**
- Consumes: `SpellTask.partner()` (Task 2), `NmsGameRules.teachEnabled/teachRange` (Task 3).
- Produces:
  - `NmsPayloads.TeachRequest(UUID target, ResourceLocation spellId, int level)`
  - `NmsPayloads.TeachOffer(UUID teacher, String teacherName, ResourceLocation spellId, int level, int ticks)`
  - `NmsPayloads.TeachAnswer(boolean accept)`
  - `NmsPayloads.SyncSettings(..., boolean teachEnabled, int teachRange, Map<ResourceLocation, SpellTimes.Entry> times)`
  - `NmsClientData.teachEnabled` / `NmsClientData.teachRange`
  - `NmsClientData.pendingOffer` / `pendingOfferTicks` / `onTeachOffer(TeachOffer)` / `tickOffer()` / `clearOffer()`
  - Server entry points referenced here and written in Task 6: `NmsServerHandler.teachRequest(TeachRequest, ServerPlayer)`, `NmsServerHandler.teachAnswer(TeachAnswer, ServerPlayer)`

- [ ] **Step 1: Add the three message records**

In `NmsPayloads`, add `import java.util.UUID;` and, after the `CancelTask` record, add:

```java
    /** Teacher → server: offer to teach {@code spellId} at {@code level} to the player {@code target}. */
    public record TeachRequest(UUID target, ResourceLocation spellId, int level) {}

    /** Server → learner: an offer waiting for an answer. {@code ticks} is the research it will cost. */
    public record TeachOffer(UUID teacher, String teacherName, ResourceLocation spellId,
                             int level, int ticks) {}

    /** Learner → server: the answer to the pending offer. */
    public record TeachAnswer(boolean accept) {}
```

- [ ] **Step 2: Extend `SyncSettings`**

Replace the `SyncSettings` record declaration in `NmsPayloads` with:

```java
    public record SyncSettings(boolean learnTakesTime, int learnBaseTicks, int learnTicksPerLevel,
                               boolean installTakesTime, int installTicks, int maxInstalled,
                               boolean teachEnabled, int teachRange,
                               Map<ResourceLocation, SpellTimes.Entry> times) {}
```

- [ ] **Step 3: Update the `SyncSettings` codec and sender**

In `NmsNetwork`, inside the id-10 `SyncSettings` builder, add to the encoder immediately after `buf.writeVarInt(m.maxInstalled());`:

```java
                buf.writeBoolean(m.teachEnabled());
                buf.writeVarInt(m.teachRange());
```

and in the decoder, immediately after `int maxInstalled = buf.readVarInt();`:

```java
                boolean teachEnabled = buf.readBoolean();
                int teachRange = buf.readVarInt();
```

then change that decoder's return to:

```java
                return new NmsPayloads.SyncSettings(learnTime, base, perLevel, installTime,
                    installTicks, maxInstalled, teachEnabled, teachRange, times);
```

In `sendSettings(ServerPlayer)`, change the constructed payload to pass the two new values after `NmsGameRules.maxInstalled(level)`:

```java
            NmsGameRules.maxInstalled(level),
            NmsGameRules.teachEnabled(level),
            NmsGameRules.teachRange(level),
            SpellTimesReload.active().view()));
```

- [ ] **Step 4: Carry `partner` in the `SyncTask` codec**

In the id-9 `SyncTask` builder, add to the encoder after `buf.writeVarInt(t.totalTicks());`:

```java
                buf.writeBoolean(t.partner() != null);
                if (t.partner() != null) buf.writeUUID(t.partner());
```

and replace the decoder's tail (from `int total = buf.readVarInt();`) with:

```java
                int total = buf.readVarInt();
                java.util.UUID partner = buf.readBoolean() ? buf.readUUID() : null;
                return new NmsPayloads.SyncTask(
                    new SpellTask(kind, id, level, slot, left, total, partner));
```

- [ ] **Step 5: Register the three new messages**

In `NmsNetwork.register()`, after the id-10 `SyncSettings` block, add:

```java
        CHANNEL.messageBuilder(NmsPayloads.TeachRequest.class, 11, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> {
                buf.writeUUID(m.target());
                buf.writeResourceLocation(m.spellId());
                buf.writeVarInt(m.level());
            })
            .decoder(buf -> new NmsPayloads.TeachRequest(
                buf.readUUID(), buf.readResourceLocation(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.teachRequest(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.TeachOffer.class, 12, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeUUID(m.teacher());
                buf.writeUtf(m.teacherName(), 64);
                buf.writeResourceLocation(m.spellId());
                buf.writeVarInt(m.level());
                buf.writeVarInt(m.ticks());
            })
            .decoder(buf -> new NmsPayloads.TeachOffer(
                buf.readUUID(), buf.readUtf(64), buf.readResourceLocation(),
                buf.readVarInt(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> { NmsClientData.onTeachOffer(m); ctx.get().setPacketHandled(true); })
            .add();

        CHANNEL.messageBuilder(NmsPayloads.TeachAnswer.class, 13, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> buf.writeBoolean(m.accept()))
            .decoder(buf -> new NmsPayloads.TeachAnswer(buf.readBoolean()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.teachAnswer(m, sp)))
            .add();
```

- [ ] **Step 6: Add the client-side state**

In `NmsClientData`, after the `maxInstalled` field, add:

```java
    public static volatile boolean teachEnabled = true;
    public static volatile int teachRange = 8;
```

After the `task` field, add:

```java
    /** A teach offer waiting for this player's answer, or null. Client side only. */
    @Nullable
    public static volatile NmsPayloads.TeachOffer pendingOffer = null;

    /** Ticks left before {@link #pendingOffer} lapses; counted down locally. */
    public static volatile int pendingOfferTicks = 0;
```

In `onSyncSettings`, after `maxInstalled = p.maxInstalled();`, add:

```java
        teachEnabled = p.teachEnabled();
        teachRange = p.teachRange();
```

And add these methods next to `tickTask()`:

```java
    public static void onTeachOffer(NmsPayloads.TeachOffer p) {
        pendingOffer = p;
        pendingOfferTicks = 600; // matches TeachOffers.TTL_TICKS on the server
        dirty = true;
    }

    /** Count the pending offer down; it disappears on its own when the server's TTL would lapse. */
    public static void tickOffer() {
        if (pendingOffer == null) return;
        if (pendingOfferTicks > 0) pendingOfferTicks--;
        if (pendingOfferTicks <= 0) clearOffer();
    }

    public static void clearOffer() {
        pendingOffer = null;
        pendingOfferTicks = 0;
        dirty = true;
    }
```

- [ ] **Step 7: Verify it compiles**

Run: `./gradlew compileJava`
Expected: FAIL with `cannot find symbol: method teachRequest(...)` / `teachAnswer(...)` on `NmsServerHandler` — those arrive in Task 6. This is the expected intermediate state; do not stub them.

- [ ] **Step 8: Commit**

Committing a knowingly non-compiling tree is wrong, so **do not commit yet**. Continue to Task 5 and Task 6; Task 6 ends with the commit that covers Tasks 4–6.

---

### Task 5: The offer store

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/data/TeachOffers.java`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `TeachOffers.TTL_TICKS` (`int`, 600)
  - `TeachOffers.Offer(UUID teacher, ResourceLocation spellId, int level, long expiresAtGameTime)`
  - `put(UUID learner, Offer)`, `get(UUID learner, long gameTime) -> @Nullable Offer`, `hasPending(UUID, long) -> boolean`, `take(UUID, long) -> @Nullable Offer`, `forget(UUID player)`

- [ ] **Step 1: Write the class**

Create `src/main/java/com/nms/nomorespellbooks/data/TeachOffers.java`:

```java
package com.nms.nomorespellbooks.data;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Teaching offers waiting for an answer. Server side only and deliberately not persisted: an offer
 * is a live handshake between two online players, so anything still pending at shutdown is stale.
 * Keyed by the learner, who may only have one offer waiting at a time.
 */
public final class TeachOffers {
    private TeachOffers() {}

    /** How long an unanswered offer stands: 30 seconds. */
    public static final int TTL_TICKS = 600;

    /** @param expiresAtGameTime level game time after which the offer is dead. */
    public record Offer(UUID teacher, ResourceLocation spellId, int level, long expiresAtGameTime) {}

    private static final Map<UUID, Offer> PENDING = new ConcurrentHashMap<>();

    public static void put(UUID learner, Offer offer) { PENDING.put(learner, offer); }

    /** The learner's live offer, or null when there is none or it has lapsed (lapsed ones are dropped). */
    @Nullable
    public static Offer get(UUID learner, long gameTime) {
        Offer offer = PENDING.get(learner);
        if (offer == null) return null;
        if (gameTime > offer.expiresAtGameTime()) {
            PENDING.remove(learner, offer);
            return null;
        }
        return offer;
    }

    public static boolean hasPending(UUID learner, long gameTime) {
        return get(learner, gameTime) != null;
    }

    /** Read and remove the learner's live offer. */
    @Nullable
    public static Offer take(UUID learner, long gameTime) {
        Offer offer = get(learner, gameTime);
        if (offer != null) PENDING.remove(learner, offer);
        return offer;
    }

    /** Drop every offer this player is either side of; called on logout. */
    public static void forget(UUID player) {
        PENDING.remove(player);
        PENDING.entrySet().removeIf(e -> e.getValue().teacher().equals(player));
    }
}
```

- [ ] **Step 2: Verify it compiles**

Run: `./gradlew compileJava`
Expected: still the two `NmsServerHandler` errors from Task 4, and no new ones. Task 6 clears them.

---

### Task 6: Server side — request, answer, and the instant grant

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java`

**Interfaces:**
- Consumes: `TeachRules` (Task 1), `SpellTask.Kind.TEACH/STUDY` + `partner` (Task 2), `NmsGameRules.teachEnabled/teachRange` (Task 3), `NmsPayloads.TeachRequest/TeachOffer/TeachAnswer` (Task 4), `TeachOffers` (Task 5).
- Produces:
  - `NmsServerHandler.teachRequest(NmsPayloads.TeachRequest, ServerPlayer teacher)`
  - `NmsServerHandler.teachAnswer(NmsPayloads.TeachAnswer, ServerPlayer learner)`
  - `NmsServerHandler.partner(ServerPlayer, SpellTask) -> @Nullable ServerPlayer` (package-private helpers used by Task 7)
  - `NmsServerHandler.finishTeach(ServerPlayer teacher, ServerPlayer learner, ResourceLocation, int level)`

- [ ] **Step 1: Add the imports**

At the top of `NmsServerHandler`, add:

```java
import com.nms.nomorespellbooks.data.TeachOffers;
import com.nms.nomorespellbooks.logic.TeachRules;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.UUID;
```

- [ ] **Step 2: Add an `inform` helper**

Next to the existing `refuse` helper in the `// ---- helpers` section, add:

```java
    /** Same channel as {@link #refuse}, for messages that are not refusals. */
    private static void inform(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }

    /** The other player in a teaching session, or null when they are offline. */
    @Nullable
    static ServerPlayer partner(ServerPlayer player, SpellTask task) {
        UUID id = task.partner();
        if (id == null) return null;
        MinecraftServer server = player.getServer();
        return server == null ? null : server.getPlayerList().getPlayer(id);
    }

    /** A player's name for messages addressed to the other side of a session. */
    private static String nameOf(ServerPlayer player) {
        return player.getGameProfile().getName();
    }
```

- [ ] **Step 3: Add the teaching section**

After the `// ---- timed learn / install tasks` section (i.e. after `finishLearn`), add:

```java
    // ---- teaching --------------------------------------------------------

    /**
     * A teacher's offer to teach one spell to a nearby player. Every rejection is reported to the
     * teacher rather than dropped, so a refused offer is never a mystery. Success stores a
     * short-lived offer and sends the prompt to the learner; nothing is granted until they accept.
     */
    public static void teachRequest(NmsPayloads.TeachRequest p, ServerPlayer teacher) {
        if (teacher == null) return;
        if (!NmsGameRules.teachEnabled(teacher.level())) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_disabled"));
            return;
        }
        AbstractSpell spell = IronsSpellsBridge.spell(p.spellId());
        if (spell == null) return;

        MinecraftServer server = teacher.getServer();
        ServerPlayer learner = server == null ? null : server.getPlayerList().getPlayer(p.target());
        if (learner == null || learner == teacher || learner.level() != teacher.level()) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_no_target"));
            return;
        }
        if (!TeachRules.inRange(teacher.distanceToSqr(learner), NmsGameRules.teachRange(teacher.level()))) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_too_far", nameOf(learner)));
            return;
        }

        int teacherCap = NmsAttachments.learned(teacher).cap(p.spellId());
        int level = TeachRules.clampTeachLevel(p.level(), IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), teacherCap);
        if (!TeachRules.canTeach(teacherCap, NmsAttachments.learned(learner).cap(p.spellId()), level)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_knows_already", nameOf(learner)));
            return;
        }
        // The learner's own unlock gate applies: knowing a spell does not let you hand someone else
        // an Eldritch spell they have not researched.
        if (IronsSpellsBridge.isLockedFor(spell, learner)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_locked", nameOf(learner)));
            return;
        }
        if (!NmsAttachments.task(teacher).isEmpty() || !NmsAttachments.task(learner).isEmpty()) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_busy", nameOf(learner)));
            return;
        }

        long now = teacher.level().getGameTime();
        if (TeachOffers.hasPending(learner.getUUID(), now)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_pending", nameOf(learner)));
            return;
        }

        TeachOffers.put(learner.getUUID(),
            new TeachOffers.Offer(teacher.getUUID(), p.spellId(), level, now + TeachOffers.TTL_TICKS));
        NmsNetwork.toPlayer(learner, new NmsPayloads.TeachOffer(teacher.getUUID(), nameOf(teacher),
            p.spellId(), level, learnTicks(teacher, p.spellId(), level)));
        inform(teacher, Component.translatable("message.nomorespellbooks.teach_offer_sent", nameOf(learner)));
    }

    /**
     * The learner's answer. Accepting re-runs the whole validation — the pair may have walked apart
     * or started other research while the prompt was up — then either grants outright or starts the
     * paired STUDY/TEACH tasks.
     */
    public static void teachAnswer(NmsPayloads.TeachAnswer p, ServerPlayer learner) {
        if (learner == null) return;
        TeachOffers.Offer offer = TeachOffers.take(learner.getUUID(), learner.level().getGameTime());
        if (offer == null) return; // already answered, or lapsed

        MinecraftServer server = learner.getServer();
        ServerPlayer teacher = server == null ? null : server.getPlayerList().getPlayer(offer.teacher());

        if (!p.accept()) {
            if (teacher != null)
                inform(teacher, Component.translatable("message.nomorespellbooks.teach_declined", nameOf(learner)));
            return;
        }
        if (teacher == null) {
            inform(learner, Component.translatable("message.nomorespellbooks.teach_partner_gone"));
            return;
        }
        if (!teachStillPossible(teacher, learner, offer.spellId(), offer.level())) {
            inform(learner, Component.translatable("message.nomorespellbooks.teach_partner_gone"));
            inform(teacher, Component.translatable("message.nomorespellbooks.teach_partner_gone"));
            return;
        }

        int ticks = learnTicks(teacher, offer.spellId(), offer.level());
        if (ticks <= 0) {
            finishTeach(teacher, learner, offer.spellId(), offer.level());
            return;
        }

        NmsAttachments.task(learner).set(new SpellTask(SpellTask.Kind.STUDY, offer.spellId(),
            offer.level(), -1, ticks, ticks, teacher.getUUID()));
        NmsAttachments.task(teacher).set(new SpellTask(SpellTask.Kind.TEACH, offer.spellId(),
            offer.level(), -1, ticks, ticks, learner.getUUID()));
        inform(learner, Component.translatable("message.nomorespellbooks.teach_started_learner",
            spellName(learner, offer.spellId()), nameOf(teacher), formatTicks(ticks)));
        inform(teacher, Component.translatable("message.nomorespellbooks.teach_started_teacher",
            spellName(teacher, offer.spellId()), nameOf(learner), formatTicks(ticks)));
        syncTo(learner);
        syncTo(teacher);
    }

    /** Every precondition a teaching needs, checked from scratch. Used on accept and on every tick. */
    static boolean teachStillPossible(ServerPlayer teacher, ServerPlayer learner,
                                      ResourceLocation id, int level) {
        if (!NmsGameRules.teachEnabled(teacher.level())) return false;
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return false;
        if (learner.level() != teacher.level()) return false;
        if (!TeachRules.inRange(teacher.distanceToSqr(learner), NmsGameRules.teachRange(teacher.level()))) return false;
        if (IronsSpellsBridge.isLockedFor(spell, learner)) return false;
        return TeachRules.canTeach(NmsAttachments.learned(teacher).cap(id),
            NmsAttachments.learned(learner).cap(id), level);
    }

    /** Grant the taught spell, end both halves of the session, and tell both players. */
    static void finishTeach(ServerPlayer teacher, ServerPlayer learner, ResourceLocation id, int level) {
        NmsAttachments.learned(learner).learn(id, level);
        IronsSpellsBridge.markIronsLearned(learner, id);
        NmsAttachments.task(learner).clear();
        NmsAttachments.task(teacher).clear();
        inform(learner, Component.translatable("message.nomorespellbooks.teach_finished_learner",
            spellName(learner, id), nameOf(teacher)));
        inform(teacher, Component.translatable("message.nomorespellbooks.teach_finished_teacher",
            spellName(teacher, id), nameOf(learner)));
        syncTo(learner);
        syncTo(teacher);
    }
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Run the tests**

Run: `./gradlew test`
Expected: PASS, 10 tests.

- [ ] **Step 6: Commit Tasks 4–6 together**

```bash
git add "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/network/NmsPayloads.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/network/NmsNetwork.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/NmsClientData.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/data/TeachOffers.java"
git commit -m "$(cat <<'EOF'
Add the teach offer handshake and its payloads

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 7: Server side — ticking, aborting, cancelling, logout

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java` (`tickTask`, `stillValid`, `cancelTask`)
- Modify: `src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java` (`onLogout`)

**Interfaces:**
- Consumes: `partner(...)`, `teachStillPossible(...)`, `finishTeach(...)` (Task 6).
- Produces: `NmsServerHandler.endSession(ServerPlayer, SpellTask)`, `NmsServerHandler.onLogout(ServerPlayer)`.

- [ ] **Step 1: Extend `stillValid` for the session kinds**

In `stillValid(ServerPlayer, SpellTask)`, insert this block immediately after the existing
`if (IronsSpellsBridge.isLockedFor(spell, player)) return false;` line:

```java
        if (task.isSession()) {
            ServerPlayer other = partner(player, task);
            if (other == null) return false;
            // The partner must still be holding the opposite half of this exact session.
            SpellTask theirs = NmsAttachments.task(other).get();
            if (theirs == null || !theirs.isSession()) return false;
            if (theirs.kind() == task.kind()) return false;
            if (!theirs.spellId().equals(task.spellId())) return false;
            if (theirs.partner() == null || !theirs.partner().equals(player.getUUID())) return false;

            ServerPlayer teacher = task.kind() == SpellTask.Kind.TEACH ? player : other;
            ServerPlayer learner = task.kind() == SpellTask.Kind.TEACH ? other : player;
            return teachStillPossible(teacher, learner, task.spellId(), task.level());
        }
```

- [ ] **Step 2: End both halves when one aborts**

Add this method next to `cancelTask`:

```java
    /**
     * Clear the other half of a teaching session and tell that player. Called whenever one side ends:
     * cancelled, aborted, or logged out. Safe for solo tasks (they have no partner).
     */
    static void endSession(ServerPlayer player, @Nullable SpellTask task) {
        if (task == null || !task.isSession()) return;
        ServerPlayer other = partner(player, task);
        if (other == null) return;
        SpellTask theirs = NmsAttachments.task(other).get();
        if (theirs == null || !theirs.isSession()) return;
        if (theirs.partner() == null || !theirs.partner().equals(player.getUUID())) return;
        NmsAttachments.task(other).clear();
        other.displayClientMessage(
            Component.translatable("message.nomorespellbooks.teach_interrupted"), true);
        syncTo(other);
    }
```

- [ ] **Step 3: Call it from the abort path**

In `tickTask`, the abort branch currently reads:

```java
        if (!stillValid(player, task)) {
            store.clear();
            player.displayClientMessage(
```

Change it to clear the partner first:

```java
        if (!stillValid(player, task)) {
            store.clear();
            endSession(player, task);
            player.displayClientMessage(
```

- [ ] **Step 4: Make the timing rule and completion session-aware**

In `tickTask`, replace the `boolean timed = ...` statement with:

```java
        // Teaching is timed by the same rule as learning from a scroll.
        boolean timed = switch (task.kind()) {
            case LEARN, TEACH, STUDY -> NmsGameRules.learnTakesTime(player.level());
            case INSTALL -> NmsGameRules.installTakesTime(player.level());
        };
```

Immediately after `SpellTask next = timed ? ... : ...;`, insert:

```java
        if (next.done() && task.kind() == SpellTask.Kind.TEACH) {
            // Only the learner's STUDY task completes a teaching; hold the mirror at zero until it does.
            store.set(next);
            return;
        }
```

Then replace the completion block (the code from `store.clear();` down to the `syncTo(player);` that ends the method) with:

```java
        store.clear();
        if (task.kind() == SpellTask.Kind.STUDY) {
            ServerPlayer teacher = partner(player, task);
            if (teacher == null) {
                player.displayClientMessage(Component.translatable(
                    "message.nomorespellbooks.teach_interrupted"), true);
                syncTo(player);
                return;
            }
            finishTeach(teacher, player, task.spellId(), task.level());
            return;
        }
        if (task.kind() == SpellTask.Kind.LEARN) {
            finishLearn(player, task.slot(), task.spellId(), task.level());
        } else {
            applyInstall(player, task.spellId(), task.level());
        }
        player.displayClientMessage(Component.translatable(
            task.kind() == SpellTask.Kind.LEARN
                ? "message.nomorespellbooks.learn_finished"
                : "message.nomorespellbooks.install_finished",
            spellName(player, task.spellId())), true);
        syncTo(player);
```

- [ ] **Step 5: Cancel ends the partner too**

Replace the body of `cancelTask(ServerPlayer)` with:

```java
    public static void cancelTask(ServerPlayer player) {
        if (player == null) return;
        ActiveTask store = NmsAttachments.task(player);
        SpellTask task = store.get();
        if (task == null) return;
        store.clear();
        endSession(player, task);
        player.displayClientMessage(Component.translatable("message.nomorespellbooks.task_cancelled"), true);
        syncTo(player);
    }
```

- [ ] **Step 6: Logout drops offers and ends the session**

Add to `NmsServerHandler`:

```java
    /** Logout: drop this player's offers and end any teaching session they were half of. */
    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        TeachOffers.forget(player.getUUID());
        SpellTask task = NmsAttachments.task(player).get();
        if (task != null && task.isSession()) {
            NmsAttachments.task(player).clear();
            endSession(player, task);
        }
    }
```

In `NoMoreSpellbooks.onLogout`, call it **before** the existing unload (which flushes to NBT and drops the caches):

```java
    private void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            com.nms.nomorespellbooks.network.NmsServerHandler.onLogout(sp);
            com.nms.nomorespellbooks.data.NmsAttachments.unload(sp);
        }
    }
```

- [ ] **Step 7: Verify it compiles and tests pass**

Run: `./gradlew compileJava test`
Expected: BUILD SUCCESSFUL, 10 tests pass.

- [ ] **Step 8: Commit**

```bash
git add "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java"
git commit -m "$(cat <<'EOF'
Drive paired teaching tasks and end both halves together

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 8: The learner's offer prompt

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/client/ui/TeachOfferScreen.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/client/NmsClient.java`

**Interfaces:**
- Consumes: `NmsClientData.pendingOffer` / `pendingOfferTicks` / `tickOffer()` / `clearOffer()` (Task 4), `NmsPayloads.TeachAnswer` (Task 4).
- Produces: `TeachOfferScreen(NmsPayloads.TeachOffer offer)`.

- [ ] **Step 1: Write the screen**

Create `src/main/java/com/nms/nomorespellbooks/client/ui/TeachOfferScreen.java`:

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.network.NmsNetwork;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The learner's accept/decline prompt for a teaching offer. Does not pause the game and closes
 * itself when the offer lapses, so an ignored offer never traps the player in a screen.
 */
public class TeachOfferScreen extends Screen {

    private static final int PANEL_W = 220;
    private static final int PANEL_H = 96;

    private final NmsPayloads.TeachOffer offer;

    public TeachOfferScreen(NmsPayloads.TeachOffer offer) {
        super(Component.translatable("screen.nomorespellbooks.teach_offer"));
        this.offer = offer;
    }

    private String spellName() {
        AbstractSpell spell = IronsSpellsBridge.spell(offer.spellId());
        if (spell == null) return offer.spellId().toString();
        try { return spell.getSpellName(); } catch (Throwable t) { return offer.spellId().toString(); }
    }

    @Override
    protected void init() {
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;
        int btnW = (PANEL_W - 24) / 2;
        int btnY = top + PANEL_H - 26;

        addRenderableWidget(Button.builder(
            Component.translatable("button.nomorespellbooks.accept"), b -> answer(true))
            .bounds(left + 8, btnY, btnW, 18).build());
        addRenderableWidget(Button.builder(
            Component.translatable("button.nomorespellbooks.decline"), b -> answer(false))
            .bounds(left + PANEL_W - 8 - btnW, btnY, btnW, 18).build());
    }

    private void answer(boolean accept) {
        NmsNetwork.toServer(new NmsPayloads.TeachAnswer(accept));
        NmsClientData.clearOffer();
        this.onClose();
    }

    @Override
    public void tick() {
        // The offer counts down in NmsClientData; when it lapses there is nothing left to answer.
        if (NmsClientData.pendingOffer == null) this.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;
        Palette.panel(g, left, top, PANEL_W, PANEL_H);

        g.drawCenteredString(this.font, this.title, left + PANEL_W / 2, top + 8, Palette.TEXT_HEADER);
        g.drawCenteredString(this.font, Component.translatable(
                "label.nomorespellbooks.teach_offer_line",
                offer.teacherName(), spellName(), offer.level()),
            left + PANEL_W / 2, top + 26, Palette.TEXT_HEADER);
        g.drawCenteredString(this.font, offer.ticks() > 0
                ? Component.translatable("label.nomorespellbooks.teach_offer_time",
                    CodexController.formatTicks(offer.ticks()))
                : Component.translatable("label.nomorespellbooks.teach_offer_instant"),
            left + PANEL_W / 2, top + 40, Palette.TEXT_SECOND);
        g.drawCenteredString(this.font, Component.translatable(
                "label.nomorespellbooks.teach_offer_expires",
                Math.max(0, NmsClientData.pendingOfferTicks / 20)),
            left + PANEL_W / 2, top + 54, Palette.TEXT_SECOND);

        super.render(g, mx, my, pt);
    }

    @Override public boolean isPauseScreen() { return false; }
}
```

- [ ] **Step 2: Open it from the client tick**

In `NmsClient.GameEvents.onClientTick`, after the existing `NmsClientData.tickTask();` line, add:

```java
            NmsClientData.tickOffer();
            var offer = NmsClientData.pendingOffer;
            if (offer != null && !(mc.screen instanceof com.nms.nomorespellbooks.client.ui.TeachOfferScreen)) {
                mc.setScreen(new com.nms.nomorespellbooks.client.ui.TeachOfferScreen(offer));
            }
```

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileJava`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/ui/TeachOfferScreen.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/NmsClient.java"
git commit -m "$(cat <<'EOF'
Show the learner an accept/decline prompt for a teaching offer

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 9: Codex controller — the Teach tab's data and actions

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java`
- Create: `src/main/java/com/nms/nomorespellbooks/client/ui/TeachTargetScreen.java`

**Interfaces:**
- Consumes: `NmsClientData.teachEnabled/teachRange` (Task 4), `SpellTask.Kind.TEACH/STUDY` (Task 2).
- Produces:
  - `CodexController.Tab.TEACH`
  - `CodexController.visibleTabs() -> Tab[]`, `CodexController.tabLabel(Tab) -> String`
  - `controller.teachLevel(ResourceLocation id, int lo, int hi) -> int`, `controller.setTeachLevel(ResourceLocation, int)`
  - `TeachTargetScreen(ResourceLocation spellId, int level, Screen parent)`

- [ ] **Step 1: Add the tab, its rows, and the level state**

In `CodexController`:

Change the enum to:

```java
    public enum Tab { INSTALLED, LEARNED, LEARN, TEACH }
```

Add these fields next to `rows`:

```java
    /** Per-spell level the player has dialled in on the Teach tab; defaults to their own cap. */
    private final Map<ResourceLocation, Integer> teachLevels = new HashMap<>();
```

Add to the `rebuildRows` switch:

```java
            case TEACH -> buildTeach(q, player);
```

Add these methods after `buildLearn`:

```java
    private void buildTeach(String q, Player player) {
        for (Map.Entry<ResourceLocation, Integer> le : NmsClientData.LEARNED.entrySet()) {
            ResourceLocation id = le.getKey();
            AbstractSpell spell = IronsSpellsBridge.spell(id);
            if (spell == null) continue;
            int cap = le.getValue();
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = IronsSpellsBridge.spellMax(spell);
            int hi = Math.min(max, cap);
            String name = nameOf(spell, id, player);
            if (!matches(q, name)) continue;
            int level = teachLevel(id, min, hi);
            int ticks = NmsClientData.learnTicksFor(id, level);
            String detail = "Teach Lv " + level + " / " + hi
                + (ticks > 0 ? "  ·  " + formatTicks(ticks) : "");
            rows.add(new Row(id, spell, name, detail, level, min, max, cap, -1, false, ticks));
        }
    }

    /** The level to teach {@code id} at, clamped into {@code [lo, hi]}; defaults to the cap. */
    public int teachLevel(ResourceLocation id, int lo, int hi) {
        int v = teachLevels.getOrDefault(id, hi);
        return Math.max(lo, Math.min(v, hi));
    }

    public void setTeachLevel(ResourceLocation id, int level) { teachLevels.put(id, level); }

    /** Tabs to draw: the Teach tab is hidden entirely on a world that disabled teaching. */
    public static Tab[] visibleTabs() {
        return NmsClientData.teachEnabled
            ? new Tab[]{Tab.INSTALLED, Tab.LEARNED, Tab.LEARN, Tab.TEACH}
            : new Tab[]{Tab.INSTALLED, Tab.LEARNED, Tab.LEARN};
    }

    public static String tabLabel(Tab tab) {
        return switch (tab) {
            case INSTALLED -> "Installed";
            case LEARNED -> "Learned";
            case LEARN -> "Learn";
            case TEACH -> "Teach";
        };
    }
```

- [ ] **Step 2: Map the new task kinds onto the Teach tab**

Replace `taskFor` with:

```java
    /** The row's in-progress task, or null when this row is not what the player is researching. */
    public static SpellTask taskFor(Row row, Tab tab) {
        SpellTask t = NmsClientData.task;
        if (t == null || !t.spellId().equals(row.id())) return null;
        return switch (tab) {
            case LEARN -> t.kind() == SpellTask.Kind.LEARN ? t : null;
            case TEACH -> t.isSession() ? t : null;
            case INSTALLED, LEARNED -> t.kind() == SpellTask.Kind.INSTALL ? t : null;
        };
    }
```

- [ ] **Step 3: Write the target picker**

Create `src/main/java/com/nms/nomorespellbooks/client/ui/TeachTargetScreen.java`:

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.logic.TeachRules;
import com.nms.nomorespellbooks.network.NmsNetwork;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks who to teach: every player the client can see within the world's teach range. The client
 * only knows about players inside its tracking distance, which is always wider than a sane teach
 * range, so this list matches what the server will accept.
 */
public class TeachTargetScreen extends Screen {

    private static final int PANEL_W = 200;
    private static final int ROW_H = 22;

    private final ResourceLocation spellId;
    private final int level;
    private final Screen parent;

    private int listedTargets = 0;

    public TeachTargetScreen(ResourceLocation spellId, int level, Screen parent) {
        super(Component.translatable("screen.nomorespellbooks.teach_target"));
        this.spellId = spellId;
        this.level = level;
        this.parent = parent;
    }

    private List<Player> nearby() {
        List<Player> out = new ArrayList<>();
        Minecraft mc = this.minecraft;
        if (mc == null || mc.level == null || mc.player == null) return out;
        int range = NmsClientData.teachRange;
        for (Player p : mc.level.players()) {
            if (p == mc.player) continue;
            if (!TeachRules.inRange(p.distanceToSqr(mc.player), range)) continue;
            out.add(p);
        }
        return out;
    }

    @Override
    protected void init() {
        List<Player> targets = nearby();
        listedTargets = targets.size();

        int panelH = 46 + Math.max(1, targets.size()) * ROW_H;
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - panelH) / 2;

        int y = top + 26;
        for (Player target : targets) {
            final java.util.UUID id = target.getUUID();
            addRenderableWidget(Button.builder(Component.literal(target.getName().getString()), b -> {
                NmsNetwork.toServer(new NmsPayloads.TeachRequest(id, spellId, level));
                back();
            }).bounds(left + 10, y, PANEL_W - 20, 18).build());
            y += ROW_H;
        }
        if (targets.isEmpty()) y += ROW_H;

        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> back())
            .bounds(left + 10, y + 2, PANEL_W - 20, 18).build());
    }

    private void back() {
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        int panelH = 46 + Math.max(1, listedTargets) * ROW_H;
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - panelH) / 2;
        Palette.panel(g, left, top, PANEL_W, panelH);
        g.drawCenteredString(this.font, this.title, left + PANEL_W / 2, top + 8, Palette.TEXT_HEADER);
        if (listedTargets == 0) {
            g.drawCenteredString(this.font,
                Component.translatable("label.nomorespellbooks.teach_no_targets"),
                left + PANEL_W / 2, top + 30, Palette.TEXT_SECOND);
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() { back(); }

    @Override public boolean isPauseScreen() { return false; }
}
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: FAIL — `CodexScreen` and `BookCodexScreen` have `switch` expressions over `Tab` that no longer cover every case (`the switch expression does not cover all possible input values`). Tasks 10 and 11 fix each screen. This is the expected intermediate state.

---

### Task 10: `CodexScreen` — fourth tab and teach controls

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java`

**Interfaces:**
- Consumes: `CodexController.visibleTabs()`, `tabLabel(Tab)`, `teachLevel`, `setTeachLevel`, `TeachTargetScreen` (Task 9).
- Produces: nothing further.

- [ ] **Step 1: Build the tab row from `visibleTabs()`**

Replace the tab-building block in `init()` (the three `tabButtons.add(...)` statements and the `tabW` calculation above them) with:

```java
        Tab[] tabs = CodexController.visibleTabs();
        if (controller.tab() == Tab.TEACH && tabs.length == 3) controller.tab(Tab.INSTALLED);
        int tabH = 16;
        int tabW = (WIN_W - pad * 2 - 4 * (tabs.length - 1)) / tabs.length;

        tabButtons.clear();
        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            tabButtons.add(addRenderableWidget(new PanelButton(left + pad + (tabW + 4) * i, tabY, tabW, tabH,
                Component.literal(CodexController.tabLabel(tab)), () -> switchTab(tab))));
        }
```

- [ ] **Step 2: Make the selection sync generic**

Replace `syncTabSelection()` with:

```java
    private void syncTabSelection() {
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabButtons.size() && i < tabs.length; i++) {
            tabButtons.get(i).selected(controller.tab() == tabs[i]);
        }
    }
```

- [ ] **Step 3: Add the Teach case to `controlsLeft`**

In `controlsLeft`, add to the switch:

```java
            case TEACH -> right - (this.font.width("Teach") + 8) - 4 - 14 - 2 - 14;
```

- [ ] **Step 4: Add the Teach controls**

In `controlsFor`, add this case to the switch:

```java
            case TEACH -> {
                int hi = Math.min(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int btnW = this.font.width("Teach") + 8;
                int btnX = right - btnW;
                final ResourceLocation id = row.id();
                final int level = row.level();
                // One task at a time: an offer sent while researching would be refused anyway.
                out.add(new Ctrl(btnX, cy, btnW, 14, "Teach", !CodexController.busy(), () -> {
                    if (this.minecraft != null)
                        this.minecraft.setScreen(new TeachTargetScreen(id, level, this));
                }));
                int plusX = btnX - 4 - 14;
                out.add(new Ctrl(plusX, cy, 14, 14, "+", level < hi,
                    () -> controller.setTeachLevel(id, level + 1)));
                int minusX = plusX - 2 - 14;
                out.add(new Ctrl(minusX, cy, 14, 14, "-", level > lo,
                    () -> controller.setTeachLevel(id, level - 1)));
            }
```

- [ ] **Step 5: Verify it compiles**

Run: `./gradlew compileJava`
Expected: still failing, now only in `BookCodexScreen` (Task 11).

---

### Task 11: `BookCodexScreen` — fourth tab and teach controls

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java`

**Interfaces:**
- Consumes: the same as Task 10.
- Produces: nothing further.

- [ ] **Step 1: Widen the tab arrays**

Change the two hit-rect field declarations from 3 to 4 slots:

```java
    private final int[] tabX = new int[4];
    private final int[] tabW = new int[4];
```

- [ ] **Step 2: Lay the tabs out from `visibleTabs()`**

Replace `layoutTabs()` with:

```java
    /** Centre the ink tabs across the top of the book. */
    private void layoutTabs() {
        Tab[] tabs = CodexController.visibleTabs();
        if (controller.tab() == Tab.TEACH && tabs.length == 3) controller.tab(Tab.INSTALLED);
        int pad = 5, gap = 6;
        int total = gap * (tabs.length - 1);
        for (int i = 0; i < tabs.length; i++) {
            tabW[i] = this.font.width(CodexController.tabLabel(tabs[i])) + pad * 2;
            total += tabW[i];
        }
        int x = left + BOOK_W / 2 - total / 2;
        for (int i = 0; i < tabs.length; i++) { tabX[i] = x; x += tabW[i] + gap; }
    }
```

- [ ] **Step 3: Draw them from the same source**

Replace the first three lines of `drawTabs` (the `labels` array, the `tabs` array, and the `for` header) with:

```java
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabs.length; i++) {
            String label = CodexController.tabLabel(tabs[i]);
```

and inside that loop replace every remaining use of `labels[i]` with `label`, leaving the rest of the body unchanged.

- [ ] **Step 4: Hit-test them from the same source**

In `mouseClicked`, replace:

```java
        Tab[] tabs = {Tab.INSTALLED, Tab.LEARNED, Tab.LEARN};
        for (int i = 0; i < 3; i++) {
```

with:

```java
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabs.length; i++) {
```

- [ ] **Step 5: Add the Teach case to `controlsLeft`**

```java
            case TEACH -> right - (this.font.width("Teach") + 6) - 2 - 12 - 2 - 12;
```

- [ ] **Step 6: Add the Teach controls**

In `controlsFor`, add:

```java
            case TEACH -> {
                int hi = Math.min(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int btnW = this.font.width("Teach") + 6;
                int btnX = right - btnW;
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cyy, btnW, 12, "Teach", !CodexController.busy(), () -> {
                    if (this.minecraft != null)
                        this.minecraft.setScreen(new TeachTargetScreen(id, level, this));
                }));
                int plusX = btnX - 2 - 12;
                out.add(new Ctrl(plusX, cyy, 12, 12, "+", level < hi,
                    () -> controller.setTeachLevel(id, level + 1)));
                int minusX = plusX - 2 - 12;
                out.add(new Ctrl(minusX, cyy, 12, 12, "-", level > lo,
                    () -> controller.setTeachLevel(id, level - 1)));
            }
```

- [ ] **Step 7: Verify it compiles and tests pass**

Run: `./gradlew compileJava test`
Expected: BUILD SUCCESSFUL, 10 tests pass.

- [ ] **Step 8: Commit Tasks 9–11 together**

```bash
git add "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/ui/TeachTargetScreen.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java" "1.20.1 forge+neoforge/src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java"
git commit -m "$(cat <<'EOF'
Add the codex Teach tab and its target picker

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```

---

### Task 12: Strings, changelog, and the two-client run

**Files:**
- Modify: `src/main/resources/assets/nomorespellbooks/lang/en_us.json`
- Modify: `CHANGELOG.md`

**Interfaces:**
- Consumes: every translation key used in Tasks 6–11.
- Produces: nothing further.

- [ ] **Step 1: Add the strings**

In `en_us.json`, add these entries (keep the file valid JSON — the last entry must have no trailing comma):

```json
  "gamerule.nmsSpellTeachEnabled": "Players can teach spells",
  "gamerule.nmsSpellTeachEnabled.description": "When on, a player who knows a spell can teach it to a nearby player who does not.",
  "gamerule.nmsSpellTeachRange": "Spell teaching range",
  "gamerule.nmsSpellTeachRange.description": "How many blocks apart a teacher and learner may be during timed teaching. 0 means unlimited.",

  "screen.nomorespellbooks.teach_target": "Teach — choose a player",
  "screen.nomorespellbooks.teach_offer": "Spell Teaching Offer",
  "button.nomorespellbooks.teach": "Teach",
  "button.nomorespellbooks.accept": "Accept",
  "button.nomorespellbooks.decline": "Decline",
  "label.nomorespellbooks.teach_no_targets": "No players nearby.",
  "label.nomorespellbooks.teach_offer_line": "%s offers to teach you %s (Lv %s).",
  "label.nomorespellbooks.teach_offer_time": "Research time: %s",
  "label.nomorespellbooks.teach_offer_instant": "You will learn it instantly.",
  "label.nomorespellbooks.teach_offer_expires": "Expires in %ss",

  "message.nomorespellbooks.teach_disabled": "Teaching spells is disabled in this world.",
  "message.nomorespellbooks.teach_no_target": "That player is not here.",
  "message.nomorespellbooks.teach_too_far": "%s is too far away.",
  "message.nomorespellbooks.teach_knows_already": "%s already knows that spell at least that well.",
  "message.nomorespellbooks.teach_locked": "%s has not unlocked that spell yet.",
  "message.nomorespellbooks.teach_busy": "You or %s is busy with other research.",
  "message.nomorespellbooks.teach_pending": "%s already has an offer waiting.",
  "message.nomorespellbooks.teach_offer_sent": "Offered to teach %s.",
  "message.nomorespellbooks.teach_declined": "%s declined.",
  "message.nomorespellbooks.teach_partner_gone": "The other player is no longer available.",
  "message.nomorespellbooks.teach_started_learner": "Learning %s from %s — %s remaining.",
  "message.nomorespellbooks.teach_started_teacher": "Teaching %s to %s — %s remaining.",
  "message.nomorespellbooks.teach_finished_learner": "Learned %s from %s.",
  "message.nomorespellbooks.teach_finished_teacher": "Taught %s to %s.",
  "message.nomorespellbooks.teach_interrupted": "The teaching was interrupted."
```

- [ ] **Step 2: Check every key the code uses is present**

Run from the `1.20.1 forge+neoforge` directory:

```bash
grep -rho '"[a-z_]*\.nomorespellbooks\.[a-z_]*"' src/main/java | sort -u | tr -d '"' | while read k; do grep -q "\"$k\"" src/main/resources/assets/nomorespellbooks/lang/en_us.json || echo "MISSING: $k"; done
```

Expected: no output. Add any key it reports.

- [ ] **Step 3: Add the changelog entry**

At the top of `CHANGELOG.md`, under a new heading matching the file's existing style, add:

```markdown
### Added
- **Teach spells to other players.** A new "Teach" tab in the Spell Codex lets you offer any spell
  you have learned to a nearby player, at any level up to your own. They get an accept/decline
  prompt. With `nmsSpellLearnTakesTime` on, the teaching takes the spell's normal research time and
  both players must stay within `nmsSpellTeachRange` blocks (default 8) until it finishes; either
  one can cancel. The teacher pays nothing and keeps their own spell.
- Game rules `nmsSpellTeachEnabled` (default true) and `nmsSpellTeachRange` (default 8).
```

- [ ] **Step 4: Build the jar**

Run: `./gradlew build`
Expected: BUILD SUCCESSFUL, tests pass, jar written to `build/libs/`.

- [ ] **Step 5: Two-client manual verification**

Run `./gradlew runClient` twice (two instances; the second joins the first's LAN world) or `runServer` plus two clients. In the world, as an op:

1. `/gamerule nmsSpellLearnTakesTime false`, then `/nomorespellbooks_learn_spell irons_spellbooks:fireball 5` on the teacher.
2. Teacher: open the codex (bind the key first if needed), Teach tab, pick the fireball row, `-`/`+` to level 3, `Teach`, pick the other player. Learner: accept. **Expect** the learner knows it at level 3 instantly, both see a message, teacher's cap is still 5.
3. `/gamerule nmsSpellLearnTakesTime true` and repeat. **Expect** both codexes show a progress bar and a Cancel button on that row.
4. Walk 20 blocks apart mid-research. **Expect** both tasks abort with the interrupted message.
5. Repeat and press `Cancel` on the teacher's side. **Expect** both sides end.
6. Repeat and log the teacher out mid-research. **Expect** the learner's task ends with the interrupted message on the teacher's next tick.
7. Send an offer and ignore it for 30 seconds. **Expect** the prompt closes itself and nothing is granted.
8. `/gamerule nmsSpellTeachEnabled false`, reopen the codex. **Expect** the Teach tab is gone.
9. Switch `uiStyle` to 1 in the client config and repeat step 2 in the book UI.

Record anything that misbehaves and fix it before committing.

- [ ] **Step 6: Commit**

```bash
git add "1.20.1 forge+neoforge/src/main/resources/assets/nomorespellbooks/lang/en_us.json" "1.20.1 forge+neoforge/CHANGELOG.md"
git commit -m "$(cat <<'EOF'
Add teaching strings and changelog entry

Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
EOF
)"
```
