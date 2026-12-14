package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Obsidian Altar at the heart of the Obsidilith's arena (Bosses of Mass Destruction's {@code ObsidilithSummonBlock};
 * LGPL-3.0, miyo6032): an end portal frame of its own. Set an eye of ender in it and, five seconds later, the altar is
 * gone and the Obsidilith stands in its place.
 */
public final class ObsidilithFrameBlock extends Block {
	public static final MapCodec<ObsidilithFrameBlock> CODEC = simpleCodec(ObsidilithFrameBlock::new);
	public static final BooleanProperty EYE = BlockStateProperties.EYE;
	static final VoxelShape FRAME = Block.box(0, 0, 0, 16, 13, 16);
	static final VoxelShape WITH_EYE = Shapes.or(FRAME, Block.box(4, 13, 4, 12, 16, 12));
	/** How long after the eye is set the Obsidilith comes (ticks). */
	static final int SUMMON_DELAY = 100;

	public ObsidilithFrameBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(EYE, false));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(EYE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(EYE, false);
	}

	@Override
	protected boolean useShapeForLightOcclusion(BlockState state) {
		return true;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(EYE) ? WITH_EYE : FRAME;
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
		return state.getValue(EYE) ? 15 : 0;
	}

	/** An eye of ender used on the altar (the old mod hooked the eye's own use): sets it, and calls the Obsidilith. */
	static InteractionResult eyeUsed(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		ItemStack stack = player.getItemInHand(hand);
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (!stack.is(Items.ENDER_EYE) || !state.is(EndArena.FRAME) || state.getValue(EYE)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			server.setBlock(pos, state.setValue(EYE, true), 2);
			stack.consume(1, player);
			server.levelEvent(LevelEvent.END_PORTAL_FRAME_FILL, pos, 0);
			Vec3 center = Vec3.atBottomCenterOf(pos).add(0, 1.5, 0);
			Events events = Events.of(server);
			events.add(0, SUMMON_DELAY - 20, () -> {
				Vec3 p = center.add(BomdMath.randVec(server.getRandom()).scale(2.0));
				server.sendParticles(Fx.rune(Obsidilith.RUNE, 0.6F), p.x, p.y, p.z, 0, 0.0, -0.03, 0.0, 1.0);
			}, () -> false);
			events.add(SUMMON_DELAY, () -> summon(server, pos));
		}
		return InteractionResult.SUCCESS;
	}

	/** Brings the Obsidilith in place of the altar at {@code pos}. */
	public static Obsidilith summon(ServerLevel level, BlockPos pos) {
		level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		Obsidilith boss = EndArena.OBSIDILITH.create(level, EntitySpawnReason.EVENT);
		if (boss != null) {
			boss.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
			level.addFreshEntity(boss);
		}
		return boss;
	}
}
