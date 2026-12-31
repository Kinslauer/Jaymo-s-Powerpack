package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.ShutIn;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Runtime roles and hooks for the five civic town buildings ({@link JobHalls}, {@link Buildings}):
 * <ul>
 * <li><b>Village Schoolhouse</b> ({@value #SCHOOLHOUSE}): distinct from Weapon Forms' {@code training_hall}; staffed by
 * a {@link Professions#TEACHER} who holds daytime lessons for village children.</li>
 * <li><b>Archery Range</b> ({@value #ARCHERY_RANGE}): outdoor target lanes beside the barracks where off-duty town
 * archers step up to practise shooting at target blocks.</li>
 * <li><b>Town Library</b> ({@value #TOWN_LIBRARY}): dedicated reading hall (distinct from {@link Library}, the masons'
 * pattern-book catalogue) wired into {@link Research} and visited by idle townsfolk.</li>
 * <li><b>Mage Tower</b> ({@value #MAGE_TOWER}): wizard's tower anchoring {@link CourtWizards} and strengthening
 * {@link com.jaymoskingdoms.forms.WizardTrials}.</li>
 * <li><b>Ranch &amp; Livestock Yard</b> ({@value #RANCH}): upgrades {@code pen} with divided paddocks, feed storage and
 * a {@link Professions#RANCHER} who breeds livestock in turns, shears sheep and milks cows alongside {@link Slaughter}
 * and {@link Farmers}.</li>
 * </ul>
 */
public final class CivicHalls {
	public static final String SCHOOLHOUSE = "schoolhouse";
	public static final String ARCHERY_RANGE = "archery_range";
	public static final String TOWN_LIBRARY = "town_library";
	public static final String MAGE_TOWER = "mage_tower";
	public static final String RANCH = "ranch";

	/** Tag given to village children who have attended daytime schoolhouse lessons. */
	static final String SCHOOLED_TAG = "jaymoskingdoms_schooled";

	/** How often town-wide civic routines (archery practice, library reading) run (ticks). */
	static final int TICK_EVERY = 100;
	/** Daytime school hours (in-game ticks of the day). */
	static final long SCHOOL_FROM = 1000L, SCHOOL_TO = 9000L;
	/** How often a teacher runs a lesson pulse or a rancher completes a livestock task (ticks). */
	static final int LESSON_EVERY = 400, RANCH_EVERY = 300, ARCHERY_EVERY = 160;
	/** How close a worker must be to their hall's middle to count as on-site (blocks), and walk speed. */
	static final double AT_HALL = 5.5, AT_RANCH = 10.0;
	static final float WALK = 0.5F;
	/** Ranch herd limits: breed a kind while below this count; shear up to this much wool. */
	static final int RANCH_BREED_BELOW = 6, WOOL_MOST = 3;
	/** Search radius around a ranch for livestock (blocks). */
	static final double RANCH_HERD_RANGE = 14.0;
	/** Bonus caster XP awarded when passing a wizard trial in a realm with a Mage Tower. */
	public static final int MAGE_TOWER_TRIAL_BONUS = 10;

	private static final Map<UUID, Long> LAST_ACT = new HashMap<>();

	private CivicHalls() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CivicHalls::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_ACT.clear());
	}

	// ---- building lookups -------------------------------------------------------------------------------------------

	/** Whether {@code f} has at least one standing building of catalogue id {@code entry}. */
	public static boolean hasBuilding(MinecraftServer server, int factionId, String entry) {
		for (Works.Built b : Works.of(server, factionId).built()) {
			if (b.ruined() == 0L && b.entry().equals(entry)) {
				return true;
			}
		}
		return false;
	}

	/** Center of {@code f}'s nearest standing {@code entry} to {@code from}, or null if none stands. */
	public static @Nullable BlockPos nearest(MinecraftServer server, Faction f, String entry, BlockPos from) {
		Works.Built b = nearestBuilt(server, f, entry, from);
		return b == null ? null : center(b);
	}

	static Works.@Nullable Built nearestBuilt(MinecraftServer server, Faction f, String entry, BlockPos from) {
		Works.Built best = null;
		double bestD = Double.MAX_VALUE;
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (b.ruined() != 0L || !b.entry().equals(entry)) {
				continue;
			}
			double d = center(b).distSqr(from);
			if (d < bestD) {
				best = b;
				bestD = d;
			}
		}
		return best;
	}

	static BlockPos center(Works.Built b) {
		return new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY() + 1, (b.min().getZ() + b.max().getZ()) / 2);
	}

	/** Whether {@code pos} lies inside a standing {@value #TOWN_LIBRARY} of any active settlement. */
	static boolean inTownLibrary(ServerLevel level, BlockPos pos) {
		MinecraftServer server = level.getServer();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN) {
				continue;
			}
			for (Works.Built b : Works.of(server, f.id()).built()) {
				if (b.ruined() == 0L && b.entry().equals(TOWN_LIBRARY)
					&& pos.getX() >= b.min().getX() - 1 && pos.getX() <= b.max().getX() + 1
					&& pos.getZ() >= b.min().getZ() - 1 && pos.getZ() <= b.max().getZ() + 1
					&& pos.getY() >= b.min().getY() && pos.getY() <= b.min().getY() + 8) {
					return true;
				}
			}
		}
		return false;
	}

	/** Standing {@value #MAGE_TOWER} center for {@code factionId}, or null. */
	static @Nullable BlockPos mageTower(MinecraftServer server, int factionId) {
		Faction f = Factions.get(server, factionId);
		return f == null || f.fallen() ? null : nearest(server, f, MAGE_TOWER, f.seat());
	}

	// ---- professions ------------------------------------------------------------------------------------------------

	static boolean isTeacher(Villager v) {
		return !v.isBaby() && v.getVillagerData().profession().value() == Professions.TEACHER;
	}

	static boolean isRancher(Villager v) {
		return !v.isBaby() && v.getVillagerData().profession().value() == Professions.RANCHER;
	}

	// ---- teacher: daytime lessons at the schoolhouse ----------------------------------------------------------------

	/** By day: the town's teacher walks to the schoolhouse and gathers village children for lessons. */
	static void workTeacher(ServerLevel level, Faction f, Villager v, long now) {
		if (v.isSleeping()) {
			return;
		}
		long timeOfDay = Royals.timeOfDay(level);
		if (timeOfDay < SCHOOL_FROM || timeOfDay > SCHOOL_TO) {
			return;
		}
		BlockPos school = nearest(level.getServer(), f, SCHOOLHOUSE, v.blockPosition());
		if (school == null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(school);
		if (v.position().distanceToSqr(at) > AT_HALL * AT_HALL) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(school, WALK, 1));
			return;
		}
		// call village children in the settlement to the schoolhouse desks
		List<Villager> kids = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			c -> c.isAlive() && c.isBaby() && !c.isSleeping());
		int present = 0;
		for (Villager kid : kids) {
			if (kid.position().distanceToSqr(at) > AT_HALL * AT_HALL) {
				kid.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(school, WALK, 2));
			} else {
				present++;
				kid.getLookControl().setLookAt(v, 30.0F, 30.0F);
			}
		}
		if (now - LAST_ACT.getOrDefault(v.getUUID(), 0L) < LESSON_EVERY) {
			return;
		}
		LAST_ACT.put(v.getUUID(), now);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.7F, 1.0F);
		if (present > 0) {
			for (Villager kid : kids) {
				if (kid.position().distanceToSqr(at) <= AT_HALL * AT_HALL) {
					kid.addTag(SCHOOLED_TAG);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, kid.getX(), kid.getY() + 1.2, kid.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
				}
			}
		}
	}

	// ---- rancher: breeding, shearing and milking at the ranch -------------------------------------------------------

	/** By day: the town's rancher tends livestock at the ranch (or starter pen), breeding, shearing and milking. */
	static void workRancher(ServerLevel level, Faction f, Villager v, long now) {
		if (v.isSleeping()) {
			return;
		}
		BlockPos yard = nearest(level.getServer(), f, RANCH, v.blockPosition());
		if (yard == null) {
			yard = nearest(level.getServer(), f, "pen", v.blockPosition());
		}
		if (yard == null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(yard);
		if (v.position().distanceToSqr(at) > AT_RANCH * AT_RANCH) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(yard, WALK, 2));
			return;
		}
		if (now - LAST_ACT.getOrDefault(v.getUUID(), 0L) < RANCH_EVERY) {
			return;
		}
		List<Animal> herd = level.getEntitiesOfClass(Animal.class, new AABB(yard).inflate(RANCH_HERD_RANGE, 4.0, RANCH_HERD_RANGE),
			a -> a.isAlive() && isLivestock(a) && !a.hasCustomName() && !a.isLeashed());
		if (herd.isEmpty()) {
			return;
		}
		LAST_ACT.put(v.getUUID(), now);
		// 1. heal any bruised livestock
		for (Animal a : herd) {
			if (a.getHealth() < a.getMaxHealth()) {
				a.heal(4.0F);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(ParticleTypes.HEART, a.getX(), a.getY() + 0.8, a.getZ(), 3, 0.2, 0.2, 0.2, 0.0);
				return;
			}
		}
		// 2. shear a ready sheep into town storage
		if (Storage.loaded(level, f)) {
			for (Animal a : herd) {
				if (a instanceof Sheep sheep && sheep.readyForShearing() && !ShutIn.playerBuilt(level, sheep.blockPosition())) {
					Item wool = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(sheep.getColor().getName() + "_wool")).orElse(Items.STRING);
					sheep.setSheared(true);
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, sheep, SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.9F, 1.0F);
					Storage.put(level, f, new ItemStack(wool, 1 + level.getRandom().nextInt(WOOL_MOST)));
					return;
				}
			}
			// 3. milk a cow if town storage holds an empty bucket
			if (Storage.count(level, f, Items.BUCKET) > 0) {
				for (Animal a : herd) {
					if (a instanceof AbstractCow cow && !cow.isBaby()) {
						ItemStack bucket = Storage.take(level, f, Items.BUCKET, 1);
						if (!bucket.isEmpty()) {
							v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
							level.playSound(null, cow, SoundEvents.COW_MILK, SoundSource.NEUTRAL, 0.8F, 1.0F);
							Storage.put(level, f, new ItemStack(Items.MILK_BUCKET, 1));
							return;
						}
					}
				}
			}
		}
		// 4. breed any livestock kind below RANCH_BREED_BELOW in turns
		Map<Class<?>, List<Animal>> byKind = new HashMap<>();
		for (Animal a : herd) {
			byKind.computeIfAbsent(a.getClass(), k -> new ArrayList<>()).add(a);
		}
		for (List<Animal> kind : byKind.values()) {
			if (kind.size() >= RANCH_BREED_BELOW) {
				continue;
			}
			List<Animal> ready = kind.stream().filter(a -> !a.isBaby() && a.getAge() == 0 && a.canFallInLove()).toList();
			if (ready.size() >= 2) {
				ready.get(0).setInLove(null);
				ready.get(1).setInLove(null);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(ParticleTypes.HEART, ready.get(0).getX(), ready.get(0).getY() + 0.8, ready.get(0).getZ(), 4, 0.3, 0.2, 0.3, 0.0);
				return;
			}
		}
	}

	private static boolean isLivestock(Animal a) {
		return a instanceof AbstractCow || a instanceof Pig || a instanceof Sheep || a instanceof Chicken;
	}

	// ---- town-wide tick: archery range practice & town library leisure ----------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % TICK_EVERY != 0 || level.players().isEmpty()) {
			return;
		}
		long timeOfDay = Royals.timeOfDay(level);
		if (timeOfDay < Jobs.WORK_FROM || timeOfDay >= Jobs.WORK_TO) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			tickArcheryRange(level, f, now);
			tickTownLibrary(level, f);
		}
	}

	/** Off-duty town archers practise shooting at target blocks inside the settlement's archery range. */
	private static void tickArcheryRange(ServerLevel level, Faction f, long now) {
		Works.Built range = nearestBuilt(level.getServer(), f, ARCHERY_RANGE, f.seat());
		if (range == null || !Loaded.made(level, range.min(), range.max())) {
			return;
		}
		BlockPos target = findTarget(level, range);
		if (target == null) {
			return;
		}
		BlockPos firingSpot = firingLine(range, target);
		Vec3 firingVec = Vec3.atBottomCenterOf(firingSpot);
		List<Worker> archers = Workers.near(level, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			w -> w.isAlive() && w.factionId() == f.id() && w.role() == Folk.ARCHER);
		for (Worker w : archers) {
			PathfinderMob mob = w.mob();
			// leave wall-posted archers (homeRadius <= 1), fighting archers, or busy/sleeping ones at their posts
			if (mob.isSleeping() || mob.isPassenger() || Downed.isDowned(mob) || Rulers.target(mob) != null
				|| (mob.hasHome() && mob.getHomeRadius() <= 1)) {
				continue;
			}
			if (mob.position().distanceToSqr(firingVec) > 16.0) {
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(firingVec.x, firingVec.y, firingVec.z, 0.65);
				}
				continue;
			}
			if (now - LAST_ACT.getOrDefault(mob.getUUID(), 0L) < ARCHERY_EVERY) {
				continue;
			}
			LAST_ACT.put(mob.getUUID(), now);
			mob.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
			Arrow arrow = new Arrow(level, mob, new ItemStack(Items.ARROW), null);
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
			Vec3 dir = Vec3.atCenterOf(target).subtract(mob.getX(), mob.getEyeY() - 0.1, mob.getZ());
			double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
			arrow.shoot(dir.x, dir.y + horiz * 0.15, dir.z, 1.5F, 2.5F);
			level.addFreshEntity(arrow);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.7F, 1.0F);
			return;
		}
	}

	private static @Nullable BlockPos findTarget(ServerLevel level, Works.Built range) {
		List<BlockPos> targets = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(range.min(), range.max().above(4))) {
			if (level.getBlockState(p).is(Blocks.TARGET)) {
				targets.add(p.immutable());
			}
		}
		return targets.isEmpty() ? null : targets.get(level.getRandom().nextInt(targets.size()));
	}

	/** A standing spot on the opposite end of {@code range} from {@code target}. */
	private static BlockPos firingLine(Works.Built range, BlockPos target) {
		int midX = (range.min().getX() + range.max().getX()) / 2;
		int midZ = (range.min().getZ() + range.max().getZ()) / 2;
		int dx = Integer.compare(midX, target.getX());
		int dz = Integer.compare(midZ, target.getZ());
		int fx = dx == 0 ? target.getX() : dx > 0 ? range.max().getX() - 2 : range.min().getX() + 2;
		int fz = dz == 0 ? target.getZ() : dz > 0 ? range.max().getZ() - 2 : range.min().getZ() + 2;
		return new BlockPos(fx, range.min().getY() + 1, fz);
	}

	/** Idle grown townsfolk occasionally visit a standing town library to read. */
	private static void tickTownLibrary(ServerLevel level, Faction f) {
		BlockPos lib = nearest(level.getServer(), f, TOWN_LIBRARY, f.seat());
		if (lib == null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(lib);
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Visitors.is(v)
				&& (v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)));
		for (Villager v : folk) {
			if (v.position().distanceToSqr(at) <= AT_HALL * AT_HALL) {
				if (level.getRandom().nextInt(6) == 0) {
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.45F, 1.0F);
				}
			} else if (level.getRandom().nextInt(12) == 0 && !v.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
				v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(lib, WALK, 2));
				break;
			}
		}
	}
}
