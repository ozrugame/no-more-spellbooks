package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * A learn, install or teaching action a player is part-way through, when the world's game rules make
 * those actions take time. One task per player at a time: research is something you finish or
 * abandon, not something you queue.
 *
 * @param slot    for {@link Kind#LEARN}, the inventory slot the scroll was read from, so the task can
 *                be abandoned if the player gets rid of it mid-research; unused ({@code -1}) for
 *                installs and for both teaching kinds.
 * @param partner for {@link Kind#TEACH} and {@link Kind#STUDY}, the other player in the session;
 *                {@code null} for the solo kinds.
 */
public record SpellTask(Kind kind, ResourceLocation spellId, int level, int slot,
                        int ticksLeft, int totalTicks, @Nullable UUID partner) {

    /** Solo task: no partner. */
    public SpellTask(Kind kind, ResourceLocation spellId, int level, int slot,
                     int ticksLeft, int totalTicks) {
        this(kind, spellId, level, slot, ticksLeft, totalTicks, null);
    }

    public enum Kind implements StringRepresentable {
        LEARN("learn"), INSTALL("install"), TEACH("teach"), STUDY("study"),
        /** Swapping the whole loadout to a preset; {@code slot} is the preset's index. */
        SWAP("swap");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) { this.name = name; }

        @Override public String getSerializedName() { return name; }
    }

    public static final Codec<SpellTask> CODEC = RecordCodecBuilder.create(i -> i.group(
        Kind.CODEC.fieldOf("kind").forGetter(SpellTask::kind),
        ResourceLocation.CODEC.fieldOf("spell").forGetter(SpellTask::spellId),
        Codec.INT.fieldOf("level").forGetter(SpellTask::level),
        Codec.INT.optionalFieldOf("slot", -1).forGetter(SpellTask::slot),
        Codec.INT.fieldOf("ticks_left").forGetter(SpellTask::ticksLeft),
        Codec.INT.fieldOf("total_ticks").forGetter(SpellTask::totalTicks),
        UUIDUtil.STRING_CODEC.optionalFieldOf("partner")
            .forGetter(t -> Optional.ofNullable(t.partner()))
    ).apply(i, (kind, spell, level, slot, left, total, partner) ->
        new SpellTask(kind, spell, level, slot, left, total, partner.orElse(null))));

    /** True for the two halves of a teaching session, which are driven as a pair. */
    public boolean isSession() { return kind == Kind.TEACH || kind == Kind.STUDY; }

    /** A preset swap: {@code spellId} is a placeholder, not a spell. */
    public boolean isSwap() { return kind == Kind.SWAP; }

    public SpellTask withTicksLeft(int ticks) {
        return new SpellTask(kind, spellId, level, slot, Math.max(0, ticks), totalTicks, partner);
    }

    public boolean done() { return ticksLeft <= 0; }

    /** Completion fraction in {@code [0,1]}, for progress bars. */
    public float progress() {
        if (totalTicks <= 0) return 1f;
        return Math.max(0f, Math.min(1f, 1f - (float) ticksLeft / totalTicks));
    }
}
