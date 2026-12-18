package com.gamerforea.ae;

import net.minecraft.init.Blocks;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertTrue;

public class AEItemBlockListTest
{
	@Test
	public void concurrentFirstLookupsSeeTheCompleteRegistryCache() throws Exception
	{
		AEItemBlockList list = new AEItemBlockList();
		list.addRaw(Collections.singletonList("minecraft:stone@0"));

		final int workerCount = 8;
		final CountDownLatch start = new CountDownLatch(1);
		final ExecutorService workers = Executors.newFixedThreadPool(workerCount);
		final List<Future<Boolean>> results = new ArrayList<>();
		try
		{
			for (int worker = 0; worker < workerCount; worker++)
			{
				results.add(workers.submit(() -> {
					start.await();
					for (int lookup = 0; lookup < 100; lookup++)
						if (!list.contains(Blocks.stone, 0))
							return false;
					return true;
				}));
			}

			start.countDown();
			for (Future<Boolean> result : results)
				assertTrue("all concurrent lookups should match the configured block", result.get(5, TimeUnit.SECONDS));
		}
		finally
		{
			workers.shutdownNow();
		}
	}
}
