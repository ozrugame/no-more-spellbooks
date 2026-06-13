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

public class CodexScreen extends Screen implements NmsRefreshable {
    public CodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    @Override public void nmsRefresh() { this.rebuildWidgets(); }

    /** A drawn installed row: label text + the y position to render it at (rebuilt each init). */
    private record InstalledRow(String label, int y) {}

    private final List<InstalledRow> installedRows = new ArrayList<>();

    @Override
    protected void init() {
        installedRows.clear();
        int x = this.width / 2;
        addRenderableWidget(Button.builder(Component.translatable("button.nomorespellbooks.learn"),
            b -> this.minecraft.setScreen(new LearnScreen(this)))
            .bounds(x - 100, 24, 200, 20).build());

        int y = 56;
        for (InstalledEntry e : NmsClientData.INSTALLED) {
            AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
            if (spell == null) continue;
            final ResourceLocation id = e.spellId();
            int cap = NmsClientData.LEARNED.getOrDefault(id, 0);
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int spellMax = IronsSpellsBridge.spellMax(spell);

            addRenderableWidget(Button.builder(Component.literal("-"),
                b -> send(new NmsPayloads.SetLevel(id, InstallRules.clampLevel(e.level() - 1, min, spellMax, cap))))
                .bounds(x - 140, y, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal("+"),
                b -> send(new NmsPayloads.SetLevel(id, InstallRules.clampLevel(e.level() + 1, min, spellMax, cap))))
                .bounds(x + 120, y, 20, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("button.nomorespellbooks.uninstall"),
                b -> send(new NmsPayloads.Uninstall(id))).bounds(x + 144, y, 60, 20).build());
            // Record the spell name + current level / learned cap to be drawn between the steppers.
            installedRows.add(new InstalledRow(
                spell.getSpellName() + "  Lv " + e.level() + "/" + cap, y));
            y += 24;
        }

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
        // Draw each installed spell's name + level between the - / + steppers.
        int x = this.width / 2;
        for (InstalledRow row : installedRows) {
            g.drawString(this.font, row.label(), x - 114, row.y() + 6, 0xFFFFFF);
        }
    }

    @Override public boolean isPauseScreen() { return false; }
}
