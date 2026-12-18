package com.gamerforea.ae;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;

import static org.junit.Assert.assertTrue;

public class AEItemBlockListTest
{
	@Test
	public void serializesLazyCacheReadsAndMutations() throws Exception
	{
		assertSynchronized("clear");
		assertSynchronized("getRaw");
		assertSynchronized("addRaw", Collection.class);
		assertSynchronized("contains", Item.class, int.class);
		assertSynchronized("contains", Block.class, int.class);
	}

	private static void assertSynchronized(String name, Class<?>... parameterTypes) throws Exception
	{
		Method method = AEItemBlockList.class.getDeclaredMethod(name, parameterTypes);
		assertTrue(name + " must synchronize access to the lazy registry cache",
				Modifier.isSynchronized(method.getModifiers()));
	}
}
