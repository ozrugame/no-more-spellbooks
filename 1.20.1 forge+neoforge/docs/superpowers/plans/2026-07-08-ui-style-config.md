# Selectable Codex UI Style Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a numeric `uiStyle` config option that selects which Spell Codex UI opens — `0` = the existing Tensura screen, `1` = a new Minecraft written-book styled screen with the same features.

**Architecture:** Extract the shared, render-independent codex logic (row building + network actions + reorder) into a new `CodexController`. Keep the existing `CodexScreen` (Tensura) but delegate to the controller. Add a new `BookCodexScreen` that reuses the same controller behind a vanilla book texture with paginated pages. `NmsClient` reads `Config.uiStyle()` and opens the matching screen.

**Tech Stack:** Java 17, Minecraft 1.20.1, Forge 47.4.9, `ForgeConfigSpec`, Minecraft `Screen`/`GuiGraphics`/`PageButton`.

## Global Constraints

- Minecraft `1.20.1`, Forge `47.4.9`, Java toolchain `17` — copied from `build.gradle`.
- No server-side, payload, or `InstallRules` changes. Both screens must drive the exact existing payloads: `InstallSpell(spellId, level)`, `Uninstall(spellId)`, `SetLevel(spellId, level)`, `LearnSpell(slot, spellId, level)`, `UnlearnSpell(spellId)`, `ReorderInstalled(order)`.
- Default behavior unchanged: `uiStyle` default `0` shows the current Tensura `CodexScreen`.
- No unit-test framework exists and code depends on live Minecraft classes. The per-task gate is a clean `./gradlew build` (compile). End-to-end behavior is verified manually in the running client (final task).
- This directory is **not** a git repository yet. Commit steps assume `git init` was run first; if the user declines git, skip every commit step.

## File Structure

- `src/main/java/com/nms/nomorespellbooks/Config.java` — **modify**: add CLIENT spec + `uiStyle` int + accessor.
- `src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java` — **modify**: register CLIENT config spec.
- `src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java` — **create**: shared `Tab`, `Row`, row-building, actions, reorder.
- `src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java` — **modify**: delegate to `CodexController` (no behavior change).
- `src/main/java/com/nms/nomorespellbooks/client/ui/BookPalette.java` — **create**: parchment/ink colors.
- `src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java` — **create**: book-styled paginated screen.
- `src/main/java/com/nms/nomorespellbooks/client/NmsClient.java` — **modify**: select screen by `uiStyle()`.

---

## Task 1: Add `uiStyle` CLIENT config

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/Config.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java:29`

**Interfaces:**
- Produces: `Config.CLIENT_SPEC` (`ForgeConfigSpec`), `Config.uiStyle()` returning `int` in `{0,1}` (out-of-range falls back to `0`).

- [ ] **Step 1: Rewrite `Config.java` to add the CLIENT spec and `uiStyle`**

```java
package com.nms.nomorespellbooks;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    // COMMON
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue CONSUME_SCROLL;
    private static final ForgeConfigSpec.IntValue MAX_INSTALLED;

    // CLIENT
    public static final ForgeConfigSpec CLIENT_SPEC;
    private static final ForgeConfigSpec.IntValue UI_STYLE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        CONSUME_SCROLL = b.comment("Consume one scroll when learning a spell through the UI.")
            .define("consumeScrollOnLearn", true);
        MAX_INSTALLED = b.comment(
                "Maximum number of spells a player may have installed (equipped) at once.",
                "Set to 0 for unlimited.")
            .defineInRange("maxInstalledSpells", 0, 0, 256);
        SPEC = b.build();

        ForgeConfigSpec.Builder c = new ForgeConfigSpec.Builder();
        UI_STYLE = c.comment(
                "Which Spell Codex UI to show.",
                "0 = default (Tensura style)",
                "1 = Minecraft style (book)")
            .defineInRange("uiStyle", 0, 0, 1);
        CLIENT_SPEC = c.build();
    }

    public static boolean consumeScrollOnLearn() { return CONSUME_SCROLL.get(); }
    public static int maxInstalledSpells() { return MAX_INSTALLED.get(); }

    /** Codex UI style; any unexpected value falls back to 0 (default). */
    public static int uiStyle() {
        int v = UI_STYLE.get();
        return (v == 0 || v == 1) ? v : 0;
    }

    private Config() {}
}
```

- [ ] **Step 2: Register the CLIENT spec in `NoMoreSpellbooks.java`**

Insert directly after line 29 (`ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);`):

```java
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
```

- [ ] **Step 3: Compile**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/Config.java src/main/java/com/nms/nomorespellbooks/NoMoreSpellbooks.java
git commit -m "feat: add uiStyle client config (0=default, 1=book)"
```

---

## Task 2: Extract `CodexController` and refactor `CodexScreen`

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java`
- Modify: `src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java` (full rewrite to delegate)

**Interfaces:**
- Produces (used by Task 3 and the refactored `CodexScreen`):
  - `CodexController.Tab` enum: `INSTALLED, LEARNED, LEARN`
  - `CodexController.Row` record: `(ResourceLocation id, AbstractSpell spell, String name, String detail, int level, int min, int max, int cap, int inventorySlot)`
  - `Tab tab()`, `void tab(Tab)`, `List<Row> rows()`
  - `void rebuildRows(String query, Player player)`
  - `void install(ResourceLocation id, int level)`, `void uninstall(ResourceLocation id)`, `void setLevel(ResourceLocation id, int level)`, `void learn(int slot, ResourceLocation id, int level)`, `void unlearn(ResourceLocation id)`
  - `void applyReorder(int from, int gap)` — mutates `NmsClientData.INSTALLED` optimistically and sends `ReorderInstalled`; caller rebuilds afterward.

- [ ] **Step 1: Create `CodexController.java`**

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.network.NmsNetwork;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Render-independent codex state shared by every codex screen: the current tab, the filtered
 * row list, the network actions, and the optimistic reorder. Screens own one of these and only
 * concern themselves with drawing + input.
 */
public final class CodexController {

    public enum Tab { INSTALLED, LEARNED, LEARN }

    /** A flattened, filtered spell row ready to draw. */
    public record Row(ResourceLocation id, AbstractSpell spell, String name, String detail,
                      int level, int min, int max, int cap, int inventorySlot) {}

    private Tab tab = Tab.INSTALLED;
    private final List<Row> rows = new ArrayList<>();

    public Tab tab() { return tab; }
    public void tab(Tab t) { this.tab = t; }
    public List<Row> rows() { return rows; }

    // ---- row building ---------------------------------------------------

    public void rebuildRows(String query, Player player) {
        rows.clear();
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT).trim();
        switch (tab) {
            case INSTALLED -> buildInstalled(q, player);
            case LEARNED -> buildLearned(q, player);
            case LEARN -> buildLearn(q, player);
        }
    }

    private boolean matches(String q, String name) {
        return q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q);
    }

    private String nameOf(AbstractSpell spell, ResourceLocation id, Player player) {
        try {
            if (player != null) {
                var c = spell.getDisplayName(player);
                if (c != null) return c.getString();
            }
        } catch (Throwable ignored) {}
        return spell != null ? spell.getSpellName() : id.toString();
    }

    private void buildInstalled(String q, Player player) {
        for (InstalledEntry e : NmsClientData.INSTALLED) {
            AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
            if (spell == null) continue;
            ResourceLocation id = e.spellId();
            int cap = NmsClientData.LEARNED.getOrDefault(id, 0);
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = IronsSpellsBridge.spellMax(spell);
            int effCap = InstallRules.effectiveCap(max, cap);
            String name = nameOf(spell, id, player);
            if (!matches(q, name)) continue;
            rows.add(new Row(id, spell, name, "Lv " + e.level() + " / " + effCap,
                e.level(), min, max, cap, -1));
        }
    }

    private void buildLearned(String q, Player player) {
        for (Map.Entry<ResourceLocation, Integer> le : NmsClientData.LEARNED.entrySet()) {
            ResourceLocation id = le.getKey();
            boolean installed = NmsClientData.INSTALLED.stream().anyMatch(i -> i.spellId().equals(id));
            if (installed) continue;
            AbstractSpell spell = IronsSpellsBridge.spell(id);
            if (spell == null) continue;
            int cap = le.getValue();
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = IronsSpellsBridge.spellMax(spell);
            int effCap = InstallRules.effectiveCap(max, cap);
            String name = nameOf(spell, id, player);
            if (!matches(q, name)) continue;
            rows.add(new Row(id, spell, name, "max Lv " + effCap, effCap, min, max, cap, -1));
        }
    }

    private void buildLearn(String q, Player player) {
        if (player == null) return;
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            int learned = NmsClientData.LEARNED.getOrDefault(info.spellId(), 0);
            if (!InstallRules.isScrollLearnable(learned, info.level())) continue;
            AbstractSpell spell = IronsSpellsBridge.spell(info.spellId());
            if (spell == null) continue;
            String name = nameOf(spell, info.spellId(), player);
            if (!matches(q, name)) continue;
            rows.add(new Row(info.spellId(), spell, name, "Scroll Lv " + info.level(),
                info.level(), 0, 0, 0, slot));
        }
    }

    // ---- actions --------------------------------------------------------

    public void toServer(Object payload) { NmsNetwork.toServer(payload); }

    public void install(ResourceLocation id, int level) { toServer(new NmsPayloads.InstallSpell(id, level)); }
    public void uninstall(ResourceLocation id) { toServer(new NmsPayloads.Uninstall(id)); }
    public void setLevel(ResourceLocation id, int level) { toServer(new NmsPayloads.SetLevel(id, level)); }
    public void learn(int slot, ResourceLocation id, int level) { toServer(new NmsPayloads.LearnSpell(slot, id, level)); }
    public void unlearn(ResourceLocation id) { toServer(new NmsPayloads.UnlearnSpell(id)); }

    /** Move the visible row {@code from} to insertion {@code gap}; optimistic local + server sync. */
    public void applyReorder(int from, int gap) {
        if (from < 0 || from >= rows.size()) return;
        List<ResourceLocation> ids = new ArrayList<>();
        for (Row r : rows) ids.add(r.id());
        ResourceLocation dragId = ids.remove(from);
        int insert = Math.max(0, Math.min(gap > from ? gap - 1 : gap, ids.size()));
        ids.add(insert, dragId);

        Map<ResourceLocation, InstalledEntry> byId = new HashMap<>();
        for (InstalledEntry e : NmsClientData.INSTALLED) byId.put(e.spellId(), e);
        List<InstalledEntry> out = new ArrayList<>();
        for (ResourceLocation id : ids) { InstalledEntry e = byId.get(id); if (e != null) out.add(e); }
        NmsClientData.INSTALLED = List.copyOf(out);

        toServer(new NmsPayloads.ReorderInstalled(ids));
    }
}
```

- [ ] **Step 2: Rewrite `CodexScreen.java` to delegate to the controller**

Replace the entire file with the version below. It is the original screen with `Tab`/`Row`/row-building/actions moved to `controller`; rendering and geometry are unchanged.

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
 * Tensura-style RPG codex screen (uiStyle 0). Rendering + input only; all data and actions live
 * in {@link CodexController}.
 */
public class CodexScreen extends Screen implements NmsRefreshable {

    private static final int WIN_W = 320;
    private static final int WIN_H = 200;
    private static final int ROW_H = 22;
    private static final int ICON = 16;
    private static final int SCROLLBAR_W = 4;
    private static final int GRIP_W = 10;

    private int left, top;
    private int listX, listY;
    private int listW, listH;

    private final CodexController controller = new CodexController();
    private EditBox search;
    private int scroll = 0;

    private int dragIndex = -1;
    private int dragMouseY = 0;

    private final List<PanelButton> tabButtons = new ArrayList<>();

    public CodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }
    private String searchText() { return search != null ? search.getValue() : ""; }
    private List<Row> rows() { return controller.rows(); }

    private void rebuildRows() { controller.rebuildRows(searchText(), player()); }

    @Override
    public void nmsRefresh() {
        String text = searchText();
        Tab keep = controller.tab();
        int keepScroll = scroll;
        this.rebuildWidgets();
        controller.tab(keep);
        if (search != null) search.setValue(text);
        rebuildRows();
        this.scroll = clampScroll(keepScroll);
        syncTabSelection();
    }

    @Override
    protected void init() {
        this.left = (this.width - WIN_W) / 2;
        this.top = (this.height - WIN_H) / 2;

        int pad = 6;
        int tabY = top + 22;
        int tabH = 16;
        int tabW = (WIN_W - pad * 2 - 8) / 3;

        tabButtons.clear();
        tabButtons.add(addRenderableWidget(new PanelButton(left + pad, tabY, tabW, tabH,
            Component.literal("Installed"), () -> switchTab(Tab.INSTALLED))));
        tabButtons.add(addRenderableWidget(new PanelButton(left + pad + (tabW + 4), tabY, tabW, tabH,
            Component.literal("Learned"), () -> switchTab(Tab.LEARNED))));
        tabButtons.add(addRenderableWidget(new PanelButton(left + pad + (tabW + 4) * 2, tabY, tabW, tabH,
            Component.literal("Learn"), () -> switchTab(Tab.LEARN))));

        int searchY = tabY + tabH + 4;
        int searchH = 14;
        search = new EditBox(this.font, left + pad + 1, searchY + 1, WIN_W - pad * 2 - 2, searchH - 2,
            Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(Palette.TEXT_HEADER);
        search.setHint(Component.literal("Search…"));
        search.setResponder(s -> { rebuildRows(); this.scroll = clampScroll(this.scroll); });
        addRenderableWidget(search);

        this.listX = left + pad;
        this.listY = searchY + searchH + 4;
        this.listW = WIN_W - pad * 2;
        this.listH = (top + WIN_H - pad) - this.listY;

        rebuildRows();
        this.scroll = clampScroll(this.scroll);
        syncTabSelection();
    }

    private void switchTab(Tab t) {
        controller.tab(t);
        this.scroll = 0;
        rebuildRows();
        syncTabSelection();
    }

    private void syncTabSelection() {
        if (tabButtons.size() == 3) {
            tabButtons.get(0).selected(controller.tab() == Tab.INSTALLED);
            tabButtons.get(1).selected(controller.tab() == Tab.LEARNED);
            tabButtons.get(2).selected(controller.tab() == Tab.LEARN);
        }
    }

    private int contentHeight() { return rows().size() * ROW_H; }
    private int maxScroll() { return Math.max(0, contentHeight() - listH); }
    private int clampScroll(int s) { return Math.max(0, Math.min(s, maxScroll())); }

    private boolean reorderable() {
        return controller.tab() == Tab.INSTALLED && rows().size() > 1
            && (search == null || search.getValue().trim().isEmpty());
    }

    private int dragTargetGap(double my) {
        int gap = (int) Math.floor((my - (listY + 1) + scroll + ROW_H / 2.0) / ROW_H);
        return Math.max(0, Math.min(rows().size(), gap));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dy) {
        if (mx >= listX && mx <= listX + listW && my >= listY && my <= listY + listH) {
            this.scroll = clampScroll(this.scroll - (int) (dy * ROW_H));
            return true;
        }
        return super.mouseScrolled(mx, my, dy);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);

        Palette.panel(g, left, top, WIN_W, WIN_H);
        g.fill(left + 1, top + 1, left + WIN_W - 1, top + 16, Palette.INNER_FILL);
        g.drawCenteredString(this.font, this.title, left + WIN_W / 2, top + 5, Palette.TEXT_HEADER);

        Palette.innerPanel(g, search.getX() - 1, search.getY() - 1, search.getWidth() + 2, search.getHeight() + 2);
        Palette.innerPanel(g, listX, listY, listW, listH);

        int rowAreaW = listW - SCROLLBAR_W - 2;
        g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        List<Row> rs = rows();
        for (int i = 0; i < rs.size(); i++) {
            int rowTop = listY + 1 + i * ROW_H - scroll;
            if (rowTop + ROW_H < listY || rowTop > listY + listH) continue;
            renderRow(g, rs.get(i), listX + 1, rowTop, rowAreaW, mx, my);
        }
        if (dragIndex >= 0) {
            int gap = dragTargetGap(my);
            int lineY = listY + 1 + gap * ROW_H - scroll;
            lineY = Math.max(listY + 1, Math.min(lineY, listY + listH - 2));
            g.fill(listX + 1, lineY - 1, listX + rowAreaW + 1, lineY + 1, Palette.BORDER);
        }
        g.disableScissor();

        renderScrollbar(g);
        for (var w : this.renderables) w.render(g, mx, my, pt);
        if (dragIndex < 0) renderHoverTooltip(g, mx, my);
    }

    private void renderRow(GuiGraphics g, Row row, int x, int y, int w, int mx, int my) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + ROW_H
            && my >= listY && my <= listY + listH;
        int idx = rows().indexOf(row);
        if ((idx & 1) == 1) g.fill(x, y, x + w, y + ROW_H, Palette.ROW_ODD);
        if (hover) g.fill(x, y, x + w, y + ROW_H, Palette.ROW_HOVER);
        if (idx == dragIndex) g.fill(x, y, x + w, y + ROW_H, Palette.ROW_HOVER);

        boolean gripEnabled = reorderable();
        int gripOff = (controller.tab() == Tab.INSTALLED) ? GRIP_W : 0;

        if (controller.tab() == Tab.INSTALLED) {
            boolean gripHover = gripEnabled && mx >= x + 2 && mx <= x + 2 + GRIP_W
                && my >= y && my <= y + ROW_H && my >= listY && my <= listY + listH;
            int gc = !gripEnabled ? Palette.DISABLED : (gripHover || idx == dragIndex)
                ? Palette.TEXT_HEADER : Palette.SUB_BORDER;
            int gx = x + 3;
            int gy = y + ROW_H / 2 - 3;
            for (int k = 0; k < 3; k++) g.fill(gx, gy + k * 3, gx + 6, gy + k * 3 + 1, gc);
        }

        int iconX = x + 3 + gripOff;
        int iconY = y + (ROW_H - ICON) / 2;
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) {
                g.blit(icon, iconX, iconY, 0f, 0f, ICON, ICON, ICON, ICON);
            }
        } catch (Throwable ignored) {}

        int textX = iconX + ICON + 4;
        g.drawString(this.font, row.name(), textX, y + 3, Palette.TEXT_HEADER, false);
        g.drawString(this.font, row.detail(), textX, y + 12, Palette.TEXT_SECOND, false);

        for (Ctrl c : controlsFor(row, x, y, w)) {
            boolean ch = mx >= c.x && mx <= c.x + c.w && my >= c.y && my <= c.y + c.h
                && my >= listY && my <= listY + listH;
            int fill = c.enabled ? (ch ? Palette.BTN_FILL_HOVER : Palette.BTN_FILL) : Palette.BTN_FILL_DISABLED;
            int border = c.enabled ? (ch ? Palette.BORDER : Palette.SUB_BORDER) : Palette.SUB_BORDER;
            int tc = c.enabled ? (ch ? Palette.TEXT_HEADER : Palette.TEXT_SECOND) : Palette.DISABLED;
            g.fill(c.x, c.y, c.x + c.w, c.y + c.h, fill);
            Palette.outline(g, c.x, c.y, c.w, c.h, border);
            int tw = this.font.width(c.label);
            g.drawString(this.font, c.label, c.x + (c.w - tw) / 2, c.y + (c.h - this.font.lineHeight) / 2 + 1, tc, false);
        }
    }

    private record Ctrl(int x, int y, int w, int h, String label, boolean enabled, Runnable action) {}

    private List<Ctrl> controlsFor(Row row, int x, int y, int w) {
        List<Ctrl> out = new ArrayList<>();
        int cy = y + (ROW_H - 14) / 2;
        int right = x + w - 2;
        switch (controller.tab()) {
            case INSTALLED -> {
                int effCap = InstallRules.effectiveCap(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int remW = this.font.width("Remove") + 8;
                int remX = right - remW;
                out.add(new Ctrl(remX, cy, remW, 14, "Remove", true,
                    () -> controller.uninstall(row.id())));
                int plusX = remX - 4 - 14;
                boolean canPlus = row.level() < effCap;
                out.add(new Ctrl(plusX, cy, 14, 14, "+", canPlus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() + 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
                int minusX = plusX - 2 - 14;
                boolean canMinus = row.level() > lo;
                out.add(new Ctrl(minusX, cy, 14, 14, "-", canMinus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() - 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
            }
            case LEARNED -> {
                int lo = Math.max(1, row.min());
                int lvl = InstallRules.clampLevel(row.cap(), lo, row.max(), row.cap());
                int btnW = this.font.width("Install") + 10;
                int btnX = right - btnW;
                out.add(new Ctrl(btnX, cy, btnW, 14, "Install", true,
                    () -> controller.install(row.id(), lvl)));
                int unW = this.font.width("Unlearn") + 8;
                int unX = btnX - 4 - unW;
                out.add(new Ctrl(unX, cy, unW, 14, "Unlearn", true,
                    () -> controller.unlearn(row.id())));
            }
            case LEARN -> {
                int btnW = this.font.width("Learn") + 10;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cy, btnW, 14, "Learn", true,
                    () -> controller.learn(slot, id, level)));
            }
        }
        return out;
    }

    private void renderScrollbar(GuiGraphics g) {
        int max = maxScroll();
        int trackX = listX + listW - SCROLLBAR_W - 1;
        int trackY = listY + 1;
        int trackH = listH - 2;
        g.fill(trackX, trackY, trackX + SCROLLBAR_W, trackY + trackH, 0x40000000);
        if (max <= 0) return;
        int thumbH = Math.max(12, (int) ((long) trackH * trackH / Math.max(trackH, contentHeight())));
        int thumbY = trackY + (int) ((long) (trackH - thumbH) * scroll / max);
        g.fill(trackX, thumbY, trackX + SCROLLBAR_W, thumbY + thumbH, Palette.SUB_BORDER);
        Palette.outline(g, trackX, thumbY, SCROLLBAR_W, thumbH, Palette.BORDER);
    }

    private void renderHoverTooltip(GuiGraphics g, int mx, int my) {
        if (mx < listX || mx > listX + listW || my < listY || my > listY + listH) return;
        int idx = (my - (listY + 1) + scroll) / ROW_H;
        List<Row> rs = rows();
        if (idx < 0 || idx >= rs.size()) return;
        Row row = rs.get(idx);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.name()));
        Player player = player();
        lines.addAll(IronsSpellsBridge.spellTooltip(row.spell(), Math.max(1, row.level()), player));
        if (!lines.isEmpty()) {
            g.renderComponentTooltip(this.font, lines, mx, my);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;

        if (button == 0 && mx >= listX && mx <= listX + listW && my >= listY && my <= listY + listH) {
            int rowAreaW = listW - SCROLLBAR_W - 2;
            List<Row> rs = rows();
            for (int i = 0; i < rs.size(); i++) {
                int rowTop = listY + 1 + i * ROW_H - scroll;
                if (rowTop + ROW_H < listY || rowTop > listY + listH) continue;
                if (reorderable() && mx >= listX + 1 + 2 && mx <= listX + 1 + 2 + GRIP_W
                    && my >= rowTop && my <= rowTop + ROW_H) {
                    dragIndex = i;
                    dragMouseY = (int) my;
                    return true;
                }
                for (Ctrl c : controlsFor(rs.get(i), listX + 1, rowTop, rowAreaW)) {
                    if (c.enabled() && mx >= c.x() && mx <= c.x() + c.w()
                        && my >= c.y() && my <= c.y() + c.h()
                        && my >= listY && my <= listY + listH) {
                        c.action().run();
                        postAction();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Optimistic refresh after an action (server sync also refreshes via nmsRefresh). */
    private void postAction() {
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> {
            if (mc.screen == this) { rebuildRows(); this.scroll = clampScroll(this.scroll); }
        });
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragIndex >= 0 && button == 0) {
            dragMouseY = (int) my;
            if (my < listY + ROW_H) this.scroll = clampScroll(this.scroll - 4);
            else if (my > listY + listH - ROW_H) this.scroll = clampScroll(this.scroll + 4);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragIndex >= 0 && button == 0) {
            controller.applyReorder(dragIndex, dragTargetGap(my));
            rebuildRows();
            this.scroll = clampScroll(this.scroll);
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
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

- [ ] **Step 3: Compile**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Manual smoke check (Tensura unchanged)**

Run: `./gradlew runClient` (or launch the dev client), open the codex with the keybind, and confirm every tab, search, +/-, Install, Remove, Learn, Unlearn, and drag-reorder still behave exactly as before. Close the client.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/client/ui/CodexController.java src/main/java/com/nms/nomorespellbooks/client/ui/CodexScreen.java
git commit -m "refactor: extract CodexController shared by codex screens"
```

---

## Task 3: Add `BookPalette` and `BookCodexScreen`

**Files:**
- Create: `src/main/java/com/nms/nomorespellbooks/client/ui/BookPalette.java`
- Create: `src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java`

**Interfaces:**
- Consumes: `CodexController` (Task 2), `NmsRefreshable`, `IronsSpellsBridge`, `InstallRules`.
- Produces: `BookCodexScreen` (public no-arg constructor) — opened by Task 4.

- [ ] **Step 1: Create `BookPalette.java`**

```java
package com.nms.nomorespellbooks.client.ui;

/** Ink-on-parchment colours for the Minecraft written-book codex style. ARGB (0xAARRGGBB). */
public final class BookPalette {
    private BookPalette() {}

    public static final int INK          = 0xFF3B2712; // dark brown ink (primary text)
    public static final int INK_SECOND   = 0xFF6B4A28; // lighter brown (detail text)
    public static final int INK_DISABLED = 0xFFB0A183; // faded ink

    public static final int ROW_HOVER    = 0x33000000; // subtle darkening on hover
    public static final int ROW_ACTIVE   = 0x22000000; // selected tab tint
    public static final int BTN_BORDER   = 0xFF6B4A28;
    public static final int INSERT_LINE  = 0xFF3B2712;
}
```

- [ ] **Step 2: Create `BookCodexScreen.java`**

Book background is the vanilla `textures/gui/book.png` (192×192 region). The page content is
paginated; page-turn buttons replace the scrollbar. Row controls reuse the same `CodexController`
actions as the Tensura screen. Pixel offsets below are tuned for the vanilla book and may be
nudged during Step 4 manual verification.

```java
package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.logic.InstallRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PageButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft written-book styled codex (uiStyle 1). Same features as {@link CodexScreen} but drawn
 * on the vanilla book texture with paginated pages instead of a scrolling list.
 */
public class BookCodexScreen extends Screen implements NmsRefreshable {

    private static final ResourceLocation BOOK = new ResourceLocation("textures/gui/book.png");
    private static final int BOOK_W = 192;
    private static final int BOOK_H = 192;
    private static final int ROW_H = 20;
    private static final int ICON = 16;
    private static final int ROWS_PER_PAGE = 5;

    // content box inside the book page
    private int bx, by;            // top-left of book texture
    private int cx, cy;            // top-left of the row content area
    private int cw;                // content width
    private int tabY, searchY;

    private final CodexController controller = new CodexController();
    private EditBox search;
    private int page = 0;
    private int dragIndex = -1;    // global row index being dragged, or -1

    private final List<PanelButton> tabButtons = new ArrayList<>();
    private PageButton backButton, fwdButton;

    public BookCodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }
    private String searchText() { return search != null ? search.getValue() : ""; }
    private List<Row> rows() { return controller.rows(); }
    private void rebuildRows() { controller.rebuildRows(searchText(), player()); }

    private int pageCount() { return Math.max(1, (rows().size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE); }
    private void clampPage() { page = Math.max(0, Math.min(page, pageCount() - 1)); }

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
        syncTabSelection();
        updatePageButtons();
    }

    @Override
    protected void init() {
        this.bx = (this.width - BOOK_W) / 2;
        this.by = (this.height - BOOK_H) / 2;

        // Book content area (right/left margins of the vanilla page graphic).
        this.cx = bx + 22;
        this.cw = BOOK_W - 44;      // ~148px usable
        this.tabY = by + 14;
        this.searchY = by + 30;
        this.cy = by + 46;

        int tabW = (cw - 8) / 3;
        tabButtons.clear();
        tabButtons.add(addRenderableWidget(new PanelButton(cx, tabY, tabW, 12,
            Component.literal("Installed"), () -> switchTab(Tab.INSTALLED))));
        tabButtons.add(addRenderableWidget(new PanelButton(cx + (tabW + 4), tabY, tabW, 12,
            Component.literal("Learned"), () -> switchTab(Tab.LEARNED))));
        tabButtons.add(addRenderableWidget(new PanelButton(cx + (tabW + 4) * 2, tabY, tabW, 12,
            Component.literal("Learn"), () -> switchTab(Tab.LEARN))));

        search = new EditBox(this.font, cx + 1, searchY + 1, cw - 2, 10, Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(BookPalette.INK);
        search.setHint(Component.literal("Search…"));
        search.setResponder(s -> { rebuildRows(); page = 0; updatePageButtons(); });
        addRenderableWidget(search);

        // Vanilla page-turn buttons near the bottom of the book.
        this.backButton = addRenderableWidget(new PageButton(bx + 30, by + 159, false,
            b -> turnPage(-1), true));
        this.fwdButton = addRenderableWidget(new PageButton(bx + 120, by + 159, true,
            b -> turnPage(1), true));

        rebuildRows();
        clampPage();
        syncTabSelection();
        updatePageButtons();
    }

    private void switchTab(Tab t) {
        controller.tab(t);
        page = 0;
        rebuildRows();
        syncTabSelection();
        updatePageButtons();
    }

    private void turnPage(int delta) {
        page = Math.max(0, Math.min(page + delta, pageCount() - 1));
        updatePageButtons();
    }

    private void syncTabSelection() {
        if (tabButtons.size() == 3) {
            tabButtons.get(0).selected(controller.tab() == Tab.INSTALLED);
            tabButtons.get(1).selected(controller.tab() == Tab.LEARNED);
            tabButtons.get(2).selected(controller.tab() == Tab.LEARN);
        }
    }

    private void updatePageButtons() {
        if (backButton != null) backButton.visible = page > 0;
        if (fwdButton != null) fwdButton.visible = page < pageCount() - 1;
    }

    private int pageStart() { return page * ROWS_PER_PAGE; }
    private int pageEnd() { return Math.min(rows().size(), pageStart() + ROWS_PER_PAGE); }

    private boolean reorderable() {
        return controller.tab() == Tab.INSTALLED && rows().size() > 1
            && (search == null || search.getValue().trim().isEmpty());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        g.blit(BOOK, bx, by, 0, 0, BOOK_W, BOOK_H);
        g.drawCenteredString(this.font, this.title, bx + BOOK_W / 2, by + 4, BookPalette.INK);

        // rows on the current page
        List<Row> rs = rows();
        int start = pageStart(), end = pageEnd();
        for (int i = start; i < end; i++) {
            int rowTop = cy + (i - start) * ROW_H;
            renderRow(g, rs.get(i), i, cx, rowTop, cw, mx, my);
        }

        // insertion indicator while dragging (within this page)
        if (dragIndex >= 0) {
            int gap = dragTargetGap(my);
            int rel = Math.max(start, Math.min(gap, end)) - start;
            int lineY = cy + rel * ROW_H;
            g.fill(cx, lineY - 1, cx + cw, lineY + 1, BookPalette.INSERT_LINE);
        }

        // page indicator
        String pageStr = "Page " + (page + 1) + "/" + pageCount();
        g.drawString(this.font, pageStr, bx + BOOK_W / 2 - this.font.width(pageStr) / 2, by + 150,
            BookPalette.INK_SECOND, false);

        for (var w : this.renderables) w.render(g, mx, my, pt);
        if (dragIndex < 0) renderHoverTooltip(g, mx, my);
    }

    private void renderRow(GuiGraphics g, Row row, int globalIdx, int x, int y, int w, int mx, int my) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + ROW_H;
        if (hover) g.fill(x, y, x + w, y + ROW_H, BookPalette.ROW_HOVER);
        if (globalIdx == dragIndex) g.fill(x, y, x + w, y + ROW_H, BookPalette.ROW_HOVER);

        boolean gripEnabled = reorderable();
        int gripOff = (controller.tab() == Tab.INSTALLED) ? 8 : 0;
        if (controller.tab() == Tab.INSTALLED) {
            int gc = gripEnabled ? BookPalette.INK_SECOND : BookPalette.INK_DISABLED;
            int gx = x + 1, gy = y + ROW_H / 2 - 3;
            for (int k = 0; k < 3; k++) g.fill(gx, gy + k * 3, gx + 5, gy + k * 3 + 1, gc);
        }

        int iconX = x + 1 + gripOff;
        int iconY = y + (ROW_H - ICON) / 2;
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) g.blit(icon, iconX, iconY, 0f, 0f, ICON, ICON, ICON, ICON);
        } catch (Throwable ignored) {}

        int textX = iconX + ICON + 3;
        g.drawString(this.font, trim(row.name(), 70), textX, y + 2, BookPalette.INK, false);
        g.drawString(this.font, row.detail(), textX, y + 11, BookPalette.INK_SECOND, false);

        for (Ctrl c : controlsFor(row, x, y, w)) {
            boolean ch = mx >= c.x && mx <= c.x + c.w && my >= c.y && my <= c.y + c.h;
            int tc = c.enabled ? (ch ? BookPalette.INK : BookPalette.INK_SECOND) : BookPalette.INK_DISABLED;
            Palette.outline(g, c.x, c.y, c.w, c.h, c.enabled ? BookPalette.BTN_BORDER : BookPalette.INK_DISABLED);
            if (ch && c.enabled) g.fill(c.x + 1, c.y + 1, c.x + c.w - 1, c.y + c.h - 1, BookPalette.ROW_HOVER);
            int tw = this.font.width(c.label);
            g.drawString(this.font, c.label, c.x + (c.w - tw) / 2, c.y + (c.h - this.font.lineHeight) / 2 + 1, tc, false);
        }
    }

    private String trim(String s, int maxPx) {
        if (this.font.width(s) <= maxPx) return s;
        while (s.length() > 1 && this.font.width(s + "…") > maxPx) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private record Ctrl(int x, int y, int w, int h, String label, boolean enabled, Runnable action) {}

    /** Compact controls; button labels are short so they fit the narrow book page. */
    private List<Ctrl> controlsFor(Row row, int x, int y, int w) {
        List<Ctrl> out = new ArrayList<>();
        int cyy = y + (ROW_H - 12) / 2;
        int right = x + w - 1;
        switch (controller.tab()) {
            case INSTALLED -> {
                int effCap = InstallRules.effectiveCap(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int remW = 12;
                int remX = right - remW;
                out.add(new Ctrl(remX, cyy, remW, 12, "x", true, () -> controller.uninstall(row.id())));
                int plusX = remX - 2 - 12;
                boolean canPlus = row.level() < effCap;
                out.add(new Ctrl(plusX, cyy, 12, 12, "+", canPlus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() + 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
                int minusX = plusX - 2 - 12;
                boolean canMinus = row.level() > lo;
                out.add(new Ctrl(minusX, cyy, 12, 12, "-", canMinus, () -> {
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
                int unX = insX - 2 - unW;
                out.add(new Ctrl(unX, cyy, unW, 12, "Unlearn", true, () -> controller.unlearn(row.id())));
            }
            case LEARN -> {
                int btnW = this.font.width("Learn") + 6;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cyy, btnW, 12, "Learn", true, () -> controller.learn(slot, id, level)));
            }
        }
        return out;
    }

    private void renderHoverTooltip(GuiGraphics g, int mx, int my) {
        int start = pageStart(), end = pageEnd();
        if (mx < cx || mx > cx + cw || my < cy || my > cy + (end - start) * ROW_H) return;
        int rel = (my - cy) / ROW_H;
        int idx = start + rel;
        List<Row> rs = rows();
        if (idx < 0 || idx >= end) return;
        Row row = rs.get(idx);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.name()));
        lines.addAll(IronsSpellsBridge.spellTooltip(row.spell(), Math.max(1, row.level()), player()));
        if (!lines.isEmpty()) g.renderComponentTooltip(this.font, lines, mx, my);
    }

    /** Insertion gap as a GLOBAL row index, constrained to the current page. */
    private int dragTargetGap(double my) {
        int start = pageStart(), end = pageEnd();
        int rel = (int) Math.floor((my - cy + ROW_H / 2.0) / ROW_H);
        int gap = start + Math.max(0, Math.min(rel, end - start));
        return Math.max(start, Math.min(gap, end));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;

        int start = pageStart(), end = pageEnd();
        List<Row> rs = rows();
        for (int i = start; i < end; i++) {
            int rowTop = cy + (i - start) * ROW_H;
            if (my < rowTop || my > rowTop + ROW_H) continue;
            // grip → start reorder
            if (reorderable() && mx >= cx && mx <= cx + 6) {
                dragIndex = i;
                return true;
            }
            for (Ctrl c : controlsFor(rs.get(i), cx, rowTop, cw)) {
                if (c.enabled() && mx >= c.x() && mx <= c.x() + c.w()
                    && my >= c.y() && my <= c.y() + c.h()) {
                    c.action().run();
                    postAction();
                    return true;
                }
            }
        }
        return false;
    }

    private void postAction() {
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> {
            if (mc.screen == this) { rebuildRows(); clampPage(); updatePageButtons(); }
        });
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragIndex >= 0 && button == 0) {
            controller.applyReorder(dragIndex, dragTargetGap(my));
            rebuildRows();
            clampPage();
            updatePageButtons();
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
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

- [ ] **Step 3: Compile**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/client/ui/BookPalette.java src/main/java/com/nms/nomorespellbooks/client/ui/BookCodexScreen.java
git commit -m "feat: add Minecraft book-styled codex screen"
```

---

## Task 4: Wire `NmsClient` to open the screen from `uiStyle`

**Files:**
- Modify: `src/main/java/com/nms/nomorespellbooks/client/NmsClient.java`

**Interfaces:**
- Consumes: `Config.uiStyle()` (Task 1), `BookCodexScreen` (Task 3), `CodexScreen`.

- [ ] **Step 1: Add imports and screen selection**

Add these imports near the existing `import ...CodexScreen;` line:

```java
import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.client.ui.BookCodexScreen;
import net.minecraft.client.gui.screens.Screen;
```

Replace line 41 (`while (OPEN_CODEX.consumeClick()) mc.setScreen(new CodexScreen());`) with:

```java
            while (OPEN_CODEX.consumeClick()) mc.setScreen(openCodex());
```

Add this helper method inside the `GameEvents` class (e.g. after `onClientTick`):

```java
        private static Screen openCodex() {
            return Config.uiStyle() == 1 ? new BookCodexScreen() : new CodexScreen();
        }
```

- [ ] **Step 2: Compile**

Run: `./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Full build**

Run: `./gradlew build`
Expected: `BUILD SUCCESSFUL`, jar produced under `build/libs/`.

- [ ] **Step 4: Manual end-to-end verification**

In a dev client (`./gradlew runClient`):
1. Leave config default (or set `uiStyle = 0` in `run/config/nomorespellbooks-client.toml`). Open the codex → Tensura UI. Exercise all tabs, search, +/-, Install, Remove, Learn, Unlearn, drag-reorder.
2. Stop, set `uiStyle = 1`, restart. Open the codex → book UI on the vanilla book texture. Confirm: tabs switch, search filters + resets to page 1, page-turn arrows appear only when there are more/prev pages and navigate correctly, page indicator is right, every row action works, and drag-reorder works within the visible page.
3. Set `uiStyle` to an out-of-range value by hand (e.g. `5`) — Forge clamps to the defined range on load; confirm the client still opens a codex without error (falls back to default).
4. Nudge the book pixel offsets (`cx/cy/cw/tabY/searchY`, page-button positions) if any element overlaps the book art.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/nms/nomorespellbooks/client/NmsClient.java
git commit -m "feat: open codex screen based on uiStyle config"
```

---

## Self-Review Notes

- **Spec coverage:** config int + comments (Task 1), CLIENT registration (Task 1), shared controller (Task 2), Tensura unchanged (Task 2), book screen with tabs/search/paginated rows/page buttons/reorder-in-page (Task 3), screen selection + fallback (Tasks 1 & 4), manual verification (Tasks 2 & 4). All spec sections mapped.
- **Fallback:** `defineInRange("uiStyle", 0, 0, 1)` means Forge already rejects/clamps out-of-range file values on load; `Config.uiStyle()` adds a second guard returning `0` for anything unexpected. Consistent with the spec's "bad edit never breaks the UI".
- **Type consistency:** `CodexController.Tab`/`Row` names and the action signatures (`install/uninstall/setLevel/learn/unlearn/applyReorder`) are identical across Tasks 2, 3, 4.
