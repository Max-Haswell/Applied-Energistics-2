package appeng.util.inv;

import appeng.tile.inventory.AppEngInternalInventory;
import com.gamerforea.ae.EventConfig;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import org.junit.Test;

import java.util.Iterator;
import java.util.NoSuchElementException;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

public class AdaptorIInventoryTest
{
	private Iterator<ItemSlot> emptyIterator()
	{
		return new AdaptorIInventory(new AppEngInternalInventory(null, 0)).iterator();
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

	@Test
	public void nextOnInvalidTileInventoryThrowsNoSuchElementException()
	{
		final boolean oldSetting = EventConfig.globalChunkDupeFix;
		EventConfig.globalChunkDupeFix = true;
		try
		{
			final Iterator<ItemSlot> iterator = new AdaptorIInventory(new UnloadedTileInventory()).iterator();
			assertFalse(iterator.hasNext());

			try
			{
				iterator.next();
				fail("next() must fail when the backing tile inventory is invalid");
			}
			catch (final NoSuchElementException expected)
			{
				// Expected iterator contract.
			}
		}
		finally
		{
			EventConfig.globalChunkDupeFix = oldSetting;
		}
	}

	@Test(expected = UnsupportedOperationException.class)
	public void removeIsExplicitlyUnsupported()
	{
		this.emptyIterator().remove();
	}

	private static final class UnloadedTileInventory extends TileEntity implements IInventory
	{
		@Override
		public int getSizeInventory()
		{
			return 1;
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
