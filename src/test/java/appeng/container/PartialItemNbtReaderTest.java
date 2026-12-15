package appeng.container;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PartialItemNbtReaderTest
{
	@Test
	public void readsNbtWithinTheAllocationBudget() throws Exception
	{
		final NBTTagCompound input = new NBTTagCompound();
		input.setString("name", "test item");

		final NBTTagCompound decoded = PartialItemNbtReader.read(CompressedStreamTools.compress(input));

		assertEquals("test item", decoded.getString("name"));
	}

	@Test(expected = RuntimeException.class)
	public void rejectsNbtThatExceedsTheAllocationBudget() throws Exception
	{
		final NBTTagCompound input = new NBTTagCompound();
		input.setByteArray("payload", new byte[(int) PartialItemNbtReader.MAX_NBT_SIZE + 1]);

		PartialItemNbtReader.read(CompressedStreamTools.compress(input));
	}
}
