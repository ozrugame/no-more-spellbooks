package com.nms.nomorespellbooks.mixin;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * Honors the hard requirement that an installed-spell cast be treated <em>as if cast through a
 * spellbook</em> and resolve to a real spellbook {@link ItemStack}, so other Iron's addons that gate
 * their spells on "must be cast from a spellbook / equipment" are satisfied.
 *
 * <h2>The problem (decompiled against irons_spellbooks-1.21.1-3.16.1)</h2>
 *
 * <p>{@code Utils.serverSideInitiateCast} (the keybind cast path) calls
 * {@code spell.attemptInitiateCast(ItemStack.EMPTY, level, world, player, option.getCastSource(),
 * true, option.slot)} — it passes {@code ItemStack.EMPTY} as the casting item for ALL keybind casts,
 * even a genuine worn spellbook. {@code AbstractSpell#attemptInitiateCast} then stores that stack via
 * {@code MagicData.setPlayerCastingItem(stack)}. Result: {@code MagicData.getPlayerCastingItem()} is
 * EMPTY during a keybind cast, so any addon inspecting it for a real {@code SpellBook} item would see
 * nothing.</p>
 *
 * <h2>The fix</h2>
 *
 * <p>{@code @ModifyVariable} the {@code stack} parameter of {@code attemptInitiateCast}. When the cast
 * is a SPELLBOOK-source cast whose stack is empty (the installed-spell keybind case) AND the player
 * actually has installed spells, we substitute a freshly built virtual spellbook so
 * {@code getPlayerCastingItem()} returns a real, correctly-populated {@code SpellBook} stack tagged
 * {@code CastSource.SPELLBOOK}.</p>
 *
 * <p>We deliberately do NOT touch a non-empty incoming stack (e.g. a real held spellbook or casting
 * implement cast through {@code ServerPlayerEvents#onUseItem}), preserving coexistence. We also skip
 * non-SPELLBOOK sources (SCROLL/SWORD/etc.). The virtual book is rebuilt on demand from the live
 * installed loadout — no stale cache. Server-authoritative: this method early-returns on the client
 * ({@code level.isClientSide}); we still gate on {@code !level.isClientSide} so the substitution only
 * ever materializes server side, where {@code installedSpellData} reads the authoritative attachment.</p>
 *
 * <p>Targets: {@code io.redspace.ironsspellbooks.api.spells.AbstractSpell#attemptInitiateCast(
 * ItemStack, int, Level, Player, CastSource, boolean, String)} — argument 0 ({@code stack}).</p>
 */
@Mixin(AbstractSpell.class)
public abstract class AbstractSpellAttemptCastMixin {

    // @ModifyVariable with argsOnly capture: the FIRST handler param is the variable being modified
    // (the ItemStack at arg index 1), followed by the FULL method argument list. The variable and the
    // first captured arg ("stackArg") are the same ItemStack here.
    @ModifyVariable(method = "attemptInitiateCast", at = @At("HEAD"), argsOnly = true, index = 1)
    private ItemStack nms$supplyVirtualSpellbook(
            ItemStack value,
            ItemStack stackArg,
            int spellLevel,
            Level level,
            Player player,
            CastSource castSource,
            boolean triggerCooldown,
            String castingEquipmentSlot) {

        // Only the synthetic installed-spell keybind path: SPELLBOOK source, empty stack, server side.
        if (castSource != CastSource.SPELLBOOK || !value.isEmpty() || level.isClientSide || player == null) {
            return value;
        }
        // If a real worn spellbook exists in the curio slot, leave EMPTY as Iron's normally would
        // for that path — the worn book is what other systems can resolve from the curio slot.
        if (Utils.getPlayerSpellbookStack(player) != null) {
            return value;
        }
        List<SpellData> installed = IronsSpellsBridge.installedSpellData(player);
        if (installed.isEmpty()) {
            return value;
        }
        return IronsSpellsBridge.buildVirtualSpellbook(installed);
    }
}
