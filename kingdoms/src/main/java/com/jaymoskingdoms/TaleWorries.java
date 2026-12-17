package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A tale's giver shows their trouble before they ask (Andy's beat sheet, 2026-12-02, how quests reach you: "givers with a
 * tale don't wait: they show it (pacing, wringing hands, looking at the road) and then come to you for a private word",
 * and "their trouble shows in their day: the shepherd counting sheep at dusk twice, the bride's father in bed").
 * <ul>
 * <li><b>Fretting</b>, while someone's near to see it: they pace a few steps and back, stand wringing their hands with
 * their head down, or stare off down the road. Only once you've seen a while of it do they come to you ({@link #shown},
 * read by {@link PrivateWords}).</li>
 * <li><b>Their day</b>: a tale can name how its trouble shows ({@code "worry"}): {@code "count"} (at dusk they go round
 * the beasts near, looking at each, and then again), {@code "bed"} (they keep to their bed by day, and get up when you've
 * seen them there), {@code "road"} (they stand at the edge of town looking down the road). A shepherd counts by default.</li>
 * </ul>
 */
final class TaleWorries {
	/** How often they're seen to (ticks); how near you must be for them to fret, and to see it (blocks). */
	static final int EVERY = 20;
	static final double NEAR = 22.0;
	/** Seen fretting this long (ticks) before they come to you. */
	static final int SHOWN_TICKS = 20 * 6;
	/** Each kind of fretting lasts this long before the next (ticks); pacing goes this far each way (blocks). */
	static final int SPELL = 20 * 4;
	static final int PACE = 4;
	/** Dusk, when the beasts are counted (time of day, ticks); how near the beasts must be (blocks). */
	static final long DUSK_FROM = 11500, DUSK_TO = 13200;
	static final double BEASTS_NEAR = 16.0;
	/** By day, when a worrier keeps to their bed (time of day, ticks); seen in bed this long, they get up (ticks). */
	static final long DAY_FROM = 1500, DAY_TO = 11000;
	static final int BED_SEEN_TICKS = 20 * 4;
	/** How far down the road they stare (blocks). */
	static final double ROAD_LOOK = 30.0;

	/** "giver|player" → how long they've seen the giver fret (ticks). */
	private static final Map<String, Integer> SHOWN = new HashMap<>();
	/** Givers up out of bed for the day (they were seen there). */
	private static final Map<Villager, Long> UP = new HashMap<>();

	private TaleWorries() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TaleWorries::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOWN.clear();
			UP.clear();
		});
	}

	/** {@code player} has seen {@code giver} fret long enough for them to come over. */
	static boolean shown(Villager giver, ServerPlayer player) {
		return SHOWN.getOrDefault(giver.getStringUUID() + "|" + player.getStringUUID(), 0) >= SHOWN_TICKS;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long time = level.getOverworldClockTime() % 24000L;
		java.util.Set<Villager> seen = new java.util.HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR))) {
				Quest offer = v.isBaby() ? null : Quests.taleOffered(v);
				Tale tale = offer == null ? null : Tale.get(offer.template().substring(Tales.QUEST.length()));
				if (tale == null || PrivateWords.taken(v) || TaleRumours.telling(v) || v.getTarget() != null || !Tales.tellsTo(player, offer)) {
					continue;
				}
				String worry = Tale.string(tale.json, "worry", job(v).equals("shepherd") ? "count" : "");
				boolean sees = v.hasLineOfSight(player);
				if (worry.equals("bed") && time >= DAY_FROM && time <= DAY_TO && !UP.containsKey(v)) {
					// (abed by day: seen there, they get up to come to you)
					if (abed(level, v) && sees) {
						String key = v.getStringUUID() + "|" + player.getStringUUID() + "|bed";
						int had = SHOWN.merge(key, EVERY, Integer::sum);
						if (had >= BED_SEEN_TICKS) {
							v.stopSleeping();
							UP.put(v, now);
						}
					}
					continue;
				}
				if (v.isSleeping() || !Approaches.free(v) || !seen.add(v)) {
					if (sees && !v.isSleeping()) {
						SHOWN.merge(v.getStringUUID() + "|" + player.getStringUUID(), EVERY, Integer::sum);
					}
					continue;
				}
				if (sees) {
					SHOWN.merge(v.getStringUUID() + "|" + player.getStringUUID(), EVERY, Integer::sum);
				}
				if (worry.equals("count") && time >= DUSK_FROM && time <= DUSK_TO && count(level, v, now)) {
					continue;
				}
				fret(level, v, player, worry, now);
			}
		}
		if (server.getTickCount() % (EVERY * 600) == 0) {
			SHOWN.clear();
			UP.keySet().removeIf(v -> !v.isAlive() || now - UP.get(v) > 24000L);
		}
	}

	/** One spell of fretting: pacing, wringing their hands, or staring down the road ({@code "road"} worriers mostly that). */
	private static void fret(ServerLevel level, Villager v, ServerPlayer player, String worry, long now) {
		long spell = (now + (v.getId() * 37L)) / SPELL;
		int kind = worry.equals("road") && spell % 3 != 1 ? 2 : (int)(spell % 3);
		switch (kind) {
			case 0 -> {
				// pacing: a few steps one way, then back
				Vec3 along = Vec3.directionFromRotation(0.0F, (v.getId() * 53) % 360);
				int side = (now / (SPELL / 2)) % 2 == 0 ? 1 : -1;
				BlockPos to = BlockPos.containing(v.position().add(along.scale(PACE * side)));
				v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, 0.45F, 0));
			}
			case 1 -> {
				// wringing their hands, head down
				stand(v);
				v.getLookControl().setLookAt(v.getX() + Math.sin(Math.toRadians(-v.getYRot())) * 0.6, v.getY(), v.getZ() + Math.cos(Math.toRadians(-v.getYRot())) * 0.6, 20.0F, 40.0F);
				v.swing((now / EVERY) % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
			default -> {
				// staring off down the road, away from the middle of town
				stand(v);
				Vec3 away = awayFromTown(level, v);
				v.getLookControl().setLookAt(v.getX() + away.x * ROAD_LOOK, v.getEyeY(), v.getZ() + away.z * ROAD_LOOK, 10.0F, 10.0F);
			}
		}
	}

	/** At dusk they go round the beasts near, looking at each, twice over. False when there are none to count. */
	private static boolean count(ServerLevel level, Villager v, long now) {
		List<Animal> beasts = level.getEntitiesOfClass(Animal.class, v.getBoundingBox().inflate(BEASTS_NEAR), a -> a.isAlive() && !a.isBaby());
		if (beasts.isEmpty()) {
			return false;
		}
		beasts.sort(java.util.Comparator.comparingInt(net.minecraft.world.entity.Entity::getId));
		// (one beast every few seconds, round them all, then round again)
		int at = (int)((now / (EVERY * 3)) % (beasts.size() * 2L)) % beasts.size();
		Animal beast = beasts.get(at);
		if (v.distanceTo(beast) > 3.5) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(beast.blockPosition(), 0.5F, 2));
		} else {
			stand(v);
		}
		v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new net.minecraft.world.entity.ai.behavior.EntityTracker(beast, true));
		v.getLookControl().setLookAt(beast, 30.0F, 30.0F);
		return true;
	}

	/** They lie in their own bed (if it's free and loaded); true while they're in it. */
	private static boolean abed(ServerLevel level, Villager v) {
		if (v.isSleeping()) {
			return true;
		}
		GlobalPos home = v.getBrain().getMemory(MemoryModuleType.HOME).orElse(null);
		if (home == null || home.dimension() != level.dimension() || !Loaded.made(level, home.pos())) {
			return false;
		}
		BlockPos bed = home.pos();
		if (!(level.getBlockState(bed).getBlock() instanceof BedBlock) || level.getBlockState(bed).getValue(BedBlock.OCCUPIED)) {
			return false;
		}
		if (v.position().distanceTo(Vec3.atBottomCenterOf(bed)) > 2.0) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new BlockPosTracker(bed), 0.5F, 1));
			return false;
		}
		v.startSleeping(bed);
		return true;
	}

	private static void stand(Villager v) {
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
	}

	/** The way out of town from {@code v}: away from its meeting point, else the way they face. */
	private static Vec3 awayFromTown(ServerLevel level, Villager v) {
		@Nullable GlobalPos meet = v.getBrain().getMemory(MemoryModuleType.MEETING_POINT).orElse(null);
		Vec3 away = meet == null || meet.dimension() != level.dimension() ? Vec3.ZERO
			: v.position().subtract(Vec3.atCenterOf(meet.pos())).multiply(1.0, 0.0, 1.0);
		return away.lengthSqr() < 1.0 ? Vec3.directionFromRotation(0.0F, v.getYRot()) : away.normalize();
	}

	private static String job(Villager v) {
		return net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
	}
}
