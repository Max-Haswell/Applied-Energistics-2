package appeng.integration.eventhelper;

import cpw.mods.fml.common.Mod;

/**
 * Declares EventHelper as a server-artifact dependency. The wildcard remote
 * version permits clients to use the separate client artifact without this
 * server-only integration module.
 */
@Mod(
		modid = "ae2_eventhelper_integration",
		name = "Applied Energistics 2 EventHelper Integration",
		version = "1.0.0",
		dependencies = "required-after:EventHelper;",
		acceptableRemoteVersions = "*"
)
public final class EventHelperRequiredMod
{
}
