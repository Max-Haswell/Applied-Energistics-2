package appeng.integration.modules.NEIHelpers;

import java.util.regex.Pattern;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import codechicken.nei.SearchTokenParser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class NEICellSearchFilterTest {

    @Test
    public void onlyParticipatesInExplicitCellSearches() {
        NEICellSearchFilter provider = new NEICellSearchFilter();

        assertEquals(';', provider.getPrefix());
        assertEquals(SearchTokenParser.SearchMode.PREFIX, provider.getSearchMode());
    }

    @Test
    public void cellContentFilterDoesNotMatchAnOrdinaryItem() {
        ItemStack stack = new ItemStack(new Item());
        NEICellSearchFilter.Filter filter = new NEICellSearchFilter.Filter(Pattern.compile("item"));

        assertFalse(filter.matches(stack));
    }
}
