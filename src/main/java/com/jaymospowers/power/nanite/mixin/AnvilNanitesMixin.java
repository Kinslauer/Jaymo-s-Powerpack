package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An anvil enchants Nanites one at a time: a whole stack on the left gets no result (the game would otherwise enchant all
 * of them for the price of one). Renaming a stack still works. Nanites take every enchantment the suit can use (see
 * SuitEnchants.part), clashing ones too: which of those is on gets switched in the power wheel once they're absorbed.
 */
@Mixin(AnvilMenu.class)
public abstract class AnvilNanitesMixin extends ItemCombinerMenu {
	@Shadow
	@Final
	private DataSlot cost;

	private AnvilNanitesMixin(final MenuType<?> type, final int id, final Inventory inventory, final ContainerLevelAccess access,
		final ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}

	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
		method = "createResult",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/Enchantment;canEnchant(Lnet/minecraft/world/item/ItemStack;)Z")
	)
	private boolean nanotech$suitUses(final net.minecraft.world.item.enchantment.Enchantment enchantment, final ItemStack item,
		final com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original,
		@com.llamalad7.mixinextras.sugar.Local final net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> holder) {
		return item.is(NanoItems.NANITES) ? com.jaymospowers.power.nanite.form.SuitEnchants.part(holder) != null : original.call(enchantment, item);
	}

	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
		method = "createResult",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/Enchantment;areCompatible(Lnet/minecraft/core/Holder;Lnet/minecraft/core/Holder;)Z")
	)
	private boolean nanotech$clashingToo(final net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> a,
		final net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> b,
		final com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original) {
		return this.inputSlots.getItem(0).is(NanoItems.NANITES) || original.call(a, b);
	}

	@Inject(method = "createResult", at = @At("TAIL"))
	private void nanotech$oneAtATime(final CallbackInfo ci) {
		final ItemStack left = this.inputSlots.getItem(0);
		if (left.getCount() > 1 && left.is(NanoItems.NANITES) && !this.inputSlots.getItem(1).isEmpty()) {
			this.resultSlots.setItem(0, ItemStack.EMPTY);
			this.cost.set(0);
			return;
		}
		// one that clashes with one already on the nanites goes on switched off (the first one stays on)
		final ItemStack result = this.resultSlots.getItem(0);
		if (left.is(NanoItems.NANITES) && result.is(NanoItems.NANITES)) {
			final ItemStack right = this.inputSlots.getItem(1);
			final net.minecraft.world.item.enchantment.ItemEnchantments added = right.is(net.minecraft.world.item.Items.ENCHANTED_BOOK)
				? right.getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY)
				: com.jaymospowers.power.nanite.form.SuitEnchants.of(right);
			final java.util.List<net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment>> off = com.jaymospowers.power.nanite.form.SuitEnchants.offAfter(
				com.jaymospowers.power.nanite.form.SuitEnchants.of(left), com.jaymospowers.power.nanite.form.SuitEnchants.offOn(left), com.jaymospowers.power.nanite.form.SuitEnchants.of(result), added,
				com.jaymospowers.power.nanite.form.SuitEnchants.offOn(right));
			if (off.isEmpty()) {
				result.remove(NanoItems.SUIT_OFF);
			} else {
				result.set(NanoItems.SUIT_OFF, java.util.List.copyOf(off));
			}
		}
	}
}
