package appeng.container;

import java.io.IOException;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

/** Reads client-supplied target-item NBT with a bounded allocation budget. */
final class PartialItemNbtReader
{
	static final long MAX_NBT_SIZE = 2_097_152L;

	private PartialItemNbtReader()
	{
	}

	static NBTTagCompound read(final byte[] compressedData) throws IOException
	{
		return CompressedStreamTools.func_152457_a(compressedData, new NBTSizeTracker(MAX_NBT_SIZE));
	}
}
