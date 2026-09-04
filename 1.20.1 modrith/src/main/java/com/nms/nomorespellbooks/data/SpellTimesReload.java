package com.nms.nomorespellbooks.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Loads the learn-time table from {@code data/<namespace>/nms_spell_times/*.json} — the standard
 * datapack shape, so the mod's own defaults, a modpack, an addon, or a single world's datapack folder
 * can all contribute, and {@code /reload} picks up edits without a restart.
 *
 * <p>Files are merged in load order (the resource manager already resolves pack priority), so a pack
 * later in the stack overrides individual spell ids from an earlier one without having to restate the
 * whole table.</p>
 */
public final class SpellTimesReload extends SimpleJsonResourceReloadListener {

    public static final String DIRECTORY = "nms_spell_times";
    private static final Gson GSON = new Gson();

    /** The table currently in force on the server. Replaced wholesale on every datapack reload. */
    private static volatile SpellTimes active = SpellTimes.EMPTY;

    public static SpellTimes active() { return active; }

    public SpellTimesReload() { super(GSON, DIRECTORY); }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        SpellTimes merged = SpellTimes.EMPTY;
        List<ResourceLocation> failed = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> file : files.entrySet()) {
            var parsed = SpellTimes.CODEC.parse(JsonOps.INSTANCE, file.getValue());
            if (parsed.result().isPresent()) {
                merged = merged.merged(parsed.result().get());
            } else {
                failed.add(file.getKey());
                NoMoreSpellbooks.LOG.error("Skipping malformed spell-time file {}: {}",
                    file.getKey(), parsed.error().map(e -> e.message()).orElse("unknown error"));
            }
        }

        active = merged;
        NoMoreSpellbooks.LOG.info("Loaded spell learn times for {} spell(s) from {} file(s){}",
            merged.view().size(), files.size() - failed.size(),
            failed.isEmpty() ? "" : " (" + failed.size() + " skipped)");
    }
}
