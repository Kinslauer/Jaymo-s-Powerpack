package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/**
 * The plate-built Octo Core (Andy's pick D2 from Adventurer's Harness, our own code): at the Rig Forge, a chestplate is
 * built into the Octo Core you wear, any that guards (iron, Kingdoms' plate and mail). The Core then guards as that
 * chestplate does instead of with its own plates (its armour and toughness are the chestplate's), and it's drawn so: the
 * chestplate over the body, the reactor showing through its front and the arms coming out through its back (client
 * RigSuit, RigOctoClient). Fitting one costs {@link RigForgeBlock#REFIT_POINTS} salvage points; another chestplate
 * swaps it, and Sneak + right click with a free hand takes it back out.
 */
public final class RigOctoPlate {
	/** On an Octo Core: the chestplate built into it. */
	public static DataComponentType<ItemStackTemplate> PLATE;

	private RigOctoPlate() {
	}

	static void init() {
		PLATE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_octo_plate"),
			DataComponentType.<ItemStackTemplate>builder().persistent(ItemStackTemplate.CODEC).networkSynchronized(ItemStackTemplate.STREAM_CODEC).build());
	}

	/** Whether {@code stack} is a chestplate that guards (worn in the chest slot, with armour), and isn't a Rig piece. */
	public static boolean plateable(ItemStack stack) {
		if (stack.isEmpty() || stack.getItem() instanceof RigItem) {
			return false;
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
		return equippable != null && equippable.slot() == EquipmentSlot.CHEST && modifiers != null
			&& modifiers.compute(Attributes.ARMOR, 0.0, EquipmentSlot.CHEST) > 0.0;
	}

	/** The chestplate built into {@code core}, or empty. */
	public static ItemStack plate(ItemStack core) {
		if (PLATE == null || !RigOcto.is(core)) {
			return ItemStack.EMPTY;
		}
		ItemStackTemplate plate = core.get(PLATE);
		return plate == null ? ItemStack.EMPTY : plate.create();
	}

	/** Whether {@code core} has a chestplate built in. */
	public static boolean plated(ItemStack core) {
		return PLATE != null && RigOcto.is(core) && core.has(PLATE);
	}

	/** Builds {@code plate} into {@code core} (or, with null, takes it out): its guard instead of the Core's own. Returns what was there. */
	static ItemStack set(ItemStack core, @Nullable ItemStack plate) {
		ItemStack was = plate(core);
		if (plate == null || plate.isEmpty()) {
			core.remove(PLATE);
			core.set(DataComponents.ATTRIBUTE_MODIFIERS, core.getItem().components().get(DataComponents.ATTRIBUTE_MODIFIERS));
		} else {
			core.set(PLATE, ItemStackTemplate.fromNonEmptyStack(plate.copyWithCount(1)));
			core.set(DataComponents.ATTRIBUTE_MODIFIERS, plate.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY));
		}
		return was;
	}

	/**
	 * At the Forge (RigForgeBlock): a chestplate in hand while wearing an Octo Core in the chest slot is built into it, or
	 * with Sneak and a free hand the one built in comes back out. False when it isn't this.
	 */
	static boolean work(ServerPlayer player, ItemStack held, RigForgeEntity forge, BlockPos pos) {
		ItemStack core = player.getItemBySlot(EquipmentSlot.CHEST);
		if (!RigOcto.is(core)) {
			return false;
		}
		if (held.isEmpty() && player.isShiftKeyDown() && plated(core)) {
			ItemStack was = set(core, null);
			player.getInventory().placeItemBackInInventory(was, net.minecraft.util.Prediction.SERVER_ONLY);
			player.level().playSound(null, pos, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 1.0F, 0.8F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.unplated", was.getHoverName()));
			return true;
		}
		if (!plateable(held)) {
			return false;
		}
		if (!player.isCreative() && RigForgeBlock.points(player) + forge.fed() < RigForgeBlock.REFIT_POINTS) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.rig_forge.refit_missing", RigForgeBlock.REFIT_POINTS)
				.withStyle(ChatFormatting.RED));
			return true;
		}
		if (!player.isCreative()) {
			RigForgeBlock.spendPoints(player, forge, RigForgeBlock.REFIT_POINTS);
		}
		ItemStack plate = held.split(1);
		ItemStack was = set(core, plate);
		if (!was.isEmpty()) {
			player.getInventory().placeItemBackInInventory(was, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.plated", plate.getHoverName()));
		return true;
	}
}
