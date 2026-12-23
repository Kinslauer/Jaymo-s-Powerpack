package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoDamage;
import com.jaymospowers.power.nanite.NanoSounds;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * A Moss Trap: made from a Lurker's jaw and a block of Bloom Moss, and it looks just like one, until something
 * steps on it without sneaking. Then it snaps open on its teeth: a bite (2 hearts) and a hold (it can hardly move for
 * 2 seconds), and a redstone signal while it's open; 3 seconds later it settles back down. A sneaking player crosses it
 * safely, as they would a sleeping Lurker; mobs never sneak.
 *
 * <p>One a townsperson keeps in their floor ({@link #KEPT}, set by Kingdoms) lets the household and their guests walk over
 * it, and snaps only on whoever Kingdoms calls a thief there ({@link #thieves}).
 */
public class MossTrapBlock extends Block {
	public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
	/** Laid by a townsperson in their own floor: it knows the household, and snaps only on a thief. */
	public static final BooleanProperty KEPT = BooleanProperty.create("kept");
	/** Who's a thief where a kept trap lies (nobody, until Kingdoms says). */
	private static BiPredicate<ServerPlayer, BlockPos> thieves = (player, pos) -> false;
	/** The bite. */
	public static final float BITE = 4.0F;
	/** How long it holds what it bit (ticks of Slowness IV). */
	public static final int HOLD = 40;
	/** How long it stays open (ticks). */
	public static final int OPEN_FOR = 60;

	public MossTrapBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(OPEN, false).setValue(KEPT, false));
	}

	/** (Kingdoms) Who a kept trap snaps on. */
	public static void thieves(final BiPredicate<ServerPlayer, BlockPos> test) {
		thieves = test;
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(OPEN, KEPT);
	}

	/** Would this set it off? A creature, alive, and not a player sneaking (or flying in creative, or watching). */
	public static boolean springs(final Entity entity) {
		if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) {
			return false;
		}
		return !(entity instanceof Player player) || !player.isDiscrete() && !player.getAbilities().instabuild;
	}

	@Override
	public void stepOn(final Level level, final BlockPos pos, final BlockState state, final Entity entity) {
		if (level instanceof ServerLevel server && !state.getValue(OPEN) && springs(entity)
			&& (!state.getValue(KEPT) || entity instanceof ServerPlayer player && thieves.test(player, pos))) {
			this.snap(server, pos, state, (LivingEntity) entity);
		}
		super.stepOn(level, pos, state, entity);
	}

	private void snap(final ServerLevel level, final BlockPos pos, final BlockState state, final LivingEntity victim) {
		level.setBlock(pos, state.setValue(OPEN, true), Block.UPDATE_ALL);
		level.scheduleTick(pos, this, OPEN_FOR);
		level.playSound(null, pos, NanoSounds.MOSS_TRAP_SNAP, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.gameEvent(victim, GameEvent.BLOCK_ACTIVATE, pos);
		victim.hurtServer(level, NanoDamage.of(level, NanoDamage.MOSS_TRAP, null, null), BITE);
		victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOLD, 3, false, true, true));
		level.updateNeighborsAt(pos, this);
		level.updateNeighborsAt(pos.below(), this);
	}

	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		if (state.getValue(OPEN)) {
			level.setBlock(pos, state.setValue(OPEN, false), Block.UPDATE_ALL);
			level.playSound(null, pos, NanoSounds.MOSS_TRAP_RESET, SoundSource.BLOCKS, 0.7F, 1.1F);
			level.gameEvent(null, GameEvent.BLOCK_DEACTIVATE, pos);
			level.updateNeighborsAt(pos, this);
			level.updateNeighborsAt(pos.below(), this);
		}
	}

	@Override
	protected boolean isSignalSource(final BlockState state) {
		return true;
	}

	@Override
	protected int getSignal(final BlockState state, final BlockGetter level, final BlockPos pos, final Direction direction) {
		return state.getValue(OPEN) ? 15 : 0;
	}

	@Override
	protected int getDirectSignal(final BlockState state, final BlockGetter level, final BlockPos pos, final Direction direction) {
		return state.getValue(OPEN) && direction == Direction.UP ? 15 : 0;
	}
}
