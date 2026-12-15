package appeng.me;

import com.gamerforea.ae.EventConfig;
import org.junit.Test;

import java.util.Spliterator;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;

public class NetworkListTest
{
	@Test
	public void forEachKeepsItsSnapshotWhenOptimizedCopyOnWriteIsEnabled()
	{
		boolean oldSetting = EventConfig.preventCopyOnWriteNetworkList;
		EventConfig.preventCopyOnWriteNetworkList = true;
		try
		{
			NetworkList networks = createNetworkList();
			int[] visited = { 0 };

			networks.forEach(grid -> {
				visited[0]++;
				networks.add(null);
			});

			assertEquals(1, visited[0]);
			assertEquals(2, networks.size());
		}
		finally
		{
			EventConfig.preventCopyOnWriteNetworkList = oldSetting;
		}
	}

	@Test
	public void streamKeepsItsSnapshotWhenOptimizedCopyOnWriteIsEnabled()
	{
		boolean oldSetting = EventConfig.preventCopyOnWriteNetworkList;
		EventConfig.preventCopyOnWriteNetworkList = true;
		try
		{
			NetworkList networks = createNetworkList();
			Stream<Grid> stream = networks.stream();
			int[] visited = { 0 };

			stream.forEach(grid -> {
				visited[0]++;
				networks.add(null);
			});

			assertEquals(1, visited[0]);
			assertEquals(2, networks.size());
		}
		finally
		{
			EventConfig.preventCopyOnWriteNetworkList = oldSetting;
		}
	}

	@Test
	public void parallelStreamKeepsItsSnapshotWhenOptimizedCopyOnWriteIsEnabled()
	{
		boolean oldSetting = EventConfig.preventCopyOnWriteNetworkList;
		EventConfig.preventCopyOnWriteNetworkList = true;
		try
		{
			NetworkList networks = createNetworkList();
			int[] visited = { 0 };

			networks.parallelStream().sequential().forEach(grid -> {
				visited[0]++;
				networks.add(null);
			});

			assertEquals(1, visited[0]);
			assertEquals(2, networks.size());
		}
		finally
		{
			EventConfig.preventCopyOnWriteNetworkList = oldSetting;
		}
	}

	@Test
	public void spliteratorKeepsItsSnapshotWhenOptimizedCopyOnWriteIsEnabled()
	{
		boolean oldSetting = EventConfig.preventCopyOnWriteNetworkList;
		EventConfig.preventCopyOnWriteNetworkList = true;
		try
		{
			NetworkList networks = createNetworkList();
			Spliterator<Grid> spliterator = networks.spliterator();
			int[] visited = { 0 };

			spliterator.forEachRemaining(grid -> {
				visited[0]++;
				networks.add(null);
			});

			assertEquals(1, visited[0]);
			assertEquals(2, networks.size());
		}
		finally
		{
			EventConfig.preventCopyOnWriteNetworkList = oldSetting;
		}
	}

	private static NetworkList createNetworkList()
	{
		NetworkList networks = new NetworkList();
		networks.add(null);
		return networks;
	}
}
