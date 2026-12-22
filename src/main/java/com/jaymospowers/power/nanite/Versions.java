package com.jaymospowers.power.nanite;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** The few things Nanotech Body's code reads through one place because game versions name them differently (here 26.3). */
public final class Versions {
	private Versions() {
	}

	/** The sound of hitting this block (digging at it), if it has one. */
	public static @Nullable SoundEvent hitSound(final ServerLevel level, final BlockState state) {
		return state.getSoundType().getHitSound();
	}

	/** What a spawn egg hatches (the game moved where it says between versions). */
	public static net.minecraft.world.entity.@Nullable EntityType<?> eggType(final net.minecraft.world.item.ItemStack stack) {
		return net.minecraft.world.item.SpawnEggItem.getType(stack);
	}

	/** An item's properties, made a spawn egg for this kind of creature. */
	public static net.minecraft.world.item.Item.Properties spawnEgg(final net.minecraft.world.item.Item.Properties properties,
		final net.minecraft.world.entity.EntityType<?> type) {
		return properties.spawnEgg(type);
	}
}
