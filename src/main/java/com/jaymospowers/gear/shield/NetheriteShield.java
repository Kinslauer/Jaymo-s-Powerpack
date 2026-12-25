package com.jaymospowers.gear.shield;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * The netherite shield, and the plain shield on the enchanting table, kept as items while the fight is rebuilt (Andy,
 * 2026-12-25). It blocks the vanilla way until shields come back on the new fight core.
 */
public final class NetheriteShield {
	public static final int NETHERITE_DURABILITY = 672, NETHERITE_ENCHANTABILITY = 15, SHIELD_ENCHANTABILITY = 10;
	public static final double NETHERITE_KNOCKBACK_RESISTANCE = 0.1;

	public static Item NETHERITE_SHIELD;

	private NetheriteShield() {
	}

	public static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("netherite_shield"));
		NETHERITE_SHIELD = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)
			.durability(NETHERITE_DURABILITY)
			.fireResistant()
			.enchantable(NETHERITE_ENCHANTABILITY)
			.repairable(Items.NETHERITE_INGOT)
			.equippableUnswappable(EquipmentSlot.OFFHAND)
			.attributes(ItemAttributeModifiers.builder().add(Attributes.KNOCKBACK_RESISTANCE,
				new AttributeModifier(JaymosPowers.id("netherite_shield"), NETHERITE_KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADD_VALUE),
				EquipmentSlotGroup.HAND).build())
			.delayedComponent(DataComponents.BLOCKS_ATTACKS, context -> new BlocksAttacks(0.0F, 1.0F,
				List.of(new BlocksAttacks.DamageReduction(90.0F, Optional.empty(), 0.0F, 1.0F)),
				new BlocksAttacks.ItemDamageFunction(3.0F, 1.0F, 1.0F),
				Optional.of(context.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
				Optional.of(SoundEvents.SHIELD_BLOCK),
				Optional.of(SoundEvents.SHIELD_BREAK)))
			.component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK)));
		// the plain shield goes on the enchanting table too (Pummelling and Barbed)
		DefaultItemComponentEvents.MODIFY.register(context -> context.modify(Items.SHIELD,
			(builder, lookup, item) -> builder.set(DataComponents.ENCHANTABLE, new net.minecraft.world.item.enchantment.Enchantable(SHIELD_ENCHANTABILITY))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.insertAfter(Items.SHIELD, NETHERITE_SHIELD));
	}

	/** A shield: anything that blocks attacks. */
	public static boolean isShield(net.minecraft.world.item.ItemStack stack) {
		return stack.has(DataComponents.BLOCKS_ATTACKS);
	}
}
