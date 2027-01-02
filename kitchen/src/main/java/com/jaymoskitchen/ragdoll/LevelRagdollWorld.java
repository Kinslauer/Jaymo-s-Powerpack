package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.corpse.CorpseEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * (0.5.1) The game's side of {@link RagdollWorld}: blocks' collision shapes, the living things and vehicles moving
 * through the body (someone walking over it kicks it, a cart running over it flings it), and water and lava.
 */
public final class LevelRagdollWorld implements RagdollWorld {
	/** The most blocks looked at in one tick (a body flung very fast looks at fewer, nearest first). */
	private static final int MAX_BLOCKS = 6000;
	/** Something moving slower than this (blocks a tick) doesn't kick a body. */
	private static final double MOVER_MIN_SPEED = 0.02;
	/**
	 * Something that went further than this in a tick (blocks) was put there (a teleport, a portal, just joining), it didn't
	 * run into the body: kicking with that "speed" sent the body off across the world.
	 */
	private static final double MOVER_MOST_SPEED = 8.0;
	/**
	 * Andy (2026-12-01, "the dead body was drifting"): someone walking up to a body, standing over it or stepping across it
	 * to loot it shoved it along a little every tick their feet were in it, so it crept off ahead of them. A walker kicks a
	 * body only going faster than this across the ground (blocks a tick: a sprint is about 0.28, a walk 0.22) or coming
	 * down onto it faster than {@link #WALKER_DROP_SPEED}; never sneaking, unless falling onto it.
	 */
	private static final double WALKER_KICK_SPEED = 0.3, WALKER_DROP_SPEED = 0.4;

	private final Level level;
	/** Never counted as moving into the body: the body's own entity (a corpse, or a living player ragdolling). */
	private final Entity self;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
	/**
	 * The chunk last read and its packed position ({@link #NO_CHUNK} for none), so a body's blocks are read from chunks
	 * already loaded and never through the level, whose reads load (and on the server, make) a missing chunk and queue the
	 * chunk tickets' updates on every miss of its small cache. Forgotten at the start of each look, so a chunk that
	 * unloaded since is never read.
	 */
	private net.minecraft.world.level.chunk.@org.jspecify.annotations.Nullable LevelChunk chunk;
	private long chunkKey = NO_CHUNK;
	private static final long NO_CHUNK = Long.MIN_VALUE;

	public LevelRagdollWorld(Level level, Entity self) {
		this.level = level;
		this.self = self;
	}

	/** The loaded chunk holding the column at {@code x}, {@code z}, or null if it isn't loaded; never loads one. */
	private net.minecraft.world.level.chunk.@org.jspecify.annotations.Nullable LevelChunk chunkAt(int x, int z) {
		long key = net.minecraft.world.level.ChunkPos.pack(x >> 4, z >> 4);
		if (key != chunkKey) {
			chunkKey = key;
			chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		}
		return chunk;
	}

	/** The block at {@link #cursor}, from a loaded chunk; {@code unloaded} where its chunk isn't loaded. */
	private BlockState blockAt(BlockState unloaded) {
		net.minecraft.world.level.chunk.LevelChunk at = chunkAt(cursor.getX(), cursor.getZ());
		return at == null ? unloaded : at.getBlockState(cursor);
	}

	@Override
	public void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
		if (!(minX > -RagdollBody.WORLD_END && maxX < RagdollBody.WORLD_END && minZ > -RagdollBody.WORLD_END && maxZ < RagdollBody.WORLD_END)) {
			// past the end of the world (see RagdollBody#sane): nothing there, and counting blocks up to it would never end
			return;
		}
		int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY), z0 = (int) Math.floor(minZ);
		int x1 = (int) Math.floor(maxX), y1 = (int) Math.floor(maxY), z1 = (int) Math.floor(maxZ);
		long volume = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
		if (volume > MAX_BLOCKS) {
			// shrink toward the middle until it fits (a huge body flung far: it'll catch up next tick)
			double shrink = Math.cbrt((double) MAX_BLOCKS / volume);
			double cx = (minX + maxX) * 0.5, cy = (minY + maxY) * 0.5, cz = (minZ + maxZ) * 0.5;
			x0 = (int) Math.floor(cx - (cx - minX) * shrink);
			x1 = (int) Math.floor(cx + (maxX - cx) * shrink);
			y0 = (int) Math.floor(cy - (cy - minY) * shrink);
			y1 = (int) Math.floor(cy + (maxY - cy) * shrink);
			z0 = (int) Math.floor(cz - (cz - minZ) * shrink);
			z1 = (int) Math.floor(cz + (maxZ - cz) * shrink);
		}
		y0 = Math.max(y0, level.getMinY());
		y1 = Math.min(y1, level.getMaxY());
		chunkKey = NO_CHUNK;
		for (int bx = x0; bx <= x1; bx++) {
			for (int bz = z0; bz <= z1; bz++) {
				for (int by = y0; by <= y1; by++) {
					cursor.set(bx, by, bz);
					// (on the server, land not loaded is a wall: a body never falls into it; on the client, a chunk not
					// received yet is air, as the game has it)
					BlockState state = blockAt(level.isClientSide() ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
						: net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
					if (state.isAir()) {
						continue;
					}
					VoxelShape shape = state.getCollisionShape(level, cursor);
					if (shape.isEmpty()) {
						continue;
					}
					double grip = grip(state), bounce = bounce(state);
					if (shape == Shapes.block()) {
						// (nearly every block: no list of boxes made for it)
						out.add(bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0, grip, bounce);
						continue;
					}
					for (AABB box : shape.toAabbs()) {
						out.add(bx + box.minX, by + box.minY, bz + box.minZ, bx + box.maxX, by + box.maxY, bz + box.maxZ, grip, bounce);
					}
				}
			}
		}
		bodiesUnder(minX, minY, minZ, maxX, maxY, maxZ, out);
	}

	/**
	 * Andy's Visceral pick (2026-12-01): "bodies pile up on each other"; and (2026-12-03, of a heap of bodies lying through
	 * each other) "can they ALL have collision?". A ragdoll (a corpse, a mob knocked limp, a limp player) lies on the
	 * bodies under it: every point of another ragdoll lower down than this one is a small solid box
	 * ({@link #BODY_POINT_SHARE} of the point's own size), and someone downed lying on the ground (Jaymo's Powers) is a
	 * row of low boxes along their length ({@link #downed}) to a body on top of them ({@link #downedUnder}), so the dead
	 * and the fallen heap up instead of sinking through
	 * each other. Lower is by where the two bodies' middles are, not where their entities stand (a body draped over another
	 * stands on the ground beside it); within {@link #BODY_UNDER_SLACK} of each other, the one made first lies under. Only
	 * the lower body is solid to the upper (the one under doesn't feel the one on top), so two bodies never shove each
	 * other back and forth.
	 */
	private void bodiesUnder(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
		Laid own = laid(self);
		if (own == null) {
			// (the body being stepped isn't known as one yet: no heap to sort, it falls on the ground)
			return;
		}
		double ownMiddle = own.middleY();
		AABB area = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
		for (Entity other : level.getEntities(self, area, LevelRagdollWorld::body)) {
			if (downed(other)) {
				if (downedUnder(other, ownMiddle)) {
					downedBoxes(other, out);
				}
				continue;
			}
			Laid laid = laid(other);
			if (laid == null) {
				continue;
			}
			if (!under(other, laid.middleY(), ownMiddle)) {
				continue;
			}
			laid.addPoints(BODY_POINT_SHARE, out);
		}
	}

	/**
	 * Andy (2026-12-12, husk bodies in a heap "glitching and flying around"): which of two bodies lies under was worked out
	 * afresh every tick from where their middles were, so two bodies lying through each other at about the same height
	 * swapped as they settled. The one that had been on top was suddenly solid to the other, still inside it, and shoved it
	 * out; then they swapped back. Now the pair keeps the order it was first given until the one under rises clearly
	 * above the other ({@link #BODY_ORDER_FLIP}), shared by both bodies so they never both feel each other.
	 */
	private boolean under(Entity other, double middle, double ownMiddle) {
		boolean fresh = middle < ownMiddle - BODY_UNDER_SLACK || middle <= ownMiddle + BODY_UNDER_SLACK && other.getId() < self.getId();
		return kept(other, fresh, middle <= ownMiddle + BODY_ORDER_FLIP, middle < ownMiddle - BODY_ORDER_FLIP, middle, ownMiddle);
	}

	/**
	 * Andy (2026-12-23, a clip of a pillager's body flipping and hopping on the spot by a wall, on and on, while he walked up
	 * and gutted it: "bodies still glitching when downed"): someone downed was solid to every body that touched them, under
	 * it or not. A body lying on the ground where someone downed lay (or crawled to) was inside their boxes, and was shoved
	 * out of them every tick they moved: as they crawled and turned (Jaymo's Powers' DownedCrawl, away from whoever comes
	 * near) the boxes swept through it, flinging it about for as long as they kept moving. Now they hold up only a body that
	 * lies on top of them: its middle above their top when they first meet ({@link #DOWNED_ON_TOP}), and it stays held up
	 * until it sinks clearly below it ({@link #DOWNED_SLIP}), off them. A body lying on the ground beside them or under
	 * them doesn't feel them, as the one under a heap doesn't feel the one on top.
	 */
	private boolean downedUnder(Entity other, double ownMiddle) {
		double top = other.getY() + DOWNED_HEIGHT * ((LivingEntity) other).getDimensions(net.minecraft.world.entity.Pose.STANDING).height();
		boolean onTop = ownMiddle > top + DOWNED_ON_TOP;
		return kept(other, onTop, ownMiddle > top - DOWNED_SLIP, onTop, top, ownMiddle);
	}

	/**
	 * Whether {@code other} lies under this body, keeping the pair's order once it's set: {@code fresh} for a pair met for
	 * the first time (or not asked about for a while), {@code stayUnder} for one that lay under last time, {@code becomeUnder}
	 * for one that didn't. {@code middle} and {@code ownMiddle} are for the log.
	 */
	private boolean kept(Entity other, boolean fresh, boolean stayUnder, boolean becomeUnder, double middle, double ownMiddle) {
		long now = level.getGameTime();
		int lo = Math.min(self.getId(), other.getId()), hi = Math.max(self.getId(), other.getId());
		long key = (long) lo << 32 | (hi & 0xFFFFFFFFL);
		synchronized (BODY_ORDER) {
			java.util.HashMap<Long, long[]> pairs = BODY_ORDER.computeIfAbsent(level, l -> new java.util.HashMap<>());
			long[] pruned = pairs.computeIfAbsent(PRUNED_AT, k -> new long[] {0, 0});
			if (pairs.size() > BODY_ORDER_PRUNE_AT && now - pruned[1] >= BODY_ORDER_FORGET) {
				// (at most every few seconds, so a big heap that's all still in use isn't swept on every ask)
				pruned[1] = now;
				pairs.entrySet().removeIf(e -> e.getKey() != PRUNED_AT && (now - e.getValue()[1] > BODY_ORDER_FORGET || now < e.getValue()[1]));
			}
			long[] seen = pairs.get(key);
			boolean under = fresh;
			if (seen != null && now - seen[1] <= BODY_ORDER_FORGET && now >= seen[1]) {
				boolean was = seen[0] == other.getId();
				under = was ? stayUnder : becomeUnder;
				if (under != was) {
					logSwap(other, middle, ownMiddle, under);
				}
			} else if (seen == null) {
				seen = new long[2];
				pairs.put(key, seen);
			}
			seen[0] = under ? other.getId() : self.getId();
			seen[1] = now;
			return under;
		}
	}

	/** Game time a swap was last logged ({@link #logSwap}), so a heap that keeps swapping doesn't flood the log. */
	private static long lastSwapLog = Long.MIN_VALUE;

	/**
	 * Logs two bodies swapping which lies under (a clear rise, past {@link #BODY_ORDER_FLIP}): the bodies, where, and their
	 * middles, so a heap still moving on its own shows in the log. At most one line a second.
	 */
	private void logSwap(Entity other, double middle, double ownMiddle, boolean otherNowUnder) {
		long now = level.getGameTime();
		if (lastSwapLog != Long.MIN_VALUE && now - lastSwapLog < 20 && now >= lastSwapLog) {
			return;
		}
		lastSwapLog = now;
		com.jaymoskitchen.JaymosKitchen.LOGGER.info("[ragdoll] bodies swapped which lies under ({}): {} #{} at {} middle {} / {} #{} at {} middle {}; now under: #{}",
			level.isClientSide() ? "client" : "server", name(self), self.getId(), where(self), String.format(java.util.Locale.ROOT, "%.2f", ownMiddle),
			name(other), other.getId(), where(other), String.format(java.util.Locale.ROOT, "%.2f", middle), otherNowUnder ? other.getId() : self.getId());
	}

	private static String name(Entity entity) {
		return entity instanceof CorpseEntity ? "body" : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
	}

	private static String where(Entity entity) {
		return String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", entity.getX(), entity.getY(), entity.getZ());
	}

	/** Each level's pairs of bodies (lower id, higher id) and which lies under, with the game time last asked. */
	private static final java.util.Map<Level, java.util.HashMap<Long, long[]>> BODY_ORDER = new java.util.WeakHashMap<>();
	/** A pair's order is kept while it's asked about at least this often (ticks: a sleeping body looks every 40). */
	private static final long BODY_ORDER_FORGET = 100;
	/** The key a level's pairs keep the game time of their last sweep under (never a pair: ids aren't negative). */
	private static final long PRUNED_AT = Long.MIN_VALUE;
	/** Forgotten pairs are swept out once a level holds more than this many. */
	private static final int BODY_ORDER_PRUNE_AT = 256;
	/** The body under has to rise this far above the other's middle (blocks) before they swap. */
	private static final double BODY_ORDER_FLIP = 0.2;

	/** Another body's point is solid to this one as a box this share of its size. */
	private static final double BODY_POINT_SHARE = 0.9;
	/** Bodies whose middles are within this height of each other: the one made first lies under. */
	private static final double BODY_UNDER_SLACK = 0.08;
	/**
	 * Someone downed lies their length along the way they face, their feet where they stand: as solid this far each way
	 * from there (of their standing height), this wide either side, and this high (Jaymo's Powers lays them out a head
	 * ahead and the feet behind, or the other way on their back, about as far).
	 */
	private static final double DOWNED_HALF_LENGTH = 0.5, DOWNED_HALF_WIDTH = 0.13, DOWNED_HEIGHT = 0.15;
	/**
	 * A body is held up by someone downed only once its middle is this far over the top of their boxes (blocks), and is let
	 * down again once its middle sinks this far under it ({@link #downedUnder}).
	 */
	private static final double DOWNED_ON_TOP = 0.0, DOWNED_SLIP = 0.08;
	/** Jaymo's Powers' tag on someone downed (Downed.DOWNED_TAG). */
	private static final String DOWNED_TAG = "jaymospowers_downed";

	/** Whether {@code entity} is a body something can lie on: a ragdoll, or someone downed. */
	private static boolean body(Entity entity) {
		return entity instanceof CorpseEntity || MobRagdolls.isLimp(entity) || LivingRagdolls.isLimp(entity) || downed(entity);
	}

	/** Someone downed lying on the ground (Jaymo's Powers), not carried off, and not knocked limp (that's a ragdoll). */
	static boolean downed(Entity entity) {
		return entity instanceof LivingEntity living && living.isAlive() && entity.entityTags().contains(DOWNED_TAG) && !entity.isPassenger()
			&& !MobRagdolls.isLimp(entity) && !LivingRagdolls.isLimp(entity);
	}

	/** Someone downed as solid boxes: four along their length, low on the ground. */
	private static void downedBoxes(Entity entity, Boxes out) {
		LivingEntity living = (LivingEntity) entity;
		double tall = living.getDimensions(net.minecraft.world.entity.Pose.STANDING).height();
		double half = DOWNED_HALF_LENGTH * tall, side = DOWNED_HALF_WIDTH * tall, top = living.getY() + DOWNED_HEIGHT * tall;
		double yaw = Math.toRadians(living.yBodyRot);
		double ax = -Math.sin(yaw), az = Math.cos(yaw);
		for (int k = 0; k < 4; k++) {
			// (the boxes' middles a quarter of the length apart, the end ones a half box in from the ends)
			double t = -half + side + (half - side) * 2.0 * k / 3.0;
			double cx = living.getX() + ax * t, cz = living.getZ() + az * t;
			out.add(cx - side, living.getY(), cz - side, cx + side, top, cz + side);
		}
	}

	/**
	 * The top of the bodies under {@code box} (corpses, limp bodies, the downed) that something falling (a gib, a severed
	 * limb) comes down on: the highest top under its footprint no higher than {@code from} (where its bottom was before
	 * this tick's move) and above its bottom now; NaN if it's clear of them.
	 */
	public static double bodyTop(Level level, @org.jspecify.annotations.Nullable Entity skip, AABB box, double from) {
		Boxes found = new Boxes();
		AABB area = new AABB(box.minX, box.minY - 1.0, box.minZ, box.maxX, Math.max(box.maxY, from) + 0.5, box.maxZ);
		for (Entity other : level.getEntities(skip, area.inflate(1.0, 0.0, 1.0), LevelRagdollWorld::body)) {
			if (downed(other)) {
				downedBoxes(other, found);
				continue;
			}
			Laid laid = laid(other);
			if (laid != null) {
				laid.addPoints(BODY_POINT_SHARE, found);
			}
		}
		double best = Double.NaN;
		double[] d = found.data;
		for (int b = 0; b < found.size; b++) {
			int o = b * 9;
			double top = d[o + 4];
			if (d[o] < box.maxX && d[o + 3] > box.minX && d[o + 2] < box.maxZ && d[o + 5] > box.minZ && top <= from + 1.0E-3
				&& top > box.minY && (Double.isNaN(best) || top > best)) {
				best = top;
			}
		}
		return best;
	}

	/** A ragdoll as this side knows it: its rig and its points (x, y, z each; a lost part's are NaN). */
	public record Laid(RagdollRig rig, double[] xyz) {
		/** The height of its middle (the trunk's points). */
		double middleY() {
			int n = Math.min(4, rig.count);
			double sum = 0.0;
			int counted = 0;
			for (int i = 0; i < n; i++) {
				double y = xyz[i * 3 + 1];
				if (!Double.isNaN(y)) {
					sum += y;
					counted++;
				}
			}
			return counted == 0 ? xyz[1] : sum / counted;
		}

		/** How many boxes go between the two points of each edge ({@link RagdollRig#edgeA}). */
		private static final int BETWEEN = 2;

		/** Each point as a solid box, {@code share} of its size. */
		void addPoints(double share, Boxes out) {
			for (int i = 0; i < rig.count; i++) {
				double r = rig.radius[i] * share, x = xyz[i * 3], y = xyz[i * 3 + 1], z = xyz[i * 3 + 2];
				if (r <= 0.0 || Double.isNaN(y)) {
					continue;
				}
				out.addBody(x - r, y - r, z - r, x + r, y + r, z + r);
			}
			// and between them along its limbs and the rim of its trunk, or another's arm sinks in between shoulder and hand
			for (int e = 0; e < rig.edgeA.length; e++) {
				int a = rig.edgeA[e] * 3, b = rig.edgeB[e] * 3;
				double r = Math.min(rig.radius[rig.edgeA[e]], rig.radius[rig.edgeB[e]]) * share;
				if (r <= 0.0 || Double.isNaN(xyz[a + 1]) || Double.isNaN(xyz[b + 1])) {
					continue;
				}
				for (int k = 1; k <= BETWEEN; k++) {
					double u = k / (BETWEEN + 1.0);
					double x = xyz[a] + (xyz[b] - xyz[a]) * u, y = xyz[a + 1] + (xyz[b + 1] - xyz[a + 1]) * u;
					double z = xyz[a + 2] + (xyz[b + 2] - xyz[a + 2]) * u;
					out.addBody(x - r, y - r, z - r, x + r, y + r, z + r);
				}
			}
		}

		static Laid of(RagdollBody body) {
			double[] xyz = new double[body.rig.count * 3];
			for (int i = 0; i < body.rig.count; i++) {
				boolean gone = body.lost(i);
				xyz[i * 3] = gone ? Double.NaN : body.x[i];
				xyz[i * 3 + 1] = gone ? Double.NaN : body.y[i];
				xyz[i * 3 + 2] = gone ? Double.NaN : body.z[i];
			}
			return new Laid(body.rig, xyz);
		}
	}

	/** On a client: the ragdolls it was sent (or works out itself), by entity id (set by the client, ClientRagdolls). */
	private static volatile java.util.function.@org.jspecify.annotations.Nullable IntFunction<@org.jspecify.annotations.Nullable Laid> clientBodies;

	public static void setClientBodies(java.util.function.IntFunction<@org.jspecify.annotations.Nullable Laid> bodies) {
		clientBodies = bodies;
	}

	/** {@code entity}'s ragdoll as this side knows it now, or null if it isn't lying as one. */
	static @org.jspecify.annotations.Nullable Laid laid(Entity entity) {
		if (entity.level().isClientSide()) {
			var bodies = clientBodies;
			return bodies == null ? null : bodies.apply(entity.getId());
		}
		RagdollBody body = entity instanceof CorpseEntity corpse ? corpse.physicsBody()
			: MobRagdolls.isLimp(entity) ? MobRagdolls.live(entity)
			: entity instanceof net.minecraft.server.level.ServerPlayer player && LivingRagdolls.isLimp(player) ? LivingRagdolls.lastBody(player)
			: null;
		return body == null ? null : Laid.of(body);
	}

	@Override
	public void movers(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
		AABB area = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
		for (Entity entity : level.getEntities(self, area, LevelRagdollWorld::moves)) {
			double vx = entity.getX() - entity.xo, vy = entity.getY() - entity.yo, vz = entity.getZ() - entity.zo;
			double speed = vx * vx + vy * vy + vz * vz;
			if (speed < MOVER_MIN_SPEED * MOVER_MIN_SPEED || speed > MOVER_MOST_SPEED * MOVER_MOST_SPEED
				|| stepsOver(entity, vx, vy, vz)) {
				continue;
			}
			AABB box = entity.getBoundingBox();
			out.add(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, vx, vy, vz);
		}
	}

	/**
	 * Whether a living walker passes over the body without moving it: at a walk or slower, or sneaking, and not coming down
	 * on it hard; and never the one dragging or carrying it.
	 */
	private boolean stepsOver(Entity entity, double vx, double vy, double vz) {
		if (!(entity instanceof LivingEntity walker)) {
			return false;
		}
		if (self instanceof CorpseEntity corpse && (entity == corpse.dragger() || entity == corpse.carrier())) {
			return true;
		}
		if (vy < -WALKER_DROP_SPEED) {
			return false;
		}
		return walker.isShiftKeyDown() || vx * vx + vz * vz < WALKER_KICK_SPEED * WALKER_KICK_SPEED;
	}

	/** Walkers, riders and vehicles kick bodies; other bodies, items, arrows and the like don't. */
	private static boolean moves(Entity entity) {
		if (entity instanceof CorpseEntity || entity.isSpectator() || !entity.isAlive()) {
			return false;
		}
		return entity instanceof LivingEntity || entity instanceof AbstractBoat
			|| entity instanceof com.jaymoskitchen.horse.CartEntity
			|| BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().contains("minecart");
	}

	/**
	 * How well a block grips a body (Ragdoll Deaths' BlockColliders, Frostfleee, MIT). The game gives every block a
	 * slipperiness, how much speed a walker keeps each tick: 0.6 for nearly everything, 0.98 for ice, 0.989 for blue ice.
	 * Mapped so ordinary blocks grip well and ice hardly at all; honey holds on.
	 */
	static double grip(BlockState state) {
		if (state.is(net.minecraft.world.level.block.Blocks.HONEY_BLOCK)) {
			return 2.5;
		}
		return Math.clamp((1.0 - state.getBlock().getFriction()) * 2.0, 0.02, RagdollWorld.PLAIN_GRIP);
	}

	/** How much a block gives back of a body striking it: slime most, a bed some. */
	static double bounce(BlockState state) {
		if (state.is(net.minecraft.world.level.block.Blocks.SLIME_BLOCK)) {
			return 0.8;
		}
		return state.getBlock() instanceof net.minecraft.world.level.block.BedBlock ? 0.5 : 0.0;
	}

	@Override
	public int medium(double x, double y, double z) {
		cursor.set(Math.floor(x), Math.floor(y), Math.floor(z));
		chunkKey = NO_CHUNK;
		BlockState state = blockAt(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		if (state.is(net.minecraft.world.level.block.Blocks.COBWEB)) {
			return WEB;
		}
		if (state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)) {
			return POWDER_SNOW;
		}
		return state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH) ? BRAMBLE : CLEAR;
	}

	/** How fast a current carries a floating body along at the strongest flow, blocks a second (Ragdoll Deaths). */
	private static final double CURRENT = 3.2;
	/** A bubble column carries a body up from soul sand, or down over magma, toward this speed (blocks a second). */
	private static final double SOUL_SAND_LIFT = 14.0, MAGMA_PULL = -3.0;

	@Override
	public boolean current(double x, double y, double z, double[] out) {
		cursor.set(Math.floor(x), Math.floor(y), Math.floor(z));
		chunkKey = NO_CHUNK;
		BlockState state = blockAt(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		if (state.is(net.minecraft.world.level.block.Blocks.BUBBLE_COLUMN)) {
			out[0] = out[2] = 0.0;
			out[1] = state.getValue(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN) ? MAGMA_PULL : SOUL_SAND_LIFT;
			return true;
		}
		net.minecraft.world.level.material.FluidState fluid = state.getFluidState();
		if (!fluid.is(net.minecraft.tags.FluidTags.WATER)) {
			return false;
		}
		net.minecraft.world.phys.Vec3 flow = fluid.getFlow(level, cursor);
		if (flow.lengthSqr() < 1.0E-6) {
			return false;
		}
		out[0] = flow.x * CURRENT;
		out[1] = 0.0;
		out[2] = flow.z * CURRENT;
		return true;
	}

	/** A piston moves its block one block in two ticks; a part in front of it is carried a little faster (Ragdoll Deaths). */
	private static final double PISTON_SPEED = 0.55;

	@Override
	public void pistons(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
		int x0 = (int) Math.floor(minX) - 1, y0 = (int) Math.floor(minY) - 1, z0 = (int) Math.floor(minZ) - 1;
		int x1 = (int) Math.floor(maxX) + 1, y1 = (int) Math.floor(maxY) + 1, z1 = (int) Math.floor(maxZ) + 1;
		if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MAX_BLOCKS) {
			return;
		}
		chunkKey = NO_CHUNK;
		for (int bx = x0; bx <= x1; bx++) {
			for (int bz = z0; bz <= z1; bz++) {
				net.minecraft.world.level.chunk.LevelChunk at = chunkAt(bx, bz);
				if (at == null || at.getBlockEntities().isEmpty()) {
					continue;
				}
				for (int by = y0; by <= y1; by++) {
					// (read from the chunk's own map: no block entity is made, and no chunk is loaded)
					if (!(at.getBlockEntities().get(cursor.set(bx, by, bz))
						instanceof net.minecraft.world.level.block.piston.PistonMovingBlockEntity moving)) {
						continue;
					}
					float progress = moving.getProgress(1.0F);
					if (progress >= 1.0F) {
						continue;
					}
					net.minecraft.core.Direction way = moving.getMovementDirection();
					// where the moving block is now: it starts a block back from where it ends and slides in
					double back = 1.0 - progress;
					double ox = bx - way.getStepX() * back, oy = by - way.getStepY() * back, oz = bz - way.getStepZ() * back;
					out.add(ox, oy, oz, ox + 1, oy + 1, oz + 1, way.getStepX() * PISTON_SPEED, way.getStepY() * PISTON_SPEED,
						way.getStepZ() * PISTON_SPEED);
				}
			}
		}
	}

	@Override
	public int fluid(double x, double y, double z) {
		cursor.set(x, y, z);
		chunkKey = NO_CHUNK;
		net.minecraft.world.level.chunk.LevelChunk at = chunkAt(cursor.getX(), cursor.getZ());
		FluidState fluid = at == null ? net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState() : at.getFluidState(cursor);
		if (fluid.isEmpty()) {
			return AIR;
		}
		// only below the fluid's surface
		if (y > cursor.getY() + fluid.getHeight(level, cursor)) {
			return AIR;
		}
		return fluid.is(FluidTags.LAVA) ? LAVA : fluid.is(FluidTags.WATER) ? WATER : AIR;
	}
}
