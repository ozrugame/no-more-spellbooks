package com.nms.nomorespellbooks.logic;

/**
 * What releasing a dragged codex icon does. Only the drops listed here act; every other release is
 * ignored, so a sloppy drag can never do something the player did not mean. Uses its own enums so
 * the rules are testable without loading the codex screens.
 */
public final class DropRules {
    private DropRules() {}

    /** The tab the icon was dragged from. */
    public enum Source { INSTALLED, LEARNED, LEARN, TEACH }

    /** Where the pointer was released. */
    public enum Target { GRID, TAB_INSTALLED, TAB_LEARNED, TAB_LEARN, TAB_TEACH, OUTSIDE, NONE }

    public enum Action { REORDER, INSTALL, UNINSTALL, LEARN, NONE }

    /** @param searching a search filter is active, so the grid does not show the full order */
    public static Action of(Source source, Target target, boolean searching) {
        return switch (source) {
            case INSTALLED -> switch (target) {
                case GRID -> searching ? Action.NONE : Action.REORDER;
                case TAB_LEARNED, OUTSIDE -> Action.UNINSTALL;
                default -> Action.NONE;
            };
            case LEARNED -> target == Target.TAB_INSTALLED ? Action.INSTALL : Action.NONE;
            case LEARN -> target == Target.TAB_LEARNED ? Action.LEARN : Action.NONE;
            case TEACH -> Action.NONE;
        };
    }
}
