package com.jaymoskitchen.mill.machines;

import com.jaymoskitchen.BlockSfx;
import com.jaymoskitchen.compat.TrunkCompat;
import com.jaymoskitchen.mill.MachineRecipes;
import com.jaymoskitchen.tanning.Tanning;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The sawpit (Sable Trees' saw, MIT; our own code), a hand-worked bloody chopper: a trestle with a long two-handled saw
 * pointing the way it was placed ({@link #FACING}). Use it with an empty hand to pull the saw: {@link #STROKES} strokes
 * cut the log in front of it into planks (one more than the crafting table gives) and bark. That log may be a log block,
 * or a log of a fallen trunk lying there (Kingdoms' {@code TrunkSaw}), so a trunk is sawn up log by log where it fell.
 * Two players sawing the same pit together each count their own strokes, so it goes twice as fast.
 */
public class SawpitBlock extends Block {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	/** Strokes pulled on the log in front so far. */
	public static final int STROKES = 6;
	public static final IntegerProperty SAWN = IntegerProperty.create("sawn", 0, STROKES - 1);
	/** Ticks between one player's strokes. */
	static final int STROKE_GAP = 8;
	/** Hunger a stroke costs. */
	static final float STROKE_EXHAUSTION = 0.1F;
	/** Bark from a log that still has its bark on. */
	static final int SAWPIT_BARK = 1;

	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);
	private static final Map<Player, Long> LAST_STROKE = new WeakHashMap<>();

	public SawpitBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SAWN, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SAWN);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		long now = server.getGameTime();
		Long last = LAST_STROKE.get(player);
		if (last != null && now - last < STROKE_GAP && now >= last) {
			return InteractionResult.CONSUME;
		}
		BlockPos front = pos.relative(state.getValue(FACING));
		BlockState trunk = TrunkCompat.log(server, front, false);
		BlockState log = trunk != null ? trunk : server.getBlockState(front);
		if (!log.is(BlockTags.LOGS)) {
			server.playSound(null, pos, BlockSfx.hit(SoundEvents.WOOD), SoundSource.BLOCKS, 0.6F, 1.4F);
			return InteractionResult.CONSUME;
		}
		LAST_STROKE.put(player, now);
		player.causeFoodExhaustion(STROKE_EXHAUSTION);
		server.playSound(null, front, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 0.8F, 0.6F + server.getRandom().nextFloat() * 0.2F);
		server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, log), front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5,
			6, 0.25, 0.25, 0.25, 0.05);
		int sawn = state.getValue(SAWN) + 1;
		if (sawn < STROKES) {
			server.setBlock(pos, state.setValue(SAWN, sawn), Block.UPDATE_CLIENTS);
			return InteractionResult.CONSUME;
		}
		server.setBlock(pos, state.setValue(SAWN, 0), Block.UPDATE_CLIENTS);
		ItemStack planks = MachineRecipes.chop(new ItemStack(log.getBlock().asItem()), false);
		if (planks == null) {
			return InteractionResult.CONSUME;
		}
		if (trunk != null) {
			if (TrunkCompat.log(server, front, true) == null) {
				return InteractionResult.CONSUME;
			}
		} else {
			server.destroyBlock(front, false);
		}
		String name = BuiltInRegistries.BLOCK.getKey(log.getBlock()).getPath();
		server.playSound(null, front, BlockSfx.breakOf(SoundEvents.WOOD), SoundSource.BLOCKS, 1.0F, 0.8F);
		Block.popResource(server, pos.above(), planks);
		if (!name.startsWith("stripped_") && !name.contains("bamboo")) {
			Block.popResource(server, pos.above(), new ItemStack(Tanning.BARK, SAWPIT_BARK));
		}
		return InteractionResult.CONSUME;
	}
}
