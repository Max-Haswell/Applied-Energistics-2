package appeng.me;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GridRecursiveConnectionsTest
{
	@Test
	public void zeroRecursiveDepthStillIncludesDirectSubnetGrids()
	{
		Map<String, List<String>> graph = new LinkedHashMap<>();
		graph.put("root", Arrays.asList("direct"));
		graph.put("direct", Arrays.asList("nested"));

		Set<String> result = Grid.collectRecursiveConnections("root", 0, graph::get);

		assertEquals(new LinkedHashSet<>(Arrays.asList("root", "direct")), result);
		assertFalse(result.contains("nested"));
	}

	@Test
	public void recursiveDepthExpandsExactlyTheConfiguredNumberOfAdditionalLevels()
	{
		Map<String, List<String>> graph = new LinkedHashMap<>();
		graph.put("root", Arrays.asList("direct"));
		graph.put("direct", Arrays.asList("nested"));
		graph.put("nested", Arrays.asList("beyond-limit"));

		Set<String> result = Grid.collectRecursiveConnections("root", 1, graph::get);

		assertEquals(new LinkedHashSet<>(Arrays.asList("root", "direct", "nested")), result);
		assertFalse(result.contains("beyond-limit"));
	}

	@Test
	public void shorterRouteStillExpandsAGridReachedEarlierByALongerRoute()
	{
		Map<String, List<String>> graph = new LinkedHashMap<>();
		graph.put("root", Arrays.asList("long-1", "shortcut"));
		graph.put("long-1", Arrays.asList("long-2"));
		graph.put("long-2", Arrays.asList("shortcut"));
		graph.put("shortcut", Arrays.asList("within-limit"));
		graph.put("within-limit", Arrays.asList("beyond-limit"));

		Set<String> result = Grid.collectRecursiveConnections("root", 1, graph::get);

		assertTrue(result.contains("within-limit"));
		assertFalse(result.contains("beyond-limit"));
	}
}
