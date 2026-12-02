package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The storm shrine's altar (on the high peaks, {@code worldgen/structure/storm_shrine}): a storm sigil laid on it begins a
 * short rite, a ring of sparks drawing in and rising, and then the {@link StormTitan} wakes a few blocks off, facing whoever
 * laid it. One titan at a time near the altar, and the altar rests ten minutes between summonings. It can't be broken.
 * Ported from Celestial Ascent's {@code AltarBlock} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE});
 * its model is the source's whole altar, crystal and all, held still (the original floats and turns its crystal).
 */
public class StormAltarBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	/** Ticks between summonings at one altar, and the rite's length. */
	public static final int COOLDOWN_TICKS = 12000, RITE_TICKS = 60;
	/** No second titan while one lives within this many blocks of the altar. */
	static final double PRESENT_RANGE = 64.0;
	/** The titan wakes this far from the altar, away from whoever laid the sigil. */
	static final double WAKE_DISTANCE = 7.0;
	private static final VoxelShape SHAPE = Shapes.or(Shapes.box(0, 0, 0, 1, 0.25, 1), Shapes.box(0.1875, 0.25, 0.1875, 0.8125, 0.75, 0.8125),
		Shapes.box(0.0625, 0.75, 0.0625, 0.9375, 0.9375, 0.9375));

	public StormAltarBlock(Block.Properties properties) {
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
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Altar(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Titans.ALTAR_ENTITY, (l, p, s, altar) -> altar.serverTick((ServerLevel)l));
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!stack.is(Titans.STORM_SIGIL)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof Altar altar)) {
			return InteractionResult.SUCCESS;
		}
		boolean present = !server.getEntities(Titans.STORM_TITAN, new AABB(pos).inflate(PRESENT_RANGE), e -> e.isAlive()).isEmpty();
		if (present || altar.rite > 0) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.storm_altar.present").withColor(StormTitan.COLOR));
			return InteractionResult.CONSUME;
		}
		long wait = altar.lastSummon + COOLDOWN_TICKS - level.getGameTime();
		if (altar.lastSummon > 0 && wait > 0) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.storm_altar.resting", wait / 1200 + 1).withColor(0xA8A8B8));
			return InteractionResult.CONSUME;
		}
		if (!player.hasInfiniteMaterials()) {
			stack.shrink(1);
		}
		Vec3 away = Vec3.atCenterOf(pos).subtract(player.position()).multiply(1, 0, 1);
		Vec3 dir = away.lengthSqr() < 0.01 ? new Vec3(0, 0, -1) : away.normalize();
		altar.begin(server, dir);
		return InteractionResult.CONSUME;
	}

	/** The altar's memory: when it last summoned, and the rite under way. */
	public static final class Altar extends BlockEntity {
		long lastSummon;
		int rite;
		double dirX, dirZ = -1;

		public Altar(BlockPos pos, BlockState state) {
			super(Titans.ALTAR_ENTITY, pos, state);
		}

		void begin(ServerLevel level, Vec3 dir) {
			this.lastSummon = level.getGameTime();
			this.rite = RITE_TICKS;
			this.dirX = dir.x;
			this.dirZ = dir.z;
			this.setChanged();
			level.playSound(null, this.worldPosition, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.BLOCKS, 2.0F, 0.6F);
		}

		void serverTick(ServerLevel level) {
			if (this.rite <= 0) {
				return;
			}
			int tick = RITE_TICKS - this.rite;
			Vec3 c = Vec3.atCenterOf(this.worldPosition).add(0, 1.2, 0);
			if (tick % 3 == 0) {
				// a ring of sparks drawing in and rising over the altar
				double r = 6 - tick / 12.0;
				var spark = Fx.spark(StormTitan.COLOR, 1.4F);
				for (int k = 0; k < 8; k++) {
					double a = tick * 0.25 + k * Math.PI / 4;
					level.sendParticles(spark, c.x + Math.cos(a) * r, c.y + tick / 20.0, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
				}
			}
			if (tick % 15 == 0) {
				level.playSound(null, this.worldPosition, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 2.0F, 0.5F + tick / 60.0F);
			}
			if (--this.rite > 0) {
				return;
			}
			this.setChanged();
			StormTitan titan = Titans.STORM_TITAN.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (titan == null) {
				return;
			}
			Vec3 spawn = c.add(this.dirX * WAKE_DISTANCE, 0, this.dirZ * WAKE_DISTANCE);
			BlockPos ground = BlockPos.containing(spawn.x, this.worldPosition.getY() + 4, spawn.z);
			while (ground.getY() > this.worldPosition.getY() - 6 && !level.getBlockState(ground.below()).isSolid()) {
				ground = ground.below();
			}
			titan.snapTo(spawn.x, ground.getY(), spawn.z, (float)Math.toDegrees(Math.atan2(-this.dirZ, -this.dirX)) - 90.0F, 0.0F);
			titan.setHome(this.worldPosition);
			level.addFreshEntity(titan);
			Fx.blast(level, new Vec3(spawn.x, ground.getY() + 2, spawn.z), 3.0F, StormTitan.COLOR);
			level.playSound(null, this.worldPosition, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 3.0F, 0.7F);
			level.playSound(null, this.worldPosition, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 3.0F, 0.8F);
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.lastSummon = input.getLongOr("last_summon", 0L);
			this.rite = input.getIntOr("rite", 0);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			output.putLong("last_summon", this.lastSummon);
			output.putInt("rite", this.rite);
		}
	}
}
