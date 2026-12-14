package appeng.integration.eventhelper;

import appeng.integration.EventHelperHooks;
import com.gamerforea.eventhelper.EventHelper;
import com.gamerforea.eventhelper.util.EventUtils;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/** EventHelper-backed protection checks. Packaged only in the server artifact. */
public final class EventHelperHooksServer implements EventHelperHooks.Implementation
{
	@Override
	public boolean cantBreak(EntityPlayer player, World world, int x, int y, int z)
	{
		return EventUtils.cantBreak(player, world, x, y, z);
	}

	@Override
	public boolean cantDamage(Entity attacker, Entity victim)
	{
		return EventUtils.cantDamage(attacker, victim);
	}

	@Override
	public boolean hasPermission(EntityPlayer player, String permission)
	{
		return EventUtils.hasPermission(player, permission);
	}

	@Override
	public boolean isDebugEnabled()
	{
		return EventHelper.debug;
	}
}
