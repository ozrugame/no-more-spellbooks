package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.SpellCosts;
import com.nms.nomorespellbooks.data.SpellPresets;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.data.SpellTimes;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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

    /** @param presetSwap the loadout was just replaced by a preset swap (the client then fixes Iron's selection) */
    public record SyncInstalled(List<InstalledEntry> entries, boolean presetSwap) implements CustomPacketPayload {
        public SyncInstalled(List<InstalledEntry> entries) { this(entries, false); }
        public static final Type<SyncInstalled> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_installed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncInstalled> CODEC = StreamCodec.composite(
            InstalledEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), SyncInstalled::entries,
            ByteBufCodecs.BOOL, SyncInstalled::presetSwap,
            SyncInstalled::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Abandon the in-progress learn/install task, forfeiting the elapsed research. */
    public record CancelTask() implements CustomPacketPayload {
        public static final Type<CancelTask> TYPE = new Type<>(NoMoreSpellbooks.loc("cancel_task"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CancelTask> CODEC =
            StreamCodec.unit(new CancelTask());
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * The player's in-progress task. {@code Optional} rather than a nullable field: {@code StreamCodec}
     * has no null handling and would fail to encode when no task is running, which is the common case.
     */
    public record SyncTask(Optional<SpellTask> task) implements CustomPacketPayload {
        public static final Type<SyncTask> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_task"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncTask> CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(SpellTask.STREAM_CODEC), SyncTask::task, SyncTask::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * The world's timing settings plus the datapack learn-time table, so the codex can price a
     * "Learn" before the player commits to it. Both live server side only (game rules and datapacks),
     * hence the explicit sync on login, on {@code /reload}, and on any {@code /gamerule} change.
     *
     * <p>Hand-written codec: {@code StreamCodec.composite} accepts at most six components on 1.21.1
     * and this record has more. Field order on the wire is the record's order.</p>
     */
    public record SyncSettings(boolean learnTakesTime, int learnBaseTicks, int learnTicksPerLevel,
                               boolean installTakesTime, int installTicks,
                               Map<ResourceLocation, SpellTimes.Entry> times,
                               boolean teachEnabled, int teachRange, boolean teachLocksCodex,
                               boolean slotsEnabled, Map<ResourceLocation, SpellCosts.Entry> costs,
                               boolean unlearnEnabled, boolean presetSwapTakesTime)
        implements CustomPacketPayload {
        public static final Type<SyncSettings> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_settings"));

        private static final StreamCodec<RegistryFriendlyByteBuf, Map<ResourceLocation, SpellTimes.Entry>> TIMES =
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, SpellTimes.Entry.STREAM_CODEC);
        private static final StreamCodec<RegistryFriendlyByteBuf, Map<ResourceLocation, SpellCosts.Entry>> COSTS =
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, SpellCosts.Entry.STREAM_CODEC.cast());

        public static final StreamCodec<RegistryFriendlyByteBuf, SyncSettings> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeBoolean(v.learnTakesTime());
                buf.writeVarInt(v.learnBaseTicks());
                buf.writeVarInt(v.learnTicksPerLevel());
                buf.writeBoolean(v.installTakesTime());
                buf.writeVarInt(v.installTicks());
                TIMES.encode(buf, v.times());
                buf.writeBoolean(v.teachEnabled());
                buf.writeVarInt(v.teachRange());
                buf.writeBoolean(v.teachLocksCodex());
                buf.writeBoolean(v.slotsEnabled());
                COSTS.encode(buf, v.costs());
                buf.writeBoolean(v.unlearnEnabled());
                buf.writeBoolean(v.presetSwapTakesTime());
            },
            buf -> new SyncSettings(
                buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readVarInt(),
                TIMES.decode(buf),
                buf.readBoolean(), buf.readVarInt(), buf.readBoolean(),
                buf.readBoolean(), COSTS.decode(buf), buf.readBoolean(), buf.readBoolean()));

        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: save the current loadout as a preset; {@code index} -1 adds a new one. */
    public record SavePreset(int index, String name) implements CustomPacketPayload {
        public static final Type<SavePreset> TYPE = new Type<>(NoMoreSpellbooks.loc("save_preset"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SavePreset> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(i -> i - 1, i -> i + 1), SavePreset::index,
            ByteBufCodecs.stringUtf8(64), SavePreset::name, SavePreset::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RenamePreset(int index, String name) implements CustomPacketPayload {
        public static final Type<RenamePreset> TYPE = new Type<>(NoMoreSpellbooks.loc("rename_preset"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RenamePreset> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RenamePreset::index,
            ByteBufCodecs.stringUtf8(64), RenamePreset::name, RenamePreset::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DeletePreset(int index) implements CustomPacketPayload {
        public static final Type<DeletePreset> TYPE = new Type<>(NoMoreSpellbooks.loc("delete_preset"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DeletePreset> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DeletePreset::index, DeletePreset::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move a preset up ({@code delta} -1) or down (+1). */
    public record MovePreset(int index, int delta) implements CustomPacketPayload {
        public static final Type<MovePreset> TYPE = new Type<>(NoMoreSpellbooks.loc("move_preset"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MovePreset> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MovePreset::index,
            ByteBufCodecs.INT, MovePreset::delta, MovePreset::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SwapPreset(int index) implements CustomPacketPayload {
        public static final Type<SwapPreset> TYPE = new Type<>(NoMoreSpellbooks.loc("swap_preset"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SwapPreset> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SwapPreset::index, SwapPreset::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the player's presets and which was swapped to last (-1 none). */
    public record SyncPresets(List<SpellPresets.Preset> presets, int active) implements CustomPacketPayload {
        public static final Type<SyncPresets> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_presets"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncPresets> CODEC = StreamCodec.composite(
            SpellPresets.Preset.STREAM_CODEC.apply(ByteBufCodecs.list()), SyncPresets::presets,
            ByteBufCodecs.INT, SyncPresets::active, SyncPresets::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: remember {@code level} as the chosen level for a learned spell. */
    public record SetChosenLevel(ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<SetChosenLevel> TYPE = new Type<>(NoMoreSpellbooks.loc("set_chosen_level"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetChosenLevel> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, SetChosenLevel::spellId,
            ByteBufCodecs.VAR_INT, SetChosenLevel::level,
            SetChosenLevel::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the player's chosen level per spell. */
    public record SyncChosenLevels(Map<ResourceLocation, Integer> levels) implements CustomPacketPayload {
        public static final Type<SyncChosenLevels> TYPE = new Type<>(NoMoreSpellbooks.loc("sync_chosen_levels"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncChosenLevels> CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.VAR_INT), SyncChosenLevels::levels,
            SyncChosenLevels::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Teacher → server: offer to teach {@code spellId} at {@code level} to the player {@code target}. */
    public record TeachRequest(UUID target, ResourceLocation spellId, int level) implements CustomPacketPayload {
        public static final Type<TeachRequest> TYPE = new Type<>(NoMoreSpellbooks.loc("teach_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TeachRequest> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, TeachRequest::target,
            ResourceLocation.STREAM_CODEC, TeachRequest::spellId,
            ByteBufCodecs.VAR_INT, TeachRequest::level, TeachRequest::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → learner: an offer waiting for an answer. {@code ticks} is the research it will cost. */
    public record TeachOffer(UUID teacher, String teacherName, ResourceLocation spellId,
                             int level, int ticks) implements CustomPacketPayload {
        public static final Type<TeachOffer> TYPE = new Type<>(NoMoreSpellbooks.loc("teach_offer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TeachOffer> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, TeachOffer::teacher,
            ByteBufCodecs.STRING_UTF8, TeachOffer::teacherName,
            ResourceLocation.STREAM_CODEC, TeachOffer::spellId,
            ByteBufCodecs.VAR_INT, TeachOffer::level,
            ByteBufCodecs.VAR_INT, TeachOffer::ticks, TeachOffer::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Learner → server: the answer to the pending offer. */
    public record TeachAnswer(boolean accept) implements CustomPacketPayload {
        public static final Type<TeachAnswer> TYPE = new Type<>(NoMoreSpellbooks.loc("teach_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TeachAnswer> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TeachAnswer::accept, TeachAnswer::new);
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
