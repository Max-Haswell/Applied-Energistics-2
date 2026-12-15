package appeng.me.cache;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import com.gamerforea.ae.EventConfig;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class EnergyGridCacheTest
{
	private static final double DELTA = 0.000001;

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
}
