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
import appeng.api.config.CraftingAllow;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridStorage;
import appeng.api.networking.crafting.*;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.events.MENetworkCraftingCpuChange;
import appeng.api.networking.events.MENetworkCraftingPatternChange;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.events.MENetworkPostCacheConstruction;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.ICellProvider;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.crafting.CraftingLink;
import appeng.crafting.CraftingLinkNexus;
import appeng.crafting.CraftingWatcher;
import appeng.crafting.v2.CraftingJobV2;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.helpers.GenericInterestManager;
import appeng.tile.crafting.TileCraftingStorageTile;
import appeng.tile.crafting.TileCraftingTile;
import appeng.util.ItemSorters;
import appeng.util.Platform;
import com.gamerforea.ae.EventConfig;
import com.google.common.collect.*;
import net.minecraft.world.World;

import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadFactory;

public class CraftingGridCache
		implements ICraftingGrid, ICraftingProviderHelper, ICellProvider
{

	private static final ExecutorService CRAFTING_POOL;
	private static final Comparator<ICraftingPatternDetails> COMPARATOR = (firstDetail, nextDetail) -> nextDetail.getPriority() - firstDetail.getPriority();

	static
	{
		final ThreadFactory factory = ar -> new Thread(ar, "AE Crafting Calculator");

		CRAFTING_POOL = Executors.newCachedThreadPool(factory);
	}

	public static ExecutorService getCraftingPool()
	{
		return CRAFTING_POOL;
	}

	private final Set<CraftingCPUCluster> craftingCPUClusters = new HashSet<>();
	private final Set<ICraftingProvider> craftingProviders = new HashSet<>();
	private final Map<IGridNode, ICraftingWatcher> craftingWatchers = new HashMap<>();
	private final IGrid grid;
	private final Map<ICraftingPatternDetails, List<ICraftingMedium>> craftingMethods = new HashMap<>();
	private final Map<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> craftableItems = new HashMap<>();
	private final Map<IAEStack<?>, List<ICraftingMedium>> emitableMediums = new HashMap<>();
	private final Map<IAEStackType<?>, IMEInventoryHandler> craftingInventories = new IdentityHashMap<>();
	private final Map<String, CraftingLinkNexus> craftingLinks = new HashMap<>();
	private final Multimap<IAEStack, CraftingWatcher> interests = HashMultimap.create();
	private final GenericInterestManager<CraftingWatcher> interestManager = new GenericInterestManager<>(this.interests);
	private IStorageGrid storageGrid;
	private IEnergyGrid energyGrid;
	private boolean updateList = false;

	public CraftingGridCache(final IGrid grid)
	{
		this.grid = grid;
	}

	@MENetworkEventSubscribe
	public void afterCacheConstruction(final MENetworkPostCacheConstruction cacheConstruction)
	{
		this.storageGrid = this.grid.getCache(IStorageGrid.class);
		this.energyGrid = this.grid.getCache(IEnergyGrid.class);

		this.storageGrid.registerCellProvider(this);
	}

	@Override
	public void onUpdateTick()
	{
		if (this.updateList)
		{
			this.updateList = false;
			this.updateCPUClusters();
		}

		this.craftingLinks.values().removeIf(craftingLinkNexus -> craftingLinkNexus.isDead(this.grid, this));

		for (final CraftingCPUCluster cpu : this.craftingCPUClusters)
		{
			cpu.updateCraftingLogic(this.grid, this.energyGrid, this);
		}
	}

	@Override
	public void removeNode(final IGridNode gridNode, final IGridHost machine)
	{
		if (machine instanceof ICraftingWatcherHost)
		{
			/* TODO gamerforEA code replace, old code:
			final ICraftingWatcher craftingWatcher = this.craftingWatchers.get(machine);
			if (craftingWatcher != null)
			{
				craftingWatcher.clear();
				this.craftingWatchers.remove(machine);
			} */
			final ICraftingWatcher craftingWatcher = this.craftingWatchers.remove(gridNode);
			if (craftingWatcher != null)
				craftingWatcher.clear();
			// TODO gamerforEA code end
		}

		if (machine instanceof ICraftingRequester)
			for (final CraftingLinkNexus link : this.craftingLinks.values())
			{
				if (link.isMachine(machine))
					link.removeNode();
			}

		if (machine instanceof TileCraftingTile)
			this.updateList = true;

		if (machine instanceof ICraftingProvider)
		{
			this.craftingProviders.remove(machine);
			this.updatePatterns();
		}
	}

	@Override
	public void addNode(final IGridNode gridNode, final IGridHost machine)
	{
		if (machine instanceof ICraftingWatcherHost)
		{
			final ICraftingWatcherHost watcherHost = (ICraftingWatcherHost) machine;
			final CraftingWatcher watcher = new CraftingWatcher(this, watcherHost);
			this.craftingWatchers.put(gridNode, watcher);
			watcherHost.updateWatcher(watcher);
		}

		if (machine instanceof ICraftingRequester)
			for (final ICraftingLink link : ((ICraftingRequester) machine).getRequestedJobs())
			{
				if (link instanceof CraftingLink)
					this.addLink((CraftingLink) link);
			}

		if (machine instanceof TileCraftingTile)
			this.updateList = true;

		if (machine instanceof ICraftingProvider)
		{
			this.craftingProviders.add((ICraftingProvider) machine);
			this.updatePatterns();
		}
	}

	@Override
	public void onSplit(final IGridStorage destinationStorage)
	{ // nothing!
	}

	@Override
	public void onJoin(final IGridStorage sourceStorage)
	{
		// nothing!
	}

	@Override
	public void populateGridStorage(final IGridStorage destinationStorage)
	{
		// nothing!
	}

	private void updatePatterns()
	{
		final Map<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> oldItems = ImmutableMap.copyOf(this.craftableItems);
		final Set<IAEStack<?>> oldEmitableItems = ImmutableSet.copyOf(this.emitableMediums.keySet());

		// erase list.
		this.craftingMethods.clear();
		this.craftableItems.clear();
		this.emitableMediums.clear();

		// update the stuff that was in the list...
		final Set<IAEStack<?>> oldCraftingStacks = new HashSet<>();
		oldCraftingStacks.addAll(oldItems.keySet());
		oldCraftingStacks.addAll(oldEmitableItems);
		this.postCraftingStackChanges(oldCraftingStacks);

		// re-create list..
		for (final ICraftingProvider provider : this.craftingProviders)
		{
			provider.provideCrafting(this);
		}

		final Map<IAEStack<?>, Set<ICraftingPatternDetails>> tmpCraft = new HashMap<>();

		// Rebuild pattern outputs from the generic API. Legacy getOutputs() loses fluid stacks.
		for (final ICraftingPatternDetails details : this.craftingMethods.keySet())
		{
			final IAEStack<?>[] outputs = details.getCondensedAEOutputs();
			if (outputs == null)
				continue;

			for (IAEStack<?> out : outputs)
			{
				if (out == null)
					continue;
				out = out.copy();
				out.reset();
				out.setCraftable(true);

				final Set<ICraftingPatternDetails> methods = tmpCraft.computeIfAbsent(out, key -> new LinkedHashSet<>());
				methods.add(details);
			}
		}

		// Preserve patterns with equal priorities and order higher-priority patterns first.
		for (final Entry<IAEStack<?>, Set<ICraftingPatternDetails>> entry : tmpCraft.entrySet())
		{
			final List<ICraftingPatternDetails> methods = new ArrayList<>(entry.getValue());
			methods.sort((first, second) -> Integer.compare(second.getPriority(), first.getPriority()));
			this.craftableItems.put(entry.getKey(), ImmutableList.copyOf(methods));
		}

		final Set<IAEStack<?>> newCraftingStacks = new HashSet<>();
		newCraftingStacks.addAll(this.craftableItems.keySet());
		newCraftingStacks.addAll(this.emitableMediums.keySet());
		this.postCraftingStackChanges(newCraftingStacks);
	}

	private void postCraftingStackChanges(final Iterable<? extends IAEStack<?>> stacks)
	{
		final Map<IAEStackType<?>, List<IAEStack<?>>> changesByType = new IdentityHashMap<>();
		for (final IAEStack<?> stack : stacks)
		{
			if (stack == null || stack.getStackType() == null)
				continue;
			changesByType.computeIfAbsent(stack.getStackType(), type -> new ArrayList<>()).add(stack);
		}

		final BaseActionSource source = new BaseActionSource();
		for (final Entry<IAEStackType<?>, List<IAEStack<?>>> change : changesByType.entrySet())
			this.storageGrid.postAlterationOfStoredItems(change.getKey(), change.getValue(), source);
	}

	private void updateCPUClusters()
	{
		this.craftingCPUClusters.clear();

		for (final IGridNode cst : this.grid.getMachines(TileCraftingStorageTile.class))
		{
			final TileCraftingStorageTile tile = (TileCraftingStorageTile) cst.getMachine();
			final CraftingCPUCluster cluster = (CraftingCPUCluster) tile.getCluster();
			if (cluster != null)
			{
				this.craftingCPUClusters.add(cluster);

				if (cluster.getLastCraftingLink() != null)
					this.addLink((CraftingLink) cluster.getLastCraftingLink());
			}
		}
	}

	public void addLink(final CraftingLink link)
	{
		if (link.isStandalone())
			return;

		CraftingLinkNexus nexus = this.craftingLinks.get(link.getCraftingID());
		if (nexus == null)
			this.craftingLinks.put(link.getCraftingID(), nexus = new CraftingLinkNexus(link.getCraftingID()));

		link.setNexus(nexus);
	}

	@MENetworkEventSubscribe
	public void updateCPUClusters(final MENetworkCraftingCpuChange c)
	{
		this.updateList = true;
	}

	@MENetworkEventSubscribe
	public void updateCPUClusters(final MENetworkCraftingPatternChange c)
	{
		this.updatePatterns();
	}

	@Override
	public void addCraftingOption(final ICraftingMedium medium, final ICraftingPatternDetails api)
	{
		// TODO gamerforEA code start
		String errorMsg = null;
		if (medium == null)
			errorMsg = "medium must not be null";
		else if (api == null)
			errorMsg = "api must not be null";
		if (errorMsg != null)
		{
			new NullPointerException(errorMsg).printStackTrace();
			return;
		}
		// TODO gamerforEA code end

		List<ICraftingMedium> details = this.craftingMethods.get(api);
		if (details == null)
		{
			details = new ArrayList<>();
			details.add(medium);
			this.craftingMethods.put(api, details);
		}
		else
			details.add(medium);
	}

	@Override
	public void setEmitable(final IAEItemStack someItem)
	{
		this.setEmitable(null, Platform.convertStack(someItem));
	}

	@Override
	public void setEmitable(final IAEStack<?> someItem)
	{
		this.setEmitable(null, someItem);
	}

	@Override
	public void setEmitable(final ICraftingMedium medium, final IAEStack<?> someItem)
	{
		if (someItem == null)
			return;

		final IAEStack<?> item = someItem.copy();
		item.reset();
		item.setCraftable(true);
		final List<ICraftingMedium> mediums = this.emitableMediums.computeIfAbsent(item, key -> new ArrayList<>());
		if (medium != null)
			mediums.add(medium);
	}

	@Override
	public int getPriority()
	{
		return Integer.MAX_VALUE;
	}

	@Override
	@SuppressWarnings("rawtypes")
	public List<IMEInventoryHandler> getCellArray(final IAEStackType<?> type)
	{
		if (type == null)
			return Collections.emptyList();

		return Collections.<IMEInventoryHandler>singletonList(
				this.craftingInventories.computeIfAbsent(type, CraftingInventoryHandler::new));
	}

	private final class CraftingInventoryHandler implements IMEInventoryHandler<IAEStack>
	{
		private final IAEStackType<?> stackType;

		private CraftingInventoryHandler(final IAEStackType<?> stackType)
		{
			this.stackType = stackType;
		}

		@Override
		public AccessRestriction getAccess()
		{
			return AccessRestriction.WRITE;
		}

		@Override
		public boolean isPrioritized(final IAEStack input)
		{
			return input != null && input.getStackType() == this.stackType;
		}

		@Override
		public boolean canAccept(final IAEStack input)
		{
			if (input == null || input.getStackType() != this.stackType)
				return false;

			for (final CraftingCPUCluster cpu : CraftingGridCache.this.craftingCPUClusters)
				if (cpu.canAccept(input))
					return true;

			return false;
		}

		@Override
		public int getPriority()
		{
			return Integer.MAX_VALUE;
		}

		@Override
		public int getSlot()
		{
			return 0;
		}

		@Override
		public boolean validForPass(final int pass)
		{
			return pass == 1;
		}

		@Override
		public IAEStack injectItems(IAEStack input, final Actionable mode, final BaseActionSource src)
		{
			if (input == null || input.getStackType() != this.stackType)
				return input;

			for (final CraftingCPUCluster cpu : CraftingGridCache.this.craftingCPUClusters)
				input = cpu.injectItems(input, mode, src);

			return input;
		}

		@Override
		public IAEStack extractItems(final IAEStack request, final Actionable mode, final BaseActionSource src)
		{
			return null;
		}

		@Override
		public IItemList<IAEStack> getAvailableItems(final IItemList<IAEStack> out, final int iteration)
		{
			final IAEStackType<?> outType = out.getStackType();
			if (outType != null && outType != this.stackType)
				return out;

			for (final IAEStack<?> stack : CraftingGridCache.this.craftableItems.keySet())
				if (stack.getStackType() == this.stackType)
					out.addCrafting(stack);

			for (final IAEStack<?> stack : CraftingGridCache.this.emitableMediums.keySet())
				if (stack.getStackType() == this.stackType)
					out.addCrafting(stack);

			return out;
		}

		@Override
		public IAEStack getAvailableItem(final IAEStack request, final int iteration)
		{
			// Crafting outputs are virtual entries; this inventory never stores extractable stacks.
			return null;
		}

		@Override
		public IAEStackType<?> getStackType()
		{
			return this.stackType;
		}
	}

	@Override
	public ImmutableMap<IAEItemStack, ImmutableList<ICraftingPatternDetails>> getCraftingPatterns()
	{
		final Map<IAEItemStack, ImmutableList<ICraftingPatternDetails>> legacyPatterns = new HashMap<>();
		for (final Entry<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> entry : this.craftableItems.entrySet())
		{
			final IAEItemStack legacyStack = Platform.stackConvert(entry.getKey());
			if (legacyStack != null)
				legacyPatterns.put(legacyStack, entry.getValue());
		}
		return ImmutableMap.copyOf(legacyPatterns);
	}

	@Override
	public ImmutableMap<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> getCraftingMultiPatterns()
	{
		return ImmutableMap.copyOf(this.craftableItems);
	}

	@Override
	public ImmutableSet<IAEStack<?>> getEmitableItems()
	{
		return ImmutableSet.copyOf(this.emitableMediums.keySet());
	}

	@Override
	public ImmutableCollection<ICraftingPatternDetails> getCraftingFor(final IAEItemStack whatToCraft,
			final ICraftingPatternDetails details, final int slotIndex, final World world)
	{
		return this.getCraftingFor(Platform.convertStack(whatToCraft), details, slotIndex, world);
	}

	@Override
	public ImmutableCollection<ICraftingPatternDetails> getCraftingFor(final IAEStack<?> whatToCraft,
			final ICraftingPatternDetails details, final int slotIndex, final World world)
	{
		if (whatToCraft == null)
			return ImmutableSet.of();

		final ImmutableList<ICraftingPatternDetails> exactPatterns = this.craftableItems.get(whatToCraft);
		if (exactPatterns != null)
			return exactPatterns;

		// Legacy crafting substitutions are defined in terms of ItemStack. Do not apply them to fluids or other types.
		if (!(whatToCraft instanceof IAEItemStack) || details == null || !details.isCraftable())
			return ImmutableSet.of();

		final IAEItemStack requestedItem = (IAEItemStack) whatToCraft;
		for (final Entry<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> entry : this.craftableItems.entrySet())
		{
			if (!(entry.getKey() instanceof IAEItemStack))
				continue;
			final IAEItemStack candidate = (IAEItemStack) entry.getKey();

			if (candidate.getItem() == requestedItem.getItem()
					&& (!candidate.getItem().getHasSubtypes()
							|| candidate.getItemDamage() == requestedItem.getItemDamage())
					&& details.isValidItemForSlot(slotIndex, candidate.getItemStack(), world))
				return entry.getValue();
		}

		return ImmutableSet.of();
	}

	@Override
	public Future<ICraftingJob> beginCraftingJob(final World world, final IGrid grid, final BaseActionSource actionSrc,
			final IAEItemStack slotItem, final ICraftingCallback cb)
	{
		if (slotItem == null)
			throw new IllegalArgumentException("Invalid Crafting Job Request");
		final IAEStack<?> converted = Platform.convertStack(slotItem);
		if (converted == null)
			throw new IllegalArgumentException("Invalid Crafting Job Request");
		return this.beginCraftingJob(world, grid, actionSrc, converted, cb);
	}

	@Override
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public Future<ICraftingJob> beginCraftingJob(final World world, final IGrid grid,
			final BaseActionSource actionSrc, final IAEStack<?> slotItem, final ICraftingCallback cb)
	{
		if (world == null || grid == null || actionSrc == null || slotItem == null)
			throw new IllegalArgumentException("Invalid Crafting Job Request");

		if (slotItem instanceof IAEItemStack)
		{
			final IAEItemStack itemStack = (IAEItemStack) slotItem;
			if (EventConfig.autoCraftBlackList.contains(itemStack.getItem(), itemStack.getItemDamage()))
				return (Future) new BlacklistedCraftingJob(itemStack, cb).schedule();
		}

		final ICraftingJob job = new CraftingJobV2(world, grid, actionSrc, (IAEStack) slotItem, cb);
		return job.schedule();
	}

	@Override
	public ICraftingLink submitJob(final ICraftingJob job, final ICraftingRequester requestingMachine,
			final ICraftingCPU target, final boolean prioritizePower, final BaseActionSource src)
	{
		return this.submitJob(job, requestingMachine, target, prioritizePower, src, false);
	}

	@Override
	public ICraftingLink submitJob(final ICraftingJob job, final ICraftingRequester requestingMachine,
			final ICraftingCPU target, final boolean prioritizePower, final BaseActionSource src,
			final boolean followCraft)
	{
		if (job.isSimulation())
			return null;

		CraftingCPUCluster cpuCluster = null;
		if (target instanceof CraftingCPUCluster)
			cpuCluster = (CraftingCPUCluster) target;

		if (target == null)
		{
			final List<CraftingCPUCluster> validCpusClusters = new ArrayList<>();
			for (final CraftingCPUCluster cpu : this.craftingCPUClusters)
			{
				boolean canOrder = requestingMachine == null && cpu.isCraftingLinkStandalone() && cpu.isActive()
						&& cpu.isBusy()
						&& job.getOutput().isSameType((Object) cpu.getFinalMultiOutput())
						&& cpu.getAvailableStorage() >= cpu.getUsedStorage() + job.getByteTotal();
				canOrder |= cpu.isActive() && !cpu.isBusy() && cpu.getAvailableStorage() >= job.getByteTotal();

				if (canOrder && src.isPlayer() && cpu.getCraftingAllowMode() != CraftingAllow.ONLY_NONPLAYER)
					validCpusClusters.add(cpu);
				else if (canOrder && !src.isPlayer()
						&& cpu.getCraftingAllowMode() != CraftingAllow.ONLY_PLAYER)
					validCpusClusters.add(cpu);
			}

			validCpusClusters.sort((firstCluster, nextCluster) -> {
				if (firstCluster.isBusy() != nextCluster.isBusy())
					return Boolean.compare(nextCluster.isBusy(), firstCluster.isBusy());

				if (prioritizePower)
				{
					final int comparison = ItemSorters.compareLong(nextCluster.getCoProcessors(), firstCluster.getCoProcessors());
					if (comparison != 0)
						return comparison;
					final int storageComparison = ItemSorters.compareLong(nextCluster.getAvailableStorage(), firstCluster.getAvailableStorage());
					return storageComparison != 0 ? storageComparison : nextCluster.getName().compareTo(firstCluster.getName());
				}

				final int comparison = ItemSorters.compareLong(firstCluster.getCoProcessors(), nextCluster.getCoProcessors());
				if (comparison != 0)
					return comparison;
				final int storageComparison = ItemSorters.compareLong(firstCluster.getAvailableStorage(), nextCluster.getAvailableStorage());
				return storageComparison != 0 ? storageComparison : firstCluster.getName().compareTo(nextCluster.getName());
			});

			if (!validCpusClusters.isEmpty())
				cpuCluster = validCpusClusters.get(0);
		}

		if (cpuCluster != null)
		{
			final ICraftingLink submittedJob = cpuCluster.submitJob(this.grid, job, src, requestingMachine);
			if (submittedJob != null && followCraft && src instanceof PlayerSource)
				cpuCluster.togglePlayerFollowStatus(((PlayerSource) src).player.getCommandSenderName());
			return submittedJob;
		}

		return null;
	}

	@Override
	public ImmutableSet<ICraftingCPU> getCpus()
	{
		return ImmutableSet.copyOf(new ActiveCpuIterator(this.craftingCPUClusters));
	}

	@Override
	public boolean canEmitFor(final IAEItemStack someItem)
	{
		return this.canEmitFor(Platform.convertStack(someItem));
	}

	@Override
	public boolean canEmitFor(final IAEStack<?> someItem)
	{
		return someItem != null && this.emitableMediums.containsKey(someItem);
	}

	@Override
	public boolean isRequesting(final IAEStack<?> what)
	{
		if (what == null)
			return false;

		for (final CraftingCPUCluster cluster : this.craftingCPUClusters)
		{
			if (cluster.isMaking(what))
				return true;
		}

		return false;
	}

	@Override
	public boolean isRequesting(final IAEItemStack what)
	{
		return this.isRequesting(Platform.convertStack(what));
	}

	public List<ICraftingMedium> getMediums(final ICraftingPatternDetails key)
	{
		List<ICraftingMedium> mediums = this.craftingMethods.get(key);

		if (mediums == null)
			mediums = ImmutableList.of();

		return mediums;
	}

	public List<ICraftingMedium> getEmitableMediums(final IAEStack<?> key)
	{
		List<ICraftingMedium> mediums = this.emitableMediums.get(key);

		if (mediums == null)
			mediums = ImmutableList.of();

		return mediums;
	}

	public boolean hasCpu(final ICraftingCPU cpu)
	{
		return this.craftingCPUClusters.contains(cpu);
	}

	public GenericInterestManager<CraftingWatcher> getInterestManager()
	{
		return this.interestManager;
	}

	/** Completed, non-submittable result for outputs rejected by the auto-crafting blacklist. */
	private static final class BlacklistedCraftingJob
			implements ICraftingJob<IAEItemStack>, Callable<ICraftingJob<IAEItemStack>>
	{
		private final IAEItemStack output;
		private final ICraftingCallback callback;
		private final FutureTask<ICraftingJob<IAEItemStack>> future;

		private BlacklistedCraftingJob(final IAEItemStack output, final ICraftingCallback callback)
		{
			this.output = output.copy();
			this.callback = callback;
			this.future = new FutureTask<>(this);
		}

		@Override
		public ICraftingJob<IAEItemStack> call()
		{
			if (this.callback != null)
				this.callback.calculationComplete(this);
			return this;
		}

		@Override
		public boolean isSimulation()
		{
			return true;
		}

		@Override
		public long getByteTotal()
		{
			return 0;
		}

		@Override
		public void populatePlan(final IItemList<IAEStack<?>> plan)
		{
		}

		@Override
		public IAEItemStack getOutput()
		{
			return this.output;
		}

		@Override
		public boolean simulateFor(final int milli)
		{
			return false;
		}

		@Override
		public Future<ICraftingJob<IAEItemStack>> schedule()
		{
			CraftingGridCache.getCraftingPool().execute(this.future);
			return this.future;
		}
	}

	private static class ActiveCpuIterator implements Iterator<ICraftingCPU>
	{

		private final Iterator<CraftingCPUCluster> iterator;
		private CraftingCPUCluster cpuCluster;

		public ActiveCpuIterator(final Collection<CraftingCPUCluster> o)
		{
			this.iterator = o.iterator();
			this.cpuCluster = null;
		}

		@Override
		public boolean hasNext()
		{
			this.findNext();

			return this.cpuCluster != null;
		}

		private void findNext()
		{
			while (this.iterator.hasNext() && this.cpuCluster == null)
			{
				this.cpuCluster = this.iterator.next();
				if (!this.cpuCluster.isActive() || this.cpuCluster.isDestroyed())
					this.cpuCluster = null;
			}
		}

		@Override
		public ICraftingCPU next()
		{
			final ICraftingCPU o = this.cpuCluster;
			this.cpuCluster = null;

			return o;
		}

		@Override
		public void remove()
		{
			// no..
		}
	}
}
