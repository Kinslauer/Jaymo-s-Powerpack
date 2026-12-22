package com.jaymospowers.power.nanite.mob;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;

/**
 * Nanite spawn eggs: the game's own spawn eggs, marked so what hatches is a nanite mob (see NaniteEggMixin). One for
 * every mob that can be one, in the Spawn Eggs tab after the plain ones.
 */
public final class NaniteEggs {
	private NaniteEggs() {
	}

	/** The mark on the egg (the item's custom data). */
	private static final String MARK = "jaymosnanites_nanite";

	public static void init() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> {
			for (ItemStack egg : all()) {
				output.accept(egg);
			}
		});
	}

	/** A nanite spawn egg for every mob that can be one. */
	public static List<ItemStack> all() {
		final List<ItemStack> eggs = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item instanceof SpawnEggItem && item != Swarms.NANITE_SWARM_SPAWN_EGG) {
				final ItemStack plain = new ItemStack(item);
				final EntityType<?> type = com.jaymospowers.power.nanite.Versions.eggType(plain);
				if (type != null && canHatchNanite(type)) {
					eggs.add(of(plain));
				}
			}
		}
		return eggs;
	}

	/** Not the bosses or the warden (they're meant to be what they are), nor a swarm (nanites already). */
	public static boolean canHatchNanite(final EntityType<?> type) {
		return type != EntityTypes.ENDER_DRAGON && type != EntityTypes.WITHER && type != EntityTypes.WARDEN && type != Swarms.NANITE_SWARM;
	}

	/** The nanite version of a spawn egg. */
	public static ItemStack of(final ItemStack plain) {
		final ItemStack egg = plain.copy();
		final CompoundTag tag = new CompoundTag();
		tag.putBoolean(MARK, true);
		egg.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		final EntityType<?> type = com.jaymospowers.power.nanite.Versions.eggType(plain);
		if (type != null) {
			egg.set(DataComponents.ITEM_NAME, NaniteAbilities.eggName(type.getDescription()));
		}
		egg.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return egg;
	}

	public static boolean isNanite(final ItemStack stack) {
		final CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(MARK, false);
	}
}
