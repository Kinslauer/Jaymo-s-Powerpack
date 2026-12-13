package com.jaymoskitchen.cooking;

import com.jaymoskitchen.stomach.RawFood;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dege (2026-12-13), with corpse eating taken out: "maybe allow for throwing fish on a fire". Raw meat or fish
 * ({@link RawFood#RAW_MEATS}) thrown onto a lit campfire or into a fire doesn't burn up: it sizzles there and, after
 * {@link #COOK_TICKS}, turns into what a campfire makes of it and hops off the flames to land beside them. The whole
 * stack cooks at once; taken off the fire before that, it starts over. Only the plain campfire result: no quality, as
 * a dish from the grill would have ({@link Grill}). Driven from {@code mixin/ItemEntityFireMixin}.
 */
public final class FireToss {
	/** How long a raw piece lies on the fire before it's cooked (a campfire's own slot takes 30 s). */
	public static final int COOK_TICKS = 20 * 20;
	/** Smoke and a sizzle this often while it cooks. */
	static final int SIZZLE_EVERY = 10;

	private FireToss() {
	}

	/** Whether {@code item} lies on a lit campfire or in fire (the block it's in, or the one under it). */
	public static boolean onFire(ServerLevel level, ItemEntity item) {
		BlockPos pos = item.blockPosition();
		return burning(level.getBlockState(pos)) || burning(level.getBlockState(pos.below()));
	}

	private static boolean burning(BlockState state) {
		return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) && CampfireBlock.isLitCampfire(state);
	}

	/** Raw meat or fish a campfire cooks into something (empty: it doesn't cook, or isn't raw meat). */
	public static ItemStack cooked(ServerLevel level, ItemStack raw) {
		if (raw.isEmpty() || !raw.is(RawFood.RAW_MEATS)) {
			return ItemStack.EMPTY;
		}
		ItemStack one = raw.copyWithCount(1);
		return level.recipeAccess().getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(one), level)
			.map(recipe -> recipe.value().assemble(new SingleRecipeInput(one)))
			.filter(result -> !result.isEmpty())
			.map(result -> result.copyWithCount(Math.min(result.getMaxStackSize(), result.getCount() * raw.getCount())))
			.orElse(ItemStack.EMPTY);
	}

	/**
	 * One tick of {@code item} that has lain on the fire for {@code ticks} (counted by the mixin): smoke while it cooks;
	 * at {@link #COOK_TICKS} it's swapped for the cooked food and hops clear of the flames. Returns true once cooked.
	 */
	public static boolean cook(ServerLevel level, ItemEntity item, int ticks) {
		if (ticks % SIZZLE_EVERY == 0) {
			level.sendParticles(ParticleTypes.SMOKE, item.getX(), item.getY() + 0.2, item.getZ(), 2, 0.08, 0.05, 0.08, 0.01);
			if (item.getRandom().nextInt(3) == 0) {
				level.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.6F,
					1.4F + item.getRandom().nextFloat() * 0.3F);
			}
		}
		if (ticks < COOK_TICKS) {
			return false;
		}
		ItemStack done = cooked(level, item.getItem());
		if (done.isEmpty()) {
			return false;
		}
		item.setItem(done);
		// off the flames, a hop to one side so it isn't left lying in them
		double angle = item.getRandom().nextDouble() * Math.PI * 2.0;
		item.setDeltaMovement(Math.cos(angle) * 0.2, 0.35, Math.sin(angle) * 0.2);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, item.getX(), item.getY() + 0.3, item.getZ(), 1, 0.05, 0.05, 0.05, 0.01);
		level.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 1.6F);
		return true;
	}
}
