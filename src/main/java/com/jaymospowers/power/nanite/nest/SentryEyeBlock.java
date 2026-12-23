package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.ChameleonRules;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * A Sentry Eye, made from a Sentry's lens: it watches the way its lens faces, 8 blocks out in a wide cone, and
 * gives a redstone signal while it sees something (all around it, and strongly into the block behind it, so it can power
 * through the wall it's set in). It sees what a Sentry would: not through blocks, not the invisible, not a player blended
 * in with the chameleon past a few blocks. Right-click it to change what it watches for: monsters (the start), players,
 * or any creature. A sleeping Lurker passes for moss even to it.
 */
public class SentryEyeBlock extends Block {
	/** What it watches for. */
	public enum Watch implements StringRepresentable {
		MONSTERS("monsters"),
		PLAYERS("players"),
		CREATURES("creatures");

		private final String name;

		Watch(final String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return this.name;
		}

		Watch next() {
			return values()[(this.ordinal() + 1) % values().length];
		}
	}

	public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	public static final EnumProperty<Watch> WATCH = EnumProperty.create("watch", Watch.class);
	/** How far it sees (blocks). */
	public static final double RANGE = 8.0;
	/** How wide it looks: cos of the half-angle of its cone (about 50 degrees). */
	private static final double CONE = Math.cos(Math.toRadians(50.0));
	/** How often it looks (ticks). */
	public static final int EVERY = 5;

	public SentryEyeBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(POWERED, false).setValue(WATCH, Watch.MONSTERS));
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, POWERED, WATCH);
	}

	@Override
	public BlockState getStateForPlacement(final BlockPlaceContext context) {
		// its lens looks back at you, the way you'd hang a camera
		return this.defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
	}

	@Override
	protected BlockState rotate(final BlockState state, final Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(final BlockState state, final Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected void onPlace(final BlockState state, final Level level, final BlockPos pos, final BlockState old, final boolean moved) {
		if (!old.is(this) && level instanceof ServerLevel server) {
			server.scheduleTick(pos, this, EVERY);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		final Watch next = state.getValue(WATCH).next();
		if (level instanceof ServerLevel server) {
			server.setBlock(pos, state.setValue(WATCH, next), Block.UPDATE_ALL);
			server.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.6F, next == Watch.MONSTERS ? 0.55F : 0.5F + next.ordinal() * 0.15F);
			player.sendOverlayMessage(Txt.t("sentry_eye.watch." + next.getSerializedName(),
				next == Watch.MONSTERS ? "Sentry Eye: watching for monsters" : next == Watch.PLAYERS ? "Sentry Eye: watching for players"
					: "Sentry Eye: watching for any creature").withStyle(ChatFormatting.LIGHT_PURPLE));
			server.scheduleTick(pos, this, 1);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		final boolean sees = sees(level, pos, state.getValue(FACING), state.getValue(WATCH));
		if (sees != state.getValue(POWERED)) {
			level.setBlock(pos, state.setValue(POWERED, sees), Block.UPDATE_ALL);
			level.playSound(null, pos, sees ? NanoSounds.SENTRY_EYE_ON : NanoSounds.SENTRY_EYE_OFF, SoundSource.BLOCKS, 0.5F, 1.0F);
			level.gameEvent(null, sees ? GameEvent.BLOCK_ACTIVATE : GameEvent.BLOCK_DEACTIVATE, pos);
			this.tell(level, pos, state.getValue(FACING));
		}
		level.scheduleTick(pos, this, EVERY);
	}

	/** Its neighbors, and the block behind it (which it powers strongly), and that block's neighbors. */
	private void tell(final Level level, final BlockPos pos, final Direction facing) {
		level.updateNeighborsAt(pos, this);
		level.updateNeighborsAt(pos.relative(facing.getOpposite()), this);
	}

	@Override
	protected void affectNeighborsAfterRemoval(final BlockState state, final ServerLevel level, final BlockPos pos, final boolean moved) {
		if (!moved && state.getValue(POWERED)) {
			this.tell(level, pos, state.getValue(FACING));
		}
	}

	/** Does an eye here, facing this way, see something it watches for? */
	public static boolean sees(final Level level, final BlockPos pos, final Direction facing, final Watch watch) {
		return !seen(level, pos, facing, watch).isEmpty();
	}

	/** What an eye here sees (for tests and the suit's senses). */
	public static List<LivingEntity> seen(final Level level, final BlockPos pos, final Direction facing, final Watch watch) {
		final Vec3 eye = Vec3.atCenterOf(pos).add(facing.getStepX() * 0.51, facing.getStepY() * 0.51, facing.getStepZ() * 0.51);
		final Vec3 look = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
		final AABB box = new AABB(eye, eye).inflate(RANGE);
		return level.getEntitiesOfClass(LivingEntity.class, box, living -> {
			if (!living.isAlive() || living.isSpectator() || !wants(living, watch) || Lurker.disguised(living)) {
				return false;
			}
			final Vec3 to = living.getBoundingBox().getCenter().subtract(eye);
			final double distance = to.length();
			if (distance > RANGE || distance < 1.0E-3 || to.dot(look) / distance < CONE) {
				return false;
			}
			// invisible, or blended in with the chameleon past a few blocks: it can't make them out (no more than a mob could)
			if (living.isInvisible() || living instanceof Player player && ChameleonRules.blending(player)
				&& distance > ChameleonRules.SEEN_WITHIN) {
				return false;
			}
			// it can see the creature's middle or its eyes
			return clear(level, eye, living.getBoundingBox().getCenter()) || clear(level, eye, living.getEyePosition());
		});
	}

	private static boolean wants(final LivingEntity living, final Watch watch) {
		return switch (watch) {
			case MONSTERS -> living instanceof Enemy;
			case PLAYERS -> living instanceof Player;
			case CREATURES -> !(living instanceof net.minecraft.world.entity.decoration.ArmorStand);
		};
	}

	private static boolean clear(final Level level, final Vec3 from, final Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}

	@Override
	protected boolean isSignalSource(final BlockState state) {
		return true;
	}

	@Override
	protected int getSignal(final BlockState state, final BlockGetter level, final BlockPos pos, final Direction direction) {
		// everywhere but out the front, where it looks
		return state.getValue(POWERED) && direction != state.getValue(FACING).getOpposite() ? 15 : 0;
	}

	@Override
	protected int getDirectSignal(final BlockState state, final BlockGetter level, final BlockPos pos, final Direction direction) {
		// strongly into the block behind it
		return state.getValue(POWERED) && direction == state.getValue(FACING) ? 15 : 0;
	}
}
