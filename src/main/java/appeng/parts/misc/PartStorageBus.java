/*
 * This file is part of Applied Energistics 2.
 * Copyright (c) 2013 - 2015, AlgorithmX2, All rights reserved.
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

package appeng.parts.misc;

import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import appeng.api.AEApi;
import appeng.api.config.*;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.events.MENetworkChannelsChanged;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.events.MENetworkPowerStatusChange;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.networking.ticking.ITickManager;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.parts.IPartCollisionHelper;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IPartRenderHelper;
import appeng.api.parts.IStorageBus;
import appeng.api.parts.PartItemStack;
import appeng.api.storage.*;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.api.util.IConfigManager;
import appeng.client.texture.CableBusTextures;
import appeng.core.settings.TickRates;
import appeng.core.stats.Achievements;
import appeng.core.sync.GuiBridge;
import appeng.hooks.TickHandler;
import appeng.helpers.IInterfaceHost;
import appeng.helpers.Reflected;
import appeng.integration.IntegrationType;
import appeng.me.GridAccessException;
import appeng.me.storage.MEInventoryHandler;
import appeng.me.storage.MEMonitorPassThrough;
import appeng.me.storage.MEPassThrough;
import appeng.me.storage.StorageBusInventoryHandler;
import appeng.parts.automation.PartUpgradeable;
import appeng.tile.inventory.AppEngInternalAEInventory;
import appeng.tile.inventory.IAEStackInventory;
import appeng.tile.inventory.InvOperation;
import appeng.transformer.annotations.Integration.Interface;
import appeng.transformer.annotations.Integration.Method;
import appeng.util.IterationCounter;
import appeng.util.Platform;
import appeng.util.prioitylist.FuzzyPriorityList;
import appeng.util.prioitylist.OreFilteredList;
import appeng.util.prioitylist.PrecisePriorityList;
import appeng.util.target.TileTarget;
import appeng.util.target.TileTargetCache;
import buildcraft.api.transport.IPipeTile.PipeType;
import com.gamerforea.ae.BusUtils;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import java.util.Collections;
import java.util.List;

@Interface(iname = IntegrationType.BuildCraftTransport, iface = "buildcraft.api.transport.IPipeConnection")
public class PartStorageBus extends PartUpgradeable implements IStorageBus
{
	private final BaseActionSource mySrc;
	private final AppEngInternalAEInventory Config = new AppEngInternalAEInventory(this, 63);
	private final IAEStackInventory stackConfig = new IAEStackInventory(this, 63, StorageName.CONFIG)
	{
		@Override
		public void putAEStackInSlot(final int slot, final IAEStack<?> stack)
		{
			if (!PartStorageBus.this.isValidConfiguredStack(stack))
				return;

			super.putAEStackInSlot(slot, stack);
			if (PartStorageBus.this.getStackType() == ITEM_STACK_TYPE)
			{
				PartStorageBus.this.syncingLegacyConfig = true;
				try
				{
					PartStorageBus.this.Config.setInventorySlotContents(slot,
							stack instanceof IAEItemStack ? ((IAEItemStack) stack).getItemStack() : null);
				}
				finally
				{
					PartStorageBus.this.syncingLegacyConfig = false;
				}
			}
			PartStorageBus.this.resetCache(true);
		}
	};
	private int priority = 0;
	private boolean cached = false;
	private boolean needSyncGUI;
	private boolean syncingLegacyConfig;
	private IStorageBusMonitor<?> monitor = null;
	private StorageBusInventoryHandler handler = null;
	private final TileTargetCache targetCache = new TileTargetCache();
	private int handlerHash = 0;
	private boolean wasActive = false;
	private byte resetCacheLogic = 0;
	private boolean pendingDelayedCacheReset;
	private String oreFilterString = "";

	@Reflected
	public PartStorageBus(final ItemStack is)
	{
		super(is);
		this.getConfigManager().registerSetting(Settings.ACCESS, AccessRestriction.READ_WRITE);
		this.getConfigManager().registerSetting(Settings.RESHUFFLE_ACCESS, AccessRestriction.READ_WRITE);
		this.getConfigManager().registerSetting(Settings.EXTRACTION_MODE, ExtractionMode.LOOSE);
		this.getConfigManager().registerSetting(Settings.FUZZY_MODE, FuzzyMode.IGNORE_ALL);
		this.getConfigManager().registerSetting(Settings.STORAGE_FILTER, StorageFilter.EXTRACTABLE_ONLY);
		this.getConfigManager().registerSetting(Settings.STICKY_MODE, YesNo.NO);
		this.mySrc = new MachineSource(this);

		if (is.hasTagCompound())
		{
			final NBTTagCompound tag = is.getTagCompound();
			if (tag.hasKey("priority"))
				this.priority = tag.getInteger("priority");
			this.stackConfig.readFromNBT(tag, "config");
			if (tag.hasKey("filter"))
				this.oreFilterString = tag.getString("filter");
			if (tag.hasKey("configManager"))
				this.getConfigManager().readFromNBT(tag.getCompoundTag("configManager"));

			final String customName = is.hasDisplayName() ? is.getDisplayName() : null;
			this.getItemStack().setTagCompound(null);
			if (customName != null)
				this.setCustomName(customName);
		}
	}

	@Override
	public ItemStack getItemStack(final PartItemStack type)
	{
		if (type == PartItemStack.Wrench)
		{
			final NBTTagCompound tag = new NBTTagCompound();
			if (!this.stackConfig.isEmpty())
				this.stackConfig.writeToNBT(tag, "config");
			if (this.priority != 0)
				tag.setInteger("priority", this.priority);
			if (!this.oreFilterString.isEmpty())
				tag.setString("filter", this.oreFilterString);

			final NBTTagCompound configManagerTag = new NBTTagCompound();
			this.getConfigManager().writeToNBT(configManagerTag);
			tag.setTag("configManager", configManagerTag);

			final ItemStack copy = this.getItemStack().copy();
			copy.setTagCompound(tag);
			if (this.hasCustomName())
				copy.setStackDisplayName(this.getCustomName());
			return copy;
		}

		return super.getItemStack(type);
	}

	@Override
	@MENetworkEventSubscribe
	public void powerRender(final MENetworkPowerStatusChange c)
	{
		this.updateStatus();
	}

	private void updateStatus()
	{
		final boolean currentActive = this.getProxy().isActive();
		if (this.wasActive != currentActive)
		{
			this.wasActive = currentActive;
			try
			{
				this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());
				this.getHost().markForUpdate();
			}
			catch (final GridAccessException e)
			{
				// :P
			}
		}
	}

	@MENetworkEventSubscribe
	public void updateChannels(final MENetworkChannelsChanged changedChannels)
	{
		this.updateStatus();
	}

	@Override
	protected int getUpgradeSlots()
	{
		return 5;
	}

	@Override
	public void updateSetting(final IConfigManager manager, final Enum settingName, final Enum newValue)
	{
		this.resetCache(true);
		this.getHost().markForSave();
	}

	@Override
	public void onChangeInventory(final IInventory inv, final int slot, final InvOperation mc, final ItemStack removedStack, final ItemStack newStack)
	{
		super.onChangeInventory(inv, slot, mc, removedStack, newStack);

		if (inv == this.Config && !this.syncingLegacyConfig)
		{
			if (this.getStackType() == ITEM_STACK_TYPE && slot >= 0 && slot < this.Config.getSizeInventory())
				this.stackConfig.putAEStackInSlot(slot, this.Config.getAEStackInSlot(slot));
			else
				this.resetCache(true);
		}
	}

	@Override
	public void upgradesChanged()
	{
		super.upgradesChanged();
		this.needSyncGUI = true;
		this.resetCache(true);
	}

	@Override
	public void readFromNBT(final NBTTagCompound data)
	{
		super.readFromNBT(data);
		this.stackConfig.readFromNBT(data, "config");
		if (this.getStackType() == ITEM_STACK_TYPE)
		{
			this.Config.readFromNBT(data, "config");
			for (int slot = 0; slot < this.Config.getSizeInventory(); slot++)
			{
				IAEStack<?> stack = this.stackConfig.getAEStackInSlot(slot);
				if (!this.isValidConfiguredStack(stack))
				{
					this.stackConfig.putAEStackInSlot(slot, null);
					stack = null;
				}

				if (stack == null && this.Config.getAEStackInSlot(slot) != null)
				{
					stack = this.Config.getAEStackInSlot(slot);
					this.stackConfig.putAEStackInSlot(slot, stack);
				}

				this.syncingLegacyConfig = true;
				try
				{
					this.Config.setInventorySlotContents(slot,
							stack instanceof IAEItemStack ? ((IAEItemStack) stack).getItemStack() : null);
				}
				finally
				{
					this.syncingLegacyConfig = false;
				}
			}
		}
		if (data.hasKey("priority"))
			this.priority = data.getInteger("priority");
		if (data.hasKey("filter"))
			this.oreFilterString = data.getString("filter");
	}

	@Override
	public void writeToNBT(final NBTTagCompound data)
	{
		super.writeToNBT(data);
		this.stackConfig.writeToNBT(data, "config");
		data.setInteger("priority", this.priority);
		data.setString("filter", this.oreFilterString);
	}

	@Override
	public IInventory getInventoryByName(final String name)
	{
		if (name.equals("config"))
			return this.Config;

		return super.getInventoryByName(name);
	}

	private void resetCache(final boolean fullReset)
	{
		if (this.getHost() == null || this.getHost().getTile() == null || this.getHost().getTile().getWorldObj() == null || this.getHost().getTile().getWorldObj().isRemote)
			return;

		if (fullReset)
			this.resetCacheLogic = 2;
		else if (this.resetCacheLogic == 0)
			this.resetCacheLogic = 1;

		try
		{
			this.getProxy().getTick().alertDevice(this.getProxy().getNode());
		}
		catch (final GridAccessException e)
		{
			// :P
		}
	}

	@Override
	public boolean isValid(final Object verificationToken)
	{
		return this.handler == verificationToken;
	}

	@Override
	public void postChange(final IBaseMonitor<IAEStack<?>> monitor, final Iterable<IAEStack<?>> change,
			final BaseActionSource source)
	{
		try
		{
			if (this.getProxy().isActive())
				this.getProxy().getStorage().postAlterationOfStoredItems(this.getStackType(), change, this.mySrc);
		}
		catch (final GridAccessException e)
		{
			// :(
		}
	}

	@Override
	public void onListUpdate()
	{
		// not used here.
	}

	@Override
	public void getBoxes(final IPartCollisionHelper bch)
	{
		bch.addBox(3, 3, 15, 13, 13, 16);
		bch.addBox(2, 2, 14, 14, 14, 15);
		bch.addBox(5, 5, 12, 11, 11, 14);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void renderInventory(final IPartRenderHelper rh, final RenderBlocks renderer)
	{
		rh.setTexture(CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageBack.getIcon(), this.getItemStack().getIconIndex(), CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageSides.getIcon());

		rh.setBounds(3, 3, 15, 13, 13, 16);
		rh.renderInventoryBox(renderer);

		rh.setBounds(2, 2, 14, 14, 14, 15);
		rh.renderInventoryBox(renderer);

		rh.setBounds(5, 5, 12, 11, 11, 14);
		rh.renderInventoryBox(renderer);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void renderStatic(final int x, final int y, final int z, final IPartRenderHelper rh, final RenderBlocks renderer)
	{
		this.setRenderCache(rh.useSimplifiedRendering(x, y, z, this, this.getRenderCache()));
		rh.setTexture(CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageBack.getIcon(), this.getItemStack().getIconIndex(), CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageSides.getIcon());

		rh.setBounds(3, 3, 15, 13, 13, 16);
		rh.renderBlock(x, y, z, renderer);

		rh.setBounds(2, 2, 14, 14, 14, 15);
		rh.renderBlock(x, y, z, renderer);

		rh.setTexture(CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageBack.getIcon(), this.getItemStack().getIconIndex(), CableBusTextures.PartStorageSides.getIcon(), CableBusTextures.PartStorageSides.getIcon());

		rh.setBounds(5, 5, 12, 11, 11, 13);
		rh.renderBlock(x, y, z, renderer);

		rh.setTexture(CableBusTextures.PartMonitorSidesStatus.getIcon(), CableBusTextures.PartMonitorSidesStatus.getIcon(), CableBusTextures.PartMonitorBack.getIcon(), this.getItemStack().getIconIndex(), CableBusTextures.PartMonitorSidesStatus.getIcon(), CableBusTextures.PartMonitorSidesStatus.getIcon());

		rh.setBounds(5, 5, 13, 11, 11, 14);
		rh.renderBlock(x, y, z, renderer);

		this.renderLights(x, y, z, rh, renderer);
	}

	@Override
	public void onNeighborChanged()
	{
		this.targetCache.markStale();
		this.resetCache(false);
	}

	private void scheduleDelayedCacheReset()
	{
		if (this.pendingDelayedCacheReset)
			return;

		final IPartHost host = this.getHost();
		if (host == null)
			return;

		final TileEntity self = host.getTile();
		if (self == null)
			return;

		final World world = self.getWorldObj();
		if (world == null || world.isRemote)
			return;

		this.pendingDelayedCacheReset = true;
		TickHandler.INSTANCE.addCallable(world, ignored -> {
			try
			{
				if (this.getProxy().getNode() != null)
					this.resetCache(true);
			}
			finally
			{
				this.pendingDelayedCacheReset = false;
			}
			return Boolean.TRUE;
		});
	}

	@Override
	public int cableConnectionRenderTo()
	{
		return 4;
	}

	@Override
	public boolean onPartActivate(final EntityPlayer player, final Vec3 pos)
	{
		if (!player.isSneaking())
		{
			if (Platform.isClient())
				return true;

			Platform.openGUI(player, this.getHost().getTile(), this.getSide(), GuiBridge.GUI_STORAGEBUS);
			return true;
		}

		return false;
	}

	@Override
	public TickingRequest getTickingRequest(final IGridNode node)
	{
		return new TickingRequest(TickRates.StorageBus.getMin(), TickRates.StorageBus.getMax(), this.canSleep(), true);
	}

	private boolean canSleep()
	{
		return this.monitor == null && this.handler == null && !this.targetCache.isWaitingForChunk();
	}

	@Override
	public TickRateModulation tickingRequest(final IGridNode node, final int ticksSinceLastCall)
	{
		if (this.hasTargetChanged())
			this.resetCacheLogic = 2;
		if (this.resetCacheLogic != 0)
			this.resetCache();

		if (this.monitor != null)
			return this.monitor.onTick();

		return this.canSleep() ? TickRateModulation.SLEEP : TickRateModulation.SLOWER;
	}

	private boolean hasTargetChanged()
	{
		if (!this.targetCache.isCurrent() || this.handler != null && !this.handler.isValid())
			return true;
		return this.handler == null && this.targetCache.isWaitingForChunk()
				&& this.targetCache.get(this.getHost().getTile(), this.getSide()) != null;
	}

	private void resetCache()
	{
		final boolean fullReset = this.resetCacheLogic == 2;
		this.resetCacheLogic = 0;

		final StorageBusInventoryHandler previousHandler = this.handler;
		final int previousHandlerHash = this.handlerHash;
		IItemList before = this.getStackType().createList();
		if (previousHandler != null)
			before = previousHandler.getItemsForRemoval(before, IterationCounter.fetchNewId());

		this.cached = false;
		if (fullReset)
			this.handlerHash = 0;

		final IMEInventoryHandler<?> out = this.getInternalHandler();
		if (!fullReset && out == null && this.handlerHash != 0 && this.handlerHash != previousHandlerHash)
			this.scheduleDelayedCacheReset();
		if (this.handler != previousHandler || this.handlerHash != previousHandlerHash)
		{
			try
			{
				this.getProxy().getGrid().postEvent(new MENetworkCellArrayUpdate());
			}
			catch (final GridAccessException ignored)
			{
			}
		}

		if (this.monitor != null)
			this.monitor.onTick();

		IItemList after = this.getStackType().createList();
		if (out != null)
			after = out.getAvailableItems(after, IterationCounter.fetchNewId());

		Platform.postListChanges(before, after, this, this.mySrc);
	}

	// TODO gamerforEA code start
	private TileEntity prevTargetTileEntity;
	// TODO gamerforEA code end

	protected boolean isValidConfiguredStack(final IAEStack<?> stack)
	{
		return stack == null || stack.getStackType() == this.getStackType();
	}

	@Override
	public IAEStackType<?> getStackType()
	{
		return ITEM_STACK_TYPE;
	}

	public IGrid getConnectedGrid()
	{
		try
		{
			final IGrid currentGrid = this.getProxy().getGrid();
			final MEInventoryHandler<?> internalHandler = this.getInternalHandler();
			if (internalHandler != null && internalHandler.getInternal() instanceof MEPassThrough)
			{
				final IGrid passThroughGrid = ((MEPassThrough) internalHandler.getInternal()).getGrid();
				if (passThroughGrid != null && !currentGrid.equals(passThroughGrid))
					return passThroughGrid;
			}
		}
		catch (final GridAccessException ignored)
		{
		}

		return null;
	}

	private void detachListener()
	{
		if (this.handler != null && this.handler.getInventory() instanceof IMEMonitor)
			((IMEMonitor) this.handler.getInventory()).removeListener(this);
	}

	@Override
	public void removeFromWorld()
	{
		super.removeFromWorld();
		this.detachListener();
		if (this.handler != null)
			this.handler.invalidate();
		this.handler = null;
		this.monitor = null;
		this.cached = false;
		this.handlerHash = 0;
	}

	@Override
	public MEInventoryHandler<?> getInternalHandler()
	{
		if (this.cached)
		{
			if ((!this.targetCache.isCurrent() || this.handler != null && !this.handler.isValid())
					&& this.resetCacheLogic != 2)
				this.resetCache(true);
			return this.handler;
		}

		final boolean wasSleeping = this.canSleep();

		this.cached = true;
		final TileEntity self = this.getHost().getTile();

		// Resolve the adjacent tile only from an already-loaded chunk.
		TileTarget targetReference = this.targetCache.get(self, this.getSide());
		TileEntity target = targetReference == null ? null : targetReference.tile();
		if (target != null && !BusUtils.checkBusCanInteract(self, target, true))
		{
			target = null;
			targetReference = null;
		}

		final int newHandlerHash = Platform.generateTileHash(target);

		// TODO gamerforEA add condition [1]
		if (this.prevTargetTileEntity == target && this.handlerHash == newHandlerHash && this.handlerHash != 0
				&& this.handler != null && this.handler.getTarget() == targetReference && this.handler.isValid())
			return this.handler;

		// TODO gamerforEA code start
		this.prevTargetTileEntity = target;
		// TODO gamerforEA code end

		this.detachListener();
		if (this.handler != null)
			this.handler.invalidate();
		this.handlerHash = newHandlerHash;
		this.handler = null;
		this.monitor = null;
		if (target != null)
		{
			final IExternalStorageHandler esh = AEApi.instance().registries().externalStorage()
					.getHandler(target, this.getSide().getOpposite(), this.getStackType(), this.mySrc);
			if (esh != null)
			{
				final IMEInventory inv = esh.getInventory(
						target,
						this.getSide().getOpposite(),
						this.getStackType(),
						this.mySrc);

				if (inv instanceof IStorageBusMonitor)
				{
					final IStorageBusMonitor h = (IStorageBusMonitor) inv;
					h.setMode((StorageFilter) this.getConfigManager().getSetting(Settings.STORAGE_FILTER));
					h.setActionSource(new MachineSource(this));
					this.monitor = h;
				}
				else if (inv instanceof MEMonitorPassThrough)
				{
					((MEMonitorPassThrough) inv)
							.setMode((StorageFilter) this.getConfigManager().getSetting(Settings.STORAGE_FILTER));
				}

				if (inv != null)
				{
					this.checkInterfaceVsStorageBus(target, this.getSide().getOpposite());
						this.handler = new StorageBusInventoryHandler(
								inv,
								this.getStackType(),
								this::getReshuffleAccess,
								targetReference);

					final AccessRestriction currentAccess =
							(AccessRestriction) this.getConfigManager().getSetting(Settings.ACCESS);
					this.handler.setBaseAccess(currentAccess);
					this.handler.setWhitelist(this.getInstalledUpgrades(Upgrades.INVERTER) > 0
							? IncludeExclude.BLACKLIST
							: IncludeExclude.WHITELIST);
					this.handler.setPriority(this.priority);

					boolean extractRights = currentAccess == AccessRestriction.READ;
					final ExtractionMode extractionMode =
							(ExtractionMode) this.getConfigManager().getSetting(Settings.EXTRACTION_MODE);
					if (extractionMode == ExtractionMode.STRICT)
						extractRights |= currentAccess == AccessRestriction.READ_WRITE;
					this.handler.setIsExtractFilterActive(extractRights);

					if (this.getInstalledUpgrades(Upgrades.STICKY) > 0)
						this.handler.setSticky(true);

					if (this.getStackType() == ITEM_STACK_TYPE
							&& this.getInstalledUpgrades(Upgrades.ORE_FILTER) > 0)
					{
						final OreFilteredList partitionList = new OreFilteredList(this.oreFilterString);
						this.handler.setPartitionList(partitionList);
						this.handler.setExtractPartitionList(partitionList);
					}
					else
					{
						final IItemList priorityList = this.getStackType().createList();
						final int slotsToUse = 18 + this.getInstalledUpgrades(Upgrades.CAPACITY) * 9;
						for (int x = 0; x < this.stackConfig.getSizeInventory() && x < slotsToUse; x++)
						{
							final IAEStack<?> stack = this.stackConfig.getAEStackInSlot(x);
							if (stack != null)
								priorityList.add(stack);
						}

						if (this.getStackType() == ITEM_STACK_TYPE
								&& this.getInstalledUpgrades(Upgrades.FUZZY) > 0)
						{
							final FuzzyPriorityList partitionList = new FuzzyPriorityList(
									priorityList,
									(FuzzyMode) this.getConfigManager().getSetting(Settings.FUZZY_MODE));
							this.handler.setPartitionList(partitionList);
							this.handler.setExtractPartitionList(partitionList);
						}
						else
						{
							final PrecisePriorityList partitionList = new PrecisePriorityList(priorityList);
							this.handler.setPartitionList(partitionList);
							this.handler.setExtractPartitionList(partitionList);
						}
					}

					if (inv instanceof IMEMonitor)
						((IBaseMonitor) inv).addListener(this, this.handler);
				}

			}
		}

		if (target != null && this.handler == null)
			this.scheduleDelayedCacheReset();

		// update sleep state...
		if (wasSleeping != this.canSleep())
			try
			{
				final ITickManager tm = this.getProxy().getTick();
				if (this.canSleep())
					tm.sleepDevice(this.getProxy().getNode());
				else
					tm.wakeDevice(this.getProxy().getNode());
			}
			catch (final GridAccessException e)
			{
				// :(
			}

		return this.handler;
	}

	private void checkInterfaceVsStorageBus(final TileEntity target, final ForgeDirection side)
	{
		IInterfaceHost achievement = null;

		if (target instanceof IInterfaceHost)
			achievement = (IInterfaceHost) target;

		if (target instanceof IPartHost)
		{
			final Object part = ((IPartHost) target).getPart(side);
			if (part instanceof IInterfaceHost)
				achievement = (IInterfaceHost) part;
		}

		if (achievement != null && achievement.getActionableNode() != null)
			Platform.addStat(achievement.getActionableNode().getPlayerID(), Achievements.Recursive.getAchievement());
		// Platform.addStat( getActionableNode().getPlayerID(), Achievements.Recursive.getAchievement() );
	}

	@Override
	public List<IMEInventoryHandler> getCellArray(final IAEStackType<?> type)
	{
		if (type == this.getStackType())
		{
			final IMEInventoryHandler out = this.getProxy().isActive() ? this.getInternalHandler() : null;
			if (out != null)
				return Collections.singletonList(out);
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
		this.getHost().markForSave();
		this.resetCache(true);
	}

	@Override
	public void blinkCell(final int slot)
	{
	}

	@Override
	public boolean needSyncGUI()
	{
		return this.needSyncGUI;
	}

	@Override
	public void setNeedSyncGUI(final boolean needSyncGUI)
	{
		this.needSyncGUI = needSyncGUI;
	}

	@Override
	public void saveAEStackInv()
	{
		this.saveChanges();
	}

	@Override
	public IAEStackInventory getAEInventoryByName(final StorageName name)
	{
		if (name == StorageName.CONFIG)
			return this.stackConfig;
		return null;
	}

	@Override
	public AccessRestriction getReshuffleAccess()
	{
		return (AccessRestriction) this.getConfigManager().getSetting(Settings.RESHUFFLE_ACCESS);
	}

	@Override
	public String getFilter()
	{
		return this.oreFilterString;
	}

	@Override
	public void setFilter(final String filter)
	{
		this.oreFilterString = filter == null ? "" : filter;
		this.resetCache(true);
		this.getHost().markForSave();
	}

	@Override
	public ItemStack getPrimaryGuiIcon()
	{
		return this.getItemStack();
	}

	@Override
	public String getPartName()
	{
		return this.getItemStack().getDisplayName();
	}

	@Override
	@Method(iname = IntegrationType.BuildCraftTransport)
	public ConnectOverride overridePipeConnection(final PipeType type, final ForgeDirection with)
	{
		return type == PipeType.ITEM && with == this.getSide() ? ConnectOverride.CONNECT : ConnectOverride.DISCONNECT;
	}

	@Override
	public void saveChanges(final IMEInventory cellInventory)
	{
		// nope!
	}
}
