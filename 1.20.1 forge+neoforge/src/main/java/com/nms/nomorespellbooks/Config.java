package com.nms.nomorespellbooks;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    // COMMON
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue CONSUME_SCROLL;

    // CLIENT
    public static final ForgeConfigSpec CLIENT_SPEC;
    private static final ForgeConfigSpec.IntValue UI_STYLE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        CONSUME_SCROLL = b.comment("Consume one scroll when learning a spell through the UI.")
            .define("consumeScrollOnLearn", true);
        // The installed-loadout cap used to live here. It is a per-world, op-tunable setting, so it
        // moved to the nmsMaxInstalledSpells game rule (/gamerule nmsMaxInstalledSpells <n>) along with
        // the learn/install timing rules; see NmsGameRules. An old value left in the config file is
        // ignored.
        SPEC = b.build();

        ForgeConfigSpec.Builder c = new ForgeConfigSpec.Builder();
        UI_STYLE = c.comment(
                "Which Spell Codex UI to show.",
                "0 = default (Tensura style)",
                "1 = Minecraft style (book)")
            .defineInRange("uiStyle", 0, 0, 1);
        CLIENT_SPEC = c.build();
    }

    public static boolean consumeScrollOnLearn() { return CONSUME_SCROLL.get(); }

    /** Codex UI style; any unexpected value falls back to 0 (default). */
    public static int uiStyle() {
        int v = UI_STYLE.get();
        return (v == 0 || v == 1) ? v : 0;
    }

    private Config() {}
}
