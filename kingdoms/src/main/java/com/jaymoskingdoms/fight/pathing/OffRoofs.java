package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Castle;
import com.jaymoskingdoms.CourtWitch;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.OutlawLords;
import com.jaymoskingdoms.SkyFolk;
import com.jaymoskingdoms.ZFighterFolk;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;

/**
 * Nobody spawns on a roof (Andy, 2026-12-17, woken in a camp's chains on a granite steeple with its folk and then the night's
 * skeletons brawling round him: "I need npcs as a whole to stop spawning on these roofs, the archers cant hit attacks from up
 * there, and melee brawls up there like this are not beneficial to anyone"). His picks (db {@code picks/andy} on the roofs
 * page):
 * <ul>
 * <li><b>Who</b> (r1): everyone who walks, people, animals and monsters ({@link #walks}): not flyers, swimmers or wall
 * climbers like spiders.</li>
 * <li><b>A roof</b> (r2, {@link #onRoof}): the top of something under the open sky with a room or a gap under it within
 * {@link Grounded#UNDER} blocks. Solid ground (a hill, a solid platform) isn't one, whatever it's made of.</li>
 * <li><b>Where they go</b> (r3): one placed on a roof is put on the nearest ground within {@link #NEAR} blocks instead (the
 * street beside, or the ground floor under the roof where there's room: {@link Grounded#groundAt}), else within {@link #FAR}
 * ({@link #placed}, from {@code ServerLevelRoofSpawnMixin}). A monster coming out of the dark by itself only goes where it
 * could have spawned anyway (dark enough, its own ground), and with no such ground near it isn't spawned at all
 * ({@link #turnedAway}, from {@code NaturalSpawnerMixin}).</li>
 * <li><b>Kept up</b> (e1, e2, {@link #keptUp}): a castle's archer posts on its walls and towers, anyone aboard a ship, the
 * sky folk's land, a chick in its nest, a snake let out of its log or off a neck, a snowman where somebody made it, and anything over water or open air (a dock, a ship, a sky island).</li>
 * <li><b>Already up there</b> (u1, {@link #tick}): one who has stood about on a roof for {@link #IDLE_TICKS} with nothing to
 * do walks down to the ground, the way it walks anywhere ({@link Stranded} lets its path take the drop). Never put there.
 * Anyone fighting, chasing or fleeing is left alone, so a fight taken up a roof stays up there.</li>
 * </ul>
 * Where you wake and start (w1) uses the same test, in {@link LifeStory}'s ground.
 */
public final class OffRoofs {
	/** How near (blocks) the ground is looked for first, and how far before a person is left where they were put. */
	public static final int NEAR = 16, FAR = 48;
	/** Past {@link #NEAR}, only every this many columns are looked at (a wide search is rare: a whole town of roofs). */
	static final int FAR_STEP = 2;
	/** The ground may be this far (blocks) above or below the roof. */
	static final int DROP = 20;
	/** How far down (blocks) under a roof's gap the ground must be: none by then is the sky, or a ship's hull over the sea. */
	static final int SKY_DEPTH = 32;
	/** A castle post this near (blocks) keeps whoever stands at it up there. */
	static final double POST_NEAR = 2.5;
	/** How often (ticks) the people on roofs are looked at; how long one stands about before walking down. */
	static final int EVERY = 40, IDLE_TICKS = 200;
	/** How long one may try to walk down before it's let be, and how long before it's tried again. */
	static final long TRY_TICKS = 1200L, REST_TICKS = 6000L;
	/** Hurt this lately (ticks), one is fleeing or fighting: left alone. */
	static final int HURT_LATELY = 200;
	/** How many ground spots a way down is looked for to; the pace down. */
	static final int PATH_TRIES = 4;
	static final float WALK_SPEED = 0.6F;
	/** How often (ticks) the castles' posts are gathered again. */
	static final int POSTS_EVERY = 600;

	/** Per mob on a roof: when and where it was first seen idle there, when it set off down (0: not yet), and the spot it walks to. */
	private record Up(long since, long setOff, @Nullable BlockPos to, BlockPos first) {
	}

	private static final Map<UUID, Up> UP = new HashMap<>();
	/** Those let be after failing to get down, until (game time). */
	private static final Map<UUID, Long> RESTING = new HashMap<>();
	private static List<BlockPos> posts = List.of();
	private static long postsAt = Long.MIN_VALUE;

	private OffRoofs() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(OffRoofs::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			UP.clear();
			RESTING.clear();
			posts = List.of();
			postsAt = Long.MIN_VALUE;
		});
	}

	// ---- what a roof is ------------------------------------------------------------------------------------------

	/** Whether {@code mob} walks on the ground: not a flyer (the Solmeri, who live on terraces and roofs, are), a swimmer or a wall climber. */
	static boolean walks(Mob mob) {
		return !mob.entityTags().contains(ZFighterFolk.SOLMERI_TAG) && mob.getNavigation() instanceof GroundPathNavigation && !(mob.getNavigation() instanceof WallClimberNavigation);
	}

	/**
	 * Whether one standing at {@code feet} is on a roof: under the open sky, on something with a room or a gap under it within
	 * {@link Grounded#UNDER} blocks, and with ground under that (no ground within {@link #SKY_DEPTH}, or water first, is sky land
	 * or a ship or a dock: not a roof).
	 */
	public static boolean onRoof(ServerLevel level, BlockPos feet) {
		if (!Loaded.made(level, feet)) {
			return false;
		}
		BlockPos floor = solid(level, feet) ? feet : feet.below();
		if (!solid(level, floor)) {
			return false;
		}
		// Market awnings can have a post directly underfoot or another roof above them.
		if (level.getBlockState(floor).is(net.minecraft.tags.BlockTags.WOOL) && !SkyFolk.at(level, floor)) {
			for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				BlockPos beside = floor.relative(side);
				if (Loaded.made(level, beside) && solid(level, beside) && !solid(level, beside.below()) && !solid(level, beside.below(2))) {
					return true;
				}
			}
		}
		if (!level.canSeeSky(floor.above()) || Grounded.solidUnder(level, floor)) {
			return false;
		}
		if (SkyFolk.at(level, floor)) {
			return false;
		}
		// (under the gap: the ground the building stands on, not the sea or the sky)
		boolean gap = false;
		for (int dy = 1; dy <= SKY_DEPTH; dy++) {
			BlockPos p = floor.below(dy);
			if (!level.isInValidBounds(p)) {
				return false;
			}
			if (!level.getFluidState(p).isEmpty()) {
				return false;
			}
			if (solid(level, p)) {
				if (gap) {
					return true;
				}
			} else {
				gap = true;
			}
		}
		return false;
	}

	private static boolean solid(ServerLevel level, BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** Whether {@code mob}, up at {@code feet}, belongs there: aboard a ship, a chick in an eagle's nest, a young cassowary (it hatches in its nest), a snake just out of its log or off its owner's neck, a snowman or snow golem (somebody made it there), a false Gatekeeper or an image of him (called into a fight already up there), an outlaw lord or one of his men (his castle's galleries are their posts), the blood witch at a haunted court (by its throne), or at one of a castle's archer posts. */
	static boolean keptUp(ServerLevel level, Mob mob, BlockPos feet) {
		if (com.jaymoskingdoms.sailing.Ships.aboard(mob) != null || com.jaymoskingdoms.primal.EagleNests.nestling(mob)
			|| mob instanceof com.jaymoskingdoms.primal.Cassowary bird && bird.isBaby()
			|| mob instanceof com.jaymoskingdoms.primal.LogSnake snake && snake.justOut()
			|| mob instanceof net.minecraft.world.entity.animal.golem.SnowGolem || mob instanceof com.jaymoskingdoms.starlight.boss.FalseGatekeeper
			|| mob instanceof com.jaymoskingdoms.starlight.boss.GatekeeperImage || OutlawLords.is(mob) || OutlawLords.man(mob) || CourtWitch.is(mob)) {
			return true;
		}
		if (!Downed.isGuard(mob)) {
			return false;
		}
		for (BlockPos post : posts(level.getServer())) {
			if (post.distToCenterSqr(feet.getX() + 0.5, feet.getY() + 0.5, feet.getZ() + 0.5) <= POST_NEAR * POST_NEAR) {
				return true;
			}
		}
		return false;
	}

	/** Every castle's archer posts (walls, towers, watchtowers), gathered now and then. */
	private static List<BlockPos> posts(MinecraftServer server) {
		long now = server.getTickCount();
		if (now - postsAt >= POSTS_EVERY || now < postsAt) {
			List<BlockPos> all = new ArrayList<>();
			for (Faction f : Factions.all(server)) {
				Castle.Keep keep = Factions.keep(server, f.id());
				if (keep != null) {
					all.addAll(keep.posts());
				}
			}
			posts = all;
			postsAt = now;
		}
		return posts;
	}

	/**
	 * The ground nearest {@code from} within {@code far} blocks (and {@link #DROP} up or down) where {@code ok} holds: a column's
	 * open ground, or the ground floor under its roof. Null if there's none in land that's loaded.
	 */
	static @Nullable BlockPos ground(ServerLevel level, BlockPos from, int far, Predicate<BlockPos> ok) {
		for (int r = 0; r <= far; r++) {
			int step = r > NEAR ? FAR_STEP : 1;
			BlockPos best = null;
			double bestD = Double.MAX_VALUE;
			for (int dx = -r; dx <= r; dx += step) {
				for (int dz = -r; dz <= r; dz += step) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					BlockPos at = Grounded.groundAt(level, from.offset(dx, 0, dz));
					if (at == null || Math.abs(at.getY() - from.getY()) > DROP || !ok.test(at)) {
						continue;
					}
					double d = at.distSqr(from);
					if (d < bestD) {
						best = at;
						bestD = d;
					}
				}
			}
			if (best != null) {
				return best;
			}
		}
		return null;
	}

	/**
	 * {@code at}, or if that's a roof the nearest open street to it: for carts and travelers set down on the top of a column.
	 * Straight down off the roof would be a room of the house, too small for a horse. {@code at} itself if there's none near.
	 */
	public static BlockPos street(ServerLevel level, BlockPos at) {
		if (!onRoof(level, at)) {
			return at;
		}
		BlockPos open = ground(level, at, FAR, p -> level.canSeeSky(p) && !onRoof(level, p));
		return open == null ? at : open;
	}

	/**
	 * The top of the column {@code step} blocks from {@code here} along {@code way}, or past the house there if that's a roof:
	 * for a cart helped over what stops it. Always further on, never past {@code most}, so it can't be set back where it stuck.
	 */
	public static BlockPos ahead(ServerLevel level, Vec3 here, Vec3 way, double step, double most) {
		BlockPos first = null;
		for (double d = Math.min(step, most); ; d = Math.min(d + 2.0, most)) {
			BlockPos column = BlockPos.containing(here.add(way.scale(d)));
			if (first != null && !Loaded.made(level, column)) {
				return first;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!onRoof(level, at)) {
				return at;
			}
			first = first == null ? at : first;
			if (d >= most || d >= step + 24.0) {
				return first;
			}
		}
	}

	// ---- a spawn -----------------------------------------------------------------------------------------------------

	/**
	 * From {@code ServerLevelRoofSpawnMixin}, before {@code entity} is added to {@code level}: one who walks, put on a roof,
	 * is put on the ground near by instead; left where it was only when there's none within {@link #FAR}.
	 */
	public static void placed(ServerLevel level, Entity entity) {
		if (!(entity instanceof Mob mob) || mob.isPassenger() || mob.isNoAi() || !walks(mob)) {
			return;
		}
		BlockPos feet = mob.blockPosition();
		if ((!crowded(level, mob, feet) && !(mob instanceof AbstractHorse horse && level.getNearestPlayer(horse, 5.0) == null && cooped(level, horse, feet)) && !onRoof(level, feet))
			|| keptUp(level, mob, feet)) {
			return;
		}
		relocate(level, mob, feet);
	}

	/**
	 * Whether {@code mob} arrives in a town on top of a crowd: two people or more there already. One alone may be who it was
	 * made from (a villager turning) or a partner in a scene, and a child stays by its parents.
	 */
	private static boolean crowded(ServerLevel level, Mob mob, BlockPos feet) {
		return NpcPace.humanoid(mob) && !mob.isBaby() && Factions.at(level.getServer(), level, feet) != null
			&& level.getEntities(mob, mob.getBoundingBox().inflate(0.8, 0, 0.8),
			e -> e instanceof Mob && e.isAlive() && NpcPace.humanoid(e)).size() >= 2;
	}

	/**
	 * Whether {@code horse} is under a town's roof too low for it and a rider, and nobody keeps it there: not a foal,
	 * ridden or tied, and no hay or gate near by, as every stable and pen has.
	 */
	private static boolean cooped(ServerLevel level, AbstractHorse horse, BlockPos feet) {
		if (horse.isBaby() || horse.isVehicle() || horse.isLeashed() || level.canSeeSky(feet)
			|| Factions.at(level.getServer(), level, feet) == null
			|| level.noCollision(horse, horse.getBoundingBox().expandTowards(0, 1.5, 0))) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(feet.offset(-5, -1, -5), feet.offset(5, 2, 5))) {
			if (Loaded.made(level, p) && (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.HAY_BLOCK)
				|| level.getBlockState(p).is(net.minecraft.tags.BlockTags.FENCE_GATES))) {
				return false;
			}
		}
		return true;
	}

	/** Check the whole body, including a rider's headroom, before moving anyone. */
	private static boolean room(ServerLevel level, Mob mob, BlockPos at, double spacing) {
		var box = mob.getBoundingBox().move(Vec3.atBottomCenterOf(at).subtract(mob.position()));
		if (mob instanceof AbstractHorse) {
			box = box.expandTowards(0, 1.5, 0);
		}
		return level.noCollision(mob, box) && level.getEntities(mob, box.inflate(spacing, 0, spacing),
			e -> e instanceof Mob && e.isAlive()).isEmpty();
	}

	private static void relocate(ServerLevel level, Mob mob, BlockPos feet) {
		// Vary the street for each arrival so a crowd does not reform at the nearest doorway.
		Faction town = Factions.at(level.getServer(), level, feet);
		BlockPos to = null;
		if (town != null && (NpcPace.humanoid(mob) || mob instanceof AbstractHorse)) {
			for (int i = 0; i < 32; i++) {
				BlockPos at = Grounded.groundAt(level, feet.offset(level.getRandom().nextInt(49) - 24, 0, level.getRandom().nextInt(49) - 24));
				if (at != null && Math.abs(at.getY() - feet.getY()) <= DROP && level.canSeeSky(at)
					&& Factions.at(level.getServer(), level, at) == town
					&& !onRoof(level, at) && room(level, mob, at, 2.0)) {
					to = at;
					break;
				}
			}
		}
		if (to == null) {
			to = ground(level, feet, FAR, at -> (!(mob instanceof AbstractHorse) || level.canSeeSky(at))
				&& !onRoof(level, at) && room(level, mob, at, 0));
		}
		if (to != null) {
			mob.snapTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, mob.getYRot(), mob.getXRot());
		}
	}

	/**
	 * From {@code NaturalSpawnerMixin}: {@code entity}, coming out of the dark by itself, is on a roof. True if it isn't to spawn
	 * at all (no ground near where it could have spawned); else it's moved there (or wasn't on a roof) and spawns.
	 */
	public static boolean turnedAway(ServerLevel level, Entity entity) {
		if (!(entity instanceof Mob mob) || mob.isPassenger() || !walks(mob)) {
			return false;
		}
		BlockPos feet = mob.blockPosition();
		if (!onRoof(level, feet) || keptUp(level, mob, feet)) {
			return false;
		}
		@SuppressWarnings("unchecked")
		EntityType<Mob> type = (EntityType<Mob>) mob.getType();
		BlockPos to = ground(level, feet, NEAR, p -> SpawnPlacements.isSpawnPositionOk(type, level, p)
			&& SpawnPlacements.checkSpawnRules(type, level, EntitySpawnReason.NATURAL, p, level.getRandom()));
		if (to == null) {
			return true;
		}
		mob.snapTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, mob.getYRot(), mob.getXRot());
		return false;
	}

	// ---- those up there already ----------------------------------------------------------------------------------------

	/** From {@code Workers.step}: true while {@code mob} walks down off a roof (its brain waits). */
	public static boolean brainStep(Mob mob) {
		if (UP.isEmpty()) {
			return false;
		}
		Up up = UP.get(mob.getUUID());
		return up != null && up.setOff() != 0L;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		Map<UUID, Up> seen = new HashMap<>();
		for (ServerLevel level : server.getAllLevels()) {
			long now = level.getGameTime();
			for (PathfinderMob m : level.getEntities(EntityTypeTest.forClass(PathfinderMob.class),
				m -> m.isAlive() && m.onGround() && !m.isPassenger() && level.isPositionEntityTicking(m.blockPosition()))) {
				UUID id = m.getUUID();
				Long resting = RESTING.get(id);
				if (resting != null && now < resting) {
					continue;
				}
				// An earlier arrival can be wedged under a market stall.
				if (m instanceof AbstractHorse horse && !horse.isTamed() && cooped(level, horse, m.blockPosition()) && idle(m)) {
					relocate(level, m, m.blockPosition());
					RESTING.put(id, now + REST_TICKS);
					continue;
				}
				if (!walks(m) || !level.canSeeSky(m.blockPosition()) && !level.canSeeSky(m.blockPosition().above())
					&& !level.getBlockState(m.blockPosition().below()).is(net.minecraft.tags.BlockTags.WOOL)) {
					continue;
				}
				BlockPos feet = m.blockPosition();
				if (!onRoof(level, feet) || !idle(m) || keptUp(level, m, feet)) {
					continue;
				}
				Up was = UP.get(id);
				Up up = was != null ? was : new Up(now, 0L, null, feet);
				if (now - up.since() >= IDLE_TICKS) {
					BlockPos first = up.first();
					up = walkDown(level, m, up, now);
					if (up == null) {
						// (stuck up there in a town, and not going about something: set down in the street)
						if ((NpcPace.humanoid(m) || m instanceof AbstractHorse) && feet.closerThan(first, 2.0)
							&& Factions.at(server, level, feet) != null) {
							m.getNavigation().stop();
							relocate(level, m, feet);
						}
						RESTING.put(id, now + REST_TICKS);
						continue;
					}
				}
				seen.put(id, up);
			}
		}
		// (anyone not seen idle on a roof this look is down, busy or gone)
		UP.clear();
		UP.putAll(seen);
		if (!RESTING.isEmpty() && server.getTickCount() % (EVERY * 50) == 0) {
			long now = server.overworld().getGameTime();
			for (Iterator<Map.Entry<UUID, Long>> it = RESTING.entrySet().iterator(); it.hasNext(); ) {
				if (it.next().getValue() <= now) {
					it.remove();
				}
			}
		}
	}

	/** Whether {@code m} has nothing to do: not fighting, chasing or fleeing, not held, tied, down, asleep or busy. */
	private static boolean idle(PathfinderMob m) {
		if (!MakeWay.mayMove(m) || m.isLeashed() || m.isAggressive() || Downed.isDowned(m) || Captives.bound(m) || Stranded.marked(m)
			|| Elbowroom.brainStep(m)) {
			return false;
		}
		if (m.getLastHurtByMob() != null && m.tickCount - m.getLastHurtByMobTimestamp() < HURT_LATELY) {
			return false;
		}
		if (m instanceof Villager v && (Frights.scared(v.getUUID()) || v.getBrain().hasMemoryValue(MemoryModuleType.HURT_BY)
			|| v.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET))) {
			return false;
		}
		return true;
	}

	/** {@code m} sets off (or keeps on) down to the ground; null if it has no way down, or has tried too long. */
	private static @Nullable Up walkDown(ServerLevel level, PathfinderMob m, Up up, long now) {
		if (up.setOff() != 0L && now - up.setOff() > TRY_TICKS) {
			return null;
		}
		BlockPos to = up.to();
		if (to == null || m.getNavigation().isDone()) {
			// (its path may take a drop of a few blocks, lowered down rather than leapt: Stranded)
			Stranded.mark(m, now);
			to = way(level, m, to);
			if (to == null) {
				return null;
			}
		}
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK_SPEED, 0);
		}
		if (m.getNavigation().isDone()) {
			m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, WALK_SPEED);
		}
		return new Up(up.since(), up.setOff() != 0L ? up.setOff() : now, to, up.first());
	}

	/** A ground spot near {@code m} it can walk to ({@code was} first, if it still can), or null. */
	private static @Nullable BlockPos way(ServerLevel level, PathfinderMob m, @Nullable BlockPos was) {
		BlockPos feet = m.blockPosition();
		List<BlockPos> tried = new ArrayList<>();
		if (was != null) {
			tried.add(was);
		}
		for (int i = tried.size(); i < PATH_TRIES; i++) {
			BlockPos next = ground(level, feet, NEAR, p -> !tried.contains(p) && !onRoof(level, p) && room(level, m, p, 0.5));
			if (next == null) {
				break;
			}
			tried.add(next);
		}
		for (BlockPos p : tried) {
			Path path = m.getNavigation().createPath(p, 0);
			if (path != null && path.canReach()) {
				return p;
			}
		}
		return null;
	}
}
