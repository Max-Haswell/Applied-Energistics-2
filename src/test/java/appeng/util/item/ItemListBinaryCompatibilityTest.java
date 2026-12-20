package appeng.util.item;

import org.junit.Test;

import appeng.core.api.ApiStorage;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ItemListBinaryCompatibilityTest {

    @Test
    public void retainsBothConstructorsUsedByApiStorage() {
        assertNotNull(new ApiStorage().createItemList());
        assertNotNull(new ApiStorage().createSortedItemList());
    }

    @Test
    public void reportsItsAlwaysSortedBackingMap() {
        ItemList list = new ItemList(false);

        assertTrue(list.isSorted());
        assertSame(list, list.toSorted());
    }
}
