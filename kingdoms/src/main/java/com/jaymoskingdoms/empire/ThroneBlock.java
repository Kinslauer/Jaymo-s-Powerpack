package com.jaymoskingdoms.empire;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossRites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Empty Throne at the heart of the Ruined Capital's throne hall: with all three of the capital's pylons lit
 * ({@link PylonBlock}), a Dragon Heart offered on it wakes the {@link ThroneColossus} seven blocks before it, after a short
 * rite. One colossus at a time. It can't be broken. Ported from Celestial Ascent's {@code ThroneBlock} by lonitys (GNU GPL
 * v3; see {@code licenses/celestialascent/NOTICE}).
 */
public class ThroneBlock extends Block {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	/** The rite's length (ticks), how far before the throne the colossus wakes, and how far to look for a living one. */
	static final int RITE_TICKS = 60, WAKE_DISTANCE = 7;
	static final double PRESENT_RANGE = 64.0;
	private static final VoxelShape SHAPE = Shapes.or(Shapes.box(0, 0, 0, 1, 0.5, 1), Shapes.box(0, 0.5, 0.75, 1, 1, 1));

	public ThroneBlock(Block.Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (!stack.is(Empire.DRAGON_HEART)) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.empty_throne.hint").withColor(ThroneColossus.COLOR));
			return InteractionResult.CONSUME;
		}
		int lit = PylonBlock.litNear(server, pos);
		if (lit < PylonBlock.PYLONS && !player.hasInfiniteMaterials()) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.empty_throne.dark", lit, PylonBlock.PYLONS).withColor(ThroneColossus.COLOR));
			return InteractionResult.CONSUME;
		}
		if (!server.getEntitiesOfClass(ThroneColossus.class, new AABB(pos).inflate(PRESENT_RANGE), e -> e.isAlive()).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.storm_altar.present").withColor(ThroneColossus.COLOR));
			return InteractionResult.CONSUME;
		}
		if (!player.hasInfiniteMaterials()) {
			stack.shrink(1);
		}
		Vec3 c = Vec3.atCenterOf(pos);
		server.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 2.0F, 0.6F);
		for (int t = 0; t < RITE_TICKS; t += 4) {
			int tick = t;
			BossRites.later(server, t + 1, () -> server.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y + 1 + tick / 15.0, c.z, 30, 1.2, 0.6, 1.2, 0.08));
		}
		BossRites.later(server, RITE_TICKS, () -> {
			ThroneColossus boss = Empire.THRONE_COLOSSUS.create(server, EntitySpawnReason.MOB_SUMMONED);
			if (boss == null) {
				return;
			}
			Direction facing = state.getValue(FACING);
			BlockPos spawn = pos.relative(facing, WAKE_DISTANCE);
			boss.snapTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, facing.toYRot() + 180, 0);
			boss.setHome(pos);
			server.addFreshEntity(boss);
			Fx.blast(server, boss.position().add(0, 2, 0), 4.0F, ThroneColossus.COLOR);
			server.playSound(null, pos, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 3.0F, 0.5F);
		});
		return InteractionResult.CONSUME;
	}
}
