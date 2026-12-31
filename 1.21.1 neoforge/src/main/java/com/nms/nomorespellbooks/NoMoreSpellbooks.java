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
        com.nms.nomorespellbooks.world.NmsAttributes.ATTRIBUTES.register(modBus);
        modBus.addListener(com.nms.nomorespellbooks.world.NmsAttributes::onAttributeModify);
        modBus.addListener(this::onConfigReload);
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
        NeoForge.EVENT_BUS.addListener(this::onClone);
        NeoForge.EVENT_BUS.addListener(this::onChangedDimension);
        // Inject the installed loadout into Iron's spell selection (client wheel + server cast) so
        // spells cast without any spellbook item or Curios slot — same approach as the 1.20.1 build.
        NeoForge.EVENT_BUS.addListener(com.nms.nomorespellbooks.event.SpellSelectionHandler::onSpellSelection);
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListener);
        NeoForge.EVENT_BUS.addListener(this::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(com.nms.nomorespellbooks.event.SpellTaskHandler::onPlayerTick);
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            modBus.addListener(com.nms.nomorespellbooks.client.NmsClient::registerKeys);
            modBus.addListener(com.nms.nomorespellbooks.client.PresetWheel::registerLayer);
            modBus.addListener(com.nms.nomorespellbooks.client.ui.UiTheme::register);
        }
    }

    private void registerPayloads(RegisterPayloadHandlersEvent e) {
        // "3" since 1.5.0 changed the settings snapshot and added chosen levels; "2" was 1.4.0's
        // teaching payloads; "4" when SyncSettings gained unlearnEnabled; "5" for 1.6.0's loadout
        // presets. An older client is refused at login rather than failing mid-game.
        PayloadRegistrar r = e.registrar("5");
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
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.SetChosenLevel.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.SetChosenLevel.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::setChosenLevel);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncChosenLevels.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.SyncChosenLevels.CODEC, com.nms.nomorespellbooks.client.NmsClientData::onSyncChosen);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.SavePreset.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.SavePreset.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::savePreset);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.RenamePreset.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.RenamePreset.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::renamePreset);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.DeletePreset.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.DeletePreset.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::deletePreset);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.MovePreset.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.MovePreset.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::movePreset);
        r.playToServer(com.nms.nomorespellbooks.network.NmsPayloads.SwapPreset.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.SwapPreset.CODEC, com.nms.nomorespellbooks.network.NmsServerHandler::swapPreset);
        r.playToClient(com.nms.nomorespellbooks.network.NmsPayloads.SyncPresets.TYPE, com.nms.nomorespellbooks.network.NmsPayloads.SyncPresets.CODEC, com.nms.nomorespellbooks.client.NmsClientData::onSyncPresets);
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
        e.addListener(new com.nms.nomorespellbooks.data.SpellCostsReload());
    }

    /** Fires on login and on {@code /reload}: push the world's timing rules + learn-time table. */
    private void onDatapackSync(net.neoforged.neoforge.event.OnDatapackSyncEvent e) {
        e.getRelevantPlayers().forEach(com.nms.nomorespellbooks.network.NmsSettings::sendTo);
    }

    /** A config edit while the server runs (enableSpellSlots) reaches every open codex at once. */
    private void onConfigReload(net.neoforged.fml.event.config.ModConfigEvent.Reloading e) {
        if (e.getConfig().getSpec() == Config.SPEC) {
            // Config reloads arrive on the file-watcher thread; touch players on the server thread.
            var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) server.execute(() -> com.nms.nomorespellbooks.network.NmsSettings.sendToAll(server));
        }
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            // First join on 1.5.0+: give the player the server's default slot budget, once, so later
            // /attribute edits and config changes never overwrite it.
            if (!com.nms.nomorespellbooks.data.NmsAttachments.slotsInitialized(sp)) {
                var slots = sp.getAttribute(com.nms.nomorespellbooks.world.NmsAttributes.SPELL_SLOTS);
                if (slots != null) slots.setBaseValue(Config.defaultSpellSlots());
                com.nms.nomorespellbooks.data.NmsAttachments.markSlotsInitialized(sp);
            }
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

    /**
     * Keep the spell_slots base whenever the player entity is recreated — death, and on 1.20.1 also
     * leaving the End, where vanilla does not carry attributes over.
     */
    private void onClone(PlayerEvent.Clone e) {
        var from = e.getOriginal().getAttribute(com.nms.nomorespellbooks.world.NmsAttributes.SPELL_SLOTS);
        var to = e.getEntity().getAttribute(com.nms.nomorespellbooks.world.NmsAttributes.SPELL_SLOTS);
        if (from != null && to != null) to.setBaseValue(from.getBaseValue());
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
