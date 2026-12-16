package appeng.util.item;

import java.util.Collections;

import org.junit.Test;

import appeng.api.storage.data.IAEItemStack;

import static org.junit.Assert.assertFalse;

public class MeaningfulItemIteratorTest {

    @Test
    public void supportsTheBundledHashBasedItemListConstructor() {
        final MeaningfulItemIterator<IAEItemStack> iterator = new MeaningfulItemIterator<>(
                Collections.<IAEItemStack>emptyList().iterator());

        assertFalse(iterator.hasNext());
    }
}
