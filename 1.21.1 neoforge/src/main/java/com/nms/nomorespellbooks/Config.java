package com.nms.nomorespellbooks;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    // COMMON
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CONSUME_SCROLL;
    private static final ModConfigSpec.BooleanValue REFUND_INK;
    private static final ModConfigSpec.BooleanValue ENABLE_SLOTS;
    private static final ModConfigSpec.IntValue DEFAULT_SLOTS;
    private static final ModConfigSpec.BooleanValue ALLOW_UNLEARN;
    private static final ModConfigSpec.BooleanValue ALLOW_TEACHING;

    // CLIENT
    public static final ModConfigSpec CLIENT_SPEC;
    private static final ModConfigSpec.IntValue UI_STYLE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CONSUME_SCROLL = b.comment("Consume one scroll when learning a spell through the UI.")
            .define("consumeScrollOnLearn", true);
        // The installed-loadout cap used to live here, then in the nmsMaxInstalledSpells game rule.
        // Since 1.5.0 it is a per-player slot budget: the nomorespellbooks:spell_slots attribute,
        // switched on by enableSpellSlots below. An old value left in the config file is ignored.
        REFUND_INK = b.comment(
                "Refund scroll-crafting ink when a spell is unlearned.",
                "The ink tier is the spell's rarity at half the level it was learned at.")
            .define("refundInkOnUnlearn", true);
        ENABLE_SLOTS = b.comment(
                "Limit installed spells by spell slots.",
                "Each spell costs slots (1 unless a datapack's nms_spell_costs table says otherwise) and",
                "a player's budget is their nomorespellbooks:spell_slots attribute.",
                "false = no limit at all; the attribute and the cost table are ignored.")
            .define("enableSpellSlots", false);
        DEFAULT_SLOTS = b.comment(
                "Spell slots a player starts with: written to their spell_slots attribute base the first",
                "time they join. Later changes only affect players who have not joined yet; use",
                "/attribute <player> nomorespellbooks:spell_slots base set <n> for existing players.")
            .defineInRange("defaultSpellSlots", 10, 0, 1024);

        b.comment("Switch codex features off for every world on this server or pack.").push("features");
        ALLOW_UNLEARN = b.comment(
                "Players can forget a learned spell (the Unlearn button and the self form of",
                "/nomorespellbooks_unlearn). Ops can still use the command either way.")
            .define("allowUnlearn", true);
        ALLOW_TEACHING = b.comment(
                "Players can teach spells to each other. false hides the Teach tab in every world,",
                "whatever the nmsSpellTeachEnabled game rule says.")
            .define("allowTeaching", true);
        b.pop();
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
    public static boolean enableSpellSlots() { return ENABLE_SLOTS.get(); }
    public static int defaultSpellSlots() { return DEFAULT_SLOTS.get(); }
    public static boolean allowUnlearn() { return ALLOW_UNLEARN.get(); }
    public static boolean allowTeaching() { return ALLOW_TEACHING.get(); }

    /** Codex UI style; any unexpected value falls back to 0 (default). */
    public static int uiStyle() {
        int v = UI_STYLE.get();
        return (v == 0 || v == 1) ? v : 0;
    }

    private Config() {}
}
