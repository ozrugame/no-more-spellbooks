package com.nms.nomorespellbooks.event;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Injects the player's installed-spell loadout into Iron's spell selection so it is castable without
 * holding or equipping a spellbook — the same approach the 1.20.1 build uses, no Curios slot needed.
 *
 * <p>Iron's posts {@link SpellSelectionManager.SpellSelectionEvent} (a NeoForge
 * {@code PlayerEvent}) while building the selection list — on BOTH the client (the spell wheel / HUD)
 * and the server. The server cast path casts the selected option with {@code ItemStack.EMPTY}, so no
 * real spellbook item is needed anywhere. Adding each installed spell as a {@code SPELLBOOK}-source
 * option (slot name {@value #SPELLBOOK_SLOT}, the only slot for which
 * {@code SelectionOption.getCastSource()} returns {@code SPELLBOOK}) makes the codex loadout
 * selectable and castable, while leaving Iron's real spellbook slot free — a player may still equip
 * an ordinary spellbook there purely for its stat bonuses.</p>
 */
public final class SpellSelectionHandler {
    private SpellSelectionHandler() {}

    /** Iron's spellbook slot id (value of {@code io.redspace.ironsspellbooks.compat.Curios.SPELLBOOK_SLOT}). */
    private static final String SPELLBOOK_SLOT = "spellbook";

    public static void onSpellSelection(SpellSelectionManager.SpellSelectionEvent event) {
        Player player = event.getEntity();
        if (player == null) return;
        List<SpellData> installed = IronsSpellsBridge.installedSpellData(player);
        if (installed.isEmpty()) return;

        SpellSelectionManager mgr = event.getManager();
        // Append after any spells an ordinary equipped spellbook already contributed to this slot,
        // so our slot indices stay unique.
        int slotIndex = mgr.getSpellsForSlot(SPELLBOOK_SLOT).size();
        for (SpellData sd : installed) {
            event.addSelectionOption(sd, SPELLBOOK_SLOT, slotIndex++);
        }
    }
}
