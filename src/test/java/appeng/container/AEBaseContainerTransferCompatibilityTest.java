package appeng.container;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.List;

import org.junit.Test;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.container.slot.AppEngSlot;
import appeng.container.slot.SlotFake;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AEBaseContainerTransferCompatibilityTest {

    @Test
    public void exposesTransferHelpersUsedByBundledGui() throws Exception {
        final Method isValidSource = AEBaseContainer.class.getDeclaredMethod(
                "isValidSrcSlotForTransfer", AppEngSlot.class);
        final Method validDestinations = AEBaseContainer.class.getDeclaredMethod(
                "getValidDestinationSlots", boolean.class, ItemStack.class);
        final Method validFakeDestination = AEBaseContainer.class.getDeclaredMethod(
                "getValidDestinationFakeSlot", ItemStack.class);

        assertEquals(boolean.class, isValidSource.getReturnType());
        assertPublicInstance(isValidSource);
        assertEquals(List.class, validDestinations.getReturnType());
        assertPublicInstance(validDestinations);
        assertEquals(SlotFake.class, validFakeDestination.getReturnType());
        assertPublicInstance(validFakeDestination);
    }

    @Test
    public void partGuiClosesIfItsPartIsRemovedFromTheHost() {
        final IPart installedPart = proxy(IPart.class);
        final IPart stalePart = proxy(IPart.class);
        final ForgeDirection side = ForgeDirection.NORTH;
        final IPartHost host = (IPartHost) Proxy.newProxyInstance(
                IPartHost.class.getClassLoader(),
                new Class<?>[] { IPartHost.class },
                (proxy, method, args) -> method.getName().equals("getPart") && args[0] == side ? installedPart : null);

        assertTrue(PartContainerValidity.isPartInstalled(installedPart, host, side));
        assertFalse(PartContainerValidity.isPartInstalled(stalePart, host, side));
        assertFalse(PartContainerValidity.isPartInstalled(installedPart, null, side));
        assertFalse(PartContainerValidity.isPartInstalled(installedPart, host, null));
        assertFalse(PartContainerValidity.isCurrent(true, true, false));
        assertTrue(PartContainerValidity.isCurrent(false, false, false));
    }

    private static <T> T proxy(final Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
                (proxy, method, args) -> null));
    }

    @Test
    public void exposesPrimaryGuiHelpersUsedByBundledClasses() throws Exception {
        final Method setPrimaryGui = AEBaseContainer.class.getDeclaredMethod("setPrimaryGui", PrimaryGui.class);
        final Method createPrimaryGui = AEBaseContainer.class.getDeclaredMethod("createPrimaryGui");
        final Method getPrimaryGui = AEBaseContainer.class.getDeclaredMethod("getPrimaryGui");
        final Method getTargetSlotIndex = AEBaseContainer.class.getDeclaredMethod("getTargetSlotIndex");
        final Method getSwitchAbleGuiNext = AEBaseContainer.class.getDeclaredMethod("getSwitchAbleGuiNext");
        final Method setSwitchAbleGuiNext = AEBaseContainer.class.getDeclaredMethod("setSwitchAbleGuiNext", int.class);

        assertEquals(void.class, setPrimaryGui.getReturnType());
        assertPublicInstance(setPrimaryGui);
        assertEquals(PrimaryGui.class, createPrimaryGui.getReturnType());
        assertPublicInstance(createPrimaryGui);
        assertEquals(PrimaryGui.class, getPrimaryGui.getReturnType());
        assertPublicInstance(getPrimaryGui);
        assertEquals(int.class, getTargetSlotIndex.getReturnType());
        assertPublicInstance(getTargetSlotIndex);
        assertEquals(int.class, getSwitchAbleGuiNext.getReturnType());
        assertPublicInstance(getSwitchAbleGuiNext);
        assertEquals(void.class, setSwitchAbleGuiNext.getReturnType());
        assertPublicInstance(setSwitchAbleGuiNext);
    }

    private static void assertPublicInstance(final Method method) {
        assertTrue(method.getName() + " must be public", Modifier.isPublic(method.getModifiers()));
        assertFalse(method.getName() + " must be an instance method", Modifier.isStatic(method.getModifiers()));
    }
}
