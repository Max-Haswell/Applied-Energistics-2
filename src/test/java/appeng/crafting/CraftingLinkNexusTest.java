package appeng.crafting;

import appeng.api.networking.IGridHost;
import appeng.api.networking.crafting.ICraftingRequester;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

import java.lang.reflect.Proxy;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CraftingLinkNexusTest
{
	@Test
	public void identifiesTheRequestingMachine()
	{
		final ICraftingRequester requester = proxy(ICraftingRequester.class);
		final CraftingLinkNexus nexus = new CraftingLinkNexus("craft");
		nexus.setRequest(createRequestLink(requester));

		assertTrue(nexus.isMachine(requester));
	}

	@Test
	public void doesNotIdentifyAnUnrelatedMachine()
	{
		final ICraftingRequester requester = proxy(ICraftingRequester.class);
		final IGridHost otherMachine = proxy(IGridHost.class);
		final CraftingLinkNexus nexus = new CraftingLinkNexus("craft");
		nexus.setRequest(createRequestLink(requester));

		assertFalse(nexus.isMachine(otherMachine));
	}

	@Test
	public void doesNotIdentifyAMachineWhenThereIsNoRequest()
	{
		final IGridHost machine = proxy(IGridHost.class);

		assertFalse(new CraftingLinkNexus("craft").isMachine(machine));
	}

	private static CraftingLink createRequestLink(final ICraftingRequester requester)
	{
		final NBTTagCompound data = new NBTTagCompound();
		data.setString("CraftID", "craft");
		data.setBoolean("req", true);
		return new CraftingLink(data, requester);
	}

	@SuppressWarnings("unchecked")
	private static <T> T proxy(final Class<T> type)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> null);
	}
}
