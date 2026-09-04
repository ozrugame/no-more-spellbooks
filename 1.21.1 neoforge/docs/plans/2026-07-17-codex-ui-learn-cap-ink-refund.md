# Vanilla Codex UI, Learned-Spell Cap, and Ink Refund — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a vanilla-inventory-styled Spell Codex skin, a server config capping how many spells a player may learn, and an ink refund when a spell is unlearned.

**Architecture:** Three independent features on top of the existing structure. Pure decision logic lands in `logic/` (unit-tested, no Minecraft imports); every Iron's Spells API call goes through `bridge/IronsSpellsBridge` wrapped in `try/catch`; the server (`NmsServerHandler`) stays authoritative and the client only displays synced state. The new screen is a plain `Screen` reusing the existing `CodexController`, so no menu or container networking is involved.

**Tech Stack:** Java 21, NeoForge 1.21.1, Iron's Spells 'n Spellbooks 3.16.2 (`compileOnly`), JUnit 5, Gradle.

**Spec:** `docs/specs/2026-07-17-codex-ui-learn-cap-ink-refund-design.md`

## Global Constraints

- **Only pure logic is unit-testable.** The test classpath has no Minecraft. Tests live in `src/test/java/com/nms/nomorespellbooks/logic/` and may only import from `com.nms.nomorespellbooks.logic`. Never write a JUnit test that touches `ServerPlayer`, `ItemStack`, `Config`, or any Iron's class — it will not compile.
- **Every Iron's Spells API call is wrapped in `try/catch (Throwable)`** and degrades gracefully, matching every existing method in `IronsSpellsBridge`. Iron's is a `compileOnly` dependency and may be absent or a different version at runtime.
- **`0` means unlimited** for every cap config, matching the existing `maxInstalledSpells`.
- **Config accessors are static methods on `Config`**, never direct `ModConfigSpec` field access from outside the class.
- Build check: `./gradlew compileJava` — Expected: `BUILD SUCCESSFUL`
- Test check: `./gradlew test` — Expected: `BUILD SUCCESSFUL`
- Commit after every task.

---

### Task 1: `InkRefund.halfLevel` pure logic

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/logic/InkRefund.java`
- Test: `src/test/java/com/nms/nomorespellbooks/logic/InkRefundTest.java`

**Interfaces:**
- Consumes: nothing.
- Produces: `public static int InkRefund.halfLevel(int learnedLevel)` — returns `max(1, learnedLevel / 2)`. Task 3 calls this.

- [ ] **Step 1: Write the failing test**

Create `src/test/java/com/nms/nomorespellbooks/logic/InkRefundTest.java`:

```java
package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InkRefundTest {

    @Test
    void halfLevel_halvesWithIntegerDivision() {
        assertEquals(3, InkRefund.halfLevel(6));
        assertEquals(5, InkRefund.halfLevel(10));
        assertEquals(2, InkRefund.halfLevel(5)); // 5/2 = 2, rounds down
    }

    @Test
    void halfLevel_neverDropsBelowOne() {
        assertEquals(1, InkRefund.halfLevel(1));
        assertEquals(1, InkRefund.halfLevel(2));
        assertEquals(1, InkRefund.halfLevel(3));
    }

    @Test
    void halfLevel_clampsNonPositiveInputToOne() {
        assertEquals(1, InkRefund.halfLevel(0));
        assertEquals(1, InkRefund.halfLevel(-4));
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests '*InkRefundTest*'`
Expected: FAIL — compilation error, `cannot find symbol: class InkRefund`

- [ ] **Step 3: Write minimal implementation**

Create `src/main/java/com/nms/nomorespellbooks/logic/InkRefund.java`:

```java
package com.nms.nomorespellbooks.logic;

/** Pure logic for the ink refunded when a spell is unlearned. No Minecraft dependencies. */
public final class InkRefund {
    private InkRefund() {}

    /**
     * The spell level whose rarity decides the refunded ink tier: half the level the spell was
     * learned at, rounded down, never below 1.
     */
    public static int halfLevel(int learnedLevel) {
        return Math.max(1, learnedLevel / 2);
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests '*InkRefundTest*'`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/logic/InkRefund.java src/test/java/com/nms/nomorespellbooks/logic/InkRefundTest.java
git commit -m "Add InkRefund.halfLevel pure logic"
```

---

### Task 2: `InstallRules.canLearnNew` pure logic

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/logic/InstallRules.java` (append a method)
- Test: `src/test/java/com/nms/nomorespellbooks/logic/InstallRulesTest.java` (append tests)

**Interfaces:**
- Consumes: nothing.
- Produces: `public static boolean InstallRules.canLearnNew(int learnedCount, int maxLearned, boolean alreadyKnown)`. Tasks 4 and 6 call this.

**Rule:** the cap counts *distinct spells*, not levels. Raising the level of a spell already known never consumes a quota slot, so `alreadyKnown == true` short-circuits to `true`. `maxLearned <= 0` means unlimited.

- [ ] **Step 1: Write the failing tests**

Append to `src/test/java/com/nms/nomorespellbooks/logic/InstallRulesTest.java`, inside the class, after `isScrollLearnable_onlyWhenScrollLevelExceedsLearned`:

```java
    @Test
    void canLearnNew_unlimitedWhenMaxIsZeroOrLess() {
        assertTrue(InstallRules.canLearnNew(999, 0, false));
        assertTrue(InstallRules.canLearnNew(999, -1, false));
    }

    @Test
    void canLearnNew_rejectsNewSpellAtCap() {
        assertFalse(InstallRules.canLearnNew(20, 20, false));
        assertFalse(InstallRules.canLearnNew(21, 20, false)); // over cap, still rejected
    }

    @Test
    void canLearnNew_allowsKnownSpellAtCap() {
        // Upgrading the level of a spell already known does not consume a quota slot.
        assertTrue(InstallRules.canLearnNew(20, 20, true));
    }

    @Test
    void canLearnNew_allowsNewSpellBelowCap() {
        assertTrue(InstallRules.canLearnNew(19, 20, false)); // boundary: one slot left
        assertTrue(InstallRules.canLearnNew(0, 20, false));
    }
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew test --tests '*InstallRulesTest*'`
Expected: FAIL — compilation error, `cannot find symbol: method canLearnNew`

- [ ] **Step 3: Write minimal implementation**

Append to `src/main/java/com/nms/nomorespellbooks/logic/InstallRules.java`, before the closing brace:

```java
    /**
     * Whether a learn is allowed under the learned-spell cap. The cap counts distinct spells, so
     * raising the level of a spell already known ({@code alreadyKnown}) is always allowed.
     * {@code maxLearned <= 0} means unlimited.
     */
    public static boolean canLearnNew(int learnedCount, int maxLearned, boolean alreadyKnown) {
        if (alreadyKnown) return true;
        if (maxLearned <= 0) return true;
        return learnedCount < maxLearned;
    }
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew test --tests '*InstallRulesTest*'`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/logic/InstallRules.java src/test/java/com/nms/nomorespellbooks/logic/InstallRulesTest.java
git commit -m "Add InstallRules.canLearnNew for the learned-spell cap"
```

---

### Task 3: Ink refund on unlearn

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/Config.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/bridge/IronsSpellsBridge.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java:113-129`

**Interfaces:**
- Consumes: `InkRefund.halfLevel(int)` (Task 1).
- Produces: `Config.refundInkOnUnlearn()`; `IronsSpellsBridge.inkForSpellAtLevel(AbstractSpell, int)` returning `@Nullable ItemStack`.

Both existing unlearn mutators are edited, which covers all three entry points (Codex Unlearn button, `/nms unlearn <spell>`, `/nms unlearn all`) with no per-caller change. No unit test: this is all Minecraft/Iron's glue. `InkRefund.halfLevel` already carries the logic tests.

- [ ] **Step 1: Add the config option**

In `src/main/java/com/nms/nomorespellbooks/Config.java`, add the field next to `MAX_INSTALLED`:

```java
    private static final ModConfigSpec.BooleanValue REFUND_INK;
```

In the `static` block, after the `MAX_INSTALLED` definition and before `SPEC = b.build();`:

```java
        REFUND_INK = b.comment(
                "Refund scroll-crafting ink when a spell is unlearned.",
                "The ink tier is the spell's rarity at half the level it was learned at.")
            .define("refundInkOnUnlearn", true);
```

Add the accessor next to `maxInstalledSpells()`:

```java
    public static boolean refundInkOnUnlearn() { return REFUND_INK.get(); }
```

- [ ] **Step 2: Add the bridge method**

In `src/main/java/com/nms/nomorespellbooks/bridge/IronsSpellsBridge.java`, add after `spellData(AbstractSpell, int)`:

```java
    /**
     * One ink item matching the spell's rarity at the given level, or {@code null} if Iron's cannot
     * resolve it. Iron's ink is tiered by rarity (Common…Legendary) and has no level of its own, so
     * the spell's own rarity curve — including Iron's rarity config — decides the tier.
     */
    @Nullable
    public static ItemStack inkForSpellAtLevel(AbstractSpell spell, int level) {
        try {
            var rarity = spell.getRarity(Math.max(1, level));
            var ink = io.redspace.ironsspellbooks.item.InkItem.getInkForRarity(rarity);
            if (ink == null) return null;
            return new ItemStack(ink);
        } catch (Throwable t) {
            com.nms.nomorespellbooks.NoMoreSpellbooks.LOG.debug("Could not resolve refund ink: {}", t.toString());
            return null;
        }
    }
```

- [ ] **Step 3: Refund from the unlearn mutators**

In `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java`, replace `unlearnSpell` and `unlearnAllSpells` (lines 113-129) with:

```java
    /** Forget one spell (and remove it from the installed loadout). Returns true if it was learned. */
    public static boolean unlearnSpell(ServerPlayer player, ResourceLocation id) {
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        boolean had = cap > 0;
        if (had) refundInk(player, id, cap);
        learned.unlearn(id);
        NmsAttachments.installed(player).remove(id);
        return had;
    }

    /** Forget every spell and clear the installed loadout. Returns how many were learned. */
    public static int unlearnAllSpells(ServerPlayer player) {
        LearnedSpells learned = NmsAttachments.learned(player);
        var snapshot = learned.view(); // immutable copy: refund before clearing
        for (var e : snapshot.entrySet()) refundInk(player, e.getKey(), e.getValue());
        learned.clear();
        NmsAttachments.installed(player).clear();
        return snapshot.size();
    }

    /**
     * Give back one ink of the tier matching {@code spell.getRarity(halfLevel)}. Goes to the player
     * whose spell was unlearned, which for an op unlearning someone else is the target, not the
     * caller. {@code giveItemToPlayer} drops at the player's feet when the inventory is full, so a
     * full inventory never blocks an unlearn.
     */
    private static void refundInk(ServerPlayer player, ResourceLocation id, int learnedLevel) {
        if (!Config.refundInkOnUnlearn()) return;
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        ItemStack ink = IronsSpellsBridge.inkForSpellAtLevel(spell, InkRefund.halfLevel(learnedLevel));
        if (ink == null || ink.isEmpty()) return;
        net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(player, ink);
    }
```

Add the import next to the other `logic` import at the top of the file:

```java
import com.nms.nomorespellbooks.logic.InkRefund;
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Run the full test suite**

Run: `./gradlew test`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/Config.java src/main/java/com/nms/nomorespellbooks/bridge/IronsSpellsBridge.java src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java
git commit -m "Refund rarity-matched ink when a spell is unlearned"
```

---

### Task 4: Enforce the learned-spell cap

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/Config.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java:19-32` (`learn`), `:95-111` (`scrollLearn`)
- Modify: `src/main/resources/assets/nomorespellbooks/lang/en_us.json`

**Interfaces:**
- Consumes: `InstallRules.canLearnNew(int, int, boolean)` (Task 2).
- Produces: `Config.maxLearnedSpells()`.

`opLearn` is deliberately **not** capped — it is an op cheat that grants spells with no scroll, and a `/nms learn all` that stopped partway would be more confusing than useful.

- [ ] **Step 1: Add the config option**

In `src/main/java/com/nms/nomorespellbooks/Config.java`, add the field next to `MAX_INSTALLED`:

```java
    private static final ModConfigSpec.IntValue MAX_LEARNED;
```

In the `static` block, after the `MAX_INSTALLED` definition and before `SPEC = b.build();`:

```java
        MAX_LEARNED = b.comment(
                "Maximum number of distinct spells a player may have learned at once.",
                "Raising the level of a spell already learned does not count against this.",
                "Set to 0 for unlimited. Op commands (/nms learn) bypass this cap.")
            .defineInRange("maxLearnedSpells", 0, 0, 1024);
```

Add the accessor next to `maxInstalledSpells()`:

```java
    public static int maxLearnedSpells() { return MAX_LEARNED.get(); }
```

- [ ] **Step 2: Add the chat message string**

In `src/main/resources/assets/nomorespellbooks/lang/en_us.json`, add after the `"label.nomorespellbooks.installed"` line:

```json
  "message.nomorespellbooks.learn_cap_reached": "You have learned the maximum of %s spells. Unlearn one first.",
```

- [ ] **Step 3: Enforce in `learn` and `scrollLearn`**

In `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java`, replace the body of `learn` (lines 19-32) with:

```java
    public static void learn(NmsPayloads.LearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            ItemStack stack = player.getInventory().getItem(p.slot());
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null || !info.spellId().equals(p.spellId()) || info.level() != p.level()) return;
            LearnedSpells learned = NmsAttachments.learned(player);
            if (!InstallRules.isScrollLearnable(learned.cap(p.spellId()), info.level())) return;
            if (!InstallRules.canLearnNew(learned.ids().size(), Config.maxLearnedSpells(),
                    learned.cap(p.spellId()) > 0)) {
                notifyCapReached(player);
                return;
            }
            learned.learn(p.spellId(), info.level());
            IronsSpellsBridge.markIronsLearned(player, p.spellId());
            if (Config.consumeScrollOnLearn()) stack.shrink(1);
            syncTo(player);
        });
    }
```

Replace the body of `scrollLearn` (lines 95-111) with:

```java
    public static int scrollLearn(ServerPlayer player, ResourceLocation onlyId) {
        int count = 0;
        boolean capHit = false;
        LearnedSpells learned = NmsAttachments.learned(player);
        var inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            if (onlyId != null && !info.spellId().equals(onlyId)) continue;
            if (!InstallRules.isScrollLearnable(learned.cap(info.spellId()), info.level())) continue;
            if (!InstallRules.canLearnNew(learned.ids().size(), Config.maxLearnedSpells(),
                    learned.cap(info.spellId()) > 0)) {
                // Cap-rejected scrolls are left intact; keep scanning for upgrades to known spells.
                capHit = true;
                continue;
            }
            learned.learn(info.spellId(), info.level());
            IronsSpellsBridge.markIronsLearned(player, info.spellId());
            if (Config.consumeScrollOnLearn()) stack.shrink(1);
            count++;
        }
        if (capHit) notifyCapReached(player);
        return count;
    }
```

Add this private helper just above `syncTo`:

```java
    /**
     * Tell the player a learn was refused by the cap. Both enforced paths otherwise reject silently,
     * which makes a Learn button that does nothing look like a bug.
     */
    private static void notifyCapReached(ServerPlayer player) {
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
            "message.nomorespellbooks.learn_cap_reached", Config.maxLearnedSpells()));
    }
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Run the full test suite**

Run: `./gradlew test`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/Config.java src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java src/main/resources/assets/nomorespellbooks/lang/en_us.json
git commit -m "Enforce maxLearnedSpells on the player-facing learn paths"
```

---

### Task 5: Sync the caps to the client

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsPayloads.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/client/NmsClientData.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java:42-52`
- Modify: `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java` (`syncTo`)

**Interfaces:**
- Consumes: `Config.maxLearnedSpells()` (Task 4), `Config.maxInstalledSpells()` (existing).
- Produces: `NmsPayloads.SyncCaps(int maxLearned, int maxInstalled)`; `NmsClientData.maxLearned` and `NmsClientData.maxInstalled` (`public static volatile int`). Task 6 reads these.

The caps live on the COMMON spec, so on a dedicated server the client's own config value can differ from the server's. The UI counter in Task 6 must read the synced value, not `Config`.

- [ ] **Step 1: Add the payload**

In `src/main/java/com/nms/nomorespellbooks/network/NmsPayloads.java`, add after the `SyncInstalled` record:

```java
    /**
     * Server → client copy of the COMMON-spec caps. The client's own config can differ from the
     * server's, so codex screens must read these rather than {@code Config}.
     */
    public record SyncCaps(int maxLearned, int maxInstalled) implements CustomPacketPayload {
        public static final Type<SyncCaps> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_caps"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncCaps> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncCaps::maxLearned,
            ByteBufCodecs.VAR_INT, SyncCaps::maxInstalled, SyncCaps::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
```

- [ ] **Step 2: Store it on the client**

In `src/main/java/com/nms/nomorespellbooks/client/NmsClientData.java`, add after the `INSTALLED` field:

```java
    /** Synced copies of the server's COMMON-spec caps; 0 means unlimited. */
    public static volatile int maxLearned = 0;
    public static volatile int maxInstalled = 0;
```

Add the handler after `onSyncInstalled`:

```java
    public static void onSyncCaps(NmsPayloads.SyncCaps p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            maxLearned = p.maxLearned();
            maxInstalled = p.maxInstalled();
            dirty = true;
        });
    }
```

- [ ] **Step 3: Register the payload**

In `src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java`, add after the `SyncInstalled` registration (line 51):

```java
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncCaps.TYPE,      com.nms.nomorespellbooks.network.NmsPayloads.SyncCaps.CODEC,      com.nms.nomorespellbooks.client.NmsClientData::onSyncCaps);
```

- [ ] **Step 4: Send it on sync**

In `src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java`, in `syncTo`, add after the `SyncInstalled` send:

```java
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncCaps(
            Config.maxLearnedSpells(), Config.maxInstalledSpells()));
```

- [ ] **Step 5: Verify it compiles**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/network/NmsPayloads.java src/main/java/com/nms/nomorespellbooks/client/NmsClientData.java src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java src/main/java/com/nms/nomorespellbooks/network/NmsServerHandler.java
git commit -m "Sync learned/installed caps to the client"
```

---

### Task 6: Show the cap in the existing codex screens

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java:148` (title), `:260-268` (LEARN controls)
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java:144` (title), `:297-304` (LEARN controls)

**Interfaces:**
- Consumes: `NmsClientData.maxLearned` (Task 5), `InstallRules.canLearnNew` (Task 2).
- Produces: `CodexController.learnedCounter()` returning `String`; `CodexController.canLearnRow(Row)` returning `boolean`. Task 7's `VanillaCodexScreen` uses both.

Both helpers go on `CodexController` so all three screens share one implementation.

- [ ] **Step 1: Add the shared helpers**

In `src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java`, add in the `// ---- row building` section, after `rebuildRows`:

```java
    /** Header counter: {@code "Learned 12/20"}, or {@code "Learned 12"} when uncapped. */
    public static String learnedCounter() {
        int n = NmsClientData.LEARNED.size();
        int max = NmsClientData.maxLearned;
        return max > 0 ? "Learned " + n + "/" + max : "Learned " + n;
    }

    /**
     * Whether the Learn button on this row should be enabled. Advisory only — the server decides.
     * A scroll upgrading a spell already known stays learnable at the cap, matching
     * {@link InstallRules#canLearnNew}.
     */
    public static boolean canLearnRow(Row row) {
        boolean known = NmsClientData.LEARNED.getOrDefault(row.id(), 0) > 0;
        return InstallRules.canLearnNew(NmsClientData.LEARNED.size(), NmsClientData.maxLearned, known);
    }
```

- [ ] **Step 2: Wire into `CodexScreen`**

In `src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java`, replace line 148:

```java
        g.drawCenteredString(this.font, this.title, left + WIN_W / 2, top + 5, Palette.TEXT_HEADER);
```

with:

```java
        g.drawCenteredString(this.font, this.title, left + WIN_W / 2, top + 5, Palette.TEXT_HEADER);
        String counter = CodexController.learnedCounter();
        g.drawString(this.font, counter, left + WIN_W - 4 - this.font.width(counter), top + 5,
            Palette.TEXT_SECOND, false);
```

Replace the `case LEARN ->` block (lines 260-268) with:

```java
            case LEARN -> {
                int btnW = this.font.width("Learn") + 10;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cy, btnW, 14, "Learn", CodexController.canLearnRow(row),
                    () -> controller.learn(slot, id, level)));
            }
```

- [ ] **Step 3: Wire into `BookCodexScreen`**

In `src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java`, replace line 144:

```java
        g.drawCenteredString(this.font, this.title, left + BOOK_W / 2, titleY, BookPalette.INK);
```

with:

```java
        g.drawCenteredString(this.font, this.title, left + BOOK_W / 2, titleY, BookPalette.INK);
        String counter = CodexController.learnedCounter();
        g.drawString(this.font, counter, contentX + contentW - this.font.width(counter), titleY,
            BookPalette.INK_SECOND, false);
```

Replace the `case LEARN ->` block (lines 297-304) with:

```java
            case LEARN -> {
                int btnW = this.font.width("Learn") + 6;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cyy, btnW, 12, "Learn", CodexController.canLearnRow(row),
                    () -> controller.learn(slot, id, level)));
            }
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java
git commit -m "Show learned counter and gate the Learn button at the cap"
```

---

### Task 7: `VanillaCodexScreen` (uiStyle = 2)

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/client/ui/VanillaCodexScreen.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/Config.java` (`uiStyle` range + comment + accessor)
- Modify: `src/main/java/com/nms/nomorespellbooks/client/NmsClient.java:45-50`

**Interfaces:**
- Consumes: `CodexController` (existing), `CodexController.learnedCounter()` and `CodexController.canLearnRow(Row)` (Task 6).
- Produces: `VanillaCodexScreen` (no-arg constructor).

Scope: this screen only *looks* like the inventory. It exposes no real inventory slots, so it stays a plain `Screen` — no `Menu`, no `MenuType`, no new networking.

- [ ] **Step 1: Widen the `uiStyle` config**

In `src/main/java/com/nms/nomorespellbooks/Config.java`, replace the `UI_STYLE` definition in the `static` block:

```java
        UI_STYLE = c.comment(
                "Which Spell Codex UI to show.",
                "0 = default (Tensura style)",
                "1 = Minecraft style (book)",
                "2 = Vanilla inventory style")
            .defineInRange("uiStyle", 0, 0, 2);
```

Replace the `uiStyle()` accessor:

```java
    /** Codex UI style; any unexpected value falls back to 0 (default). */
    public static int uiStyle() {
        int v = UI_STYLE.get();
        return (v >= 0 && v <= 2) ? v : 0;
    }
```

- [ ] **Step 2: Create the screen**

Create `src/main/java/com/nms/nomorespellbooks/client/ui/VanillaCodexScreen.java`:

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.logic.InstallRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Vanilla-inventory styled codex (uiStyle 2): the panel and slots are blitted from the vanilla
 * container atlas so it sits alongside the player's own inventory visually. Same features as
 * {@link CodexScreen}; all data + actions come from the shared {@link CodexController}.
 *
 * <p>This screen only <em>looks</em> like an inventory — it holds no real slots, so it stays a plain
 * {@link Screen} with no menu and no container networking.</p>
 */
public class VanillaCodexScreen extends Screen implements NmsRefreshable {

    /** Vanilla's double-chest GUI: a plain grey panel plus a slot cell, both blit sources. */
    private static final ResourceLocation VANILLA_GUI =
        ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int TEX_W = 256, TEX_H = 256;
    /** Slot cell origin inside generic_54.png. */
    private static final int SLOT_U = 7, SLOT_V = 17, SLOT = 18;
    /** Corner size used for the 9-slice of the panel border. */
    private static final int CORNER = 7;

    private static final int WIN_W = 220;
    private static final int WIN_H = 200;
    private static final int ROW_H = 22;
    private static final int ICON = 16;
    private static final int ROWS_PER_PAGE = 6;

    // Vanilla container text colours.
    private static final int TEXT = 0x404040;
    private static final int TEXT_DIM = 0x707070;
    private static final int TEXT_DISABLED = 0xA0A0A0;

    private int left, top;
    private int contentX, contentW;
    private int colTop, titleY, tabY, searchY;
    private final int[] tabX = new int[3];
    private final int[] tabW = new int[3];
    private static final int TAB_H = 12;

    private final CodexController controller = new CodexController();
    private EditBox search;
    private int page = 0;
    private int dragIndex = -1;

    public VanillaCodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }
    private String searchText() { return search != null ? search.getValue() : ""; }
    private List<Row> rows() { return controller.rows(); }
    private void rebuildRows() { controller.rebuildRows(searchText(), player()); }

    private int pageCount() { return Math.max(1, (rows().size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE); }
    private void clampPage() { page = Math.max(0, Math.min(page, pageCount() - 1)); }
    private int pageStart() { return Math.min(rows().size(), page * ROWS_PER_PAGE); }
    private int pageEnd() { return Math.min(rows().size(), page * ROWS_PER_PAGE + ROWS_PER_PAGE); }

    // ---- lifecycle ------------------------------------------------------

    @Override
    public void nmsRefresh() {
        String text = searchText();
        Tab keep = controller.tab();
        int keepPage = page;
        this.rebuildWidgets();
        controller.tab(keep);
        if (search != null) search.setValue(text);
        rebuildRows();
        page = keepPage;
        clampPage();
    }

    @Override
    protected void init() {
        this.left = (this.width - WIN_W) / 2;
        this.top = (this.height - WIN_H) / 2;
        this.contentX = left + 8;
        this.contentW = WIN_W - 16;
        this.titleY = top + 6;
        this.tabY = top + 18;
        this.searchY = top + 34;
        this.colTop = top + 50;

        layoutTabs();

        search = new EditBox(this.font, contentX + 2, searchY + 1, contentW - 4, 10,
            Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(TEXT);
        search.setTextColorUneditable(TEXT_DISABLED);
        search.setHint(Component.literal("Search…"));
        search.setResponder(s -> { rebuildRows(); page = 0; });
        addRenderableWidget(search);

        rebuildRows();
        clampPage();
    }

    private void layoutTabs() {
        String[] labels = {"Installed", "Learned", "Learn"};
        int pad = 5, gap = 4;
        int total = 0;
        for (int i = 0; i < 3; i++) { tabW[i] = this.font.width(labels[i]) + pad * 2; total += tabW[i]; }
        total += gap * 2;
        int x = left + WIN_W / 2 - total / 2;
        for (int i = 0; i < 3; i++) { tabX[i] = x; x += tabW[i] + gap; }
    }

    private void switchTab(Tab t) { controller.tab(t); page = 0; rebuildRows(); }
    private void turnPage(int delta) { page = Math.max(0, Math.min(page + delta, pageCount() - 1)); }

    private boolean reorderable() {
        return controller.tab() == Tab.INSTALLED && rows().size() > 1
            && (search == null || search.getValue().trim().isEmpty());
    }

    // ---- rendering ------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);
        drawPanel(g, left, top, WIN_W, WIN_H);

        g.drawString(this.font, this.title, left + 8, titleY, TEXT, false);
        String counter = CodexController.learnedCounter();
        g.drawString(this.font, counter, left + WIN_W - 8 - this.font.width(counter), titleY, TEXT_DIM, false);

        drawTabs(g, mx, my);
        // Sunken well behind the search box: vanilla slot colours, top/left shadow only.
        g.fill(contentX, searchY - 1, contentX + contentW, searchY + 11, 0xFF8B8B8B);
        g.fill(contentX, searchY - 1, contentX + contentW, searchY, 0xFF373737);
        g.fill(contentX, searchY - 1, contentX + 1, searchY + 11, 0xFF373737);

        List<Row> rs = rows();
        int start = pageStart(), end = pageEnd();
        for (int i = start; i < end; i++) {
            int rowTop = colTop + (i - start) * ROW_H;
            renderRow(g, rs.get(i), i, contentX, rowTop, contentW, mx, my);
        }

        if (dragIndex >= 0) {
            int gap = dragTargetGap(my);
            int lineY = colTop + (gap - start) * ROW_H;
            g.fill(contentX, lineY - 1, contentX + contentW, lineY + 1, 0xFF404040);
        }

        drawPageArrows(g, mx, my);
        String pageStr = "Page " + (page + 1) + "/" + pageCount();
        g.drawString(this.font, pageStr, left + WIN_W / 2 - this.font.width(pageStr) / 2,
            top + WIN_H - 14, TEXT_DIM, false);

        for (var w : this.renderables) w.render(g, mx, my, pt);
        if (dragIndex < 0) renderHoverTooltip(g, mx, my);
    }

    /**
     * 9-slice the vanilla panel from generic_54.png: four corners blitted at size, then the edges
     * and centre stretched between them. Gives the authentic raised grey border at any size.
     */
    private void drawPanel(GuiGraphics g, int x, int y, int w, int h) {
        int c = CORNER;
        int rx = x + w - c, ry = y + h - c;
        int innerW = w - 2 * c, innerH = h - 2 * c;
        // Corners.
        g.blit(VANILLA_GUI, x,  y,  0f,   0f,   c, c, TEX_W, TEX_H);
        g.blit(VANILLA_GUI, rx, y,  169f, 0f,   c, c, TEX_W, TEX_H);
        g.blit(VANILLA_GUI, x,  ry, 0f,   215f, c, c, TEX_W, TEX_H);
        g.blit(VANILLA_GUI, rx, ry, 169f, 215f, c, c, TEX_W, TEX_H);
        // Edges + centre, stretched. This is the 11-arg blit overload:
        // blit(texture, x, y, width, height, uOffset, vOffset, uWidth, vHeight, texW, texH).
        // The source regions (u 7..169, v 7..17) are flat grey interior, so stretching is seamless.
        g.blit(VANILLA_GUI, x + c, y,     innerW, c,      7f,   0f,   162, 7,  TEX_W, TEX_H);
        g.blit(VANILLA_GUI, x + c, ry,    innerW, c,      7f,   215f, 162, 7,  TEX_W, TEX_H);
        g.blit(VANILLA_GUI, x,     y + c, c,      innerH, 0f,   7f,   7,   10, TEX_W, TEX_H);
        g.blit(VANILLA_GUI, rx,    y + c, c,      innerH, 169f, 7f,   7,   10, TEX_W, TEX_H);
        g.blit(VANILLA_GUI, x + c, y + c, innerW, innerH, 7f,   7f,   162, 10, TEX_W, TEX_H);
    }

    /** One 18x18 vanilla slot cell. */
    private void drawSlot(GuiGraphics g, int x, int y) {
        g.blit(VANILLA_GUI, x, y, (float) SLOT_U, (float) SLOT_V, SLOT, SLOT, TEX_W, TEX_H);
    }

    private void drawTabs(GuiGraphics g, int mx, int my) {
        String[] labels = {"Installed", "Learned", "Learn"};
        Tab[] tabs = {Tab.INSTALLED, Tab.LEARNED, Tab.LEARN};
        for (int i = 0; i < 3; i++) {
            boolean sel = controller.tab() == tabs[i];
            boolean hover = inRect(mx, my, tabX[i], tabY, tabW[i], TAB_H);
            // Selected tab reads as pressed-in; the others as raised, like vanilla buttons.
            if (sel) {
                g.fill(tabX[i], tabY, tabX[i] + tabW[i], tabY + TAB_H, 0xFF8B8B8B);
                Palette.outline(g, tabX[i], tabY, tabW[i], TAB_H, 0xFF373737);
            } else {
                g.fill(tabX[i], tabY, tabX[i] + tabW[i], tabY + TAB_H, hover ? 0xFFD0D0D0 : 0xFFC6C6C6);
                Palette.outline(g, tabX[i], tabY, tabW[i], TAB_H, 0xFFFFFFFF);
            }
            int tw = this.font.width(labels[i]);
            g.drawString(this.font, labels[i], tabX[i] + (tabW[i] - tw) / 2,
                tabY + (TAB_H - this.font.lineHeight) / 2 + 1, TEXT, false);
        }
    }

    private void renderRow(GuiGraphics g, Row row, int globalIdx, int x, int y, int w, int mx, int my) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + ROW_H;
        if (hover || globalIdx == dragIndex) g.fill(x, y, x + w, y + ROW_H, 0x40FFFFFF);

        boolean gripEnabled = reorderable();
        int gripOff = (controller.tab() == Tab.INSTALLED) ? 8 : 0;
        if (controller.tab() == Tab.INSTALLED) {
            int gc = gripEnabled ? TEXT_DIM : TEXT_DISABLED;
            int gx = x + 1, gy = y + ROW_H / 2 - 3;
            for (int k = 0; k < 3; k++) g.fill(gx, gy + k * 3, gx + 5, gy + k * 3 + 1, gc);
        }

        // The spell icon sits in a real vanilla slot cell — the point of this skin.
        int slotX = x + gripOff;
        int slotY = y + (ROW_H - SLOT) / 2;
        drawSlot(g, slotX, slotY);
        int iconX = slotX + 1, iconY = slotY + 1;
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) g.blit(icon, iconX, iconY, 0f, 0f, ICON, ICON, ICON, ICON);
        } catch (Throwable ignored) {}

        int textX = slotX + SLOT + 3;
        int textRight = controlsLeft(x, w);
        g.drawString(this.font, trim(row.name(), textRight - textX - 2), textX, y + 3, TEXT, false);
        g.drawString(this.font, row.detail(), textX, y + 12, TEXT_DIM, false);

        for (Ctrl c : controlsFor(row, x, y, w)) {
            boolean ch = c.enabled && mx >= c.x && mx <= c.x + c.w && my >= c.y && my <= c.y + c.h;
            g.fill(c.x, c.y, c.x + c.w, c.y + c.h,
                !c.enabled ? 0xFFAAAAAA : (ch ? 0xFFD0D0D0 : 0xFFC6C6C6));
            Palette.outline(g, c.x, c.y, c.w, c.h, c.enabled ? 0xFFFFFFFF : 0xFF8B8B8B);
            int tc = c.enabled ? TEXT : TEXT_DISABLED;
            int tw = this.font.width(c.label);
            g.drawString(this.font, c.label, c.x + (c.w - tw) / 2,
                c.y + (c.h - this.font.lineHeight) / 2 + 1, tc, false);
        }
    }

    private String trim(String s, int maxPx) {
        if (maxPx <= 0) return "";
        if (this.font.width(s) <= maxPx) return s;
        while (s.length() > 1 && this.font.width(s + "…") > maxPx) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private record Ctrl(int x, int y, int w, int h, String label, boolean enabled, Runnable action) {}

    /** Left edge of the control cluster, so the name text can be trimmed to fit. */
    private int controlsLeft(int x, int w) {
        int right = x + w - 1;
        return switch (controller.tab()) {
            case INSTALLED -> right - 12 - 2 - 12 - 2 - 12;
            case LEARNED -> right - (this.font.width("Install") + 6) - 2 - (this.font.width("Unlearn") + 6);
            case LEARN -> right - (this.font.width("Learn") + 6);
        };
    }

    private List<Ctrl> controlsFor(Row row, int x, int y, int w) {
        List<Ctrl> out = new ArrayList<>();
        int cyy = y + (ROW_H - 12) / 2;
        int right = x + w - 1;
        switch (controller.tab()) {
            case INSTALLED -> {
                int effCap = InstallRules.effectiveCap(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int remX = right - 12;
                out.add(new Ctrl(remX, cyy, 12, 12, "x", true, () -> controller.uninstall(row.id())));
                int plusX = remX - 2 - 12;
                out.add(new Ctrl(plusX, cyy, 12, 12, "+", row.level() < effCap, () -> {
                    int lvl = InstallRules.clampLevel(row.level() + 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
                int minusX = plusX - 2 - 12;
                out.add(new Ctrl(minusX, cyy, 12, 12, "-", row.level() > lo, () -> {
                    int lvl = InstallRules.clampLevel(row.level() - 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
            }
            case LEARNED -> {
                int lo = Math.max(1, row.min());
                int lvl = InstallRules.clampLevel(row.cap(), lo, row.max(), row.cap());
                int insW = this.font.width("Install") + 6;
                int insX = right - insW;
                out.add(new Ctrl(insX, cyy, insW, 12, "Install", true, () -> controller.install(row.id(), lvl)));
                int unW = this.font.width("Unlearn") + 6;
                out.add(new Ctrl(insX - 2 - unW, cyy, unW, 12, "Unlearn", true, () -> controller.unlearn(row.id())));
            }
            case LEARN -> {
                int btnW = this.font.width("Learn") + 6;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cyy, btnW, 12, "Learn", CodexController.canLearnRow(row),
                    () -> controller.learn(slot, id, level)));
            }
        }
        return out;
    }

    // ---- page-turn arrows -----------------------------------------------

    private int arrowY() { return top + WIN_H - 18; }
    private int prevArrowX() { return contentX; }
    private int nextArrowX() { return contentX + contentW - 12; }
    private boolean hasPrev() { return page > 0; }
    private boolean hasNext() { return page < pageCount() - 1; }

    private void drawPageArrows(GuiGraphics g, int mx, int my) {
        if (hasPrev()) {
            int x = prevArrowX(), y = arrowY();
            arrow(g, x, y, false, inRect(mx, my, x, y, 12, 12) ? TEXT : TEXT_DIM);
        }
        if (hasNext()) {
            int x = nextArrowX(), y = arrowY();
            arrow(g, x, y, true, inRect(mx, my, x, y, 12, 12) ? TEXT : TEXT_DIM);
        }
    }

    /** Filled triangle inside a 12x12 box; {@code right} true points right, else left. */
    private void arrow(GuiGraphics g, int bx, int by, boolean right, int colour) {
        int w = 7, h = 9;
        int ox = bx + (12 - w) / 2, oy = by + (12 - h) / 2;
        int cy = oy + h / 2;
        for (int c = 0; c < w; c++) {
            int half = right ? ((w - 1 - c) * (h / 2)) / (w - 1) : (c * (h / 2)) / (w - 1);
            g.fill(ox + c, cy - half, ox + c + 1, cy + half + 1, colour);
        }
    }

    private boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    // ---- tooltip --------------------------------------------------------

    private void renderHoverTooltip(GuiGraphics g, int mx, int my) {
        int idx = rowAt(mx, my);
        if (idx < 0) return;
        Row row = rows().get(idx);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.name()));
        lines.addAll(IronsSpellsBridge.spellTooltip(row.spell(), Math.max(1, row.level()), player()));
        if (!lines.isEmpty()) g.renderComponentTooltip(this.font, lines, mx, my);
    }

    private int rowAt(double mx, double my) {
        if (mx < contentX || mx > contentX + contentW) return -1;
        int start = pageStart(), end = pageEnd();
        for (int i = start; i < end; i++) {
            int rowTop = colTop + (i - start) * ROW_H;
            if (my >= rowTop && my <= rowTop + ROW_H) return i;
        }
        return -1;
    }

    // ---- input ----------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;

        Tab[] tabs = {Tab.INSTALLED, Tab.LEARNED, Tab.LEARN};
        for (int i = 0; i < 3; i++) {
            if (inRect(mx, my, tabX[i], tabY, tabW[i], TAB_H)) { switchTab(tabs[i]); return true; }
        }

        if (hasPrev() && inRect(mx, my, prevArrowX(), arrowY(), 12, 12)) { turnPage(-1); return true; }
        if (hasNext() && inRect(mx, my, nextArrowX(), arrowY(), 12, 12)) { turnPage(1); return true; }

        if (mx >= contentX && mx <= contentX + contentW) {
            List<Row> rs = rows();
            int start = pageStart(), end = pageEnd();
            for (int i = start; i < end; i++) {
                int rowTop = colTop + (i - start) * ROW_H;
                if (my < rowTop || my > rowTop + ROW_H) continue;
                if (reorderable() && mx >= contentX && mx <= contentX + 6) { dragIndex = i; return true; }
                for (Ctrl c : controlsFor(rs.get(i), contentX, rowTop, contentW)) {
                    if (c.enabled() && inRect(mx, my, c.x(), c.y(), c.w(), c.h())) {
                        c.action().run();
                        postAction();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Insertion gap as a GLOBAL index, constrained to the current page. */
    private int dragTargetGap(double my) {
        int start = pageStart(), end = pageEnd();
        int rel = (int) Math.floor((my - colTop + ROW_H / 2.0) / ROW_H);
        int gap = start + Math.max(0, Math.min(rel, end - start));
        return Math.max(start, Math.min(gap, end));
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragIndex >= 0 && button == 0) {
            controller.applyReorder(dragIndex, dragTargetGap(my));
            rebuildRows();
            clampPage();
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void postAction() {
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> {
            if (mc.screen == this) { rebuildRows(); clampPage(); }
        });
    }

    @Override
    public boolean keyPressed(int key, int scancode, int mods) {
        if (key == 256) { this.onClose(); return true; }
        if (search != null && search.isFocused() && search.keyPressed(key, scancode, mods)) return true;
        return super.keyPressed(key, scancode, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (search != null && search.isFocused() && search.charTyped(c, mods)) return true;
        return super.charTyped(c, mods);
    }

    @Override public boolean isPauseScreen() { return false; }
}
```

- [ ] **Step 3: Dispatch on the new style**

In `src/main/java/com/nms/nomorespellbooks/client/NmsClient.java`, replace `openCodex()` (lines 45-50):

```java
    /** Pick the codex screen from the uiStyle client config (0 = Tensura, 1 = book, 2 = vanilla). */
    private static net.minecraft.client.gui.screens.Screen openCodex() {
        return switch (com.nms.nomorespellbooks.Config.uiStyle()) {
            case 1 -> new com.nms.nomorespellbooks.client.ui.BookCodexScreen();
            case 2 -> new com.nms.nomorespellbooks.client.ui.VanillaCodexScreen();
            default -> new com.nms.nomorespellbooks.client.ui.CodexScreen();
        };
    }
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Run the full test suite and build the jar**

Run: `./gradlew build`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/client/ui/VanillaCodexScreen.java src/main/java/com/nms/nomorespellbooks/Config.java src/main/java/com/nms/nomorespellbooks/client/NmsClient.java
git commit -m "Add vanilla-inventory styled codex skin (uiStyle 2)"
```

---

## Manual verification

None of this is unit-testable beyond the two pure-logic classes — the rest needs a running client. After Task 7, run `./gradlew runClient` and check:

1. **UI skins** — set `uiStyle` to `0`, `1`, `2` in `run/config/nomorespellbooks-client.toml`; each value opens the matching screen from the codex keybind. On `2`, confirm install / uninstall / level +/- / learn / unlearn / drag-reorder all work and the panel border and slot cells look like the vanilla inventory.
2. **Learn cap** — set `maxLearnedSpells = 2` in `run/config/nomorespellbooks-common.toml`. Learn two spells, then try a third from a scroll: the Learn button is greyed, and `/nms learn` prints the cap message. Confirm a higher-level scroll of an already-known spell **still** learns at the cap, and that a cap-rejected scroll is not consumed.
3. **Ink refund** — learn a spell at level 6, unlearn it from the codex, and confirm one ink of the spell's level-3 rarity arrives. Repeat with a full inventory and confirm the ink drops at your feet rather than vanishing. Confirm `/nms unlearn all` refunds one ink per spell, and that `refundInkOnUnlearn = false` refunds nothing.
