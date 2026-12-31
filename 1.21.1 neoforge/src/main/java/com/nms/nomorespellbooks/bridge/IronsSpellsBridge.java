package com.nms.nomorespellbooks.bridge;

import io.redspace.ironsspellbooks.api.magic.LearnedSpellData;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Single point of contact with the Iron's Spells 'n Spellbooks API.
 *
 * <p>Verified against irons_spellbooks-1.21.1-3.16.1.jar (the compileOnly dependency).</p>
 */
public final class IronsSpellsBridge {
    private IronsSpellsBridge() {}

    /**
     * Resolve a spell by id, returning {@code null} for unknown, "none", or disabled spells.
     *
     * <p>{@code SpellRegistry.getSpell(ResourceLocation)} never returns Java null; it returns the
     * {@code none()} sentinel (a {@code NoneSpell}) when the id is unknown.</p>
     */
    @Nullable
    public static AbstractSpell spell(ResourceLocation id) {
        AbstractSpell s = SpellRegistry.getSpell(id);
        if (s == null || s == SpellRegistry.none() || !s.isEnabled()) return null;
        return s;
    }

    public static int spellMin(AbstractSpell s) { return s.getMinLevel(); }
    public static int spellMax(AbstractSpell s) { return s.getMaxLevel(); }

    /**
     * Whether this spell has to be unlocked through some other mechanic before it may be learned at
     * all — the Eldritch spells (unlocked by researching an Eldritch Manuscript) and anything else
     * gated the same way.
     *
     * <p>Deliberately asks the Iron's API rather than testing for {@code AbstractEldritchSpell} or a
     * hard-coded id list: {@code requiresLearning()} is the base-class hook, returning
     * {@code getSchoolType().requiresLearning} by default and overridden to {@code true} by
     * {@code AbstractEldritchSpell}. Any addon spell — or any addon school — that opts into unlocking
     * therefore gets gated here for free, with no per-addon support needed.</p>
     */
    public static boolean requiresUnlock(AbstractSpell s) {
        try { return s.requiresLearning(); }
        catch (Throwable t) { return false; }
    }

    /**
     * Whether {@code player} has unlocked {@code s}. Iron's records the unlock in the same synced
     * learned-spell set that {@link #markIronsLearned} writes to, and {@code AbstractSpell.isLearned}
     * reads it from the correct side automatically (client cache or server magic data).
     */
    public static boolean isUnlocked(AbstractSpell s, @Nullable Player player) {
        if (player == null) return false;
        try { return s.isLearned(player); }
        catch (Throwable t) { return true; } // never lock a spell out because of an API hiccup
    }

    /** True when the spell needs unlocking and this player has not unlocked it yet. */
    public static boolean isLockedFor(AbstractSpell s, @Nullable Player player) {
        return requiresUnlock(s) && !isUnlocked(s, player);
    }

    /** Iron's own "you have not unlocked this" message, for the codex tooltip and the chat refusal. */
    public static net.minecraft.network.chat.Component lockedMessage(AbstractSpell s) {
        try {
            var c = s.getLockedMessage();
            if (c != null) return c;
        } catch (Throwable ignored) {}
        return net.minecraft.network.chat.Component.translatable("ui.irons_spellbooks.unlearned_error");
    }

    /**
     * Builds the rich, Iron's-style description lines for a spell at a given level: the
     * "Level X (Rarity)" header, the spell's unique effect lines (effect length, damage %, …),
     * a blank separator, the mana cost + cooldown block, and the school. Mirrors what Iron's shows
     * on a scroll/spellbook entry. Each lookup is guarded so a single API hiccup never breaks the
     * whole tooltip. Client-safe (uses Iron's {@code TooltipsUtils}); call only on the client.
     */
    public static List<net.minecraft.network.chat.Component> spellTooltip(
            AbstractSpell spell, int level, @Nullable Player player) {
        List<net.minecraft.network.chat.Component> lines = new java.util.ArrayList<>();
        if (spell == null) return lines;
        int lvl = Math.max(1, level);

        // Level X (Rarity)
        try {
            // getLevelComponenet is only the (affinity-coloured) number; Iron's wraps it the same way.
            lines.add(net.minecraft.network.chat.Component.translatable("tooltip.irons_spellbooks.level",
                    io.redspace.ironsspellbooks.util.TooltipsUtils.getLevelComponenet(new SpellData(spell, lvl), player))
                .append(" ")
                .append(net.minecraft.network.chat.Component.translatable("tooltip.irons_spellbooks.rarity",
                    spell.getRarity(lvl).getDisplayName()))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        } catch (Throwable t) {
            net.minecraft.network.chat.MutableComponent c =
                net.minecraft.network.chat.Component.translatable("tooltip.irons_spellbooks.level", lvl);
            try { c.append(" (").append(spell.getRarity(lvl).getDisplayName()).append(")"); } catch (Throwable ignored) {}
            lines.add(c.withStyle(net.minecraft.ChatFormatting.GRAY));
        }

        // Unique effect lines (effect length, +% damage, etc.)
        try {
            for (net.minecraft.network.chat.MutableComponent c : spell.getUniqueInfo(lvl, player)) lines.add(c);
        } catch (Throwable ignored) {}

        // Mana cost + cooldown block.
        var castType = safeCastType(spell);
        net.minecraft.network.chat.Style infoStyle = null;
        try {
            var mana = io.redspace.ironsspellbooks.util.TooltipsUtils
                .getManaCostComponent(castType, spell.getManaCost(lvl));
            infoStyle = mana.getStyle();
            lines.add(net.minecraft.network.chat.Component.empty());
            lines.add(mana);
        } catch (Throwable ignored) {}
        try {
            double secs = spell.getSpellCooldown() / 20.0;
            String s = (secs == Math.rint(secs))
                ? (long) secs + "s"
                : String.format(java.util.Locale.ROOT, "%.2f", secs) + "s";
            var cd = net.minecraft.network.chat.Component.translatable("ui.irons_spellbooks.cooldown", s);
            if (infoStyle != null) cd.setStyle(infoStyle);
            lines.add(cd);
        } catch (Throwable ignored) {}

        // School.
        try {
            var school = spell.getSchoolType();
            if (school != null) lines.add(school.getDisplayName().copy());
        } catch (Throwable ignored) {}

        return lines;
    }

    private static io.redspace.ironsspellbooks.api.spells.CastType safeCastType(AbstractSpell spell) {
        try { return spell.getCastType(); }
        catch (Throwable t) { return io.redspace.ironsspellbooks.api.spells.CastType.INSTANT; }
    }

    @Nullable
    public static ScrollInfo readScroll(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof io.redspace.ironsspellbooks.item.Scroll)) return null;
        if (!ISpellContainer.isSpellContainer(stack)) return null;
        ISpellContainer c = ISpellContainer.get(stack);
        var active = c.getActiveSpells();
        if (active.isEmpty()) return null;
        SpellData d = active.get(0).spellData();
        return new ScrollInfo(d.getSpell().getSpellResource(), d.getLevel());
    }

    public record ScrollInfo(ResourceLocation spellId, int level) {}

    /**
     * Mark a spell as learned in Iron's own player data so that
     * {@code AbstractSpell.isLearned(player)} returns true and casting from the installed loadout
     * is permitted.
     *
     * <p>{@code AbstractSpell.isLearned} reads (server side) from
     * {@code MagicData.getPlayerMagicData(player).getSyncedData().isSpellLearned(spell)}.
     * {@link #replaceIronsLearned} puts the spell's resource in that same
     * {@code LearnedSpellData.learnedSpells} set and re-syncs to the client. Call server side.</p>
     */
    public static void markIronsLearned(Player player, ResourceLocation spellId) {
        try {
            AbstractSpell s = SpellRegistry.getSpell(spellId);
            if (s == null || s == SpellRegistry.none()) return;
            var synced = MagicData.getPlayerMagicData(player).getSyncedData();
            try {
                var known = new java.util.HashSet<>(((LearnedSpellData) ironsLearnedField().get(synced)).learnedSpells);
                known.add(s.getSpellResource());
                replaceIronsLearned(synced, known);
            } catch (ReflectiveOperationException e) { // Iron's moved the field
                synced.learnSpell(s);
            }
        } catch (Throwable t) {
            com.nms.nomorespellbooks.NoMoreSpellbooks.LOG.debug("Could not mark Iron's learned: {}", t.toString());
        }
    }

    /**
     * Make Iron's own learned-spell set match the supplied ids, plus every unlock the player has
     * earned elsewhere. Iron's exposes no single-spell "forget" call (only {@code learnSpell} and
     * {@code forgetAllSpells}), so an unlearn is realised by replacing the whole set with whatever
     * the player still has. Cheap enough for the rare unlearn action and keeps Iron's in lock-step
     * with our data. Call server side.
     *
     * <p>Iron's stores unlocks (Eldritch research and anything else behind
     * {@code requiresLearning()}) in that same set, so a blind wipe would silently destroy research
     * the player paid for — and, now that learning is gated on the unlock, would lock them out of a
     * spell permanently. Unlock-requiring spells that are currently marked learned are therefore
     * carried across the wipe regardless of whether our own store still lists them.</p>
     */
    public static void reconcileIronsLearned(Player player, java.util.Collection<ResourceLocation> learnedIds) {
        try {
            var synced = MagicData.getPlayerMagicData(player).getSyncedData();

            List<AbstractSpell> unlocks = new java.util.ArrayList<>();
            for (AbstractSpell s : enabledSpells()) {
                if (requiresUnlock(s) && synced.isSpellLearned(s)) unlocks.add(s);
            }

            java.util.Set<ResourceLocation> known = new java.util.HashSet<>();
            for (AbstractSpell s : unlocks) known.add(s.getSpellResource());
            for (ResourceLocation id : learnedIds) {
                AbstractSpell s = SpellRegistry.getSpell(id);
                if (s != null && s != SpellRegistry.none()) known.add(s.getSpellResource());
            }
            try {
                replaceIronsLearned(synced, known);
            } catch (ReflectiveOperationException e) { // Iron's moved the field
                synced.forgetAllSpells();
                for (ResourceLocation id : known) synced.learnSpell(SpellRegistry.getSpell(id));
            }
        } catch (Throwable t) {
            com.nms.nomorespellbooks.NoMoreSpellbooks.LOG.debug("Could not reconcile Iron's learned: {}", t.toString());
        }
    }

    /**
     * Swap in a new learned set and sync it. Iron's sync packet keeps a reference to the player's data
     * and NeoForge encodes it later on the network thread, so changing the set in place (what Iron's
     * {@code learnSpell} and {@code forgetAllSpells} do) while a packet waits throws
     * ConcurrentModificationException there and disconnects the player.
     */
    private static void replaceIronsLearned(SyncedSpellData synced, java.util.Set<ResourceLocation> spells)
            throws ReflectiveOperationException {
        LearnedSpellData next = new LearnedSpellData();
        next.learnedSpells.addAll(spells);
        java.lang.invoke.VarHandle.releaseFence(); // the filled set is visible before the swap is
        ironsLearnedField().set(synced, next);
        synced.doSync();
    }

    private static java.lang.reflect.Field ironsLearnedField() throws NoSuchFieldException {
        java.lang.reflect.Field f = SyncedSpellData.class.getDeclaredField("learnedSpellData");
        f.setAccessible(true);
        return f;
    }

    /** Every enabled spell registered with Iron's (empty list if the registry is unavailable). */
    public static List<AbstractSpell> enabledSpells() {
        try { return SpellRegistry.getEnabledSpells(); }
        catch (Throwable t) { return java.util.List.of(); }
    }

    /**
     * Build a virtual (never-given-to-the-player) spellbook stack pre-loaded with the supplied
     * spells. Used to feed Iron's casting code the player's installed loadout.
     *
     * <p>Uses {@code IRON_SPELL_BOOK} as a generic mid-tier spellbook: Iron's exposes no plain
     * {@code SPELL_BOOK}, only tiered books (WIMPY/COPPER/IRON/GOLD/DIAMOND/...). The book is
     * created as a spell-wheel container that does not require equipping.</p>
     */
    public static ItemStack buildVirtualSpellbook(List<SpellData> spells) {
        ItemStack book = new ItemStack(ItemRegistry.IRON_SPELL_BOOK.get());
        ISpellContainer container = ISpellContainer.create(Math.max(1, spells.size()), true, false);
        ISpellContainerMutable mutable = container.mutableCopy();
        for (int i = 0; i < spells.size(); i++) {
            SpellData sd = spells.get(i);
            mutable.addSpellAtIndex(sd.getSpell(), sd.getLevel(), i, false);
        }
        ISpellContainer.set(book, mutable.toImmutable());
        return book;
    }

    public static SpellData spellData(AbstractSpell spell, int level) { return new SpellData(spell, level); }

    /**
     * One ink item matching the spell's rarity at the given level, or {@code null} if Iron's cannot
     * resolve it. Iron's ink is tiered by rarity (Common…Legendary) and has no level of its own, so
     * the spell's own rarity curve — including Iron's rarity config — decides the tier.
     */
    @Nullable
    public static ItemStack inkForSpellAtLevel(AbstractSpell spell, int level) {
        try {
            var rarity = spell.getRarity(Math.max(1, level));
            var ink = io.redspace.ironsspellbooks.item.InkItem.getInkForRarity(rarity);
            if (ink == null) return null;
            return new ItemStack(ink);
        } catch (Throwable t) {
            com.nms.nomorespellbooks.NoMoreSpellbooks.LOG.debug("Could not resolve refund ink: {}", t.toString());
            return null;
        }
    }

    /** Installed (spell, level) list for a player, skipping unknown/disabled spells. */
    public static List<SpellData> installedSpellData(Player p) {
        var out = new java.util.ArrayList<SpellData>();
        if (p.level().isClientSide) {
            // Client: authoritative store is the server attachment, synced to NmsClientData (Task 4).
            for (var e : com.nms.nomorespellbooks.client.NmsClientData.INSTALLED) {
                AbstractSpell s = spell(e.spellId());
                if (s != null) out.add(new SpellData(s, e.level()));
            }
        } else {
            for (var e : com.nms.nomorespellbooks.data.NmsAttachments.installed(p).entries()) {
                AbstractSpell s = spell(e.spellId());
                if (s != null) out.add(new SpellData(s, e.level()));
            }
        }
        return out;
    }
}
