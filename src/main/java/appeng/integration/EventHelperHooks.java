package appeng.integration;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/**
 * Side-neutral entry point for optional EventHelper integration. The client
 * artifact does not contain the server implementation, so its default hooks
 * are no-ops and no EventHelper classes are resolved by the client classloader.
 */
public final class EventHelperHooks
{
	private static final String SERVER_IMPLEMENTATION = "appeng.integration.eventhelper.EventHelperHooksServer";
	private static final Implementation IMPLEMENTATION = loadImplementation();

	private EventHelperHooks()
	{
	}

	public static boolean cantBreak(EntityPlayer player, int x, int y, int z)
	{
		return cantBreak(player, player == null ? null : player.worldObj, x, y, z);
	}

	public static boolean cantBreak(EntityPlayer player, World world, int x, int y, int z)
	{
		return IMPLEMENTATION.cantBreak(player, world, x, y, z);
	}

	public static boolean cantDamage(Entity attacker, Entity victim)
	{
		return IMPLEMENTATION.cantDamage(attacker, victim);
	}

	public static boolean hasPermission(EntityPlayer player, String permission)
	{
		return IMPLEMENTATION.hasPermission(player, permission);
	}

	public static boolean isDebugEnabled()
	{
		return IMPLEMENTATION.isDebugEnabled();
	}

	private static Implementation loadImplementation()
	{
		try
		{
			Class<?> implementationClass = Class.forName(SERVER_IMPLEMENTATION, true, EventHelperHooks.class.getClassLoader());
			return (Implementation) implementationClass.newInstance();
		}
		catch (ClassNotFoundException ignored)
		{
			return new NoOpImplementation();
		}
		catch (InstantiationException | IllegalAccessException exception)
		{
			throw new ExceptionInInitializerError(exception);
		}
	}

	public interface Implementation
	{
		boolean cantBreak(EntityPlayer player, World world, int x, int y, int z);

		boolean cantDamage(Entity attacker, Entity victim);

		boolean hasPermission(EntityPlayer player, String permission);

		boolean isDebugEnabled();
	}

	private static final class NoOpImplementation implements Implementation
	{
		@Override
		public boolean cantBreak(EntityPlayer player, World world, int x, int y, int z)
		{
			return false;
		}

		@Override
		public boolean cantDamage(Entity attacker, Entity victim)
		{
			return false;
		}

		@Override
		public boolean hasPermission(EntityPlayer player, String permission)
		{
			return false;
		}

		@Override
		public boolean isDebugEnabled()
		{
			return false;
		}
	}
}
