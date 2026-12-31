#!/usr/bin/env python3
"""Draw the codex resource pack and its 3× mock-up using the standard library."""

import json
import random
import struct
import zlib
from pathlib import Path


ROOT = Path(__file__).resolve().parent
PACK = ROOT / "pack"
ASSETS = PACK / "assets/nomorespellbooks"
GUI = ASSETS / "textures/gui"

OUTLINE = "#2B2A2A"
DARK = "#474544"
MID = "#6B6663"
LIGHT = "#A3A294"
PALE = "#D9D5C4"
GLINT = "#F4EFE3"
COAL = "#2F2D2D"
WELL = "#353232"
COAL_LIGHT = "#3B3838"
FACE = "#57524F"
GOLD = "#C9A24B"
GOLD_LIGHT = "#EBCF86"
GOLD_DARK = "#7A5A22"
IVY = "#4F6B3A"
IVY_LIGHT = "#7D9A55"
TABLET = "#CFC8B4"
TABLET_LIGHT = "#D2CBB8"
TABLET_SHADE = "#CAC3AF"
TABLET_WELL = "#C2BAA5"
TABLET_DARK = "#BBB39E"
CLEAR = "#00000000"
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


def rgba(color):
    channels = bytes.fromhex(color[1:])
    return channels + b"\xff" if len(channels) == 3 else channels


class Raster:
    def __init__(self, width, height, color=CLEAR):
        self.width = width
        self.height = height
        self.pixels = bytearray(rgba(color) * (width * height))

    def pixel(self, x, y):
        offset = (y * self.width + x) * 4
        return bytes(self.pixels[offset:offset + 4])

    def dot(self, x, y, color):
        if 0 <= x < self.width and 0 <= y < self.height:
            offset = (y * self.width + x) * 4
            self.pixels[offset:offset + 4] = rgba(color)

    def rect(self, x0, y0, x1, y1, color):
        x0, x1 = max(0, x0), min(x1, self.width)
        if x0 >= x1:
            return
        row = rgba(color) * (x1 - x0)
        for y in range(max(0, y0), min(y1, self.height)):
            offset = (y * self.width + x0) * 4
            self.pixels[offset:offset + len(row)] = row

    def line(self, x0, y0, x1, y1, color):
        dx, dy = abs(x1 - x0), -abs(y1 - y0)
        step_x = 1 if x0 < x1 else -1
        step_y = 1 if y0 < y1 else -1
        error = dx + dy
        while True:
            self.dot(x0, y0, color)
            if (x0, y0) == (x1, y1):
                break
            double_error = 2 * error
            if double_error >= dy:
                error += dy
                x0 += step_x
            if double_error <= dx:
                error += dx
                y0 += step_y

    def stamp(self, x, y, rows, colors):
        for dy, row in enumerate(rows):
            for dx, mark in enumerate(row):
                if mark != ".":
                    self.dot(x + dx, y + dy, colors[mark])

    def paste(self, source, x, y):
        for sy in range(source.height):
            for sx in range(source.width):
                pixel = source.pixel(sx, sy)
                if pixel[3] != 0:
                    offset = ((y + sy) * self.width + x + sx) * 4
                    self.pixels[offset:offset + 4] = pixel

    def scale(self, factor):
        scaled = Raster(self.width * factor, self.height * factor)
        stride = self.width * 4
        for y in range(self.height):
            start = y * stride
            row = b"".join(
                self.pixels[offset:offset + 4] * factor
                for offset in range(start, start + stride, 4)
            )
            target = y * factor * len(row)
            scaled.pixels[target:target + factor * len(row)] = row * factor
        return scaled


def bevel(image, x, y, width, height, upper, lower):
    """Draw the top-left and bottom-right lips of a one-pixel bevel."""
    image.rect(x, y, x + width, y + 1, upper)
    image.rect(x, y + 1, x + 1, y + height - 1, upper)
    image.rect(x + width - 1, y + 1, x + width, y + height, lower)
    image.rect(x, y + height - 1, x + width, y + height, lower)


def clip_corners(image, size):
    for dy in range(size):
        for dx in range(size - dy):
            for x in (dx, image.width - 1 - dx):
                for y in (dy, image.height - 1 - dy):
                    image.dot(x, y, CLEAR)


def stone_frame(image, thickness=5):
    w, h = image.width, image.height
    image.rect(0, 0, w, h, OUTLINE)
    bevel(image, 1, 1, w - 2, h - 2, PALE, MID)
    bevel(image, 2, 2, w - 4, h - 4, LIGHT, LIGHT)
    if thickness == 6:
        bevel(image, 3, 3, w - 6, h - 6, LIGHT, MID)
        bevel(image, 4, 4, w - 8, h - 8, MID, MID)
    elif thickness == 5:
        bevel(image, 3, 3, w - 6, h - 6, MID, MID)
    inner = thickness - 1
    bevel(image, inner, inner, w - 2 * inner, h - 2 * inner, DARK, DARK)


ROSETTE = (
    "....s....",
    "...shm...",
    "...hpm...",
    ".mdhshdm.",
    "shphcphms",
    ".mmspsmm.",
    "...hpm...",
    "...mhd...",
    "....m....",
)
ROSETTE_COLORS = {
    "s": DARK, "d": MID, "m": MID, "h": LIGHT, "p": PALE, "c": OUTLINE,
}
SMALL_ROSETTE = (
    "..s..",
    ".hp..",
    "spcps",
    "..pm.",
    "..m..",
)


def corner_block(image, x, y, size, small=False):
    image.rect(x, y, x + size, y + size, OUTLINE)
    image.rect(x + 1, y + 1, x + size - 1, y + size - 1, LIGHT)
    bevel(image, x + 1, y + 1, size - 2, size - 2, PALE, MID)
    glyph = SMALL_ROSETTE if small else ROSETTE
    offset = (size - len(glyph)) // 2
    image.stamp(x + offset, y + offset, glyph, ROSETTE_COLORS)


def panel_window():
    image = Raster(320, 200)
    stone_frame(image)
    image.rect(5, 5, 315, 195, COAL)
    image.rect(5, 15, 315, 20, LIGHT)
    image.rect(5, 16, 315, 17, PALE)
    image.rect(5, 19, 315, 20, MID)
    image.rect(5, 20, 315, 21, DARK)
    for y in (39, 57, 194):
        image.rect(6, y, 314, y + 1, OUTLINE)
        if y < 194:
            image.rect(8, y + 1, 312, y + 2, COAL_LIGHT)
    # A few stepped joints cut through the face of the larger stone blocks.
    for x in (72, 246):
        image.line(x, 16, x + 1, 19, MID)
        image.dot(x + 1, 18, DARK)
    for x in (120, 243):
        image.line(x, 195, x + 1, 198, DARK)
    image.line(1, 83, 3, 84, MID)
    image.dot(3, 84, DARK)
    image.line(316, 139, 318, 138, DARK)
    for x in (0, 310):
        corner_block(image, x, 190, 10)
    image.rect(6, 190, 314, 194, COAL)
    image.rect(6, 194, 314, 195, OUTLINE)
    clip_corners(image, 1)
    return image


PANEL_VINE = (
    "......g............",
    ".....lgg.....g.....",
    "....llgg....lgg....",
    ".....ggv...llgg....",
    ".......v...ggv.....",
    "........v..v.......",
    "...lg....vv........",
    "..llggvvv..v.......",
    "...ggg......vgg....",
    "............llgg...",
    ".............gg....",
)
BOOK_VINE = (
    "..v..",
    "..vv.",
    "..lgg",
    ".llgg",
    "gggv.",
    "gv...",
    ".vv..",
    "..vg.",
    "..lgg",
    ".llgg",
    ".ggv.",
    "..v..",
    "..vv.",
    ".lgv.",
    "llgg.",
    ".ggv.",
    "..v..",
    "..vv.",
    "..vg.",
    ".llgg",
    ".ggv.",
    "..v..",
)
VINE_COLORS = {"l": IVY_LIGHT, "g": IVY, "v": DARK}

SHIELD = (
    "..hhhhhhhhh..",
    ".hllllllllms.",
    "hlssssssssmms",
    "hlsmmmgmmsmms",
    "hlsmmGggmsmms",
    "hlsmmgggmsmms",
    ".hlsmmgmssms.",
    "..hlsssssms..",
    "...hllllms...",
    "....hlmms....",
    ".....hms.....",
)
SHIELD_COLORS = {
    "s": DARK, "h": PALE, "l": LIGHT, "m": MID, "g": GOLD, "G": GOLD_LIGHT,
}


def panel_title():
    image = Raster(318, 15, LIGHT)
    image.rect(0, 0, 318, 1, PALE)
    image.rect(0, 13, 318, 14, MID)
    image.rect(0, 14, 318, 15, DARK)
    for x in (0, 305):
        corner_block(image, x, 0, 13)

    # A stepped opening and dark upper lip set the plaque back into the lintel.
    image.rect(89, 1, 230, 14, MID)
    image.rect(88, 2, 231, 13, OUTLINE)
    image.rect(87, 3, 232, 12, DARK)
    image.rect(88, 3, 230, 12, WELL)
    image.rect(90, 2, 229, 13, WELL)
    image.rect(90, 13, 229, 14, PALE)
    image.dot(89, 12, LIGHT)
    image.dot(229, 12, PALE)
    image.rect(230, 4, 231, 12, LIGHT)

    for reflected in (False, True):
        def sx(x):
            return 317 - x if reflected else x

        image.stamp(min(sx(46), sx(58)), 2, SHIELD, SHIELD_COLORS)
        for x, y in ((35, 6), (72, 5), (77, 9)):
            image.line(sx(x), y + 1, sx(x + 2), y - 1, MID)
            image.dot(sx(x + 1), y + 1, PALE)
            image.dot(sx(x + 2), y - 1, DARK)
    image.stamp(12, 2, PANEL_VINE, VINE_COLORS)
    image.dot(0, 0, CLEAR)
    image.dot(317, 0, CLEAR)
    return image


def book_cover():
    image = Raster(340, 208, DARK)
    stone_frame(image, thickness=6)
    for x in (111, 255):
        image.line(x, 1, x + 1, 4, MID)
        image.dot(x + 1, 3, DARK)
    image.line(193, 203, 194, 206, DARK)
    image.line(1, 129, 4, 130, MID)
    image.dot(4, 130, DARK)
    image.line(335, 84, 338, 83, DARK)
    for x in (0, 330):
        for y in (0, 198):
            corner_block(image, x, y, 10)
    image.stamp(334, 13, BOOK_VINE, VINE_COLORS)
    clip_corners(image, 1)
    return image


def book_page():
    image = Raster(328, 196, TABLET)
    w, h = image.width, image.height
    bevel(image, 0, 0, w, h, TABLET_DARK, MID)
    bevel(image, 1, 1, w - 2, h - 2, PALE, TABLET_WELL)
    bevel(image, 2, 2, w - 4, h - 4, TABLET_LIGHT, TABLET_SHADE)
    image.rect(3, 3, w - 3, 4, TABLET_LIGHT)
    image.rect(3, h - 4, w - 3, h - 3, TABLET_SHADE)
    rng = random.Random(7109)
    # Occasional shallow pits and broken, near-tone veins in the limestone.
    for _ in range(640):
        x, y = rng.randrange(4, w - 5), rng.randrange(4, h - 5)
        image.dot(x, y, TABLET_SHADE)
        if rng.randrange(4) == 0:
            image.dot(x + 1, y, TABLET_SHADE)
        if rng.randrange(3) == 0:
            image.dot(x, y + 1, TABLET_LIGHT)
    for _ in range(34):
        x, y = rng.randrange(5, w - 19), rng.randrange(5, h - 9)
        length = rng.randrange(4, 14)
        image.line(x, y, x + length, y + 2, TABLET_LIGHT)
        image.line(x + 2, y + 1, x + length - 1, y + 3, TABLET_SHADE)
    for x, y in ((17, 36), (61, 73), (37, 155), (194, 147), (252, 39),
                 (281, 127), (297, 161), (307, 48)):
        image.line(x, y, x + 6, y + 1, TABLET_LIGHT)
        image.line(x + 4, y + 2, x + 13, y + 4, TABLET_LIGHT)
        image.line(x + 6, y + 3, x + 10, y + 4, TABLET_SHADE)
    for x in (13, 17, 45, 71, 129, 207, 241, 284, 303, 310):
        image.line(x, 2, x + 2, 0, TABLET_WELL)
        image.line(w - x - 3, h - 2, w - x - 1, h - 4, TABLET_DARK)
    for y in (16, 44, 91, 137, 171, 180):
        image.line(0, y + 2, 2, y, TABLET_DARK)
        image.line(w - 3, h - y, w - 1, h - y - 2, TABLET_DARK)
    return image


def popup(paper):
    image = Raster(48, 48)
    rim = 4 if paper else 5
    stone_frame(image, thickness=rim)
    for x in (0, 41):
        for y in (0, 41):
            corner_block(image, x, y, 7, small=True)
    image.rect(rim, rim, 48 - rim, 48 - rim, TABLET if paper else COAL)
    clip_corners(image, 1)
    return image


def inset(paper):
    if paper:
        image = Raster(24, 24, TABLET_WELL)
        bevel(image, 0, 0, 24, 24, TABLET_DARK, PALE)
        bevel(image, 1, 1, 22, 22, LIGHT, TABLET_LIGHT)
        bevel(image, 2, 2, 20, 20, TABLET_DARK, TABLET_SHADE)
    else:
        image = Raster(24, 24, WELL)
        bevel(image, 0, 0, 24, 24, DARK, MID)
        bevel(image, 1, 1, 22, 22, OUTLINE, DARK)
        bevel(image, 2, 2, 20, 20, COAL, COAL_LIGHT)
    return image


def control(height, colors):
    outer, lip, underside, fill, ledge, shadow = colors
    image = Raster(24, height, outer)
    image.rect(1, 1, 23, height - 1, fill)
    bevel(image, 1, 1, 22, height - 2, lip, underside)
    bevel(image, 2, 2, 20, height - 4, ledge, shadow)
    image.dot(2, 2, lip)
    image.dot(21, height - 3, underside)
    clip_corners(image, 1)
    return image


DARK_CONTROL = (OUTLINE, MID, DARK, FACE, DARK, DARK)
DARK_HOVER = (OUTLINE, LIGHT, MID, FACE, MID, DARK)
DARK_SELECTED = (OUTLINE, GOLD_LIGHT, GOLD_DARK, COAL_LIGHT, GOLD, DARK)
DARK_DISABLED = (COAL, FACE, COAL_LIGHT, DARK, DARK, DARK)
PAPER_CONTROL = (DARK, PALE, MID, TABLET_SHADE, TABLET_LIGHT, TABLET_WELL)
PAPER_HOVER = (DARK, GLINT, MID, TABLET_LIGHT, PALE, TABLET_WELL)
PAPER_DISABLED = (MID, LIGHT, MID, TABLET_DARK, TABLET_WELL, LIGHT)
PAPER_SELECTED = (GOLD_DARK, GOLD_LIGHT, GOLD_DARK, TABLET_WELL, PALE, GOLD)
WHEEL_CONTROL = (OUTLINE, MID, DARK, COAL_LIGHT, DARK, COAL)
WHEEL_HOVER = (OUTLINE, GOLD_LIGHT, GOLD_DARK, COAL_LIGHT, GOLD, DARK)


def arrow(left, hover):
    image = Raster(12, 12)
    colors = {"d": GOLD_DARK if hover else OUTLINE,
              "f": GOLD if hover else DARK,
              "h": GOLD_LIGHT if hover else MID}
    rows = (
        "....d...",
        "...dhd..",
        "..dhfddd",
        ".dhffffd",
        "dhfffffd",
        ".dfffffd",
        "..dffddd",
        "...dfd..",
        "....d...",
    )
    if left:
        image.stamp(2, 1, rows, colors)
    else:
        image.stamp(2, 1, tuple(row[::-1] for row in rows), colors)
    return image


def pack_icon():
    image = Raster(64, 64)
    stone_frame(image)
    image.rect(5, 5, 59, 59, MID)
    bevel(image, 5, 5, 54, 54, FACE, LIGHT)
    bevel(image, 6, 6, 52, 52, DARK, MID)
    image.rect(7, 7, 57, 57, DARK)
    bevel(image, 7, 7, 50, 50, OUTLINE, MID)
    for x in (0, 54):
        for y in (0, 54):
            corner_block(image, x, y, 10)
    clip_corners(image, 1)
    for x, y in ((11, 16), (15, 15), (21, 13), (45, 16), (47, 17),
                 (11, 50), (17, 54), (44, 53), (47, 53), (52, 49)):
        image.line(x, y + 1, x + 2, y - 1, COAL_LIGHT)
        image.dot(x + 1, y + 1, MID)

    # Open stone codex. The stepped lower edges suggest stacked tablet leaves.
    image.rect(11, 25, 53, 46, OUTLINE)
    image.rect(13, 23, 51, 45, OUTLINE)
    image.rect(13, 42, 30, 45, MID)
    image.rect(34, 42, 51, 45, MID)
    image.rect(17, 46, 29, 47, OUTLINE)
    image.rect(35, 46, 47, 47, OUTLINE)
    image.rect(29, 44, 35, 49, OUTLINE)
    image.rect(30, 44, 34, 48, GOLD_DARK)
    for x in range(14, 50):
        depth = max(0, (8 - min(abs(x - 31), abs(x - 32))) // 3)
        top = 22 + depth
        bottom = 42 + depth
        face = TABLET if x < 32 else TABLET_WELL
        rim = PALE if x < 32 else TABLET_LIGHT
        image.rect(x, top - 1, x + 1, bottom + 1, OUTLINE)
        image.rect(x, top, x + 1, bottom, face)
        image.dot(x, top, rim)
        image.dot(x, bottom - 1, LIGHT)
    image.rect(14, 24, 15, 41, PALE)
    image.rect(49, 24, 50, 41, MID)
    image.rect(31, 25, 32, 44, TABLET_DARK)
    image.rect(32, 25, 33, 45, GOLD_DARK)
    image.rect(33, 26, 34, 43, PALE)
    image.stamp(18, 26, (
        "...d...",
        "..dgd..",
        ".dgpgd.",
        "dgplpgd",
        ".dgpgd.",
        "..dgd..",
        "...d...",
    ), {"d": GOLD_DARK, "g": GOLD, "p": GOLD_LIGHT, "l": GLINT})
    image.rect(20, 36, 27, 37, LIGHT)
    image.rect(18, 38, 25, 39, TABLET_DARK)
    image.rect(36, 29, 46, 30, MID)
    image.rect(36, 30, 46, 31, PALE)
    image.rect(37, 33, 45, 34, LIGHT)
    image.rect(36, 37, 46, 38, MID)
    image.rect(36, 38, 46, 39, PALE)

    image.stamp(23, 11, (
        "........h........",
        ".......hgh.......",
        "hgh....gsg....hgh",
        "....vv..s..vv....",
    ), {"h": GOLD_LIGHT, "g": GOLD, "s": GOLD_DARK, "v": MID})
    return image


# Dimensions are also checked against the written PNGs, independently of the painters.
SPECS = {
    "panel/window": (320, 200, 0),
    "panel/popup": (48, 48, 8),
    "panel/title_bar": (318, 15, 0),
    "panel/inset": (24, 24, 3),
    "panel/button": (24, 16, 4),
    "panel/button_hover": (24, 16, 4),
    "panel/button_selected": (24, 16, 4),
    "panel/button_disabled": (24, 16, 4),
    "book/cover": (340, 208, 0),
    "book/page": (328, 196, 0),
    "book/popup": (48, 48, 8),
    "book/inset": (24, 24, 3),
    "book/button": (24, 16, 4),
    "book/button_hover": (24, 16, 4),
    "book/button_disabled": (24, 16, 4),
    "book/tab": (24, 12, 4),
    "book/tab_hover": (24, 12, 4),
    "book/tab_selected": (24, 12, 4),
    "book/arrow_left": (12, 12, 0),
    "book/arrow_right": (12, 12, 0),
    "book/arrow_left_hover": (12, 12, 0),
    "book/arrow_right_hover": (12, 12, 0),
    "wheel/slice": (24, 14, 4),
    "wheel/slice_hover": (24, 14, 4),
}

UI_COLORS = {
    "panel": {
        "text": GLINT,
        "text_second": PALE,
        "text_disabled": LIGHT,
        "accent": GOLD_LIGHT,
        "border": LIGHT,
        "border_dim": MID,
        "inset": WELL,
        "row_hover": "#246B6663",
        "warning": "#F2BC9C",
        "progress": GOLD,
        "progress_back": COAL_LIGHT,
    },
    "book": {
        "text": OUTLINE,
        "text_second": COAL_LIGHT,
        "text_disabled": MID,
        "divider": LIGHT,
        "row_hover": "#227A5A22",
        "warning": "#613429",
    },
    "wheel": {"text": GLINT, "text_active": GOLD_LIGHT},
}


def paint_sprites():
    return {
        "panel/window": panel_window(),
        "panel/popup": popup(paper=False),
        "panel/title_bar": panel_title(),
        "panel/inset": inset(paper=False),
        "panel/button": control(16, DARK_CONTROL),
        "panel/button_hover": control(16, DARK_HOVER),
        "panel/button_selected": control(16, DARK_SELECTED),
        "panel/button_disabled": control(16, DARK_DISABLED),
        "book/cover": book_cover(),
        "book/page": book_page(),
        "book/popup": popup(paper=True),
        "book/inset": inset(paper=True),
        "book/button": control(16, PAPER_CONTROL),
        "book/button_hover": control(16, PAPER_HOVER),
        "book/button_disabled": control(16, PAPER_DISABLED),
        "book/tab": control(12, PAPER_CONTROL),
        "book/tab_hover": control(12, PAPER_HOVER),
        "book/tab_selected": control(12, PAPER_SELECTED),
        "book/arrow_left": arrow(left=True, hover=False),
        "book/arrow_right": arrow(left=False, hover=False),
        "book/arrow_left_hover": arrow(left=True, hover=True),
        "book/arrow_right_hover": arrow(left=False, hover=True),
        "wheel/slice": control(14, WHEEL_CONTROL),
        "wheel/slice_hover": control(14, WHEEL_HOVER),
    }


def source_coordinate(position, source_size, target_size, border):
    if position < border:
        return position
    if position >= target_size - border:
        return source_size - target_size + position
    return border + (position - border) % (source_size - 2 * border)


def nine_slice(source, width, height, border):
    assert width >= border * 2 and height >= border * 2
    image = Raster(width, height)
    for y in range(height):
        sy = source_coordinate(y, source.height, height, border)
        for x in range(width):
            sx = source_coordinate(x, source.width, width, border)
            offset = (y * width + x) * 4
            image.pixels[offset:offset + 4] = source.pixel(sx, sy)
    return image


def mockup(sprites):
    panel = Raster(320, 200)
    book = Raster(340, 208)

    def place(target, name, x, y, size=None):
        sprite = sprites[name]
        if size:
            border = SPECS[name][2]
            sprite = nine_slice(sprite, *size, border)
        target.paste(sprite, x, y)

    place(panel, "panel/window", 0, 0)
    place(panel, "panel/title_bar", 1, 1)
    for index, x in enumerate((6, 84, 162, 240)):
        tab = "panel/button_selected" if index == 0 else "panel/button"
        place(panel, tab, x, 22, (74, 16))
    place(panel, "panel/inset", 6, 42, (308, 14))
    place(panel, "panel/inset", 6, 60, (308, 134))
    place(panel, "panel/button", 154, 177, (74, 14))
    place(panel, "panel/button_hover", 234, 177, (74, 14))

    place(book, "book/cover", 0, 0)
    place(book, "book/page", 6, 6)
    for index in range(4):
        tab = "book/tab_selected" if index == 0 else "book/tab"
        place(book, tab, 13 + index * 79, 14, (76, 12))
    place(book, "book/arrow_left", 146, 182)
    place(book, "book/arrow_right_hover", 182, 182)

    composition = Raster(706, 236, COAL_LIGHT)
    composition.paste(panel, 14, 18)
    composition.paste(book, 352, 14)
    return composition.scale(3)


def png_chunk(kind, data):
    crc = zlib.crc32(kind + data)
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", crc)


def write_png(path, image):
    path.parent.mkdir(parents=True, exist_ok=True)
    stride = image.width * 4
    data = b"".join(
        b"\0" + image.pixels[start:start + stride]
        for start in range(0, len(image.pixels), stride)
    )
    header = struct.pack(">2I5B", image.width, image.height, 8, 6, 0, 0, 0)
    path.write_bytes(PNG_SIGNATURE + png_chunk(b"IHDR", header)
                     + png_chunk(b"IDAT", zlib.compress(data, level=9))
                     + png_chunk(b"IEND", b""))


def read_png(path, width, height):
    data = path.read_bytes()
    assert data.startswith(PNG_SIGNATURE), path
    offset = len(PNG_SIGNATURE)
    compressed = bytearray()
    chunks = []
    while offset < len(data):
        length, kind = struct.unpack_from(">I4s", data, offset)
        start = offset + 8
        end = start + length
        content = data[start:end]
        crc, = struct.unpack_from(">I", data, end)
        assert crc == zlib.crc32(kind + content), path
        chunks.append(kind)
        if kind == b"IHDR":
            assert struct.unpack(">2I5B", content) == (width, height, 8, 6, 0, 0, 0), path
        if kind == b"IDAT":
            compressed.extend(content)
        offset = end + 4
    assert chunks == [b"IHDR", b"IDAT", b"IEND"], path
    data = zlib.decompress(compressed)
    stride = width * 4 + 1
    assert len(data) == stride * height, path
    assert all(data[start] == 0 for start in range(0, len(data), stride)), path
    image = Raster(width, height)
    image.pixels[:] = b"".join(data[start + 1:start + stride]
                              for start in range(0, len(data), stride))
    return image


def write_json(path, payload):
    path.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")


def scaling_metadata(width, height, border):
    return {"gui": {"scaling": {"type": "nine_slice", "width": width,
                                "height": height, "border": border}}}


def verify_tiling(name, source, border):
    width, height = source.width, source.height
    tile_width, tile_height = width - 2 * border, height - 2 * border
    assert tile_width > 0 and tile_height > 0, name

    # Includes the center and all four repeating strips.
    for y in range(height):
        assert source.pixel(border, y) == source.pixel(width - border - 1, y), name
    for x in range(width):
        assert source.pixel(x, border) == source.pixel(x, height - border - 1), name

    if name.endswith("/popup"):
        example_sizes = ((120, 40), (151, 73))
    elif name.endswith("/inset"):
        example_sizes = ((308, 14), (308, 134))
    else:
        example_sizes = ((12, 12), (74, height), (160, 16))
    for test_width, test_height in ((width, height), *example_sizes,
                                    (width + tile_width + 1, height + tile_height + 1)):
        rebuilt = nine_slice(source, test_width, test_height, border)
        if (test_width, test_height) == (width, height):
            assert rebuilt.pixels == source.pixels, name
        for y in range(test_height):
            for x in range(border + tile_width, test_width - border, tile_width):
                assert rebuilt.pixel(x - 1, y) == rebuilt.pixel(x, y), name
        for x in range(test_width):
            for y in range(border + tile_height, test_height - border, tile_height):
                assert rebuilt.pixel(x, y - 1) == rebuilt.pixel(x, y), name
        for src_x, dst_x in ((0, 0), (width - border, test_width - border)):
            for src_y, dst_y in ((0, 0), (height - border, test_height - border)):
                for dy in range(border):
                    for dx in range(border):
                        assert source.pixel(src_x + dx, src_y + dy) == rebuilt.pixel(
                            dst_x + dx, dst_y + dy), name


def composite_color(foreground, background):
    alpha = int(foreground[1:3], 16)
    return "#" + bytes(
        round((front * alpha + back * (255 - alpha)) / 255)
        for front, back in zip(bytes.fromhex(foreground[3:]), rgba(background)[:3])
    ).hex()


def luminance(color):
    red, green, blue = (channel / 255 for channel in rgba(color)[:3])
    linear = [
        channel / 12.92 if channel <= 0.04045 else ((channel + 0.055) / 1.055) ** 2.4
        for channel in (red, green, blue)
    ]
    return sum(value * weight for value, weight in zip(linear, (0.2126, 0.7152, 0.0722)))


def verify_contrast():
    panel, book, wheel = (UI_COLORS[key] for key in ("panel", "book", "wheel"))
    panel_hover = composite_color(panel["row_hover"], WELL)
    book_hover = composite_color(book["row_hover"], TABLET_WELL)
    samples = {
        "panel": (("text", (COAL, WELL, FACE, panel_hover)),
                  ("text_second", (COAL, WELL, FACE, panel_hover)),
                  ("text_disabled", (DARK, FACE, panel_hover)),
                  ("accent", (COAL_LIGHT, FACE)),
                  ("warning", (COAL, panel["inset"], FACE, panel_hover))),
        "book": (("text", (TABLET, TABLET_LIGHT, TABLET_SHADE, TABLET_WELL, book_hover)),
                 ("text_second", (TABLET, TABLET_LIGHT, TABLET_SHADE, TABLET_WELL, book_hover)),
                 ("text_disabled", (TABLET_DARK, TABLET_WELL, book_hover)),
                 ("warning", (TABLET, TABLET_LIGHT, TABLET_SHADE, TABLET_WELL, book_hover))),
        "wheel": (("text", (COAL_LIGHT,)), ("text_active", (COAL_LIGHT,))),
    }
    for key, colors in (("panel", panel), ("book", book), ("wheel", wheel)):
        for role, backgrounds in samples[key]:
            for background in backgrounds:
                low, high = sorted((luminance(colors[role]), luminance(background)))
                minimum = 2.5 if role == "text_disabled" else 4.5
                assert (high + 0.05) / (low + 0.05) >= minimum, (key, role, background)


def main():
    sprites = paint_sprites()
    assert sprites.keys() == SPECS.keys()
    for name, image in sprites.items():
        width, height, border = SPECS[name]
        file = GUI / (name + ".png")
        write_png(file, image)
        meta = file.with_suffix(".png.mcmeta")
        if border:
            write_json(meta, scaling_metadata(width, height, border))
        else:
            assert not meta.exists(), meta

    pack_metadata = {"pack": {"pack_format": 15, "supported_formats": [15, 34],
                              "description": "Carved stone look for the No More Spellbooks codex"}}
    write_json(PACK / "pack.mcmeta", pack_metadata)
    write_json(ASSETS / "ui_colors.json", UI_COLORS)
    write_png(PACK / "pack.png", pack_icon())

    saved_sprites = {}
    for name, (width, height, border) in SPECS.items():
        file = GUI / (name + ".png")
        saved_sprites[name] = read_png(file, width, height)
        if border:
            meta = file.with_suffix(".png.mcmeta")
            assert json.loads(meta.read_text()) == scaling_metadata(width, height, border)
            verify_tiling(name, saved_sprites[name], border)

    assert saved_sprites["panel/inset"].pixel(12, 12) == rgba(UI_COLORS["panel"]["inset"])
    title = saved_sprites["panel/title_bar"]
    assert all(title.pixel(x, y) == rgba(WELL)
               for x in range(90, 229) for y in range(2, 13))
    verify_contrast()
    assert json.loads((PACK / "pack.mcmeta").read_text()) == pack_metadata
    assert json.loads((ASSETS / "ui_colors.json").read_text()) == UI_COLORS
    read_png(PACK / "pack.png", 64, 64)
    preview = ROOT / "preview.png"
    write_png(preview, mockup(saved_sprites))
    read_png(preview, 2118, 708)
    nine_slice_count = sum(bool(border) for _, _, border in SPECS.values())
    print(f"Verified {len(SPECS)} RGBA sprites, {nine_slice_count} tiled slices, "
          "UI contrast, pack icon, and 3× preview.")


if __name__ == "__main__":
    main()
