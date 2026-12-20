package appeng.integration.modules.NEIHelpers;

import java.util.regex.Pattern;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class NEICellSearchFilterTest {

    @Test
    public void keepsNEISearchByOrdinaryItemName() {
        final ItemStack stack = new ItemStack(new Item());
        stack.setStackDisplayName("test item name");

        final NEICellSearchFilter.Filter filter = new NEICellSearchFilter.Filter(Pattern.compile("test item name"));

        assertTrue(filter.matches(stack));
    }
}
