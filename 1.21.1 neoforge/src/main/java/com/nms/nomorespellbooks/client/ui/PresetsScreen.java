package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.SpellPresets;
import com.nms.nomorespellbooks.logic.PresetRules;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Preset manager, opened from the Installed tab: each preset with its loadout as icons, and
 * Overwrite (with the current loadout; click twice), Rename and Delete (click twice). Rename with a
 * name already typed in the box uses it; otherwise it puts that preset's name in the box to edit and
 * becomes Apply. The box at the bottom also names a new preset saved from the current loadout.
 */
public class PresetsScreen extends Screen implements NmsRefreshable {

    private static final int PAD = 10;
    private static final int ROW_H = 20;
    private static final int ICON = 12;
    private static final int MAX_ICONS = 10;
    private static final int BTN_H = 16;

    private final Screen codex;
    private final CodexController controller;

    private int x, y, w, h;
    private EditBox nameBox;
    private String nameValue;
    /** Index whose Delete was clicked once and now asks for confirmation, or -1. */
    private int armedDelete = -1;
    /** Index whose Overwrite was clicked once and now asks for confirmation, or -1. */
    private int armedOverwrite = -1;
    /** Index whose name is in the box being edited (its Rename reads Apply), or -1. */
    private int renaming = -1;
    /** Focus the name box once the click that started a rename is done (the click focuses its button). */
    private boolean focusNameBox;

    public PresetsScreen(Screen codex, CodexController controller) {
        super(Component.translatable("label.nomorespellbooks.presets"));
        this.codex = codex;
        this.controller = controller;
    }

    private void back() { if (this.minecraft != null) this.minecraft.setScreen(codex); }

    @Override
    public void nmsRefresh() {
        if (codex instanceof NmsRefreshable r) r.nmsRefresh();
        armedDelete = -1;
        armedOverwrite = -1;
        renaming = -1;
        this.rebuildWidgets();
    }

    private String typedName() { return nameBox == null ? "" : nameBox.getValue().trim(); }

    @Override
    protected void init() {
        List<SpellPresets.Preset> presets = CodexController.presets();
        boolean busy = CodexController.locked() || (NmsClientData.task != null && NmsClientData.task.isSwap());
        boolean hasLoadout = !NmsClientData.INSTALLED.isEmpty();

        int buttonsW = Math.max(width("label.nomorespellbooks.preset_overwrite"), width("label.nomorespellbooks.preset_overwrite_confirm"))
            + Math.max(width("label.nomorespellbooks.preset_rename"), width("label.nomorespellbooks.preset_rename_apply"))
            + width("label.nomorespellbooks.preset_delete_confirm") + 3 * 16 + 8;
        int nameW = 80;
        for (SpellPresets.Preset p : presets) nameW = Math.max(nameW, this.font.width(p.name()) + 6);
        w = Math.min(this.width - 20, PAD * 2 + nameW + MAX_ICONS * (ICON + 1) + 6 + buttonsW);
        h = 24 + Math.max(1, presets.size()) * ROW_H + 8 + BTN_H + 8 + BTN_H + PAD;
        x = (this.width - w) / 2;
        y = Math.max(4, (this.height - h) / 2);

        int by = y + 24;
        for (int i = 0; i < presets.size(); i++) {
            final int index = i;
            int bx = x + w - PAD;
            int rowY = by + i * ROW_H + (ROW_H - BTN_H) / 2;
            Component delLabel = Component.translatable(armedDelete == i
                ? "label.nomorespellbooks.preset_delete_confirm" : "label.nomorespellbooks.preset_delete");
            bx -= this.font.width(delLabel) + 12;
            AbstractButton del = PopupTheme.button(bx, rowY, this.font.width(delLabel) + 12, BTN_H, delLabel, () -> {
                if (armedDelete == index) { armedDelete = -1; controller.deletePreset(index); }
                else { armedDelete = index; armedOverwrite = -1; this.rebuildWidgets(); }
            });
            del.active = !busy;
            addRenderableWidget(del);
            Component ren = Component.translatable(renaming == i
                ? "label.nomorespellbooks.preset_rename_apply" : "label.nomorespellbooks.preset_rename");
            bx -= this.font.width(ren) + 12 + 4;
            AbstractButton rename = PopupTheme.button(bx, rowY, this.font.width(ren) + 12, BTN_H, ren, () -> {
                if (renaming == index || (renaming < 0 && nameValue != null)) {
                    controller.renamePreset(index, typedName());
                    renaming = -1;
                    nameValue = null;
                } else {
                    // Nothing typed yet: put this preset's name in the box to edit instead of
                    // renaming it to the box's "Preset N" placeholder.
                    renaming = index;
                    nameValue = presets.get(index).name();
                    focusNameBox = true;
                    this.rebuildWidgets();
                }
            });
            rename.active = !busy;
            addRenderableWidget(rename);
            Component over = Component.translatable(armedOverwrite == i
                ? "label.nomorespellbooks.preset_overwrite_confirm" : "label.nomorespellbooks.preset_overwrite");
            bx -= this.font.width(over) + 12 + 4;
            AbstractButton overwrite = PopupTheme.button(bx, rowY, this.font.width(over) + 12, BTN_H, over, () -> {
                if (armedOverwrite == index) { armedOverwrite = -1; controller.savePreset(index, presets.get(index).name()); }
                else { armedOverwrite = index; armedDelete = -1; this.rebuildWidgets(); }
            });
            overwrite.active = !busy && hasLoadout;
            addRenderableWidget(overwrite);
        }

        int boxY = y + h - PAD - BTN_H - 8 - BTN_H;
        nameBox = PopupTheme.editBox(this.font, x + PAD + 1, boxY + 3, w - PAD * 2 - 2, BTN_H - 4,
            Component.translatable("label.nomorespellbooks.preset_name"));
        nameBox.setMaxLength(PresetRules.MAX_NAME);
        nameBox.setBordered(false);
        nameBox.setTextColor(PopupTheme.header());
        nameBox.setValue(nameValue != null ? nameValue : PresetRules.defaultName(presets.size()));
        nameBox.setResponder(v -> nameValue = v);
        addRenderableWidget(nameBox);

        int bottomY = y + h - PAD - BTN_H;
        Component save = Component.translatable("label.nomorespellbooks.preset_save_new");
        AbstractButton saveNew = PopupTheme.button(x + PAD, bottomY, this.font.width(save) + 16, BTN_H, save, () -> {
            controller.savePreset(-1, typedName());
            nameValue = null;
            renaming = -1;
        });
        saveNew.active = !busy && hasLoadout && presets.size() < PresetRules.MAX_PRESETS;
        addRenderableWidget(saveNew);
        Component backLabel = CommonComponents.GUI_BACK;
        addRenderableWidget(PopupTheme.button(x + w - PAD - this.font.width(backLabel) - 16, bottomY,
            this.font.width(backLabel) + 16, BTN_H, backLabel, this::back));
    }

    private int width(String key) { return this.font.width(Component.translatable(key)); }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (focusNameBox) {
            focusNameBox = false;
            this.setFocused(nameBox);
        }
        return handled;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);
        PopupTheme.panel(g, x, y, w, h);
        PopupTheme.centered(g, this.font, this.title, x + w / 2, y + 8, PopupTheme.header());
        boolean shadow = !PopupTheme.book();
        List<SpellPresets.Preset> presets = CodexController.presets();
        int by = y + 24;
        if (presets.isEmpty()) {
            g.drawString(this.font, Component.translatable("label.nomorespellbooks.presets_empty"),
                x + PAD, by + (ROW_H - this.font.lineHeight) / 2 + 1, PopupTheme.second(), shadow);
        }
        for (int i = 0; i < presets.size(); i++) {
            SpellPresets.Preset p = presets.get(i);
            int rowY = by + i * ROW_H;
            int colour = i == CodexController.activePreset() ? PopupTheme.header() : PopupTheme.second();
            g.drawString(this.font, p.name(), x + PAD, rowY + (ROW_H - this.font.lineHeight) / 2 + 1, colour, shadow);
            int ix = x + PAD + this.font.width(p.name()) + 6;
            int shown = 0;
            for (InstalledEntry e : p.entries()) {
                if (shown == MAX_ICONS) {
                    g.drawString(this.font, "+" + (p.entries().size() - MAX_ICONS), ix, rowY + 6, PopupTheme.second(), shadow);
                    break;
                }
                AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
                try {
                    ResourceLocation icon = spell == null ? null : spell.getSpellIconResource();
                    if (icon != null) g.blit(icon, ix, rowY + (ROW_H - ICON) / 2, 0f, 0f, ICON, ICON, ICON, ICON);
                } catch (Throwable ignored) {}
                ix += ICON + 1;
                shown++;
            }
        }
        int boxY = y + h - PAD - BTN_H - 8 - BTN_H;
        g.fill(x + PAD - 1, boxY, x + w - PAD + 1, boxY + BTN_H, PopupTheme.book() ? 0x22000000 : 0xF0102A44);
        for (var widget : this.renderables) widget.render(g, mx, my, pt);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int mods) {
        if (key == 256) { this.onClose(); return true; }
        if (nameBox != null && nameBox.isFocused() && nameBox.keyPressed(key, scancode, mods)) return true;
        return super.keyPressed(key, scancode, mods);
    }

    @Override
    public void onClose() { back(); }

    @Override public boolean isPauseScreen() { return false; }
}
