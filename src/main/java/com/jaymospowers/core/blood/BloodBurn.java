package com.jaymospowers.core.blood;

import com.jaymospowers.core.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where fire scrubs blood: a stain on or next to a fire, lava, a lit campfire or a burning furnace is burned away. The
 * server uses it for its lasting stains ({@link BloodTrail}), the client for the passing blood only it draws.
 */
public final class BloodBurn {
	private BloodBurn() {
	}

	/**
	 * Whether {@code body} is burning, or died by fire: its blood boils away before it shows. Dege (2026-12-21): "zombies i
	 * encounter during the day burning and bleeding, the blood burns up it should not be sputtering or visible at all in an
	 * inferno like that". No drop, spray, splat, smear or pour leaves a body this is true of.
	 */
	public static boolean burning(@Nullable Entity body) {
		if (body == null) {
			return false;
		}
		if (body.isOnFire()) {
			return true;
		}
		if (body instanceof LivingEntity living && living.isDeadOrDying()) {
			DamageSource last = living.getLastDamageSource();
			return last != null && last.is(DamageTypeTags.IS_FIRE);
		}
		return false;
	}

	/** Whether {@code pos}, the block above it, or any block beside it burns. */
	public static boolean near(Level level, BlockPos pos) {
		if (burns(level, pos) || burns(level, pos.above())) {
			return true;
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (burns(level, pos.relative(side))) {
				return true;
			}
		}
		return false;
	}

	private static boolean burns(Level level, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		return state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA) || CampfireBlock.isLitCampfire(state)
			|| state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
				&& state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
				&& (state.is(net.minecraft.world.level.block.Blocks.FURNACE) || state.is(net.minecraft.world.level.block.Blocks.BLAST_FURNACE)
					|| state.is(net.minecraft.world.level.block.Blocks.SMOKER));
	}
}
