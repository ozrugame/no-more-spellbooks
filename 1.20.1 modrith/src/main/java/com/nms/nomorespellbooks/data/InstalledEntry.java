package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

public record InstalledEntry(ResourceLocation spellId, int level) {
    public static final Codec<InstalledEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
        ResourceLocation.CODEC.fieldOf("spell").forGetter(InstalledEntry::spellId),
        Codec.INT.fieldOf("level").forGetter(InstalledEntry::level)
    ).apply(i, InstalledEntry::new));
}
