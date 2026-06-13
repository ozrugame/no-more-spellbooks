package com.nms.nomorespellbooks.mixin;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Injects the player's installed-spell loadout into Iron's {@link SpellSelectionManager} so installed
 * spells appear in the spell wheel / HUD and cast through Iron's normal selection-and-cast system
 * WITHOUT requiring a spellbook to be held or equipped.
 *
 * <h2>Why this works (decompiled against irons_spellbooks-1.21.1-3.16.1)</h2>
 *
 * <p><b>Injection point.</b> {@code SpellSelectionManager#init(Player)} ends by calling
 * {@code initItem(stack, slotString)} for every armor slot, both hands, and every curio (incl. the
 * curio spellbook slot), then posts {@code SpellSelectionEvent}. We {@code @Inject} at {@code TAIL}
 * — after Iron's has populated all native options but BEFORE the constructor's "pick default
 * selection" fallback runs — and push our virtual book through Iron's own {@code initItem} via
 * {@link SpellSelectionManagerInvoker}. This makes our spells obey the same merge rules
 * ({@code addOrMergeSelectionOption}: identical spell keeps the higher level) as native ones, so
 * installed spells coexist with a real held/worn spellbook.</p>
 *
 * <p><b>Slot string &rarr; {@code CastSource.SPELLBOOK}.</b> {@code SelectionOption#getCastSource()}
 * is exactly: {@code this.slot.startsWith(Curios.SPELLBOOK_SLOT) ? SPELLBOOK : SWORD}, and
 * {@code Curios.SPELLBOOK_SLOT == "spellbook"}. We therefore use the slot string
 * {@link #NMS_SLOT} = {@code "spellbook_nms"}: it {@code startsWith("spellbook")} (so casting yields
 * {@code CastSource.SPELLBOOK}, satisfying addons that gate on spellbook/equipment source) yet is
 * distinct from the real curio slot {@code "spellbook"} (index 0), so we never clobber a worn
 * spellbook's identity.</p>
 *
 * <p><b>Cast resolution.</b> The keybind cast path is {@code CastPacket.handle} &rarr;
 * {@code Utils.serverSideInitiateCast}, which rebuilds a {@code SpellSelectionManager} (so this very
 * mixin runs server-side too), reads {@code getSelection()}, and calls
 * {@code spell.attemptInitiateCast(ItemStack.EMPTY, level, ..., option.getCastSource(), true,
 * option.slot)}. Crucially Iron's NEVER re-resolves the slot string back to an {@code ItemStack} on
 * this path — it passes {@code ItemStack.EMPTY} for ALL keybind casts (even a real worn spellbook).
 * So a synthetic slot cannot point at the wrong/empty equipment item; the cast resolves purely from
 * {@code CastSource} + the slot string, both of which we control. (See
 * {@code AbstractSpellAttemptCastMixin} for honoring the "real spellbook ItemStack" requirement.)</p>
 *
 * <p><b>No tier clamping.</b> {@code initItem} iterates {@code spellContainer.getActiveSpells()} with
 * no cap, and {@code SpellContainer} is sized entirely by its own {@code maxSpells} field (set via
 * {@code ISpellContainer.create(size, true, false)} in {@code buildVirtualSpellbook}) — the
 * {@code SpellBook} item tier does not clamp it. Installed counts are therefore unlimited.</p>
 *
 * <p>Runs on BOTH sides (registered under {@code mixins}, not {@code client}): client side to render
 * the wheel, server side because {@code serverSideInitiateCast} builds its own manager.
 * {@code installedSpellData} is side-aware (client reads the synced {@code NmsClientData}).</p>
 */
@Mixin(SpellSelectionManager.class)
public abstract class SpellSelectionManagerMixin {

    /** Must start with {@code Curios.SPELLBOOK_SLOT} ("spellbook") to yield CastSource.SPELLBOOK,
     *  yet differ from it so we don't collide with a real worn spellbook curio. */
    private static final String NMS_SLOT = "spellbook_nms";

    @Inject(method = "init", at = @At("TAIL"))
    private void nms$injectInstalled(Player player, CallbackInfo ci) {
        if (player == null) return;
        List<SpellData> installed = IronsSpellsBridge.installedSpellData(player);
        if (installed.isEmpty()) return;
        ItemStack virtual = IronsSpellsBridge.buildVirtualSpellbook(installed);
        ((SpellSelectionManagerInvoker) (Object) this).nms$callInitItem(virtual, NMS_SLOT);
    }
}
