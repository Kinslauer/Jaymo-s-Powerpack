package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.disasters.Disasters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;

/**
 * A log burnt to coal (Andy, 2026-11-30: burning trees "can burn on the ground and instead of disappearing they should
 * turn to coal"): black as a block of coal, burns no more, and gives one coal. It's one of the game's logs, so a fallen
 * tree of it ({@link FallingTree}, {@link SettledTrees}) is chopped, shoved and settled as one of wood is.
 */
public final class CharredLog {
	public static Block BLOCK;
	/** A charred log coming down crumbles to ash this often (1 in this many), instead of landing whole. */
	static final int ASH_ONE_IN = 3;
	/** Ash looks this far down (blocks) for ground to settle on; with none in reach it blows away. */
	static final int ASH_FALLS = 24;
	/** The deepest ash grows (layers) from crumbled logs heaping on one spot. */
	static final int ASH_DEEPEST = 3;

	private CharredLog() {
	}

	public static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("charred_log"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new RotatedPillarBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_BLACK)
			.strength(1.5F)
			.sound(SoundType.WOOD)
			.setId(key)));
	}

	/** What {@code log} burns to: charred, its grain the same way. */
	static BlockState of(BlockState log) {
		BlockState charred = BLOCK.defaultBlockState();
		return log.hasProperty(BlockStateProperties.AXIS)
			? charred.setValue(BlockStateProperties.AXIS, log.getValue(BlockStateProperties.AXIS)) : charred;
	}

	/** Whether a charred log coming down crumbles to ash rather than landing whole ({@link #ASH_ONE_IN}). */
	static boolean crumbles(ServerLevel level) {
		return level.getRandom().nextInt(ASH_ONE_IN) == 0;
	}

	/**
	 * Andy (2026-12-01, a burnt-out tree's charred logs hanging in the air): "Charred logs should fall to the ground ...
	 * with a chance to break into ash". The charred log at {@code at} (in the world or not) crumbles: a puff of ash and
	 * soot, and a thin drift of ash on the ground below it. The log must already be gone from {@code at}.
	 */
	static void crumble(ServerLevel level, BlockPos at) {
		var random = level.getRandom();
		double x = at.getX() + 0.5, y = at.getY() + 0.5, z = at.getZ() + 0.5;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, BLOCK.defaultBlockState()), x, y, z, 12, 0.3, 0.3, 0.3, 0.05);
		level.sendParticles(ParticleTypes.ASH, x, y, z, 20, 0.4, 0.4, 0.4, 0.02);
		level.sendParticles(ParticleTypes.SMOKE, x, y, z, 4, 0.3, 0.3, 0.3, 0.01);
		level.playSound(null, at, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 0.7F, 0.6F + random.nextFloat() * 0.3F);
		// (it settles where it would land: down through air, fire and plants to the first thing it can lie on)
		BlockPos.MutableBlockPos pos = at.mutable();
		for (int i = 0; i < ASH_FALLS && pos.getY() > level.getMinY(); i++) {
			BlockState below = level.getBlockState(pos.below());
			if (!below.canBeReplaced() || !below.getFluidState().isEmpty() || below.is(Disasters.ASH_LAYER)) {
				break;
			}
			pos.move(0, -1, 0);
		}
		BlockState here = level.getBlockState(pos), under = level.getBlockState(pos.below());
		if (under.is(Disasters.ASH_LAYER)) {
			int layers = under.getValue(SnowLayerBlock.LAYERS);
			if (layers < ASH_DEEPEST) {
				level.setBlockAndUpdate(pos.below(), under.setValue(SnowLayerBlock.LAYERS, layers + 1));
			}
			return;
		}
		BlockState ash = Disasters.ASH_LAYER.defaultBlockState();
		if ((here.isAir() || here.canBeReplaced() && !here.is(Disasters.ASH_LAYER)) && here.getFluidState().isEmpty() && ash.canSurvive(level, pos)) {
			level.setBlockAndUpdate(pos, ash);
		}
	}
}
