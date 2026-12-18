package appeng.crafting;

import org.junit.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CraftingJobTimeBudgetTest
{
	@Test
	public void convertsMillisecondBudgetToElapsedMicroseconds()
	{
		assertFalse(CraftingJob.hasExceededTimeBudget(4999, TimeUnit.MICROSECONDS, 5));
		assertFalse(CraftingJob.hasExceededTimeBudget(5000, TimeUnit.MICROSECONDS, 5));
		assertTrue(CraftingJob.hasExceededTimeBudget(5001, TimeUnit.MICROSECONDS, 5));
	}

	@Test
	public void comparesElapsedMillisecondsWithoutChangingItsUnit()
	{
		assertFalse(CraftingJob.hasExceededTimeBudget(5, TimeUnit.MILLISECONDS, 5));
		assertTrue(CraftingJob.hasExceededTimeBudget(6, TimeUnit.MILLISECONDS, 5));
	}
}
