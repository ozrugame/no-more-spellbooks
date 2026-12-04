package com.nms.nomorespellbooks.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.network.NmsServerHandler;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Server commands for granting and revoking spells.
 *
 * <pre>
 *   /nomorespellbooks_learn_spell all                       (self)
 *   /nomorespellbooks_learn_spell &lt;spell&gt; [level]            (self)
 *   /nomorespellbooks_learn_spell &lt;targets&gt; all
 *   /nomorespellbooks_learn_spell &lt;targets&gt; &lt;spell&gt; [level]
 *   /nomorespellbooks_unlearn all                           (self)
 *   /nomorespellbooks_unlearn &lt;spell&gt;                        (self)
 *   /nomorespellbooks_unlearn &lt;targets&gt; all
 *   /nomorespellbooks_unlearn &lt;targets&gt; &lt;spell&gt;
 * </pre>
 *
 * <p>Everyone may run the commands. The target-less forms always act on the caller, so non-ops can
 * use them without a selector (vanilla blocks {@code @s} for non-ops). The {@code <targets>} forms
 * additionally require op (permission level 2) to reach anyone other than the caller. For non-ops,
 * {@code learn} only grants spells they actually hold a learnable scroll for — exactly the codex
 * "Learn" button rule. Ops learn any spell at any level (default = the spell's max).</p>
 */
public final class NmsCommands {
    private NmsCommands() {}

    private static final int OP_LEVEL = 2;

    /** Suggest learnable spell ids: every enabled spell for ops, otherwise the caller's scrolls. */
    private static final SuggestionProvider<CommandSourceStack> LEARN_SUGGEST = (ctx, builder) -> {
        ServerPlayer self = ctx.getSource().getPlayer();
        List<ResourceLocation> ids = new ArrayList<>();
        if (ctx.getSource().hasPermission(OP_LEVEL) || self == null) {
            for (AbstractSpell s : IronsSpellsBridge.enabledSpells()) ids.add(s.getSpellResource());
        } else {
            var inv = self.getInventory();
            for (int slot = 0; slot < inv.getContainerSize(); slot++) {
                var info = IronsSpellsBridge.readScroll(inv.getItem(slot));
                if (info != null) ids.add(info.spellId());
            }
        }
        return SharedSuggestionProvider.suggestResource(ids, builder);
    };

    /** Suggest the caller's currently-learned spell ids for unlearning. */
    private static final SuggestionProvider<CommandSourceStack> LEARNED_SUGGEST = (ctx, builder) -> {
        ServerPlayer self = ctx.getSource().getPlayer();
        Collection<ResourceLocation> ids = (self != null)
            ? NmsAttachments.learned(self).ids() : List.of();
        return SharedSuggestionProvider.suggestResource(ids, builder);
    };

    public static void register(RegisterCommandsEvent e) {
        var learn = Commands.literal("nomorespellbooks_learn_spell");
        addLearnLeaves(learn, true);                                  // self forms
        var learnTargets = Commands.argument("targets", EntityArgument.players());
        addLearnLeaves(learnTargets, false);                         // <targets> forms
        learn.then(learnTargets);
        e.getDispatcher().register(learn);

        var unlearn = Commands.literal("nomorespellbooks_unlearn");
        addUnlearnLeaves(unlearn, true);
        var unlearnTargets = Commands.argument("targets", EntityArgument.players());
        addUnlearnLeaves(unlearnTargets, false);
        unlearn.then(unlearnTargets);
        e.getDispatcher().register(unlearn);
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> void addLearnLeaves(T parent, boolean self) {
        parent.then(Commands.literal("all")
            .executes(ctx -> doLearn(ctx, self, null, -1)));
        parent.then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(LEARN_SUGGEST)
            .executes(ctx -> doLearn(ctx, self, ResourceLocationArgument.getId(ctx, "spell"), -1))
            .then(Commands.argument("level", IntegerArgumentType.integer(1))
                .executes(ctx -> doLearn(ctx, self, ResourceLocationArgument.getId(ctx, "spell"),
                    IntegerArgumentType.getInteger(ctx, "level")))));
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> void addUnlearnLeaves(T parent, boolean self) {
        parent.then(Commands.literal("all")
            .executes(ctx -> doUnlearn(ctx, self, null)));
        parent.then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(LEARNED_SUGGEST)
            .executes(ctx -> doUnlearn(ctx, self, ResourceLocationArgument.getId(ctx, "spell"))));
    }

    /** @param spellId the spell to learn, or null for "all". @param level requested level, &lt;=0 = max. */
    private static int doLearn(CommandContext<CommandSourceStack> ctx, boolean self,
                               ResourceLocation spellId, int level) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        Collection<ServerPlayer> targets = resolveTargets(ctx, self);
        if (targets == null) return 0; // failure already reported

        boolean op = src.hasPermission(OP_LEVEL);
        int total = 0;
        for (ServerPlayer t : targets) {
            int learned;
            if (op) {
                if (spellId == null) {
                    int n = 0;
                    for (AbstractSpell s : IronsSpellsBridge.enabledSpells())
                        if (NmsServerHandler.opLearn(t, s.getSpellResource(), level)) n++;
                    learned = n;
                } else {
                    learned = NmsServerHandler.opLearn(t, spellId, level) ? 1 : 0;
                }
            } else {
                // Non-ops only ever learn from scrolls they hold (spellId null = every learnable scroll).
                learned = NmsServerHandler.scrollLearn(t, spellId);
            }
            if (learned > 0) NmsServerHandler.syncTo(t);
            total += learned;
        }

        int learnedTotal = total;
        int count = targets.size();
        src.sendSuccess(() -> Component.literal("Learned " + learnedTotal + " spell(s) for "
            + count + " player(s)."), true);
        return total;
    }

    /** @param spellId the spell to unlearn, or null for "all". */
    private static int doUnlearn(CommandContext<CommandSourceStack> ctx, boolean self,
                                 ResourceLocation spellId) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!com.nms.nomorespellbooks.Config.allowUnlearn() && !src.hasPermission(OP_LEVEL)) {
            src.sendFailure(Component.translatable("message.nomorespellbooks.unlearn_disabled"));
            return 0;
        }
        Collection<ServerPlayer> targets = resolveTargets(ctx, self);
        if (targets == null) return 0;

        int total = 0;
        for (ServerPlayer t : targets) {
            int n = (spellId == null)
                ? NmsServerHandler.unlearnAllSpells(t)
                : (NmsServerHandler.unlearnSpell(t, spellId) ? 1 : 0);
            NmsServerHandler.finishUnlearn(t);
            total += n;
        }

        int unlearnedTotal = total;
        int count = targets.size();
        src.sendSuccess(() -> Component.literal("Unlearned " + unlearnedTotal + " spell(s) from "
            + count + " player(s)."), true);
        return total;
    }

    /**
     * Resolve the command's target players. The self form always returns the caller. The targets
     * form returns the parsed selection, but a non-op may only reach themselves; otherwise a failure
     * is reported and null is returned.
     */
    private static Collection<ServerPlayer> resolveTargets(CommandContext<CommandSourceStack> ctx, boolean self)
            throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (self) return List.of(src.getPlayerOrException());

        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
        if (!src.hasPermission(OP_LEVEL)) {
            ServerPlayer caller = src.getPlayer();
            if (caller == null || targets.size() != 1 || targets.iterator().next() != caller) {
                src.sendFailure(Component.literal("You can only target yourself."));
                return null;
            }
        }
        return targets;
    }
}
