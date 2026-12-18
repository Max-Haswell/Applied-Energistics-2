package appeng.util;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ItemInventoryValidatorTest
{
	@Test
	public void rejectsAnEmptyToolStack()
	{
		ItemInventoryValidator validator = new ItemInventoryValidator(null, null);

		assertFalse(validator.canInteractWith(null));
		assertFalse(validator.canSlotClick(0, 0, 0, null));
	}

	@Test
	public void rejectsInteractionWithoutAPlayer()
	{
		ItemInventoryValidator validator = new ItemInventoryValidator(new ItemStack(new Item()), null);

		assertFalse(validator.canInteractWith(null));
		assertFalse(validator.canSlotClick(0, 0, 0, null));
	}

	@Test
	public void usesANamespacedNonzeroIdWithoutOverwritingLegacyUidData()
	{
		ItemStack stack = new ItemStack(new Item());
		NBTTagCompound tag = new NBTTagCompound();
		tag.setString("UID", "foreign-data");
		stack.setTagCompound(tag);

		new ItemInventoryValidator(stack, null);

		assertEquals("foreign-data", tag.getString("UID"));
		assertTrue(tag.hasKey(ItemInventoryValidator.NBT_KEY_ID));
		assertTrue(tag.getInteger(ItemInventoryValidator.NBT_KEY_ID) != 0);
	}

	@Test
	public void replacesAnInvalidExistingIdentifier()
	{
		ItemStack stack = new ItemStack(new Item());
		NBTTagCompound tag = new NBTTagCompound();
		tag.setString(ItemInventoryValidator.NBT_KEY_ID, "wrong-type");
		stack.setTagCompound(tag);

		new ItemInventoryValidator(stack, null);

		assertTrue(tag.getInteger(ItemInventoryValidator.NBT_KEY_ID) != 0);
	}
}
