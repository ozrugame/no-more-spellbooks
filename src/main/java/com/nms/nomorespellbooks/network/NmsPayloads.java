package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.data.InstalledEntry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class NmsPayloads {
    private NmsPayloads() {}

    public record LearnSpell(int slot, ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<LearnSpell> TYPE = new Type<>(NoMoreSpellbooks.loc("learn"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LearnSpell> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LearnSpell::slot,
            ResourceLocation.STREAM_CODEC, LearnSpell::spellId,
            ByteBufCodecs.VAR_INT, LearnSpell::level, LearnSpell::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record InstallSpell(ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<InstallSpell> TYPE = new Type<>(NoMoreSpellbooks.loc("install"));
        public static final StreamCodec<RegistryFriendlyByteBuf, InstallSpell> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, InstallSpell::spellId,
            ByteBufCodecs.VAR_INT, InstallSpell::level, InstallSpell::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SetLevel(ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<SetLevel> TYPE = new Type<>(NoMoreSpellbooks.loc("set_level"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetLevel> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, SetLevel::spellId,
            ByteBufCodecs.VAR_INT, SetLevel::level, SetLevel::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Uninstall(ResourceLocation spellId) implements CustomPacketPayload {
        public static final Type<Uninstall> TYPE = new Type<>(NoMoreSpellbooks.loc("uninstall"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Uninstall> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, Uninstall::spellId, Uninstall::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record UnlearnSpell(ResourceLocation spellId) implements CustomPacketPayload {
        public static final Type<UnlearnSpell> TYPE = new Type<>(NoMoreSpellbooks.loc("unlearn"));
        public static final StreamCodec<RegistryFriendlyByteBuf, UnlearnSpell> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, UnlearnSpell::spellId, UnlearnSpell::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ReorderInstalled(List<ResourceLocation> order) implements CustomPacketPayload {
        public static final Type<ReorderInstalled> TYPE = new Type<>(NoMoreSpellbooks.loc("reorder_installed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReorderInstalled> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), ReorderInstalled::order, ReorderInstalled::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SyncLearned(Map<ResourceLocation, Integer> levels) implements CustomPacketPayload {
        public static final Type<SyncLearned> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_learned"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncLearned> CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.VAR_INT),
            SyncLearned::levels, SyncLearned::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SyncInstalled(List<InstalledEntry> entries) implements CustomPacketPayload {
        public static final Type<SyncInstalled> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_installed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncInstalled> CODEC = StreamCodec.composite(
            InstalledEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), SyncInstalled::entries, SyncInstalled::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
