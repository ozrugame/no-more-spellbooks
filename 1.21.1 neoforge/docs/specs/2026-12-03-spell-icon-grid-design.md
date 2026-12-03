# Design: Spell Icon Grid Codex (1.5.0)

**Date:** 2026-12-03
**Branch:** `feature/spell-icon-grid` (from `develop`)
**Applies to:** both projects — `1.21.1 neoforge` first, then ported to `1.20.1 forge+neoforge`.

## Why

Arranging spells is the main reason players open the codex, and a list of rows with a small `≡`
grip makes that slow. The order of the Installed tab is the order of the spell wheel, so players
want to see their whole loadout at a glance and rearrange it by dragging icons, the way an
inventory works. Every tab moves to the same icon layout so the codex feels like one tool.

## Goals

- All four tabs (Installed, Learned, Learn, Teach) show spells as **icons, 10 per row**, wrapping
  to new rows; rows past the visible area scroll (panel style) or turn pages (book style).
- **No grid lines and no slot boxes.** Icons sit directly on the panel background.
- **Hover** an icon: tooltip with the spell name and level only.
- **Click** an icon: a **detail popup** for that spell, with the actions for that tab.
- **Drag** (press, hold, move) an icon to act:

| Drag from | Drop on | Effect |
|---|---|---|
| Installed | another place in the Installed grid | reorder (insert at that position) |
| Installed | the **Learned** tab button, or anywhere outside the codex panel | uninstall |
| Learned | the **Installed** tab button | install, appended at the end, at the level set for it |
| Learn | the **Learned** tab button | learn that scroll |
| Teach | — | no drag on this tab |

## Non-goals

- No change to the existing rules beyond the two below (teaching lock, remembered level): loadout
  cap, one task at a time, timed research, locked spells, teaching rules and messages behave as
  today. The server stays the authority.
- Spell slot cost is a separate design (`2026-12-03-spell-slot-cost-design.md`) shipping in the
  same 1.5.0 release; this document only leaves room for it (the count line below).
- No spring-loaded tabs (hovering a tab mid-drag does not switch to it). A dropped spell is appended;
  the player reorders afterwards.
- No dragging between Installed and a chosen position on another tab.

## Anti-goals

- A drag that lands somewhere ambiguous must not do something destructive the player did not mean.
  Only the drops in the table above act; any other release does nothing (except Installed dragged
  out of the panel, which the player asked for as "drag it out to unequip").
- A click must never turn into a drag because the hand shook: a press becomes a drag only after the
  pointer moves more than **3 GUI pixels**.

## Layout

```
[Installed 3/10] [Learned] [Learn] [Teach]
Search...
 ▣  ▣  ▣  ▣  ▣  ▣  ▣  ▣  ▣  ▣
 ▣  ▣  ▣
```

- Icon 16×16 drawn from `AbstractSpell.getSpellIconResource()` (already used by both screens), on a
  **24-pixel cell pitch** (10 × 24 = 240 px wide, centred in the list area). Panel codex is 320 wide,
  book is 340 — both fit.
- Panel style: the list area scrolls by whole rows with the mouse wheel and a scrollbar, like today.
- Book style: pages hold as many full rows as fit on a page; the existing page arrows and
  `Page x/y` footer stay.
- The search box stays and filters the icons on every tab. Reordering is disabled while a search
  is active (as today), because the player would not see the full order.
- **Loadout count.** On the Installed tab only, and only when `nmsMaxInstalledSpells` limits the
  loadout, a line above the icons reads `Installed 3 / 10`. It moves off the panel title bar and
  the book footer. (Once slot cost lands, this line shows slots used / slot budget.)

### Icon decorations (builder's call on exact pixels)

- **Level badge**, bottom-right corner, small text: on Installed (installed level) and Learn (scroll
  level). Not on Learned or Teach.
- **Locked** (Learn tab, spell needs research the player has not done): icon drawn greyed with a
  small lock mark.
- **Running task** (timed learn / install / teach session for that spell): a darkening overlay that
  shrinks as the task progresses, the same progress the rows show today.
- **Hover:** a subtle highlight behind the icon. **Drag:** the dragged icon follows the cursor, its
  home position is drawn faded, and an insertion marker (a short vertical bar between icons) shows
  where a reorder will land. Tab buttons that are valid drop targets for the current drag are
  highlighted; invalid ones are not.

## Detail popup

One screen class, `SpellDetailScreen`, for all four tabs, themed through `PopupTheme` so it follows
`uiStyle` like the teaching popups. It opens over the codex and returns to it on Back / Escape.

```
┌───────────────────────────────┐
│ [icon] Fireball               │
│ <Iron's spell tooltip lines>  │
│ Level   [-]  3 / 5  [+]       │
│ <tab-specific buttons>  [Back]│
└───────────────────────────────┘
```

The info block is `IronsSpellsBridge.spellTooltip(spell, level, player)` at the level shown, so the
stats update as `-`/`+` change the level. The popup width follows its content (`PopupLayout.fitWidth`).

| Tab | Level control | Buttons |
|---|---|---|
| Installed | `-`/`+` sends `SetLevel` immediately (range: spell min .. effective cap) | Remove, Back |
| Learned | `-`/`+` sets the spell's **chosen level** (saved on the server, see below; default: effective cap) | Install (at that level), Unlearn, Back |
| Learn | none; shows the scroll level and learn time; locked spells show the lock message | Learn (disabled when locked or busy), Back |
| Teach | `-`/`+` sets the teach level (existing `teachLevel`) | Teach → opens `TeachTargetScreen` (parent = the codex), Back |

When the spell's task is running, the popup shows its progress and a **Cancel** button instead of
the action button. This also covers the learner's side of a teaching session, whose spell has an
icon on the Teach tab even if they do not know it yet (existing `appendSessionRow`).

The popup refreshes on the same sync events the codex uses (`NmsRefreshable`). If its spell is no
longer on that tab (uninstalled, unlearned, scroll gone), it closes back to the codex.

## Drop handling

- Dropping on a valid tab sends the action and stays on the current tab.
- The client pre-checks what it can see and, when a drop would be refused, does nothing and shows
  a one-line reason in the codex footer for a few seconds instead of sending it: loadout full
  (Installed cap), another task already running, spell locked. The server still validates
  everything and keeps its own messages.
- Installing by drag uses the spell's chosen level (below), or the effective cap if none is saved. Learning by drag uses the scroll's level and slot.
- Uninstall by dropping outside the panel: "outside" means the release point is outside the codex
  panel rectangle (not the list area).
- While dragging near the top or bottom edge of the list, the panel view auto-scrolls (as today);
  in book style, holding over the page-arrow area turns the page.

## Server and save changes

### Teaching locks the codex

New game rule **`nmsSpellTeachLocksCodex`** (default `true`). While a player is in a teaching
session (teacher or learner, `TEACH`/`STUDY` task), every codex action is refused except viewing
and **Cancel**: learn, install, uninstall, reorder, level changes, unlearn, and starting another
teaching offer. The server enforces it in each handler and answers with one message
(`"You are teaching/studying — finish or cancel first."`, wording builder's call); the client greys
the actions and refuses drops with the footer line. With the rule `false`, behaviour is today's:
only starting a second task is refused. Other timed tasks (learn, install) keep today's rule
(only starting another task is refused). Synced to clients in `SyncSettings` like the other rules.

### Chosen level, saved per spell

A new player attachment **`chosen_levels`** (map spell id → level), saved, copied on death, and
synced to the owning client. One value per spell, used everywhere a level is picked:

- set by `-`/`+` in the Learned detail popup (new payload `SetChosenLevel(spellId, level)`);
- set by `-`/`+` on an installed spell (the existing `SetLevel` also writes it);
- read by Install (button and drag): the server installs at the chosen level clamped to the
  spell's range and the player's cap, or the effective cap when none is saved;
- kept when the spell is uninstalled, so reinstalling restores it; removed when the spell is
  unlearned.

Spells learned before 1.5.0 have no entry and behave as today (install at the effective cap).

The payload registrar version goes up (1.21.1 `"2"` → `"3"`, and the 1.20.1 protocol version
likewise), so a 1.4.x client and a 1.5.0 server refuse each other at login.

## Code shape

- **`logic/IconGrid`** (new, pure Java, no Minecraft types): grid maths shared by both styles and
  unit-tested — cell position for index, index under a point, row count, max scroll, page
  count/range for a given rows-per-page, insertion gap for a reorder drop, and the 3-pixel
  click-vs-drag threshold.
- **`logic/DropRules`** (new, pure Java): given the source tab and the drop target (a tab, the grid,
  or outside), which action applies, if any — the table above, unit-tested. It uses its own small
  enum so tests do not load Minecraft classes.
- **Shared grid widget/helper** in `client/ui` that draws icons and handles hover, click, drag and
  drop for a list of `Row`s; each screen passes its palette, list rectangle and scroll/page mode.
  `CodexScreen` and `BookCodexScreen` keep their frames, tabs, search and footers and replace their
  row drawing and row input with this helper.
- **`SpellDetailScreen`** (new) as above.
- **`CodexController`**: rows stay as they are (the `Row` record already carries level, cap, slot,
  locked, ticks). Add the per-spell install level (like `teachLevels`), a drop entry point that
  applies a `DropRules` result, and an index-based reorder that the grid's insertion gap feeds
  (`applyReorder` already takes from/gap).
- The per-row buttons, the `≡` grip and the row tooltip code are removed.

## Versions and release

- Build and test on `1.21.1 neoforge`, then port to `1.20.1 forge+neoforge` (same file set; only
  the 1.21 drawing API differences, as in the teaching port).
- Both projects go to **1.5.0**, with a `## 1.5.0` CHANGELOG entry describing the new codex.

## Testing

Automated: `IconGridTest`, `DropRulesTest`, a pure test for the chosen-level rules (clamp,
default, kept on uninstall, dropped on unlearn), plus the existing suites, and `./gradlew build` in both
projects.

In game, both versions, both UI styles:
- grid wraps at 10, scrolls / pages; hover shows name and level; click opens the right popup;
- reorder by drag, including auto-scroll, and the wheel order matches afterwards;
- install by drag to the Installed tab (instant and timed), with a full loadout refusing;
- uninstall by drag to the Learned tab and by dropping outside the panel;
- learn by drag to the Learned tab, locked scroll refusing;
- detail popups: level changes on Installed, install level on Learned, teach flow, Cancel on a
  running task, popup closing when its spell disappears;
- a small hand-wobble click opens the popup and never drags;
- teaching lock on and off, from both teacher and learner; chosen level survives relog and
  uninstall/reinstall; a 1.4.x client is refused at login.

## Calls settled in review (author's calls, not discussed with the user)

- **Busy rule.** Outside teaching, any drop or popup action that would start learning or
  installing is refused while any task is running, even when timing is off — matching today's
  greyed-out buttons. Teaching sessions follow `nmsSpellTeachLocksCodex` (above).
- **Panel footer.** The panel list area is 134 px; 5 rows × 24 = 120 px, leaving a 14 px line at
  the bottom for refusal messages. The book keeps its existing footer.
- **Refresh during a drag.** The drag tracks the spell **id**, not the row index, so a sync that
  rebuilds the rows mid-drag cannot make a reorder or uninstall hit a different spell. If the
  dragged spell vanishes from the rows, the drag is cancelled.
- **Refresh behind the popup.** `NmsClient` refreshes only the open screen; `SpellDetailScreen`
  passes the refresh on to the codex beneath it before refreshing itself.

## Left to the builder

Exact pixel sizes of badges, highlights, overlay shading and the insertion marker; footer message
wording; how the grid helper is split into classes, as long as the drag logic exists once per
project.
