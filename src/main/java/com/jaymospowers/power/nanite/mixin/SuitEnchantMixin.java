package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The suit's enchantments at work: wherever the game looks through what a player wears for enchantments (protection
 * from a hit, Thorns, Frost Walker and Soul Speed as you walk, a mob's armor dropping with Looting, and so on), an armor
 * slot the suit has built a nanite piece in has that piece there, carrying the suit's enchantments that work on it, and
 * an empty main hand that's the nano hand has the nano hand there (see SuitEnchants.piece). Only for that look: the slots
 * themselves stay empty. Looting's extra drops look at the main hand the same way, and Nanites at an enchanting table
 * are offered anything the suit can use.
 */
@Mixin(EnchantmentHelper.class)
public abstract class SuitEnchantMixin {
	@WrapOperation(
		method = "runIterationOnEquipment",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;")
	)
	private static ItemStack nanotech$suitPiece(final LivingEntity entity, final EquipmentSlot slot, final Operation<ItemStack> original) {
		final ItemStack worn = original.call(entity, slot);
		final ItemStack piece = SuitEnchants.piece(entity, slot);
		if (piece == null) {
			return worn;
		}
		if (worn.isEmpty()) {
			return piece;
		}
		// something that isn't armor is worn there (an elytra, a carved pumpkin), with the nanite piece under it: both count
		final ItemEnchantments.Mutable both = new ItemEnchantments.Mutable(worn.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : SuitEnchants.of(piece).entrySet()) {
			both.upgrade(entry.getKey(), entry.getIntValue());
		}
		final ItemStack copy = worn.copy();
		copy.set(DataComponents.ENCHANTMENTS, both.toImmutable());
		return copy;
	}
	/** Looting (and anything else asked for by level): the nano hand's, when your empty hand is the nano hand. */
	@com.llamalad7.mixinextras.injector.ModifyReturnValue(
		method = "getEnchantmentLevel(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/LivingEntity;)I", at = @At("RETURN"))
	private static int nanotech$handLevel(final int original, final Holder<Enchantment> enchantment, final LivingEntity entity) {
		if (!(entity instanceof net.minecraft.world.entity.player.Player player) || !enchantment.value().matchingSlot(EquipmentSlot.MAINHAND)) {
			return original;
		}
		final ItemStack hand = SuitEnchants.hand(player);
		return hand == null ? original : Math.max(original, EnchantmentHelper.getItemEnchantmentLevel(enchantment, hand));
	}

	/** An enchanting table offers Nanites anything the suit can use, whatever part of you it works on. */
	@org.spongepowered.asm.mixin.injection.Inject(method = "getAvailableEnchantmentResults", at = @At("HEAD"), cancellable = true)
	private static void nanotech$nanitesOffers(final int power, final ItemStack stack,
		final java.util.stream.Stream<Holder<Enchantment>> possible,
		final org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<java.util.List<net.minecraft.world.item.enchantment.EnchantmentInstance>> cir) {
		if (!stack.is(com.jaymospowers.power.nanite.item.NanoItems.NANITES)) {
			return;
		}
		final java.util.List<net.minecraft.world.item.enchantment.EnchantmentInstance> offers = new java.util.ArrayList<>();
		possible.filter(holder -> SuitEnchants.part(holder) != null).forEach(holder -> {
			final Enchantment enchantment = holder.value();
			for (int level = enchantment.getMaxLevel(); level >= enchantment.getMinLevel(); level--) {
				if (power >= enchantment.getMinCost(level) && power <= enchantment.getMaxCost(level)) {
					offers.add(new net.minecraft.world.item.enchantment.EnchantmentInstance(holder, level));
					break;
				}
			}
		});
		cir.setReturnValue(offers);
	}
}
