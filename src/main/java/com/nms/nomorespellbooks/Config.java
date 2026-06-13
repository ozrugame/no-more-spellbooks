package com.nms.nomorespellbooks;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CONSUME_SCROLL;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CONSUME_SCROLL = b.comment("Consume one scroll when learning a spell through the UI.")
            .define("consumeScrollOnLearn", true);
        SPEC = b.build();
    }

    public static boolean consumeScrollOnLearn() { return CONSUME_SCROLL.get(); }

    private Config() {}
}
