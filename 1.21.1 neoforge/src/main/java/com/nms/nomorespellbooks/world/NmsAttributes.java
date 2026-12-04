package com.nms.nomorespellbooks.world;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * {@code nomorespellbooks:spell_slots}: how many spell slots a player has while slots are enabled in
 * the config. Items, curios, effects and {@code /attribute} can change it during play; the base is set
 * once per player from {@code defaultSpellSlots} on their first join.
 */
public final class NmsAttributes {
    private NmsAttributes() {}

    public static final DeferredRegister<Attribute> ATTRIBUTES =
        DeferredRegister.create(Registries.ATTRIBUTE, NoMoreSpellbooks.MODID);

    public static final DeferredHolder<Attribute, Attribute> SPELL_SLOTS = ATTRIBUTES.register("spell_slots",
        () -> new RangedAttribute("attribute.nomorespellbooks.spell_slots", 0, 0, 1024).setSyncable(true));

    public static void onAttributeModify(EntityAttributeModificationEvent e) {
        e.add(EntityType.PLAYER, SPELL_SLOTS);
    }
}
