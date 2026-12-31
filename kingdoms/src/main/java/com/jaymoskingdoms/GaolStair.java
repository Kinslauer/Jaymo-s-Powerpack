package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Down and up a realm's cell stair on foot (Andy, 2026-12-19: the jailer kept turning up at his desk out of nowhere; his
 * pick j3: "He walks down the real stair. He's only put at his desk if he's been stuck for 40 seconds and no player can
 * see the stair or the guard room").
 *
 * <p>The way: to the trapdoor by the seat, down its ladder (a climb, drawn step by step: the pathfinder doesn't take
 * ladders), round and down the turning stair, through the iron door at its foot that only the cells' own people open
 * ({@link Gaols#openStair}, Andy's pick j2), and on to the post; and back the same way. Anyone the cells send this way
 * goes through {@link #go}: the jailer, a guard sent down to search the cells, the jailer seeing a let-go prisoner up.
 */
final class GaolStair {
	/** A climb's pace (blocks a tick), and a rung's sound every this many ticks. */
	static final double CLIMB_STEP = 0.15;
	static final int RUNG_EVERY = 7;
	/** Close enough to the trapdoor, the ladder's foot or the stair door to go on (blocks). */
	static final double NEAR = 1.6, NEAR_HATCH = 1.3;
	/** (j3) Not a block and a half nearer in this long (ticks), and nobody sees: put where he was going. */
	static final long STUCK = 20L * 40;
	static final double MOVED = 1.5;
	/** How far off a player can be and still see it happen (blocks). */
	static final double SEES = 64.0;

	/** A climb under way: the points it goes through in turn, which it's at, down or up, and the hatch it uses. */
	private static final class Climb {
		final List<Vec3> points;
		final BlockPos hatch;
		final int realm;
		int at;
		int ticks;

		Climb(List<Vec3> points, BlockPos hatch, int realm) {
			this.points = points;
			this.hatch = hatch;
			this.realm = realm;
		}
	}

	/** Where one walking the stair last made way, and when. */
	private record Progress(Vec3 pos, long since) {
	}

	private static final Map<UUID, Climb> CLIMBS = new HashMap<>();
	private static final Map<UUID, Progress> PROGRESS = new HashMap<>();

	private GaolStair() {
	}

	static void register() {
		// a walker that dies or unloads mid-walk without being called off leaves nothing behind
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> PROGRESS.remove(entity.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(GaolStair::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CLIMBS.clear();
			PROGRESS.clear();
		});
	}

	/** Whether {@code mob} is on the ladder now. */
	static boolean climbing(PathfinderMob mob) {
		return CLIMBS.containsKey(mob.getUUID());
	}

	/** {@code mob} is done with the stair (arrived, or called off): its progress forgotten. */
	static void forget(PathfinderMob mob) {
		PROGRESS.remove(mob.getUUID());
	}

	/**
	 * One step (call it every second or so) of {@code mob}'s way to {@code to}, through {@code g}'s stair where it lies
	 * between: true once there. {@code to} may be anywhere: in the cells, in the stair shaft, or up above.
	 */
	static boolean go(ServerLevel level, Gaols.Gaol g, PathfinderMob mob, BlockPos to, float pace) {
		if (climbing(mob)) {
			return false;
		}
		Vec3 p = mob.position();
		Vec3 goal = Vec3.atBottomCenterOf(to);
		Gaols.Where from = g.where(p), there = g.where(goal);
		if (from == there && p.distanceToSqr(goal) <= Gaols.ARRIVE * Gaols.ARRIVE) {
			forget(mob);
			return true;
		}
		if (stuck(level, g, mob, goal)) {
			// (j3) stuck a long while and nobody to see it: put there
			mob.getNavigation().stop();
			mob.teleportTo(goal.x, goal.y, goal.z);
			forget(mob);
			return true;
		}
		if (p.distanceTo(Vec3.atBottomCenterOf(g.stairDoor())) <= 2.5) {
			// (keeps the door open while he's in it)
			Gaols.openStair(level, g, Gaols.SHUT_AFTER);
		}
		switch (from) {
			case ABOVE -> {
				if (there == Gaols.Where.ABOVE) {
					walk(mob, to, pace);
				} else if (nearHatch(g, p)) {
					down(level, g, mob);
				} else {
					walk(mob, g.hatch(), pace);
				}
			}
			case SHAFT -> {
				if (there == Gaols.Where.INSIDE) {
					if (p.distanceTo(Vec3.atBottomCenterOf(g.shaftSide())) <= NEAR) {
						Gaols.openStair(level, g, Gaols.SHUT_AFTER);
						walk(mob, to, pace);
					} else {
						walk(mob, g.shaftSide(), pace);
					}
				} else if (there == Gaols.Where.SHAFT) {
					walk(mob, to, pace);
				} else if (atLadder(g, p)) {
					up(level, g, mob);
				} else {
					walk(mob, g.ladderNext(), pace);
				}
			}
			case INSIDE -> {
				if (there == Gaols.Where.INSIDE) {
					walk(mob, to, pace);
				} else if (p.distanceTo(Vec3.atBottomCenterOf(g.courtSide())) <= NEAR) {
					Gaols.openStair(level, g, Gaols.SHUT_AFTER);
					walk(mob, there == Gaols.Where.SHAFT ? to : g.ladderNext(), pace);
				} else {
					walk(mob, g.courtSide(), pace);
				}
			}
		}
		return false;
	}

	private static boolean nearHatch(Gaols.Gaol g, Vec3 p) {
		Vec3 h = Vec3.atBottomCenterOf(g.hatch());
		double dx = p.x - h.x, dz = p.z - h.z;
		return dx * dx + dz * dz <= NEAR_HATCH * NEAR_HATCH && Math.abs(p.y - h.y) <= 1.5;
	}

	private static boolean atLadder(Gaols.Gaol g, Vec3 p) {
		return p.distanceTo(Vec3.atBottomCenterOf(g.ladderNext())) <= NEAR_HATCH || p.distanceTo(Vec3.atBottomCenterOf(g.ladderFoot())) <= NEAR_HATCH;
	}

	/** Not a block and a half on in {@link #STUCK}, and no player sees him or where he's going. */
	private static boolean stuck(ServerLevel level, Gaols.Gaol g, PathfinderMob mob, Vec3 goal) {
		long now = level.getGameTime();
		Progress was = PROGRESS.get(mob.getUUID());
		if (was == null || mob.position().distanceTo(was.pos()) > MOVED) {
			PROGRESS.put(mob.getUUID(), new Progress(mob.position(), now));
			return false;
		}
		if (now - was.since() < STUCK) {
			return false;
		}
		if (seen(level, g, mob, goal)) {
			return false;
		}
		return true;
	}

	/** Whether a player can see the stair or the guard room: down in the cells, or in sight of {@code mob} or {@code goal}. */
	static boolean seen(ServerLevel level, Gaols.Gaol g, PathfinderMob mob, Vec3 goal) {
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive()) {
				continue;
			}
			if (g.box().inflate(3.0).contains(p.position()) || g.where(p.position()) == Gaols.Where.SHAFT) {
				return true;
			}
			if (p.distanceToSqr(mob) <= SEES * SEES && p.hasLineOfSight(mob)) {
				return true;
			}
			if (p.position().distanceToSqr(goal) <= SEES * SEES && clear(level, p, goal.add(0.0, 1.0, 0.0))) {
				return true;
			}
		}
		return false;
	}

	/** Nothing solid between {@code p}'s eyes and {@code to}. */
	static boolean clear(ServerLevel level, ServerPlayer p, Vec3 to) {
		return level.clip(new ClipContext(p.getEyePosition(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
	}

	static void walk(PathfinderMob mob, BlockPos to, float pace) {
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, pace, 1);
		} else {
			mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.8);
		}
	}

	// ---- the ladder ------------------------------------------------------------------------------------------------------

	/**
	 * Down through the trapdoor: it's opened, and he goes down the ladder to the last step and off it onto the one before
	 * (the trapdoor shut over the last step would be at his head).
	 */
	private static void down(ServerLevel level, Gaols.Gaol g, PathfinderMob mob) {
		Vec3 top = Vec3.atBottomCenterOf(g.hatch());
		Vec3 foot = Vec3.atBottomCenterOf(g.ladderFoot());
		Vec3 next = Vec3.atBottomCenterOf(g.ladderNext());
		start(level, g, mob, List.of(top, foot, next));
	}

	/** Up the ladder from the last step: the trapdoor's opened, and he comes out on top of it. */
	private static void up(ServerLevel level, Gaols.Gaol g, PathfinderMob mob) {
		Vec3 foot = Vec3.atBottomCenterOf(g.ladderFoot());
		Vec3 top = Vec3.atBottomCenterOf(g.hatch());
		start(level, g, mob, List.of(foot, top));
	}

	private static void start(ServerLevel level, Gaols.Gaol g, PathfinderMob mob, List<Vec3> points) {
		mob.getNavigation().stop();
		Gaols.setHatch(level, g, true);
		CLIMBS.put(mob.getUUID(), new Climb(points, g.hatch(), g.realm()));
	}

	private static void tick(MinecraftServer server) {
		if (CLIMBS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (Iterator<Map.Entry<UUID, Climb>> it = CLIMBS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Climb> e = it.next();
			Climb c = e.getValue();
			if (!(level.getEntity(e.getKey()) instanceof PathfinderMob mob) || !mob.isAlive() || Downed.isDowned(mob) || c.ticks++ > 20 * 20) {
				it.remove();
				shut(level, c);
				continue;
			}
			Vec3 at = mob.position();
			Vec3 to = c.points.get(c.at);
			Vec3 d = to.subtract(at);
			double len = d.length();
			Vec3 next = len <= CLIMB_STEP ? to : at.add(d.scale(CLIMB_STEP / len));
			mob.getNavigation().stop();
			if (mob instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
			mob.setPos(next.x, next.y, next.z);
			mob.setDeltaMovement(Vec3.ZERO);
			mob.resetFallDistance();
			if (c.ticks % RUNG_EVERY == 0) {
				level.playSound(null, next.x, next.y, next.z, SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 0.5F, 1.0F);
			}
			if (len <= CLIMB_STEP && ++c.at >= c.points.size()) {
				it.remove();
				shut(level, c);
			}
		}
	}

	/** The climb's over: the trapdoor's shut after him, unless it's being held open for someone. */
	private static void shut(ServerLevel level, Climb c) {
		Gaols.Gaol g = Gaols.known(level.getServer(), c.realm);
		if (g != null && !Gaols.hatchHeld(c.realm)) {
			Gaols.setHatch(level, g, false);
		}
	}
}
