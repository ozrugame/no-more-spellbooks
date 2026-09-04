package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.network.NmsNetwork;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The learner's accept/decline prompt for a teaching offer. Does not pause the game and closes
 * itself when the offer lapses, so an ignored offer never traps the player in a screen.
 */
public class TeachOfferScreen extends Screen {

    private static final int PANEL_W = 220;
    private static final int PANEL_H = 96;

    private final NmsPayloads.TeachOffer offer;

    public TeachOfferScreen(NmsPayloads.TeachOffer offer) {
        super(Component.translatable("screen.nomorespellbooks.teach_offer"));
        this.offer = offer;
    }

    private String spellName() {
        AbstractSpell spell = IronsSpellsBridge.spell(offer.spellId());
        if (spell == null) return offer.spellId().toString();
        try { return spell.getSpellName(); } catch (Throwable t) { return offer.spellId().toString(); }
    }

    @Override
    protected void init() {
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;
        int btnW = (PANEL_W - 24) / 2;
        int btnY = top + PANEL_H - 26;

        addRenderableWidget(Button.builder(
            Component.translatable("button.nomorespellbooks.accept"), b -> answer(true))
            .bounds(left + 8, btnY, btnW, 18).build());
        addRenderableWidget(Button.builder(
            Component.translatable("button.nomorespellbooks.decline"), b -> answer(false))
            .bounds(left + PANEL_W - 8 - btnW, btnY, btnW, 18).build());
    }

    private void answer(boolean accept) {
        NmsNetwork.toServer(new NmsPayloads.TeachAnswer(accept));
        NmsClientData.clearOffer();
        this.onClose();
    }

    @Override
    public void tick() {
        // The offer counts down in NmsClientData; when it lapses there is nothing left to answer.
        if (NmsClientData.pendingOffer == null) this.onClose();
    }

    /**
     * Escape (or any other path that closes this screen without a button press) must genuinely
     * dismiss the prompt: drop the local offer so the client tick handler does not reopen it next
     * tick. This sends no answer to the server — the offer there simply lapses on its own, which is
     * correct for a player who neither accepted nor declined.
     */
    @Override
    public void onClose() {
        NmsClientData.clearOffer();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;
        Palette.panel(g, left, top, PANEL_W, PANEL_H);

        g.drawCenteredString(this.font, this.title, left + PANEL_W / 2, top + 8, Palette.TEXT_HEADER);
        g.drawCenteredString(this.font, Component.translatable(
                "label.nomorespellbooks.teach_offer_line",
                offer.teacherName(), spellName(), offer.level()),
            left + PANEL_W / 2, top + 26, Palette.TEXT_HEADER);
        g.drawCenteredString(this.font, offer.ticks() > 0
                ? Component.translatable("label.nomorespellbooks.teach_offer_time",
                    CodexController.formatTicks(offer.ticks()))
                : Component.translatable("label.nomorespellbooks.teach_offer_instant"),
            left + PANEL_W / 2, top + 40, Palette.TEXT_SECOND);
        g.drawCenteredString(this.font, Component.translatable(
                "label.nomorespellbooks.teach_offer_expires",
                Math.max(0, NmsClientData.pendingOfferTicks / 20)),
            left + PANEL_W / 2, top + 54, Palette.TEXT_SECOND);

        super.render(g, mx, my, pt);
    }

    @Override public boolean isPauseScreen() { return false; }
}
