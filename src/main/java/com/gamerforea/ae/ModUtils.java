package com.gamerforea.ae;

import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IStackWatcherHost;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import com.google.common.base.Objects;
import com.mojang.authlib.GameProfile;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.world.WorldEvent;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class ModUtils
{
	public static final ThreadLocal<Boolean> IS_BLOCK_BREAKING = new ThreadLocal<>();
	public static final GameProfile DEFAULT_PROFILE = new GameProfile(
			UUID.fromString("2c6e6150-dcf8-4e8c-a6e0-7ea1935eb0cf"), "[AppEng]");
	private static final Map<WorldServer, Map<GameProfile, FakePlayer>> FAKE_PLAYER_CACHE = new WeakHashMap<>();

	static
	{
		MinecraftForge.EVENT_BUS.register(new WorldUnloadHandler());
	}

	private ModUtils()
	{
	}

	public static FakePlayer getModFake(World world)
	{
		return getModFake(world, DEFAULT_PROFILE);
	}

	public static FakePlayer getModFake(World world, GameProfile profile)
	{
		if (!(world instanceof WorldServer))
		{
			if (FMLCommonHandler.instance().getMinecraftServerInstance() == null)
				throw new IllegalStateException("No Minecraft server is available for an AE2 fake player");
			world = FMLCommonHandler.instance().getMinecraftServerInstance().getEntityWorld();
		}

		WorldServer worldServer = (WorldServer) world;
		synchronized (FAKE_PLAYER_CACHE)
		{
			Map<GameProfile, FakePlayer> players = FAKE_PLAYER_CACHE.get(worldServer);
			if (players == null)
			{
				players = new HashMap<>();
				FAKE_PLAYER_CACHE.put(worldServer, players);
			}

			FakePlayer fakePlayer = players.get(profile);
			if (fakePlayer == null)
			{
				fakePlayer = new FakePlayer(worldServer, profile);
				players.put(profile, fakePlayer);
			}
			return fakePlayer;
		}
	}

	public static TileEntity safeCastToTileEntity(Object object)
	{
		return object instanceof TileEntity ? (TileEntity) object : null;
	}

	public static boolean isValidTile(TileEntity tile)
	{
		return tile == null || tile.hasWorldObj() && tile.getWorldObj().blockExists(tile.xCoord, tile.yCoord, tile.zCoord) && tile.getWorldObj().getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
	}

	public static boolean needClearInvOnBreak()
	{
		return EventConfig.clearInvOnBreak && Objects.firstNonNull(IS_BLOCK_BREAKING.get(), Boolean.FALSE);
	}

	public static void getInventoryContent(IInventory inventory, Collection<ItemStack> stacks, boolean clearInventory, boolean forceCopyStacks)
	{
		if (inventory != null)
			for (int slot = 0; slot < inventory.getSizeInventory(); slot++)
			{
				ItemStack stack = inventory.getStackInSlot(slot);
				if (stack != null && stack.stackSize > 0 && stack.getItem() != null)
				{
					if (clearInventory)
					{
						stacks.add(stack.copy());
						inventory.setInventorySlotContents(slot, null);
					}
					else
						stacks.add(forceCopyStacks ? stack.copy() : stack);
				}
			}
	}

	public static <T extends IStackWatcherHost> boolean canSendDirtyFlagForStackWatcherHost(T instance, Class<? extends T> expectedClass)
	{
		return isMethodDeclaredInClass(instance, expectedClass, "onStackChange", IItemList.class, IAEStack.class, IAEStack.class, BaseActionSource.class, StorageChannel.class);
	}

	public static <T> boolean isMethodDeclaredInClass(T instance, Class<? extends T> expectedClass, String methodName, Class<?>... parameterTypes)
	{
		if (instance == null)
			return false;
		Class<?> instanceClass = instance.getClass();
		Method method;
		try
		{
			method = instanceClass.getMethod(methodName, parameterTypes);
		}
		catch (NoSuchMethodException e)
		{
			e.printStackTrace();
			return false;
		}
		return method.getDeclaringClass() == expectedClass;
	}

	/** Forge invokes subscribers through generated classes in a different package. */
	public static final class WorldUnloadHandler
	{
		@SubscribeEvent
		public void onWorldUnload(WorldEvent.Unload event)
		{
			if (event.world instanceof WorldServer)
				synchronized (FAKE_PLAYER_CACHE)
				{
					FAKE_PLAYER_CACHE.remove((WorldServer) event.world);
				}
		}
	}
}
