package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-11, a clip of Fenmere at night): "ALL THE NPCS ... stuck inside the same block, probably causing lag".
 * Twenty-odd of its people stood in one block under a roof by the bell, sent there one after another to get in out of
 * the dark ({@link TakeCover}: none of them had a bed), and two were squished to death by the game's crowding rule.
 * Nothing ever moved them on: each one there had arrived, so neither {@link Unstick} nor {@link MakeWay} took them for
 * stuck, and a crowd's push can't beat a walk into the same spot.
 * <p>
 * Now any villager or one of our folk who has shared one block with another for {@link #LOOKS} looks in a row is given
 * room: all but the one nearest its middle step out to the nearest free spot within {@link #FAR} blocks that they can
 * walk to (a roofed one first, if they were under a roof), and stand there a moment ({@link #HOLD_TICKS}, their brain
 * waiting, as one standing aside for {@link MakeWay} does). A fright or a cover that sent them there is pointed at the
 * new spot ({@link Frights#redirect}), so it doesn't send them straight back. A knot of {@link #PUFF_AT} or more still
 * there after {@link #PUFF_LOOKS} looks (walled in, no way out) is puffed out to the spots instead, before the crowding
 * rule starts to hurt them. The first time a knot of {@link #LOG_AT} is seen, the server log says who and why.
 * Those asleep, down, carried, tied, in a fight, at the fire or talking with a player are left where they are.
 */
public final class Elbowroom {
	/** How often blocks are looked at (ticks); how often those standing aside are seen to. */
	static final int EVERY = 20, HELD_EVERY = 5;
	/**
	 * Shared this many looks in a row (people passing each other never are), they're given room; two alone only after
	 * {@link #PAIR_LOOKS} (two at one stall or post shuffle about less).
	 */
	static final int LOOKS = 3, PAIR_LOOKS = 10;
	/** How far (blocks across, and up or down) a free spot is looked for; how many are tried for a way there. */
	static final int FAR = 5, RISE = 1, PATH_TRIES = 3;
	/** How long one given room stands there (ticks), and their pace getting there. */
	static final long HOLD_TICKS = 100L;
	static final float STEP_SPEED = 0.6F;
	/** A shove toward the new spot, so those standing inside each other come apart at once. */
	static final double NUDGE = 0.15;
	/** Still knotted this long (looks) with at least this many, they're puffed out (the game hurts a crowd of 24). */
	static final int PUFF_LOOKS = 20, PUFF_AT = 4;
	/** A knot this big is written to the server log, once. */
	static final int LOG_AT = 3;

	private record Held(BlockPos to, long until) {
	}

	/** Who has been given room: where, and until when (their brain waits: {@link Workers#step}). */
	private static final Map<UUID, Held> HELD = new HashMap<>();
	/** Each level's shared blocks, and for how many looks in a row. */
	private static final Map<ResourceKey<Level>, Map<Long, Integer>> SHARED = new HashMap<>();

	private Elbowroom() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Elbowroom::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			SHARED.clear();
		});
	}

	/** From {@link Workers#step}: true while {@code mob} steps out to the room it was given (its brain waits). */
	public static boolean brainStep(PathfinderMob mob) {
		return !HELD.isEmpty() && HELD.containsKey(mob.getUUID());
	}

	/** Someone (other than {@code except}) stands in the block {@code at} (so a roof isn't handed out twice: {@link TakeCover}). */
	public static boolean occupied(ServerLevel level, BlockPos at, @Nullable Entity except) {
		return !level.getEntitiesOfClass(LivingEntity.class, new AABB(at).deflate(0.05), e -> e != except && e.isAlive() && !e.isSpectator()).isEmpty();
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (!HELD.isEmpty() && tick % HELD_EVERY == 0) {
			held(server);
		}
		if (tick % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			look(level);
		}
	}

	/** Those given room: walked on to it, stopped there, let go once their moment is up (or a fight or a fall takes them). */
	private static void held(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Held>> it = HELD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Held> e = it.next();
			Held h = e.getValue();
			PathfinderMob m = null;
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(e.getKey()) instanceof PathfinderMob found) {
					m = found;
					break;
				}
			}
			if (m == null || !m.isAlive() || m.level().getGameTime() > h.until() || !MakeWay.mayMove(m) || m.isPassenger()) {
				it.remove();
				continue;
			}
			if (m.blockPosition().closerThan(h.to(), 1.2)) {
				m.getNavigation().stop();
			} else if (m.getNavigation().isDone()) {
				walk(m, h.to());
			}
		}
	}

	/** Once a look: every block two or more of the people stand in, counted, and given room once they've stood there a while. */
	private static void look(ServerLevel level) {
		Map<Long, List<PathfinderMob>> by = new HashMap<>();
		for (PathfinderMob m : level.getEntities(EntityTypeTest.forClass(PathfinderMob.class),
			m -> (m instanceof Villager || m instanceof Folk) && m.isAlive() && !m.isPassenger() && level.isPositionEntityTicking(m.blockPosition()))) {
			by.computeIfAbsent(m.blockPosition().asLong(), k -> new ArrayList<>(2)).add(m);
		}
		Map<Long, Integer> was = SHARED.getOrDefault(level.dimension(), Map.of());
		Map<Long, Integer> now = new HashMap<>();
		Set<BlockPos> handed = null;
		for (Map.Entry<Long, List<PathfinderMob>> e : by.entrySet()) {
			List<PathfinderMob> here = e.getValue();
			if (here.size() < 2) {
				continue;
			}
			int looks = was.getOrDefault(e.getKey(), 0) + 1;
			now.put(e.getKey(), looks);
			if (looks < (here.size() == 2 ? PAIR_LOOKS : LOOKS)) {
				continue;
			}
			if (handed == null) {
				handed = Frights.headedTo();
			}
			room(level, BlockPos.of(e.getKey()), here, looks, handed);
		}
		if (now.isEmpty()) {
			SHARED.remove(level.dimension());
		} else {
			SHARED.put(level.dimension(), now);
		}
	}

	/** {@code here} share the block {@code at} and have for {@code looks}: all but one are given a spot of their own. */
	private static void room(ServerLevel level, BlockPos at, List<PathfinderMob> here, int looks, Set<BlockPos> handed) {
		if (looks == LOOKS && here.size() >= LOG_AT) {
			// (once per knot, when it's first given room)
			JaymosKingdoms.LOGGER.info("[crowd] {} in one block at {}: {}", here.size(), at.toShortString(), describe(here));
		}
		Vec3 middle = Vec3.atBottomCenterOf(at);
		// (the one who stays: one who can't move if there is one, else the one nearest the middle)
		here.sort(Comparator.comparing((PathfinderMob m) -> MakeWay.mayMove(m) && !m.isSleeping()).thenComparingDouble(m -> across(m.position(), middle)));
		boolean roofed = !level.canSeeSky(at.above());
		boolean puff = looks >= PUFF_LOOKS && here.size() >= PUFF_AT;
		long time = level.getGameTime();
		for (int i = 1; i < here.size(); i++) {
			PathfinderMob m = here.get(i);
			if (m.isSleeping() || m.isNoAi() || m.isLeashed() || Downed.isDowned(m) || Captives.bound(m) || !MakeWay.mayMove(m)) {
				continue;
			}
			Held h = HELD.get(m.getUUID());
			if (h != null && !puff) {
				// (on its way already)
				continue;
			}
			BlockPos spot = spot(level, m, at, roofed, handed, puff);
			if (spot == null) {
				continue;
			}
			handed.add(spot);
			if (puff) {
				level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 1.0, m.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
				m.getNavigation().stop();
				m.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
				level.sendParticles(ParticleTypes.POOF, spot.getX() + 0.5, spot.getY() + 1.0, spot.getZ() + 0.5, 8, 0.3, 0.5, 0.3, 0.02);
			} else {
				Vec3 toward = Vec3.atBottomCenterOf(spot).subtract(m.position()).multiply(1.0, 0.0, 1.0);
				if (toward.lengthSqr() > 1.0E-4) {
					m.setDeltaMovement(m.getDeltaMovement().add(toward.normalize().scale(NUDGE)));
				}
			}
			HELD.put(m.getUUID(), new Held(spot, time + HOLD_TICKS));
			if (m instanceof Villager v) {
				// (whatever sent it here, running scared or going in out of the dark, now means the new spot)
				Frights.redirect(v.getUUID(), spot);
				BehaviorUtils.setWalkAndLookTargetMemories(v, spot, STEP_SPEED, 0);
			}
			walk(m, spot);
		}
	}

	/**
	 * The nearest spot to {@code at} within {@link #FAR} that {@code m} can stand in alone and walk to: not in anyone's way
	 * there, not one handed out or headed for already; a roofed one first if {@code roofed}. With {@code anyWay} (being
	 * puffed out) no walk there is needed. Null if there's none.
	 */
	private static @Nullable BlockPos spot(ServerLevel level, PathfinderMob m, BlockPos at, boolean roofed, Set<BlockPos> handed, boolean anyWay) {
		if (!Loaded.made(level, at.offset(-FAR, 0, -FAR), at.offset(FAR, 0, FAR))) {
			return null;
		}
		List<BlockPos> free = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FAR, -RISE, -FAR), at.offset(FAR, RISE, FAR))) {
			if (p.getX() == at.getX() && p.getZ() == at.getZ() || handed.contains(p) || !MakeWay.standable(level, p)) {
				continue;
			}
			free.add(p.immutable());
		}
		free.sort(Comparator.comparingInt((BlockPos p) -> roofed && level.canSeeSky(p.above()) ? 1 : 0).thenComparingDouble(p -> p.distSqr(at)));
		int tries = 0;
		for (BlockPos p : free) {
			if (occupied(level, p, m)) {
				continue;
			}
			if (anyWay) {
				return p;
			}
			if (tries++ >= PATH_TRIES) {
				return null;
			}
			Path path = m.getNavigation().createPath(p, 0);
			if (path != null && path.canReach()) {
				return p;
			}
		}
		return null;
	}

	private static void walk(PathfinderMob m, BlockPos to) {
		m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, STEP_SPEED);
	}

	/** Who they are and what sent them there, for the log. */
	private static String describe(List<PathfinderMob> here) {
		StringBuilder s = new StringBuilder();
		for (PathfinderMob m : here) {
			if (!s.isEmpty()) {
				s.append("; ");
			}
			s.append(m.getName().getString());
			if (m instanceof Villager v) {
				s.append(" (walk ").append(v.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET) instanceof java.util.Optional<?> o && o.isPresent()
					? ((net.minecraft.world.entity.ai.memory.WalkTarget) o.get()).getTarget().currentBlockPosition().toShortString() : "none");
				BlockPos cover = Frights.covering(v.getUUID());
				s.append(cover != null ? ", going in to " + cover.toShortString() : Frights.scared(v.getUUID()) ? ", scared" : "");
				s.append(Downed.isDowned(v) ? ", down" : "").append(v.isSleeping() ? ", asleep" : "").append(')');
			}
		}
		return s.toString();
	}

	private static double across(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
