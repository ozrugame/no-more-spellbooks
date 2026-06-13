package com.nms.nomorespellbooks.curio;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.List;
import java.util.Optional;

/**
 * Keeps a virtual spellbook (built from the player's installed spells) equipped in a dedicated,
 * non-user-facing Curios slot ({@value #SLOT}) so that EVERY mod that scans equipped spellbooks
 * (Iron's own {@code SpellSelectionManager#initCurioItems}, the {@code incantation}/{@code voicespells}
 * addon, etc.) finds it naturally. Casting then works with {@code CastSource.SPELLBOOK} without any
 * per-mod patches or mixins.
 *
 * <p>The contents are authoritative server-side: {@link #sync(ServerPlayer)} re-applies the book on
 * every install/uninstall/setLevel/learn change, on login, on respawn, and on dimension change, so
 * any client tampering with the slot self-heals on the next sync.</p>
 *
 * <p>Verified against curios-neoforge-9.5.1+1.21.1:
 * <pre>
 *   CuriosApi.getCuriosInventory(LivingEntity) -> Optional&lt;ICuriosItemHandler&gt;
 *   ICuriosItemHandler.getStacksHandler(String) -> Optional&lt;ICurioStacksHandler&gt;
 *   ICurioStacksHandler.getStacks() -> IDynamicStackHandler (extends IItemHandlerModifiable)
 *   IDynamicStackHandler.setStackInSlot(int, ItemStack)
 * </pre></p>
 */
public final class VirtualSpellbookManager {
    private VirtualSpellbookManager() {}

    /** Identifier of the dedicated Curios slot, defined in data/nomorespellbooks/curios/slots/spell_codex.json. */
    public static final String SLOT = "spell_codex";

    /**
     * Rebuild and re-equip the virtual spellbook for {@code player} based on their current installed
     * loadout. If the loadout is empty the slot is cleared. Server-side only.
     */
    public static void sync(ServerPlayer player) {
        try {
            List<SpellData> installed = IronsSpellsBridge.installedSpellData(player);
            ItemStack book = installed.isEmpty()
                ? ItemStack.EMPTY
                : IronsSpellsBridge.buildVirtualSpellbook(installed);

            CuriosApi.getCuriosInventory(player).ifPresent(handler -> {
                Optional<ICurioStacksHandler> opt = handler.getStacksHandler(SLOT);
                NoMoreSpellbooks.LOG.debug(
                    "VirtualSpellbook sync: player={} installedCount={} ids={} handlerFound={}",
                    player.getGameProfile().getName(), installed.size(),
                    installed.stream().map(d -> d.getSpell().getSpellResource() + "@" + d.getLevel())
                        .toList(),
                    opt.isPresent());
                if (opt.isEmpty()) {
                    NoMoreSpellbooks.LOG.warn(
                        "Curios slot '{}' is not present for {} - virtual spellbook not equipped. "
                            + "Is the slot datapack loaded?", SLOT, player.getGameProfile().getName());
                    return;
                }
                IDynamicStackHandler stacks = opt.get().getStacks();
                if (stacks.getSlots() < 1) return;
                stacks.setStackInSlot(0, book);
            });
        } catch (Throwable t) {
            NoMoreSpellbooks.LOG.error("Failed to sync virtual spellbook for {}: {}",
                player.getGameProfile().getName(), t.toString());
        }
    }
}
