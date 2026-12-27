package com.jaymoskingdoms;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Something held in a free off hand only to be seen, never had: a bandage in the hands of one tending the downed (Andy's
 * pick r4, 2026-12-18: "A tender works with bandages in hand"), or a drink at their lips ({@link PackWater}). Marked {@link #PROP}, it's taken away when the work stops,
 * and wiped from anyone who loads or dies still holding it, so none is ever dropped or kept.
 */
final class HandProps {
	/** The mark on a prop. */
	static final String PROP = "jaymoskingdoms_prop";
	/** The bandage a realm's (or a town's) tender holds, and a camp's rag. */
	static final String LINEN = "jaymospowers:linen_bandage", RAG = "jaymospowers:rag";

	private HandProps() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m) {
				drop(m);
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof Mob m) {
				drop(m);
			}
			return true;
		});
	}

	/** {@code mob} holds a prop of item {@code id} in its off hand, if that hand is free and the item exists. */
	static void hold(Mob mob, String id) {
		Identifier key = Identifier.tryParse(id);
		Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		if (item != null) {
			hold(mob, new ItemStack(item));
		}
	}

	/** {@code mob} holds {@code prop} (a copy, made a prop here) in its off hand; false if that hand isn't free. */
	static boolean hold(Mob mob, ItemStack prop) {
		if (!mob.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
			return false;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, prop, tag -> tag.putBoolean(PROP, true));
		mob.setItemSlot(EquipmentSlot.OFFHAND, prop);
		return true;
	}

	/** {@code mob} puts away a prop it holds (anything real in its hands stays). */
	static void drop(LivingEntity mob) {
		if (prop(mob.getItemBySlot(EquipmentSlot.OFFHAND))) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
	}

	static boolean prop(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(PROP, false);
	}
}
