package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public class LearnScreen extends Screen implements NmsRefreshable {
    private final Screen parent;
    public LearnScreen(Screen parent) {
        super(Component.translatable("screen.nomorespellbooks.learn"));
        this.parent = parent;
    }

    @Override public void nmsRefresh() { this.rebuildWidgets(); }

    @Override
    protected void init() {
        int x = this.width / 2, y = 40;
        Inventory inv = Minecraft.getInstance().player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            int learned = NmsClientData.LEARNED.getOrDefault(info.spellId(), 0);
            if (!InstallRules.isScrollLearnable(learned, info.level())) continue;
            final int fslot = slot;
            var spell = IronsSpellsBridge.spell(info.spellId());
            String name = spell != null ? spell.getSpellName() : info.spellId().toString();
            addRenderableWidget(Button.builder(
                Component.literal("Learn " + name + " (Lv " + info.level() + ")"),
                b -> { PacketDistributor.sendToServer(new NmsPayloads.LearnSpell(fslot, info.spellId(), info.level()));
                       this.minecraft.execute(this::rebuildWidgets); })
                .bounds(x - 150, y, 300, 20).build());
            y += 24;
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),
            b -> this.minecraft.setScreen(parent)).bounds(x - 100, this.height - 28, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
    }

    @Override public boolean isPauseScreen() { return false; }
}
