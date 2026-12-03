package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.data.SpellTask;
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
        controller.restoreTab(keep);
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

        Tab[] tabs = CodexController.visibleTabs();
        if (controller.tab() == Tab.TEACH && tabs.length == 3) controller.tab(Tab.INSTALLED);
        int tabW = (WIN_W - pad * 2 - 4 * (tabs.length - 1)) / tabs.length;

        tabButtons.clear();
        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            tabButtons.add(addRenderableWidget(new PanelButton(left + pad + (tabW + 4) * i, tabY, tabW, tabH,
                Component.literal(CodexController.tabLabel(tab)), () -> switchTab(tab))));
        }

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
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabButtons.size() && i < tabs.length; i++) {
            tabButtons.get(i).selected(controller.tab() == tabs[i]);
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
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx >= listX && mx <= listX + listW && my >= listY && my <= listY + listH) {
            this.scroll = clampScroll(this.scroll - (int) (dy * ROW_H));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);

        Palette.panel(g, left, top, WIN_W, WIN_H);
        g.fill(left + 1, top + 1, left + WIN_W - 1, top + 16, Palette.INNER_FILL);
        g.drawCenteredString(this.font, this.title, left + WIN_W / 2, top + 5, Palette.TEXT_HEADER);

        // Loadout usage against the nmsMaxInstalledSpells game rule (hidden when unlimited).
        int cap = NmsClientData.maxInstalled;
        if (cap > 0) {
            String usage = NmsClientData.INSTALLED.size() + "/" + cap;
            g.drawString(this.font, usage, left + WIN_W - 6 - this.font.width(usage), top + 5,
                NmsClientData.INSTALLED.size() >= cap ? Palette.DISABLED : Palette.TEXT_SECOND, false);
        }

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
        int nameColour = row.locked() ? Palette.DISABLED : Palette.TEXT_HEADER;
        g.drawString(this.font, row.name(), textX, y + 3, nameColour, false);

        SpellTask task = CodexController.taskFor(row, controller.tab());
        if (task != null) {
            renderProgress(g, textX, y + 13, controlsLeft(row, x, w) - textX - 4, task);
        } else {
            g.drawString(this.font, row.detail(), textX, y + 12, Palette.TEXT_SECOND, false);
        }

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

    /** Thin bar + remaining time, drawn in place of the detail line while a row is being researched. */
    private void renderProgress(GuiGraphics g, int x, int y, int w, SpellTask task) {
        String label = CodexController.formatTicks(task.ticksLeft()) + " left";
        int labelW = this.font.width(label) + 4;
        int barW = Math.max(8, w - labelW);
        int filled = (int) (barW * task.progress());
        g.fill(x, y, x + barW, y + 4, Palette.BTN_FILL_DISABLED);
        if (filled > 0) g.fill(x, y, x + filled, y + 4, Palette.TEXT_HEADER);
        Palette.outline(g, x, y, barW, 4, Palette.SUB_BORDER);
        g.drawString(this.font, label, x + barW + 4, y - 1, Palette.TEXT_SECOND, false);
    }

    private record Ctrl(int x, int y, int w, int h, String label, boolean enabled, Runnable action) {}

    /** Left edge of the control cluster, so the name/progress area knows where to stop. */
    private int controlsLeft(Row row, int x, int w) {
        int right = x + w - 2;
        if (CodexController.taskFor(row, controller.tab()) != null) {
            return right - (this.font.width("Cancel") + 8);
        }
        return switch (controller.tab()) {
            case INSTALLED -> right - (this.font.width("Remove") + 8) - 4 - 14 - 2 - 14;
            case LEARNED -> right - installLabelWidth(row) - 4 - (this.font.width("Unlearn") + 8);
            case LEARN -> right - (this.font.width(learnLabel(row)) + 10);
            case TEACH -> right - (this.font.width("Teach") + 8) - 4 - 14 - 2 - 14;
        };
    }

    private String learnLabel(Row row) {
        if (row.locked()) return "Locked";
        return row.ticks() > 0 ? "Learn " + CodexController.formatTicks(row.ticks()) : "Learn";
    }

    private String installLabel(Row row) {
        return row.ticks() > 0 ? "Install " + CodexController.formatTicks(row.ticks()) : "Install";
    }

    private int installLabelWidth(Row row) { return this.font.width(installLabel(row)) + 10; }

    private List<Ctrl> controlsFor(Row row, int x, int y, int w) {
        List<Ctrl> out = new ArrayList<>();
        int cy = y + (ROW_H - 14) / 2;
        int right = x + w - 2;

        // While this row is being researched the only sensible action is to abandon it.
        SpellTask task = CodexController.taskFor(row, controller.tab());
        if (task != null) {
            int cw = this.font.width("Cancel") + 8;
            out.add(new Ctrl(right - cw, cy, cw, 14, "Cancel", true, controller::cancelTask));
            return out;
        }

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
                String label = installLabel(row);
                int btnW = installLabelWidth(row);
                int btnX = right - btnW;
                // One task at a time: with research already running, a second Install would be refused.
                out.add(new Ctrl(btnX, cy, btnW, 14, label, !CodexController.busy(),
                    () -> controller.install(row.id(), lvl)));
                int unW = this.font.width("Unlearn") + 8;
                int unX = btnX - 4 - unW;
                out.add(new Ctrl(unX, cy, unW, 14, "Unlearn", true,
                    () -> controller.unlearn(row.id())));
            }
            case LEARN -> {
                String label = learnLabel(row);
                int btnW = this.font.width(label) + 10;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                boolean enabled = !row.locked() && !CodexController.busy();
                out.add(new Ctrl(btnX, cy, btnW, 14, label, enabled,
                    () -> controller.learn(slot, id, level)));
            }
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
        if (row.locked()) {
            lines.add(IronsSpellsBridge.lockedMessage(row.spell())
                .copy().withStyle(net.minecraft.ChatFormatting.RED));
        }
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
