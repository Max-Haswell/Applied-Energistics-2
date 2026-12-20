package appeng.integration.modules.NEIHelpers;

import java.util.regex.Pattern;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NEICellSearchFilterTest {

    @Test
    public void matchesOrdinaryItemDisplayNames() {
        ItemStack stack = new ItemStack(new Item());
        stack.setStackDisplayName("Test Item Name");

        NEICellSearchFilter.Filter filter = new NEICellSearchFilter.Filter(
                Pattern.compile("test item", Pattern.CASE_INSENSITIVE));

        assertTrue(filter.matches(stack));
    }

    @Test
    public void doesNotMatchAnUnrelatedOrdinaryItemName() {
        ItemStack stack = new ItemStack(new Item());
        stack.setStackDisplayName("Test Item Name");

        NEICellSearchFilter.Filter filter = new NEICellSearchFilter.Filter(Pattern.compile("unrelated"));

        assertFalse(filter.matches(stack));
    }
}
