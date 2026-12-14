package com.gamerforea.ae;

import appeng.api.implementations.IUpgradeableHost;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

public final class FakePlayerContainerUpgradeableHost extends AEFakePlayerContainer
{
	private final IUpgradeableHost host;

	public FakePlayerContainerUpgradeableHost(FakePlayer modFake, IUpgradeableHost host)
	{
		this(modFake.getGameProfile(), host);
	}

	public FakePlayerContainerUpgradeableHost(GameProfile modFakeProfile, IUpgradeableHost host)
	{
		super(modFakeProfile, () -> host.getTile().getWorldObj());
		this.host = host;
	}

	@Override
	public World getWorld()
	{
		return this.host.getTile().getWorldObj();
	}
}
