package appeng.integration.modules.NEIHelpers;

import net.minecraft.util.EnumChatFormatting;

import codechicken.nei.SearchTokenParser;
import codechicken.nei.api.ItemFilter;

/**
 * Compatibility stub for AE2's legacy global NEI cell search provider.
 *
 * <p>The legacy provider is registered by the bundled NEI integration. Returning no filter and NEVER prevents it from
 * participating in ordinary NEI searches, which must be handled by NEI itself.</p>
 */
public class NEICellSearchFilter implements SearchTokenParser.ISearchParserProvider {

    @Override
    public ItemFilter getFilter(String searchText) {
        return null;
    }

    @Override
    public char getPrefix() {
        return 0;
    }

    @Override
    public EnumChatFormatting getHighlightedColor() {
        return null;
    }

    @Override
    public SearchTokenParser.SearchMode getSearchMode() {
        return SearchTokenParser.SearchMode.NEVER;
    }
}
