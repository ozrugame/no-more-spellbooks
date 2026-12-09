package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Forge port of the NeoForge {@code AttachmentType}s. NeoForge's attachment API does not exist on
 * 1.20.1, so the two player stores are kept in per-session UUID caches and persisted to the player's
 * Forge persistent data. The caches are not evicted on death, so data survives respawn (mirrors
 * {@code .copyOnDeath()}). {@link #save(ServerPlayer)} flushes to NBT and is called from
 * {@code NmsServerHandler.syncTo} after every change.
 */
public final class NmsAttachments {
    private NmsAttachments() {}

    private static final String KEY_LEARNED = "nms_learned";
    private static final String KEY_INSTALLED = "nms_installed";
    private static final String KEY_TASK = "nms_task";
    private static final String KEY_CHOSEN = "nms_chosen";
    private static final String KEY_SLOTS_INIT = "nms_slots_init";
    private static final String KEY_PRESETS = "nms_presets";
    private static final Map<UUID, LearnedSpells> LEARNED_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, InstalledSpells> INSTALLED_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, ActiveTask> TASK_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, ChosenLevels> CHOSEN_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, SpellPresets> PRESETS_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> SLOTS_INIT_CACHE = new ConcurrentHashMap<>();

    public static LearnedSpells learned(Player p) {
        if (p instanceof ServerPlayer sp)
            return LEARNED_CACHE.computeIfAbsent(sp.getUUID(),
                u -> load(sp, KEY_LEARNED, LearnedSpells.CODEC, LearnedSpells::new));
        return new LearnedSpells();
    }

    public static InstalledSpells installed(Player p) {
        if (p instanceof ServerPlayer sp)
            return INSTALLED_CACHE.computeIfAbsent(sp.getUUID(),
                u -> load(sp, KEY_INSTALLED, InstalledSpells.CODEC, InstalledSpells::new));
        return new InstalledSpells();
    }

    /**
     * The player's in-progress learn/install task, when the world's game rules make those take time.
     * Persisted like the other stores, so research survives a logout.
     */
    public static ActiveTask task(Player p) {
        if (p instanceof ServerPlayer sp)
            return TASK_CACHE.computeIfAbsent(sp.getUUID(),
                u -> load(sp, KEY_TASK, ActiveTask.CODEC, ActiveTask::new));
        return new ActiveTask();
    }

    /** The level picked per spell; kept on uninstall, dropped on unlearn. */
    public static ChosenLevels chosen(Player p) {
        if (p instanceof ServerPlayer sp)
            return CHOSEN_CACHE.computeIfAbsent(sp.getUUID(),
                u -> load(sp, KEY_CHOSEN, ChosenLevels.CODEC, ChosenLevels::new));
        return new ChosenLevels();
    }

    /** Saved loadout presets and which one was swapped to last. */
    public static SpellPresets presets(Player p) {
        if (p instanceof ServerPlayer sp)
            return PRESETS_CACHE.computeIfAbsent(sp.getUUID(),
                u -> load(sp, KEY_PRESETS, SpellPresets.CODEC, SpellPresets::new));
        return new SpellPresets();
    }

    /** Whether {@code defaultSpellSlots} was already applied to this player's attribute base. */
    public static boolean slotsInitialized(Player p) {
        if (p instanceof ServerPlayer sp)
            return SLOTS_INIT_CACHE.computeIfAbsent(sp.getUUID(),
                u -> sp.getPersistentData().getBoolean(KEY_SLOTS_INIT));
        return false;
    }

    public static void markSlotsInitialized(ServerPlayer sp) {
        SLOTS_INIT_CACHE.put(sp.getUUID(), Boolean.TRUE);
        sp.getPersistentData().putBoolean(KEY_SLOTS_INIT, true);
    }

    private static <T> T load(ServerPlayer sp, String key, Codec<T> codec, Supplier<T> def) {
        var data = sp.getPersistentData();
        if (data.contains(key))
            return codec.parse(NbtOps.INSTANCE, data.get(key)).result().orElseGet(def);
        return def.get();
    }

    public static void save(ServerPlayer sp) {
        put(sp, KEY_LEARNED, LearnedSpells.CODEC, learned(sp));
        put(sp, KEY_INSTALLED, InstalledSpells.CODEC, installed(sp));
        put(sp, KEY_TASK, ActiveTask.CODEC, task(sp));
        put(sp, KEY_CHOSEN, ChosenLevels.CODEC, chosen(sp));
        put(sp, KEY_PRESETS, SpellPresets.CODEC, presets(sp));
        if (slotsInitialized(sp)) sp.getPersistentData().putBoolean(KEY_SLOTS_INIT, true);
    }

    private static <T> void put(ServerPlayer sp, String key, Codec<T> codec, T value) {
        Tag tag = codec.encodeStart(NbtOps.INSTANCE, value).result().orElse(null);
        if (tag != null) sp.getPersistentData().put(key, tag);
    }

    public static void unload(ServerPlayer sp) {
        save(sp);
        LEARNED_CACHE.remove(sp.getUUID());
        INSTALLED_CACHE.remove(sp.getUUID());
        TASK_CACHE.remove(sp.getUUID());
        CHOSEN_CACHE.remove(sp.getUUID());
        PRESETS_CACHE.remove(sp.getUUID());
        SLOTS_INIT_CACHE.remove(sp.getUUID());
    }
}
