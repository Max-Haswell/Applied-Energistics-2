package appeng.parts;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PartPlacementBinaryCompatibilityTest {

    @Test
    public void exposesPlacementEntryPointUsedByBundledPartItems() throws Exception {
        final Method placeItemPart = PartPlacement.class.getDeclaredMethod(
                "placeItemPart",
                ItemStack.class,
                EntityPlayer.class,
                World.class,
                int.class,
                int.class,
                int.class,
                ForgeDirection.class);

        assertEquals(boolean.class, placeItemPart.getReturnType());
        assertTrue("placeItemPart must be public", Modifier.isPublic(placeItemPart.getModifiers()));
        assertTrue("placeItemPart must be static", Modifier.isStatic(placeItemPart.getModifiers()));
    }
}
