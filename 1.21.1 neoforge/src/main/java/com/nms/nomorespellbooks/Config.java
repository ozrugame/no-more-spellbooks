package com.nms.nomorespellbooks;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    // COMMON
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CONSUME_SCROLL;
    private static final ModConfigSpec.BooleanValue REFUND_INK;

    // CLIENT
    public static final ModConfigSpec CLIENT_SPEC;
    private static final ModConfigSpec.IntValue UI_STYLE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CONSUME_SCROLL = b.comment("Consume one scroll when learning a spell through the UI.")
            .define("consumeScrollOnLearn", true);
        // The installed-loadout cap used to live here. It is a per-world, op-tunable setting, so it
        // moved to the nmsMaxInstalledSpells game rule (/gamerule nmsMaxInstalledSpells <n>) along with
        // the learn/install timing rules; see NmsGameRules. An old value left in the config file is
        // ignored.
        REFUND_INK = b.comment(
                "Refund scroll-crafting ink when a spell is unlearned.",
                "The ink tier is the spell's rarity at half the level it was learned at.")
            .define("refundInkOnUnlearn", true);
        SPEC = b.build();

        ModConfigSpec.Builder c = new ModConfigSpec.Builder();
        UI_STYLE = c.comment(
                "Which Spell Codex UI to show.",
                "0 = default (Tensura style)",
                "1 = Minecraft style (book)")
            .defineInRange("uiStyle", 0, 0, 1);
        CLIENT_SPEC = c.build();
    }

    public static boolean consumeScrollOnLearn() { return CONSUME_SCROLL.get(); }
    public static boolean refundInkOnUnlearn() { return REFUND_INK.get(); }

    /** Codex UI style; any unexpected value falls back to 0 (default). */
    public static int uiStyle() {
        int v = UI_STYLE.get();
        return (v == 0 || v == 1) ? v : 0;
    }

    private Config() {}
}
