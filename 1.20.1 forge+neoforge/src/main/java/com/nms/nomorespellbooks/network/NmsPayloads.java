package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.SpellCosts;
import com.nms.nomorespellbooks.data.SpellPresets;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.data.SpellTimes;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Plain message records. On 1.20.1 there is no {@code CustomPacketPayload}/{@code StreamCodec};
 * encoding/decoding to {@code FriendlyByteBuf} is handled in {@link NmsNetwork}.
 */
public final class NmsPayloads {
    private NmsPayloads() {}

    public record LearnSpell(int slot, ResourceLocation spellId, int level) {}
    public record InstallSpell(ResourceLocation spellId, int level) {}
    public record SetLevel(ResourceLocation spellId, int level) {}
    public record Uninstall(ResourceLocation spellId) {}
    public record UnlearnSpell(ResourceLocation spellId) {}
    public record ReorderInstalled(List<ResourceLocation> order) {}
    public record SyncLearned(Map<ResourceLocation, Integer> levels) {}
    /** @param presetSwap the loadout was just replaced by a preset swap (the client then fixes Iron's selection) */
    public record SyncInstalled(List<InstalledEntry> entries, boolean presetSwap) {
        public SyncInstalled(List<InstalledEntry> entries) { this(entries, false); }
    }

    /** Abandon the in-progress learn/install task, forfeiting the elapsed research. */
    public record CancelTask() {}

    /** The player's in-progress task, or {@code null} when nothing is running. */
    public record SyncTask(@Nullable SpellTask task) {}

    /**
     * The world's timing settings plus the datapack learn-time table, so the codex can price a
     * "Learn" before the player commits to it. Both live server side only (game rules and datapacks),
     * hence the explicit sync on login, on {@code /reload}, and on any {@code /gamerule} change.
     */
    public record SyncSettings(boolean learnTakesTime, int learnBaseTicks, int learnTicksPerLevel,
                               boolean installTakesTime, int installTicks,
                               boolean teachEnabled, int teachRange, boolean teachLocksCodex,
                               boolean slotsEnabled, boolean unlearnEnabled,
                               Map<ResourceLocation, SpellTimes.Entry> times,
                               Map<ResourceLocation, SpellCosts.Entry> costs,
                               boolean presetSwapTakesTime) {}

    /** Client → server: remember {@code level} as the chosen level for a learned spell. */
    public record SetChosenLevel(ResourceLocation spellId, int level) {}

    /** Server → client: the player's chosen level per spell. */
    public record SyncChosenLevels(Map<ResourceLocation, Integer> levels) {}

    /** Teacher → server: offer to teach {@code spellId} at {@code level} to the player {@code target}. */
    public record TeachRequest(UUID target, ResourceLocation spellId, int level) {}

    /** Server → learner: an offer waiting for an answer. {@code ticks} is the research it will cost. */
    public record TeachOffer(UUID teacher, String teacherName, ResourceLocation spellId,
                             int level, int ticks) {}

    /** Learner → server: the answer to the pending offer. */
    public record TeachAnswer(boolean accept) {}

    /** Client → server: save the current loadout as a preset; {@code index} -1 adds a new one. */
    public record SavePreset(int index, String name) {}

    public record RenamePreset(int index, String name) {}

    public record DeletePreset(int index) {}

    /** Client → server: move a preset up ({@code delta} -1) or down (+1). */
    public record MovePreset(int index, int delta) {}

    public record SwapPreset(int index) {}

    /** Server → client: the player's presets and which was swapped to last (-1 none). */
    public record SyncPresets(List<SpellPresets.Preset> presets, int active) {}
}
