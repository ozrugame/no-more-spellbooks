package com.nms.nomorespellbooks.mixin.compat;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.NmsAttachments;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Pseudo-mixin (the target class only exists when the {@code incantation} / {@code voicespells} addon is
 * installed). Makes incantation's equipped-spellbook lookup fall back to our virtual spellbook for any
 * spell the player has installed but which incantation could not resolve from a "real" equipped spellbook.
 *
 * <p>Target (decompiled, remap = false because it is another mod's class):
 * <pre>
 *   private static SpellCaster$SlotMatch findEquippedSpellbook(
 *       ServerPlayer player, Object spell, Class&lt;?&gt; spellbookMark,
 *       Method isContainer, Method getContainer, Method indexForSpell,
 *       Method getAtIndex, Method getLevel) throws ReflectiveOperationException;
 * </pre>
 * Returns {@code null} when no equipped curio spellbook contains {@code spell}; the cast flow then tries
 * hands/imbued and, if still null, aborts with {@code voicespells.cast.no_spellbook}. By returning a
 * non-null {@code SlotMatch} backed by our virtual book we let incantation cast installed spells.</p>
 *
 * <p>The handler param types intentionally mirror the target descriptor exactly
 * ({@code Class<?>} + five {@code Method}s) so Mixin's signature check accepts the injection.
 * {@code require = 0} / config {@code defaultRequire = 0} mean nothing fails if the class is absent.</p>
 */
@Mixin(targets = "com.niko.voicespells.spells.SpellCaster", remap = false)
public abstract class IncantationSpellCasterMixin {

    @Inject(
        method = "findEquippedSpellbook",
        at = @At("RETURN"),
        cancellable = true,
        remap = false,
        require = 0   // do not fail if the method/class isn't found
    )
    private static void nms$fallbackInstalled(ServerPlayer player, Object spell, Class<?> spellbookMark,
            Method isContainer, Method getContainer, Method indexForSpell, Method getAtIndex, Method getLevel,
            CallbackInfoReturnable<Object> cir) {
        if (cir.getReturnValue() != null) return;            // a real equipped spellbook was found
        if (!(spell instanceof AbstractSpell as)) return;
        ResourceLocation id = as.getSpellResource();
        // From here, incantation found NO real equipped spellbook for this spell (the failing path).
        var entry = NmsAttachments.installed(player).find(id);
        if (entry.isEmpty()) {
            NoMoreSpellbooks.LOG.info("incantation fallback: no real spellbook AND spell {} is NOT installed "
                + "-> incantation will report no_spellbook", id);
            return;
        }
        List<SpellData> installed = IronsSpellsBridge.installedSpellData(player);
        if (installed.isEmpty()) {
            NoMoreSpellbooks.LOG.info("incantation fallback: spell {} installed but installedSpellData empty "
                + "(spell unresolved/disabled server-side?)", id);
            return;
        }
        ItemStack book = IronsSpellsBridge.buildVirtualSpellbook(installed);
        try {
            Constructor<?> ctor = Class.forName("com.niko.voicespells.spells.SpellCaster$SlotMatch")
                .getDeclaredConstructor(ItemStack.class, String.class, int.class);
            ctor.setAccessible(true);
            Object match = ctor.newInstance(book, "spellbook", entry.get().level());
            cir.setReturnValue(match);
            NoMoreSpellbooks.LOG.info("incantation fallback: supplied virtual spellbook for installed spell {} lv {}",
                id, entry.get().level());
        } catch (Throwable t) {
            NoMoreSpellbooks.LOG.warn("incantation fallback FAILED to build SlotMatch for {}: {}", id, t.toString());
        }
    }
}
