package com.jaymoskingdoms.seas;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.fish.AbstractSchoolingFish;
import org.jspecify.annotations.Nullable;

/**
 * Fish come in schools (Andy's "Fill the oceans with life" picks, 2026-12-11: "Fish spawn in bigger groups and keep
 * together, turning as one, so a few spawns read as a lot of life"). The game's own spawner lands a fish pack only
 * where its tries happen to find water, so most packs come in at two or three. Now, when a schooling fish (cod, salmon,
 * tropical fish, Sea Life's shoaling fish, Fish of Thieves' schooling fish: anything built on the game's
 * {@link AbstractSchoolingFish}) is spawned by the world on its own and leads its pack, the school is filled to
 * {@link #LEAST} to {@link #MOST} of its kind round it in open water, every one following it with the same pack
 * data (so a tropical school wears one pattern), and the game's own school-following keeps them turning together.
 * Fish that live alone (Sea Life's pike, anglerfish and the like, and the rays) stay alone. Schools spawn under the
 * water caps ({@code MonsterCapMixin}); once a school is out, the spawner waits till fish leave before it lands another.
 */
public final class Schools {
	/** How many fish a school is filled to, counting its leader. */
	public static final int LEAST = 6, MOST = 10;
	/** How far round the leader its fish come in (blocks), and the tries for each. */
	static final int SPREAD = 4, TRIES = 6;
	/** Leaders waiting a tick to be filled out (their entity isn't in the world while it is being spawned). */
	private static final List<Waiting> WAITING = new ArrayList<>();
	/** Set while a school is being filled, so its own fish never wait to be filled in turn. */
	private static boolean filling;

	private Schools() {
	}

	private record Waiting(AbstractSchoolingFish leader, @Nullable SpawnGroupData data) {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Schools::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAITING.clear());
	}

	/** From the fish's finalizeSpawn: a fish the world spawned on its own that leads its pack waits to be filled out. */
	public static void spawned(AbstractSchoolingFish fish, EntitySpawnReason reason, @Nullable SpawnGroupData given, @Nullable SpawnGroupData returned) {
		if (filling || reason != EntitySpawnReason.NATURAL || given != null || fish.isFollower() || !(fish.level() instanceof ServerLevel)) {
			return;
		}
		if (WAITING.size() < 256) {
			WAITING.add(new Waiting(fish, returned));
		}
	}

	private static void tick(MinecraftServer server) {
		if (WAITING.isEmpty()) {
			return;
		}
		List<Waiting> now = List.copyOf(WAITING);
		WAITING.clear();
		for (Waiting waiting : now) {
			AbstractSchoolingFish leader = waiting.leader();
			if (leader.isAlive() && !leader.isRemoved() && leader.level() instanceof ServerLevel level) {
				filling = true;
				try {
					fill(level, leader, waiting.data());
				} finally {
					filling = false;
				}
			}
		}
	}

	/** Fills {@code leader}'s school to its size with more of its kind, each following it. */
	@SuppressWarnings("unchecked")
	private static void fill(ServerLevel level, AbstractSchoolingFish leader, @Nullable SpawnGroupData data) {
		RandomSource random = level.getRandom();
		EntityType<? extends AbstractSchoolingFish> type = (EntityType<? extends AbstractSchoolingFish>)leader.getType();
		int want = LEAST + random.nextInt(MOST - LEAST + 1);
		int have = 1 + level.getEntitiesOfClass(AbstractSchoolingFish.class, leader.getBoundingBox().inflate(SPREAD * 2),
			f -> f != leader && f.getType() == type && f.isAlive()).size();
		// the leader's own pack data (a tropical school's one pattern); a mod's own kind is handed on as it is
		SpawnGroupData pack = data;
		for (int i = have; i < want; i++) {
			BlockPos at = water(level, leader.blockPosition(), random);
			if (at == null) {
				return;
			}
			AbstractSchoolingFish fish = type.create(level, EntitySpawnReason.NATURAL);
			if (fish == null) {
				return;
			}
			fish.snapTo(at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			fish.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.NATURAL, pack);
			if (!fish.isFollower()) {
				fish.startFollowing(leader);
			}
			level.addFreshEntity(fish);
		}
	}

	/** A block of open water (water above it too) near {@code from}, or none. */
	private static @Nullable BlockPos water(ServerLevel level, BlockPos from, RandomSource random) {
		for (int i = 0; i < TRIES; i++) {
			BlockPos at = from.offset(random.nextInt(SPREAD * 2 + 1) - SPREAD, random.nextInt(3) - 1, random.nextInt(SPREAD * 2 + 1) - SPREAD);
			if (level.getFluidState(at).is(FluidTags.WATER) && level.getFluidState(at.above()).is(FluidTags.WATER)
				&& level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
				return at;
			}
		}
		return null;
	}
}
