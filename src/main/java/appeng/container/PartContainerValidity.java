package appeng.container;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import net.minecraftforge.common.util.ForgeDirection;

/** Small, side-effect-free checks used to validate containers anchored to cable parts. */
final class PartContainerValidity
{
	private PartContainerValidity()
	{
	}

	static boolean isPartInstalled(final IPart part, final IPartHost host, final ForgeDirection side)
	{
		return part != null && host != null && side != null && host.getPart(side) == part;
	}

	static boolean isCurrent(final boolean enforceSingleGui, final boolean sameHostTile,
			final boolean samePartInstalled)
	{
		return !enforceSingleGui || sameHostTile && samePartInstalled;
	}
}
