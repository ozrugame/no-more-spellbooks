package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.SpellCosts;
import com.nms.nomorespellbooks.data.SpellPresets;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.data.SpellTimes;
import com.nms.nomorespellbooks.data.SpellTimesReload;
import com.nms.nomorespellbooks.world.NmsGameRules;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 1.20.1 networking via the classic Forge {@link SimpleChannel} with manual FriendlyByteBuf codecs. */
public final class NmsNetwork {
    private NmsNetwork() {}

    // Bumped to "2" by the teach-spell feature: SyncSettings gained teachEnabled/teachRange before
    // its map, and SyncTask gained a trailing partner flag. Both changes are wire-incompatible with
    // VERSION "1" — an old decoder would misread the new bytes as the next field instead of failing
    // the handshake, so the version has to change whenever a payload's shape changes like this.
    // "3" since 1.5.0: SyncSettings dropped maxInstalled and gained teachLocksCodex, slotsEnabled and
    // the slot cost table, and chosen levels got their own messages.
    // "4": SyncSettings gained unlearnEnabled (allowUnlearn config).
    // "5" (1.6.0): loadout presets; SyncSettings gained presetSwapTakesTime, SyncInstalled a swap flag.
    private static final String VERSION = "5";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        NoMoreSpellbooks.loc("main"), () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.messageBuilder(NmsPayloads.LearnSpell.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeVarInt(m.slot()); buf.writeResourceLocation(m.spellId()); buf.writeVarInt(m.level()); })
            .decoder(buf -> new NmsPayloads.LearnSpell(buf.readVarInt(), buf.readResourceLocation(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.learn(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.InstallSpell.class, 1, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeResourceLocation(m.spellId()); buf.writeVarInt(m.level()); })
            .decoder(buf -> new NmsPayloads.InstallSpell(buf.readResourceLocation(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.install(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SetLevel.class, 2, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeResourceLocation(m.spellId()); buf.writeVarInt(m.level()); })
            .decoder(buf -> new NmsPayloads.SetLevel(buf.readResourceLocation(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.setLevel(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.Uninstall.class, 3, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> buf.writeResourceLocation(m.spellId()))
            .decoder(buf -> new NmsPayloads.Uninstall(buf.readResourceLocation()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.uninstall(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.UnlearnSpell.class, 7, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> buf.writeResourceLocation(m.spellId()))
            .decoder(buf -> new NmsPayloads.UnlearnSpell(buf.readResourceLocation()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.unlearn(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.ReorderInstalled.class, 4, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeVarInt(m.order().size()); m.order().forEach(buf::writeResourceLocation); })
            .decoder(buf -> {
                int n = buf.readVarInt();
                List<ResourceLocation> l = new ArrayList<>();
                for (int i = 0; i < n; i++) l.add(buf.readResourceLocation());
                return new NmsPayloads.ReorderInstalled(l);
            })
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.reorder(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SyncLearned.class, 5, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeVarInt(m.levels().size());
                m.levels().forEach((k, v) -> { buf.writeResourceLocation(k); buf.writeVarInt(v); });
            })
            .decoder(buf -> {
                int n = buf.readVarInt();
                Map<ResourceLocation, Integer> mp = new HashMap<>();
                for (int i = 0; i < n; i++) { ResourceLocation k = buf.readResourceLocation(); mp.put(k, buf.readVarInt()); }
                return new NmsPayloads.SyncLearned(mp);
            })
            .consumerMainThread((m, ctx) -> { NmsClientData.onSyncLearned(m); ctx.get().setPacketHandled(true); })
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SyncInstalled.class, 6, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeVarInt(m.entries().size());
                writeEntries(buf, m.entries());
                buf.writeBoolean(m.presetSwap());
            })
            .decoder(buf -> new NmsPayloads.SyncInstalled(readEntries(buf), buf.readBoolean()))
            .consumerMainThread((m, ctx) -> { NmsClientData.onSyncInstalled(m); ctx.get().setPacketHandled(true); })
            .add();

        CHANNEL.messageBuilder(NmsPayloads.CancelTask.class, 8, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> {})
            .decoder(buf -> new NmsPayloads.CancelTask())
            .consumerMainThread((m, ctx) -> handleServer(ctx, NmsServerHandler::cancelTask))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SyncTask.class, 9, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                SpellTask t = m.task();
                buf.writeBoolean(t != null);
                if (t == null) return;
                buf.writeEnum(t.kind());
                buf.writeResourceLocation(t.spellId());
                buf.writeVarInt(t.level());
                buf.writeVarInt(t.slot() + 1);        // slot may be -1; shift to keep it a VarInt
                buf.writeVarInt(t.ticksLeft());
                buf.writeVarInt(t.totalTicks());
                buf.writeBoolean(t.partner() != null);
                if (t.partner() != null) buf.writeUUID(t.partner());
            })
            .decoder(buf -> {
                if (!buf.readBoolean()) return new NmsPayloads.SyncTask(null);
                SpellTask.Kind kind = buf.readEnum(SpellTask.Kind.class);
                ResourceLocation id = buf.readResourceLocation();
                int level = buf.readVarInt();
                int slot = buf.readVarInt() - 1;
                int left = buf.readVarInt();
                int total = buf.readVarInt();
                java.util.UUID partner = buf.readBoolean() ? buf.readUUID() : null;
                return new NmsPayloads.SyncTask(
                    new SpellTask(kind, id, level, slot, left, total, partner));
            })
            .consumerMainThread((m, ctx) -> { NmsClientData.onSyncTask(m); ctx.get().setPacketHandled(true); })
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SyncSettings.class, 10, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeBoolean(m.learnTakesTime());
                buf.writeVarInt(m.learnBaseTicks());
                buf.writeVarInt(m.learnTicksPerLevel());
                buf.writeBoolean(m.installTakesTime());
                buf.writeVarInt(m.installTicks());
                buf.writeBoolean(m.teachEnabled());
                buf.writeVarInt(m.teachRange());
                buf.writeBoolean(m.teachLocksCodex());
                buf.writeBoolean(m.slotsEnabled());
                buf.writeBoolean(m.unlearnEnabled());
                buf.writeVarInt(m.times().size());
                m.times().forEach((id, e) -> {
                    buf.writeResourceLocation(id);
                    buf.writeVarInt(e.baseTicks() + 1);      // INHERIT is -1; shift for the VarInt
                    buf.writeVarInt(e.ticksPerLevel() + 1);
                });
                buf.writeVarInt(m.costs().size());
                m.costs().forEach((id, e) -> {
                    buf.writeResourceLocation(id);
                    buf.writeBoolean(e.cost().isPresent());
                    e.cost().ifPresent(buf::writeVarInt);
                    buf.writeVarInt(e.costs().size());
                    e.costs().forEach((lvl, c) -> { buf.writeVarInt(lvl); buf.writeVarInt(c); });
                });
                buf.writeBoolean(m.presetSwapTakesTime());
            })
            .decoder(buf -> {
                boolean learnTime = buf.readBoolean();
                int base = buf.readVarInt();
                int perLevel = buf.readVarInt();
                boolean installTime = buf.readBoolean();
                int installTicks = buf.readVarInt();
                boolean teachEnabled = buf.readBoolean();
                int teachRange = buf.readVarInt();
                boolean teachLocksCodex = buf.readBoolean();
                boolean slotsEnabled = buf.readBoolean();
                boolean unlearnEnabled = buf.readBoolean();
                int n = buf.readVarInt();
                Map<ResourceLocation, SpellTimes.Entry> times = new HashMap<>();
                for (int i = 0; i < n; i++) {
                    ResourceLocation id = buf.readResourceLocation();
                    times.put(id, new SpellTimes.Entry(buf.readVarInt() - 1, buf.readVarInt() - 1));
                }
                int nc = buf.readVarInt();
                Map<ResourceLocation, SpellCosts.Entry> costs = new HashMap<>();
                for (int i = 0; i < nc; i++) {
                    ResourceLocation id = buf.readResourceLocation();
                    java.util.Optional<Integer> flat = buf.readBoolean()
                        ? java.util.Optional.of(buf.readVarInt()) : java.util.Optional.empty();
                    java.util.TreeMap<Integer, Integer> ranges = new java.util.TreeMap<>();
                    int nr = buf.readVarInt();
                    for (int r = 0; r < nr; r++) ranges.put(buf.readVarInt(), buf.readVarInt());
                    costs.put(id, new SpellCosts.Entry(flat, ranges));
                }
                return new NmsPayloads.SyncSettings(learnTime, base, perLevel, installTime,
                    installTicks, teachEnabled, teachRange, teachLocksCodex, slotsEnabled, unlearnEnabled, times, costs,
                    buf.readBoolean());
            })
            .consumerMainThread((m, ctx) -> { NmsClientData.onSyncSettings(m); ctx.get().setPacketHandled(true); })
            .add();

        CHANNEL.messageBuilder(NmsPayloads.TeachRequest.class, 11, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> {
                buf.writeUUID(m.target());
                buf.writeResourceLocation(m.spellId());
                buf.writeVarInt(m.level());
            })
            .decoder(buf -> new NmsPayloads.TeachRequest(
                buf.readUUID(), buf.readResourceLocation(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.teachRequest(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.TeachOffer.class, 12, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeUUID(m.teacher());
                buf.writeUtf(m.teacherName(), 64);
                buf.writeResourceLocation(m.spellId());
                buf.writeVarInt(m.level());
                buf.writeVarInt(m.ticks());
            })
            .decoder(buf -> new NmsPayloads.TeachOffer(
                buf.readUUID(), buf.readUtf(64), buf.readResourceLocation(),
                buf.readVarInt(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> { NmsClientData.onTeachOffer(m); ctx.get().setPacketHandled(true); })
            .add();

        CHANNEL.messageBuilder(NmsPayloads.TeachAnswer.class, 13, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> buf.writeBoolean(m.accept()))
            .decoder(buf -> new NmsPayloads.TeachAnswer(buf.readBoolean()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.teachAnswer(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SetChosenLevel.class, 14, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeResourceLocation(m.spellId()); buf.writeVarInt(m.level()); })
            .decoder(buf -> new NmsPayloads.SetChosenLevel(buf.readResourceLocation(), buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.setChosenLevel(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SyncChosenLevels.class, 15, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeVarInt(m.levels().size());
                m.levels().forEach((k, v) -> { buf.writeResourceLocation(k); buf.writeVarInt(v); });
            })
            .decoder(buf -> {
                int n = buf.readVarInt();
                Map<ResourceLocation, Integer> mp = new HashMap<>();
                for (int i = 0; i < n; i++) { ResourceLocation k = buf.readResourceLocation(); mp.put(k, buf.readVarInt()); }
                return new NmsPayloads.SyncChosenLevels(mp);
            })
            .consumerMainThread((m, ctx) -> { NmsClientData.onSyncChosen(m); ctx.get().setPacketHandled(true); })
            .add();

        // Preset index -1 means "new"; shifted by one to stay a VarInt.
        CHANNEL.messageBuilder(NmsPayloads.SavePreset.class, 16, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeVarInt(m.index() + 1); buf.writeUtf(m.name(), 64); })
            .decoder(buf -> new NmsPayloads.SavePreset(buf.readVarInt() - 1, buf.readUtf(64)))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.savePreset(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.RenamePreset.class, 17, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeVarInt(m.index()); buf.writeUtf(m.name(), 64); })
            .decoder(buf -> new NmsPayloads.RenamePreset(buf.readVarInt(), buf.readUtf(64)))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.renamePreset(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.DeletePreset.class, 18, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> buf.writeVarInt(m.index()))
            .decoder(buf -> new NmsPayloads.DeletePreset(buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.deletePreset(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.MovePreset.class, 19, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> { buf.writeVarInt(m.index()); buf.writeInt(m.delta()); })
            .decoder(buf -> new NmsPayloads.MovePreset(buf.readVarInt(), buf.readInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.movePreset(m, sp)))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SwapPreset.class, 20, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m, buf) -> buf.writeVarInt(m.index()))
            .decoder(buf -> new NmsPayloads.SwapPreset(buf.readVarInt()))
            .consumerMainThread((m, ctx) -> handleServer(ctx, sp -> NmsServerHandler.swapPreset(sp, m.index())))
            .add();

        CHANNEL.messageBuilder(NmsPayloads.SyncPresets.class, 21, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, buf) -> {
                buf.writeVarInt(m.presets().size());
                for (SpellPresets.Preset p : m.presets()) { buf.writeUtf(p.name(), 64); writeEntries(buf, p.entries()); }
                buf.writeVarInt(m.active() + 1);
            })
            .decoder(buf -> {
                int n = buf.readVarInt();
                List<SpellPresets.Preset> l = new ArrayList<>();
                for (int i = 0; i < n; i++) l.add(new SpellPresets.Preset(buf.readUtf(64), readEntries(buf)));
                return new NmsPayloads.SyncPresets(l, buf.readVarInt() - 1);
            })
            .consumerMainThread((m, ctx) -> { NmsClientData.onSyncPresets(m); ctx.get().setPacketHandled(true); })
            .add();
    }

    private static void writeEntries(net.minecraft.network.FriendlyByteBuf buf, List<InstalledEntry> entries) {
        buf.writeVarInt(entries.size());
        for (InstalledEntry e : entries) { buf.writeResourceLocation(e.spellId()); buf.writeVarInt(e.level()); }
    }

    private static List<InstalledEntry> readEntries(net.minecraft.network.FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<InstalledEntry> l = new ArrayList<>();
        for (int i = 0; i < n; i++) { ResourceLocation id = buf.readResourceLocation(); l.add(new InstalledEntry(id, buf.readVarInt())); }
        return l;
    }

    /** Push the world's timing rules + learn-time table to one player. */
    public static void sendSettings(ServerPlayer player) {
        var level = player.level();
        toPlayer(player, new NmsPayloads.SyncSettings(
            NmsGameRules.learnTakesTime(level),
            NmsGameRules.learnTimeTicks(level),
            NmsGameRules.learnTimePerLevel(level),
            NmsGameRules.installTakesTime(level),
            NmsGameRules.installTimeTicks(level),
            NmsGameRules.teachEnabled(level),
            NmsGameRules.teachRange(level),
            NmsGameRules.teachLocksCodex(level),
            com.nms.nomorespellbooks.Config.enableSpellSlots(),
            com.nms.nomorespellbooks.Config.allowUnlearn(),
            SpellTimesReload.active().view(),
            com.nms.nomorespellbooks.data.SpellCostsReload.active().view(),
            NmsGameRules.presetSwapTakesTime(level)));
    }

    /** Push the settings snapshot to every connected player (game-rule or config change). */
    public static void sendSettingsToAll(@javax.annotation.Nullable net.minecraft.server.MinecraftServer server) {
        if (server == null) return;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) sendSettings(sp);
    }

    private static void handleServer(Supplier<NetworkEvent.Context> ctx, Consumer<ServerPlayer> action) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) action.accept(sp);
        ctx.get().setPacketHandled(true);
    }

    public static void toServer(Object msg) { CHANNEL.sendToServer(msg); }

    public static void toPlayer(ServerPlayer player, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }
}
