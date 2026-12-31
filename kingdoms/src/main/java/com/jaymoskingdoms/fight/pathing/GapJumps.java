package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.fight.tactics.FindAWay;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Temperaments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.533) Humanoids jump gaps. Andy's clip: two hired villagers following him stopped dead at the lip of a trench a
 * couple of blocks wide that he had just jumped. Vanilla's pathfinder only walks, steps up a block and drops; it never
 * plans a jump across empty air, so the best path it finds ends at the near edge and the mob stands there.
 *
 * <p>So when a walking humanoid (an MCA villager, our folk, an illager, a zombie, a skeleton, a piglin...) has walked to
 * the end of a path that falls short of where it was going, and where it was going is still a way off, it looks across
 * toward it (straight on and a few angles either side) for ground on the far side of a drop, up to {@link #REACH} blocks
 * away, a block higher at most or {@link #DROP} lower, with the air clear for its body all the way over. If there is
 * some, closer to its goal than it is now, it takes a running jump at it, sized to land there, and paths on from the
 * other side. It won't jump onto lava, fire, magma or cactus, or out of water, nor onto a roof or any floor with a room
 * under it ({@link #HOLLOW_DEPTH}). With no jump to be had and where it was going below it, it's stranded up there and
 * climbs down ({@link Stranded}).
 *
 * <p>After Mobs Attempt Parkour (Barribob, CC0): the beasts that would try it jump too ({@link #LEAPERS}: spiders,
 * golems, creepers, silverfish, endermites, endermen), each as far as its legs carry ({@link #reach}: a zombie only a
 * block-wide gap); a strip of water, fire, lava or berry bushes in the way counts as a gap; and a path that wades
 * through water just ahead is jumped over where the far side is in reach ({@link #wetAhead}). The undead are clumsy at it
 * (Jaymo's Powers' {@code UndeadLeaps}, by {@link PowersCompat#undeadLeap}): a zombie mostly comes up short, loses a limb
 * in the fall or struggles in the gap till day; a skeleton falls short half the time and may catch the edge and pull up.
 */
public final class GapJumps {
	/** How often (in ticks) a mob at the end of a short path looks for a jump. */
	static final int LOOK_EVERY = 5;
	/** After a jump (or a look that found nothing), it waits this long before the next look. */
	static final int AFTER_JUMP = 30, AFTER_NOTHING = 20;
	/** It must be this close (across) to its path's last step to count as standing at the end of it. */
	static final double AT_END = 1.3;
	/** And where it was going must still be at least this far off (across). */
	static final double STILL_FAR = 2.5;
	/** The landing must leave it at least this much closer to its goal. */
	static final double GAIN = 1.5;
	/** Farthest landing (blocks across from where it stands), the nearest to look at, and the step between looks. */
	static final double REACH = 5.0, NEAREST = 1.5, STEP = 0.5;
	/** Landings this much higher at most, this much lower at most. */
	static final int RISE = 1, DROP = 3;
	/** A drop at least this deep between here and the landing makes it a gap (a shallower dip the pathfinder walks). */
	static final int GAP_DEPTH = 2;
	/**
	 * No landing with a room's worth of air under its floor this near below (a roof, an upper storey, a bridge): a jump
	 * onto a roof left villagers walking it with no way down (Andy, 2026-11-24, "stuck on buildings").
	 */
	static final int HOLLOW_DEPTH = 4;
	/** No jump to be had and where it was going at least this far below: it's stranded up there ({@link Stranded}). */
	static final int STRANDED_BELOW = 2;
	/** Angles (degrees) off the straight line to its goal that it looks along, best first. */
	static final int[] ANGLES = {0, 20, -20, 40, -40, 65, -65, 90, -90};
	/** The jump: upward speed, the most sideways speed it can put into one, and how far past the landing's middle it aims. */
	static final double JUMP = 0.45, TOP_SPEED = 0.8, OVERSHOOT = 0.3;
	/** Vanilla's air physics: sideways drag per tick, gravity and vertical drag. */
	static final double AIR_DRAG = 0.91, GRAVITY = 0.08, FALL_DRAG = 0.98;

	/** The beasts that jump gaps too (data/jaymoskingdoms/tags/entity_type/gap_leapers.json). */
	static final TagKey<EntityType<?>> LEAPERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("gap_leapers"));
	/** How far a jump carries by the mob's walking speed: under the first speed, under the second, and faster (blocks across). */
	static final double SLOW_SPEED = 0.24, MID_SPEED = 0.3, SLOW_REACH = 4.0, MID_REACH = 4.5;
	/** The gnawers and the ghoul ({@link FindAWay.Move#LEAP}) clear a gap this wide whatever their pace (blocks across). */
	static final double LEAP_KIND_REACH = 5.0;
	/** A zombie clears a one-block gap at most. */
	static final double ZOMBIE_REACH = 2.5;
	/** Path nodes looked at ahead for water to jump. */
	static final int WET_AHEAD = 4;

	/** One mob's next look, kept on its navigation. */
	public static final class State {
		long next;
	}

	private GapJumps() {
	}

	/** From the end of {@link PathNavigation#tick}. */
	public static void tick(Mob mob, PathNavigation nav, State s, double speed) {
		if (!(nav instanceof GroundPathNavigation) || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		if (now < s.next || (now + mob.getId()) % LOOK_EVERY != 0) {
			return;
		}
		if (!mob.onGround() || mob.isPassenger() || mob.isVehicle() || mob.isNoAi() || mob.isInWater() || mob.isInLava() || !leaper(mob)) {
			return;
		}
		Path path = nav.getPath();
		if (path == null || path.getNodeCount() == 0) {
			return;
		}
		if (wetAhead(level, mob, nav, path, speed)) {
			s.next = now + AFTER_JUMP;
			return;
		}
		if (path.canReach()) {
			return;
		}
		Node end = path.getEndNode();
		BlockPos target = path.getTarget();
		if (end == null || target == null) {
			return;
		}
		Vec3 here = mob.position();
		if (across(here, Vec3.atBottomCenterOf(end.asBlockPos())) > AT_END) {
			return;
		}
		Vec3 goal = Vec3.atBottomCenterOf(target);
		double far = across(here, goal);
		boolean below = target.getY() <= here.y - STRANDED_BELOW;
		if (far < STILL_FAR) {
			if (below) {
				strand(mob, nav, target, now, speed);
			}
			return;
		}
		Vec3 landing = landing(level, mob, here, goal, far, reach(mob));
		if (landing == null) {
			s.next = now + AFTER_NOTHING;
			if (below) {
				strand(mob, nav, target, now, speed);
			}
			return;
		}
		leap(mob, nav, here, landing, speed);
		s.next = now + AFTER_JUMP;
	}

	/** When a mob next tries {@link #leapAt}. */
	private static final java.util.Map<Mob, Long> NEXT_LEAP = new java.util.WeakHashMap<>();

	/**
	 * Find a way (leap): a mob with no way to {@code target} takes a running jump at ground across a gap between them, if it
	 * has a landing in reach that leaves it nearer ({@link #landing}). True if it jumped.
	 */
	public static boolean leapAt(ServerLevel level, Mob mob, net.minecraft.world.entity.LivingEntity target, long now) {
		if (!mob.onGround() || mob.isPassenger() || mob.isInWater() || mob.isInLava() || now < NEXT_LEAP.getOrDefault(mob, 0L)) {
			return false;
		}
		Vec3 here = mob.position(), goal = target.position();
		double far = across(here, goal);
		if (far < STILL_FAR) {
			return false;
		}
		Vec3 landing = landing(level, mob, here, goal, far, reach(mob));
		if (landing == null) {
			NEXT_LEAP.put(mob, now + AFTER_NOTHING);
			return false;
		}
		leap(mob, mob.getNavigation(), here, landing, 1.2);
		NEXT_LEAP.put(mob, now + AFTER_JUMP);
		return true;
	}

	/** Up on a roof or a ledge with where it's going below and no jump down: it climbs down ({@link Stranded}), on a fresh path. */
	private static void strand(Mob mob, PathNavigation nav, BlockPos target, long now, double speed) {
		if (Stranded.mark(mob, now)) {
			Path down = nav.createPath(target, 1);
			if (down != null) {
				nav.moveTo(down, speed);
			}
		}
	}

	/** Who jumps gaps: the humanoids, and the beasts in {@link #LEAPERS}. Livestock keep to what they can walk. */
	static boolean leaper(Mob mob) {
		return Temperaments.humanoid(mob) || MobCombat.humanoid(mob) || mob.getType().builtInRegistryHolder().is(LEAPERS);
	}

	/** How far across {@code mob} can jump: by its walking speed, a zombie a one-block gap at most. */
	static double reach(Mob mob) {
		double speed = mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
		double r = speed < SLOW_SPEED ? SLOW_REACH : speed < MID_SPEED ? MID_REACH : REACH;
		if (mob.getType().builtInRegistryHolder().is(FindAWay.Move.LEAP.kind)) {
			return Math.max(r, LEAP_KIND_REACH);
		}
		return mob instanceof net.minecraft.world.entity.monster.zombie.Zombie ? Math.min(r, ZOMBIE_REACH) : r;
	}

	/**
	 * A path that wades into water within {@link #WET_AHEAD} steps of a dry-shod mob: it jumps to the dry ground past it, if
	 * that's in reach and there's a landing. True if it jumped.
	 */
	private static boolean wetAhead(ServerLevel level, Mob mob, PathNavigation nav, Path path, double speed) {
		int from = path.getNextNodeIndex(), last = Math.min(path.getNodeCount() - 1, from + WET_AHEAD);
		int wet = -1;
		for (int i = from; i <= last; i++) {
			if (path.getNode(i).type == PathType.WATER) {
				wet = i;
				break;
			}
		}
		if (wet < 0) {
			return false;
		}
		Vec3 here = mob.position();
		double reach = reach(mob);
		for (int i = wet + 1; i < path.getNodeCount(); i++) {
			Node n = path.getNode(i);
			if (n.type == PathType.WATER) {
				continue;
			}
			Vec3 goal = Vec3.atBottomCenterOf(n.asBlockPos());
			double far = across(here, goal);
			if (far > reach + 1.0) {
				return false;
			}
			Vec3 landing = landing(level, mob, here, goal, far + GAIN, reach);
			if (landing == null) {
				return false;
			}
			leap(mob, nav, here, landing, speed);
			return true;
		}
		return false;
	}

	/** The best ground across a gap toward {@code goal}: the landing that leaves it nearest its goal. Null if none. */
	static @Nullable Vec3 landing(ServerLevel level, Mob mob, Vec3 here, Vec3 goal, double far, double reach) {
		Vec3 straight = new Vec3(goal.x - here.x, 0.0, goal.z - here.z).normalize();
		AABB body = mob.getBoundingBox();
		if (!level.noCollision(mob, body.move(0.0, 1.0, 0.0))) {
			return null;
		}
		int floorY = Mth.floor(here.y + 0.01) - 1;
		Vec3 best = null;
		double bestLeft = far - GAIN;
		for (int angle : ANGLES) {
			Vec3 way = straight.yRot((float) Math.toRadians(angle));
			boolean gap = false;
			for (double r = NEAREST; r <= reach + 1.0E-6; r += STEP) {
				Vec3 at = here.add(way.scale(r));
				if (!gap) {
					if (!level.noCollision(mob, body.move(at.x - here.x, 1.0, at.z - here.z))) {
						break;
					}
					gap = drop(level, at, floorY);
					continue;
				}
				Vec3 stand = stand(level, mob, at, floorY + 1);
				if (stand == null) {
					if (!level.noCollision(mob, body.move(at.x - here.x, 1.0, at.z - here.z))) {
						break;
					}
					continue;
				}
				double left = across(stand, goal);
				if (left < bestLeft && clear(level, mob, here, stand)) {
					best = stand;
					bestLeft = left;
				}
				break;
			}
		}
		return best;
	}

	/**
	 * Nothing to stand on at {@code at} for {@link #GAP_DEPTH} blocks down from the floor it stands on now, or what's there
	 * is to be jumped, not walked: water, lava, fire, berry bushes, a lit campfire, magma, cactus.
	 */
	private static boolean drop(ServerLevel level, Vec3 at, int floorY) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(at.x), floorY, Mth.floor(at.z));
		if (hazard(level, pos) || hazard(level, pos.above())) {
			return true;
		}
		for (int i = 0; i < GAP_DEPTH; i++) {
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() || !level.getFluidState(pos).isEmpty()) {
				return false;
			}
			pos.move(Direction.DOWN);
		}
		return true;
	}

	/** Where it can stand in the column at {@code at}, the highest from {@link #RISE} up to {@link #DROP} down. */
	private static @Nullable Vec3 stand(ServerLevel level, Mob mob, Vec3 at, int feetY) {
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		for (int dy = RISE; dy >= -DROP; dy--) {
			BlockPos feet = new BlockPos(x, feetY + dy, z);
			BlockPos below = feet.below();
			BlockState floor = level.getBlockState(below);
			if (!floor.isFaceSturdy(level, below, Direction.UP) || unsafe(floor) || !level.getFluidState(feet).isEmpty()
				|| level.getBlockState(feet).is(BlockTags.FIRE)) {
				continue;
			}
			Vec3 spot = new Vec3(x + 0.5, feet.getY(), z + 0.5);
			if (level.noCollision(mob, mob.getBoundingBox().move(spot.subtract(mob.position()))) && !hollowUnder(level, below)) {
				return spot;
			}
		}
		return null;
	}

	/** Two blocks of open air one above the other somewhere in the {@link #HOLLOW_DEPTH} under {@code floor}: a roof or a floor over a room. */
	private static boolean hollowUnder(ServerLevel level, BlockPos floor) {
		BlockPos.MutableBlockPos pos = floor.mutable();
		int open = 0;
		for (int i = 0; i < HOLLOW_DEPTH; i++) {
			pos.move(Direction.DOWN);
			if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty()) {
				if (++open >= 2) {
					return true;
				}
			} else {
				open = 0;
			}
		}
		return false;
	}

	/** Water or lava, fire, berry bushes, a campfire, magma or cactus at {@code pos}: a strip of it is jumped like a gap. */
	private static boolean hazard(ServerLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return !level.getFluidState(pos).isEmpty() || s.is(BlockTags.FIRE) || s.is(Blocks.SWEET_BERRY_BUSH) || unsafe(s);
	}

	private static boolean unsafe(BlockState floor) {
		return floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS) || floor.is(BlockTags.CAMPFIRES) || floor.is(Blocks.LAVA);
	}

	/** Room for its body along the arc: every half block over, at the height the jump carries it. */
	private static boolean clear(ServerLevel level, Mob mob, Vec3 from, Vec3 to) {
		AABB body = mob.getBoundingBox();
		double d = across(from, to);
		double lift = Math.max(0.0, to.y - from.y) + 1.0;
		for (double r = 0.5; r < d - 0.5; r += 0.5) {
			Vec3 at = from.lerp(to, r / d);
			if (!level.noCollision(mob, body.move(at.x - from.x, lift, at.z - from.z))) {
				return false;
			}
		}
		return true;
	}

	/** A running jump sized to come down at {@code to}. */
	static void leap(Mob mob, PathNavigation nav, Vec3 from, Vec3 to, double speed) {
		// the clumsy undead put less into it (Powers' UndeadLeaps), and one stuck in a gap doesn't jump at all
		double effort = PowersCompat.undeadLeap(mob, from, to);
		if (effort <= 0.0) {
			return;
		}
		Vec3 way = new Vec3(to.x - from.x, 0.0, to.z - from.z);
		double d = way.length() + OVERSHOOT;
		int t = airTicks(to.y - from.y);
		double v = Math.min(TOP_SPEED, d * (1.0 - AIR_DRAG) / (1.0 - Math.pow(AIR_DRAG, t))) * effort;
		Vec3 push = way.normalize().scale(v);
		float yaw = (float) (Mth.atan2(way.z, way.x) * (180.0 / Math.PI)) - 90.0F;
		nav.stop();
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setYHeadRot(yaw);
		mob.setDeltaMovement(push.x, JUMP, push.z);
		// Off the ground now, so this tick's move isn't slowed by ground friction.
		mob.setOnGround(false);
		mob.needsSync = true;
		mob.getMoveControl().setWantedPosition(to.x, to.y, to.z, Math.max(speed, 1.0));
	}

	/** Ticks in the air before a jump of {@link #JUMP} comes down to {@code dy} above where it started. */
	static int airTicks(double dy) {
		double y = 0.0, vy = JUMP;
		for (int t = 1; t < 60; t++) {
			y += vy;
			vy = (vy - GRAVITY) * FALL_DRAG;
			if (vy < 0.0 && y <= dy) {
				return t;
			}
		}
		return 60;
	}

	private static double across(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
