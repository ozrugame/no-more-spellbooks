# Design: UI from Resource Packs (1.7.0)

**Date:** 2026-12-28
**Branch:** `feature/resource-pack-ui` (from `develop`; merge 1.6.1 in once it is released)
**Applies to:** both projects: `1.21.1 neoforge` first, then `1.20.1 forge+neoforge`.

## Why

A player asked to restyle the codex with a resource pack so it fits their modpack. Today a pack can
change nothing: every panel, button and text colour is a constant in the code, and the mod ships no
texture.

## Goals

- A resource pack can replace the **images** of frames, buttons, tabs, book pages and wheel slices,
  and every **colour** the UI draws with, text included.
- Every file is optional. Anything a pack leaves out looks exactly as it does today, so players
  without a pack see no change.
- **One pack works on both 1.20.1 and 1.21.1.**
- Changes show after a resource reload (F3+T), without a restart.
- An example pack to start from.

## Non-goals

- Moving or resizing anything. Layout, icon size and window size stay in code.
- The old list-style codex from before 1.5.0. Requested by the same player; a separate feature.
- Images for the scrollbar, lock mark, progress bar and hover shade. Those take colours only.
- Tooltips. Minecraft draws them.
- New config options, network messages or saved data. None are needed.

## Approaches

| | Pack can change | Trade-off |
|---|---|---|
| **A. Optional images + colour file (chosen 2026-12-28)** | shapes and colours | more work than B |
| B. Colour file only | colours | no wood or stone frames |
| C. Draw everything from shipped images | same as A | every image must be redrawn, and today's look could shift |

## What a pack contains

All paths are under `assets/nomorespellbooks/`.

### Images: `textures/gui/`

| Folder | Files | Used for |
|---|---|---|
| `panel/` | `window` (320×200), `title_bar` (318×15), `inset` | Tensura-style codex; `inset` is the search box, spell list and name box |
| `panel/` | `popup` | popups; falls back to `window`. Added with the first pack: a window with corner carvings cannot stretch to every popup size |
| `panel/` | `button`, `button_hover`, `button_selected`, `button_disabled` | buttons and tabs |
| `book/` | `cover`, `page` | book codex (340×208, page inset 6) |
| `book/` | `popup`, `inset` | popups and the name box in book style |
| `book/` | `button`, `button_hover`, `button_disabled` | buttons |
| `book/` | `tab`, `tab_hover`, `tab_selected` | tabs |
| `book/` | `arrow_left`, `arrow_right`, each also `_hover` | page arrows, 12×12 |
| `wheel/` | `slice`, `slice_hover` | quick swap wheel |

- Files are `.png`.
- **Missing state:** `button_hover` falls back to `button`, then to today's drawing. The same goes for
  every `_hover`, `_selected` and `_disabled` file. A pack with only `button.png` still shows states
  through the text colour.
- **Scaling** uses Minecraft's own `<name>.png.mcmeta` format, so pack authors already know it:

  ```json
  { "gui": { "scaling": { "type": "nine_slice", "width": 32, "height": 32, "border": 4 } } }
  ```

  `stretch` (the default), `tile` and `nine_slice` work. `border` is one number or
  `left`/`top`/`right`/`bottom`. As in Minecraft 1.21.1, nine-slice edges and centre repeat. An image
  larger than `width`×`height` gives a high-resolution texture.

### Colours: `ui_colors.json`

```json
{
  "panel": { "text": "#FFFFFF", "text_second": "#AFC7D6", "border": "#35D0E8" },
  "book":  { "text": "#3B2712" },
  "wheel": { "text": "#FFFFFF" }
}
```

- Values are `#RRGGBB`, or `#AARRGGBB` for transparency.
- With several packs, the top pack wins **per colour**, not per file.
- The example pack lists every key with today's value.

## Mistakes in a pack

A wrong colour, an unknown key or a broken `.mcmeta` writes one line to the log naming the pack file
and the key. That one item falls back (colour to its default, image to `stretch`); the rest of the
pack still loads. Nothing in a pack may crash the game or stop the reload.

## How it is built

- **`logic/NineSlice`** (pure): given a target size, texture size and borders, returns the rectangles
  to draw. Borders shrink when the target is smaller than they are.
- **`logic/UiColors`** (pure): parses `#RRGGBB` / `#AARRGGBB`.
- **`client/ui/UiTheme`**: client reload listener. Reads the colour files and finds which images
  exist. `draw(g, name, x, y, w, h)` returns `false` when no pack supplies the image, and the caller
  then runs today's drawing code unchanged.
- `Palette` and `BookPalette` keep their field names and types but become non-final, set on reload.
  `GridStyle` and the literals in `PresetWheel`, `PresetsScreen` and `SpellGrid` read from them.
- Images are drawn with the plain `GuiGraphics.blit(texture, …)` that both versions have. The 1.21.1
  sprite atlas does not exist in 1.20.1, so it is not used.
- **Do not touch** `BookCodexScreen.controlsFor(Row,int,int,int)` or the `CodexController.Tab` enum in
  1.20.1: another mod depends on them.

Known limit: a codex left open while a server pushes a new pack keeps some old text colours until it
is reopened.

## Packs

`resource-packs/carved-stone/` is the first real pack: original pixel art in the mood of PlayerEx's
carved stone, drawn by `build.py`. It contains no PlayerEx file.

Still to do: `example-resource-pack/` at the repo root, zipped for the release page: images and colours that match
the default look, plus a short README with the tables above. It declares pack format 15 with
`supported_formats` 15–34, so both versions accept it.

## Checks

- Unit tests: colour parsing (valid, short, bad characters) and nine-slice rectangles (normal, target
  smaller than the borders, `tile`).
- In game, **both versions and both `uiStyle` values**:
  - no pack: screenshots match 1.6.1;
  - a test pack with obvious images and colours: every item in the table changes;
  - only `button.png` supplied: every button state is still readable;
  - a pack with a bad colour and a broken `.mcmeta`: it loads, logs, and falls back;
  - F3+T after editing a file shows the change.
