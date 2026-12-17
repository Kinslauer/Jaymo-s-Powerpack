package com.jaymospowers.power.smoke;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.ember.EmberFlashover;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.FluidTags;
import org.jspecify.annotations.Nullable;

/**
 * Backdraft (Andy's pick, 2026-12-02): fire that reaches a room thick with a Smoke user's smoke flashes it over (under a roof:
 * smoke out under the open sky never does). Every {@link #EVERY}
 * ticks, each Smoke user's smoke at least {@link #THICK} thick within {@link #REACH} blocks is looked at; a block of it with
 * fire, lava or a lit campfire in it or next to it sets the whole cloud alight through Ember's flashover wave
 * ({@link EmberFlashover}: flame races through every connected block of their smoke, burning what's inside and the smoke
 * with it, and out through the doors the smoke leaks through). The flame catches on what will burn round where it
 * started: up to {@link #FIRES} new fires within {@link #FIRE_REACH} blocks. Not the user's own fault alone: anyone's
 * fire, a torch-lit fire arrow, lightning or lava does it. Each user's smoke flashes over at most once every
 * {@link #COOLDOWN} ticks.
 */
final class SmokeBackdraft {
	static final int EVERY = 20;
	static final float THICK = 1.5F;
	static final int REACH = 32;
	static final int COOLDOWN = 200;
	static final int FIRES = 10;
	static final int FIRE_REACH = 6;
	static final float FIRE_LEAST = 0.5F;

	private static final Map<UUID, Long> LAST = new HashMap<>();
	private static final Direction[] AROUND = Direction.values();

	private SmokeBackdraft() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeBackdraft::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
	}

	static void forget(ServerPlayer player) {
		LAST.remove(player.getUUID());
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !SmokeField.any(player.level()) || !Powers.has(player, SmokePower.INSTANCE)) {
				continue;
			}
			ServerLevel level = player.level();
			Long last = LAST.get(player.getUUID());
			if (last != null && level.getGameTime() - last < COOLDOWN && level.getGameTime() >= last) {
				continue;
			}
			BlockPos start = touched(level, player);
			if (start == null) {
				continue;
			}
			LAST.put(player.getUUID(), level.getGameTime());
			EmberFlashover.ignite(level, player, start);
			catchFire(level, player, start);
			level.playSound(null, start.getX() + 0.5, start.getY() + 0.5, start.getZ() + 0.5, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.6F, 1.4F);
			com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.backdraft", 1);
		}
	}

	/** The first block of {@code player}'s thick smoke that fire reaches, or null. */
	private static @Nullable BlockPos touched(ServerLevel level, ServerPlayer player) {
		BlockPos[] found = new BlockPos[1];
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		SmokeField.forEachOwned(level, player.getId(), player.blockPosition(), REACH, THICK, (pos, density) -> {
			if (level.canSeeSky(pos)) {
				return true; // out under the sky it's no room: the heat goes up and away
			}
			if (burning(level, cursor.set(pos))) {
				found[0] = pos;
				return false;
			}
			for (Direction direction : AROUND) {
				if (burning(level, cursor.setWithOffset(pos, direction))) {
					found[0] = pos;
					return false;
				}
			}
			return true;
		});
		return found[0];
	}

	private static boolean burning(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state)) {
			return true;
		}
		FluidState fluid = state.getFluidState();
		return fluid.is(FluidTags.LAVA);
	}

	/** The flash sets what will burn round where it started alight. */
	private static void catchFire(ServerLevel level, ServerPlayer player, BlockPos start) {
		List<BlockPos> spots = new ArrayList<>();
		SmokeField.forEachOwned(level, player.getId(), start, FIRE_REACH, FIRE_LEAST, (pos, density) -> {
			spots.add(pos);
			return spots.size() < FIRES * 6;
		});
		int lit = 0;
		for (BlockPos pos : spots) {
			if (lit >= FIRES) {
				break;
			}
			if (!level.getBlockState(pos).isAir()) {
				continue;
			}
			for (Direction direction : AROUND) {
				if (level.getBlockState(pos.relative(direction)).ignitedByLava() && BaseFireBlock.canBePlacedAt(level, pos, direction.getOpposite())) {
					level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
					lit++;
					break;
				}
			}
		}
	}
}
