package com.nms.nomorespellbooks.data;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import java.util.function.Supplier;

public final class NmsAttachments {
    public static final DeferredRegister<AttachmentType<?>> TYPES =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, NoMoreSpellbooks.MODID);

    public static final Supplier<AttachmentType<LearnedSpells>> LEARNED =
        TYPES.register("learned_spells", () -> AttachmentType
            .<LearnedSpells>builder((Supplier<LearnedSpells>) LearnedSpells::new)
            .serialize(LearnedSpells.CODEC)
            .copyOnDeath()
            .build());

    public static final Supplier<AttachmentType<InstalledSpells>> INSTALLED =
        TYPES.register("installed_spells", () -> AttachmentType
            .<InstalledSpells>builder((Supplier<InstalledSpells>) InstalledSpells::new)
            .serialize(InstalledSpells.CODEC)
            .copyOnDeath()
            .build());

    public static final Supplier<AttachmentType<ActiveTask>> TASK =
        TYPES.register("active_task", () -> AttachmentType
            .<ActiveTask>builder((Supplier<ActiveTask>) ActiveTask::new)
            .serialize(ActiveTask.CODEC)
            .copyOnDeath()
            .build());

    public static LearnedSpells learned(Player p) { return p.getData(LEARNED.get()); }
    public static InstalledSpells installed(Player p) { return p.getData(INSTALLED.get()); }

    /**
     * The player's in-progress learn/install task, when the world's game rules make those take time.
     * Persisted like the other stores, so research survives a logout.
     */
    public static ActiveTask task(Player p) { return p.getData(TASK.get()); }

    private NmsAttachments() {}
}
