package appeng.util;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.entity.player.EntityPlayer;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** A small per-player cooldown tracker, independent of EventHelper. */
public final class PlayerCooldownManager
{
	private final Map<UUID, Long> cooldowns = new HashMap<>();
	private final LongSupplier cooldownTicks;

	public PlayerCooldownManager(long cooldownTicks)
	{
		this(() -> cooldownTicks);
	}

	public PlayerCooldownManager(LongSupplier cooldownTicks)
	{
		this.cooldownTicks = cooldownTicks;
		FMLCommonHandler.instance().bus().register(this);
	}

	public boolean add(EntityPlayer player)
	{
		long currentCooldown = Math.max(0, this.cooldownTicks.getAsLong());
		if (currentCooldown <= 0)
			return true;

		UUID playerId = player.getUniqueID();
		if (this.cooldowns.containsKey(playerId))
			return false;

		this.cooldowns.put(playerId, currentCooldown);
		return true;
	}

	@SubscribeEvent
	public void onTick(TickEvent.ServerTickEvent event)
	{
		if (event.phase != TickEvent.Phase.END)
			return;

		for (Iterator<Map.Entry<UUID, Long>> iterator = this.cooldowns.entrySet().iterator(); iterator.hasNext(); )
		{
			Map.Entry<UUID, Long> entry = iterator.next();
			long remaining = entry.getValue() - 1;
			if (remaining <= 0)
				iterator.remove();
			else
				entry.setValue(remaining);
		}
	}
}
