package com.nms.nomorespellbooks.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nms.nomorespellbooks.logic.SlotCost;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Per-spell slot cost table, loaded from {@code data/<namespace>/nms_spell_costs/*.json} (see
 * {@link SpellCostsReload}) and synced to clients with the settings snapshot.
 *
 * <pre>
 * { "values": {
 *   "irons_spellbooks:fireball":    { "cost": 2 },
 *   "irons_spellbooks:blood_slash": { "costs": { "1": 1, "4": 2, "7": 3 } }
 * } }
 * </pre>
 *
 * <p>Unlisted spells cost 1. The arithmetic and validation live in {@link SlotCost}. Entries are
 * parsed one by one so a single bad entry is reported and skipped without losing the rest of the
 * file.</p>
 */
public final class SpellCosts {

    /** One spell's cost: a flat cost, level ranges, or both (ranges win). */
    public record Entry(Optional<Integer> cost, NavigableMap<Integer, Integer> costs) {
        public Entry {
            costs = new TreeMap<>(costs);
        }

        public int costAt(int level) {
            return SlotCost.costAt(cost.orElse(null), costs, level);
        }

        private static final StreamCodec<ByteBuf, Map<Integer, Integer>> RANGES =
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.VAR_INT);

        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), Entry::cost,
            RANGES, e -> e.costs,
            (c, r) -> new Entry(c, new TreeMap<>(r)));
    }

    public static final SpellCosts EMPTY = new SpellCosts(Map.of());

    private final Map<ResourceLocation, Entry> values;

    public SpellCosts(Map<ResourceLocation, Entry> values) { this.values = Map.copyOf(values); }

    public Map<ResourceLocation, Entry> view() { return values; }

    /** Slots {@code spellId} takes at {@code level}. */
    public int costAt(ResourceLocation spellId, int level) {
        Entry e = values.get(spellId);
        return e == null ? SlotCost.DEFAULT_COST : e.costAt(level);
    }

    /** This table's entries overlaid with {@code other}'s (other wins on a shared spell id). */
    public SpellCosts merged(SpellCosts other) {
        Map<ResourceLocation, Entry> out = new HashMap<>(values);
        out.putAll(other.values);
        return new SpellCosts(out);
    }

    /** Parse one pack file; each rejected entry is reported to {@code onError} and skipped. */
    public static SpellCosts parse(JsonElement json, Consumer<String> onError) {
        Map<ResourceLocation, Entry> out = new HashMap<>();
        if (!json.isJsonObject() || !json.getAsJsonObject().has("values")) {
            onError.accept("missing \"values\" object");
            return new SpellCosts(out);
        }
        JsonElement valuesEl = json.getAsJsonObject().get("values");
        if (!valuesEl.isJsonObject()) {
            onError.accept("\"values\" must be an object");
            return new SpellCosts(out);
        }
        for (Map.Entry<String, JsonElement> e : valuesEl.getAsJsonObject().entrySet()) {
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            if (id == null) { onError.accept("bad spell id \"" + e.getKey() + "\""); continue; }
            try {
                out.put(id, entry(e.getValue()));
            } catch (RuntimeException ex) {
                onError.accept(id + ": " + ex.getMessage());
            }
        }
        return new SpellCosts(out);
    }

    private static Entry entry(JsonElement el) {
        if (!el.isJsonObject()) throw new IllegalArgumentException("entry must be an object");
        JsonObject o = el.getAsJsonObject();
        Optional<Integer> cost = Optional.empty();
        if (o.has("cost")) cost = Optional.of(SlotCost.checkCost(integer(o.get("cost"), "cost")));
        Map<String, Integer> raw = new HashMap<>();
        if (o.has("costs")) {
            if (!o.get("costs").isJsonObject()) throw new IllegalArgumentException("\"costs\" must be an object");
            for (Map.Entry<String, JsonElement> r : o.getAsJsonObject("costs").entrySet())
                raw.put(r.getKey(), integer(r.getValue(), "costs." + r.getKey()));
        }
        if (cost.isEmpty() && raw.isEmpty()) throw new IllegalArgumentException("needs \"cost\" or \"costs\"");
        return new Entry(cost, SlotCost.parseRanges(raw));
    }

    private static int integer(JsonElement el, String field) {
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException(field + " must be a whole number");
        double d = el.getAsDouble();
        if (d != Math.rint(d)) throw new IllegalArgumentException(field + " must be a whole number");
        return (int) d;
    }
}
