package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** The cassowary's one green egg, set down out of a nest: it hatches all the same, unless somebody lands on it. */
public class CassowaryEgg extends Block {
	public static final IntegerProperty HATCH = BlockStateProperties.HATCH;
	private static final VoxelShape SHAPE = Block.box(4.0, 0.0, 4.0, 12.0, 10.0, 12.0);

	public CassowaryEgg(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(HATCH, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HATCH);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double distance) {
		if (level instanceof ServerLevel server && entity instanceof LivingEntity && !(entity instanceof Cassowary)
			&& level.getRandom().nextInt(EagleEggBlock.LANDED_ON) == 0 && (entity instanceof Player || server.getGameRules().get(GameRules.MOB_GRIEFING))) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_BREAK, SoundSource.BLOCKS, 0.7F, 0.7F + level.getRandom().nextFloat() * 0.2F);
			level.destroyBlock(pos, false);
			Cassowary.robbed(server, pos, (LivingEntity) entity);
		}
		super.fallOn(level, state, pos, entity, distance);
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
		super.playerDestroy(level, player, pos, state, entity, tool);
		Cassowary.robbed(level, pos, player);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(EagleNest.HATCH_ODDS) != 0) {
			return;
		}
		int step = state.getValue(HATCH);
		if (step < 2) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.7F, 0.7F + random.nextFloat() * 0.2F);
			level.setBlock(pos, state.setValue(HATCH, step + 1), Block.UPDATE_CLIENTS);
			return;
		}
		level.removeBlock(pos, false);
		hatch(level, pos, 0.0, null, random);
	}

	/** One opens at {@code pos}, {@code up} over its floor. Its nest is {@code nest}, if it's in one. */
	static void hatch(ServerLevel level, BlockPos pos, double up, @Nullable BlockPos nest, RandomSource random) {
		level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 0.7F, 0.7F + random.nextFloat() * 0.2F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, PrimalCassowary.EGG.defaultBlockState()), pos.getX() + 0.5, pos.getY() + up + 0.3,
			pos.getZ() + 0.5, 12, 0.2, 0.15, 0.2, 0.05);
		Cassowary chick = PrimalCassowary.CASSOWARY.create(level, EntitySpawnReason.BREEDING);
		if (chick != null) {
			chick.setBaby(true);
			chick.coat(level.getBiome(pos));
			chick.nest(nest);
			chick.snapTo(pos.getX() + 0.5, pos.getY() + up, pos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			level.addFreshEntity(chick);
		}
	}
}
