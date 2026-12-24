package com.jaymospowers.power.cryo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lying snow as Cryokinesis's store: the shards, the ice ball and the giant ball pull it up off the ground round you, and
 * come out bigger and cheaper for it. Only snow layers go, one layer of a block at a time, never a snow block (someone may
 * have built with it). Standing in snow, the power's waits also run a quarter faster. Where there's none, cold is made from
 * the air: dearer in a hot land, and much dearer where water boils away.
 */
final class CryoReserve {
	/** How far round the feet (blocks) snow is drawn from, and how far up and down. */
	static final int REACH = 4, DOWN = 2, UP = 1;
	/** Off a wait at the most, when all the snow a move can use was there. */
	static final float SOONER = 0.25F;
	/** In snow, one more tick comes off every wait each this many ticks. */
	static final int HASTE_EVERY = 4;
	/** A land this warm is hot; what the cold costs there, and where water boils away. */
	static final float HOT_TEMPERATURE = 1.0F, HOT_COST = 2.0F, BOILING_COST = 4.0F;

	private CryoReserve() {
	}

	/** Pulls up to {@code want} layers of snow off the ground round {@code player}; how many came. */
	static int draw(ServerPlayer player, int want) {
		if (want <= 0 || !player.mayBuild()) {
			return 0;
		}
		ServerLevel level = player.level();
		BlockPos feet = player.blockPosition();
		List<BlockPos> snow = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-REACH, -DOWN, -REACH), feet.offset(REACH, UP, REACH))) {
			if (level.getBlockState(pos).is(Blocks.SNOW) && pos.distSqr(feet) <= REACH * REACH + 1 && level.mayInteract(player, pos)) {
				snow.add(pos.immutable());
			}
		}
		// the deepest first, so it goes down evenly, then the nearest
		snow.sort(Comparator.<BlockPos>comparingInt(p -> -level.getBlockState(p).getValue(SnowLayerBlock.LAYERS)).thenComparingDouble(p -> p.distSqr(feet)));
		int got = 0;
		for (int i = 0; got < want && !snow.isEmpty(); i++) {
			BlockPos pos = snow.get(i % snow.size());
			BlockState state = level.getBlockState(pos);
			if (!state.is(Blocks.SNOW)) {
				snow.remove(pos);
				i = -1;
				continue;
			}
			int layers = state.getValue(SnowLayerBlock.LAYERS);
			level.setBlockAndUpdate(pos, layers > 1 ? state.setValue(SnowLayerBlock.LAYERS, layers - 1) : Blocks.AIR.defaultBlockState());
			got++;
			if (got <= 6) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.3,
					pos.getZ() + 0.5, 4, 0.3, 0.2, 0.3, 0.12);
			}
		}
		return got;
	}

	/** How many layers of snow lie near enough {@code player} to draw on. */
	static int lying(ServerPlayer player) {
		BlockPos feet = player.blockPosition();
		int layers = 0;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-REACH, -DOWN, -REACH), feet.offset(REACH, UP, REACH))) {
			BlockState state = player.level().getBlockState(pos);
			if (state.is(Blocks.SNOW) && pos.distSqr(feet) <= REACH * REACH + 1 && player.mayBuild() && player.level().mayInteract(player, pos)) {
				layers += state.getValue(SnowLayerBlock.LAYERS);
			}
		}
		return layers;
	}

	/** {@code ticks} of a wait, shorter by up to {@link #SOONER} for {@code share} (0 to 1) of the snow it could use. */
	static int wait(int ticks, float share) {
		return Math.round(ticks * (1.0F - SOONER * share));
	}

	/** Standing in or on snow. */
	static boolean inSnow(ServerPlayer player) {
		BlockState at = player.level().getBlockState(player.blockPosition());
		if (at.is(Blocks.SNOW) || at.is(Blocks.POWDER_SNOW)) {
			return true;
		}
		BlockState on = player.getBlockStateOn();
		return on.is(Blocks.SNOW) || on.is(Blocks.SNOW_BLOCK) || on.is(Blocks.POWDER_SNOW);
	}

	/** What cold made from the air costs where {@code player} stands, against a mild land. */
	static float landCost(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos pos = player.blockPosition();
		return level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos) ? BOILING_COST
			: level.getBiome(pos).value().getBaseTemperature() >= HOT_TEMPERATURE ? HOT_COST : 1.0F;
	}

	/** In snow the power's waits run a quarter faster. */
	static void tick(ServerPlayer player) {
		if (player.tickCount % HASTE_EVERY != 0) {
			return;
		}
		long now = player.level().getGameTime();
		CryoState state = CryoPower.state(player);
		boolean waiting = state.waiting(now), picks = CryoPicks.waiting(player);
		if (!waiting && !picks || !inSnow(player)) {
			return;
		}
		if (waiting) {
			CryoPower.set(player, state.hastened(now));
		}
		if (picks) {
			CryoPicks.hasten(player);
		}
	}
}
