package appeng.tile.storage;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import appeng.api.util.AEColor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TileDriveBinaryCompatibilityTest {

    @Test
    public void keepsColorAccessorUsedByBundledDriveRenderer() throws Exception {
        final Method getColor = TileDrive.class.getDeclaredMethod("getColor");

        assertEquals(AEColor.class, getColor.getReturnType());
        assertTrue(Modifier.isPublic(getColor.getModifiers()));
    }
}
