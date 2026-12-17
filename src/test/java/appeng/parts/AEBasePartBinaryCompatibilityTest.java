package appeng.parts;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import appeng.api.parts.IPartCollisionHelper;
import appeng.api.parts.IPartRenderHelper;
import net.minecraft.item.ItemStack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AEBasePartBinaryCompatibilityTest {

    @Test
    public void keepsHelpersUsedByBundledPartRenderers() throws Exception {
        final Method renderWorld = AEBasePart.class.getDeclaredMethod("getRenderWorld", IPartRenderHelper.class);
        final Method collisionWorld = AEBasePart.class.getDeclaredMethod("getRenderWorld", IPartCollisionHelper.class);
        final Method setItemStack = AEBasePart.class.getDeclaredMethod("setItemStack", ItemStack.class);

        assertTrue(Modifier.isProtected(renderWorld.getModifiers()));
        assertTrue(Modifier.isProtected(collisionWorld.getModifiers()));
        assertTrue(Modifier.isProtected(setItemStack.getModifiers()));
    }

    @Test
    public void retainsFieldsAndTypesUsedByBundledPartSubclasses() throws Exception {
        final Field proxy = AEBasePart.class.getDeclaredField("proxy");
        final Field itemStack = AEBasePart.class.getDeclaredField("is");
        final Field renderCache = AEBasePart.class.getDeclaredField("renderCache");
        final Field tile = AEBasePart.class.getDeclaredField("tile");
        final Field host = AEBasePart.class.getDeclaredField("host");
        final Field side = AEBasePart.class.getDeclaredField("side");

        assertProtected(proxy);
        assertProtected(itemStack);
        assertProtected(renderCache);
        assertProtected(tile);
        assertProtected(host);
        assertProtected(side);
        assertFalse(Modifier.isFinal(itemStack.getModifiers()));
        assertEquals(ThreadLocal.class, renderCache.getType());
    }

    private static void assertProtected(final Field field) {
        assertTrue(field.getName(), Modifier.isProtected(field.getModifiers()));
    }
}
