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

package appeng.container;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IStorageBus;
import appeng.api.storage.ICellContainer;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.DimensionalCoord;
import appeng.tile.inventory.IAEStackInventory;
import appeng.api.util.FlowSearchDTO;
import appeng.api.util.ItemSearchDTO;
import appeng.client.me.InternalSlotME;
import appeng.client.me.SlotME;
import appeng.container.guisync.DataSynchronization;
import appeng.container.guisync.GuiSync;
import appeng.container.guisync.SyncData;
import appeng.container.sync.SyncEndpoint;
import appeng.container.sync.SyncManager;
import appeng.container.sync.SyncRegistrar;
import appeng.container.slot.*;
import appeng.container.interfaces.IInventorySlotAware;
import appeng.core.AEConfig;
import appeng.core.AELog;
import appeng.core.sync.GuiBridge;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketHighlightBlockStorage;
import appeng.core.sync.packets.PacketGuiDataSync;
import appeng.core.sync.packets.PacketHighlightItemFlow;
import appeng.core.sync.packets.PacketInventoryAction;
import appeng.core.sync.packets.PacketPartialItem;
import appeng.core.sync.packets.PacketValueConfig;
import appeng.core.sync.packets.PacketVirtualSlot;
import appeng.helpers.ICustomNameObject;
import appeng.helpers.IPrimaryGuiIconProvider;
import appeng.helpers.InventoryAction;
import appeng.me.Grid;
import appeng.me.NetworkList;
import appeng.me.cache.ItemFlowGridCache;
import appeng.parts.AEBasePart;
import appeng.parts.misc.PartStorageBus;
import appeng.tile.storage.TileChest;
import appeng.tile.storage.TileDrive;
import appeng.util.IterationCounter;
import appeng.tile.AEBaseTile;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEFluidStackType;
import appeng.util.item.AEItemStackType;
import com.gamerforea.ae.EventConfig;
import appeng.util.PlayerCooldownManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.Pair;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.*;

public abstract class AEBaseContainer extends Container
{
	private static final int MAX_PARTIAL_ITEM_PAGES = 0xFF;
	private static final int MAX_PARTIAL_ITEM_BYTES = MAX_PARTIAL_ITEM_PAGES * PacketPartialItem.MAX_PAGE_SIZE;

	private final InventoryPlayer invPlayer;
	private final BaseActionSource mySrc;
	private final HashSet<Integer> locked = new HashSet<>();
	private final TileEntity tileEntity;
	private final IPart part;
	private final IGuiItemObject obj;
	private final int targetSlotIndex;
	private final List<PacketPartialItem> dataChunks = new LinkedList<>();
	private final HashMap<Integer, SyncData> syncData = new HashMap<>();
	private DataSynchronization dataSync;
	private final SyncManager syncManager = new SyncManager(this);
	private boolean needsFullVirtualSlotSync = true;
	private boolean isContainerValid = true;
	private String customName;
	private ContainerOpenContext openContext;
	private PrimaryGui primaryGui;
	private int switchAbleGuiItemNext = Integer.MIN_VALUE;
	private IMEInventoryHandler<IAEItemStack> cellInv;
	private IEnergySource powerSrc;
	private boolean sentCustomName;
	private int ticksSinceCheck = 900;
	private IAEStack<?> clientRequestedTargetItem = null;

	// TODO gamerforEA code start
	private static final PlayerCooldownManager CRAFT_TERM_COOLDOWN_MANAGER = new PlayerCooldownManager(() -> EventConfig.craftTermCooldown);
	private final boolean needClose;
	private TileEntity partTile;

	private TileEntity getCurrentPartTile()
	{
		return this.part instanceof AEBasePart ? ((AEBasePart) this.part).getTile() : null;
	}

	private void updatePartTile()
	{
		this.partTile = this.getCurrentPartTile();
	}

	private boolean isValidPartTile()
	{
		final boolean enforceSingleGui = this.useGuiOnePlayer();
		if (!enforceSingleGui)
			return true;

		final boolean sameHostTile = this.partTile == null || this.partTile == this.getCurrentPartTile();
		return isPartContainerCurrent(true, sameHostTile, this.isPartStillInstalled());
	}

	private boolean isPartStillInstalled()
	{
		if (!(this.part instanceof AEBasePart))
			return true;

		final AEBasePart part = (AEBasePart) this.part;
		return isPartInstalled(part, part.getHost(), part.getSide());
	}

	static boolean isPartInstalled(final IPart part, final IPartHost host, final ForgeDirection side)
	{
		return part != null && host != null && side != null && host.getPart(side) == part;
	}

	static boolean isPartContainerCurrent(final boolean enforceSingleGui, final boolean sameHostTile,
				final boolean samePartInstalled)
	{
		return !enforceSingleGui || sameHostTile && samePartInstalled;
	}

	protected boolean useGuiOnePlayer()
	{
		return EventConfig.guiOnePlayer;
	}

	@Override
	public void onContainerClosed(EntityPlayer player)
	{
		if (this.useGuiOnePlayer() && !this.needClose && this.tileEntity instanceof AEBaseTile)
			((AEBaseTile) this.tileEntity).isGuiOpened = false;
		super.onContainerClosed(player);
	}
	// TODO gamerforEA code end

	public AEBaseContainer(final InventoryPlayer ip, final TileEntity myTile, final IPart myPart)
	{
		this(ip, myTile, myPart, null);
	}

	public AEBaseContainer(final InventoryPlayer ip, final TileEntity myTile, final IPart myPart, final IGuiItemObject gio)
	{
		this.invPlayer = ip;
		this.tileEntity = myTile;
		this.part = myPart;
		this.obj = gio;

		// TODO gamerforEA code start
		if (this.useGuiOnePlayer())
		{
			this.needClose = myTile instanceof AEBaseTile && ((AEBaseTile) myTile).isGuiOpened;
			if (!this.needClose && myTile instanceof AEBaseTile)
				((AEBaseTile) myTile).isGuiOpened = true;
			this.updatePartTile();
		}
		else
			this.needClose = false;
		// TODO gamerforEA code end

		this.mySrc = new PlayerSource(ip.player, this.getActionHost());
		final Object target = this.getTarget();
		this.targetSlotIndex = this.tileEntity == null && target instanceof IInventorySlotAware
				? ((IInventorySlotAware) target).getInventorySlot()
				: Integer.MIN_VALUE;
		this.prepareSync();
	}

	protected IActionHost getActionHost()
	{
		if (this.obj instanceof IActionHost)
			return (IActionHost) this.obj;

		if (this.tileEntity instanceof IActionHost)
			return (IActionHost) this.tileEntity;

		if (this.part instanceof IActionHost)
			return (IActionHost) this.part;

		return null;
	}

	private void prepareSync()
	{
		for (final Field f : this.getClass().getFields())
		{
			if (f.isAnnotationPresent(GuiSync.class))
			{
				final GuiSync annotation = f.getAnnotation(GuiSync.class);
				if (this.syncData.containsKey(annotation.value()))
					AELog.warn("Channel already in use: " + annotation.value() + " for " + f.getName());
				else
					this.syncData.put(annotation.value(), new SyncData(this, f, annotation));
			}
		}
	}

	public final void receiveSyncData(final ByteBuf data)
	{
		if (data.readableBytes() >= 4 && data.getInt(data.readerIndex()) == SyncData.LONG_SYNC_MAGIC)
		{
			if (data.readableBytes() < 16)
				return;

			data.skipBytes(4);
			final int channel = data.readInt();
			final long value = data.readLong();
			final SyncData sync = this.syncData.get(channel);
			if (sync != null)
				sync.update(value);
			return;
		}

		if (data.readableBytes() < 4)
			return;
		if (this.dataSync == null)
			this.dataSync = new DataSynchronization(this);

		final Object2ObjectOpenHashMap<String, Pair<Object, Object>> updatedFields =
				new Object2ObjectOpenHashMap<>();
		this.dataSync.readUpdate(data, updatedFields);
		for (final Map.Entry<String, Pair<Object, Object>> entry : updatedFields.entrySet())
		{
			final Pair<Object, Object> values = entry.getValue();
			this.onUpdate(entry.getKey(), values.left(), values.right());
		}
	}

	public final SyncManager getSyncManager()
	{
		return this.syncManager;
	}

	/**
	 * Returns the root registrar for explicitly synchronized container values.
	 * Handlers must be registered before synchronization starts.
	 */
	protected final SyncRegistrar syncRegistrar()
	{
		return this.syncManager.root();
	}

	public final void receiveSyncData(final SyncEndpoint remoteEndpoint, final ByteBuf data)
	{
		this.syncManager.readIncoming(remoteEndpoint, data);
	}

	public AEBaseContainer(final InventoryPlayer ip, final Object anchor)
	{
		this.invPlayer = ip;
		this.tileEntity = anchor instanceof TileEntity ? (TileEntity) anchor : null;
		this.part = anchor instanceof IPart ? (IPart) anchor : null;
		this.obj = anchor instanceof IGuiItemObject ? (IGuiItemObject) anchor : null;

		if (this.tileEntity == null && this.part == null && this.obj == null)
			throw new IllegalArgumentException("Must have a valid anchor, instead " + anchor + " in " + ip);

		if (this.obj instanceof IInventorySlotAware)
			this.lockPlayerInventorySlot(((IInventorySlotAware) this.obj).getInventorySlot());

		// TODO gamerforEA code start
		if (this.useGuiOnePlayer())
		{
			this.needClose = anchor instanceof AEBaseTile && ((AEBaseTile) anchor).isGuiOpened;
			if (!this.needClose && anchor instanceof AEBaseTile)
				((AEBaseTile) anchor).isGuiOpened = true;
			this.updatePartTile();
		}
		else
			this.needClose = false;
		// TODO gamerforEA code end

		this.mySrc = new PlayerSource(ip.player, this.getActionHost());
		final Object target = this.getTarget();
		this.targetSlotIndex = this.tileEntity == null && target instanceof IInventorySlotAware
				? ((IInventorySlotAware) target).getInventorySlot()
				: Integer.MIN_VALUE;
		this.prepareSync();
	}

	public void postPartial(final PacketPartialItem packetPartialItem)
	{
		// TODO gamerforEA code start
		final int page = packetPartialItem.getPage();
		final int pageCount = packetPartialItem.getPageCount();
		if (pageCount < 1 || pageCount > MAX_PARTIAL_ITEM_PAGES || page >= pageCount
				|| packetPartialItem.getSize() > PacketPartialItem.MAX_PAGE_SIZE
				|| page != this.dataChunks.size()
				|| (!this.dataChunks.isEmpty() && pageCount != this.dataChunks.get(0).getPageCount()))
		{
			this.dataChunks.clear();
			return;
		}

		this.dataChunks.add(packetPartialItem);
		if (page + 1 == pageCount)
			this.parsePartials();
		// TODO gamerforEA code end
	}

	private void parsePartials()
	{
		int total = 0;
		for (final PacketPartialItem ppi : this.dataChunks)
		{
			final int size = ppi.getSize();
			if (size > PacketPartialItem.MAX_PAGE_SIZE || total > MAX_PARTIAL_ITEM_BYTES - size)
			{
				this.dataChunks.clear();
				return;
			}
			total += size;
		}

		final byte[] buffer = new byte[total];
		int cursor = 0;

		for (final PacketPartialItem ppi : this.dataChunks)
			cursor = ppi.write(buffer, cursor);

		try
		{
			final NBTTagCompound data = PartialItemNbtReader.read(buffer);
			if (data != null)
				this.setTargetStack(IAEStack.fromNBTGeneric(data));
		}
		catch (final IOException | RuntimeException e)
		{
			AELog.debug(e);
		}
		finally
		{
			this.dataChunks.clear();
		}
	}

	public IAEStack<?> getTargetStack()
	{
		return this.clientRequestedTargetItem;
	}

	public void setTargetStack(final IAEStack<?> stack)
	{
		// client doesn't need to re-send, makes for lower overhead rapid packets.
		if (Platform.isClient())
		{
			if (stack == null)
			{
				if (this.clientRequestedTargetItem == null)
					return;
			}
			else if (stack.equals(this.clientRequestedTargetItem))
				return;

			final ByteArrayOutputStream stream = new ByteArrayOutputStream();
			final NBTTagCompound item = new NBTTagCompound();

			if (stack != null)
				stack.writeToNBTGeneric(item);

			try
			{
				CompressedStreamTools.writeCompressed(item, stream);

				final int maxChunkSize = PacketPartialItem.MAX_PAGE_SIZE;
				if (stream.size() > MAX_PARTIAL_ITEM_PAGES * (long) maxChunkSize)
				{
					AELog.warn("Skipping target-item sync that exceeds the %d-page packet format limit", MAX_PARTIAL_ITEM_PAGES);
					return;
				}

				final List<byte[]> miniPackets = new LinkedList<>();
				final byte[] data = stream.toByteArray();

				final ByteArrayInputStream bis = new ByteArrayInputStream(data, 0, stream.size());
				while (bis.available() > 0)
				{
					final int nextBLock = bis.available() > maxChunkSize ? maxChunkSize : bis.available();
					final byte[] nextSegment = new byte[nextBLock];
					bis.read(nextSegment);
					miniPackets.add(nextSegment);
				}
				bis.close();
				stream.close();

				int page = 0;
				for (final byte[] packet : miniPackets)
				{
					final PacketPartialItem ppi = new PacketPartialItem(page, miniPackets.size(), packet);
					page++;
					NetworkHandler.instance.sendToServer(ppi);
				}
			}
			catch (final IOException e)
			{
				AELog.debug(e);
				return;
			}
		}

		this.clientRequestedTargetItem = stack == null ? null : stack.copy();
	}

	public BaseActionSource getActionSource()
	{
		return this.mySrc;
	}

	public void verifyPermissions(final SecurityPermissions security, final boolean requirePower)
	{
		if (Platform.isClient())
			return;

		this.ticksSinceCheck++;
		if (this.ticksSinceCheck < 20)
			return;

		this.ticksSinceCheck = 0;
		this.setValidContainer(this.isValidContainer() && this.hasAccess(security, requirePower));
	}

	protected boolean hasAccess(final SecurityPermissions perm, final boolean requirePower)
	{
		final IActionHost host = this.getActionHost();

		if (host != null)
		{
			final IGridNode gn = host.getActionableNode();
			if (gn != null)
			{
				final IGrid g = gn.getGrid();
				if (g != null)
				{
					if (requirePower)
					{
						final IEnergyGrid eg = g.getCache(IEnergyGrid.class);
						if (!eg.isNetworkPowered())
							return false;
					}

					final ISecurityGrid sg = g.getCache(ISecurityGrid.class);
					return sg.hasPermission(this.getInventoryPlayer().player, perm);
				}
			}
		}

		return false;
	}

	public void lockPlayerInventorySlot(final int idx)
	{
		this.locked.add(idx);
	}

	public Object getTarget()
	{
		if (this.tileEntity != null)
			return this.tileEntity;
		if (this.part != null)
			return this.part;
		return this.obj;
	}

	public InventoryPlayer getPlayerInv()
	{
		return this.getInventoryPlayer();
	}

	public TileEntity getTileEntity()
	{
		return this.tileEntity;
	}

	public final void updateFullProgressBar(final int idx, final long value)
	{
		if (this.syncData.containsKey(idx))
		{
			this.syncData.get(idx).update(value);
			return;
		}

		this.updateProgressBar(idx, (int) value);
	}

	public void stringSync(final int idx, final String value)
	{
		if (this.syncData.containsKey(idx))
			this.syncData.get(idx).update(value);
	}

	protected void bindPlayerInventory(final InventoryPlayer inventoryPlayer, final int offsetX, final int offsetY)
	{
		// bind player inventory
		for (int i = 0; i < 3; i++)
		{
			for (int j = 0; j < 9; j++)
			{
				if (this.locked.contains(j + i * 9 + 9))
					this.addSlotToContainer(new SlotDisabled(inventoryPlayer, j + i * 9 + 9, 8 + j * 18 + offsetX, offsetY + i * 18));
				else
					this.addSlotToContainer(new SlotPlayerInv(inventoryPlayer, j + i * 9 + 9, 8 + j * 18 + offsetX, offsetY + i * 18));
			}
		}

		// bind player hotbar
		for (int i = 0; i < 9; i++)
		{
			if (this.locked.contains(i))
				this.addSlotToContainer(new SlotDisabled(inventoryPlayer, i, 8 + i * 18 + offsetX, 58 + offsetY));
			else
				this.addSlotToContainer(new SlotPlayerHotBar(inventoryPlayer, i, 8 + i * 18 + offsetX, 58 + offsetY));
		}
	}

	@Override
	protected Slot addSlotToContainer(final Slot newSlot)
	{
		if (newSlot instanceof AppEngSlot)
		{
			final AppEngSlot s = (AppEngSlot) newSlot;
			s.setContainer(this);
			return super.addSlotToContainer(newSlot);
		}
		else
			throw new IllegalArgumentException("Invalid Slot [" + newSlot + "]for AE Container instead of AppEngSlot.");
	}

	@Override
	public void detectAndSendChanges()
	{
		this.sendCustomName();

		if (Platform.isServer())
		{
			if (this.dataSync == null)
			{
				this.dataSync = new DataSynchronization(this);
				if (this.dataSync.hasFields() && this.invPlayer.player instanceof EntityPlayerMP)
					NetworkHandler.instance.sendTo(new PacketGuiDataSync(this.dataSync::writeAll),
							(EntityPlayerMP) this.invPlayer.player);
			}

			if (this.dataSync.hasChanges() && this.invPlayer.player instanceof EntityPlayerMP)
				NetworkHandler.instance.sendTo(new PacketGuiDataSync(this.dataSync::writeChanges),
						(EntityPlayerMP) this.invPlayer.player);

			this.syncManager.flushSync();

			for (final Object crafter : this.crafters)
			{
				final ICrafting icrafting = (ICrafting) crafter;

				for (final SyncData sd : this.syncData.values())
					sd.tick(icrafting);
			}
		}

		super.detectAndSendChanges();
	}

	public boolean isValidSrcSlotForTransfer(final AppEngSlot clickSlot)
	{
		if (clickSlot == null || !clickSlot.getHasStack()
				|| clickSlot instanceof SlotDisabled
				|| clickSlot instanceof SlotInaccessible)
			return false;

		return clickSlot.getStack() != null;
	}

	public List<AppEngSlot> getValidDestinationSlots(final boolean isPlayerSideSlot, final ItemStack stackInSlot)
	{
		final List<AppEngSlot> selectedSlots = new ArrayList<>();

		for (final Object inventorySlot : this.inventorySlots)
		{
			final AppEngSlot slot = (AppEngSlot) inventorySlot;

			if (isPlayerSideSlot == slot.isPlayerSide())
				continue;
			if (slot instanceof SlotDisabled || slot instanceof SlotFake || slot instanceof SlotCraftingMatrix)
				continue;

			if (slot.isItemValid(stackInSlot))
				selectedSlots.add(slot);
		}

		return selectedSlots;
	}

	public SlotFake getValidDestinationFakeSlot(final ItemStack stackInSlot)
	{
		for (final Object inventorySlot : this.inventorySlots)
		{
			final AppEngSlot slot = (AppEngSlot) inventorySlot;
			final ItemStack destination = slot.getStack();

			if (!slot.isPlayerSide() && slot instanceof SlotFake)
			{
				if (Platform.isSameItemPrecise(destination, stackInSlot))
					return null;
				if (destination == null)
					return (SlotFake) slot;
			}
		}

		return null;
	}

	@Override
	public ItemStack transferStackInSlot(final EntityPlayer p, final int idx)
	{
		if (Platform.isClient())
			return null;

		boolean hasMETiles = false;
		for (final Object is : this.inventorySlots)
		{
			if (is instanceof InternalSlotME)
			{
				hasMETiles = true;
				break;
			}
		}

		if (hasMETiles && Platform.isClient())
			return null;

		final AppEngSlot clickSlot = (AppEngSlot) this.inventorySlots.get(idx); // require AE SLots!

		if (clickSlot instanceof SlotDisabled || clickSlot instanceof SlotInaccessible)
			return null;
		if (clickSlot != null && clickSlot.getHasStack())
		{
			ItemStack tis = clickSlot.getStack();

			if (tis == null)
				return null;

			final List<Slot> selectedSlots = new ArrayList<>();

			/**
			 * Gather a list of valid destinations.
			 */
			if (clickSlot.isPlayerSide())
			{
				tis = this.shiftStoreItem(tis);

				// TODO gamerforEA code start
				clickSlot.putStack(tis != null ? tis.copy() : null);
				// TODO gamerforEA code end

				// target slots in the container...
				for (final Object inventorySlot : this.inventorySlots)
				{
					final AppEngSlot cs = (AppEngSlot) inventorySlot;

					if (!cs.isPlayerSide() && !(cs instanceof SlotFake) && !(cs instanceof SlotCraftingMatrix))
						if (cs.isItemValid(tis))
							selectedSlots.add(cs);
				}
			}
			else
				// target slots in the container...
				for (final Object inventorySlot : this.inventorySlots)
				{
					final AppEngSlot cs = (AppEngSlot) inventorySlot;

					if (cs.isPlayerSide() && !(cs instanceof SlotFake) && !(cs instanceof SlotCraftingMatrix))
						if (cs.isItemValid(tis))
							selectedSlots.add(cs);
				}

			/**
			 * Handle Fake Slot Shift clicking.
			 */
			if (selectedSlots.isEmpty() && clickSlot.isPlayerSide())
				if (tis != null)
					// target slots in the container...
					for (final Object inventorySlot : this.inventorySlots)
					{
						final AppEngSlot cs = (AppEngSlot) inventorySlot;
						final ItemStack destination = cs.getStack();

						if (!cs.isPlayerSide() && cs instanceof SlotFake)
							if (Platform.isSameItemPrecise(destination, tis))
								return null;
							else if (destination == null)
							{
								cs.putStack(tis.copy());
								cs.onSlotChanged();
								this.updateSlot(cs);
								return null;
							}
					}

			if (tis != null)
			{
				// find partials..
				for (final Slot d : selectedSlots)
				{
					if (d instanceof SlotDisabled || d instanceof SlotME)
						continue;

					if (d.isItemValid(tis))
						if (d.getHasStack())
						{
							final ItemStack t = d.getStack();

							if (Platform.isSameItemPrecise(tis, t)) // t.isItemEqual(tis))
							{
								int maxSize = t.getMaxStackSize();
								if (maxSize > d.getSlotStackLimit())
									maxSize = d.getSlotStackLimit();

								int placeAble = maxSize - t.stackSize;

								if (tis.stackSize < placeAble)
									placeAble = tis.stackSize;

								t.stackSize += placeAble;
								tis.stackSize -= placeAble;

								if (tis.stackSize <= 0)
								{
									clickSlot.putStack(null);
									d.onSlotChanged();

									// if ( hasMETiles ) updateClient();

									this.updateSlot(clickSlot);
									this.updateSlot(d);
									return null;
								}
								else
									this.updateSlot(d);
							}
						}
				}

				// any match..
				for (final Slot d : selectedSlots)
				{
					if (d instanceof SlotDisabled || d instanceof SlotME)
						continue;

					if (d.isItemValid(tis))
						if (d.getHasStack())
						{
							final ItemStack t = d.getStack();

							if (Platform.isSameItemPrecise(t, tis))
							{
								int maxSize = t.getMaxStackSize();
								if (d.getSlotStackLimit() < maxSize)
									maxSize = d.getSlotStackLimit();

								int placeAble = maxSize - t.stackSize;

								if (tis.stackSize < placeAble)
									placeAble = tis.stackSize;

								t.stackSize += placeAble;
								tis.stackSize -= placeAble;

								if (tis.stackSize <= 0)
								{
									clickSlot.putStack(null);
									d.onSlotChanged();

									// if ( worldEntity != null )
									// worldEntity.markDirty();
									// if ( hasMETiles ) updateClient();

									this.updateSlot(clickSlot);
									this.updateSlot(d);
									return null;
								}
								else
									this.updateSlot(d);
							}
						}
						else
						{
							int maxSize = tis.getMaxStackSize();
							if (maxSize > d.getSlotStackLimit())
								maxSize = d.getSlotStackLimit();

							final ItemStack tmp = tis.copy();
							if (tmp.stackSize > maxSize)
								tmp.stackSize = maxSize;

							tis.stackSize -= tmp.stackSize;
							d.putStack(tmp);

							if (tis.stackSize <= 0)
							{
								clickSlot.putStack(null);
								d.onSlotChanged();

								// if ( worldEntity != null )
								// worldEntity.markDirty();
								// if ( hasMETiles ) updateClient();

								this.updateSlot(clickSlot);
								this.updateSlot(d);
								return null;
							}
							else
								this.updateSlot(d);
						}
				}
			}

			clickSlot.putStack(tis != null ? tis.copy() : null);
		}

		this.updateSlot(clickSlot);
		return null;
	}

	@Override
	public final void updateProgressBar(final int idx, final int value)
	{
		if (this.syncData.containsKey(idx))
			this.syncData.get(idx).update((long) value);
	}

	@Override
	public boolean canInteractWith(final EntityPlayer entityplayer)
	{
		// TODO gamerforEA code start
		if (this.needClose)
			return false;
		// TODO gamerforEA code end

		if (this.isValidContainer())
		{
			if (this.tileEntity instanceof IInventory)
				return ((IInventory) this.tileEntity).isUseableByPlayer(entityplayer);

			// TODO gamerforEA code replace, old code:
			// return true;
			return this.isValidPartTile();
			// TODO gamerforEA code end
		}
		return false;
	}

	@Override
	public boolean canDragIntoSlot(final Slot s)
	{
		return ((AppEngSlot) s).isDraggable();
	}

	public void doAction(final EntityPlayerMP player, final InventoryAction action, final int slot, final long id)
	{
		final boolean isSlotValid = slot >= 0 && slot < this.inventorySlots.size();

		// TODO gamerforEA code start
		if (action == InventoryAction.MOVE_REGION
				&& !(id == 0 && isSlotValid && this.getSlot(slot) instanceof SlotCraftingMatrix))
			return;
		// TODO gamerforEA code end

		if (isSlotValid)
		{
			final Slot s = this.getSlot(slot);

			if (s instanceof SlotCraftingTerm)
			{
				switch (action)
				{
					case CRAFT_SHIFT:
					case CRAFT_ITEM:
					case CRAFT_STACK:
						// TODO gamerforEA code start
						if (!CRAFT_TERM_COOLDOWN_MANAGER.add(player))
							break;
						// TODO gamerforEA code end

						((SlotCraftingTerm) s).doClick(action, player);
						this.updateHeld(player);
						break;
					default:
						break;
				}
			}

			if (s instanceof SlotFake)
			{
				final ItemStack hand = player.inventory.getItemStack();

				switch (action)
				{
					case PICKUP_OR_SET_DOWN:
						if (hand == null)
							s.putStack(null);
						else
							s.putStack(hand.copy());
						break;
					case PLACE_SINGLE:
						if (hand != null)
						{
							final ItemStack is = hand.copy();
							is.stackSize = 1;
							s.putStack(is);
						}
						break;
					case SPLIT_OR_PLACE_SINGLE:
						ItemStack is = s.getStack();
						if (is != null)
						{
							if (hand == null)
							{
								if (is.stackSize > 1)
									is.stackSize--;
							}
							else if (hand.isItemEqual(is))
								is.stackSize = Math.min(is.getMaxStackSize(), is.stackSize + 1);
							else
							{
								is = hand.copy();
								is.stackSize = 1;
							}

							s.putStack(is);
						}
						else if (hand != null)
						{
							is = hand.copy();
							is.stackSize = 1;
							s.putStack(is);
						}
						break;
					default:
						break;
				}
			}

			if (action == InventoryAction.MOVE_REGION)
			{
				if (s instanceof SlotFake || s instanceof SlotPatternTerm)
					return;

				final List<Slot> from = new LinkedList<>();
				for (final Object candidate : this.inventorySlots)
				{
					if (candidate instanceof Slot && candidate.getClass() == s.getClass())
						from.add((Slot) candidate);
				}

				for (final Slot source : from)
					this.transferStackInSlot(player, source.slotNumber);
			}

			return;
		}

		final IAEStack<?> slotItem = this.clientRequestedTargetItem;

		switch (action)
		{
			case CREATIVE_DUPLICATE:
				if (player.capabilities.isCreativeMode && slotItem instanceof IAEItemStack)
				{
					final ItemStack is = ((IAEItemStack) slotItem).getItemStack();
					is.stackSize = is.getMaxStackSize();
					player.inventory.setItemStack(is);
					this.updateHeld(player);
				}
				break;
			case FIND_ITEMS:
				if (slotItem == null)
					return;

				final IAEStackType<?> stackType = slotItem.getStackType();
				final Class<? extends IGridHost> storageBusClass;
				if (stackType == AEItemStackType.ITEM_STACK_TYPE)
					storageBusClass = PartStorageBus.class;
				else if (stackType == AEFluidStackType.FLUID_STACK_TYPE)
					storageBusClass = getFluidStorageBusClass();
				else
					storageBusClass = null;

				final Class<? extends IGridHost> connectionClass =
						storageBusClass == null ? PartStorageBus.class : storageBusClass;

				IGrid grid = null;
				final IActionHost host = this.getActionHost();
				if (host == null)
					return;

				final IGridNode node = host.getActionableNode();
				if (node != null)
					grid = node.getGrid();
				if (grid == null)
					return;

				final List<ItemSearchDTO> coords = new ArrayList<>();
				final Set<IGridNode> machineList = new LinkedHashSet<>();
				final NetworkList grids = grid.getAllRecursiveGridConnections(connectionClass);
				for (final Grid subnet : grids)
				{
					for (final IGridNode candidate : subnet.getNodes())
					{
						final IGridHost candidateMachine = candidate.getMachine();
						if (candidateMachine instanceof TileDrive || candidateMachine instanceof TileChest
								|| candidateMachine instanceof ICellContainer
								|| storageBusClass != null && storageBusClass.isInstance(candidateMachine))
							machineList.add(candidate);
					}
				}

				int machineCount = 0;
				for (final IGridNode gridNode : machineList)
				{
					if (machineCount >= AEConfig.instance.maxMachineChecks)
						break;
					machineCount++;
					final IGridHost machine = gridNode.getMachine();
					final HighlightNameData machineNameData = this.getHighlightNameData(gridNode, machine);

					if (machine instanceof TileDrive)
					{
						final TileDrive drive = (TileDrive) machine;
						for (int i = 0; i < drive.getSizeInventory(); i++)
						{
							final IMEInventoryHandler cell = drive.getCellInvBySlot(i, slotItem.getStackType());
							if (cell == null || cell.getStackType() != slotItem.getStackType())
								continue;

							final IAEStack<?> result = cell.getAvailableItem(slotItem, IterationCounter.fetchNewId());
							if (result == null)
								continue;

							coords.add(new ItemSearchDTO(drive.getLocation(), result, machineNameData.name,
									machineNameData.translate, i, drive.getForward(), drive.getUp()));
						}
					}
					if (machine instanceof PartStorageBus)
					{
						final PartStorageBus storageBus = (PartStorageBus) machine;
						if (storageBus.getConnectedGrid() != null
								|| storageBus.getStackType() != stackType)
							continue;

						final IMEInventoryHandler handler = storageBus.getInternalHandler();
						if (handler == null)
							continue;
						final IAEStack<?> result = handler.getAvailableItem(slotItem, IterationCounter.fetchNewId());
						if (result == null)
							continue;

						coords.add(new ItemSearchDTO(storageBus.getLocation(), result, machineNameData.name,
								machineNameData.translate));
					}
					else if (machine instanceof IStorageBus)
						this.addStorageBusResult(machine, (IStorageBus) machine, slotItem, machineNameData, coords);
					else if (storageBusClass != null && storageBusClass != PartStorageBus.class
							&& storageBusClass.isInstance(machine) && !(machine instanceof ICellContainer))
						this.addFluidStorageBusResult(storageBusClass, machine, slotItem, machineNameData, coords);
					else if (machine instanceof ICellContainer && !(machine instanceof TileDrive)
							&& !(machine instanceof TileChest))
					{
						final IGridBlock machineGridBlock = gridNode.getGridBlock();
						final DimensionalCoord location = machineGridBlock == null ? null : machineGridBlock.getLocation();
						for (final IMEInventoryHandler handler :
								((ICellContainer) machine).getCellArray(stackType))
						{
							if (handler == null || handler.getStackType() != stackType)
								continue;
							final IAEStack<?> result = handler.getAvailableItem(slotItem, IterationCounter.fetchNewId());
							if (result != null && location != null)
								coords.add(new ItemSearchDTO(location, result, machineNameData.name, machineNameData.translate));
						}
					}

					if (machine instanceof TileChest)
					{
						final TileChest chest = (TileChest) machine;
						try
						{
							final List<IMEInventoryHandler> chestCells = chest.getCellArray(slotItem.getStackType());
							if (chestCells.isEmpty())
								continue;
							final IMEInventoryHandler handler = chestCells.get(0);
							final IAEStack<?> result = handler.getAvailableItem(slotItem, IterationCounter.fetchNewId());
							if (result == null)
								continue;

							coords.add(new ItemSearchDTO(chest.getLocation(), result, machineNameData.name,
									machineNameData.translate));
						}
						catch (final Exception e)
						{
							// Ignore cells that cannot be queried.
						}
					}
				}

				this.highlightBlocks(player, coords);
				break;
			case LOCATE_ITEM_FLOW:
				if (this.clientRequestedTargetItem == null)
					return;

				final IActionHost actionHost = this.getActionHost();
				if (actionHost == null)
					return;
				final IGridNode actionNode = actionHost.getActionableNode();
				if (actionNode == null)
					return;
				final IGrid actionGrid = actionNode.getGrid();
				if (actionGrid == null)
					return;

				final ItemFlowGridCache flowCache = actionGrid.getCache(ItemFlowGridCache.class);
				final List<FlowSearchDTO> flowCoords = flowCache.getRecentFlow(this.clientRequestedTargetItem);
				this.highlightItemFlow(player, flowCoords, this.clientRequestedTargetItem.getItemStackForNEI());
				break;
			default:
				break;
		}
	}

	private HighlightNameData getHighlightNameData(final IGridNode gridNode, final IGridHost machine)
	{
		if (machine instanceof ICustomNameObject)
		{
			final ICustomNameObject customNameObject = (ICustomNameObject) machine;
			if (customNameObject.hasCustomName())
				return new HighlightNameData(customNameObject.getCustomName(), false);
		}

		final IGridBlock gridBlock = gridNode.getGridBlock();
		if (gridBlock != null)
		{
			final ItemStack machineRepresentation = gridBlock.getMachineRepresentation();
			if (machineRepresentation != null && machineRepresentation.getItem() != null)
				return new HighlightNameData(machineRepresentation.getUnlocalizedName(), true);
		}

		return new HighlightNameData(machine.getClass().getSimpleName(), false);
	}

	private void addStorageBusResult(final IGridHost machine, final IStorageBus storageBus,
			final IAEStack<?> target, final HighlightNameData machineNameData, final List<ItemSearchDTO> coords)
	{
		if (storageBus.getStackType() != target.getStackType())
			return;

		try
		{
			try
			{
				final IGrid connectedGrid = (IGrid) machine.getClass().getMethod("getConnectedGrid").invoke(machine);
				if (connectedGrid != null)
					return;
			}
			catch (final NoSuchMethodException ignored)
			{
				// Not every storage-bus implementation bridges to another grid.
			}

			final IMEInventoryHandler handler = storageBus.getInternalHandler();
			if (handler == null)
				return;

			final IAEStack<?> result = handler.getAvailableItem(target, IterationCounter.fetchNewId());
			final DimensionalCoord location = this.getMachineLocation(machine);
			if (result != null && location != null)
				coords.add(new ItemSearchDTO(location, result, machineNameData.name, machineNameData.translate));
		}
		catch (final ReflectiveOperationException | ClassCastException | LinkageError e)
		{
			AELog.debug(e);
		}
	}

	private DimensionalCoord getMachineLocation(final IGridHost machine)
	{
		if (machine instanceof AEBasePart)
			return ((AEBasePart) machine).getLocation();
		if (machine instanceof TileEntity)
			return new DimensionalCoord((TileEntity) machine);
		return null;
	}

	private static Class<? extends IGridHost> getFluidStorageBusClass()
	{
		try
		{
			return Class.forName("com.glodblock.github.common.parts.PartFluidStorageBus", false,
					AEBaseContainer.class.getClassLoader()).asSubclass(IGridHost.class);
		}
		catch (final ClassNotFoundException | ClassCastException | LinkageError e)
		{
			return null;
		}
	}

	private void addFluidStorageBusResult(final Class<? extends IGridHost> storageBusClass, final IGridHost bus,
			final IAEStack<?> target, final HighlightNameData machineNameData, final List<ItemSearchDTO> coords)
	{
		if (bus instanceof IStorageBus)
		{
			this.addStorageBusResult(bus, (IStorageBus) bus, target, machineNameData, coords);
			return;
		}

		try
		{
			final IAEStackType<?> busStackType =
					(IAEStackType<?>) storageBusClass.getMethod("getStackType").invoke(bus);
			if (busStackType != target.getStackType())
				return;

			final IGrid connectedGrid = (IGrid) storageBusClass.getMethod("getConnectedGrid").invoke(bus);
			if (connectedGrid != null)
				return;

			final IMEInventoryHandler handler =
					(IMEInventoryHandler) storageBusClass.getMethod("getInternalHandler").invoke(bus);
			if (handler == null)
				return;

			final IAEStack<?> result = handler.getAvailableItem(target, IterationCounter.fetchNewId());
			if (result == null)
				return;

			final DimensionalCoord location =
					(DimensionalCoord) storageBusClass.getMethod("getLocation").invoke(bus);
			coords.add(new ItemSearchDTO(location, result, machineNameData.name, machineNameData.translate));
		}
		catch (final ReflectiveOperationException | ClassCastException | LinkageError e)
		{
			AELog.debug(e);
		}
	}

	private static final class HighlightNameData
	{
		private final String name;
		private final boolean translate;

		private HighlightNameData(final String name, final boolean translate)
		{
			this.name = name;
			this.translate = translate;
		}
	}

	protected void highlightBlocks(final EntityPlayerMP player, final List<ItemSearchDTO> coords)
	{
		if (Platform.isServer())
		{
			try
			{
				NetworkHandler.instance.sendTo(new PacketHighlightBlockStorage(coords), player);
			}
			catch (final IOException e)
			{
				AELog.debug(e);
			}
		}
	}

	protected void highlightItemFlow(final EntityPlayerMP player, final List<FlowSearchDTO> coords,
			final ItemStack itemStack)
	{
		if (Platform.isServer())
		{
			try
			{
				NetworkHandler.instance.sendTo(new PacketHighlightItemFlow(coords, itemStack), player);
			}
			catch (final IOException e)
			{
				AELog.debug(e);
			}
		}
	}

	protected void updateHeld(final EntityPlayerMP p)
	{
		if (Platform.isServer())
			try
			{
				NetworkHandler.instance.sendTo(new PacketInventoryAction(InventoryAction.UPDATE_HAND, 0, AEItemStack.create(p.inventory.getItemStack())), p);
			}
			catch (final IOException e)
			{
				AELog.debug(e);
			}
	}

	private ItemStack shiftStoreItem(final ItemStack input)
	{
		if (this.getPowerSource() == null || this.getCellInventory() == null)
			return input;
		final IAEItemStack ais = Platform.poweredInsert(this.getPowerSource(), this.getCellInventory(), AEApi.instance().storage().createItemStack(input), this.getActionSource());
		if (ais == null)
			return null;
		return ais.getItemStack();
	}

	private void updateSlot(final Slot clickSlot)
	{
		// ???
		this.detectAndSendChanges();
	}

	private void sendCustomName()
	{
		if (!this.sentCustomName)
		{
			this.sentCustomName = true;
			if (Platform.isServer())
			{
				ICustomNameObject name = null;

				if (this.part instanceof ICustomNameObject)
					name = (ICustomNameObject) this.part;

				if (this.tileEntity instanceof ICustomNameObject)
					name = (ICustomNameObject) this.tileEntity;

				if (this.obj instanceof ICustomNameObject)
					name = (ICustomNameObject) this.obj;

				if (this instanceof ICustomNameObject)
					name = (ICustomNameObject) this;

				if (name != null)
				{
					if (name.hasCustomName())
						this.setCustomName(name.getCustomName());

					if (this.getCustomName() != null)
						try
						{
							NetworkHandler.instance.sendTo(new PacketValueConfig("CustomName", this.getCustomName()), (EntityPlayerMP) this.getInventoryPlayer().player);
						}
						catch (final IOException e)
						{
							AELog.debug(e);
						}
				}
			}
		}
	}

	public void swapSlotContents(final int slotA, final int slotB)
	{
		final Slot a = this.getSlot(slotA);
		final Slot b = this.getSlot(slotB);

		// NPE protection...
		if (a == null || b == null)
			return;

		final ItemStack isA = a.getStack();
		final ItemStack isB = b.getStack();

		// something to do?
		if (isA == null && isB == null)
			return;

		// can take?

		if (isA != null && !a.canTakeStack(this.getInventoryPlayer().player))
			return;

		if (isB != null && !b.canTakeStack(this.getInventoryPlayer().player))
			return;

		// swap valid?

		if (isB != null && !a.isItemValid(isB))
			return;

		if (isA != null && !b.isItemValid(isA))
			return;

		ItemStack testA = isB == null ? null : isB.copy();
		ItemStack testB = isA == null ? null : isA.copy();

		// can put some back?
		if (testA != null && testA.stackSize > a.getSlotStackLimit())
		{
			if (testB != null)
				return;

			final int totalA = testA.stackSize;
			testA.stackSize = a.getSlotStackLimit();
			testB = testA.copy();

			testB.stackSize = totalA - testA.stackSize;
		}

		if (testB != null && testB.stackSize > b.getSlotStackLimit())
		{
			if (testA != null)
				return;

			final int totalB = testB.stackSize;
			testB.stackSize = b.getSlotStackLimit();
			testA = testB.copy();

			testA.stackSize = totalB - testA.stackSize;
		}

		a.putStack(testA);
		b.putStack(testB);
	}

	protected void updateVirtualSlots(final StorageName inventoryName, final IAEStackInventory inventory,
			final IAEStack<?>[] clientStacks)
	{
		final Int2ObjectOpenHashMap<IAEStack<?>> changedSlots = new Int2ObjectOpenHashMap<>();
		for (int slot = 0; slot < inventory.getSizeInventory(); slot++)
		{
			final IAEStack<?> stack = inventory.getAEStackInSlot(slot);
			if (this.needsFullVirtualSlotSync || !Platform.isStacksIdentical(stack, clientStacks[slot]))
			{
				changedSlots.put(slot, stack);
				clientStacks[slot] = stack == null ? null : stack.copy();
			}
		}
		this.needsFullVirtualSlotSync = false;

		if (!changedSlots.isEmpty())
		{
			for (final Object crafter : this.crafters)
				if (crafter instanceof EntityPlayerMP)
					NetworkHandler.instance.sendTo(new PacketVirtualSlot(inventoryName, changedSlots),
							(EntityPlayerMP) crafter);
		}
	}

	public void onUpdate(final String field, final Object oldValue, final Object newValue)
	{

	}

	public void onSlotChange(final Slot s)
	{

	}

	public boolean isValidForSlot(final Slot s, final ItemStack i)
	{
		return true;
	}

	public IMEInventoryHandler<IAEItemStack> getCellInventory()
	{
		return this.cellInv;
	}

	public void setCellInventory(final IMEInventoryHandler<IAEItemStack> cellInv)
	{
		this.cellInv = cellInv;
	}

	public String getCustomName()
	{
		return this.customName;
	}

	public void setCustomName(final String customName)
	{
		this.customName = customName;
	}

	public InventoryPlayer getInventoryPlayer()
	{
		return this.invPlayer;
	}

	public boolean isValidContainer()
	{
		return this.isContainerValid;
	}

	public void setValidContainer(final boolean isContainerValid)
	{
		this.isContainerValid = isContainerValid;
	}

	public ContainerOpenContext getOpenContext()
	{
		return this.openContext;
	}

	public void setOpenContext(final ContainerOpenContext openContext)
	{
		this.openContext = openContext;
	}

	public IEnergySource getPowerSource()
	{
		return this.powerSrc;
	}

	public void setPowerSource(final IEnergySource powerSrc)
	{
		this.powerSrc = powerSrc;
	}

	public void setPrimaryGui(final PrimaryGui primaryGui)
	{
		this.primaryGui = primaryGui;
	}

	public PrimaryGui createPrimaryGui()
	{
		final ContainerOpenContext context = this.getOpenContext();
		final Object target = this.getTarget();
		final ItemStack guiIcon = target instanceof IPrimaryGuiIconProvider
				? ((IPrimaryGuiIconProvider) target).getPrimaryGuiIcon()
				: AEApi.instance().definitions().parts().terminal().maybeStack(1).orNull();
		final PrimaryGui result = new PrimaryGui(
				GuiBridge.getGuiByContainerClass(this.getClass()),
				guiIcon,
				context.getTile(),
				context.getSide());

		result.setSlotIndex(this.targetSlotIndex);
		return result;
	}

	public PrimaryGui getPrimaryGui()
	{
		return this.primaryGui;
	}

	public int getTargetSlotIndex()
	{
		return this.targetSlotIndex;
	}

	public int getSwitchAbleGuiNext()
	{
		return this.switchAbleGuiItemNext;
	}

	public void setSwitchAbleGuiNext(final int nextGui)
	{
		this.switchAbleGuiItemNext = nextGui;
	}
}
