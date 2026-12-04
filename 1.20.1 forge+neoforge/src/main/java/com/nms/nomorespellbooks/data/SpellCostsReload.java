package com.nms.nomorespellbooks.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.Map;

/**
 * Loads the slot cost table from {@code data/<namespace>/nms_spell_costs/*.json}, merged in pack
 * order (a later pack overrides individual spell ids). {@code /reload} picks up edits; the settings
 * sync on datapack sync carries the new table to clients.
 */
public final class SpellCostsReload extends SimpleJsonResourceReloadListener {

    public static final String DIRECTORY = "nms_spell_costs";
    private static final Gson GSON = new Gson();

    private static volatile SpellCosts active = SpellCosts.EMPTY;

    public static SpellCosts active() { return active; }

    public SpellCostsReload() { super(GSON, DIRECTORY); }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        SpellCosts merged = SpellCosts.EMPTY;
        int[] skipped = {0};
        for (Map.Entry<ResourceLocation, JsonElement> file : files.entrySet()) {
            ResourceLocation name = file.getKey();
            merged = merged.merged(SpellCosts.parse(file.getValue(), problem -> {
                skipped[0]++;
                NoMoreSpellbooks.LOG.error("Spell cost file {}: skipping {}", name, problem);
            }));
        }
        active = merged;
        NoMoreSpellbooks.LOG.info("Loaded spell slot costs for {} spell(s) from {} file(s){}",
            merged.view().size(), files.size(), skipped[0] == 0 ? "" : " (" + skipped[0] + " entries skipped)");
    }
}
