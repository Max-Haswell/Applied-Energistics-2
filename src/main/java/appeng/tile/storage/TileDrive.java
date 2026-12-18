/*
 * This file is part of Applied Energistics 2.
 * Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved.
 *
 * Applied Energistics 2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Applied Energistics 2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Applied Energistics 2.  If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.tile.storage;

import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import com.google.common.base.Optional;

import appeng.api.AEApi;
import appeng.api.config.AccessRestriction;
import appeng.api.config.Settings;
import appeng.api.config.Upgrades;
import appeng.api.implementations.tiles.IChestOrDrive;
import appeng.api.networking.GridFlags;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.events.MENetworkChannelsChanged;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.events.MENetworkPowerStatusChange;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.ICellHandler;
import appeng.api.storage.ICellInventory;
import appeng.api.storage.ICellInventoryHandler;
import appeng.api.storage.ICellWorkbenchItem;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.AECableType;
import appeng.api.util.AEColor;
import appeng.api.util.DimensionalCoord;
import appeng.api.util.IConfigManager;
import appeng.api.util.IConfigurableObject;
import appeng.helpers.IPriorityHost;
import appeng.items.AEBaseCell;
import appeng.items.materials.ItemMultiMaterial;
import appeng.items.storage.ItemBasicStorageCell;
import appeng.me.GridAccessException;
import appeng.me.storage.DriveWatcher;
import appeng.me.storage.MEInventoryHandler;
import appeng.tile.TileEvent;
import appeng.tile.events.TileEventType;
import appeng.tile.grid.AENetworkInvTile;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.InvOperation;
import appeng.util.ConfigManager;
import appeng.util.IConfigManagerHost;
import appeng.util.IterationCounter;
import appeng.util.Platform;
import com.gamerforea.ae.EventConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;
import org.apache.commons.lang3.ArrayUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class TileDrive extends AENetworkInvTile
		implements IChestOrDrive, IPriorityHost, IConfigurableObject, IConfigManagerHost
{
	private final int[] sides = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
	private final AppEngInternalInventory inv = new AppEngInternalInventory(this, 10);
	private final ICellHandler[] handlersBySlot = new ICellHandler[10];
	private final DriveWatcher<?>[] invBySlot = new DriveWatcher<?>[10];
	private final BaseActionSource mySrc;
	private final IConfigManager config = new ConfigManager(this);
	private boolean isCached = false;
	@SuppressWarnings("rawtypes")
	private final Map<IAEStackType<?>, List<IMEInventoryHandler>> cellsMap = new IdentityHashMap<>();
	private long lastStateChange = 0;
	private int state = 0;
	private int priority = 0;
	private boolean wasActive = false;

	// TODO gamerforEA code start
	@Override
	public boolean canInsertItem(int slotIndex, ItemStack insertingItem, int side)
	{
		return !EventConfig.chestDriveDenyAutoInsertExtract && super.canInsertItem(slotIndex, insertingItem, side);
	}

	@Override
	public boolean canExtractItem(int slotIndex, ItemStack extractedItem, int side)
	{
		return !EventConfig.chestDriveDenyAutoInsertExtract && super.canExtractItem(slotIndex, extractedItem, side);
	}
	// TODO gamerforEA code end

	public TileDrive()
	{
		this.mySrc = new MachineSource(this);
		this.getProxy().setFlags(GridFlags.REQUIRE_CHANNEL);
		this.config.registerSetting(Settings.RESHUFFLE_ACCESS, AccessRestriction.READ_WRITE);
	}

	@TileEvent(TileEventType.NETWORK_WRITE)
	public void writeToStream_TileDrive(final ByteBuf data)
	{
		if (this.worldObj.getTotalWorldTime() - this.lastStateChange > 8)
			this.state = 0;
		else
			this.state &= 0x24924924; // just keep the blinks...

		if (this.getProxy().isActive())
			this.state |= 0x80000000;
		else
			this.state &= ~0x80000000;

		for (int x = 0; x < this.getCellCount(); x++)
		{
			this.state |= this.getCellStatus(x) << 3 * x;
		}

		data.writeInt(this.state);
	}

	@SuppressWarnings("unchecked")
	public MEInventoryHandler<IAEItemStack> getCellInvBySlot(final int slot)
	{
		return (MEInventoryHandler<IAEItemStack>) this.getCellInvBySlot(slot, ITEM_STACK_TYPE);
	}

	@SuppressWarnings("rawtypes")
	public IMEInventoryHandler getCellInvBySlot(final int slot, final IAEStackType<?> type)
	{
		if (slot < 0 || slot >= this.invBySlot.length)
			return null;

		final List<IMEInventoryHandler> cells = this.cellsMap.get(type);
		if (cells != null)
			for (final IMEInventoryHandler cell : cells)
				if (cell.getSlot() == slot)
					return cell;

		return null;
	}

	@Override
	public int getCellCount()
	{
		return 10;
	}

	/**
	 * Compatibility accessor used by the bundled drive renderer.
	 */
	public AEColor getColor()
	{
		return this.getProxy().getColor();
	}

	@Override
	public int getCellStatus(final int slot)
	{
		if (Platform.isClient())
			return this.state >> slot * 3 & 3;

		final ItemStack cell = this.inv.getStackInSlot(slot);
		final ICellHandler ch = this.handlersBySlot[slot];

		final MEInventoryHandler handler = this.invBySlot[slot];
		if (handler == null || ch == null)
			return 0;

		return ch.getStatusForCell(cell, handler.getInternal());
	}

	@Override
	public boolean isPowered()
	{
		if (Platform.isClient())
			return (this.state & 0x80000000) == 0x80000000;

		return this.getProxy().isActive();
	}

	@Override
	public boolean isCellBlinking(final int slot)
	{
		final long now = this.worldObj.getTotalWorldTime();
		if (now - this.lastStateChange > 8)
			return false;

		return (this.state >> slot * 3 + 2 & 0x01) == 0x01;
	}

	@TileEvent(TileEventType.NETWORK_READ)
	public boolean readFromStream_TileDrive(final ByteBuf data)
	{
		final int oldState = this.state;
		this.state = data.readInt();
		this.lastStateChange = this.worldObj.getTotalWorldTime();
		return (this.state & 0xDB6DB6DB) != (oldState & 0xDB6DB6DB);
	}

	@TileEvent(TileEventType.WORLD_NBT_READ)
	public void readFromNBT_TileDrive(final NBTTagCompound data)
	{
		this.config.readFromNBT(data);
		this.isCached = false;
		this.priority = data.getInteger("priority");
	}

	@TileEvent(TileEventType.WORLD_NBT_WRITE)
	public void writeToNBT_TileDrive(final NBTTagCompound data)
	{
		this.config.writeToNBT(data);
		data.setInteger("priority", this.priority);
	}

	@MENetworkEventSubscribe
	public void powerRender(final MENetworkPowerStatusChange c)
	{
		this.recalculateDisplay();
	}

	private void recalculateDisplay()
	{
		final int oldState = this.state;
		if (!Platform.isClient())
		{
			if (this.worldObj.getTotalWorldTime() - this.lastStateChange > 8)
				this.state = 0;
			else
				this.state &= 0x24924924; // Preserve recent blink flags while rebuilding server-side cell status bits.
		}

		final boolean currentActive = this.getProxy().isActive();
		if (currentActive)
			this.state |= 0x80000000;
		else
			this.state &= ~0x80000000;

		if (this.wasActive != currentActive)
		{
			this.wasActive = currentActive;
			try
			{
				this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());
			}
			catch (final GridAccessException e)
			{
				// :P
			}
		}

		for (int x = 0; x < this.getCellCount(); x++)
		{
			this.state |= this.getCellStatus(x) << 3 * x;
		}

		if (oldState != this.state)
			this.markForUpdate();
	}

	@MENetworkEventSubscribe
	public void channelRender(final MENetworkChannelsChanged c)
	{
		this.recalculateDisplay();
	}

	@Override
	public AECableType getCableConnectionType(final ForgeDirection dir)
	{
		return AECableType.SMART;
	}

	@Override
	public DimensionalCoord getLocation()
	{
		return new DimensionalCoord(this);
	}

	@Override
	public IInventory getInternalInventory()
	{
		return this.inv;
	}

	@Override
	public boolean isItemValidForSlot(final int i, final ItemStack itemstack)
	{
		return itemstack != null && AEApi.instance().registries().cell().isCellHandled(itemstack);
	}

	@Override
	public void onChangeInventory(final IInventory inv, final int slot, final InvOperation mc, final ItemStack removed, final ItemStack added)
	{
		if (mc == InvOperation.markDirty)
		{
			this.saveChanges();
			return;
		}

		if (this.isCached)
		{
			this.isCached = false; // recalculate the storage cell.
			this.updateState();
		}

		try
		{
			this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());

			final IStorageGrid gs = this.getProxy().getStorage();
			Platform.postChanges(gs, removed, added, this.mySrc);
		}
		catch (final GridAccessException ignored)
		{
		}

		this.markForUpdate();
	}

	@Override
	public int[] getAccessibleSlotsBySide(final ForgeDirection side)
	{
		// TODO gamerforEA code start
		if (EventConfig.chestDriveDenyAutoInsertExtract)
			return ArrayUtils.EMPTY_INT_ARRAY;
		// TODO gamerforEA code end

		return this.sides;
	}

	private void updateState()
	{
		if (!this.isCached)
		{
			this.cellsMap.clear();
			for (final IAEStackType<?> type : AEStackTypeRegistry.getAllTypes())
				this.cellsMap.put(type, new ArrayList<>());

			double power = 2.0;

			for (int x = 0; x < this.inv.getSizeInventory(); x++)
			{
				final ItemStack is = this.inv.getStackInSlot(x);
				this.invBySlot[x] = null;
				this.handlersBySlot[x] = null;

				if (is != null)
				{
					this.handlersBySlot[x] = AEApi.instance().registries().cell().getHandler(is);

					if (this.handlersBySlot[x] != null)
					{
						for (final IAEStackType<?> type : AEStackTypeRegistry.getAllTypes())
						{
							final IMEInventoryHandler cell = this.handlersBySlot[x].getCellInventory(is, this, type);
							if (cell == null)
								continue;

							power += this.handlersBySlot[x].cellIdleDrain(is, cell);

							@SuppressWarnings({ "rawtypes", "unchecked" })
							final DriveWatcher<?> ih = new DriveWatcher(cell, is, this.handlersBySlot[x], this, x);
							ih.setPriority(this.priority);
							if (this.invBySlot[x] == null)
								this.invBySlot[x] = ih;
							List<IMEInventoryHandler> cells = this.cellsMap.get(type);
							if (cells == null)
							{
								cells = new ArrayList<>();
								this.cellsMap.put(type, cells);
							}
							cells.add(ih);
						}
					}
				}
			}

			this.getProxy().setIdlePowerUsage(power);

			this.isCached = true;
		}
	}

	@Override
	public void onReady()
	{
		super.onReady();
		this.updateState();
	}

	@Override
	@SuppressWarnings("rawtypes")
	public List<IMEInventoryHandler> getCellArray(final IAEStackType<?> type)
	{
		if (this.getProxy().isActive())
		{
			this.updateState();
			final List<IMEInventoryHandler> cells = this.cellsMap.get(type);
			return cells == null ? Collections.emptyList() : cells;
		}
		return Collections.emptyList();
	}

	@Override
	public int getPriority()
	{
		return this.priority;
	}

	@Override
	public void setPriority(final int newValue)
	{
		this.priority = newValue;
		this.markDirty();

		this.isCached = false; // recalculate the storage cell.
		this.updateState();

		try
		{
			this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());
		}
		catch (final GridAccessException e)
		{
			// :P
		}
	}

	@Override
	public IConfigManager getConfigManager()
	{
		return this.config;
	}

	@Override
	public void updateSetting(final IConfigManager manager, final Enum settingName, final Enum newValue)
	{
		this.markDirty();
	}

	public AccessRestriction getReshuffleAccess()
	{
		return (AccessRestriction) this.config.getSetting(Settings.RESHUFFLE_ACCESS);
	}

	@Override
	public void blinkCell(final int slot)
	{
		final long now = this.worldObj.getTotalWorldTime();
		if (now - this.lastStateChange > 8)
			this.state = 0;
		this.lastStateChange = now;

		this.state |= 1 << slot * 3 + 2;

		this.recalculateDisplay();
	}

	@Override
	public void saveChanges(final IMEInventory cellInventory)
	{
		this.worldObj.markTileEntityChunkModified(this.xCoord, this.yCoord, this.zCoord, this);
	}

	public static void partitionStorageCellToItemsOnCell(final ICellInventoryHandler handler)
	{
		if (handler == null)
			return;

		final ICellInventory cellInventory = handler.getCellInv();
		if (cellInventory == null || cellInventory.getStoredItemTypes() == 0)
			return;

		int slot = 0;
		for (final Object partitionStack : handler.getAvailableItems(
				cellInventory.getStackType().createPrimitiveList(), IterationCounter.fetchNewId()))
		{
			final IAEStack<?> stack = ((IAEStack<?>) partitionStack).copy();
			stack.setStackSize(1);
			cellInventory.getConfigAEInventory().putAEStackInSlot(slot++, stack);
		}
		cellInventory.getConfigAEInventory().markDirty();
	}

	public static void unpartitionStorageCell(final ICellInventoryHandler handler)
	{
		if (handler == null)
			return;

		final ICellInventory cellInventory = handler.getCellInv();
		if (cellInventory == null)
			return;

		for (int slot = 0; slot < cellInventory.getConfigAEInventory().getSizeInventory(); slot++)
			cellInventory.getConfigAEInventory().putAEStackInSlot(slot, null);
		cellInventory.getConfigAEInventory().markDirty();
	}

	public static boolean applyStickyCardToItemStorageCell(final ICellHandler cellHandler, final ItemStack cell,
			final ISaveProvider host, final ICellWorkbenchItem cellItem)
	{
		if (cellHandler == null || cell == null || cellItem == null)
			return false;

		final IAEStackType<?> stackType = cell.getItem() instanceof AEBaseCell
				? ((AEBaseCell) cell.getItem()).getStackType()
				: ITEM_STACK_TYPE;
		final IMEInventoryHandler<?> inventory = cellHandler.getCellInventory(cell, host, stackType);
		if (!(inventory instanceof ICellInventoryHandler))
			return false;

		final ICellInventory cellInventory = ((ICellInventoryHandler) inventory).getCellInv();
		if (cellInventory == null || cellInventory.getStoredItemTypes() <= 0)
			return false;

		final IInventory upgrades = cellItem.getUpgradesInventory(cell);
		int freeSlot = -1;
		for (int slot = 0; slot < upgrades.getSizeInventory(); slot++)
		{
			final ItemStack upgrade = upgrades.getStackInSlot(slot);
			if (freeSlot == -1 && upgrade == null)
			{
				freeSlot = slot;
				continue;
			}
			if (upgrade != null && ItemMultiMaterial.instance.getType(upgrade) == Upgrades.STICKY)
				return false;
		}

		if (freeSlot < 0)
			return false;

		final Optional<ItemStack> stickyCard = AEApi.instance().definitions().materials().cardSticky().maybeStack(1);
		if (!stickyCard.isPresent())
			return false;

		upgrades.setInventorySlotContents(freeSlot, stickyCard.get());
		return true;
	}

	@Override
	public boolean toggleItemStorageCellLocking()
	{
		if (!this.isCached)
			this.updateState();

		boolean changed = false;
		for (int slot = 0; slot < this.handlersBySlot.length; slot++)
		{
			final ICellHandler cellHandler = this.handlersBySlot[slot];
			final ItemStack cell = this.inv.getStackInSlot(slot);
			if (ItemBasicStorageCell.checkInvalidForLockingAndStickyCarding(cell, cellHandler))
				continue;

			final IAEStackType<?> stackType = cell.getItem() instanceof AEBaseCell
					? ((AEBaseCell) cell.getItem()).getStackType()
					: ITEM_STACK_TYPE;
			final IMEInventoryHandler<?> inventory = cellHandler.getCellInventory(cell, this, stackType);
			if (inventory instanceof ICellInventoryHandler)
			{
				final ICellInventoryHandler cellInventory = (ICellInventoryHandler) inventory;
				if (ItemBasicStorageCell.cellIsPartitioned(cellInventory))
					unpartitionStorageCell(cellInventory);
				else
					partitionStorageCellToItemsOnCell(cellInventory);
				changed = true;
			}
		}

		if (this.isCached)
		{
			this.isCached = false;
			this.updateState();
		}
		try
		{
			this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());
		}
		catch (final GridAccessException ignored)
		{
		}
		return changed;
	}

	@Override
	public int applyStickyToItemStorageCells(final ItemStack cards)
	{
		if (cards == null || cards.stackSize <= 0)
			return 0;
		if (!this.isCached)
			this.updateState();

		int applied = 0;
		for (int slot = 0; slot < this.handlersBySlot.length && applied < cards.stackSize; slot++)
		{
			final ICellHandler cellHandler = this.handlersBySlot[slot];
			final ItemStack cell = this.inv.getStackInSlot(slot);
			if (ItemBasicStorageCell.checkInvalidForLockingAndStickyCarding(cell, cellHandler))
				continue;

			if (cell.getItem() instanceof ICellWorkbenchItem)
			{
				if (applyStickyCardToItemStorageCell(cellHandler, cell, this,
						(ICellWorkbenchItem) cell.getItem()))
					applied++;
			}
		}

		if (applied > 0)
		{
			if (this.isCached)
			{
				this.isCached = false;
				this.updateState();
			}
			try
			{
				this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());
			}
			catch (final GridAccessException ignored)
			{
			}
		}
		return applied;
	}
}
