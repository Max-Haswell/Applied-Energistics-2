package appeng.recipes;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

public class ResolvedItemResultTest {

    @Test
    public void returnsCopiesWithTheRequestedQuantity() {
        final Item item = new Item();
        final ItemStack source = new ItemStack(item, 1, 7);
        final ResolvedItemResult result = new ResolvedItemResult(source);

        source.stackSize = 12;
        final ItemStack resolved = result.getStack(3);
        resolved.stackSize = 24;

        final ItemStack secondResolution = result.getStack(1);
        assertNotSame(source, resolved);
        assertNotSame(resolved, secondResolution);
        assertSame(item, secondResolution.getItem());
        assertEquals(7, secondResolution.getItemDamage());
        assertEquals(1, secondResolution.stackSize);
    }
}
