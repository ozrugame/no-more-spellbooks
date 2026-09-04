# Design: Selectable Codex UI Style (config)

**Date:** 2026-07-08
**Mod:** No More Spellbooks (1.20.1 Forge)

## Goal

Add a config option that lets a player choose which UI is shown when the Spell Codex is
opened:

- **0 = default** — the existing Tensura-style procedural screen (`CodexScreen`).
- **1 = Minecraft style (book)** — a new vanilla written-book-styled screen with the same
  features.

The option is a **number** so more styles can be added later, and the config file documents
what each number means.

## Non-goals

- No in-game/UI toggle button and no Forge config screen. The value is changed by editing the
  config file only.
- No change to any server-side logic, payloads, or install rules. Both UIs drive the exact same
  existing network actions.
- Default behavior is unchanged: a fresh install shows the current Tensura UI (uiStyle = 0).

## Config

The existing config is registered as `ModConfig.Type.COMMON`. UI style is a purely client-side
visual preference, so it belongs in a separate **CLIENT** config spec.

- New field in `Config`: `uiStyle` as `ForgeConfigSpec.IntValue`, range `[0, 1]`, default `0`.
- Config comment (written into the `.toml`):
  ```
  Which Spell Codex UI to show.
  0 = default (Tensura style)
  1 = Minecraft style (book)
  ```
- New `ForgeConfigSpec CLIENT_SPEC` built alongside the existing `SPEC`.
- Register it in `NoMoreSpellbooks`:
  `ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);`
- Accessor: `public static int uiStyle()`. Values outside the known range fall back to `0`
  (default) so a bad edit never breaks the UI.

## Architecture (Approach A: shared controller + two screens)

Extract the shared, screen-independent logic out of `CodexScreen` so both the existing screen
and the new book screen reuse it with no duplication.

### `CodexController` (new)

Holds no rendering. Responsible for:

- The `Tab` enum (`INSTALLED`, `LEARNED`, `LEARN`) and current tab.
- The `Row` record (moved out of `CodexScreen`).
- Building the filtered row list from `NmsClientData` for the current tab + search query
  (the current `buildInstalled` / `buildLearned` / `buildLearn` / `nameOf` / `matches` logic).
- Action methods that send the existing payloads via `NmsNetwork`:
  `install`, `uninstall`, `setLevel`, `learn`, `unlearn`, `reorder`.
- Reorder helper (the current optimistic-local-reorder logic in `applyReorder`).

Both screens own a `CodexController` instance and call it for data + actions.

### `CodexScreen` (existing, Tensura)

Refactored to delegate row-building and actions to `CodexController`. Visual behavior
unchanged. Still opened for uiStyle = 0.

### `BookCodexScreen` (new, Minecraft book style)

Background: vanilla book texture `minecraft:textures/gui/book.png`, blitted centered
(192×192 region, native size).

Layout inside the page (page content area is narrow, ~116 px):

- Three tab labels/buttons at the top of the page (Installed / Learned / Learn), selected tab
  highlighted.
- A small search box under the tabs.
- ~5–6 spell rows per page: icon + name + short detail + compact action buttons, styled in dark
  "ink on parchment" colors instead of cyan-on-navy.
- Navigation by vanilla-style page-turn arrow buttons (`PageButton`) plus a page indicator
  (e.g. "Page 1/3"), replacing the scrollbar.
- Row actions are identical to the Tensura UI (Install / Remove / +/- level / Learn / Unlearn),
  routed through `CodexController`.

Interactions:

- Search filters the row list; changing the query resets to page 1.
- Switching tab resets to page 1.
- **Drag-reorder** works within the rows visible on the current page (Installed tab, unfiltered).
  To reorder a spell onto a different page, turn to that page first. This is the accepted
  interpretation of "full feature parity" for a paginated layout.
- ESC closes; the search box consumes typing when focused (same as `CodexScreen`).

### Opening the screen

`NmsClient` currently does `mc.setScreen(new CodexScreen())`. Change to read `Config.uiStyle()`
and pick the screen:

- `0` → `new CodexScreen()`
- `1` → `new BookCodexScreen()`
- anything else → `new CodexScreen()` (safe default)

Both screens implement `NmsRefreshable` so a server sync refreshes the visible list.

## Error handling / robustness

- Unknown `uiStyle` values fall back to the default screen.
- Spell icon blits and display-name lookups keep the existing `try/catch` guards.
- Page index is clamped to `[0, lastPage]`; when the filtered list shrinks (e.g. after a Learn),
  the current page is re-clamped, mirroring how `CodexScreen` re-clamps scroll after an action.

## Testing / verification

This mod has no unit tests and the code depends on live Minecraft/Forge classes, so verification
is manual, in the running client:

1. Build the mod (`./gradlew build`) — must compile clean.
2. uiStyle = 0: open the codex, confirm the Tensura UI is unchanged and all tabs / search /
   +/- / Install / Remove / Learn / Unlearn / drag-reorder still work.
3. uiStyle = 1: open the codex, confirm the book UI appears and every feature works, including
   page-turn navigation and per-page reorder.
4. uiStyle set to an out-of-range number: confirm it falls back to the default UI without error.

## Files touched

- `Config.java` — add CLIENT spec + `uiStyle` int + accessor.
- `NoMoreSpellbooks.java` — register the CLIENT config spec.
- `client/NmsClient.java` — choose screen based on `uiStyle()`.
- `client/ui/CodexController.java` — **new**, shared data + actions.
- `client/ui/CodexScreen.java` — refactor to use the controller (no behavior change).
- `client/ui/BookCodexScreen.java` — **new**, book-styled screen.
- (possibly) `client/ui/BookPalette.java` — **new**, parchment/ink colors, if it keeps
  `BookCodexScreen` readable.
