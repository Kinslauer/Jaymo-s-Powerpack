package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Children's daily routine: village children attend daytime lessons at the Village Schoolhouse (or do quiet homework
 * at home if no school stands yet), play outdoors together in afternoon free time, do quiet evening homework before
 * bed, and grow up with a favourite trade and XP head start shaped by the subjects they studied most.
 */
final class ChildLife {
	static final int EVERY = 40;
	static final double WATCHED = 64.0;
	static final long SCHOOL_FROM = 1800L, SCHOOL_TO = 7200L;
	static final long PLAY_TO = 10400L;
	static final long HOMEWORK_TO = 12200L;
	static final float WALK = 0.52F, PLAY_RUN = 0.68F;

	private static final String[] SUBJECTS = {
		"reading", "farming", "smithing", "archery", "healing", "cooking", "masonry", "leatherworking"
	};

	/** Saved study points per subject on a child villager. */
	static final AttachmentType<Map<String, Integer>> STUDIES = AttachmentRegistry.create(JaymosKingdoms.id("child_studies"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	/** Whether this villager has already received their grown-up trade from childhood studies. */
	static final AttachmentType<Boolean> GRADUATED = AttachmentRegistry.create(JaymosKingdoms.id("child_graduated"),
		builder -> builder.persistent(Codec.BOOL));

	private static final Map<UUID, Long> LAST_STUDY_DAY = new HashMap<>();

	private ChildLife() {
	}

	/** The children's play time: the afternoon, after school and before homework. */
	static boolean playTime(long timeOfDay) {
		return timeOfDay >= SCHOOL_TO && timeOfDay < PLAY_TO;
	}

	static void register() {
		java.util.Objects.requireNonNull(STUDIES);
		java.util.Objects.requireNonNull(GRADUATED);
		ServerTickEvents.END_SERVER_TICK.register(ChildLife::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_STUDY_DAY.clear());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long timeOfDay = Royals.timeOfDay(level);
		long day = Festivals.day(level);
		RandomSource rng = level.getRandom();

		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !Loaded.made(level, f.seat()) || !playerNear(level, f.seat())) {
				continue;
			}
			BlockPos school = findSchoolhouse(server, f);
			List<Villager> villagers = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
				v -> v.isAlive() && !Visitors.is(v));

			List<Villager> kids = villagers.stream().filter(Villager::isBaby).toList();
			for (Villager v : villagers) {
				if (!v.isBaby()) {
					// Check if a studied child just grew up
					if (v.hasAttached(STUDIES) && !v.getAttachedOrElse(GRADUATED, false)) {
						graduate(level, v);
					}
					continue;
				}
				if (v.isSleeping() || Meals.eating(v) || McaCompat.panicking(v)) {
					clearBook(v);
					continue;
				}
				stepChild(level, f, v, kids, school, timeOfDay, day, rng);
			}
		}
	}

	private static void stepChild(ServerLevel level, Faction f, Villager child, List<Villager> kids,
		@Nullable BlockPos school, long timeOfDay, long day, RandomSource rng) {
		if (timeOfDay >= SCHOOL_FROM && timeOfDay < SCHOOL_TO) {
			// Daytime lessons at the Village Schoolhouse, or quiet homework at home if no school stands yet
			BlockPos dest = school != null ? school : McaCompat.home(child).map(GlobalPos::pos).orElse(f.seat());
			boolean atSchool = school != null;
			if (child.position().distanceToSqr(Vec3.atCenterOf(dest)) > 16.0) {
				clearBook(child);
				if (child.getNavigation().isDone()) {
					BehaviorUtils.setWalkAndLookTargetMemories(child, dest, WALK, 2);
				}
				return;
			}
			holdBook(child);
			if (rng.nextFloat() < 0.08F) {
				String subject = subjectForDay(child, day, atSchool);
				addStudyPoint(child, subject, atSchool ? 2 : 1);
				level.sendParticles(ParticleTypes.ENCHANT, child.getX(), child.getEyeY() + 0.35, child.getZ(), 2, 0.2, 0.15, 0.2, 0.02);
				if (LAST_STUDY_DAY.getOrDefault(child.getUUID(), -1L) != day) {
					LAST_STUDY_DAY.put(child.getUUID(), day);
					VillagerDiary.record(level, child, atSchool ? "school" : "homework", subject);
				}
			}
		} else if (timeOfDay >= SCHOOL_TO && timeOfDay < PLAY_TO) {
			// Outdoor afternoon play with other children
			clearBook(child);
			if (child.getNavigation().isDone() && rng.nextFloat() < 0.35F) {
				BlockPos playSpot = pickPlaySpot(level, f, child, kids, rng);
				BehaviorUtils.setWalkAndLookTargetMemories(child, playSpot, PLAY_RUN, 1);
			}
			if (rng.nextFloat() < 0.06F) {
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, child.getX(), child.getEyeY() + 0.3, child.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
				ThoughtBubbles.show(level, child, ThoughtBubbles.HAPPY);
			}
		} else if (timeOfDay >= PLAY_TO && timeOfDay < HOMEWORK_TO) {
			// Quiet evening homework at home before bedtime
			BlockPos home = McaCompat.home(child).map(GlobalPos::pos).orElse(f.seat());
			if (child.position().distanceToSqr(Vec3.atCenterOf(home)) > 12.0) {
				clearBook(child);
				if (child.getNavigation().isDone()) {
					BehaviorUtils.setWalkAndLookTargetMemories(child, home, WALK, 1);
				}
				return;
			}
			holdBook(child);
			if (rng.nextFloat() < 0.05F) {
				String subject = subjectForDay(child, day + 3, false);
				addStudyPoint(child, subject, 1);
				if (timeOfDay > 11600L) {
					ThoughtBubbles.show(level, child, ThoughtBubbles.SLEEPY);
				}
			}
		} else {
			clearBook(child);
		}
	}

	private static BlockPos pickPlaySpot(ServerLevel level, Faction f, Villager child, List<Villager> kids, RandomSource rng) {
		if (kids.size() >= 2 && rng.nextBoolean()) {
			Villager friend = kids.get(rng.nextInt(kids.size()));
			if (!friend.getUUID().equals(child.getUUID())) {
				return friend.blockPosition().offset(rng.nextInt(5) - 2, 0, rng.nextInt(5) - 2);
			}
		}
		BlockPos raw = f.seat().offset(rng.nextInt(17) - 8, 0, rng.nextInt(17) - 8);
		return Loaded.made(level, raw) ? Construction.standable(level, raw, 2) : f.seat();
	}

	private static String subjectForDay(Villager child, long day, boolean atSchool) {
		// Slight affinity toward a favourite subject per child, rotating across lessons
		int fav = Math.abs(child.getUUID().hashCode()) % SUBJECTS.length;
		if (!atSchool || ((int) (day + fav) % 3) == 0) {
			return SUBJECTS[fav];
		}
		return SUBJECTS[(int) Math.floorMod(day + fav, SUBJECTS.length)];
	}

	private static void addStudyPoint(Villager child, String subject, int amount) {
		Map<String, Integer> map = new HashMap<>(child.getAttachedOrElse(STUDIES, Map.of()));
		map.put(subject, Math.min(50, map.getOrDefault(subject, 0) + amount));
		child.setAttached(STUDIES, Map.copyOf(map));
	}

	private static void graduate(ServerLevel level, Villager v) {
		v.setAttached(GRADUATED, true);
		clearBook(v);
		Map<String, Integer> studies = v.getAttachedOrElse(STUDIES, Map.of());
		if (studies.isEmpty()) {
			return;
		}
		String bestSubject = null;
		int bestScore = 0;
		int total = 0;
		for (Map.Entry<String, Integer> e : studies.entrySet()) {
			total += e.getValue();
			if (e.getValue() > bestScore) {
				bestScore = e.getValue();
				bestSubject = e.getKey();
			}
		}
		if (bestSubject == null) {
			return;
		}
		ResourceKey<VillagerProfession> professionKey = professionFor(bestSubject);
		if (v.getVillagerData().profession().is(VillagerProfession.NONE)) {
			Holder.Reference<VillagerProfession> holder = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(professionKey);
			v.setVillagerData(v.getVillagerData().withProfession(holder));
		}
		int bonusXp = Math.min(120, Math.max(10, total * 4));
		v.setVillagerXp(v.getVillagerXp() + bonusXp);
		McaCompat.cheer(v, 2);
		ThoughtBubbles.show(level, v, ThoughtBubbles.HAPPY);
		VillagerDiary.record(level, v, "graduated", bestSubject);
	}

	private static ResourceKey<VillagerProfession> professionFor(String subject) {
		return switch (subject) {
			case "reading" -> VillagerProfession.LIBRARIAN;
			case "farming" -> VillagerProfession.FARMER;
			case "smithing" -> VillagerProfession.TOOLSMITH;
			case "archery" -> VillagerProfession.FLETCHER;
			case "healing" -> VillagerProfession.CLERIC;
			case "cooking" -> VillagerProfession.BUTCHER;
			case "masonry" -> VillagerProfession.MASON;
			case "leatherworking" -> VillagerProfession.LEATHERWORKER;
			default -> VillagerProfession.FARMER;
		};
	}

	private static void holdBook(Villager v) {
		if (v.getMainHandItem().isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(Items.BOOK));
		}
	}

	private static void clearBook(Villager v) {
		if (v.getMainHandItem().is(Items.BOOK) && WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	private static @Nullable BlockPos findSchoolhouse(MinecraftServer server, Faction f) {
		for (Works.Built built : Works.of(server, f.id()).built()) {
			if (built.entry().equals("schoolhouse") && built.ruined() == 0) {
				return new BlockPos(
					(built.min().getX() + built.max().getX()) / 2,
					built.min().getY() + 1,
					(built.min().getZ() + built.max().getZ()) / 2);
			}
		}
		return null;
	}

	private static boolean playerNear(ServerLevel level, BlockPos pos) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(pos, WATCHED)) {
				return true;
			}
		}
		return false;
	}
}
