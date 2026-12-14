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

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.networking.events.MENetworkStorageEvent;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.ReshuffleActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.me.storage.ItemWatcher;
import appeng.util.IterationCounter;
import com.gamerforea.ae.EventConfig;
import com.google.common.collect.ImmutableList;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

public class NetworkMonitor<T extends IAEStack<T>> implements IMEMonitor<T>
{
	private static final ThreadLocal<Deque<NetworkMonitor<?>>> GLOBAL_DEPTH = ThreadLocal.withInitial(ArrayDeque::new);

	@Nonnull
	private final GridStorageCache myGridCache;
	@Nonnull
	private final IAEStackType<T> myStackType;
	@Nonnull
	private final IItemList<T> cachedList;
	@Nonnull
	// TODO gamerforEA code replace, old code:
	// private final Map<IMEMonitorHandlerReceiver<T>, Object> listeners = new HashMap<>();
	private final boolean concurrencyListeners = EventConfig.fixNetworkListenersConcurrency;
	private final Map<IMEMonitorHandlerReceiver, Object> listeners = this.concurrencyListeners ? new ConcurrentHashMap<>() : new HashMap<>();

	private static final Object DUMMY_VERIFICATION_TOKEN = new Object();
	// TODO gamerforEA code end

	private boolean sendEvent = false;
	private boolean hasChanged = false;
	private volatile boolean locked;
	private final ThreadLocal<Integer> localDepthSemaphore = new ThreadLocal<>();

	@SuppressWarnings("unchecked")
	public NetworkMonitor(final GridStorageCache cache, final IAEStackType<?> stackType)
	{
		this.myGridCache = cache;
		this.myStackType = (IAEStackType<T>) stackType;
		this.cachedList = this.myStackType.createList();
	}

	public void setLocked(final boolean locked)
	{
		this.locked = locked;
	}

	private int getLocalDepth()
	{
		final Integer depth = this.localDepthSemaphore.get();
		return depth == null ? 0 : depth;
	}

	private void incrementLocalDepth()
	{
		this.localDepthSemaphore.set(this.getLocalDepth() + 1);
	}

	private int decrementLocalDepth()
	{
		final int depth = this.getLocalDepth();
		if (depth <= 0)
			throw new IllegalStateException("Unbalanced NetworkMonitor depth");

		if (depth == 1)
			this.localDepthSemaphore.remove();
		else
			this.localDepthSemaphore.set(depth - 1);

		return depth - 1;
	}

	@Override
	public void addListener(final IMEMonitorHandlerReceiver listener, Object verificationToken)
	{
		// TODO gamerforEA code start
		Objects.requireNonNull(listener, "listener must not be null");

		if (this.concurrencyListeners && verificationToken == null)
			verificationToken = DUMMY_VERIFICATION_TOKEN;
		// TODO gamerforEA code end

		this.listeners.put(listener, verificationToken);
	}

	@Override
	public boolean canAccept(final T input)
	{
		return this.getHandler().canAccept(input);
	}

	@Override
	public T extractItems(final T request, final Actionable mode, final BaseActionSource src)
	{
		if (this.locked && !(src instanceof ReshuffleActionSource))
			return null;

		if (mode == Actionable.SIMULATE)
			return this.getHandler().extractItems(request, mode, src);

		this.incrementLocalDepth();
		final T leftover;
		try
		{
			leftover = this.getHandler().extractItems(request, mode, src);
		}
		finally
		{
			this.decrementLocalDepth();
		}

		if (this.getLocalDepth() == 0)
			this.monitorDifference(request.copy(), leftover, true, src);

		return leftover;
	}

	@Override
	public AccessRestriction getAccess()
	{
		return this.getHandler().getAccess();
	}

	@Override
	public IItemList<T> getAvailableItems(final IItemList<T> out, final int iteration)
	{
		return this.getHandler().getAvailableItems(out, iteration);
	}

	@Override
	public StorageChannel getChannel()
	{
		return this.getHandler().getChannel();
	}

	@Override
	public int getPriority()
	{
		return this.getHandler().getPriority();
	}

	@Override
	public int getSlot()
	{
		return this.getHandler().getSlot();
	}

	@Nonnull
	@Override
	public IItemList<T> getStorageList()
	{
		if (this.hasChanged)
		{
			this.hasChanged = false;
			this.cachedList.resetStatus();
			return this.getAvailableItems(this.cachedList, IterationCounter.fetchNewId());
		}

		return this.cachedList;
	}

	@Override
	public T injectItems(final T input, final Actionable mode, final BaseActionSource src)
	{
		if (this.locked && !(src instanceof ReshuffleActionSource))
			return input;

		if (mode == Actionable.SIMULATE)
			return this.getHandler().injectItems(input, mode, src);

		this.incrementLocalDepth();
		final T leftover;
		try
		{
			leftover = this.getHandler().injectItems(input, mode, src);
		}
		finally
		{
			this.decrementLocalDepth();
		}

		if (this.getLocalDepth() == 0)
			this.monitorDifference(input.copy(), leftover, false, src);

		return leftover;
	}

	@Override
	public boolean isPrioritized(final T input)
	{
		return this.getHandler().isPrioritized(input);
	}

	@Override
	public void removeListener(final IMEMonitorHandlerReceiver l)
	{
		this.listeners.remove(l);
	}

	@Override
	public boolean validForPass(final int i)
	{
		return this.getHandler().validForPass(i);
	}

	@Nullable
	@SuppressWarnings("unchecked")
	private IMEInventoryHandler<T> getHandler()
	{
		return (IMEInventoryHandler<T>) this.myGridCache.getInventoryHandler(this.myStackType);
	}

	@Override
	public IAEStackType<T> getStackType()
	{
		return this.myStackType;
	}

	private Iterator<Entry<IMEMonitorHandlerReceiver, Object>> getListeners()
	{
		return this.listeners.entrySet().iterator();
	}

	private T monitorDifference(final IAEStack original, final T leftOvers, final boolean extraction, final BaseActionSource src)
	{
		final T diff = (T) original.copy();

		if (extraction)
			diff.setStackSize(leftOvers == null ? 0 : -leftOvers.getStackSize());
		else if (leftOvers != null)
			diff.decStackSize(leftOvers.getStackSize());

		if (diff.getStackSize() != 0)
			this.postChangesToListeners(ImmutableList.of(diff), src);

		return leftOvers;
	}

	private void notifyListenersOfChange(final Iterable<T> diff, final BaseActionSource src)
	{
		this.hasChanged = true;
		final Iterator<Entry<IMEMonitorHandlerReceiver, Object>> i = this.getListeners();

		while (i.hasNext())
		{
			final Entry<IMEMonitorHandlerReceiver, Object> o = i.next();
			final IMEMonitorHandlerReceiver receiver = o.getKey();
			Object verificationToken = o.getValue();

			// TODO gamerforEA code start
			if (verificationToken == DUMMY_VERIFICATION_TOKEN)
				verificationToken = null;
			// TODO gamerforEA code end

			if (receiver.isValid(verificationToken))
				receiver.postChange(this, diff, src);
			else
				i.remove();
		}
	}

	private void postChangesToListeners(final Iterable<T> changes, final BaseActionSource src)
	{
		this.postChange(true, changes, src);
	}

	protected void postChange(final boolean add, final Iterable<T> changes, final BaseActionSource src)
	{
		if (this.getLocalDepth() > 0)
			return;

		final Deque<NetworkMonitor<?>> globalDepth = GLOBAL_DEPTH.get();
		if (globalDepth.contains(this))
			return;

		globalDepth.push(this);
		this.incrementLocalDepth();
		try
		{
			this.sendEvent = true;
			this.notifyListenersOfChange(changes, src);

			for (final T changedItem : changes)
			{
				T difference = changedItem;
				if (!add && changedItem != null)
				{
					difference = changedItem.copy();
					difference.setStackSize(-changedItem.getStackSize());
				}

				if (this.myGridCache.getInterestManager().containsKey(changedItem))
				{
					final Collection<ItemWatcher> list = this.myGridCache.getInterestManager().get(changedItem);
					if (!list.isEmpty())
					{
						IItemList<T> storageList = this.getStorageList();
						IAEStack fullStack = storageList.findPrecise(changedItem);

						final boolean optimize = EventConfig.optimizeNetworkPostChange;
						if (!optimize)
							storageList = null;

						if (fullStack == null)
						{
							fullStack = changedItem.copy();
							fullStack.setStackSize(0);
						}

						this.myGridCache.getInterestManager().enableTransactions();
						try
						{
							for (final ItemWatcher iw : list)
							{
								if (optimize)
								{
									if (storageList == null)
										storageList = this.getStorageList();
									final boolean storageListDirty = iw.getHost().onStackChangeAdv(
											storageList, fullStack, difference, src, this.myStackType);
									if (storageListDirty)
										storageList = null;
								}
								else
									iw.getHost().onStackChange(this.getStorageList(), fullStack, difference, src,
											this.myStackType);
							}
						}
						finally
						{
							this.myGridCache.getInterestManager().disableTransactions();
						}
					}
				}
			}
		}
		finally
		{
			final NetworkMonitor<?> last = globalDepth.poll();
			try
			{
				this.decrementLocalDepth();
			}
			finally
			{
				if (globalDepth.isEmpty())
					GLOBAL_DEPTH.remove();
			}

			if (last != this)
				throw new IllegalStateException("Invalid Access to Networked Storage API detected.");
		}
	}

	void forceUpdate()
	{
		this.hasChanged = true;

		final Iterator<Entry<IMEMonitorHandlerReceiver, Object>> i = this.getListeners();
		while (i.hasNext())
		{
			final Entry<IMEMonitorHandlerReceiver, Object> o = i.next();
			final IMEMonitorHandlerReceiver receiver = o.getKey();
			Object verificationToken = o.getValue();

			// TODO gamerforEA code start
			if (verificationToken == DUMMY_VERIFICATION_TOKEN)
				verificationToken = null;
			// TODO gamerforEA code end

			if (receiver.isValid(verificationToken))
				receiver.onListUpdate();
			else
				i.remove();
		}
	}

	void onTick()
	{
		if (this.sendEvent)
		{
			this.sendEvent = false;
			this.myGridCache.getGrid().postEvent(new MENetworkStorageEvent(this, this.myStackType));
		}
	}

}
