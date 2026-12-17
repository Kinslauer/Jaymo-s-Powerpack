package com.jaymoskitchen.olive;

import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.season.Season;
import com.jaymoskitchen.season.Seasons;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;

/**
 * An olive tree's leaves, which bear its fruit (k7, C1). Sympathy: an olive sets its fruit in summer and it ripens from
 * green to black through autumn; it is picked by hand, and what nobody picks falls in winter. Where the land has no
 * seasons (the savanna, the tropics) a tree is always somewhere in that round.
 * <ul>
 * <li>{@link #FRUIT}: 0 bare, 1 green olives, 2 ripe. Only a tree's own leaves bear (not leaves a player placed, and not
 * leaves cut off from their tree).</li>
 * <li>Picked by hand: ripe leaves give {@link #RIPE_PICK} olives, green ones {@link #GREEN_PICK}. Breaking fruiting leaves
 * drops the same (the loot table).</li>
 * <li>Feedback: ripe olives left on the tree fall in winter, and now and then one takes root nearby as a sapling, so an
 * untended grove slowly spreads; a picked one doesn't, so the grove you tend stays where you planted it.</li>
 * </ul>
 */
public class OliveLeavesBlock extends TintedParticleLeavesBlock {
	// ===== the knobs ================================================================================================
	/** Olives picked from ripe leaves and from green ones. */
	public static final int RIPE_PICK = 2, GREEN_PICK = 1;
	/** One in this many random ticks of a bearing season sets fruit (summer) or ripens it (autumn). */
	static final int SET_ODDS = 6, RIPEN_ODDS = 5;
	/** Without seasons: one in this many random ticks moves the fruit on a step. */
	static final int SEASONLESS_ODDS = 12;
	/** A ripe olive that falls takes root this rarely, this far out from the leaves at most. */
	static final int ROOT_ODDS = 60, ROOT_REACH = 4;
	/** Below this light a leaf doesn't set fruit. */
	static final int FRUIT_LIGHT = 9;
	// ================================================================================================================

	public static final IntegerProperty FRUIT = IntegerProperty.create("fruit", 0, 2);

	public OliveLeavesBlock(Properties properties) {
		super(0.01F, properties);
		this.registerDefaultState(this.defaultBlockState().setValue(FRUIT, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FRUIT);
	}

	/** Whether these leaves are a tree's own and still joined to it, so they can bear. */
	static boolean bears(BlockState state) {
		return !state.getValue(PERSISTENT) && state.getValue(DISTANCE) < DECAY_DISTANCE;
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (this.decaying(state)) {
			super.randomTick(state, level, pos, random);
			return;
		}
		if (!bears(state)) {
			return;
		}
		int fruit = state.getValue(FRUIT);
		if (!Seasons.temperate(level.getBiome(pos).value().getBaseTemperature())) {
			if (random.nextInt(SEASONLESS_ODDS) == 0) {
				if (fruit == 2) {
					fall(state, level, pos, random);
				} else if (fruit == 1 || level.getRawBrightness(pos.above(), 0) >= FRUIT_LIGHT) {
					level.setBlock(pos, state.setValue(FRUIT, fruit + 1), Block.UPDATE_CLIENTS);
				}
			}
			return;
		}
		Season season = Seasons.of(level);
		if (fruit == 0 && season == Season.SUMMER && random.nextInt(SET_ODDS) == 0 && level.getRawBrightness(pos.above(), 0) >= FRUIT_LIGHT) {
			level.setBlock(pos, state.setValue(FRUIT, 1), Block.UPDATE_CLIENTS);
		} else if (fruit == 1 && season == Season.AUTUMN && random.nextInt(RIPEN_ODDS) == 0) {
			level.setBlock(pos, state.setValue(FRUIT, 2), Block.UPDATE_CLIENTS);
		} else if (fruit > 0 && (season == Season.WINTER || season == Season.SPRING)) {
			// unpicked: it drops off (green ones that never ripened shrivel)
			if (fruit == 2) {
				fall(state, level, pos, random);
			} else {
				level.setBlock(pos, state.setValue(FRUIT, 0), Block.UPDATE_CLIENTS);
			}
		}
	}

	/** Ripe olives drop off the tree; now and then one takes root below it. */
	private static void fall(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.setBlock(pos, state.setValue(FRUIT, 0), Block.UPDATE_CLIENTS);
		if (random.nextInt(ROOT_ODDS) != 0) {
			return;
		}
		int x = pos.getX() + random.nextInt(ROOT_REACH * 2 + 1) - ROOT_REACH, z = pos.getZ() + random.nextInt(ROOT_REACH * 2 + 1) - ROOT_REACH;
		if (!Loaded.made(level, x, z)) {
			return;
		}
		BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
		BlockState sapling = Olives.OLIVE_SAPLING.defaultBlockState();
		if (Math.abs(at.getY() - pos.getY()) < 12 && level.getBlockState(at).isAir() && level.getBlockState(at.below()).is(BlockTags.DIRT)
			&& sapling.canSurvive(level, at)) {
			level.setBlock(at, sapling, Block.UPDATE_ALL);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		int fruit = state.getValue(FRUIT);
		if (fruit == 0) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			popResource(level, pos.relative(hit.getDirection()), new ItemStack(Olives.OLIVE, fruit == 2 ? RIPE_PICK : GREEN_PICK));
			level.setBlock(pos, state.setValue(FRUIT, 0), Block.UPDATE_CLIENTS);
			level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.3F);
			server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
				4, 0.3, 0.3, 0.3, 0.001D);
		}
		return InteractionResult.SUCCESS;
	}
}
