package appeng.util.inv;

import com.gamerforea.ae.EventConfig;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Iterator;
import java.util.NoSuchElementException;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

public class AdaptorIInventoryTest
{
	private boolean originalGlobalChunkDupeFix;

	@Before
	public void disableTileValidityChecks()
	{
		this.originalGlobalChunkDupeFix = EventConfig.globalChunkDupeFix;
		EventConfig.globalChunkDupeFix = false;
	}

	@After
	public void restoreTileValidityChecks()
	{
		EventConfig.globalChunkDupeFix = this.originalGlobalChunkDupeFix;
	}

	private Iterator<ItemSlot> emptyIterator()
	{
		return new AdaptorIInventory(new EmptyInventory()).iterator();
	}

	@Test
	public void nextAfterExhaustionThrowsNoSuchElementException()
	{
		final Iterator<ItemSlot> iterator = this.emptyIterator();
		assertFalse(iterator.hasNext());

		try
		{
			iterator.next();
			fail("next() must fail when there are no inventory slots");
		}
		catch (final NoSuchElementException expected)
		{
			// Expected iterator contract.
		}
	}

	@Test(expected = UnsupportedOperationException.class)
	public void removeIsExplicitlyUnsupported()
	{
		this.emptyIterator().remove();
	}

	private static final class EmptyInventory implements IInventory
	{
		@Override
		public int getSizeInventory()
		{
			return 0;
		}

		@Override
		public ItemStack getStackInSlot(final int slot)
		{
			return null;
		}

		@Override
		public ItemStack decrStackSize(final int slot, final int amount)
		{
			return null;
		}

		@Override
		public ItemStack getStackInSlotOnClosing(final int slot)
		{
			return null;
		}

		@Override
		public void setInventorySlotContents(final int slot, final ItemStack stack)
		{
		}

		@Override
		public void markDirty()
		{
		}

		@Override
		public String getInventoryName()
		{
			return "test";
		}

		@Override
		public boolean hasCustomInventoryName()
		{
			return false;
		}

		@Override
		public int getInventoryStackLimit()
		{
			return 64;
		}

		@Override
		public boolean isUseableByPlayer(final EntityPlayer player)
		{
			return false;
		}

		@Override
		public void openInventory()
		{
		}

		@Override
		public void closeInventory()
		{
		}

		@Override
		public boolean isItemValidForSlot(final int slot, final ItemStack stack)
		{
			return false;
		}
	}
}
