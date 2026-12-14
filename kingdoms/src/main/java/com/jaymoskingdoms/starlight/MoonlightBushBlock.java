package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The moonlight bush, as upstream's: in light it now and then bears lunar berries (and glows while it does); bone meal
 * makes it bear at once; picking takes the berries off. Fireflies drift about it (upstream's stardust motes are its own
 * particle, not ported).
 */
public class MoonlightBushBlock extends StarlightPlantBlock implements BonemealableBlock {
	public static final BooleanProperty BERRIES = BooleanProperty.create("berries");
	/** Upstream's outline height, the odds of bearing on a random tick, and the light it needs to bear. */
	static final int HEIGHT = 11, BEAR_ODDS = 15, BEAR_LIGHT = 9, LIGHT = 15;

	public MoonlightBushBlock(BlockBehaviour.Properties properties) {
		super(HEIGHT, false, properties);
		this.registerDefaultState(this.defaultBlockState().setValue(BERRIES, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BERRIES);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return !state.getValue(BERRIES);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!state.getValue(BERRIES) && random.nextInt(BEAR_ODDS) == 0 && level.getRawBrightness(pos.above(), 0) >= BEAR_LIGHT) {
			level.setBlockAndUpdate(pos, state.setValue(BERRIES, true));
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!state.getValue(BERRIES)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel) {
			popResource(level, pos, new ItemStack(Starlight.LUNAR_BERRIES));
			level.setBlockAndUpdate(pos, state.setValue(BERRIES, false));
			level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 0.8F + level.getRandom().nextFloat() * 0.4F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
		return !state.getValue(BERRIES);
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		level.setBlockAndUpdate(pos, state.setValue(BERRIES, true));
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(4) == 0) {
			level.addParticle(ParticleTypes.FIREFLY, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(),
				0.0, 0.0, 0.0);
		}
	}
}
