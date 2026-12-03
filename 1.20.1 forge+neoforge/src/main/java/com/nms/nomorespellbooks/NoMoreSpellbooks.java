package com.nms.nomorespellbooks;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(NoMoreSpellbooks.MODID)
public class NoMoreSpellbooks {
    public static final String MODID = "nomorespellbooks";
    public static final Logger LOG = LogUtils.getLogger();

    public static ResourceLocation loc(String path) {
        return new ResourceLocation(MODID, path);
    }

    public NoMoreSpellbooks() {
        LOG.info("No More Spellbooks initializing");
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(this::commonSetup);
        com.nms.nomorespellbooks.world.NmsAttributes.ATTRIBUTES.register(modBus);
        modBus.addListener(com.nms.nomorespellbooks.world.NmsAttributes::onAttributeModify);
        modBus.addListener(this::onConfigReload);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);

        IEventBus forgeBus = MinecraftForge.EVENT_BUS;
        forgeBus.addListener(com.nms.nomorespellbooks.command.NmsCommands::register);
        // Inject the installed loadout into Iron's spell selection (client wheel + server cast).
        forgeBus.addListener(com.nms.nomorespellbooks.event.SpellSelectionHandler::onSpellSelection);
        // Timed learning/installing: advance research, and load its per-spell table from datapacks.
        forgeBus.addListener(com.nms.nomorespellbooks.event.SpellTaskHandler::onPlayerTick);
        forgeBus.addListener(this::onAddReloadListener);
        forgeBus.addListener(this::onDatapackSync);
        forgeBus.addListener(this::onLogin);
        forgeBus.addListener(this::onLogout);
        forgeBus.addListener(this::onRespawn);
        forgeBus.addListener(this::onClone);
        forgeBus.addListener(this::onChangedDimension);
    }

    private void commonSetup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> {
            com.nms.nomorespellbooks.network.NmsNetwork.register();
            // Game rules must be registered before any level is loaded, since a save's rule set is
            // built from whatever is registered at that point.
            com.nms.nomorespellbooks.world.NmsGameRules.register();
        });
    }

    private void onAddReloadListener(net.minecraftforge.event.AddReloadListenerEvent e) {
        e.addListener(new com.nms.nomorespellbooks.data.SpellTimesReload());
        e.addListener(new com.nms.nomorespellbooks.data.SpellCostsReload());
    }

    /** Fires on login and on {@code /reload}: push the world's timing rules + learn-time table. */
    private void onDatapackSync(net.minecraftforge.event.OnDatapackSyncEvent e) {
        if (e.getPlayer() != null) {
            com.nms.nomorespellbooks.network.NmsNetwork.sendSettings(e.getPlayer());
        } else {
            for (ServerPlayer sp : e.getPlayerList().getPlayers())
                com.nms.nomorespellbooks.network.NmsNetwork.sendSettings(sp);
        }
    }

    /** A config edit while the server runs (enableSpellSlots) reaches every open codex at once. */
    private void onConfigReload(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading e) {
        if (e.getConfig().getSpec() == Config.SPEC) {
            // Config reloads arrive on the file-watcher thread; touch players on the server thread.
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) server.execute(() -> com.nms.nomorespellbooks.network.NmsNetwork.sendSettingsToAll(server));
        }
    }

    /**
     * Keep the spell_slots base whenever the player entity is recreated — death, and on 1.20.1 also
     * leaving the End, where vanilla does not carry attributes over.
     */
    private void onClone(PlayerEvent.Clone e) {
        var from = e.getOriginal().getAttribute(com.nms.nomorespellbooks.world.NmsAttributes.SPELL_SLOTS.get());
        var to = e.getEntity().getAttribute(com.nms.nomorespellbooks.world.NmsAttributes.SPELL_SLOTS.get());
        if (from != null && to != null) to.setBaseValue(from.getBaseValue());
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            // First join on 1.5.0+: give the player the server's default slot budget, once, so later
            // /attribute edits and config changes never overwrite it.
            if (!com.nms.nomorespellbooks.data.NmsAttachments.slotsInitialized(sp)) {
                var slots = sp.getAttribute(com.nms.nomorespellbooks.world.NmsAttributes.SPELL_SLOTS.get());
                if (slots != null) slots.setBaseValue(Config.defaultSpellSlots());
                com.nms.nomorespellbooks.data.NmsAttachments.markSlotsInitialized(sp);
            }
            com.nms.nomorespellbooks.network.NmsNetwork.sendSettings(sp);
            com.nms.nomorespellbooks.network.NmsServerHandler.syncTo(sp);
        }
    }
    private void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            com.nms.nomorespellbooks.network.NmsServerHandler.onLogout(sp);
            com.nms.nomorespellbooks.data.NmsAttachments.unload(sp);
        }
    }
    private void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp)
            com.nms.nomorespellbooks.network.NmsServerHandler.syncTo(sp);
    }
    private void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp)
            com.nms.nomorespellbooks.network.NmsServerHandler.syncTo(sp);
    }
}
