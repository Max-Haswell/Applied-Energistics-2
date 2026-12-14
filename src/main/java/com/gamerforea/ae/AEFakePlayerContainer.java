package com.gamerforea.ae;

import appeng.integration.EventHelperHooks;
import com.mojang.authlib.GameProfile;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import java.lang.ref.WeakReference;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Owner-aware fake-player context used by AE2. It has no EventHelper types in
 * its public API, so common and client-side AE2 classes can load without that
 * server-only mod.
 */
public class AEFakePlayerContainer
{
	private static final String NBT_OWNER_NAME = "eventhelper_fakeName";
	private static final String NBT_OWNER_UUID = "eventhelper_fakeUUID";

	private final GameProfile defaultProfile;
	private final Supplier<World> worldProvider;
	private GameProfile profile;
	private WeakReference<EntityPlayer> realPlayer;

	public AEFakePlayerContainer(Entity entity)
	{
		this(ModUtils.DEFAULT_PROFILE, () -> entity.worldObj);
		this.setRealPlayer(entity);
	}

	public AEFakePlayerContainer(net.minecraft.tileentity.TileEntity tile)
	{
		this(ModUtils.DEFAULT_PROFILE, tile::getWorldObj);
	}

	public AEFakePlayerContainer(GameProfile defaultProfile, Supplier<World> worldProvider)
	{
		if (defaultProfile == null || !defaultProfile.isComplete())
			throw new IllegalArgumentException("The fake-player profile must be complete");
		if (worldProvider == null)
			throw new IllegalArgumentException("The fake-player world provider must not be null");

		this.defaultProfile = defaultProfile;
		this.worldProvider = worldProvider;
	}

	public World getWorld()
	{
		return this.worldProvider.get();
	}

	public EntityPlayer get()
	{
		if (this.realPlayer != null)
		{
			EntityPlayer player = this.realPlayer.get();
			if (player == null || player instanceof EntityPlayerMP && ((EntityPlayerMP) player).playerNetServerHandler == null)
				this.realPlayer = null;
			else
				return player;
		}

		return this.getPlayer();
	}

	public FakePlayer getPlayer()
	{
		GameProfile effectiveProfile = this.profile == null ? this.defaultProfile : this.profile;
		return ModUtils.getModFake(this.getWorld(), effectiveProfile);
	}

	public GameProfile getProfile()
	{
		return this.profile;
	}

	public void setProfile(Entity entity)
	{
		this.setProfile(entity instanceof EntityPlayer ? ((EntityPlayer) entity).getGameProfile() : null);
	}

	public void setProfile(EntityPlayer player)
	{
		this.setProfile(player == null ? null : player.getGameProfile());
	}

	public void setProfile(GameProfile profile)
	{
		this.realPlayer = null;
		this.profile = profile == null || !profile.isComplete() ? null : profile;
	}

	public void setRealPlayer(Entity entity)
	{
		this.setRealPlayer(entity instanceof EntityPlayer ? (EntityPlayer) entity : null);
	}

	public void setRealPlayer(EntityPlayer player)
	{
		this.realPlayer = null;
		this.profile = null;
		if (player != null)
		{
			this.setProfile(player.getGameProfile());
			if (this.profile != null && !(player instanceof FakePlayer))
				this.realPlayer = new WeakReference<>(player);
		}
	}

	public boolean cantBreak(int x, int y, int z)
	{
		return EventHelperHooks.cantBreak(this.get(), this.getWorld(), x, y, z);
	}

	public boolean cantBreak(double x, double y, double z)
	{
		return EventHelperHooks.cantBreak(this.get(), this.getWorld(), floor(x), floor(y), floor(z));
	}

	public boolean cantDamage(Entity target)
	{
		return EventHelperHooks.cantDamage(this.get(), target);
	}

	public void writeToNBT(NBTTagCompound nbt)
	{
		if (this.profile != null && this.profile.isComplete())
		{
			nbt.setString(NBT_OWNER_NAME, this.profile.getName());
			nbt.setString(NBT_OWNER_UUID, this.profile.getId().toString());
		}
	}

	public void readFromNBT(NBTTagCompound nbt)
	{
		this.realPlayer = null;
		this.profile = readProfile(nbt, NBT_OWNER_NAME, NBT_OWNER_UUID);
		if (this.profile == null)
			this.profile = readProfile(nbt, "ownerName", "ownerUUID");
	}

	private static GameProfile readProfile(NBTTagCompound nbt, String nameKey, String uuidKey)
	{
		String name = nbt.getString(nameKey);
		String uuid = nbt.getString(uuidKey);
		if (name.isEmpty() || uuid.isEmpty())
			return null;

		try
		{
			return new GameProfile(UUID.fromString(uuid), name);
		}
		catch (IllegalArgumentException ignored)
		{
			return null;
		}
	}

	private static int floor(double value)
	{
		return (int) Math.floor(value);
	}
}
