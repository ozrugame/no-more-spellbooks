package com.nms.nomorespellbooks.client.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.client.PresetWheel;
import com.nms.nomorespellbooks.logic.NineSlice;
import com.nms.nomorespellbooks.logic.UiColors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/**
 * Images and colours that resource packs supply for the mod's UI. The mod ships none of its own: with
 * no pack, {@link #draw} finds nothing and every caller draws its built-in look. A mistake in a pack
 * is logged and that one item falls back.
 */
public final class UiTheme extends SimplePreparableReloadListener<UiTheme.Loaded> {

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final String IMAGES = "textures/gui/";
    private static final ResourceLocation COLORS = NoMoreSpellbooks.loc("ui_colors.json");

    record Loaded(Map<String, Image> images, Map<String, Integer> colors) {}

    /** {@code scaling} null stretches the whole texture over the target. */
    private record Image(ResourceLocation texture, Scaling scaling) {}

    private record Scaling(int w, int h, int left, int top, int right, int bottom) {}

    private static Map<String, Image> images = Map.of();

    public static void register(RegisterClientReloadListenersEvent e) { e.registerReloadListener(new UiTheme()); }

    /**
     * Draws the first of {@code names} (path under {@code textures/gui/}, no extension) that a pack
     * supplies. False when none is, so the caller draws the built-in look instead.
     */
    public static boolean draw(GuiGraphics g, int x, int y, int w, int h, String... names) {
        for (String name : names) {
            Image image = images.get(name);
            if (image == null) continue;
            RenderSystem.enableBlend();
            Scaling s = image.scaling;
            if (s == null) g.blit(image.texture, x, y, w, h, 0f, 0f, 1, 1, 1, 1);
            else for (NineSlice.Rect r : NineSlice.slices(w, h, s.w, s.h, s.left, s.top, s.right, s.bottom))
                g.blit(image.texture, x + r.x(), y + r.y(), r.w(), r.h(), r.u(), r.v(), r.w(), r.h(), s.w, s.h);
            RenderSystem.disableBlend();
            return true;
        }
        return false;
    }

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<String, Image> found = new HashMap<>();
        manager.listResources("textures/gui", id -> id.getNamespace().equals(NoMoreSpellbooks.MODID)
            && id.getPath().endsWith(".png")).forEach((id, resource) -> {
                String path = id.getPath();
                found.put(path.substring(IMAGES.length(), path.length() - 4), new Image(id, scaling(id, resource)));
            });

        Map<String, Integer> colors = new HashMap<>();
        for (Resource resource : manager.getResourceStack(COLORS)) { // lowest pack first
            try (Reader reader = resource.openAsReader()) {
                for (var section : JsonParser.parseReader(reader).getAsJsonObject().entrySet())
                    for (var e : section.getValue().getAsJsonObject().entrySet())
                        readColor(resource, section.getKey() + "." + e.getKey(), e.getValue(), colors);
            } catch (Exception e) {
                LOG.warn("Pack {}: cannot read {}: {}", resource.sourcePackId(), COLORS, e.toString());
            }
        }
        return new Loaded(found, colors);
    }

    private static void readColor(Resource resource, String key, JsonElement value, Map<String, Integer> out) {
        Integer colour = value.isJsonPrimitive() ? UiColors.parse(value.getAsString()) : null;
        if (colour != null) out.put(key, colour);
        else LOG.warn("Pack {}: {} in {} is not #RRGGBB or #AARRGGBB: {}", resource.sourcePackId(), key, COLORS, value);
    }

    private static Scaling scaling(ResourceLocation id, Resource resource) {
        try {
            return resource.metadata().getSection(GUI_SECTION).orElse(null);
        } catch (Exception e) {
            LOG.warn("Pack {}: bad scaling for {}, stretching it: {}", resource.sourcePackId(), id, e.toString());
            return null;
        }
    }

    /** Minecraft's own {@code gui.scaling} format, which 1.20.1 cannot read by itself. */
    private static final MetadataSectionSerializer<Scaling> GUI_SECTION = new MetadataSectionSerializer<>() {
        @Override public String getMetadataSectionName() { return "gui"; }

        @Override
        public Scaling fromJson(JsonObject json) {
            JsonObject s = GsonHelper.getAsJsonObject(json, "scaling", new JsonObject());
            String type = GsonHelper.getAsString(s, "type", "stretch").replace("minecraft:", "");
            if (type.equals("stretch")) return null;
            if (!type.equals("tile") && !type.equals("nine_slice")) throw new IllegalArgumentException("unknown type " + type);
            int w = GsonHelper.getAsInt(s, "width"), h = GsonHelper.getAsInt(s, "height");
            int l = 0, t = 0, r = 0, b = 0;
            if (type.equals("nine_slice")) {
                if (s.get("border") instanceof JsonObject o) {
                    l = GsonHelper.getAsInt(o, "left");
                    t = GsonHelper.getAsInt(o, "top");
                    r = GsonHelper.getAsInt(o, "right");
                    b = GsonHelper.getAsInt(o, "bottom");
                } else l = t = r = b = GsonHelper.getAsInt(s, "border");
            }
            if (!NineSlice.valid(w, h, l, t, r, b)) throw new IllegalArgumentException("borders do not fit " + w + "x" + h);
            return new Scaling(w, h, l, t, r, b);
        }
    };

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        images = loaded.images;
        UiColors colors = new UiColors(loaded.colors);
        Palette.load(colors);
        BookPalette.load(colors);
        GridStyle.load(colors);
        PresetWheel.loadColors(colors);
        for (String key : colors.unknown()) LOG.warn("{}: unknown colour {}", COLORS, key);
    }
}
