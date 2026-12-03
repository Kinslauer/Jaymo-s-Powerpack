package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.phys.AABB;

/**
 * A watch on full moons (Jaymo's Powers' Under the Full Moon, beat FM2): once a Warrior-born's Great Ape has torn up a
 * farm and the family knows of it, the town's guards keep a night watch at that farm on every full-moon night after.
 * Two of the guards nearest it walk out at dusk, lanterns lit ({@link NightLights#lightUp}), and stand at the field's
 * edge looking outward until the sky goes light; then they go back to their rounds.
 */
final class MoonWatch {
	/** The farms watched on full moons (packed positions; on the overworld, saved). */
	static final AttachmentType<List<Long>> WATCHED = AttachmentRegistry.create(JaymosKingdoms.id("moon_watch"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	/** How often (ticks) the watch is looked to; how many stand it; how far off they're called from; a player this near wakes it. */
	static final int EVERY = 100, WATCHERS = 2;
	static final double CALLED = 64.0, ACTIVE = 160.0;
	/** They stand this far out from the field's middle, and come back to it if they've wandered this far. */
	static final double POST = 6.0, STRAYED = 3.0;

	/** The guards on watch tonight, by farm, and where each stands. */
	private static final Map<Long, Map<UUID, BlockPos>> ON = new HashMap<>();

	private MoonWatch() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MoonWatch::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> ON.clear());
	}

	/** The farm at {@code at} is watched on full moons from now on. */
	static void watch(ServerLevel level, BlockPos at) {
		ServerLevel overworld = level.getServer().overworld();
		if (level != overworld) {
			return;
		}
		List<Long> all = new ArrayList<>(overworld.getAttachedOrElse(WATCHED, List.of()));
		if (!all.contains(at.asLong())) {
			all.add(at.asLong());
			overworld.setAttached(WATCHED, List.copyOf(all));
		}
	}

	private static boolean fullMoonNight(ServerLevel level) {
		return level.isDarkOutside() && level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, BlockPos.ZERO) == MoonPhase.FULL_MOON;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % EVERY != 0) {
			return;
		}
		List<Long> farms = level.getAttachedOrElse(WATCHED, List.of());
		if (farms.isEmpty()) {
			return;
		}
		if (!fullMoonNight(level)) {
			ON.clear();
			return;
		}
		for (long packed : farms) {
			BlockPos farm = BlockPos.of(packed);
			if (level.getNearestPlayer(farm.getX() + 0.5, farm.getY(), farm.getZ() + 0.5, ACTIVE, false) == null) {
				continue;
			}
			Map<UUID, BlockPos> posts = ON.computeIfAbsent(packed, k -> new HashMap<>());
			posts.keySet().removeIf(id -> !(level.getEntity(id) instanceof Villager v) || !v.isAlive());
			if (posts.size() < WATCHERS) {
				call(level, farm, posts);
			}
			for (Map.Entry<UUID, BlockPos> post : posts.entrySet()) {
				if (level.getEntity(post.getKey()) instanceof PathfinderMob guard && guard.blockPosition().distSqr(post.getValue()) > STRAYED * STRAYED) {
					guard.getNavigation().moveTo(post.getValue().getX() + 0.5, post.getValue().getY(), post.getValue().getZ() + 0.5, 0.7);
					NightLights.lightUp(level, guard);
				}
			}
		}
	}

	/** The nearest free guards come out to the farm, each to a post on the field's edge. */
	private static void call(ServerLevel level, BlockPos farm, Map<UUID, BlockPos> posts) {
		List<Villager> guards = level.getEntitiesOfClass(Villager.class, new AABB(farm).inflate(CALLED),
			v -> v.isAlive() && McaCompat.isGuard(v) && !v.isSleeping() && !posts.containsKey(v.getUUID()));
		net.minecraft.world.phys.Vec3 middle = net.minecraft.world.phys.Vec3.atCenterOf(farm);
		guards.sort((a, b) -> Double.compare(a.distanceToSqr(middle), b.distanceToSqr(middle)));
		for (Villager guard : guards) {
			if (posts.size() >= WATCHERS) {
				break;
			}
			double a = Math.PI * 2.0 * posts.size() / WATCHERS + Math.PI / 4.0;
			BlockPos post = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				farm.offset((int)Math.round(Math.cos(a) * POST), 0, (int)Math.round(Math.sin(a) * POST)));
			posts.put(guard.getUUID(), post);
			NightLights.lightUp(level, guard);
			guard.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 0.7);
		}
	}
}
