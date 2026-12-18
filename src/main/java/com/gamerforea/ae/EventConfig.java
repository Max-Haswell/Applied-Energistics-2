package com.gamerforea.ae;

import cpw.mods.fml.common.Loader;
import net.minecraftforge.common.config.ConfigCategory;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Properties;

/**
 * AE2's local configuration for the GamerForEA fixes. Keeping this config in
 * AE2 means the client build does not need EventHelper's config API.
 */
public final class EventConfig
{
	private static final String CATEGORY_BLACKLISTS = "other";
	private static final String CATEGORY_PERMISSION = "permission";
	private static final String CATEGORY_OTHER = "other";
	private static final String CATEGORY_OTHER_OLD_CHUNK_FIX = CATEGORY_OTHER + Configuration.CATEGORY_SPLITTER + "oldChunkFix";
	private static final String CATEGORY_OTHER_STRICT = CATEGORY_OTHER + Configuration.CATEGORY_SPLITTER + "strict";
	private static final String CATEGORY_PERFORMANCE = "performance";
	private static final String CATEGORY_DEBUG = "debug";
	private static final String CONFIG_COMMENT_PREFIX = "gamerforea.config.";
	private static final Properties CONFIG_COMMENTS = loadConfigComments();

	public static final AEItemBlockList pilonBlackList = new AEItemBlockList();
	public static final AEItemBlockList formationPlaneBlackList = new AEItemBlockList();
	public static final AEItemBlockList annihilationPlaneBlackList = new AEItemBlockList();
	public static final AEItemBlockList autoCraftBlackList = new AEItemBlockList();
	public static final AEItemBlockList autoCraftForceCheckList = new AEItemBlockList();
	public static final AEItemBlockList busBlackList = new AEItemBlockList();

	public static String securityBypassPermission = "appeng.security.bypass";
	public static boolean securityForceAllowBuild = false;
	public static boolean busSameChunk = false;
	public static boolean busSameChunkStorageOnly = false;
	public static boolean busSameChunkMessage = false;
	public static boolean experimentalChunkDupeFix = false;
	public static boolean fastChunkDupeFix = false;
	public static float chargedStaffDamage = 6F;
	public static boolean chargedStaffFix = true;
	public static int autoCraftFixMode = 0;
	public static boolean clearInvOnBreak = true;
	public static boolean annihilationPlaneNoBreakInv = true;
	public static boolean guiOnePlayer = false;
	public static boolean craftingUnitBlockYOnly = false;
	public static boolean doubleChestDupeFix = true;
	public static boolean globalChunkDupeFix = true;
	public static boolean denySplitCraftingUnitsByChunks = false;
	public static boolean chestDriveDenyAutoInsertExtract = true;
	public static int maxTimesToCraft = Integer.MAX_VALUE;
	public static int craftTermCooldown = 0;
	public static boolean useHybridItemList = false;
	public static boolean optimizeNetworkPostChange = false;
	public static boolean preventCopyOnWriteNetworkList = false;
	public static boolean optimizeEnergyGridCache = false;
	public static boolean speculativeOptimizations = true;
	public static boolean disableRecipeFallback = false;
	public static boolean fixNetworkListenersConcurrency = false;
	public static boolean strictReadOnlyCollection = false;
	public static boolean gridProfiling = false;

	static
	{
		autoCraftForceCheckList.addRaw(Arrays.asList("Botania:blackHoleTalisman", "ThaumicTinkerer:blockTalisman"));
	}

	private EventConfig()
	{
	}

	public static void init()
	{
		File configDirectory = new File(Loader.instance().getConfigDir(), "Events");
		if (!configDirectory.exists() && !configDirectory.mkdirs())
			throw new IllegalStateException("Could not create AE2 configuration directory " + configDirectory);

		Configuration config = new Configuration(new File(configDirectory, "AppEng.cfg"));
		config.load();

		readList(config, "pilon", CATEGORY_BLACKLISTS, pilonBlackList, "pilonBlackList", Configuration.CATEGORY_GENERAL);
		readList(config, "formationPlane", CATEGORY_BLACKLISTS, formationPlaneBlackList, "formationPlaneBlackList", Configuration.CATEGORY_GENERAL);
		readList(config, "annihilationPlane", CATEGORY_BLACKLISTS, annihilationPlaneBlackList, "annihilationPlaneBlackList", Configuration.CATEGORY_GENERAL);
		readList(config, "autoCraft", CATEGORY_BLACKLISTS, autoCraftBlackList, "autoCraftBlackList", Configuration.CATEGORY_GENERAL);
		readList(config, "autoCraftForceCheckList", CATEGORY_BLACKLISTS, autoCraftForceCheckList, "autoCraftForceCheckList", Configuration.CATEGORY_GENERAL);
		readList(config, "bus", CATEGORY_BLACKLISTS, busBlackList, "busBlackList", Configuration.CATEGORY_GENERAL);

		securityBypassPermission = readString(config, "securityBypassPermission", CATEGORY_PERMISSION, securityBypassPermission, "", Configuration.CATEGORY_GENERAL,
				"Permission used to bypass the AE2 security terminal.");
		securityForceAllowBuild = readBoolean(config, "securityForceAllowBuild", CATEGORY_PERMISSION, securityForceAllowBuild, Configuration.CATEGORY_GENERAL,
				"Always allow BUILD while a security terminal is active.");

		busSameChunk = readBoolean(config, "busSameChunk", CATEGORY_OTHER_OLD_CHUNK_FIX, busSameChunk, Configuration.CATEGORY_GENERAL,
				"Require buses and target blocks to be in the same chunk.");
		busSameChunkStorageOnly = readBoolean(config, "busSameChunkStorageOnly", CATEGORY_OTHER_OLD_CHUNK_FIX, busSameChunkStorageOnly, Configuration.CATEGORY_GENERAL,
				"Apply the same-chunk check only to storage buses.");
		busSameChunkMessage = readBoolean(config, "busSameChunkMessage", CATEGORY_OTHER_OLD_CHUNK_FIX, busSameChunkMessage, Configuration.CATEGORY_GENERAL,
				"Notify nearby players when a bus is blocked by the same-chunk rule.");
		experimentalChunkDupeFix = readBoolean(config, "experimentalChunkDupeFix", CATEGORY_OTHER_OLD_CHUNK_FIX, experimentalChunkDupeFix, Configuration.CATEGORY_GENERAL,
				"Enable the experimental chunk/unload duplication fix for buses.");
		fastChunkDupeFix = readBoolean(config, "fastChunkDupeFix", CATEGORY_OTHER_OLD_CHUNK_FIX, fastChunkDupeFix, Configuration.CATEGORY_GENERAL,
				"Use the faster, potentially less reliable chunk duplication fix.");

		chargedStaffDamage = readFloat(config, "chargedStaffDamage", CATEGORY_OTHER, chargedStaffDamage, 0F, Float.MAX_VALUE, Configuration.CATEGORY_GENERAL,
				"Damage dealt by the Charged Staff.");
		chargedStaffFix = readBoolean(config, "chargedStaffFix", CATEGORY_OTHER, chargedStaffFix, Configuration.CATEGORY_GENERAL,
				"Apply the Charged Staff damage-source fix.");
		autoCraftFixMode = readInt(config, "autoCraftFixMode", CATEGORY_OTHER, autoCraftFixMode, 0, 2, Configuration.CATEGORY_GENERAL,
				"Autocrafting duplication fix mode: 0 old, 1 less reliable, 2 experimental.");
		clearInvOnBreak = readBoolean(config, "clearInvOnBreak", CATEGORY_OTHER, clearInvOnBreak, Configuration.CATEGORY_GENERAL,
				"Clear block inventories when blocks are broken to prevent duplication.");
		annihilationPlaneNoBreakInv = readBoolean(config, "annihilationPlaneNoBreakInv", CATEGORY_OTHER, annihilationPlaneNoBreakInv, Configuration.CATEGORY_GENERAL,
				"Prevent Annihilation Planes from breaking blocks with inventories.");
		guiOnePlayer = readBoolean(config, "guiOnePlayer", CATEGORY_OTHER, guiOnePlayer, Configuration.CATEGORY_GENERAL,
				"Allow only one player to open a GUI at a time.");
		craftingUnitBlockYOnly = readBoolean(config, "craftingUnitBlockYOnly", CATEGORY_OTHER, craftingUnitBlockYOnly, Configuration.CATEGORY_GENERAL,
				"Require crafting multiblocks to be arranged vertically.");
		doubleChestDupeFix = readBoolean(config, "doubleChestDupeFix", CATEGORY_OTHER, doubleChestDupeFix, Configuration.CATEGORY_GENERAL,
				"Fix storage-bus duplication involving double chests.");
		globalChunkDupeFix = readBoolean(config, "globalChunkDupeFix", CATEGORY_OTHER, globalChunkDupeFix, Configuration.CATEGORY_GENERAL,
				"Enable the global chunk unload duplication fix.");
		denySplitCraftingUnitsByChunks = readBoolean(config, "denySplitCraftingUnitsByChunks", CATEGORY_OTHER, denySplitCraftingUnitsByChunks, Configuration.CATEGORY_GENERAL,
				"Prevent crafting multiblocks from spanning multiple chunks.");
		chestDriveDenyAutoInsertExtract = readBoolean(config, "chestDriveDenyAutoInsertExtract", CATEGORY_OTHER, chestDriveDenyAutoInsertExtract, Configuration.CATEGORY_GENERAL,
				"Prevent pipes and buses from inserting into or extracting from ME chests and drives.");

		maxTimesToCraft = readInt(config, "maxTimesToCraft", CATEGORY_PERFORMANCE, maxTimesToCraft, 1, Integer.MAX_VALUE, Configuration.CATEGORY_GENERAL,
				"Maximum crafting attempts for one Crafting Terminal click.");
		craftTermCooldown = readInt(config, "craftTermCooldown", CATEGORY_PERFORMANCE, craftTermCooldown, 0, Integer.MAX_VALUE, Configuration.CATEGORY_GENERAL,
				"Cooldown, in ticks, between Crafting Terminal attempts.");
		useHybridItemList = readBoolean(config, "useHybridItemList", CATEGORY_PERFORMANCE, useHybridItemList, Configuration.CATEGORY_GENERAL,
				"Use the hybrid ItemList implementation (may be unsafe).");
		optimizeNetworkPostChange = readBoolean(config, "optimizeNetworkPostChange", CATEGORY_PERFORMANCE, optimizeNetworkPostChange, Configuration.CATEGORY_GENERAL,
				"Optimize ME network content updates (may be unsafe).");
		preventCopyOnWriteNetworkList = readBoolean(config, "preventCopyOnWriteNetworkList", CATEGORY_PERFORMANCE, preventCopyOnWriteNetworkList, Configuration.CATEGORY_GENERAL,
				"Avoid copying NetworkList when possible (may be unsafe).");
		optimizeEnergyGridCache = readBoolean(config, "optimizeEnergyGridCache", CATEGORY_PERFORMANCE, optimizeEnergyGridCache, Configuration.CATEGORY_GENERAL,
				"Optimize energy grid cache processing.");
		speculativeOptimizations = readBoolean(config, "speculativeOptimizations", CATEGORY_PERFORMANCE, speculativeOptimizations, Configuration.CATEGORY_GENERAL,
				"Enable speculative optimizations; unusual setups may behave differently.");
		disableRecipeFallback = readBoolean(config, "disableRecipeFallback", CATEGORY_PERFORMANCE, disableRecipeFallback, CATEGORY_PERFORMANCE,
				"Disable fallback recipe matching in Molecular Assemblers.");

		fixNetworkListenersConcurrency = readBoolean(config, "fixNetworkListenersConcurrency", CATEGORY_OTHER_STRICT, fixNetworkListenersConcurrency, Configuration.CATEGORY_GENERAL,
				"Fix concurrent modification while updating NetworkMonitor listeners.");
		strictReadOnlyCollection = readBoolean(config, "strictReadOnlyCollection", CATEGORY_OTHER_STRICT, strictReadOnlyCollection, Configuration.CATEGORY_GENERAL,
				"Enforce the ReadOnlyCollection contract strictly.");
		gridProfiling = readBoolean(config, "gridProfiling", CATEGORY_DEBUG, gridProfiling, CATEGORY_DEBUG,
				"Enable ME grid profiling with /ae2 gridperf.");

		if (config.hasChanged())
			config.save();
	}

	private static Properties loadConfigComments()
	{
		Properties comments = new Properties();
		try (InputStream input = EventConfig.class.getResourceAsStream("/assets/appliedenergistics2/lang/ru_RU.lang"))
		{
			if (input != null)
				comments.load(new InputStreamReader(input, StandardCharsets.UTF_8));
		}
		catch (IOException ignored)
		{
			// Retain the English fallback comments if the optional language resource cannot be read.
		}
		return comments;
	}

	private static String translatedComment(String propertyName, String fallback)
	{
		String translation = CONFIG_COMMENTS.getProperty(CONFIG_COMMENT_PREFIX + propertyName);
		return translation == null || translation.trim().isEmpty() ? fallback : translation;
	}

	private static boolean readBoolean(Configuration config, String name, String category, boolean defaultValue, String oldCategory, String comment)
	{
		migrate(config, name, category, name, oldCategory);
		return config.getBoolean(name, category, defaultValue, translatedComment(name, comment));
	}

	private static int readInt(Configuration config, String name, String category, int defaultValue, int min, int max, String oldCategory, String comment)
	{
		migrate(config, name, category, name, oldCategory);
		return config.getInt(name, category, defaultValue, min, max, translatedComment(name, comment));
	}

	private static float readFloat(Configuration config, String name, String category, float defaultValue, float min, float max, String oldCategory, String comment)
	{
		migrate(config, name, category, name, oldCategory);
		return config.getFloat(name, category, defaultValue, min, max, translatedComment(name, comment));
	}

	private static String readString(Configuration config, String name, String category, String defaultValue, String oldName, String oldCategory, String comment)
	{
		migrate(config, name, category, oldName.isEmpty() ? name : oldName, oldCategory);
		return config.getString(name, category, defaultValue, translatedComment(name, comment));
	}

	private static void readList(Configuration config, String name, String category, AEItemBlockList list, String oldName, String oldCategory)
	{
		migrate(config, name, category, oldName, oldCategory);
		String[] values = config.getStringList(name, category, list.getRaw().toArray(new String[0]),
				translatedComment(name, "Registry names, optionally followed by @metadata."));
		list.clear();
		list.addRaw(Arrays.asList(values));
	}

	private static void migrate(Configuration config, String newName, String newCategory, String oldName, String oldCategory)
	{
		if (newName.equalsIgnoreCase(oldName) && newCategory.equalsIgnoreCase(oldCategory))
			return;
		if (config.hasKey(newCategory, newName) || !config.hasKey(oldCategory, oldName))
			return;

		ConfigCategory source = config.getCategory(oldCategory);
		Property property = source.remove(oldName);
		if (property == null)
			return;

		property.setName(newName);
		config.getCategory(newCategory).put(newName, property);
	}
}
