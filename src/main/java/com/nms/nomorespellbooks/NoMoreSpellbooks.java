package com.nms.nomorespellbooks;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(NoMoreSpellbooks.MODID)
public class NoMoreSpellbooks {
    public static final String MODID = "nomorespellbooks";
    public static final Logger LOG = LogUtils.getLogger();

    public static ResourceLocation loc(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    public NoMoreSpellbooks(IEventBus modBus, ModContainer container) {
        LOG.info("No More Spellbooks initializing");
        com.nms.nomorespellbooks.data.NmsAttachments.TYPES.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }
}
