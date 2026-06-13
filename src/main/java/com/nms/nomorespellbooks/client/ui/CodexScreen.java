package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Single Tensura-style RPG codex screen with three tabs (Installed / Learned / Learn), a search
 * box and a scrollable, scissor-clipped spell list. Rendering is fully procedural (panels drawn
 * with {@code fill}); spell icons are blitted from {@code AbstractSpell#getSpellIconResource()}.
 *
 * <p>All actions reuse the existing server-validated payloads and {@link InstallRules}; this class
 * only renders {@link NmsClientData}. It implements {@link NmsRefreshable} so a single action
 * refreshes the list as soon as the server sync arrives.</p>
 */
public class CodexScreen extends Screen implements NmsRefreshable {

    private enum Tab { INSTALLED, LEARNED, LEARN }

    // ---- window geometry (a centred ~320x200 window, computed in init) ----
    private static final int WIN_W = 320;
    private static final int WIN_H = 200;
    private static final int ROW_H = 22;
    private static final int ICON = 16;
    private static final int SCROLLBAR_W = 4;

    private int left, top;       // top-left of the window
    private int listX, listY;    // top-left of the scissored list well
    private int listW, listH;    // size of the list well

    private Tab tab = Tab.INSTALLED;
    private EditBox search;
    private int scroll = 0;      // pixels scrolled down

    /** Tab buttons kept so we can re-flag the selected one without a full rebuild. */
    private final List<PanelButton> tabButtons = new ArrayList<>();

    /** A flattened, filtered row ready to draw. Controls are hit-tested by index, not real widgets. */
    private record Row(ResourceLocation id, AbstractSpell spell, String name, String detail,
                       int level, int min, int max, int cap, int inventorySlot) {}

    private final List<Row> rows = new ArrayList<>();

    public CodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    @Override
    public void nmsRefresh() {
        // Preserve tab + search + scroll across a data sync.
        String text = search != null ? search.getValue() : "";
        Tab keep = tab;
        int keepScroll = scroll;
        this.rebuildWidgets();
        this.tab = keep;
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
        this.tab = t;
        this.scroll = 0;
        rebuildRows();
        syncTabSelection();
    }

    private void syncTabSelection() {
        if (tabButtons.size() == 3) {
            tabButtons.get(0).selected(tab == Tab.INSTALLED);
            tabButtons.get(1).selected(tab == Tab.LEARNED);
            tabButtons.get(2).selected(tab == Tab.LEARN);
        }
    }

    // ---- row building ---------------------------------------------------

    private void rebuildRows() {
        rows.clear();
        String q = search != null ? search.getValue().toLowerCase(Locale.ROOT).trim() : "";
        Player player = this.minecraft != null ? this.minecraft.player : null;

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

    // ---- scrolling ------------------------------------------------------

    private int contentHeight() { return rows.size() * ROW_H; }

    private int maxScroll() { return Math.max(0, contentHeight() - listH); }

    private int clampScroll(int s) { return Math.max(0, Math.min(s, maxScroll())); }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx >= listX && mx <= listX + listW && my >= listY && my <= listY + listH) {
            this.scroll = clampScroll(this.scroll - (int) (dy * ROW_H));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    // ---- rendering ------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);

        // Main window panel + title bar.
        Palette.panel(g, left, top, WIN_W, WIN_H);
        g.fill(left + 1, top + 1, left + WIN_W - 1, top + 16, Palette.INNER_FILL);
        g.drawCenteredString(this.font, this.title, left + WIN_W / 2, top + 5, Palette.TEXT_HEADER);

        // Search well.
        Palette.innerPanel(g, search.getX() - 1, search.getY() - 1, search.getWidth() + 2, search.getHeight() + 2);

        // List well.
        Palette.innerPanel(g, listX, listY, listW, listH);

        // Render the visible rows, clipped.
        int rowAreaW = listW - SCROLLBAR_W - 2;
        g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        for (int i = 0; i < rows.size(); i++) {
            int rowTop = listY + 1 + i * ROW_H - scroll;
            if (rowTop + ROW_H < listY || rowTop > listY + listH) continue; // off-screen
            renderRow(g, rows.get(i), listX + 1, rowTop, rowAreaW, mx, my);
        }
        g.disableScissor();

        // Scrollbar.
        renderScrollbar(g);

        // Tabs / search box / etc. are renderable widgets.
        for (var w : this.renderables) w.render(g, mx, my, pt);

        // Tooltip: school + rarity of a hovered row's spell.
        renderHoverTooltip(g, mx, my);
    }

    private void renderRow(GuiGraphics g, Row row, int x, int y, int w, int mx, int my) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + ROW_H
            && my >= listY && my <= listY + listH;
        if ((rows.indexOf(row) & 1) == 1) g.fill(x, y, x + w, y + ROW_H, Palette.ROW_ODD);
        if (hover) g.fill(x, y, x + w, y + ROW_H, Palette.ROW_HOVER);

        // Icon.
        int iconY = y + (ROW_H - ICON) / 2;
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) {
                g.blit(icon, x + 3, iconY, 0f, 0f, ICON, ICON, ICON, ICON);
            }
        } catch (Throwable ignored) {}

        // Name + detail.
        int textX = x + 3 + ICON + 4;
        g.drawString(this.font, row.name(), textX, y + 3, Palette.TEXT_HEADER, false);
        g.drawString(this.font, row.detail(), textX, y + 12, Palette.TEXT_SECOND, false);

        // Controls on the right (drawn; hit-tested in mouseClicked via controlRects).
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

    /** A drawn control rectangle inside a row, with the action it fires. */
    private record Ctrl(int x, int y, int w, int h, String label, boolean enabled, Runnable action) {}

    /** Build the control rects for a row at its current screen position. */
    private List<Ctrl> controlsFor(Row row, int x, int y, int w) {
        List<Ctrl> out = new ArrayList<>();
        int cy = y + (ROW_H - 14) / 2;
        int right = x + w - 2;
        switch (tab) {
            case INSTALLED -> {
                int effCap = InstallRules.effectiveCap(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                // Remove (rightmost)
                int remW = this.font.width("Remove") + 8;
                int remX = right - remW;
                out.add(new Ctrl(remX, cy, remW, 14, "Remove", true,
                    () -> send(new NmsPayloads.Uninstall(row.id()))));
                // + stepper
                int plusX = remX - 4 - 14;
                boolean canPlus = row.level() < effCap;
                out.add(new Ctrl(plusX, cy, 14, 14, "+", canPlus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() + 1, lo, row.max(), row.cap());
                    send(new NmsPayloads.SetLevel(row.id(), lvl));
                }));
                // - stepper
                int minusX = plusX - 2 - 14;
                boolean canMinus = row.level() > lo;
                out.add(new Ctrl(minusX, cy, 14, 14, "-", canMinus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() - 1, lo, row.max(), row.cap());
                    send(new NmsPayloads.SetLevel(row.id(), lvl));
                }));
            }
            case LEARNED -> {
                int lo = Math.max(1, row.min());
                int lvl = InstallRules.clampLevel(row.cap(), lo, row.max(), row.cap());
                int btnW = this.font.width("Install") + 10;
                int btnX = right - btnW;
                out.add(new Ctrl(btnX, cy, btnW, 14, "Install", true,
                    () -> send(new NmsPayloads.InstallSpell(row.id(), lvl))));
            }
            case LEARN -> {
                int btnW = this.font.width("Learn") + 10;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cy, btnW, 14, "Learn", true,
                    () -> send(new NmsPayloads.LearnSpell(slot, id, level))));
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
        if (idx < 0 || idx >= rows.size()) return;
        Row row = rows.get(idx);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.name()));
        try {
            var school = row.spell().getSchoolType();
            if (school != null) lines.add(school.getDisplayName().copy());
        } catch (Throwable ignored) {}
        try {
            var rarity = row.spell().getRarity(Math.max(1, row.level()));
            if (rarity != null) lines.add(rarity.getDisplayName());
        } catch (Throwable ignored) {}
        if (!lines.isEmpty()) {
            g.renderComponentTooltip(this.font, lines, mx, my);
        }
    }

    // ---- input ----------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // Let widgets (tabs, search box) handle their clicks first.
        if (super.mouseClicked(mx, my, button)) return true;

        if (button == 0 && mx >= listX && mx <= listX + listW && my >= listY && my <= listY + listH) {
            int rowAreaW = listW - SCROLLBAR_W - 2;
            for (int i = 0; i < rows.size(); i++) {
                int rowTop = listY + 1 + i * ROW_H - scroll;
                if (rowTop + ROW_H < listY || rowTop > listY + listH) continue;
                for (Ctrl c : controlsFor(rows.get(i), listX + 1, rowTop, rowAreaW)) {
                    if (c.enabled() && mx >= c.x() && mx <= c.x() + c.w()
                        && my >= c.y() && my <= c.y() + c.h()
                        && my >= listY && my <= listY + listH) {
                        c.action().run();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scancode, int mods) {
        // ESC closes; otherwise let the search box consume typing/navigation.
        if (key == 256) { this.onClose(); return true; }
        if (search != null && search.isFocused() && search.keyPressed(key, scancode, mods)) return true;
        return super.keyPressed(key, scancode, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (search != null && search.isFocused() && search.charTyped(c, mods)) return true;
        return super.charTyped(c, mods);
    }

    // ---- networking helper ---------------------------------------------

    private void send(CustomPacketPayload p) {
        PacketDistributor.sendToServer(p);
        // Optimistic rebuild; the authoritative refresh arrives via NmsClientData sync -> nmsRefresh().
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> {
            if (mc.screen == this) { rebuildRows(); this.scroll = clampScroll(this.scroll); }
        });
    }

    @Override public boolean isPauseScreen() { return false; }
}
