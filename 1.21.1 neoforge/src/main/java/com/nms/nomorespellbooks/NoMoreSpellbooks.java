package com.nms.nomorespellbooks;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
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
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        modBus.addListener(this::registerPayloads);
        modBus.addListener(this::commonSetup);
        NeoForge.EVENT_BUS.addListener(com.nms.nomorespellbooks.command.NmsCommands::register);
        NeoForge.EVENT_BUS.addListener(this::onLogin);
        NeoForge.EVENT_BUS.addListener(this::onLogout);
        // LOWEST, and skipped once cancelled: a mod that saves the player from death runs first.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, this::onDeath);
        NeoForge.EVENT_BUS.addListener(this::onRespawn);
        NeoForge.EVENT_BUS.addListener(this::onChangedDimension);
        // Inject the installed loadout into Iron's spell selection (client wheel + server cast) so
        // spells cast without any spellbook item or Curios slot — same approach as the 1.20.1 build.
        NeoForge.EVENT_BUS.addListener(com.nms.nomorespellbooks.event.SpellSelectionHandler::onSpellSelection);
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListener);
        NeoForge.EVENT_BUS.addListener(this::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(com.nms.nomorespellbooks.event.SpellTaskHandler::onPlayerTick);
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            modBus.addListener(com.nms.nomorespellbooks.client.NmsClient::registerKeys);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent e) {
        // "2" since 1.4.0 added the teaching payloads: a 1.3.0 client is refused at login rather than
        // failing on an unknown packet mid-game.
        PayloadRegistrar r = e.registrar("2");
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.LearnSpell.TYPE,   com.nms.nomorespellbooks.network.NmsPayloads.LearnSpell.CODEC,   com.nms.nomorespellbooks.network.NmsServerHandler::learn);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.InstallSpell.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.InstallSpell.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::install);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.SetLevel.TYPE,     com.nms.nomorespellbooks.network.NmsPayloads.SetLevel.CODEC,     com.nms.nomorespellbooks.network.NmsServerHandler::setLevel);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.Uninstall.TYPE,    com.nms.nomorespellbooks.network.NmsPayloads.Uninstall.CODEC,    com.nms.nomorespellbooks.network.NmsServerHandler::uninstall);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.UnlearnSpell.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.UnlearnSpell.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::unlearn);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.ReorderInstalled.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.ReorderInstalled.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::reorder);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncLearned.TYPE,  com.nms.nomorespellbooks.network.NmsPayloads.SyncLearned.CODEC,  com.nms.nomorespellbooks.client.NmsClientData::onSyncLearned);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncInstalled.TYPE,com.nms.nomorespellbooks.network.NmsPayloads.SyncInstalled.CODEC,com.nms.nomorespellbooks.client.NmsClientData::onSyncInstalled);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.CancelTask.TYPE,   com.nms.nomorespellbooks.network.NmsPayloads.CancelTask.CODEC,   com.nms.nomorespellbooks.network.NmsServerHandler::cancelTask);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncTask.TYPE,     com.nms.nomorespellbooks.network.NmsPayloads.SyncTask.CODEC,     com.nms.nomorespellbooks.client.NmsClientData::onSyncTask);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncSettings.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.SyncSettings.CODEC, com.nms.nomorespellbooks.client.NmsClientData::onSyncSettings);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.TeachRequest.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.TeachRequest.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::teachRequest);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.TeachOffer.TYPE,   com.nms.nomorespellbooks.network.NmsPayloads.TeachOffer.CODEC,   com.nms.nomorespellbooks.client.NmsClientData::onTeachOffer);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.TeachAnswer.TYPE,  com.nms.nomorespellbooks.network.NmsPayloads.TeachAnswer.CODEC,  com.nms.nomorespellbooks.network.NmsServerHandler::teachAnswer);
    }

    private void commonSetup(net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) {
        // Game rules must be registered before any level is loaded, since a save's rule set is built
        // from whatever is registered at that point. enqueueWork because NeoForge runs mod setup in
        // parallel and the GameRules backing map is not concurrent.
        e.enqueueWork(com.nms.nomorespellbooks.world.NmsGameRules::register);
    }

    private void onAddReloadListener(net.neoforged.neoforge.event.AddReloadListenerEvent e) {
        e.addListener(new com.nms.nomorespellbooks.data.SpellTimesReload());
    }

    /** Fires on login and on {@code /reload}: push the world's timing rules + learn-time table. */
    private void onDatapackSync(net.neoforged.neoforge.event.OnDatapackSyncEvent e) {
        e.getRelevantPlayers().forEach(com.nms.nomorespellbooks.network.NmsSettings::sendTo);
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            com.nms.nomorespellbooks.network.NmsSettings.sendTo(sp);
            com.nms.nomorespellbooks.network.NmsServerHandler.syncTo(sp);
        }
    }

    /** Drop the player's teach offers and end a teaching session they were half of. */
    private void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp)
            com.nms.nomorespellbooks.network.NmsServerHandler.onLogout(sp);
    }

    /** End a teaching session the dying player was half of, before the task is copied on death. */
    private void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp)
            com.nms.nomorespellbooks.network.NmsServerHandler.onDeath(sp);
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
