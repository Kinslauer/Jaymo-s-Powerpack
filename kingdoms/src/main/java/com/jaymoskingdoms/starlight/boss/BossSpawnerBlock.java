package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.WorldTiers;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A boss's spawner (Eternal Starlight's, MIT, LeoMinecraftModding, our own rewrite): left in its landmark, it wakes its
 * boss when a player comes within {@link #RANGE}, then is gone. Bosses are gated by world tier: it stays asleep until a
 * player near it has opened {@link #tier}, as the pack's other places wait for theirs. A boss slain leaves it back where
 * it stood, asleep for a while.
 */
public class BossSpawnerBlock extends BaseEntityBlock {
	static final double RANGE = 50.0;
	/** How often it looks for a player (ticks). */
	static final int LOOK_EVERY = 20;

	private final Supplier<EntityType<? extends Mob>> boss;
	final WorldTiers.Tier tier;

	public BossSpawnerBlock(Properties properties, Supplier<EntityType<? extends Mob>> boss, WorldTiers.Tier tier) {
		super(properties);
		this.boss = boss;
		this.tier = tier;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Spawner(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, StarlightBosses.SPAWNER_ENTITY, (l, p, s, spawner) -> spawner.serverTick((ServerLevel) l));
	}

	/** The spawner's state: how long it still sleeps. */
	public static final class Spawner extends BlockEntity {
		private int sleep;

		public Spawner(BlockPos pos, BlockState state) {
			super(StarlightBosses.SPAWNER_ENTITY, pos, state);
		}

		/** Puts it to sleep for {@code ticks}. */
		public void sleep(int ticks) {
			this.sleep = ticks;
			this.setChanged();
		}

		void serverTick(ServerLevel level) {
			if (this.sleep > 0) {
				this.sleep--;
				if (this.sleep % 200 == 0) {
					this.setChanged();
				}
				return;
			}
			if (level.getGameTime() % LOOK_EVERY != 0 || level.getDifficulty() == Difficulty.PEACEFUL
				|| !(this.getBlockState().getBlock() instanceof BossSpawnerBlock block)
				|| block == StarlightBosses.GATEKEEPER_SPAWNER && com.jaymoskingdoms.PowersCompat.orchestratorGone(level.getServer())) {
				return;
			}
			BlockPos pos = this.getBlockPos();
			boolean near = false;
			for (Player player : level.players()) {
				if (!player.isSpectator() && !player.isCreative() && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) <= RANGE * RANGE
					&& WorldTiers.open(player, block.tier)) {
					near = true;
					break;
				}
			}
			if (!near) {
				return;
			}
			Mob mob = block.boss.get().create(level, EntitySpawnReason.STRUCTURE);
			if (mob == null) {
				return;
			}
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
			mob.setHomeTo(pos, (int) RANGE);
			level.addFreshEntity(mob);
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.sleep = input.getIntOr("sleep", 0);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			output.putInt("sleep", this.sleep);
		}
	}
}
