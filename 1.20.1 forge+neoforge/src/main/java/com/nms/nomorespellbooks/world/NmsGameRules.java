package com.nms.nomorespellbooks.world;

import com.nms.nomorespellbooks.network.NmsNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * Per-world settings, expressed as vanilla game rules rather than mod config.
 *
 * <p>Game rules are the Minecraft-standard shape for a setting that belongs to a save rather than to
 * an installation: they live in {@code level.dat}, they are per-world, they are editable from the
 * world-creation screen, and they are settable in game with {@code /gamerule <name> <value>} (op
 * only, exactly like every vanilla rule). That is what the settings here need, so no bespoke command
 * or config file is introduced for them.</p>
 *
 * <pre>
 *   /gamerule nmsSpellLearnTakesTime true
 *   /gamerule nmsSpellLearnTimeTicks 400
 *   /gamerule nmsSpellLearnTimeTicksPerLevel 200
 *   /gamerule nmsSpellInstallTakesTime true
 *   /gamerule nmsSpellInstallTimeTicks 100
 *   /gamerule nmsSpellTeachEnabled true
 *   /gamerule nmsSpellTeachRange 8
 *   /gamerule nmsSpellTeachLocksCodex true
 *   /gamerule nmsPresetSwapTakesTime true
 * </pre>
 *
 * <p>{@code nmsSpellLearnTimeTicks} / {@code ...PerLevel} are the fallback used for any spell the
 * datapack learn-time table does not mention; see {@link com.nms.nomorespellbooks.data.SpellTimes}
 * for the per-spell overrides.</p>
 *
 * <p>Every rule carries a change callback that re-broadcasts the whole settings snapshot to all
 * connected players, so a {@code /gamerule} edit takes effect in an open codex immediately.</p>
 */
public final class NmsGameRules {
    private NmsGameRules() {}

    public static GameRules.Key<GameRules.BooleanValue> LEARN_TAKES_TIME;
    public static GameRules.Key<GameRules.IntegerValue> LEARN_TIME_TICKS;
    public static GameRules.Key<GameRules.IntegerValue> LEARN_TIME_PER_LEVEL;
    public static GameRules.Key<GameRules.BooleanValue> INSTALL_TAKES_TIME;
    public static GameRules.Key<GameRules.BooleanValue> PRESET_SWAP_TAKES_TIME;
    public static GameRules.Key<GameRules.IntegerValue> INSTALL_TIME_TICKS;
    public static GameRules.Key<GameRules.BooleanValue> TEACH_ENABLED;
    public static GameRules.Key<GameRules.IntegerValue> TEACH_RANGE;
    public static GameRules.Key<GameRules.BooleanValue> TEACH_LOCKS_CODEX;

    /**
     * Registers the rules. Must run before a level is loaded (called from common setup), because
     * {@code GameRules} snapshots the registered types when it builds a save's rule set.
     */
    public static void register() {
        if (LEARN_TAKES_TIME != null) return; // defensive: registering twice would throw

        LEARN_TAKES_TIME = GameRules.register("nmsSpellLearnTakesTime", GameRules.Category.PLAYER,
            GameRules.BooleanValue.create(false, (server, v) -> broadcast(server)));
        LEARN_TIME_TICKS = GameRules.register("nmsSpellLearnTimeTicks", GameRules.Category.PLAYER,
            GameRules.IntegerValue.create(400, (server, v) -> broadcast(server)));
        LEARN_TIME_PER_LEVEL = GameRules.register("nmsSpellLearnTimeTicksPerLevel", GameRules.Category.PLAYER,
            GameRules.IntegerValue.create(200, (server, v) -> broadcast(server)));
        INSTALL_TAKES_TIME = GameRules.register("nmsSpellInstallTakesTime", GameRules.Category.PLAYER,
            GameRules.BooleanValue.create(false, (server, v) -> broadcast(server)));
        INSTALL_TIME_TICKS = GameRules.register("nmsSpellInstallTimeTicks", GameRules.Category.PLAYER,
            GameRules.IntegerValue.create(100, (server, v) -> broadcast(server)));
        PRESET_SWAP_TAKES_TIME = GameRules.register("nmsPresetSwapTakesTime", GameRules.Category.PLAYER,
            GameRules.BooleanValue.create(true, (server, v) -> broadcast(server)));
        TEACH_ENABLED = GameRules.register("nmsSpellTeachEnabled", GameRules.Category.PLAYER,
            GameRules.BooleanValue.create(true, (server, v) -> broadcast(server)));
        TEACH_RANGE = GameRules.register("nmsSpellTeachRange", GameRules.Category.PLAYER,
            GameRules.IntegerValue.create(8, (server, v) -> broadcast(server)));
        TEACH_LOCKS_CODEX = GameRules.register("nmsSpellTeachLocksCodex", GameRules.Category.PLAYER,
            GameRules.BooleanValue.create(true, (server, v) -> broadcast(server)));
    }

    // ---- reads -----------------------------------------------------------
    // A null level (or a level whose rules predate registration) falls back to the defaults above,
    // so these are safe to call from anywhere on the server.

    public static boolean learnTakesTime(@Nullable Level level) {
        return bool(level, LEARN_TAKES_TIME, false);
    }

    public static int learnTimeTicks(@Nullable Level level) {
        return Math.max(0, integer(level, LEARN_TIME_TICKS, 400));
    }

    public static int learnTimePerLevel(@Nullable Level level) {
        return Math.max(0, integer(level, LEARN_TIME_PER_LEVEL, 200));
    }

    public static boolean installTakesTime(@Nullable Level level) {
        return bool(level, INSTALL_TAKES_TIME, false);
    }

    public static int installTimeTicks(@Nullable Level level) {
        return Math.max(0, integer(level, INSTALL_TIME_TICKS, 100));
    }

    /**
     * Whether swapping to a preset takes install time (only while nmsSpellInstallTakesTime is on).
     * Off: swaps are instant even when single installs are timed.
     */
    public static boolean presetSwapTakesTime(@Nullable Level level) {
        return bool(level, PRESET_SWAP_TAKES_TIME, true);
    }

    /** Whether players may teach each other spells in this world: the allowTeaching config and the rule. */
    public static boolean teachEnabled(@Nullable Level level) {
        return com.nms.nomorespellbooks.Config.allowTeaching() && bool(level, TEACH_ENABLED, true);
    }

    /** How far apart a teacher and learner may be during a timed teaching; 0 = unlimited. */
    public static int teachRange(@Nullable Level level) {
        return Math.max(0, integer(level, TEACH_RANGE, 8));
    }

    /**
     * Whether a teaching session (teacher or learner) blocks every other codex action until it ends
     * or is cancelled. Off: only starting a second task is refused, as before 1.5.0.
     */
    public static boolean teachLocksCodex(@Nullable Level level) {
        return bool(level, TEACH_LOCKS_CODEX, true);
    }

    private static boolean bool(@Nullable Level level, GameRules.Key<GameRules.BooleanValue> key, boolean def) {
        GameRules rules = rules(level);
        if (rules == null || key == null) return def;
        try { return rules.getBoolean(key); } catch (Throwable t) { return def; }
    }

    private static int integer(@Nullable Level level, GameRules.Key<GameRules.IntegerValue> key, int def) {
        GameRules rules = rules(level);
        if (rules == null || key == null) return def;
        try { return rules.getInt(key); } catch (Throwable t) { return def; }
    }

    @Nullable
    private static GameRules rules(@Nullable Level level) {
        return level == null ? null : level.getGameRules();
    }

    private static void broadcast(MinecraftServer server) {
        if (server == null) return;
        for (var player : server.getPlayerList().getPlayers()) NmsNetwork.sendSettings(player);
    }
}
