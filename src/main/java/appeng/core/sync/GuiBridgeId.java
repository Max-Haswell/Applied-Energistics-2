package appeng.core.sync;

/** Packs the GuiBridge ordinal into bits 5+ and reserves the low five bits for GUI flags. */
public final class GuiBridgeId {

    private static final int BRIDGE_ORDINAL_SHIFT = 5;

    private GuiBridgeId() {}

    public static int encode(final int bridgeOrdinal, final int flags) {
        return (bridgeOrdinal << BRIDGE_ORDINAL_SHIFT) | flags;
    }
}
