package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;

/**
 * Essence (their IHasEssence): a sword that must strike to gather it before it looses its magic. {@code soul_essence} is how
 * much it holds; {@code soul_charged} marks one that's full, and its look brightens (its item model's condition).
 */
public final class Essence {
	public static DataComponentType<Integer> SOUL_ESSENCE;
	public static DataComponentType<Unit> SOUL_CHARGED;

	private Essence() {
	}

	static void init() {
		SOUL_ESSENCE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("soul_essence"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		SOUL_CHARGED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("soul_charged"),
			DataComponentType.<Unit>builder().persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC).build());
	}

	/** How much essence the blade holds. */
	static int of(ItemStack stack) {
		return stack.getOrDefault(SOUL_ESSENCE, 0);
	}

	/** Adds {@code amount}, up to {@code full}; marks it charged once full. */
	static void add(ItemStack stack, int amount, int full) {
		int now = Math.min(full, of(stack) + amount);
		stack.set(SOUL_ESSENCE, now);
		if (now >= full) {
			stack.set(SOUL_CHARGED, Unit.INSTANCE);
		}
	}

	/** Spends all of it. */
	static void spend(ItemStack stack) {
		stack.remove(SOUL_ESSENCE);
		stack.remove(SOUL_CHARGED);
	}
}
