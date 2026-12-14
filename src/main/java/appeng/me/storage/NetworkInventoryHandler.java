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

package appeng.me.storage;

import static appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE;
import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.me.cache.SecurityCache;
import appeng.util.ItemSorters;

import java.util.*;

public class NetworkInventoryHandler<T extends IAEStack<T>> implements IMEInventoryHandler<T>
{

	private static final ThreadLocal<LinkedList> DEPTH_MOD = new ThreadLocal<>();
	private static final ThreadLocal<LinkedList> DEPTH_SIM = new ThreadLocal<>();
	private static final Comparator<Integer> PRIORITY_SORTER = (o1, o2) -> ItemSorters.compareInt(o2, o1);
	private static final ThreadLocal<Integer> CURRENT_PASS = ThreadLocal.withInitial(() -> 0);
	private final IAEStackType<T> myStackType;
	private final SecurityCache security;
	// final TreeMultimap<Integer, IMEInventoryHandler<T>> priorityInventory;
	private final NavigableMap<Integer, List<IMEInventoryHandler<T>>> priorityInventory;
	private final ThreadLocal<Integer> myPass = ThreadLocal.withInitial(() -> 0);

	public NetworkInventoryHandler(final IAEStackType<T> stackType, final SecurityCache security)
	{
		this.myStackType = stackType;
		this.security = security;
		this.priorityInventory = new TreeMap<>(PRIORITY_SORTER); // TreeMultimap.create(
		// prioritySorter,
		// hashSorter );
	}

	public void addNewStorage(final IMEInventoryHandler<T> h)
	{
		final int priority = h.getPriority();
		final List<IMEInventoryHandler<T>> list = this.priorityInventory.computeIfAbsent(priority, k -> new ArrayList<>());
		if (!list.contains(h))
			list.add(h);
	}

	// TODO gamerforEA code start
	public void removeNewStorage(final IMEInventoryHandler<T> h)
	{
		final Iterator<Map.Entry<Integer, List<IMEInventoryHandler<T>>>> entries = this.priorityInventory.entrySet().iterator();
		while (entries.hasNext())
		{
			final List<IMEInventoryHandler<T>> list = entries.next().getValue();
			list.remove(h);
			if (list.isEmpty())
				entries.remove();
		}
	}
	// TODO gamerforEA code end

	@Override
	public T injectItems(T input, final Actionable type, final BaseActionSource src)
	{
		if (this.diveList(this, type))
			return input;

		try
		{
			if (this.testPermission(src, SecurityPermissions.INJECT))
				return input;

			for (final List<IMEInventoryHandler<T>> invList : this.priorityInventory.values())
			{
				Iterator<IMEInventoryHandler<T>> ii = invList.iterator();
				while (ii.hasNext() && input != null)
				{
					final IMEInventoryHandler<T> inv = ii.next();

					if (inv.validForPass(1) && inv.canAccept(input)
							&& (inv.isPrioritized(input) || inv.extractItems(input, Actionable.SIMULATE, src) != null))
						input = inv.injectItems(input, type, src);
				}

				// We need to ignore prioritized inventories in the second pass. If they were not able to store everything
				// during the first pass, they will do so in the second, but as this is stateless we will just report twice
				// the amount of storable items.
				// ignores craftingcache on the second pass.
				ii = invList.iterator();
				while (ii.hasNext() && input != null)
				{
					final IMEInventoryHandler<T> inv = ii.next();

					if (inv.validForPass(2) && inv.canAccept(input) && !inv.isPrioritized(input))
						input = inv.injectItems(input, type, src);
				}
			}

			return input;
		}
		finally
		{
			this.surface(this, type);
		}
	}

	private boolean diveList(final NetworkInventoryHandler<T> networkInventoryHandler, final Actionable type)
	{
		final LinkedList cDepth = this.getDepth(type);
		if (cDepth.contains(networkInventoryHandler))
			return true;

		cDepth.push(this);
		return false;
	}

	private boolean testPermission(final BaseActionSource src, final SecurityPermissions permission)
	{
		if (src.isPlayer())
			return !this.security.hasPermission(((PlayerSource) src).player, permission);

		if (src.isMachine() && this.security.isAvailable())
		{
			final IGridNode node = ((MachineSource) src).via.getActionableNode();
			if (node == null)
				return true;

			final IGrid grid = node.getGrid();
			if (grid == null)
				return true;
			if (grid != this.security.getGrid())
			{
				final ISecurityGrid sourceSecurity = grid.getCache(ISecurityGrid.class);
				final int playerID = sourceSecurity.getOwner();
				return !this.security.hasPermission(playerID, permission);
			}
		}

		return false;
	}

	private void surface(final NetworkInventoryHandler<T> networkInventoryHandler, final Actionable type)
	{
		final ThreadLocal<LinkedList> depthLocal = this.getDepthLocal(type);
		final LinkedList depth = depthLocal.get();
		if (depth == null || depth.isEmpty() || depth.peek() != this)
			throw new IllegalStateException("Invalid Access to Networked Storage API detected.");
		depth.pop();
		if (type == Actionable.SIMULATE && !depth.contains(this))
			this.myPass.remove();
		if (depth.isEmpty())
		{
			depthLocal.remove();
			if (type == Actionable.SIMULATE)
				CURRENT_PASS.remove();
		}
	}

	private LinkedList getDepth(final Actionable type)
	{
		final ThreadLocal<LinkedList> depthLocal = this.getDepthLocal(type);
		LinkedList depth = depthLocal.get();
		if (depth == null)
			depthLocal.set(depth = new LinkedList());
		return depth;
	}

	private ThreadLocal<LinkedList> getDepthLocal(final Actionable type)
	{
		return type == Actionable.MODULATE ? DEPTH_MOD : DEPTH_SIM;
	}

	@Override
	public T extractItems(T request, final Actionable mode, final BaseActionSource src)
	{
		if (this.diveList(this, mode))
			return null;

		try
		{
			if (this.testPermission(src, SecurityPermissions.EXTRACT))
				return null;

			final Iterator<List<IMEInventoryHandler<T>>> i = this.priorityInventory.descendingMap().values().iterator();

			final T output = request.copy();
			request = request.copy();
			output.setStackSize(0);
			final long req = request.getStackSize();

			while (i.hasNext())
			{
				final List<IMEInventoryHandler<T>> invList = i.next();

				final Iterator<IMEInventoryHandler<T>> ii = invList.iterator();
				while (ii.hasNext() && output.getStackSize() < req)
				{
					final IMEInventoryHandler<T> inv = ii.next();

					request.setStackSize(req - output.getStackSize());
					output.add(inv.extractItems(request, mode, src));
				}
			}

			return output.getStackSize() <= 0 ? null : output;
		}
		finally
		{
			this.surface(this, mode);
		}
	}

	@Override
	public IItemList<T> getAvailableItems(IItemList out)
	{
		if (this.diveIteration(this, Actionable.SIMULATE))
			return out;

		try
		{
			for (final List<IMEInventoryHandler<T>> inventoryList : this.priorityInventory.values())
				for (final IMEInventoryHandler<T> inventory : inventoryList)
					out = inventory.getAvailableItems(out);

			return out;
		}
		finally
		{
			this.surface(this, Actionable.SIMULATE);
		}
	}

	private boolean diveIteration(final NetworkInventoryHandler<T> networkInventoryHandler, final Actionable type)
	{
		final LinkedList cDepth = this.getDepth(type);
		int currentPass = CURRENT_PASS.get();
		if (cDepth.isEmpty())
		{
			currentPass++;
			CURRENT_PASS.set(currentPass);
			this.myPass.set(currentPass);
		}
		else if (currentPass == this.myPass.get())
			return true;
		else
			this.myPass.set(currentPass);

		cDepth.push(this);
		return false;
	}

	@Override
	public StorageChannel getChannel()
	{
		if (this.myStackType == ITEM_STACK_TYPE)
			return StorageChannel.ITEMS;
		if (this.myStackType == FLUID_STACK_TYPE)
			return StorageChannel.FLUIDS;
		return null;
	}

	@Override
	public IAEStackType<T> getStackType()
	{
		return this.myStackType;
	}

	@Override
	public AccessRestriction getAccess()
	{
		return AccessRestriction.READ_WRITE;
	}

	@Override
	public boolean isPrioritized(final T input)
	{
		return false;
	}

	@Override
	public boolean canAccept(final T input)
	{
		return true;
	}

	@Override
	public int getPriority()
	{
		return 0;
	}

	@Override
	public int getSlot()
	{
		return 0;
	}

	@Override
	public boolean validForPass(final int i)
	{
		return true;
	}
}
