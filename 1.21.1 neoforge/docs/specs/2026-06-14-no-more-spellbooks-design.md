# No More Spellbooks — Design Spec

**Display name:** `No More Spellbooks : Iron's Spells 'n Spellbooks`
**Mod id:** `nomorespellbooks`
**Platform:** Minecraft 1.21.1, NeoForge 21.1.x, Java 21
**Type:** Addon for Iron's Spells 'n Spellbooks (`irons_spellbooks` 3.16.x)

## 1. Purpose

Let a player cast Iron's Spells spells **without holding/equipping a spellbook**. The player
**learns** spells (from Iron's scroll items, via a management UI) and **installs** learned spells
into a personal loadout. Installed spells become castable through Iron's normal casting system
(spell wheel / cast keybinds), counted as if cast from a spellbook so that other addons' spells
that require a spellbook/equipment source continue to work.

## 2. Goals & Non-goals

**Goals**
- Learn spells through a management UI that scans the player's inventory for scrolls.
- Track, per spell, the **highest level learned**.
- Install learned spells at any level from `1` (or the spell's own min) up to the highest learned level.
- Unlimited number of installed spells (no slot cap).
- Cast installed spells via Iron's existing selection/cast flow, reported as `CastSource.SPELLBOOK`.
- Coexist with real spellbooks (their spells still appear and cast normally).
- Server-authoritative; works in singleplayer and on dedicated servers.

**Non-goals**
- No right-click-to-learn interaction (learning happens only through the UI).
- No new spells, no balance/economy beyond optional scroll consumption.
- No replacement of Iron's mana/cooldown systems (reused as-is).
- Removing or disabling spellbook items is out of scope (they remain usable).

## 3. Key Iron's Spells API facts (verified against 3.16.0 jar)

- `io.redspace.ironsspellbooks.api.spells.AbstractSpell`
  - `getSpellId()`, `getMaxLevel()`, `getMinLevel()`, `isLearned(Player)`, `requiresLearning()`.
- `io.redspace.ironsspellbooks.api.registry.SpellRegistry` — resolve spell by id / iterate spells.
- `io.redspace.ironsspellbooks.api.spells.SpellData` — `(AbstractSpell, level)` pair.
- `io.redspace.ironsspellbooks.api.spells.ISpellContainer`
  - `create(int maxSpells, boolean spellWheel, boolean mustEquip)`, `getOrCreate(stack)`, `get(stack)`,
    `getActiveSpells()`, `getSpellAtIndex(int)`.
  - Scroll stacks carry an `ISpellContainer` (one active spell slot → spellId + level).
- `io.redspace.ironsspellbooks.api.magic.SpellSelectionManager`
  - Constructed per-player; `init(Player)` calls `initItem(mainhand, MAINHAND)`,
    `initItem(offhand, OFFHAND)`, `initCurioItems(player)` to aggregate selectable spells.
  - **Injection point** for approach (1): mixin `@Inject` at `TAIL` of `init(Player)`.
- `io.redspace.ironsspellbooks.api.magic.MagicData` — player magic capability
  (`getPlayerMagicData(LivingEntity)`); reachable via `DataAttachmentRegistry.MAGIC_DATA`.
- `io.redspace.ironsspellbooks.api.magic.LearnedSpellData` — Iron's built-in learned set
  (`Set<ResourceLocation> learnedSpells`). Level-less, so we keep our own level map, but we also
  populate this set so spells gated by `requiresLearning()` unlock.
- `io.redspace.ironsspellbooks.api.spells.CastSource` — enum incl. `SPELLBOOK`, `SCROLL`, `SWORD`,
  `MOB`, `COMMAND`, `NONE`. `SPELLBOOK.consumesMana()` and `respectsCooldown()` apply.

## 4. Architecture

Approach **(1): inject installed spells into the player's spell selection via Mixin**, backed by a
generated **virtual spellbook** `ItemStack` so casts resolve a real spellbook item and report
`CastSource.SPELLBOOK`.

### 4.1 Player data (two NeoForge `AttachmentType`s)

Both are persisted to disk and synced to the owning client. Both survive death and dimension change
(`.copyOnDeath()`), and are serialized with codecs.

1. **`LEARNED_SPELLS`** — `Map<ResourceLocation, Integer>`: spellId → highest learned level.
2. **`INSTALLED_SPELLS`** — ordered `List<InstalledEntry>` where `InstalledEntry = (ResourceLocation spellId, int level)`.
   - Invariant: at most one entry per spellId; `spell.getMinLevel() <= level <= LEARNED_SPELLS[spellId]`.

We do **not** reuse Iron's `LearnedSpellData` as our source of truth (it is level-less), but on every
learn we also add the spellId to the player's Iron's `LearnedSpellData` so `requiresLearning()` spells
unlock for all sources.

### 4.2 Virtual spellbook + casting integration

- A helper builds an `ISpellContainer` from `INSTALLED_SPELLS`:
  `ISpellContainer.create(size, spellWheel=true, mustEquip=false)` then fills slots with each installed
  `(spell, level)`. Size = number of installed spells (dynamic).
- The container is written onto a **virtual spellbook `ItemStack`** (an Iron's spellbook item instance),
  cached per player and rebuilt whenever `INSTALLED_SPELLS` changes.
- **Mixin** `SpellSelectionManagerMixin` `@Inject(at = TAIL)` into `init(Player)`: calls Iron's existing
  `initItem(virtualSpellbookStack, NMS_SLOT)` where `NMS_SLOT = "nomorespellbooks:installed"`, so installed
  spells become regular selection options on the wheel/HUD.
- **Cast source resolution:** the cast flow must (a) report `CastSource.SPELLBOOK` and (b) resolve the
  casting `ItemStack` to the virtual spellbook for slot `NMS_SLOT`. The exact resolution hook (the
  client→server cast packet handler / `Utils` slot→stack lookup) is identified during planning by
  decompiling the cast path; the requirement is fixed here: **installed-spell casts behave identically to
  casting that spell from an equipped spellbook.**

> Risk: this couples to Iron's internal `init`/cast-resolution methods. Mitigation: isolate all coupling in
> the mixin + a single `IronsSpellsBridge` class so a future Iron's update needs changes in one place.

### 4.3 Learning flow (UI-driven, inventory scan)

No right-click interaction. In the management UI, a **"Learn Spell"** button opens a learn page:

1. Scan the player's inventory for Iron's scroll stacks; for each, read its `ISpellContainer` →
   `(spellId, scrollLevel)`.
2. Show an entry **only if** `scrollLevel > LEARNED_SPELLS.getOrDefault(spellId, 0)` (i.e. new spell, or a
   higher-level scroll than already learned). Equal/lower scrolls are hidden.
3. On "Learn": client sends `LearnSpellPayload(inventorySlot, expectedSpellId, expectedLevel)`. Server
   re-validates the scroll is present at that slot with that spell/level, then:
   - `LEARNED_SPELLS[spellId] = max(current, scrollLevel)`,
   - add spellId to Iron's `LearnedSpellData`,
   - consume one scroll from that slot **if** config `consumeScrollOnLearn` (default `true`),
   - sync `LEARNED_SPELLS` back to client.

### 4.4 Management UI

Opened by a configurable keybind (default **unbound**, set in Controls). Custom `Screen` (+ `MenuType` if a
server-validated menu container is warranted; otherwise a screen driven purely by sync'd attachment data +
action payloads).

- **Main view** — two columns:
  - *Learned*: every learned spell with its max learned level; click to install/select.
  - *Installed*: current loadout; per row show spell + level with controls to change level / uninstall.
- **Install action**: choose a learned spell, pick a level via stepper/slider bounded to
  `[max(1, spell.getMinLevel()), LEARNED_SPELLS[spellId]]` (also clamped to `spell.getMaxLevel()`), confirm.
- **Change level**: same bounds, on an already-installed spell.
- **Uninstall**: removes the entry.
- **Learn Spell button**: opens the learn page (§4.3).
- All mutations go through payloads; the server validates and is the source of truth; the screen re-renders
  from synced data.

### 4.5 Networking (NeoForge custom payloads)

- C→S `LearnSpellPayload(int slot, ResourceLocation spellId, int level)`
- C→S `InstallSpellPayload(ResourceLocation spellId, int level)`
- C→S `SetInstalledLevelPayload(ResourceLocation spellId, int level)`
- C→S `UninstallSpellPayload(ResourceLocation spellId)`
- S→C `SyncLearnedSpellsPayload(Map<ResourceLocation,Integer>)`
- S→C `SyncInstalledSpellsPayload(List<InstalledEntry>)`

Server validates every mutation (spell exists & enabled, level within learned cap and spell bounds, scroll
present for learn). Sync sent on player login/join and after every successful mutation.

### 4.6 Config

NeoForge config (`ModConfigSpec`):
- `consumeScrollOnLearn` : boolean, default `true`.
(Keybind default = unbound, configured via vanilla Controls, not config.)

## 5. Modules / boundaries

- `nomorespellbooks/data/` — `LearnedSpells`, `InstalledSpells`, `InstalledEntry`, attachment registration,
  codecs.
- `nomorespellbooks/logic/InstallRules` — **pure** functions: `canInstall`, `clampLevel`,
  `learnableFromScroll`, `mergeLearned`. No Minecraft runtime deps → unit-testable.
- `nomorespellbooks/bridge/IronsSpellsBridge` — all Iron's-API coupling (build virtual container, virtual
  spellbook stack, populate Iron's `LearnedSpellData`, resolve spell by id, read scroll spell data).
- `nomorespellbooks/mixin/SpellSelectionManagerMixin` — inject installed spells into `init`.
- `nomorespellbooks/network/` — payload records + handlers (server validation).
- `nomorespellbooks/client/ui/` — `CodexScreen`, `LearnScreen`, widgets, keybind.
- `nomorespellbooks/NoMoreSpellbooks` — mod entrypoint, registries wiring, config.

Each unit has one purpose; UI talks to the server only through payloads; Iron's coupling is confined to the
bridge + mixin.

## 6. Error handling & edge cases

- Unknown/disabled spellId on load or in a payload → skip that entry, log at debug, never crash.
- Install/level payload above learned cap or outside spell bounds → rejected server-side (no-op + resync).
- Learn payload whose scroll is no longer present/at a different level → rejected (resync, no consume).
- Learned levels only ever increase; installing never raises the learned cap.
- Empty installed list → virtual spellbook contributes nothing; real spellbooks still work.
- Multiplayer desync → client UI always reconciles to the latest S→C sync.

## 7. Testing

- **Unit (JUnit)** on `InstallRules`: clamp bounds, install eligibility, scroll-learnability filter
  (new vs higher vs equal/lower), learned-map merge (max).
- **In-game checklist** (client run): learn from inventory scrolls via UI; install at various levels;
  cap enforcement (level-7 scroll → only 1–7 selectable); cast via wheel without a spellbook; verify a
  spellbook-gated addon spell casts; coexistence with a held spellbook; persistence across death/relog;
  scroll consumption on/off via config.

## 8. Build & delivery

- Gradle + NeoForge MDK (NeoGradle/ModDevGradle), Java 21, Mixin + Parchment optional.
- `irons_spellbooks` (and Curios) as compile/runtime dependencies.
- Output jar dropped into the `iron spell_spell ui` instance `mods/` for live testing.

## 9. Open implementation details (resolved in planning, not blocking design)

- Exact cast-path hook that sets `CastSource.SPELLBOOK` and resolves the `NMS_SLOT` stack.
- Exact Iron's scroll item class + how to read its `SpellData` (via `ISpellContainer.get(stack)`).
- Whether the UI needs a real `AbstractContainerMenu` or a screen-only + payloads design.
