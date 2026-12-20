package appeng.integration.modules.NEIHelpers;

import org.junit.Test;

import codechicken.nei.SearchTokenParser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class NEICellSearchFilterTest {

    @Test
    public void doesNotParticipateInGlobalItemSearch() {
        NEICellSearchFilter provider = new NEICellSearchFilter();

        assertEquals('\0', provider.getPrefix());
        assertEquals(SearchTokenParser.SearchMode.NEVER, provider.getSearchMode());
        assertNull(provider.getFilter("stone"));
    }
}
