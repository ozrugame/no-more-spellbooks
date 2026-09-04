# No More Spellbooks Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a NeoForge 1.21.1 addon ("No More Spellbooks : Iron's Spells 'n Spellbooks") that lets players learn spells from scrolls and install them into a personal loadout cast through Iron's normal system — no spellbook required.

**Architecture:** Two synced player data attachments (learned-levels map, installed list). A Mixin injects the installed loadout into Iron's `SpellSelectionManager.init` via a generated virtual spellbook so casts report `CastSource.SPELLBOOK`. A keybind-opened Screen manages learning (inventory scroll scan) and installing (level-bounded), all server-validated through custom payloads.

**Tech Stack:** Java 21, NeoForge 21.1.x, ModDevGradle, SpongePowered Mixin, JUnit 5, Iron's Spells 'n Spellbooks 3.16.0 (compile-only).

**Conventions used throughout:**
- Base package: `com.nms.nomorespellbooks` (dir: `src/main/java/com/nms/nomorespellbooks/`).
- Mod id constant `NoMoreSpellbooks.MODID = "nomorespellbooks"`.
- `loc(path)` helper = `ResourceLocation.fromNamespaceAndPath(MODID, path)`.
- Instance under test: `D:\Minecraft\curseforge\Instances\iron spell_spell ui`.
- Local Iron's jar: `D:\Minecraft\curseforge\Instances\iron spell_spell ui\mods\irons_spellbooks-1.21.1-3.16.0.jar`.
- All `git` commands run from the project root `D:\Minecraft\mod-dev\no-more-spellbooks`.

---

## File Structure

```
build.gradle, settings.gradle, gradle.properties, gradlew(.bat)
src/main/resources/META-INF/neoforge.mods.toml
src/main/resources/nomorespellbooks.mixins.json
src/main/resources/pack.mcmeta
src/main/resources/assets/nomorespellbooks/lang/en_us.json
src/main/java/com/nms/nomorespellbooks/
  NoMoreSpellbooks.java                 # entrypoint, registration wiring
  Config.java                           # ModConfigSpec (consumeScrollOnLearn)
  logic/InstallRules.java               # PURE logic (unit-tested)
  data/InstalledEntry.java              # record (spellId, level) + codec
  data/InstalledSpells.java             # holder: List<InstalledEntry> + codec
  data/LearnedSpells.java               # holder: Map<ResourceLocation,Integer> + codec
  data/NmsAttachments.java              # AttachmentType registration + accessors
  bridge/IronsSpellsBridge.java         # ALL Iron's-API coupling
  mixin/SpellSelectionManagerMixin.java # inject installed loadout into init()
  network/NmsPayloads.java              # payload records + type ids
  network/NmsServerHandler.java         # server-side validation + apply + sync
  client/NmsClient.java                 # client setup, keybind, screen opening
  client/ui/CodexScreen.java            # main management screen
  client/ui/LearnScreen.java            # learn-from-inventory screen
src/test/java/com/nms/nomorespellbooks/logic/InstallRulesTest.java
docs/specs/2026-06-14-no-more-spellbooks-design.md   # (exists)
docs/plans/2026-06-14-no-more-spellbooks.md          # (this file)
```

---

## Task 0: Gradle / NeoForge project scaffold

**Files:**
- Create: `settings.gradle`, `gradle.properties`, `build.gradle`
- Create: `src/main/resources/META-INF/neoforge.mods.toml`
- Create: `src/main/resources/pack.mcmeta`
- Create: `src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java`
- Create: `.gitignore`

- [ ] **Step 1: Create `.gitignore`**

```gitignore
.gradle/
build/
run/
*.classpath
*.project
.idea/
*.iml
```

- [ ] **Step 2: Create `settings.gradle`**

```gradle
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven { url = 'https://maven.neoforged.net/releases' }
    }
}
plugins {
    id 'org.gradle.toolchains.foojay-resolver-convention' version '0.8.0'
}
rootProject.name = 'nomorespellbooks'
```

- [ ] **Step 3: Create `gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx3G
org.gradle.daemon=true
neo_version=21.1.93
minecraft_version=1.21.1
parchment_minecraft=1.21.1
parchment_version=2024.11.17
mod_id=nomorespellbooks
mod_version=1.0.0
mod_group=com.nms.nomorespellbooks
irons_jar=D:/Minecraft/curseforge/Instances/iron spell_spell ui/mods/irons_spellbooks-1.21.1-3.16.0.jar
```

- [ ] **Step 4: Create `build.gradle`** (ModDevGradle; compiles against the local Iron's + lib jars; JUnit for unit tests)

```gradle
plugins {
    id 'java'
    id 'net.neoforged.moddev' version '2.0.78'
}

version = project.mod_version
group = project.mod_group

java.toolchain.languageVersion = JavaLanguageVersion.of(21)

neoForge {
    version = project.neo_version
    parchment {
        minecraftVersion = project.parchment_minecraft
        mappingsVersion = project.parchment_version
    }
    runs {
        client { client() }
    }
    mods {
        nomorespellbooks { sourceSet sourceSets.main }
    }
}

repositories {
    mavenCentral()
    flatDir { dirs 'D:/Minecraft/curseforge/Instances/iron spell_spell ui/mods' }
}

dependencies {
    // Iron's Spells API + libs it references in signatures we touch (compile-only; provided at runtime by the instance)
    compileOnly files(project.irons_jar)
    compileOnly fileTree(dir: 'D:/Minecraft/curseforge/Instances/iron spell_spell ui/mods',
        includes: ['curios-*.jar', 'geckolib-*.jar', 'azurelib-*.jar'])

    testImplementation platform('org.junit:junit-bom:5.10.2')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}

test { useJUnitPlatform() }
```

- [ ] **Step 5: Create `src/main/resources/pack.mcmeta`**

```json
{ "pack": { "description": "No More Spellbooks", "pack_format": 34 } }
```

- [ ] **Step 6: Create `src/main/resources/META-INF/neoforge.mods.toml`**

```toml
modLoader = "javafml"
loaderVersion = "[4,)"
license = "All Rights Reserved"

[[mods]]
modId = "nomorespellbooks"
version = "${mod_version}"
displayName = "No More Spellbooks : Iron's Spells 'n Spellbooks"
description = "Learn spells from scrolls and cast them without a spellbook."

[[mixins]]
config = "nomorespellbooks.mixins.json"

[[dependencies.nomorespellbooks]]
modId = "neoforge"
type = "required"
versionRange = "[21.1,)"
ordering = "NONE"
side = "BOTH"

[[dependencies.nomorespellbooks]]
modId = "irons_spellbooks"
type = "required"
versionRange = "[3.16,)"
ordering = "AFTER"
side = "BOTH"
```

> Note: ModDevGradle interpolates `${mod_version}` from a `tokens` block if configured; to avoid interpolation setup, you may hardcode `version = "1.0.0"`. Hardcode it now.

- [ ] **Step 7: Create entrypoint `NoMoreSpellbooks.java`** (minimal; expanded in later tasks)

```java
package com.nms.nomorespellbooks;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(NoMoreSpellbooks.MODID)
public class NoMoreSpellbooks {
    public static final String MODID = "nomorespellbooks";
    public static final Logger LOG = LogUtils.getLogger();

    public static ResourceLocation loc(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    public NoMoreSpellbooks(IEventBus modBus) {
        // Registration wiring added in later tasks (attachments, payloads, config, client).
        LOG.info("No More Spellbooks initializing");
    }
}
```

- [ ] **Step 8: Generate the Gradle wrapper**

Run: `cd "D:\Minecraft\mod-dev\no-more-spellbooks" && gradle wrapper --gradle-version 8.10`
(If `gradle` is not on PATH, install it or use an existing wrapper copied from the NeoForge MDK.)
Expected: creates `gradlew`, `gradlew.bat`, `gradle/wrapper/*`.

- [ ] **Step 9: Verify the project configures and compiles the (empty) mod**

Run: `./gradlew compileJava --no-daemon`
Expected: `BUILD SUCCESSFUL`. If Iron's classes are missing at compile, confirm `irons_jar` path in `gradle.properties`.

- [ ] **Step 10: Create `nomorespellbooks.mixins.json`** (empty mixin list for now; populated in Task 6)

```json
{
  "required": true,
  "minVersion": "0.8.5",
  "package": "com.nms.nomorespellbooks.mixin",
  "compatibilityLevel": "JAVA_21",
  "mixins": [],
  "client": [],
  "injectors": { "defaultRequire": 1 }
}
```

- [ ] **Step 11: Commit**

```bash
git add -A
git commit -m "chore: scaffold NeoForge project for No More Spellbooks"
```

---

## Task 1: Pure install/learn rules (TDD)

`InstallRules` holds all decision logic with **no Minecraft runtime dependency** so it is unit-testable.
It works on primitive/`ResourceLocation`-free terms: callers pass already-resolved bounds.

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/logic/InstallRules.java`
- Test: `src/test/java/com/nms/nomorespellbooks/logic/InstallRulesTest.java`

- [ ] **Step 1: Write the failing test**

```java
package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InstallRulesTest {

    @Test
    void clampLevel_clampsBetweenSpellMinAndLearnedCap() {
        // spellMin=1, spellMax=10, learnedCap=7
        assertEquals(7, InstallRules.clampLevel(9, 1, 10, 7)); // above cap -> cap
        assertEquals(1, InstallRules.clampLevel(0, 1, 10, 7)); // below min -> min
        assertEquals(5, InstallRules.clampLevel(5, 1, 10, 7)); // in range -> unchanged
    }

    @Test
    void clampLevel_capNeverExceedsSpellMax() {
        // learnedCap somehow 99 but spellMax=10
        assertEquals(10, InstallRules.clampLevel(99, 1, 10, 99));
    }

    @Test
    void canInstall_requiresLearnedCapAtLeastOne() {
        assertTrue(InstallRules.canInstall(7));   // learned
        assertFalse(InstallRules.canInstall(0));  // never learned
    }

    @Test
    void mergeLearned_keepsHigherLevel() {
        assertEquals(7, InstallRules.mergeLearned(0, 7));  // new learn
        assertEquals(7, InstallRules.mergeLearned(7, 5));  // lower scroll ignored
        assertEquals(9, InstallRules.mergeLearned(7, 9));  // higher scroll raises
    }

    @Test
    void isScrollLearnable_onlyWhenScrollLevelExceedsLearned() {
        assertTrue(InstallRules.isScrollLearnable(0, 1));   // new spell
        assertTrue(InstallRules.isScrollLearnable(5, 7));   // higher
        assertFalse(InstallRules.isScrollLearnable(7, 7));  // equal
        assertFalse(InstallRules.isScrollLearnable(7, 3));  // lower
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.nms.nomorespellbooks.logic.InstallRulesTest" --no-daemon`
Expected: FAIL — `InstallRules` does not exist / cannot find symbol.

- [ ] **Step 3: Write minimal implementation**

```java
package com.nms.nomorespellbooks.logic;

/** Pure decision logic for learning and installing spells. No Minecraft dependencies. */
public final class InstallRules {
    private InstallRules() {}

    /** Highest level a player may install for a spell, given the spell's own bounds and learned cap. */
    public static int effectiveCap(int spellMax, int learnedCap) {
        return Math.min(spellMax, learnedCap);
    }

    /** Clamp a requested install level to [spellMin, min(spellMax, learnedCap)]. */
    public static int clampLevel(int requested, int spellMin, int spellMax, int learnedCap) {
        int hi = effectiveCap(spellMax, learnedCap);
        int lo = Math.max(1, spellMin);
        if (lo > hi) return hi; // degenerate; cap wins
        return Math.max(lo, Math.min(requested, hi));
    }

    /** A spell can be installed only if it has been learned at level >= 1. */
    public static boolean canInstall(int learnedCap) {
        return learnedCap >= 1;
    }

    /** New learned cap after seeing a scroll of the given level. */
    public static int mergeLearned(int currentLearned, int scrollLevel) {
        return Math.max(currentLearned, scrollLevel);
    }

    /** A scroll is worth learning only if it grants a strictly higher level than already learned. */
    public static boolean isScrollLearnable(int currentLearned, int scrollLevel) {
        return scrollLevel > currentLearned;
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.nms.nomorespellbooks.logic.InstallRulesTest" --no-daemon`
Expected: PASS (5 tests).

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: pure install/learn rules with unit tests"
```

---

## Task 2: Data model + codecs + attachments

**Files:**
- Create: `data/InstalledEntry.java`, `data/InstalledSpells.java`, `data/LearnedSpells.java`, `data/NmsAttachments.java`
- Modify: `NoMoreSpellbooks.java` (register attachments)

- [ ] **Step 1: Create `data/InstalledEntry.java`**

```java
package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

public record InstalledEntry(ResourceLocation spellId, int level) {
    public static final Codec<InstalledEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
        ResourceLocation.CODEC.fieldOf("spell").forGetter(InstalledEntry::spellId),
        Codec.INT.fieldOf("level").forGetter(InstalledEntry::level)
    ).apply(i, InstalledEntry::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, InstalledEntry> STREAM_CODEC =
        StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, InstalledEntry::spellId,
            ByteBufCodecs.VAR_INT, InstalledEntry::level,
            InstalledEntry::new);
}
```

- [ ] **Step 2: Create `data/InstalledSpells.java`** (mutable holder kept in an attachment)

```java
package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class InstalledSpells {
    public static final Codec<InstalledSpells> CODEC =
        InstalledEntry.CODEC.listOf().xmap(InstalledSpells::new, s -> s.entries);

    private final List<InstalledEntry> entries;

    public InstalledSpells() { this.entries = new ArrayList<>(); }
    public InstalledSpells(List<InstalledEntry> entries) { this.entries = new ArrayList<>(entries); }

    public List<InstalledEntry> entries() { return List.copyOf(entries); }

    public Optional<InstalledEntry> find(ResourceLocation id) {
        return entries.stream().filter(e -> e.spellId().equals(id)).findFirst();
    }

    /** Insert or replace the entry for this spell (one entry per spell). */
    public void put(ResourceLocation id, int level) {
        entries.removeIf(e -> e.spellId().equals(id));
        entries.add(new InstalledEntry(id, level));
    }

    public void remove(ResourceLocation id) { entries.removeIf(e -> e.spellId().equals(id)); }

    public InstalledSpells copy() { return new InstalledSpells(entries); }
}
```

- [ ] **Step 3: Create `data/LearnedSpells.java`**

```java
package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;

public final class LearnedSpells {
    public static final Codec<LearnedSpells> CODEC =
        Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).xmap(LearnedSpells::new, s -> s.levels);

    private final Map<ResourceLocation, Integer> levels;

    public LearnedSpells() { this.levels = new HashMap<>(); }
    public LearnedSpells(Map<ResourceLocation, Integer> levels) { this.levels = new HashMap<>(levels); }

    public int cap(ResourceLocation id) { return levels.getOrDefault(id, 0); }
    public Map<ResourceLocation, Integer> view() { return Map.copyOf(levels); }

    /** Raise learned level to max(current, level). */
    public void learn(ResourceLocation id, int level) {
        levels.merge(id, level, Math::max);
    }

    public LearnedSpells copy() { return new LearnedSpells(levels); }
}
```

- [ ] **Step 4: Create `data/NmsAttachments.java`**

```java
package com.nms.nomorespellbooks.data;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import java.util.function.Supplier;

public final class NmsAttachments {
    public static final DeferredRegister<AttachmentType<?>> TYPES =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, NoMoreSpellbooks.MODID);

    public static final Supplier<AttachmentType<LearnedSpells>> LEARNED =
        TYPES.register("learned_spells", () -> AttachmentType
            .builder(LearnedSpells::new)
            .serialize(LearnedSpells.CODEC)
            .copyOnDeath()
            .build());

    public static final Supplier<AttachmentType<InstalledSpells>> INSTALLED =
        TYPES.register("installed_spells", () -> AttachmentType
            .builder(InstalledSpells::new)
            .serialize(InstalledSpells.CODEC)
            .copyOnDeath()
            .build());

    public static LearnedSpells learned(Player p) { return p.getData(LEARNED.get()); }
    public static InstalledSpells installed(Player p) { return p.getData(INSTALLED.get()); }

    private NmsAttachments() {}
}
```

- [ ] **Step 5: Register attachments in the entrypoint**

In `NoMoreSpellbooks` constructor, add after the log line:

```java
        com.nms.nomorespellbooks.data.NmsAttachments.TYPES.register(modBus);
```

- [ ] **Step 6: Compile**

Run: `./gradlew compileJava --no-daemon`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "feat: player data attachments for learned/installed spells"
```

---

## Task 3: Iron's Spells bridge

All Iron's-API coupling lives here so updates touch one file.

**Files:**
- Create: `bridge/IronsSpellsBridge.java`

- [ ] **Step 1: Create `bridge/IronsSpellsBridge.java`**

```java
package com.nms.nomorespellbooks.bridge;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.capabilities.magic.SpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/** Single point of contact with Iron's Spells API. */
public final class IronsSpellsBridge {
    private IronsSpellsBridge() {}

    /** Resolve a spell by id, or null if unknown/disabled. */
    @Nullable
    public static AbstractSpell spell(ResourceLocation id) {
        AbstractSpell s = SpellRegistry.getSpell(id);
        // SpellRegistry.getSpell returns the "none" spell for unknown ids; treat that as null.
        if (s == null || s == SpellRegistry.none() || !s.isEnabled()) return null;
        return s;
    }

    public static int spellMin(AbstractSpell s) { return s.getMinLevel(); }
    public static int spellMax(AbstractSpell s) { return s.getMaxLevel(); }

    /** True if the stack is an Iron's scroll; reads its (spellId, level) into out[0], out[1] when so. */
    @Nullable
    public static ScrollInfo readScroll(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof io.redspace.ironsspellbooks.item.Scroll)) return null;
        if (!ISpellContainer.isSpellContainer(stack)) return null;
        ISpellContainer c = ISpellContainer.get(stack);
        List<io.redspace.ironsspellbooks.api.spells.SpellSlot> active = c.getActiveSpells();
        if (active.isEmpty()) return null;
        SpellData d = active.get(0).spellData();
        return new ScrollInfo(d.getSpell().getSpellResource(), d.getLevel());
    }

    public record ScrollInfo(ResourceLocation spellId, int level) {}

    /** Mark a spell as learned in Iron's own LearnedSpellData so requiresLearning() spells unlock. */
    public static void markIronsLearned(Player player, ResourceLocation spellId) {
        MagicData magic = MagicData.getPlayerMagicData(player);
        // LearnedSpellData is stored on MagicData / its own attachment; see Step 2 note.
        // We access it through the documented field set; finalize exact accessor during impl.
        try {
            io.redspace.ironsspellbooks.api.magic.LearnedSpellData learned =
                IronsLearnedAccess.get(player);
            if (learned != null) learned.learnedSpells.add(spellId);
        } catch (Throwable t) {
            com.nms.nomorespellbooks.NoMoreSpellbooks.LOG.debug("Could not mark Iron's learned: {}", t.toString());
        }
    }

    /** Build a virtual spellbook ItemStack whose container holds the given (spell, level) pairs. */
    public static ItemStack buildVirtualSpellbook(List<SpellData> spells) {
        ItemStack book = new ItemStack(ItemRegistry.SPELL_BOOK.get());
        ISpellContainer container = ISpellContainer.create(Math.max(1, spells.size()), true, false);
        ISpellContainer.set(book, container);
        var mutable = container.mutableCopy();
        for (int i = 0; i < spells.size(); i++) {
            mutable.addSpellAtSlot(spells.get(i).getSpell(), spells.get(i).getLevel(), i, false, null);
        }
        ISpellContainer.set(book, mutable);
        return book;
    }

    public static SpellData spellData(AbstractSpell spell, int level) { return new SpellData(spell, level); }
}
```

- [ ] **Step 2: Investigate the two uncertain Iron's accessors before relying on them**

Use the JDK shipped with the instance to confirm signatures (no decompiler needed for signatures):

Run (PowerShell):
```
$javap="D:\Minecraft\curseforge\Install\runtime\java-runtime-gamma\windows-x64\java-runtime-gamma\bin\javap.exe"
$jar="D:\Minecraft\curseforge\Instances\iron spell_spell ui\mods\irons_spellbooks-1.21.1-3.16.0.jar"
& $javap -p -cp $jar io.redspace.ironsspellbooks.api.registry.SpellRegistry | findstr /i "none getSpell"
& $javap -p -cp $jar io.redspace.ironsspellbooks.registries.ItemRegistry | findstr /i "SPELL_BOOK"
& $javap -p -cp $jar io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable
& $javap -p -cp $jar io.redspace.ironsspellbooks.api.magic.MagicData | findstr /i "Learned"
```
Then adjust `IronsSpellsBridge`:
- If `SpellRegistry.none()` does not exist, use `getSpell` returning null check only.
- Use the exact `ISpellContainerMutable.addSpellAtSlot(...)` signature shown (param order/types).
- Locate where `LearnedSpellData` is read from the player. If `MagicData` exposes a getter, replace
  `IronsLearnedAccess.get(player)` with it. Otherwise create `bridge/IronsLearnedAccess.java` that reads the
  attachment from `DataAttachmentRegistry` (decompile `LearnedSpellData` usages with Vineflower —
  Step 3 — to find the attachment holder).

- [ ] **Step 3: (If needed) decompile to find the LearnedSpellData attachment holder**

Run:
```
curl -L -o vineflower.jar https://github.com/Vineflower/vineflower/releases/download/1.10.1/vineflower-1.10.1.jar
java -jar vineflower.jar --only="io/redspace/ironsspellbooks/api/magic/LearnedSpellData.java,io/redspace/ironsspellbooks/registries/DataAttachmentRegistry.java" "D:/Minecraft/curseforge/Instances/iron spell_spell ui/mods/irons_spellbooks-1.21.1-3.16.0.jar" ./decomp
```
Read `./decomp` output to find the `AttachmentType<LearnedSpellData>` and its getter; implement
`bridge/IronsLearnedAccess.java` accordingly (a 5-line `player.getData(holder)` wrapper). Do NOT commit `./decomp`.

- [ ] **Step 4: Compile**

Run: `./gradlew compileJava --no-daemon`
Expected: `BUILD SUCCESSFUL` after the Step-2/3 adjustments.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: Iron's Spells bridge (scroll read, virtual spellbook, learned-flag)"
```

---

## Task 4: Network payloads + server validation + sync

**Files:**
- Create: `network/NmsPayloads.java`, `network/NmsServerHandler.java`
- Modify: `NoMoreSpellbooks.java` (register payloads + login sync event)

- [ ] **Step 1: Create `network/NmsPayloads.java`** (6 payload records)

```java
package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.data.InstalledEntry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Map;

public final class NmsPayloads {
    private NmsPayloads() {}

    public record LearnSpell(int slot, ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<LearnSpell> TYPE = new Type<>(NoMoreSpellbooks.loc("learn"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LearnSpell> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LearnSpell::slot,
            ResourceLocation.STREAM_CODEC, LearnSpell::spellId,
            ByteBufCodecs.VAR_INT, LearnSpell::level, LearnSpell::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record InstallSpell(ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<InstallSpell> TYPE = new Type<>(NoMoreSpellbooks.loc("install"));
        public static final StreamCodec<RegistryFriendlyByteBuf, InstallSpell> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, InstallSpell::spellId,
            ByteBufCodecs.VAR_INT, InstallSpell::level, InstallSpell::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SetLevel(ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<SetLevel> TYPE = new Type<>(NoMoreSpellbooks.loc("set_level"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetLevel> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, SetLevel::spellId,
            ByteBufCodecs.VAR_INT, SetLevel::level, SetLevel::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Uninstall(ResourceLocation spellId) implements CustomPacketPayload {
        public static final Type<Uninstall> TYPE = new Type<>(NoMoreSpellbooks.loc("uninstall"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Uninstall> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, Uninstall::spellId, Uninstall::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SyncLearned(Map<ResourceLocation, Integer> levels) implements CustomPacketPayload {
        public static final Type<SyncLearned> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_learned"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncLearned> CODEC = StreamCodec.composite(
            ByteBufCodecs.map(java.util.HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.VAR_INT),
            SyncLearned::levels, SyncLearned::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SyncInstalled(List<InstalledEntry> entries) implements CustomPacketPayload {
        public static final Type<SyncInstalled> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_installed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncInstalled> CODEC = StreamCodec.composite(
            InstalledEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), SyncInstalled::entries, SyncInstalled::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
```

- [ ] **Step 2: Create `network/NmsServerHandler.java`** (validation + apply + sync)

```java
package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.InstalledSpells;
import com.nms.nomorespellbooks.data.LearnedSpells;
import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.logic.InstallRules;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class NmsServerHandler {
    private NmsServerHandler() {}

    public static void learn(NmsPayloads.LearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            ItemStack stack = player.getInventory().getItem(p.slot());
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null || !info.spellId().equals(p.spellId()) || info.level() != p.level()) return; // stale
            LearnedSpells learned = NmsAttachments.learned(player);
            if (!InstallRules.isScrollLearnable(learned.cap(p.spellId()), info.level())) return;
            learned.learn(p.spellId(), info.level());
            IronsSpellsBridge.markIronsLearned(player, p.spellId());
            if (Config.consumeScrollOnLearn()) stack.shrink(1);
            syncTo(player);
        });
    }

    public static void install(NmsPayloads.InstallSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> applyInstall((ServerPlayer) ctx.player(), p.spellId(), p.level()));
    }

    public static void setLevel(NmsPayloads.SetLevel p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (NmsAttachments.installed(player).find(p.spellId()).isEmpty()) return; // only adjust installed
            applyInstall(player, p.spellId(), p.level());
        });
    }

    public static void uninstall(NmsPayloads.Uninstall p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            NmsAttachments.installed(player).remove(p.spellId());
            syncTo(player);
        });
    }

    private static void applyInstall(ServerPlayer player, ResourceLocation id, int requested) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        if (!InstallRules.canInstall(cap)) return;
        int level = InstallRules.clampLevel(requested, IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), cap);
        NmsAttachments.installed(player).put(id, level);
        syncTo(player);
    }

    public static void syncTo(ServerPlayer player) {
        LearnedSpells l = NmsAttachments.learned(player);
        InstalledSpells in = NmsAttachments.installed(player);
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncLearned(l.view()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncInstalled(in.entries()));
    }
}
```

- [ ] **Step 3: Register payloads + login sync in the entrypoint**

Add to `NoMoreSpellbooks`:

```java
    // in constructor:
        modBus.addListener(this::registerPayloads);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(this::onLogin);

    private void registerPayloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToServer(network.NmsPayloads.LearnSpell.TYPE,  network.NmsPayloads.LearnSpell.CODEC,  network.NmsServerHandler::learn);
        r.playToServer(network.NmsPayloads.InstallSpell.TYPE,network.NmsPayloads.InstallSpell.CODEC,network.NmsServerHandler::install);
        r.playToServer(network.NmsPayloads.SetLevel.TYPE,    network.NmsPayloads.SetLevel.CODEC,    network.NmsServerHandler::setLevel);
        r.playToServer(network.NmsPayloads.Uninstall.TYPE,   network.NmsPayloads.Uninstall.CODEC,   network.NmsServerHandler::uninstall);
        r.playToClient(network.NmsPayloads.SyncLearned.TYPE, network.NmsPayloads.SyncLearned.CODEC, com.nms.nomorespellbooks.client.NmsClientData::onSyncLearned);
        r.playToClient(network.NmsPayloads.SyncInstalled.TYPE,network.NmsPayloads.SyncInstalled.CODEC,com.nms.nomorespellbooks.client.NmsClientData::onSyncInstalled);
    }

    private void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp)
            network.NmsServerHandler.syncTo(sp);
    }
```
(Use fully qualified names or add imports. `NmsClientData` (dist-safe) is created in Task 7 Step 1a; if compiling Task 4 in isolation, create that class first or temporarily stub the two `onSync*` handlers.)

- [ ] **Step 4: Verify payload stream codecs against runtime API**

Run: `./gradlew compileJava --no-daemon`
Expected: `BUILD SUCCESSFUL`. If `ByteBufCodecs.map`/`list` signatures differ in this NeoForge build, adjust per the compiler error (these are the documented 1.21.1 helpers).

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: networking payloads with server-side validation and sync"
```

---

## Task 5: Config

**Files:**
- Create: `Config.java`
- Modify: `NoMoreSpellbooks.java` (register config)

- [ ] **Step 1: Create `Config.java`**

```java
package com.nms.nomorespellbooks;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CONSUME_SCROLL;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CONSUME_SCROLL = b.comment("Consume one scroll when learning a spell through the UI.")
            .define("consumeScrollOnLearn", true);
        SPEC = b.build();
    }

    public static boolean consumeScrollOnLearn() { return CONSUME_SCROLL.get(); }

    private Config() {}
}
```

- [ ] **Step 2: Register config in entrypoint constructor**

```java
        net.neoforged.fml.ModLoadingContext.get().getActiveContainer()
            .registerConfig(net.neoforged.fml.config.ModConfig.Type.COMMON, Config.SPEC);
```
(If the NeoForge 21.1 API uses `ModContainer container` injected into the mod constructor instead, accept
`ModContainer container` as a second constructor param and call `container.registerConfig(...)`.)

- [ ] **Step 3: Compile + Commit**

Run: `./gradlew compileJava --no-daemon` (Expected: SUCCESS)
```bash
git add -A
git commit -m "feat: config option for scroll consumption"
```

---

## Task 6: Mixin — inject installed loadout into SpellSelectionManager

This is the integration core. Confirm Iron's internals by decompiling before writing the inject body.

**Files:**
- Create: `mixin/SpellSelectionManagerMixin.java`
- Modify: `nomorespellbooks.mixins.json` (add the mixin), `bridge/IronsSpellsBridge.java` (helper to list installed SpellData + cached virtual book)

- [ ] **Step 1: Decompile the target methods**

Run:
```
java -jar vineflower.jar --only="io/redspace/ironsspellbooks/api/magic/SpellSelectionManager.java" "D:/Minecraft/curseforge/Instances/iron spell_spell ui/mods/irons_spellbooks-1.21.1-3.16.0.jar" ./decomp
```
Read `./decomp/.../SpellSelectionManager.java`. Confirm:
1. `init(Player)` calls `initItem(stack, slotString)` and `addOrMergeSelectionOption(...)`.
2. How `SelectionOption.getCastSource()` maps a `slot` string to `CastSource` (which slot strings yield
   `SPELLBOOK`). The injected option's `slot` must be one that resolves to `SPELLBOOK`.
3. How the **cast path** turns a selected `SelectionOption` back into the casting `ItemStack`
   (search the jar for `getItemBySlot`/curio lookups in the cast packet handler). Note the method that
   resolves slot→stack; if it cannot resolve our slot, plan a second tiny mixin to return the cached
   virtual spellbook for our slot string (record findings here before coding).

- [ ] **Step 2: Add installed-loadout helpers to `IronsSpellsBridge`**

```java
    // builds the SpellData list for a player's installed spells (skips unknown/disabled)
    public static java.util.List<SpellData> installedSpellData(net.minecraft.world.entity.player.Player p) {
        var out = new java.util.ArrayList<SpellData>();
        for (var e : com.nms.nomorespellbooks.data.NmsAttachments.installed(p).entries()) {
            AbstractSpell s = spell(e.spellId());
            if (s != null) out.add(new SpellData(s, e.level()));
        }
        return out;
    }
```

- [ ] **Step 3: Write the mixin** (slot string per Step-1 finding; `NMS_SLOT` shown as placeholder constant to replace with the confirmed SPELLBOOK-resolving slot, e.g. `SpellSelectionManager.OFFHAND`-style custom)

```java
package com.nms.nomorespellbooks.mixin;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(SpellSelectionManager.class)
public abstract class SpellSelectionManagerMixin {

    // The slot string Iron's recognizes as a spellbook source. Confirm in Step 1; declare here.
    private static final String NMS_SLOT = "nomorespellbooks:installed";

    // matches the private initItem(ItemStack, String) found in Step 1
    private void nms$initItem(net.minecraft.world.item.ItemStack stack, String slot) {}

    @Inject(method = "init", at = @At("TAIL"))
    private void nms$injectInstalled(Player player, CallbackInfo ci) {
        List<SpellData> installed = IronsSpellsBridge.installedSpellData(player);
        if (installed.isEmpty()) return;
        net.minecraft.world.item.ItemStack virtual = IronsSpellsBridge.buildVirtualSpellbook(installed);
        // Reuse Iron's own ingestion so options/wheel/cast-source behave like a real spellbook:
        ((SpellSelectionManagerInvoker)(Object)this).nms$callInitItem(virtual, NMS_SLOT);
    }
}
```

- [ ] **Step 4: Create the invoker accessor** (so the mixin can call Iron's private `initItem`)

Create `mixin/SpellSelectionManagerInvoker.java`:
```java
package com.nms.nomorespellbooks.mixin;

import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SpellSelectionManager.class)
public interface SpellSelectionManagerInvoker {
    @Invoker("initItem")
    void nms$callInitItem(ItemStack stack, String slot);
}
```
Then delete the unused `nms$initItem` stub from Step 3.

- [ ] **Step 5: Register both mixins** in `nomorespellbooks.mixins.json` `mixins` array:

```json
  "mixins": [ "SpellSelectionManagerMixin", "SpellSelectionManagerInvoker" ],
```

- [ ] **Step 6: Handle cast-source / stack resolution per Step-1 finding**

If Step 1 showed the cast path resolves the stack from the slot string and our `NMS_SLOT` isn't a real
equipment/curio slot, add a targeted `@Inject`/`@Redirect` mixin on that resolver to return the cached
virtual spellbook when the slot equals `NMS_SLOT`, and ensure `getCastSource()` yields `SPELLBOOK` for it.
Record the exact target method from Step 1 and implement it the same way (Invoker/Inject). Cache the virtual
book on the player via a transient field or rebuild it from `installedSpellData` on demand (rebuild is simplest
and avoids stale state).

- [ ] **Step 7: Compile**

Run: `./gradlew compileJava --no-daemon`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 8: Commit**

```bash
git add -A
git commit -m "feat: mixin injecting installed loadout into Iron's spell selection"
```

---

## Task 7: Client — keybind, sync cache, screens

**Files:**
- Create: `client/NmsClientData.java`, `client/NmsClient.java`, `client/ui/CodexScreen.java`, `client/ui/LearnScreen.java`
- Modify: `assets/nomorespellbooks/lang/en_us.json`

- [ ] **Step 1a: Create `client/NmsClientData.java`** (dist-SAFE: synced caches + S→C handlers; NO client-only imports, so registering these handlers in common never loads client-only classes on a dedicated server)

```java
package com.nms.nomorespellbooks.client;

import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Holds the client's synced copies of learned/installed data. Safe to load on any side. */
public final class NmsClientData {
    private NmsClientData() {}

    public static final Map<ResourceLocation, Integer> LEARNED = new HashMap<>();
    public static volatile List<InstalledEntry> INSTALLED = List.of();

    public static void onSyncLearned(NmsPayloads.SyncLearned p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { LEARNED.clear(); LEARNED.putAll(p.levels()); });
    }
    public static void onSyncInstalled(NmsPayloads.SyncInstalled p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> INSTALLED = List.copyOf(p.entries()));
    }
}
```

- [ ] **Step 1b: Create `client/NmsClient.java`** (client-ONLY: keybind + open screen)

```java
package com.nms.nomorespellbooks.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = NoMoreSpellbooks.MODID, value = Dist.CLIENT)
public final class NmsClient {
    private NmsClient() {}

    public static final KeyMapping OPEN_CODEX = new KeyMapping(
        "key.nomorespellbooks.open_codex",
        KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, // default unbound
        "key.categories.nomorespellbooks");

    public static void registerKeys(RegisterKeyMappingsEvent e) { e.register(OPEN_CODEX); }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        while (OPEN_CODEX.consumeClick()) {
            mc.setScreen(new com.nms.nomorespellbooks.client.ui.CodexScreen());
        }
    }
}
```

> In Task 4 Step 3, the `playToClient` handlers reference `NmsClientData::onSync*` (dist-safe), NOT `NmsClient`.

- [ ] **Step 2: Wire client setup into the entrypoint** (mod-bus listener, client-only)

In `NoMoreSpellbooks` constructor:
```java
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            modBus.addListener(com.nms.nomorespellbooks.client.NmsClient::registerKeys);
```

- [ ] **Step 3: Create `client/ui/CodexScreen.java`** (main management UI: learned list, installed list, level steppers, uninstall, "Learn Spell" button)

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CodexScreen extends Screen {
    public CodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    @Override
    protected void init() {
        int x = this.width / 2;
        addRenderableWidget(Button.builder(Component.translatable("button.nomorespellbooks.learn"),
            b -> this.minecraft.setScreen(new LearnScreen(this)))
            .bounds(x - 100, 24, 200, 20).build());

        // Installed list with level - / + / uninstall
        int y = 56;
        for (InstalledEntry e : NmsClientData.INSTALLED) {
            AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
            if (spell == null) continue;
            final ResourceLocation id = e.spellId();
            int cap = NmsClientData.LEARNED.getOrDefault(id, 0);
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = InstallRules.effectiveCap(IronsSpellsBridge.spellMax(spell), cap);

            addRenderableWidget(Button.builder(Component.literal("-"),
                b -> send(new NmsPayloads.SetLevel(id, InstallRules.clampLevel(e.level() - 1, min, IronsSpellsBridge.spellMax(spell), cap))))
                .bounds(x - 140, y, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal("+"),
                b -> send(new NmsPayloads.SetLevel(id, InstallRules.clampLevel(e.level() + 1, min, IronsSpellsBridge.spellMax(spell), cap))))
                .bounds(x + 120, y, 20, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("button.nomorespellbooks.uninstall"),
                b -> send(new NmsPayloads.Uninstall(id))).bounds(x + 144, y, 60, 20).build());
            y += 24;
        }

        // Learned-but-not-installed -> Install buttons at max level
        int y2 = 56;
        for (Map.Entry<ResourceLocation, Integer> le : NmsClientData.LEARNED.entrySet()) {
            ResourceLocation id = le.getKey();
            boolean installed = NmsClientData.INSTALLED.stream().anyMatch(i -> i.spellId().equals(id));
            if (installed) continue;
            AbstractSpell spell = IronsSpellsBridge.spell(id);
            if (spell == null) continue;
            int cap = le.getValue();
            int lvl = InstallRules.clampLevel(cap, Math.max(1, IronsSpellsBridge.spellMin(spell)),
                IronsSpellsBridge.spellMax(spell), cap);
            addRenderableWidget(Button.builder(Component.literal("+ " + spell.getSpellName() + " (" + lvl + ")"),
                b -> send(new NmsPayloads.InstallSpell(id, lvl)))
                .bounds(x - 340, y2, 180, 20).build());
            y2 += 24;
        }
    }

    private void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload p) {
        PacketDistributor.sendToServer(p);
        this.minecraft.execute(() -> { if (this.minecraft.screen == this) this.rebuildWidgets(); });
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);
        g.drawString(this.font, Component.translatable("label.nomorespellbooks.learned"), this.width/2 - 340, 44, 0xAAAAAA);
        g.drawString(this.font, Component.translatable("label.nomorespellbooks.installed"), this.width/2 - 140, 44, 0xAAAAAA);
        for (InstalledEntry e : NmsClientData.INSTALLED) { /* level numbers drawn next to steppers if desired */ }
    }

    @Override public boolean isPauseScreen() { return false; }
}
```

> The screen rebuilds from synced data after each action (server is authoritative). Cosmetic polish
> (scrolling list, icons via `spell.getSpellIconResource()`, level text between steppers) can be layered
> on later; this version is functional and compiles.

- [ ] **Step 4: Create `client/ui/LearnScreen.java`** (scans inventory, lists learnable scrolls)

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public class LearnScreen extends Screen {
    private final Screen parent;
    public LearnScreen(Screen parent) {
        super(Component.translatable("screen.nomorespellbooks.learn"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = this.width / 2, y = 40;
        Inventory inv = Minecraft.getInstance().player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            int learned = NmsClientData.LEARNED.getOrDefault(info.spellId(), 0);
            if (!InstallRules.isScrollLearnable(learned, info.level())) continue;
            final int fslot = slot;
            var spell = IronsSpellsBridge.spell(info.spellId());
            String name = spell != null ? spell.getSpellName() : info.spellId().toString();
            addRenderableWidget(Button.builder(
                Component.literal("Learn " + name + " (Lv " + info.level() + ")"),
                b -> { PacketDistributor.sendToServer(new NmsPayloads.LearnSpell(fslot, info.spellId(), info.level()));
                       this.minecraft.execute(this::rebuildWidgets); })
                .bounds(x - 150, y, 300, 20).build());
            y += 24;
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),
            b -> this.minecraft.setScreen(parent)).bounds(x - 100, this.height - 28, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
    }

    @Override public boolean isPauseScreen() { return false; }
}
```

- [ ] **Step 5: Create `assets/nomorespellbooks/lang/en_us.json`**

```json
{
  "key.categories.nomorespellbooks": "No More Spellbooks",
  "key.nomorespellbooks.open_codex": "Open Spell Codex",
  "screen.nomorespellbooks.codex": "Spell Codex",
  "screen.nomorespellbooks.learn": "Learn Spells",
  "button.nomorespellbooks.learn": "Learn Spell",
  "button.nomorespellbooks.uninstall": "Remove",
  "label.nomorespellbooks.learned": "Learned",
  "label.nomorespellbooks.installed": "Installed",
  "gui.back": "Back"
}
```

- [ ] **Step 6: Compile**

Run: `./gradlew compileJava --no-daemon`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "feat: client keybind, sync cache, codex + learn screens"
```

---

## Task 8: Build jar, install to instance, in-game verification

**Files:** none (build + manual test)

- [ ] **Step 1: Build the mod jar**

Run: `./gradlew build --no-daemon`
Expected: `BUILD SUCCESSFUL`; jar at `build/libs/nomorespellbooks-1.0.0.jar`.

- [ ] **Step 2: Install into the test instance**

Run (PowerShell):
```
Copy-Item "D:\Minecraft\mod-dev\no-more-spellbooks\build\libs\nomorespellbooks-1.0.0.jar" "D:\Minecraft\curseforge\Instances\iron spell_spell ui\mods\" -Force
```

- [ ] **Step 3: Launch the instance and run the verification checklist**

Ask the user to launch the instance and confirm each (or run via the `run` skill if available):
1. Mod loads; no crash; keybind appears under Controls → "No More Spellbooks"; bind a key.
2. Obtain Iron's scrolls (creative/commands). Open Codex → Learn Spell → only spells whose scroll level
   exceeds the learned level are listed.
3. Learn a level-7 scroll of a max-10 spell; scroll is consumed (default); UI shows it under Learned.
4. Install it; the level stepper allows only 1–7 (cap), never 8–10.
5. With no spellbook held, the spell appears on Iron's spell wheel/HUD and casts; mana + cooldown apply.
6. A spellbook-gated addon spell, once installed, casts successfully (confirms `CastSource.SPELLBOOK`).
7. A held real spellbook still works alongside installed spells (coexistence).
8. Relog / die-respawn: learned + installed persist.
9. Set `consumeScrollOnLearn=false` in config; learning no longer consumes scrolls.

- [ ] **Step 4: Triage any runtime errors**

For each crash/misbehavior, read `D:\Minecraft\curseforge\Instances\iron spell_spell ui\logs\latest.log`,
fix in the relevant module (mixin target mismatches → revisit Task 6 Step 1 findings), rebuild (Step 1),
reinstall (Step 2), retest. Commit each fix:
```bash
git add -A && git commit -m "fix: <describe runtime fix>"
```

- [ ] **Step 5: Final commit / tag**

```bash
git add -A
git commit -m "chore: v1.0.0 verified in instance" --allow-empty
git tag v1.0.0
```

---

## Self-Review notes (coverage vs spec)

- Learn-from-UI inventory scan → Task 7 Step 4 + Task 4 learn handler. ✓
- Learned-level map / install list attachments, persist + copyOnDeath + sync → Task 2, Task 4. ✓
- Install bounded to [min, min(spellMax, learnedCap)], unlimited count, 1 entry/spell → Task 1, Task 4, Task 7. ✓
- Cast without spellbook via Iron's selection, CastSource.SPELLBOOK, coexist → Task 6 (+Step 1/6 investigation). ✓
- Iron's learned-flag set so requiresLearning() spells unlock → Task 3 markIronsLearned. ✓
- Config consumeScrollOnLearn default true → Task 5. ✓
- Keybind default unbound → Task 7 Step 1. ✓
- Server-authoritative validation → Task 4. ✓
- Unit tests on pure rules → Task 1. ✓

**Known investigation-gated areas (resolved during execution, not placeholders):** exact private
`initItem` signature, the slot string that resolves to `CastSource.SPELLBOOK`, and the cast-path slot→stack
resolver. Task 6 Steps 1 & 6 produce these findings before the dependent code is finalized; the rest of the
plan (Tasks 0–5, 7–8) is fully determined.
