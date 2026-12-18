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

package appeng.me;

import appeng.api.AEApi;
import appeng.api.networking.*;
import appeng.api.networking.events.MENetworkEvent;
import appeng.api.networking.events.MENetworkPostCacheConstruction;
import appeng.api.util.IReadOnlyCollection;
import appeng.core.AEConfig;
import appeng.core.worlddata.WorldData;
import appeng.hooks.TickHandler;
import appeng.parts.misc.PartStorageBus;
import appeng.util.ReadOnlyCollection;
import com.gamerforea.ae.util.LongRingBuffer;

import java.util.*;
import java.util.Map.Entry;
import java.util.function.Function;

public class Grid implements IGrid
{
	private final UUID id;
	private final NetworkEventBus eventBus = new NetworkEventBus();
	private final Map<Class<? extends IGridHost>, MachineSet> machines = new HashMap<>();
	private final Map<Class<? extends IGridCache>, GridCacheWrapper> caches = new HashMap<>();
	private GridNode pivot;
	private int priority; // how import is this network?
	private GridStorage myStorage;

	// TODO gamerforEA code start
	private static final int UPDATE_TIME_LIST_SIZE = 20;
	private final LongRingBuffer updateTimeList = new LongRingBuffer(UPDATE_TIME_LIST_SIZE);

	public long getAverageUpdateTime()
	{
		return this.updateTimeList.getAverage();
	}

	public void pushUpdateTime(long updateTime)
	{
		this.updateTimeList.push(updateTime);
	}
	// TODO gamerforEA code end

	public Grid(final GridNode center)
	{
		this.pivot = center;
		this.id = UUID.randomUUID();

		final Map<Class<? extends IGridCache>, IGridCache> myCaches = AEApi.instance().registries().gridCache().createCacheInstance(this);
		for (final Entry<Class<? extends IGridCache>, IGridCache> c : myCaches.entrySet())
		{
			final Class<? extends IGridCache> key = c.getKey();
			final IGridCache value = c.getValue();
			final Class<? extends IGridCache> valueClass = value.getClass();

			this.eventBus.readClass(key, valueClass);
			this.caches.put(key, new GridCacheWrapper(value));
		}

		this.postEvent(new MENetworkPostCacheConstruction());

		TickHandler.INSTANCE.addNetwork(this);
		center.setGrid(this);
	}

	int getPriority()
	{
		return this.priority;
	}

	IGridStorage getMyStorage()
	{
		return this.myStorage;
	}

	Map<Class<? extends IGridCache>, GridCacheWrapper> getCaches()
	{
		return this.caches;
	}

	public Iterable<Class<? extends IGridHost>> getMachineClasses()
	{
		return this.machines.keySet();
	}

	int size()
	{
		int out = 0;
		for (final Collection<?> x : this.machines.values())
		{
			out += x.size();
		}
		return out;
	}

	void remove(final GridNode gridNode)
	{
		for (final IGridCache c : this.caches.values())
		{
			final IGridHost machine = gridNode.getMachine();
			c.removeNode(gridNode, machine);
		}

		final Class<? extends IGridHost> machineClass = gridNode.getMachineClass();
		final Set<IGridNode> nodes = this.machines.get(machineClass);
		if (nodes != null)
			nodes.remove(gridNode);

		gridNode.setGridStorage(null);

		if (this.pivot == gridNode)
		{
			final Iterator<IGridNode> n = this.getNodes().iterator();
			if (n.hasNext())
				this.pivot = (GridNode) n.next();
			else
			{
				this.pivot = null;
				TickHandler.INSTANCE.removeNetwork(this);
				this.myStorage.remove();
			}
		}
	}

	void add(final GridNode gridNode)
	{
		final Class<? extends IGridHost> mClass = gridNode.getMachineClass();

		MachineSet nodes = this.machines.get(mClass);
		if (nodes == null)
		{
			nodes = new MachineSet(mClass);
			this.machines.put(mClass, nodes);
			this.eventBus.readClass(mClass, mClass);
		}

		// handle loading grid storages.
		if (gridNode.getGridStorage() != null)
		{
			final GridStorage gs = gridNode.getGridStorage();
			final IGrid grid = gs.getGrid();

			if (grid == null)
			{
				this.myStorage = gs;
				this.myStorage.setGrid(this);

				for (final IGridCache gc : this.caches.values())
				{
					gc.onJoin(this.myStorage);
				}
			}
			else if (grid != this)
			{
				if (this.myStorage == null)
				{
					this.myStorage = WorldData.instance().storageData().getNewGridStorage();
					this.myStorage.setGrid(this);
				}

				final IGridStorage tmp = new GridStorage();
				if (!gs.hasDivided(this.myStorage))
				{
					gs.addDivided(this.myStorage);

					for (final IGridCache gc : ((Grid) grid).caches.values())
					{
						gc.onSplit(tmp);
					}

					for (final IGridCache gc : this.caches.values())
					{
						gc.onJoin(tmp);
					}
				}
			}
		}
		else if (this.myStorage == null)
		{
			this.myStorage = WorldData.instance().storageData().getNewGridStorage();
			this.myStorage.setGrid(this);
		}

		// update grid node...
		gridNode.setGridStorage(this.myStorage);

		// track node.
		nodes.add(gridNode);

		for (final IGridCache cache : this.caches.values())
		{
			final IGridHost machine = gridNode.getMachine();
			cache.addNode(gridNode, machine);
		}

		gridNode.getGridProxy().gridChanged();
		// postEventTo( gridNode, networkChanged );
	}

	@Override
	@SuppressWarnings("unchecked")
	public <C extends IGridCache> C getCache(final Class<? extends IGridCache> iface)
	{
		return (C) this.caches.get(iface).getCache();
	}

	@Override
	public MENetworkEvent postEvent(final MENetworkEvent ev)
	{
		return this.eventBus.postEvent(this, ev);
	}

	@Override
	public MENetworkEvent postEventTo(final IGridNode node, final MENetworkEvent ev)
	{
		return this.eventBus.postEventTo(this, (GridNode) node, ev);
	}

	@Override
	public IReadOnlyCollection<Class<? extends IGridHost>> getMachinesClasses()
	{
		final Set<Class<? extends IGridHost>> machineKeys = this.machines.keySet();

		return new ReadOnlyCollection<>(machineKeys);
	}

	// TODO gamerforEA code start
	public final Collection<IGridNode> getMachinesFast(Class<? extends IGridHost> c)
	{
		MachineSet s = this.machines.get(c);
		return s == null || s.isEmpty() ? Collections.emptyList() : s;
	}
	// TODO gamerforEA code end

	@Override
	public IMachineSet getMachines(final Class<? extends IGridHost> c)
	{
		final MachineSet s = this.machines.get(c);
		if (s == null)
			return new MachineSet(c);
		return s;
	}

	@Override
	public IReadOnlyCollection<IGridNode> getNodes()
	{
		return new GridNodeCollection(this.machines);
	}

	@Override
	public boolean isEmpty()
	{
		return this.pivot == null;
	}

	@Override
	public UUID getId()
	{
		return this.id;
	}

	@Override
	public NetworkList getGridConnections(final Class<? extends IGridHost> accessType)
	{
		if (accessType == null)
			return null;

		final NetworkList result = new NetworkList();
		result.add(this);
		for (final Entry<IGridHost, IGrid> entry : this.getSubnetGridMap(accessType).entrySet())
		{
			if (accessType.isInstance(entry.getKey()) && !result.contains(entry.getValue()))
				result.add((Grid) entry.getValue());
		}
		return result;
	}

	@Override
	public NetworkList getAllRecursiveGridConnections(final Class<? extends IGridHost> accessType)
	{
		if (accessType == null)
			return null;

		// The direct subnet grids are always included. maxRecursiveDepth controls how many additional
		// subnet levels are expanded, and breadth-first traversal ensures the shortest path wins.
		final Set<Grid> connectedGrids = collectRecursiveConnections(
				this,
				AEConfig.instance.maxRecursiveDepth,
				grid -> grid.getGridConnections(accessType));
		final NetworkList result = new NetworkList();
		result.addAll(connectedGrids);
		return result;
	}

	static <T> Set<T> collectRecursiveConnections(final T root, final int maxRecursiveDepth,
			final Function<T, ? extends Iterable<T>> connections)
	{
		final Set<T> result = new LinkedHashSet<>();
		final Map<T, Integer> depths = new HashMap<>();
		final Queue<T> pending = new ArrayDeque<>();

		result.add(root);
		depths.put(root, 0);
		pending.add(root);

		while (!pending.isEmpty())
		{
			final T current = pending.remove();
			final int depth = depths.get(current);
			final Iterable<T> adjacent = connections.apply(current);
			if (adjacent == null)
				continue;

			for (final T connected : adjacent)
			{
				if (connected == null)
					continue;

				result.add(connected);
				if (depth < maxRecursiveDepth && !depths.containsKey(connected))
				{
					depths.put(connected, depth + 1);
					pending.add(connected);
				}
			}
		}

		return result;
	}

	private HashMap<IGridHost, IGrid> getSubnetGridMap(final Class<? extends IGridHost> accessType)
	{
		final HashMap<IGridHost, IGrid> gridConnections = new HashMap<>();
		for (final IGridNode bus : this.getMachines(accessType))
		{
			final IGridHost machine = bus.getMachine();
			if (machine instanceof PartStorageBus)
			{
				final PartStorageBus storageBus = (PartStorageBus) machine;
				final IGrid connectedGrid = storageBus.getConnectedGrid();
				if (connectedGrid != null)
					gridConnections.put(storageBus, connectedGrid);
			}
		}
		return gridConnections;
	}

	@Override
	public IGridNode getPivot()
	{
		return this.pivot;
	}

	void setPivot(final GridNode pivot)
	{
		this.pivot = pivot;
	}

	public void update()
	{
		// are there any nodes left?
		for (final IGridCache gc : this.caches.values())
		{
			if (this.pivot != null)
				gc.onUpdateTick();
		}
	}

	void saveState()
	{
		for (final IGridCache c : this.caches.values())
		{
			c.populateGridStorage(this.myStorage);
		}
	}

	public void setImportantFlag(final int i, final boolean publicHasPower)
	{
		final int flag = 1 << i;
		this.priority = this.priority & ~flag | (publicHasPower ? flag : 0);
	}

	@Override
	public boolean equals(final Object object)
	{
		if (this == object)
			return true;
		if (!(object instanceof Grid))
			return false;
		return this.id.equals(((Grid) object).id);
	}

	@Override
	public int hashCode()
	{
		return this.id.hashCode();
	}
}
