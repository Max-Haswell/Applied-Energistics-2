package appeng.util;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/** Validates that a container's tool remains in its original inventory slot. */
public final class ItemInventoryValidator
{
	public static final String NBT_KEY_ID = "appliedenergistics2:container_uid";

	private final ItemStack stack;
	private final Predicate<Item> itemValidator;
	private boolean itemInHotbar = true;
	private int slotIndex = -1;
	private int slotNumber = -1;

	public ItemInventoryValidator(ItemStack stack, Predicate<Item> itemValidator)
	{
		this.stack = stack;
		this.itemValidator = itemValidator;
		if (stack != null && (itemValidator == null || itemValidator.test(stack.getItem())))
		{
			NBTTagCompound nbt = stack.getTagCompound();
			if (nbt == null)
			{
				nbt = new NBTTagCompound();
				stack.setTagCompound(nbt);
			}
			if (!nbt.hasKey(NBT_KEY_ID) || nbt.getInteger(NBT_KEY_ID) == 0)
				nbt.setInteger(NBT_KEY_ID, ThreadLocalRandom.current().nextInt() | 1);
		}
	}

	public boolean canInteractWith(EntityPlayer player)
	{
		if (this.stack == null || player == null)
			return false;
		if (this.itemInHotbar && this.slotIndex >= 0 && this.slotIndex != player.inventory.currentItem)
			return false;
		if (this.slotIndex < 0)
			return true;
		ItemStack stackToCheck = player.inventory.getStackInSlot(this.slotIndex);
		return stackToCheck != null
				&& (this.itemValidator == null || this.itemValidator.test(stackToCheck.getItem()))
				&& isSameItemInventory(this.stack, stackToCheck);
	}

	public boolean canSlotClick(int slot, int button, int buttonType, EntityPlayer player)
	{
		if (player == null)
			return false;
		if (this.slotNumber >= 0 && slot == this.slotNumber)
			return false;
		if (buttonType == 2 && this.itemInHotbar && this.slotIndex >= 0 && button == this.slotIndex)
			return false;
		return this.canInteractWith(player);
	}

	public int getSlotNumber()
	{
		return this.slotNumber;
	}

	public void setSlotIndex(int slotIndex, boolean itemInHotbar)
	{
		this.slotIndex = slotIndex;
		this.itemInHotbar = itemInHotbar;
	}

	public boolean tryGetSlotNumberFromPlayerSlot(Slot slot)
	{
		if (this.slotIndex >= 0 && slot.inventory instanceof InventoryPlayer && slot.getSlotIndex() == this.slotIndex)
		{
			this.slotNumber = slot.slotNumber;
			return true;
		}
		return false;
	}

	private static boolean isSameItemInventory(ItemStack base, ItemStack comparison)
	{
		if (base == null || comparison == null || base.getItem() != comparison.getItem())
			return false;

		NBTTagCompound baseNbt = base.getTagCompound();
		NBTTagCompound comparisonNbt = comparison.getTagCompound();
		if (baseNbt == null || comparisonNbt == null || !baseNbt.hasKey(NBT_KEY_ID) || !comparisonNbt.hasKey(NBT_KEY_ID))
			return false;

		int baseId = baseNbt.getInteger(NBT_KEY_ID);
		return baseId != 0 && baseId == comparisonNbt.getInteger(NBT_KEY_ID);
	}
}
