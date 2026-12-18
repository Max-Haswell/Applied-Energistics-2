package com.gamerforea.ae;

import cpw.mods.fml.common.registry.GameData;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A small item/block whitelist or blacklist that does not depend on EventHelper.
 */
public final class AEItemBlockList
{
	private static final int ALL_METADATA = -1;

	private final Set<String> rawValues = new HashSet<>();
	private final Map<Item, Set<Integer>> items = new HashMap<>();
	private final Map<Block, Set<Integer>> blocks = new HashMap<>();
	private boolean loaded = true;

	public synchronized void clear()
	{
		this.rawValues.clear();
		this.items.clear();
		this.blocks.clear();
		this.loaded = true;
	}

	public synchronized Set<String> getRaw()
	{
		return new HashSet<>(this.rawValues);
	}

	public synchronized void addRaw(Collection<String> values)
	{
		this.rawValues.addAll(values);
		this.items.clear();
		this.blocks.clear();
		this.loaded = false;
	}

	public boolean contains(ItemStack stack)
	{
		return stack != null && this.contains(stack.getItem(), stack.getItemDamage());
	}

	public synchronized boolean contains(Item item, int metadata)
	{
		if (item == null)
			return false;

		this.load();
		if (item instanceof ItemBlock && this.contains(this.blocks, ((ItemBlock) item).field_150939_a, metadata))
			return true;
		return this.contains(this.items, item, metadata);
	}

	public synchronized boolean contains(Block block, int metadata)
	{
		if (block == null)
			return false;

		this.load();
		return this.contains(this.blocks, block, metadata);
	}

	private void load()
	{
		if (this.loaded)
			return;

		for (String rawValue : this.rawValues)
		{
			String value = rawValue.trim();
			if (value.isEmpty())
				continue;

			int separator = value.indexOf('@');
			String registryName = separator < 0 ? value : value.substring(0, separator).trim();
			int metadata = separator < 0 ? ALL_METADATA : parseMetadata(value.substring(separator + 1));
			if (registryName.isEmpty())
				continue;

			Item item = GameData.getItemRegistry().getObject(registryName);
			if (item != null)
				add(this.items, item, metadata);

			Block block = GameData.getBlockRegistry().getObject(registryName);
			if (block != null && block != Blocks.air)
				add(this.blocks, block, metadata);
		}
		this.loaded = true;
	}

	private boolean contains(Map<?, Set<Integer>> entries, Object key, int metadata)
	{
		Set<Integer> values = entries.get(key);
		return values != null && (values.contains(metadata) || values.contains(ALL_METADATA));
	}

	private static <T> void add(Map<T, Set<Integer>> entries, T key, int metadata)
	{
		Set<Integer> values = entries.get(key);
		if (values == null)
		{
			values = new HashSet<>();
			entries.put(key, values);
		}
		values.add(metadata);
	}

	private static int parseMetadata(String value)
	{
		try
		{
			return Integer.parseInt(value.trim());
		}
		catch (RuntimeException ignored)
		{
			return ALL_METADATA;
		}
	}
}
