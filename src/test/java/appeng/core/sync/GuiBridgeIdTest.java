package appeng.core.sync;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GuiBridgeIdTest {

    @Test
    public void keepsBridgeOrdinalAboveGuiFlags() {
        final int guiOrdinal = 1; // GUI_ME follows the GUI_Handler sentinel in GuiBridge.
        final int side = 2;
        final int worldGuiId = GuiBridgeId.encode(guiOrdinal, side);
        final int stemGuiId = GuiBridgeId.encode(guiOrdinal, side | (1 << 3));

        assertEquals(guiOrdinal, worldGuiId >> 5);
        assertEquals(side, worldGuiId & 0x07);
        assertEquals(guiOrdinal, stemGuiId >> 5);
        assertEquals(1, (stemGuiId >> 3) & 0x01);
    }
}
