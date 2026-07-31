package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/**
 * A learn or install action a player is part-way through, when the world's game rules make those
 * actions take time. One task per player at a time: research is something you finish or abandon, not
 * something you queue.
 *
 * @param slot for {@link Kind#LEARN}, the inventory slot the scroll was read from, so the task can be
 *             abandoned if the player gets rid of it mid-research; unused ({@code -1}) for installs.
 */
public record SpellTask(Kind kind, ResourceLocation spellId, int level, int slot,
                        int ticksLeft, int totalTicks) {

    public enum Kind implements StringRepresentable {
        LEARN("learn"), INSTALL("install");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.BYTE.map(
            b -> values()[Math.floorMod(b, values().length)], k -> (byte) k.ordinal());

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
        Codec.INT.fieldOf("total_ticks").forGetter(SpellTask::totalTicks)
    ).apply(i, SpellTask::new));

    /**
     * Network form. {@code ByteBufCodecs.INT} rather than {@code VAR_INT} for {@code slot}, which is
     * {@code -1} for an install and would cost five bytes as a VarInt.
     */
    public static final StreamCodec<ByteBuf, SpellTask> STREAM_CODEC = StreamCodec.composite(
        Kind.STREAM_CODEC, SpellTask::kind,
        ResourceLocation.STREAM_CODEC, SpellTask::spellId,
        ByteBufCodecs.VAR_INT, SpellTask::level,
        ByteBufCodecs.INT, SpellTask::slot,
        ByteBufCodecs.VAR_INT, SpellTask::ticksLeft,
        ByteBufCodecs.VAR_INT, SpellTask::totalTicks,
        SpellTask::new);

    public SpellTask withTicksLeft(int ticks) {
        return new SpellTask(kind, spellId, level, slot, Math.max(0, ticks), totalTicks);
    }

    public boolean done() { return ticksLeft <= 0; }

    /** Completion fraction in {@code [0,1]}, for progress bars. */
    public float progress() {
        if (totalTicks <= 0) return 1f;
        return Math.max(0f, Math.min(1f, 1f - (float) ticksLeft / totalTicks));
    }
}
