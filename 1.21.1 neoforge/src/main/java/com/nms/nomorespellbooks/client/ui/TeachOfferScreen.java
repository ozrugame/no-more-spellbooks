package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import com.nms.nomorespellbooks.logic.PopupLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The learner's accept/decline prompt for a teaching offer. Does not pause the game and closes
 * itself when the offer lapses, so an ignored offer never traps the player in a screen.
 *
 * <p>The panel is as wide as its longest line (long player and spell names included); on a screen
 * too narrow for that, lines wrap and the panel grows taller instead of spilling past its edge.</p>
 */
public class TeachOfferScreen extends Screen {

    private static final int MIN_W = 220;
    private static final int PAD = 10;
    private static final int SCREEN_MARGIN = 20;
    private static final int TITLE_Y = 8;
    private static final int LINE_H = 14;
    private static final int BTN_H = 18;
    private static final int BOTTOM_PAD = 8;

    private int panelX, panelY, panelW, panelH;
    private List<FormattedCharSequence> titleLines = List.of();
    private List<FormattedCharSequence> offerLines = List.of();
    private List<FormattedCharSequence> timeLines = List.of();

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

    private Component offerLine() {
        return Component.translatable("label.nomorespellbooks.teach_offer_line",
            offer.teacherName(), spellName(), offer.level());
    }

    private Component timeLine() {
        return offer.ticks() > 0
            ? Component.translatable("label.nomorespellbooks.teach_offer_time",
                CodexController.formatTicks(offer.ticks()))
            : Component.translatable("label.nomorespellbooks.teach_offer_instant");
    }

    /** Live countdown; only ever gets shorter, so its width at init is the widest it will be. */
    private Component expiresLine() {
        return Component.translatable("label.nomorespellbooks.teach_offer_expires",
            Math.max(0, NmsClientData.pendingOfferTicks / 20));
    }

    @Override
    protected void init() {
        int contentW = Math.max(Math.max(this.font.width(this.title), this.font.width(offerLine())),
            Math.max(this.font.width(timeLine()), this.font.width(expiresLine())));
        panelW = PopupLayout.fitWidth(contentW, PAD, MIN_W, this.width, SCREEN_MARGIN);
        int textW = panelW - 2 * PAD;
        titleLines = this.font.split(this.title, textW);
        offerLines = this.font.split(offerLine(), textW);
        timeLines = this.font.split(timeLine(), textW);

        // Title, a gap, then the body lines (offer, time, and the one-line countdown), then buttons.
        int bodyTop = TITLE_Y + titleLines.size() * LINE_H + 4;
        int bodyLines = offerLines.size() + timeLines.size() + 1;
        int btnOffset = bodyTop + bodyLines * LINE_H + 2;
        panelH = btnOffset + BTN_H + BOTTOM_PAD;
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int btnW = (panelW - 2 * PAD - 8) / 2;
        int btnY = panelY + btnOffset;
        addRenderableWidget(PopupTheme.button(panelX + PAD, btnY, btnW, BTN_H,
            Component.translatable("button.nomorespellbooks.accept"), () -> answer(true)));
        addRenderableWidget(PopupTheme.button(panelX + panelW - PAD - btnW, btnY, btnW, BTN_H,
            Component.translatable("button.nomorespellbooks.decline"), () -> answer(false)));
    }

    private void answer(boolean accept) {
        PacketDistributor.sendToServer(new NmsPayloads.TeachAnswer(accept));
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
        this.renderBackground(g, mx, my, pt);
        PopupTheme.panel(g, panelX, panelY, panelW, panelH);

        int cx = panelX + panelW / 2;
        int y = panelY + TITLE_Y;
        for (FormattedCharSequence line : titleLines) {
            PopupTheme.centered(g, this.font, line, cx, y, PopupTheme.header());
            y += LINE_H;
        }
        y += 4;
        for (FormattedCharSequence line : offerLines) {
            PopupTheme.centered(g, this.font, line, cx, y, PopupTheme.header());
            y += LINE_H;
        }
        for (FormattedCharSequence line : timeLines) {
            PopupTheme.centered(g, this.font, line, cx, y, PopupTheme.second());
            y += LINE_H;
        }
        PopupTheme.centered(g, this.font, expiresLine(), cx, y, PopupTheme.second());

        // Widgets drawn directly: super.render would draw the background a second time.
        for (var w : this.renderables) w.render(g, mx, my, pt);
    }

    @Override public boolean isPauseScreen() { return false; }
}
