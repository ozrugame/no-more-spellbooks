package com.nms.nomorespellbooks.mixin;

import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes Iron's private {@code SpellSelectionManager#initItem(ItemStack, String)} so we can feed it
 * our virtual spellbook through Iron's own code path (instead of reaching into the private
 * {@code selectionOptionList}). Going through {@code initItem} means our spells obey the exact same
 * merge / spell-wheel / "highest level wins" rules as native spellbook spells.
 */
@Mixin(SpellSelectionManager.class)
public interface SpellSelectionManagerInvoker {
    @Invoker("initItem")
    void nms$callInitItem(ItemStack stack, String slot);
}
