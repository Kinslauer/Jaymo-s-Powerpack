package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Void Blossom's healing blossom (Bosses of Mass Destruction's {@code VoidBlossomBlock}, "Void Blossom"; LGPL-3.0,
 * miyo6032): a glowing flower on the ground that, every few seconds, sends a stream of light to each Void Blossom within
 * forty blocks and mends it, though never past the quarter of its health it last fell below. Breaking it (it breaks at a
 * touch) withers the bramble walls round it.
 */
public final class HealingBlossomBlock extends Block {
	/** How often it heals (ticks), how long its light takes to arrive, how much it mends, how far it reaches (blocks). */
	static final int EVERY = 64, ARRIVES = 16;
	static final float HEAL = 10.0F;
	static final double REACH = 40.0, REACH_UP = 20.0;
	private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 3.0, 14.0);

	public HealingBlossomBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (!oldState.is(this)) {
			level.scheduleTick(pos, this, 1);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.scheduleTick(pos, this, EVERY);
		Vec3 from = Vec3.atCenterOf(pos);
		for (VoidBlossom boss : level.getEntitiesOfClass(VoidBlossom.class, new AABB(pos).inflate(REACH, REACH_UP, REACH), VoidBlossom::isAlive)) {
			Vec3 to = boss.position().add(0.0, 5.0, 0.0);
			Events events = Events.of(level);
			int[] step = {0};
			events.add(0, ARRIVES, () -> {
				Vec3 at = from.add(to.subtract(from).scale(step[0]++ / (double) ARRIVES));
				level.sendParticles(Fx.mote(VoidBlossom.PINK, 0.4F), at.x, at.y, at.z, 2, 0.15, 0.15, 0.15, 0.0);
			}, () -> false);
			events.add(ARRIVES, () -> BomdMath.cappedHeal(boss, VoidBlossom.STAGES, HEAL));
		}
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return Block.canSupportCenter(level, pos.below(), Direction.UP) && !level.getFluidState(pos).is(FluidTags.WATER);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		if (direction == Direction.DOWN && !this.canSurvive(state, level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		// the brambles round it wither, the top first
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				for (int y = -1; y <= 1; y++) {
					BlockPos p = pos.offset(x, y, z);
					if ((x != 0 || z != 0) && level.getBlockState(p).is(VoidCavern.VINE_WALL)) {
						level.scheduleTick(p, VoidCavern.VINE_WALL, (2 - y) * 20 + level.getRandom().nextInt(20));
					}
				}
			}
		}
		Vec3 at = Vec3.atCenterOf(pos);
		level.sendParticles(Fx.spark(VoidBlossom.PURPLE, 0.4F), at.x, at.y - 0.3, at.z, 12, 0.3, 0.05, 0.3, 0.05);
	}
}
