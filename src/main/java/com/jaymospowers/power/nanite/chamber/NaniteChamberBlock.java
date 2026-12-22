package com.jaymospowers.power.nanite.chamber;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Nanite Chamber (Andy's nanite suit pick v1): a squat gunmetal tank with a glass waist. With an empty hand, a host pours
 * their swarm into it to leave it at home, and its owner takes it back the same way; redstone fed to it charges the swarm inside, and what nanites grow on (Upgrades) makes it grow.
 * Who it holds and the rest is kept by {@link NaniteChamber}: the block only shows whether a swarm is in it ({@link #FULL}).
 */
public class NaniteChamberBlock extends Block {
	/** A swarm rests inside (its glass glows violet). */
	public static final BooleanProperty FULL = BooleanProperty.create("full");

	private static final VoxelShape SHAPE = Shapes.or(Block.box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0), Block.box(2.0, 4.0, 2.0, 14.0, 12.0, 14.0),
		Block.box(1.0, 12.0, 1.0, 15.0, 16.0, 15.0));

	public NaniteChamberBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FULL, false));
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FULL);
	}

	@Override
	public BlockState getStateForPlacement(final BlockPlaceContext context) {
		return this.defaultBlockState();
	}

	@Override
	protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		return SHAPE;
	}

	/** What nanites grow on is fed to the swarm resting inside; redstone (dust or a block) charges it. */
	@Override
	protected InteractionResult useItemOn(final ItemStack stack, final BlockState state, final Level level, final BlockPos pos, final Player player,
		final InteractionHand hand, final BlockHitResult hit) {
		if (com.jaymospowers.power.nanite.form.Upgrades.food(stack)) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer serverPlayer) {
				NaniteChamber.grow(serverPlayer, server, pos, stack);
			}
			return InteractionResult.SUCCESS;
		}
		if (NaniteChamber.chargeWorth(stack) <= 0.0F) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer serverPlayer) {
			NaniteChamber.feed(serverPlayer, server, pos, stack);
		}
		return InteractionResult.SUCCESS;
	}

	/** An empty hand pours your swarm in, or takes your own back out. */
	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer serverPlayer) {
			NaniteChamber.use(serverPlayer, server, pos);
		}
		return InteractionResult.SUCCESS;
	}

	/** With a swarm in it, violet motes drift up inside the glass. */
	@Override
	public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
		if (!state.getValue(FULL) || random.nextInt(3) != 0) {
			return;
		}
		level.addParticle(ParticleTypes.PORTAL, pos.getX() + 0.3 + random.nextDouble() * 0.4, pos.getY() + 0.3 + random.nextDouble() * 0.4,
			pos.getZ() + 0.3 + random.nextDouble() * 0.4, 0.0, 0.05, 0.0);
	}
}
