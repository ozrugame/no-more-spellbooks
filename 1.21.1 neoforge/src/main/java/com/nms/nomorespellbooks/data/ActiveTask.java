package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;

import javax.annotation.Nullable;

/**
 * Mutable holder for a player's single in-progress {@link SpellTask}, so the task can live in the same
 * codec-persisted, per-player store as the learned and installed sets. Empty when the player is not
 * researching or installing anything.
 */
public final class ActiveTask {
    public static final Codec<ActiveTask> CODEC =
        SpellTask.CODEC.listOf().xmap(
            list -> new ActiveTask(list.isEmpty() ? null : list.get(0)),
            store -> store.task == null ? java.util.List.of() : java.util.List.of(store.task));

    @Nullable
    private SpellTask task;

    public ActiveTask() { this(null); }
    public ActiveTask(@Nullable SpellTask task) { this.task = task; }

    @Nullable
    public SpellTask get() { return task; }

    public boolean isEmpty() { return task == null; }

    public void set(@Nullable SpellTask task) { this.task = task; }

    public void clear() { this.task = null; }
}
