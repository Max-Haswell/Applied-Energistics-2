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

package appeng.me.cache;

import static appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE;
import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridStorage;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStackWatcher;
import appeng.api.networking.storage.IStackWatcherHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.*;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.me.helpers.GenericInterestManager;
import appeng.me.storage.ItemWatcher;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.util.IterationCounter;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.SetMultimap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

public class GridStorageCache implements IStorageGrid
{

	private final IGrid myGrid;
	private final HashSet<ICellProvider> activeCellProviders = new HashSet<>();
	private final HashSet<ICellProvider> inactiveCellProviders = new HashSet<>();
	private final SetMultimap<IAEStack, ItemWatcher> interests = HashMultimap.create();
	private final GenericInterestManager<ItemWatcher> interestManager = new GenericInterestManager<>(this.interests);
	private final Map<IAEStackType<?>, NetworkMonitor<?>> monitors = new IdentityHashMap<>();
	private final Map<IAEStackType<?>, NetworkInventoryHandler<?>> inventoryHandlers = new IdentityHashMap<>();
	private final HashMap<IGridNode, IStackWatcher> watchers = new HashMap<>();

	public GridStorageCache(final IGrid g)
	{
		this.myGrid = g;
		for (final IAEStackType<?> type : AEStackTypeRegistry.getAllTypes())
			this.monitors.put(type, new NetworkMonitor<>(this, type));
	}

	@Override
	public void onUpdateTick()
	{
		for (final NetworkMonitor<?> monitor : this.monitors.values())
			monitor.onTick();
	}

	@Override
	public void removeNode(final IGridNode node, final IGridHost machine)
	{
		if (machine instanceof ICellContainer)
		{
			final ICellContainer cc = (ICellContainer) machine;

			this.getGrid().postEvent(new MENetworkCellArrayUpdate());
			final CellChangeTracker tracker = new CellChangeTracker();
			this.removeCellProvider(cc, tracker);
			this.activeCellProviders.remove(cc);
			this.inactiveCellProviders.remove(cc);
			tracker.applyChanges();
		}

		if (machine instanceof IStackWatcherHost)
		{
			/* TODO gamerforEA code replace, old code:
			final IStackWatcher myWatcher = this.watchers.get(machine);
			if (myWatcher != null)
			{
				myWatcher.clear();
				this.watchers.remove(machine);
			} */
			final IStackWatcher myWatcher = this.watchers.remove(node);
			if (myWatcher != null)
				myWatcher.clear();
			// TODO gamerforEA code end
		}
	}

	@Override
	public void addNode(final IGridNode node, final IGridHost machine)
	{
		if (machine instanceof ICellContainer)
		{
			final ICellContainer cc = (ICellContainer) machine;
			this.inactiveCellProviders.add(cc);

			this.getGrid().postEvent(new MENetworkCellArrayUpdate());
			if (node.isActive())
				this.addCellProvider(cc, new CellChangeTracker()).applyChanges();
		}

		if (machine instanceof IStackWatcherHost)
		{
			final IStackWatcherHost swh = (IStackWatcherHost) machine;
			final ItemWatcher iw = new ItemWatcher(this, swh);
			this.watchers.put(node, iw);
			swh.updateWatcher(iw);
		}
	}

	@Override
	public void onSplit(final IGridStorage storageB)
	{

	}

	@Override
	public void onJoin(final IGridStorage storageB)
	{

	}

	@Override
	public void populateGridStorage(final IGridStorage storage)
	{

	}

	private CellChangeTracker addCellProvider(final ICellProvider cc, final CellChangeTracker tracker)
	{
		if (this.inactiveCellProviders.contains(cc))
		{
			this.inactiveCellProviders.remove(cc);
			this.activeCellProviders.add(cc);

			BaseActionSource actionSrc = new BaseActionSource();
			if (cc instanceof IActionHost)
				actionSrc = new MachineSource((IActionHost) cc);

			for (final IAEStackType<?> type : AEStackTypeRegistry.getAllTypes())
			{
				final NetworkInventoryHandler<?> network = this.inventoryHandlers.get(type);
				for (final IMEInventoryHandler<?> handler : cc.getCellArray(type))
				{
					if (network != null && this.inventoryHandlers.get(type) == network)
						((NetworkInventoryHandler) network).addNewStorage(handler);
					tracker.postChanges(type, 1, handler, actionSrc);
				}
			}
		}

		return tracker;
	}

	private CellChangeTracker removeCellProvider(final ICellProvider cc, final CellChangeTracker tracker)
	{
		if (this.activeCellProviders.contains(cc))
		{
			this.inactiveCellProviders.add(cc);
			this.activeCellProviders.remove(cc);

			BaseActionSource actionSrc = new BaseActionSource();
			if (cc instanceof IActionHost)
				actionSrc = new MachineSource((IActionHost) cc);

			for (final IAEStackType<?> type : AEStackTypeRegistry.getAllTypes())
			{
				for (final IMEInventoryHandler<?> handler : cc.getCellArray(type))
				{
					final NetworkInventoryHandler<?> network = this.inventoryHandlers.get(type);
					if (network != null)
						((NetworkInventoryHandler) network).removeNewStorage(handler);
					tracker.postChanges(type, -1, handler, actionSrc);
				}
			}
		}

		return tracker;
	}

	@MENetworkEventSubscribe
	public void cellUpdate(final MENetworkCellArrayUpdate ev)
	{
		this.setMonitorsLocked(true);
		try
		{
			this.inventoryHandlers.clear();

			final LinkedList<ICellProvider> ll = new LinkedList();
			ll.addAll(this.inactiveCellProviders);
			ll.addAll(this.activeCellProviders);

			final CellChangeTracker tracker = new CellChangeTracker();

			for (final ICellProvider cc : ll)
			{
				boolean active = true;

				if (cc instanceof IActionHost)
				{
					final IGridNode node = ((IActionHost) cc).getActionableNode();
					active = node != null && node.isActive();
				}

				if (active)
					this.addCellProvider(cc, tracker);
				else
					this.removeCellProvider(cc, tracker);
			}

			for (final NetworkMonitor<?> monitor : this.monitors.values())
				monitor.forceUpdate();

			tracker.applyChanges();
		}
		finally
		{
			this.setMonitorsLocked(false);
		}
	}

	private void setMonitorsLocked(final boolean locked)
	{
		for (final NetworkMonitor<?> monitor : this.monitors.values())
			monitor.setLocked(locked);
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private void postChangesToNetwork(final IAEStackType<?> type, final int upOrDown,
			final IItemList availableItems, final BaseActionSource src)
	{
		final NetworkMonitor monitor = this.monitors.get(type);
		if (monitor != null)
			monitor.postChange(upOrDown > 0, availableItems, src);
	}

	private void buildNetworkStorage(final IAEStackType<?> type)
	{
		final SecurityCache security = this.getGrid().getCache(ISecurityGrid.class);
		final NetworkInventoryHandler<?> network = new NetworkInventoryHandler<>(type, security);

		for (final ICellProvider provider : this.activeCellProviders)
		{
			for (final IMEInventoryHandler<?> handler : provider.getCellArray(type))
				((NetworkInventoryHandler) network).addNewStorage(handler);
		}

		this.inventoryHandlers.put(type, network);
	}

	IMEInventoryHandler<?> getInventoryHandler(final IAEStackType<?> type)
	{
		NetworkInventoryHandler<?> network = this.inventoryHandlers.get(type);
		if (network == null)
		{
			this.buildNetworkStorage(type);
			network = this.inventoryHandlers.get(type);
		}
		return network;
	}

	@Override
	public void postAlterationOfStoredItems(final StorageChannel chan, final Iterable<? extends IAEStack<?>> input,
			final BaseActionSource src)
	{
		if (chan == StorageChannel.ITEMS)
			this.postAlterationOfStoredItems(ITEM_STACK_TYPE, input, src);
		else if (chan == StorageChannel.FLUIDS)
			this.postAlterationOfStoredItems(FLUID_STACK_TYPE, input, src);
	}

	@Override
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public void postAlterationOfStoredItems(final IAEStackType<?> type,
			final Iterable<? extends IAEStack<?>> input, final BaseActionSource src)
	{
		final NetworkMonitor monitor = this.monitors.get(type);
		if (monitor != null)
			monitor.postChange(true, input, src);
	}

	@Override
	public void registerCellProvider(final ICellProvider provider)
	{
		if (this.activeCellProviders.contains(provider))
			return;

		this.inactiveCellProviders.add(provider);
		if (provider instanceof IActionHost)
		{
			final IGridNode node = ((IActionHost) provider).getActionableNode();
			if (node == null || !node.isActive())
				return;
		}

		this.addCellProvider(provider, new CellChangeTracker()).applyChanges();
	}

	@Override
	public void unregisterCellProvider(final ICellProvider provider)
	{
		final CellChangeTracker tracker = new CellChangeTracker();
		this.removeCellProvider(provider, tracker);
		this.activeCellProviders.remove(provider);
		this.inactiveCellProviders.remove(provider);
		tracker.applyChanges();
	}

	@Override
	@SuppressWarnings("unchecked")
	public IMEMonitor<IAEItemStack> getItemInventory()
	{
		return (IMEMonitor<IAEItemStack>) this.monitors.get(ITEM_STACK_TYPE);
	}

	@Override
	@SuppressWarnings("unchecked")
	public IMEMonitor<IAEFluidStack> getFluidInventory()
	{
		return (IMEMonitor<IAEFluidStack>) this.monitors.get(FLUID_STACK_TYPE);
	}

	@Override
	public IMEMonitor<?> getMEMonitor(final IAEStackType<?> type)
	{
		return this.monitors.get(type);
	}

	public GenericInterestManager<ItemWatcher> getInterestManager()
	{
		return this.interestManager;
	}

	IGrid getGrid()
	{
		return this.myGrid;
	}

	private class CellChangeTrackerRecord
	{

		final IAEStackType<?> type;
		final int up_or_down;
		final IItemList list;
		final BaseActionSource src;

		@SuppressWarnings({ "rawtypes", "unchecked" })
		public CellChangeTrackerRecord(final IAEStackType<?> type, final int i,
				final IMEInventoryHandler<? extends IAEStack> handler, final BaseActionSource actionSrc)
		{
			this.type = type;
			this.up_or_down = i;
			this.src = actionSrc;
			this.list = handler.getAvailableItems((IItemList) type.createList(), IterationCounter.fetchNewId());
		}

		public void applyChanges()
		{
			GridStorageCache.this.postChangesToNetwork(this.type, this.up_or_down, this.list, this.src);
		}
	}

	private class CellChangeTracker
	{

		final List<CellChangeTrackerRecord> data = new LinkedList<>();

		public void postChanges(final IAEStackType<?> type, final int i,
				final IMEInventoryHandler<? extends IAEStack> handler, final BaseActionSource actionSrc)
		{
			this.data.add(new CellChangeTrackerRecord(type, i, handler, actionSrc));
		}

		public void applyChanges()
		{
			for (final CellChangeTrackerRecord rec : this.data)
			{
				rec.applyChanges();
			}
		}
	}
}
