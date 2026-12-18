package appeng.me.cache;

import java.util.Arrays;
import java.util.Collections;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergyWatcher;
import appeng.api.networking.energy.IEnergyWatcherHost;
import appeng.me.energy.EnergyWatcher;
import com.gamerforea.ae.EventConfig;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EnergyGridCacheTest
{
	private static final double DELTA = 0.000001;

	@Test
	public void equalThresholdsRemainIndependentAcrossEnergyWatchers()
	{
		EnergyGridCache grid = new EnergyGridCache(null);
		RecordingWatcherHost firstHost = new RecordingWatcherHost();
		RecordingWatcherHost secondHost = new RecordingWatcherHost();
		EnergyWatcher first = new EnergyWatcher(grid, firstHost);
		EnergyWatcher second = new EnergyWatcher(grid, secondHost);

		assertTrue(first.add(0.0));
		assertFalse(first.add(0.0));
		assertTrue(second.add(0.0));
		assertEquals(2, grid.getInterests().size());
		assertTrue(first.contains(0.0));
		assertTrue(second.contains(0.0));

		grid.onUpdateTick();
		assertEquals(1, firstHost.notifications);
		assertEquals(1, secondHost.notifications);

		assertTrue(first.remove(0.0));
		assertFalse(first.contains(0.0));
		assertTrue(second.contains(0.0));
		assertEquals(1, grid.getInterests().size());
	}

	@Test
	public void watcherCollectionOperationsUseDoubleThresholds()
	{
		EnergyGridCache grid = new EnergyGridCache(null);
		EnergyWatcher watcher = new EnergyWatcher(grid, null);

		assertTrue(watcher.addAll(Arrays.asList(1.0, 2.0)));
		assertTrue(watcher.containsAll(Arrays.asList(1.0, 2.0)));
		assertFalse(watcher.containsAll(Arrays.asList(1.0, 3.0)));
		assertTrue(watcher.removeAll(Collections.singleton(1.0)));
		assertEquals(1, watcher.size());
		assertTrue(watcher.removeAll(watcher));
		assertTrue(watcher.isEmpty());
		assertTrue(grid.getInterests().isEmpty());
	}

	@Test
	public void infiniteGridSuppliesRequestedPower()
	{
		boolean oldSpeculativeOptimizations = EventConfig.speculativeOptimizations;
		EventConfig.speculativeOptimizations = true;
		try
		{
			EnergyGridCache grid = new EnergyGridCache(null);
			grid.setHasInfiniteStore(true);

			assertEquals(42.0, grid.extractAEPower(42.0, Actionable.SIMULATE, PowerMultiplier.ONE), DELTA);
			assertEquals(17.0, grid.extractAEPower(17.0, Actionable.MODULATE, PowerMultiplier.ONE), DELTA);
		}
		finally
		{
			EventConfig.speculativeOptimizations = oldSpeculativeOptimizations;
		}
	}

	@Test
	public void simulatedExtractionCountsOverflowOnceAndDoesNotExceedRequest()
	{
		boolean oldSpeculativeOptimizations = EventConfig.speculativeOptimizations;
		EventConfig.speculativeOptimizations = true;
		try
		{
			EnergyGridCache grid = new EnergyGridCache(null);
			assertEquals(0.0, grid.injectPower(10.0, Actionable.MODULATE), DELTA);

			assertEquals(7.0, grid.extractAEPower(7.0, Actionable.SIMULATE, PowerMultiplier.ONE), DELTA);
			assertEquals(10.0, grid.extractAEPower(15.0, Actionable.SIMULATE, PowerMultiplier.ONE), DELTA);
		}
		finally
		{
			EventConfig.speculativeOptimizations = oldSpeculativeOptimizations;
		}
	}

	private static final class RecordingWatcherHost implements IEnergyWatcherHost
	{
		private int notifications;

		@Override
		public void updateWatcher(final IEnergyWatcher newWatcher)
		{
		}

		@Override
		public void onThresholdPass(final IEnergyGrid energyGrid)
		{
			this.notifications++;
		}
	}
}
