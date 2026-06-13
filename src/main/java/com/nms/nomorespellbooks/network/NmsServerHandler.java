package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.InstalledSpells;
import com.nms.nomorespellbooks.data.LearnedSpells;
import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.logic.InstallRules;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class NmsServerHandler {
    private NmsServerHandler() {}

    public static void learn(NmsPayloads.LearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            ItemStack stack = player.getInventory().getItem(p.slot());
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null || !info.spellId().equals(p.spellId()) || info.level() != p.level()) return;
            LearnedSpells learned = NmsAttachments.learned(player);
            if (!InstallRules.isScrollLearnable(learned.cap(p.spellId()), info.level())) return;
            learned.learn(p.spellId(), info.level());
            IronsSpellsBridge.markIronsLearned(player, p.spellId());
            if (Config.consumeScrollOnLearn()) stack.shrink(1);
            syncTo(player);
        });
    }

    public static void install(NmsPayloads.InstallSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> applyInstall((ServerPlayer) ctx.player(), p.spellId(), p.level()));
    }

    public static void setLevel(NmsPayloads.SetLevel p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (NmsAttachments.installed(player).find(p.spellId()).isEmpty()) return;
            applyInstall(player, p.spellId(), p.level());
        });
    }

    public static void uninstall(NmsPayloads.Uninstall p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            NmsAttachments.installed(player).remove(p.spellId());
            syncTo(player);
        });
    }

    private static void applyInstall(ServerPlayer player, ResourceLocation id, int requested) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        if (!InstallRules.canInstall(cap)) return;
        int level = InstallRules.clampLevel(requested, IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), cap);
        NmsAttachments.installed(player).put(id, level);
        syncTo(player);
    }

    public static void syncTo(ServerPlayer player) {
        LearnedSpells l = NmsAttachments.learned(player);
        InstalledSpells in = NmsAttachments.installed(player);
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncLearned(l.view()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncInstalled(in.entries()));
        // Re-equip the virtual spellbook so Iron's keybind casting AND addons (incantation, etc.)
        // that scan equipped spellbooks find the installed loadout. Authoritative: re-applied here
        // on every install/uninstall/setLevel/learn change and on login.
        com.nms.nomorespellbooks.curio.VirtualSpellbookManager.sync(player);
    }
}
