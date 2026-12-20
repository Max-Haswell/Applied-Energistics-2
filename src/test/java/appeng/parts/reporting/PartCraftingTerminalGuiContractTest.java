package appeng.parts.reporting;

import appeng.api.parts.ICraftingTerminal;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class PartCraftingTerminalGuiContractTest {

    @Test
    public void implementsHostContractRequiredByCraftingTerminalGui() {
        assertTrue(ICraftingTerminal.class.isAssignableFrom(PartCraftingTerminal.class));
    }
}
