package appeng.tile.storage;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import appeng.api.config.AccessRestriction;
import appeng.api.util.AEColor;
import appeng.api.util.IConfigManager;
import appeng.api.util.IConfigurableObject;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TileDriveBinaryCompatibilityTest {

    @Test
    public void keepsColorAccessorUsedByBundledDriveRenderer() throws Exception {
        final Method getColor = TileDrive.class.getDeclaredMethod("getColor");

        assertEquals(AEColor.class, getColor.getReturnType());
        assertTrue(Modifier.isPublic(getColor.getModifiers()));
    }

    @Test
    public void keepsConfigManagerAccessorUsedByDriveContainer() throws Exception {
        final Method getConfigManager = TileDrive.class.getDeclaredMethod("getConfigManager");

        assertEquals(IConfigManager.class, getConfigManager.getReturnType());
        assertTrue(Modifier.isPublic(getConfigManager.getModifiers()));
        assertFalse(Modifier.isStatic(getConfigManager.getModifiers()));
        assertTrue(IConfigurableObject.class.isAssignableFrom(TileDrive.class));
    }

    @Test
    public void keepsReshuffleAccessAccessorUsedByBundledDriveWatcher() throws Exception {
        final Method getReshuffleAccess = TileDrive.class.getDeclaredMethod("getReshuffleAccess");

        assertEquals(AccessRestriction.class, getReshuffleAccess.getReturnType());
        assertTrue(Modifier.isPublic(getReshuffleAccess.getModifiers()));
        assertFalse(Modifier.isStatic(getReshuffleAccess.getModifiers()));
    }
}
