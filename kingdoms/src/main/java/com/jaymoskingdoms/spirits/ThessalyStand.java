package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How Thessaly the Learned fights as a stand (Andy, 2026-12-08, spirit-stands picks t1, t4, t7; her scripts are in
 * {@link ThessalyScript}, her puppet hand in {@link ThessalyPuppet}).
 * <ul>
 * <li><b>She fights from apart</b> (t1): stepped out, her figure stands off to one side of you, up to {@link #STAND_OFF}
 * blocks (less where a wall is nearer; the side with more room), and her flicks, glyphs and arts start from there at what you
 * aim at ({@link #origin}, {@link #aim}), so foes rushing you are flicked from an angle.</li>
 * <li><b>Things she throws bounce</b> (t4): her juggled and grabbed throws, and her glyphs, bounce once off the first wall
 * and land at {@link #BOUNCE} ({@link #bounce}, {@link #share}).</li>
 * <li><b>Around-corner reach</b> (t7): she remembers the levers, doors, gates, trapdoors and buttons you have looked at or used
 * with her out ({@link #look}); her far hand, with nothing to reach in sight, follows a path round corners to the one nearest
 * your aim ({@link #roundCorner}). The alarm thread is in {@link ThessalyScript#alarm}.</li>
 * </ul>
 */
public final class ThessalyStand {
	/** t1: the farthest she stands off to the side (blocks), how far ahead, and the least (the others' step to the right). */
	public static final double STAND_OFF = 6.0, STAND_AHEAD = 0.5, STAND_NEAR = SpiritStance.STEP_RIGHT;
	/** t1: she takes the right unless it has less room than this and the left has more. */
	static final double STAND_RIGHT_ENOUGH = 3.0;
	/** t4: what a bounced throw or glyph keeps of its speed and its hurt. */
	static final float BOUNCE = 0.8F;
	/** t7: how many switches she remembers; how far round she'll go (blocks of path) and how wide she looks (cells searched). */
	static final int SEEN_MAX = 16, PATH_MOST = 48, SEARCH_MOST = 6000;
	/** t7: how far from you a remembered switch may be (blocks), and how far she looks for one you look at (blocks). */
	static final double CORNER_REACH = HandMoves.REACH, LOOK_REACH = 20.0;

	/** A remembered switch: in which dimension, where. */
	private record Seen(ResourceKey<Level> dimension, BlockPos pos) {
	}

	private static final Map<UUID, Deque<Seen>> SEEN = new HashMap<>();
	/** t4: each throw's speed the tick before, and the ones that have bounced. */
	private static final Map<Entity, Vec3> LAST = new WeakHashMap<>();
	private static final Set<Entity> BOUNCED = Collections.newSetFromMap(new WeakHashMap<>());

	private ThessalyStand() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SEEN.clear();
			LAST.clear();
			BOUNCED.clear();
		});
	}

	static void forget(UUID id) {
		SEEN.remove(id);
	}

	// ---- t1: standing off ---------------------------------------------------------------------------------------------

	/** t1: how far to the right of {@code e} (negative: to the left) her stepped-out figure stands. Both sides work it out alike. */
	public static double standOff(LivingEntity e) {
		float yaw = e.yBodyRot * Mth.DEG_TO_RAD;
		double rx = -Mth.cos(yaw), rz = -Mth.sin(yaw);
		Vec3 from = e.position().add(0.0, 1.0, 0.0);
		double right = room(e, from, rx, rz);
		if (right >= STAND_RIGHT_ENOUGH) {
			return right;
		}
		double left = room(e, from, -rx, -rz);
		return left > right ? -left : right;
	}

	private static double room(LivingEntity e, Vec3 from, double dx, double dz) {
		Vec3 to = from.add(dx * STAND_OFF, 0.0, dz * STAND_OFF);
		BlockHitResult hit = e.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
		double d = hit.getType() == HitResult.Type.MISS ? STAND_OFF : hit.getLocation().distanceTo(from) - 0.6;
		return Mth.clamp(d, STAND_NEAR, STAND_OFF);
	}

	/** Whether {@code player}'s Thessaly stands off from them now (stepped out, not guarding). */
	static boolean apart(ServerPlayer player) {
		SpiritState state = Spirits.state(player);
		return state != null && state.out() && state.kind() == Spirits.THESSALY && SpiritStance.stepped(player) && !SpiritStance.guarding(player);
	}

	/** Where {@code player}'s spirit's blows and arts start: her stood-off figure's chest (t1), else their eyes. */
	static Vec3 origin(ServerPlayer player) {
		return apart(player) ? SpiritStance.figureAt(player).add(0.0, 1.3 * player.getScale(), 0.0) : player.getEyePosition();
	}

	/** The way from {@code from} to what {@code player} aims at within {@code reach} (their own look, from their eyes). */
	static Vec3 aim(ServerPlayer player, Vec3 from, double reach) {
		if (from.distanceToSqr(player.getEyePosition()) < 1.0E-4) {
			return player.getLookAngle();
		}
		Vec3 to = aimPoint(player, reach + STAND_OFF + 2.0).subtract(from);
		return to.lengthSqr() < 1.0E-4 ? player.getLookAngle() : to.normalize();
	}

	/** What {@code player} aims at within {@code reach}: the first living thing along their look, the block, or the end. */
	static Vec3 aimPoint(ServerPlayer player, double reach) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(reach));
		HitResult wall = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		EntityHitResult found = ProjectileUtil.getEntityHitResult(player.level(), player, eye, end, new AABB(eye, end).inflate(1.0),
			e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !HandMoves.ally(player, l), 0.3F);
		return found != null ? found.getEntity().getBoundingBox().getCenter() : end;
	}

	// ---- t4: bouncing -------------------------------------------------------------------------------------------------

	/**
	 * t4: a thing of hers in flight, each tick before its landing is looked at: if it just struck a wall side-on for the first
	 * time, it bounces back off it at {@link #BOUNCE} of its speed (true: it hasn't landed).
	 */
	static boolean bounce(Entity thing) {
		Vec3 v = thing.getDeltaMovement();
		if (!thing.horizontalCollision || BOUNCED.contains(thing) || thing.onGround()) {
			LAST.put(thing, v);
			return false;
		}
		Vec3 before = LAST.getOrDefault(thing, v);
		double x = before.x, z = before.z;
		boolean flipX = Math.abs(v.x) < 1.0E-3 && Math.abs(before.x) > 0.02, flipZ = Math.abs(v.z) < 1.0E-3 && Math.abs(before.z) > 0.02;
		if (!flipX && !flipZ) {
			flipX = true;
			flipZ = true;
		}
		thing.setDeltaMovement(new Vec3(flipX ? -x : x, Math.max(before.y, 0.15), flipZ ? -z : z).scale(BOUNCE));
		thing.syncVelocity = true;
		BOUNCED.add(thing);
		if (thing.level() instanceof ServerLevel level) {
			level.sendParticles(Fx.rune(ThessalyArts.ROSE, 0.8F), thing.getX(), thing.getY() + 0.3, thing.getZ(), 4, 0.2, 0.2, 0.2, 0.02);
			level.playSound(null, thing.getX(), thing.getY(), thing.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.7F, 1.4F);
		}
		return true;
	}

	/** t4: what share of its hurt {@code thing} lands with ({@link #BOUNCE} if it bounced); it is forgotten. */
	static float share(Entity thing) {
		LAST.remove(thing);
		return BOUNCED.remove(thing) ? BOUNCE : 1.0F;
	}

	// ---- t7: round corners --------------------------------------------------------------------------------------------

	/** t7: whether her far hand can work {@code state} (a door, gate, trapdoor, lever or button). */
	static boolean switchable(BlockState state) {
		return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock
			|| state.getBlock() instanceof LeverBlock || state.getBlock() instanceof ButtonBlock || state.is(BlockTags.DOORS)
			|| state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.BUTTONS);
	}

	/** t7: every think with her out, the switch {@code player} looks at is remembered. */
	static void look(ServerPlayer player) {
		HitResult hit = player.pick(LOOK_REACH, 0.0F, false);
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			saw(player, block.getBlockPos());
		}
	}

	/** t7: {@code player} saw or used the block at {@code pos}: remembered if it's a switch. */
	static void saw(ServerPlayer player, BlockPos pos) {
		if (!switchable(player.level().getBlockState(pos))) {
			return;
		}
		Deque<Seen> seen = SEEN.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
		Seen it = new Seen(player.level().dimension(), pos.immutable());
		seen.remove(it);
		seen.addFirst(it);
		while (seen.size() > SEEN_MAX) {
			seen.removeLast();
		}
	}

	/**
	 * t7: her far hand found nothing in sight to work: it follows a path round corners to the remembered switch nearest your aim,
	 * and works it there. False if there is none it can reach.
	 */
	static boolean roundCorner(ServerPlayer player, SpiritState state) {
		Deque<Seen> seen = SEEN.get(player.getUUID());
		if (seen == null || seen.isEmpty() || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		List<BlockPos> order = new ArrayList<>();
		for (Seen s : seen) {
			if (s.dimension().equals(level.dimension()) && Vec3.atCenterOf(s.pos()).distanceToSqr(eye) <= CORNER_REACH * CORNER_REACH
				&& switchable(level.getBlockState(s.pos()))) {
				order.add(s.pos());
			}
		}
		// the one nearest where you look first
		order.sort((a, b) -> Double.compare(-Vec3.atCenterOf(a).subtract(eye).normalize().dot(look), -Vec3.atCenterOf(b).subtract(eye).normalize().dot(look)));
		Vec3 start = origin(player);
		for (BlockPos target : order) {
			List<Vec3> path = path(level, BlockPos.containing(start), target);
			if (path == null) {
				continue;
			}
			SpiritHand.reach(player, state, Vec3.atCenterOf(target), () -> {
				BlockState there = level.getBlockState(target);
				if (player.isAlive() && player.level() == level && switchable(there)) {
					there.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false));
				}
			}).via(path);
			CastHints.setPose(player, Poses.IDLE);
			Mana.sendSeen(level, Mana.MOTE, target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.02);
			return true;
		}
		return false;
	}

	/** Whether her hand can pass through the block at {@code pos}. */
	private static boolean open(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/**
	 * t7: a way for her hand from {@code from} to beside {@code target} through open air (a breadth-first search, at most
	 * {@link #SEARCH_MOST} cells), cut to the corners it turns at; null if there is none within {@link #PATH_MOST} blocks.
	 */
	private static @Nullable List<Vec3> path(ServerLevel level, BlockPos from, BlockPos target) {
		Map<Long, Long> came = new HashMap<>();
		Map<Long, Integer> steps = new HashMap<>();
		Deque<BlockPos> queue = new ArrayDeque<>();
		queue.add(from);
		came.put(from.asLong(), from.asLong());
		steps.put(from.asLong(), 0);
		BlockPos end = null;
		while (!queue.isEmpty() && came.size() < SEARCH_MOST) {
			BlockPos at = queue.poll();
			int n = steps.get(at.asLong());
			if (at.distManhattan(target) <= 1) {
				end = at;
				break;
			}
			if (n >= PATH_MOST) {
				continue;
			}
			for (Direction d : Direction.values()) {
				BlockPos next = at.relative(d);
				if (came.containsKey(next.asLong()) || !(next.equals(target) || open(level, next)) || !com.jaymoskingdoms.Loaded.made(level, next)) {
					continue;
				}
				came.put(next.asLong(), at.asLong());
				steps.put(next.asLong(), n + 1);
				queue.add(next);
			}
		}
		if (end == null) {
			return null;
		}
		List<Vec3> cells = new ArrayList<>();
		for (long p = end.asLong(); p != from.asLong(); p = came.get(p)) {
			cells.add(Vec3.atCenterOf(BlockPos.of(p)));
		}
		Collections.reverse(cells);
		// only the corners: skip every cell the hand can see past to the next
		List<Vec3> corners = new ArrayList<>();
		Vec3 last = Vec3.atCenterOf(from);
		for (int i = 0; i < cells.size(); i++) {
			Vec3 next = i + 1 < cells.size() ? cells.get(i + 1) : null;
			if (next == null || level.clip(new ClipContext(last, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() != HitResult.Type.MISS) {
				corners.add(cells.get(i));
				last = cells.get(i);
			}
		}
		return corners;
	}
}
