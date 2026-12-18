package appeng.util;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import static org.junit.Assert.assertFalse;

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
}
