package com.nms.nomorespellbooks.bridge;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.api.spells.SpellData;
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
     * {@code SyncedSpellData.learnSpell(spell)} adds the spell's resource to that same
     * {@code LearnedSpellData.learnedSpells} set and re-syncs to the client. Call server side.</p>
     */
    public static void markIronsLearned(Player player, ResourceLocation spellId) {
        try {
            AbstractSpell s = SpellRegistry.getSpell(spellId);
            if (s == null || s == SpellRegistry.none()) return;
            MagicData.getPlayerMagicData(player).getSyncedData().learnSpell(s);
        } catch (Throwable t) {
            com.nms.nomorespellbooks.NoMoreSpellbooks.LOG.debug("Could not mark Iron's learned: {}", t.toString());
        }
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
