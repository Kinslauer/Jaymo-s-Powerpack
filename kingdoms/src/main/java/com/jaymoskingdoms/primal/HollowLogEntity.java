package com.jaymoskingdoms.primal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Who's asleep in a {@link HollowLog}. */
public class HollowLogEntity extends BlockEntity {
	static final int ROOM = 3;
	/** It's looked at this often (ticks), and one in it snores one time in so many looks. */
	private static final int EVERY = 20, SNORES = 10;

	/** A snake in it, and how much longer it stays at least (ticks). */
	private record Sleeper(CompoundTag snake, int stays) {
		private static final Codec<Sleeper> CODEC = RecordCodecBuilder.create(i -> i.group(CompoundTag.CODEC.fieldOf("snake").forGetter(Sleeper::snake),
			Codec.INT.fieldOf("stays").forGetter(Sleeper::stays)).apply(i, Sleeper::new));
		private static final Codec<List<Sleeper>> LIST = CODEC.listOf();
	}

	private final List<Sleeper> sleepers = new ArrayList<>();

	public HollowLogEntity(BlockPos pos, BlockState state) {
		super(HollowLogs.ENTITY, pos, state);
	}

	public int sleepers() {
		return this.sleepers.size();
	}

	boolean room() {
		return this.sleepers.size() < ROOM;
	}

	/** {@code snake} is in it from now on. It still stands in the world, if it did: see {@link #enter}. */
	void put(LogSnake snake, int stays) {
		this.sleepers.add(new Sleeper(LogSnake.stow(snake), stays));
		this.setChanged();
	}

	void enter(ServerLevel level, LogSnake snake) {
		if (!this.room() || snake.isRemoved()) {
			return;
		}
		snake.stopRiding();
		snake.ejectPassengers();
		this.put(snake, 100 + snake.getRandom().nextInt(200));
		level.playSound(null, this.worldPosition, PrimalSnake.LOG_IN, SoundSource.BLOCKS, 1.0F, 1.0F);
		snake.discard();
	}

	static void tick(Level world, BlockPos pos, BlockState state, HollowLogEntity log) {
		if (log.sleepers.isEmpty() || (world.getGameTime() + pos.hashCode()) % EVERY != 0 || !(world instanceof ServerLevel level)) {
			return;
		}
		boolean rests = LogSnake.resting(level);
		for (int i = log.sleepers.size() - 1; i >= 0; i--) {
			Sleeper s = log.sleepers.get(i);
			if (s.stays > 0) {
				log.sleepers.set(i, new Sleeper(s.snake, s.stays - EVERY));
			} else if (!rests && log.leave(level, state, s, false)) {
				log.sleepers.remove(i);
				log.setChanged();
				// (one at a time)
				return;
			}
		}
		if (level.getRandom().nextInt(SNORES) == 0) {
			level.playSound(null, pos, PrimalSnake.SNORE, SoundSource.BLOCKS, 0.7F, 1.0F);
		}
	}

	/** {@code s} comes out of the hole, if it isn't stopped up; {@code driven}, out of the log wherever there's room. */
	private boolean leave(ServerLevel level, BlockState state, Sleeper s, boolean driven) {
		Direction out = HollowLog.hole(state);
		BlockPos front = this.worldPosition.relative(out);
		boolean open = level.getBlockState(front).getCollisionShape(level, front).isEmpty();
		if (!open && !driven) {
			return false;
		}
		LogSnake snake = LogSnake.unstow(level, s.snake);
		if (snake == null) {
			return true;
		}
		double d = open ? 0.55 + snake.getBbWidth() * 0.5 : 0.0;
		double y = out == Direction.UP ? 1.0 : out == Direction.DOWN ? -snake.getBbHeight() - 0.05 : 0.1;
		snake.snapTo(this.worldPosition.getX() + 0.5 + d * out.getStepX(), this.worldPosition.getY() + (open ? y : 0.1), this.worldPosition.getZ() + 0.5 + d * out.getStepZ(),
			out.getAxis().isHorizontal() ? out.toYRot() : level.getRandom().nextFloat() * 360.0F, 0.0F);
		snake.leftLog();
		level.playSound(null, this.worldPosition, PrimalSnake.LOG_OUT, SoundSource.BLOCKS, 1.0F, 1.0F);
		return level.addFreshEntity(snake);
	}

	/** The log is gone, however it went: they all come out. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (this.level instanceof ServerLevel level) {
			List<Sleeper> all = List.copyOf(this.sleepers);
			this.sleepers.clear();
			all.forEach(s -> this.leave(level, state, s, true));
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("sleepers", Sleeper.LIST, this.sleepers);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.sleepers.clear();
		input.read("sleepers", Sleeper.LIST).ifPresent(this.sleepers::addAll);
	}
}
