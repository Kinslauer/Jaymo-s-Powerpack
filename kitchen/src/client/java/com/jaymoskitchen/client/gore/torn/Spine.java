/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/Spine.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: its size in blocks a pixel given by the head as drawn; the body's way a straight line in from the hole; a
 * frame's nodes and turns written into arrays kept with it (nothing made per frame).
 */
package com.jaymoskitchen.client.gore.torn;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The spine of a torn-off head, simulated on this client: a chain of {@link SpineTuning#VERTEBRAE} links, one per vertebra,
 * hung from the skull (node 0) and swinging under its own weight (positions kept from one tick to the next, Verlet, the
 * links solved as constraints). Each link keeps its length; each vertebra turns at most {@link SpineTuning#MAX_BEND} from
 * the next and springs a little back towards straight, the first leaving the skull along the neck, so it bends and sways
 * but never folds or goes limp like a rope. It lies on what it falls on.
 * <p>
 * While it comes out of the body (the hole in the neck, and the way in from it), only the part already out moves freely:
 * how much is out follows how far the skull is from the hole, never going back, and the vertebrae still inside slide
 * along their way, one after another through the hole. Ticked by {@link Spines}; drawn between two ticks
 * ({@link #drawn}), the first links following the skull of the frame itself, so that the spine never lags the head.
 */
final class Spine {
	static final int NODES = SpineTuning.VERTEBRAE + 1;
	/** Back-and-forth passes tying the free part of a spine coming out to the part still in the body. */
	private static final int FIT_PASSES = 10;
	private static final float LENGTH = SpineTuning.VERTEBRAE * SpineTuning.PITCH;
	private static final Vec3 DOWN = new Vec3(0.0, -1.0, 0.0);

	/** Blocks a model pixel, as the head is drawn. */
	private final double pixel;
	/** Each node now and a tick before (the chain's speed), and where it was drawn from at the last tick. */
	private final Vec3[] position = new Vec3[NODES];
	private final Vec3[] last = new Vec3[NODES];
	private final Vec3[] previous = new Vec3[NODES];
	private Vec3 root;
	private Vec3 previousRoot;
	/** The way the neck points out of the head (world, unit): the first vertebra leaves the skull that way. */
	private Vec3 neck;
	/** The hole it comes out of and the way into the body from it (world, unit); null once it's all out. */
	private @Nullable Vec3 hole;
	private final Vec3 inward;
	/** How much of it is out of the body (model pixels along it), now and a tick before. */
	private float out;
	private float previousOut;
	private boolean free;

	/** A frame's nodes ({@link #drawn}) and each vertebra's turn ({@link #turns}): kept, filled each frame. */
	final double[] drawnX = new double[NODES], drawnY = new double[NODES], drawnZ = new double[NODES];
	final Quaternionf[] turns = new Quaternionf[NODES - 1];
	private final Vector3f carried = new Vector3f(), axis = new Vector3f(), previousAxis = new Vector3f(), side = new Vector3f(),
		scratch = new Vector3f();
	private final Quaternionf bend = new Quaternionf();
	private final Matrix3f basis = new Matrix3f();

	/**
	 * A spine hanging from {@code root}: still in the body from {@code hole} in along {@code inward} (all of it, but what the
	 * skull has already pulled out), or, with no hole, out already and hanging straight down. The skull was at
	 * {@code previousRoot} a tick before: the frames until the next tick draw the spine moving with it.
	 */
	Spine(Level level, Vec3 root, Vec3 previousRoot, Vec3 neck, double pixel, @Nullable Vec3 hole, Vec3 inward) {
		this.pixel = pixel;
		this.root = root;
		this.previousRoot = previousRoot;
		this.neck = neck;
		this.hole = hole;
		this.inward = inward;
		for (int i = 0; i < NODES - 1; i++) {
			this.turns[i] = new Quaternionf();
		}
		this.free = hole == null;
		this.out = hole == null ? 0.0F : pulledOut(root);
		this.position[0] = root;
		for (int i = 1; i < NODES; i++) {
			this.position[i] = hole != null ? comingOut(i, root, this.out) : root.add(DOWN.scale(blocks(i * SpineTuning.PITCH)));
		}
		// hung from the skull as it is now, at rest
		solve(level);
		Vec3 moved = previousRoot.subtract(root);
		// coming out of a body, it was a tick before as far out as the skull was then: moved with the skull instead, the part
		// already out would start inside the body, folded past what is still in
		this.previousOut = hole == null ? 0.0F : Math.min(this.out, pulledOut(previousRoot));
		for (int i = 0; i < NODES; i++) {
			this.last[i] = this.position[i];
			this.previous[i] = hole == null ? this.position[i].add(moved) : i == 0 ? previousRoot : comingOut(i, previousRoot, this.previousOut);
		}
	}

	/** The body's way at {@code depth} model pixels in from the hole. */
	private Vec3 channel(float depth) {
		Vec3 at = this.hole == null ? this.root : this.hole;
		return at.add(this.inward.scale(blocks(depth)));
	}

	/** How much of a spine still coming out the skull at {@code skull} has pulled out (model pixels). */
	private float pulledOut(Vec3 skull) {
		return Math.min(LENGTH, pixels(skull.distanceTo(channel(0.0F))) / SpineTuning.SLACK);
	}

	/** Node {@code i} of a spine pulled {@code outPixels} out by the skull at {@code skull}: on the straight from it to the hole, or still in. */
	private Vec3 comingOut(int i, Vec3 skull, float outPixels) {
		float along = i * SpineTuning.PITCH;
		if (along > outPixels) {
			return channel(along - outPixels);
		}
		return skull.lerp(channel(0.0F), along / Math.max(outPixels, 1.0E-3F));
	}

	/** How many vertebrae are out of the body (wholly). */
	int vertebraeOut() {
		return this.free ? SpineTuning.VERTEBRAE : (int) (this.out / SpineTuning.PITCH);
	}

	/** Whether it is all out of the body. */
	boolean free() {
		return this.free;
	}

	/** The furthest a node moved in the last tick (blocks). */
	double motion() {
		double most = 0.0;
		for (int i = 0; i < NODES; i++) {
			most = Math.max(most, this.position[i].distanceTo(this.previous[i]));
		}
		return most;
	}

	/** The node at the bottom, now (world). */
	Vec3 end() {
		return this.position[NODES - 1];
	}

	/** Holds it as it is: the speed it had is gone (a spine come to rest, or not simulated a while). */
	void still() {
		for (int i = 0; i < NODES; i++) {
			this.previous[i] = this.position[i];
			this.last[i] = this.position[i];
		}
		this.previousRoot = this.root;
		this.previousOut = this.out;
	}

	/**
	 * What's still in the body comes out all at once and hangs from the rest (a head that came to rest too near the hole to
	 * pull it all out, the body long gone): free from now on, with no speed.
	 */
	void release() {
		if (this.free) {
			return;
		}
		this.free = true;
		this.hole = null;
		this.out = LENGTH;
		this.previousOut = LENGTH;
		for (int i = 0; i < NODES; i++) {
			this.last[i] = this.position[i];
		}
	}

	/** One tick: the skull at {@code skull}, its neck pointing {@code neck} (world, unit). */
	void tick(Level level, Vec3 skull, Vec3 neck) {
		System.arraycopy(this.position, 0, this.previous, 0, NODES);
		this.previousRoot = this.root;
		this.previousOut = this.out;
		this.root = skull;
		this.neck = neck;
		if (!this.free) {
			this.out = Math.max(this.out, pulledOut(skull));
			this.free = this.out >= LENGTH - 1.0E-3F;
			if (this.free) {
				this.hole = null;
			}
		}
		Vec3 gravity = new Vec3(0.0, -SpineTuning.GRAVITY, 0.0);
		for (int i = 1; i < NODES; i++) {
			if (isInside(i)) {
				continue;
			}
			Vec3 speed = this.position[i].subtract(this.last[i]).scale(SpineTuning.DAMPING);
			this.last[i] = this.position[i];
			this.position[i] = this.position[i].add(speed).add(gravity);
		}
		solve(level);
		for (int i = 1; i < NODES; i++) {
			if (!isInside(i)) {
				rub(level, i);
			}
		}
		// never faster than a thrown head: a vertebra caught by a block or a hard pull does not shoot off
		for (int i = 1; i < NODES; i++) {
			Vec3 speed = this.position[i].subtract(this.last[i]);
			if (speed.lengthSqr() > SpineTuning.MAX_SPEED * SpineTuning.MAX_SPEED) {
				this.last[i] = this.position[i].subtract(speed.normalize().scale(SpineTuning.MAX_SPEED));
			}
		}
	}

	/** The links back to their lengths and bends, what is in the body on its way, what is out on top of blocks. */
	private void solve(Level level) {
		double link = blocks(SpineTuning.PITCH);
		if (this.free) {
			this.position[0] = this.root;
			bendFromSkull(level, link);
			return;
		}
		for (int pass = 0; pass < SpineTuning.ITERATIONS; pass++) {
			this.position[0] = this.root;
			for (int i = 1; i < NODES; i++) {
				if (isInside(i)) {
					this.position[i] = this.last[i] = channel(i * SpineTuning.PITCH - this.out);
				}
			}
			for (int i = 1; i < NODES; i++) {
				keepLength(i, link);
			}
			// the first link out of the skull along the neck, as if the skull were one more vertebra
			float stiffness = pass == 0 ? SpineTuning.STIFFNESS : 0.0F;
			spread(this.root.subtract(this.neck.scale(link)), 1, link, true, stiffness);
			for (int i = 1; i < NODES - 1; i++) {
				spread(this.position[i - 1], i + 1, link, i == 1 || isInside(i - 1), stiffness);
			}
			for (int i = 1; i < NODES; i++) {
				if (!isInside(i)) {
					collide(level, i);
				}
			}
		}
		fit(link, this.out);
	}

	/**
	 * A spine out of the body, held to its bends exactly: from the skull down, each link its length, turned
	 * {@link SpineTuning#STIFFNESS} of the way back towards the one above (the first towards the neck) and at most
	 * {@link SpineTuning#MAX_BEND} from it. A link that would go into what lies below keeps its heading and rises onto it
	 * instead. Solved once, from the skull, rather than by passes over the links: those only lean them towards their bends,
	 * and a spine lying on the ground then coils up like a rope and creeps round forever.
	 */
	private void bendFromSkull(Level level, double link) {
		double rest = blocks(SpineTuning.REST_HEIGHT);
		Vec3 above = this.neck;
		for (int i = 1; i < NODES; i++) {
			Vec3 from = this.position[i - 1];
			Vec3 d = this.position[i].subtract(from);
			Vec3 way = d.lengthSqr() < 1.0E-12 ? above : d.normalize();
			Vec3 straighter = way.add(above.subtract(way).scale(SpineTuning.STIFFNESS));
			if (straighter.lengthSqr() > 1.0E-12) {
				way = straighter.normalize();
			}
			double cos = Mth.clamp(way.dot(above), -1.0, 1.0);
			if (Math.acos(cos) > SpineTuning.MAX_BEND) {
				Vec3 aside = way.subtract(above.scale(cos));
				if (aside.lengthSqr() < 1.0E-12) {
					aside = above.cross(Math.abs(above.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0));
				}
				way = above.scale(Math.cos(SpineTuning.MAX_BEND)).add(aside.normalize().scale(Math.sin(SpineTuning.MAX_BEND)));
			}
			Vec3 at = from.add(way.scale(link));
			double top = ground(level, at, 0.0);
			if (!Double.isNaN(top) && at.y < top + rest) {
				double rise = Mth.clamp(top + rest - from.y, -link, link);
				double flat = Math.sqrt(link * link - rise * rise);
				Vec3 heading = new Vec3(way.x, 0.0, way.z);
				if (heading.lengthSqr() < 1.0E-12) {
					heading = new Vec3(above.x, 0.0, above.z);
				}
				heading = heading.lengthSqr() < 1.0E-12 ? new Vec3(1.0, 0.0, 0.0) : heading.normalize();
				way = heading.scale(flat / link).add(0.0, rise / link, 0.0);
				at = from.add(way.scale(link));
			}
			this.position[i] = at;
			above = way;
		}
	}

	/**
	 * The passes leave a fast-pulled chain stretched: the free links back to their lengths, keeping their directions (the
	 * chain follows the head as a pulled rope does, without levering), from the skull to the first vertebra still in the
	 * body, both held (back and forth from each end, then from the skull).
	 */
	private void fit(double link, float outPixels) {
		// at least the first vertebra, even before it is all out: the link from the skull to it takes up the slack
		int lastFree = NODES - 1;
		while (lastFree > 1 && !this.free && lastFree * SpineTuning.PITCH > outPixels) {
			lastFree--;
		}
		if (lastFree < NODES - 1) {
			for (int pass = 0; pass < FIT_PASSES; pass++) {
				for (int i = lastFree; i >= 1; i--) {
					this.position[i] = towards(this.position[i + 1], this.position[i], link);
				}
				for (int i = 1; i <= lastFree; i++) {
					this.position[i] = towards(this.position[i - 1], this.position[i], link);
				}
			}
			return;
		}
		for (int i = 1; i < NODES; i++) {
			this.position[i] = towards(this.position[i - 1], this.position[i], link);
		}
	}

	/** {@code node}, a link's length from {@code from}, the way it is from it. */
	private static Vec3 towards(Vec3 from, Vec3 node, double link) {
		Vec3 d = node.subtract(from);
		return d.lengthSqr() < 1.0E-12 ? node : from.add(d.normalize().scale(link));
	}

	/** Whether node {@code i} is still in the body. */
	private boolean isInside(int i) {
		return !this.free && i * SpineTuning.PITCH > this.out;
	}

	/** Node {@code i} back at a link's length from the one above it (moving only what is free to move). */
	private void keepLength(int i, double link) {
		Vec3 above = this.position[i - 1];
		Vec3 d = this.position[i].subtract(above);
		double length = d.length();
		if (length < 1.0E-9) {
			return;
		}
		Vec3 error = d.scale(1.0 - link / length);
		boolean aboveFixed = i == 1 || isInside(i - 1);
		boolean selfFixed = isInside(i);
		if (selfFixed && aboveFixed) {
			return;
		}
		if (aboveFixed) {
			this.position[i] = this.position[i].subtract(error);
		} else if (selfFixed) {
			this.position[i - 1] = this.position[i - 1].add(error);
		} else {
			this.position[i] = this.position[i].subtract(error.scale(0.5));
			this.position[i - 1] = this.position[i - 1].add(error.scale(0.5));
		}
	}

	/**
	 * Nodes {@code above} and {@code i}, two links apart, kept far enough apart that the vertebra between them turns at most
	 * {@link SpineTuning#MAX_BEND}, and pushed a little further apart, towards straight, by {@code stiffness} of the way (once
	 * a tick: more, and it would stand stiff against its weight). Both move by half, but one that is fixed (the skull, or
	 * still in the body).
	 */
	private void spread(Vec3 above, int i, double link, boolean aboveFixed, float stiffness) {
		if (isInside(i)) {
			return;
		}
		Vec3 d = this.position[i].subtract(above);
		double distance = d.length();
		if (distance < 1.0E-9) {
			return;
		}
		double straight = 2.0 * link;
		double least = straight * Math.cos(SpineTuning.MAX_BEND / 2.0);
		double target = Math.max(least, distance + (straight - distance) * stiffness);
		Vec3 push = d.scale((target - distance) / distance);
		if (aboveFixed) {
			this.position[i] = this.position[i].add(push);
		} else {
			this.position[i] = this.position[i].add(push.scale(0.5));
			this.position[i - 2] = this.position[i - 2].subtract(push.scale(0.5));
		}
	}

	/** A free node out of a block it went into: on top of it. */
	private void collide(Level level, int i) {
		double top = ground(level, this.position[i], 0.0);
		if (Double.isNaN(top)) {
			return;
		}
		Vec3 p = this.position[i];
		this.position[i] = new Vec3(p.x, top + blocks(SpineTuning.REST_HEIGHT), p.z);
		this.last[i] = new Vec3(this.last[i].x, this.position[i].y, this.last[i].z);
	}

	/**
	 * A free node lying on something, once the tick is solved: friction on all it moved this tick, the links' pulls included.
	 * Moved less than {@link SpineTuning#STATIC_SLIP}, it stays put; more, it slides, slowed.
	 */
	private void rub(Level level, int i) {
		Vec3 p = this.position[i];
		double top = ground(level, p, blocks(SpineTuning.CONTACT_MARGIN));
		if (Double.isNaN(top)) {
			return;
		}
		double y = Math.max(p.y, top + blocks(SpineTuning.REST_HEIGHT));
		double slideX = p.x - this.previous[i].x;
		double slideZ = p.z - this.previous[i].z;
		if (slideX * slideX + slideZ * slideZ < SpineTuning.STATIC_SLIP * SpineTuning.STATIC_SLIP) {
			this.position[i] = this.last[i] = new Vec3(this.previous[i].x, y, this.previous[i].z);
			return;
		}
		this.position[i] = new Vec3(p.x, y, p.z);
		this.last[i] = new Vec3(p.x - slideX * SpineTuning.GROUND_FRICTION, y, p.z - slideZ * SpineTuning.GROUND_FRICTION);
	}

	/**
	 * The top of what {@code p} lies on or is in (world y), counting it as lying when no more than its rest height and
	 * {@code margin} above it; NaN over nothing.
	 */
	private double ground(Level level, Vec3 p, double margin) {
		double rest = blocks(SpineTuning.REST_HEIGHT);
		double top = Double.NaN;
		BlockPos at = BlockPos.containing(p);
		for (BlockPos pos : new BlockPos[] {at, BlockPos.containing(p.x, p.y - rest - margin, p.z)}) {
			VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			for (AABB box : shape.toAabbs()) {
				AABB placed = box.move(pos);
				if (p.x < placed.minX || p.x > placed.maxX || p.z < placed.minZ || p.z > placed.maxZ) {
					continue;
				}
				if (p.y < placed.minY || p.y > placed.maxY + rest + margin) {
					continue;
				}
				if (Double.isNaN(top) || placed.maxY > top) {
					top = placed.maxY;
				}
			}
			if (pos.equals(at) && !Double.isNaN(top)) {
				break;
			}
		}
		return top;
	}

	/**
	 * The nodes as a frame draws them, at {@code partialTick}, into {@link #drawnX} and the rest: the skull at
	 * {@code skullX}, {@code skullY}, {@code skullZ} (the frame's own), those still in the body along their way, the others
	 * between their last two ticks, the first of them moved with the skull, less and less down the spine, each a link's
	 * length from the one above. Returns how far out of the body it is (model pixels; past its length once all out).
	 */
	float drawn(float partialTick, double skullX, double skullY, double skullZ) {
		double rootX = Mth.lerp(partialTick, this.previousRoot.x, this.root.x);
		double rootY = Mth.lerp(partialTick, this.previousRoot.y, this.root.y);
		double rootZ = Mth.lerp(partialTick, this.previousRoot.z, this.root.z);
		double followX = skullX - rootX, followY = skullY - rootY, followZ = skullZ - rootZ;
		float outNow = Mth.lerp(partialTick, this.previousOut, this.out);
		Vec3 hole = this.hole;
		if (!this.free && hole != null) {
			// as far out as this frame's skull has pulled it, should it be ahead of the tick
			double dx = skullX - hole.x, dy = skullY - hole.y, dz = skullZ - hole.z;
			outNow = Math.min(LENGTH, Math.max(outNow, pixels(Math.sqrt(dx * dx + dy * dy + dz * dz)) / SpineTuning.SLACK));
		}
		this.drawnX[0] = skullX;
		this.drawnY[0] = skullY;
		this.drawnZ[0] = skullZ;
		for (int i = 1; i < NODES; i++) {
			float along = i * SpineTuning.PITCH;
			if (!this.free && hole != null && along > outNow) {
				double depth = blocks(along - outNow);
				this.drawnX[i] = hole.x + this.inward.x * depth;
				this.drawnY[i] = hole.y + this.inward.y * depth;
				this.drawnZ[i] = hole.z + this.inward.z * depth;
				continue;
			}
			float share = Math.max(0.0F, 1.0F - (float) (i - 1) / SpineTuning.ROOT_FOLLOW);
			Vec3 a = this.previous[i], b = this.position[i];
			this.drawnX[i] = Mth.lerp(partialTick, a.x, b.x) + followX * share;
			this.drawnY[i] = Mth.lerp(partialTick, a.y, b.y) + followY * share;
			this.drawnZ[i] = Mth.lerp(partialTick, a.z, b.z) + followZ * share;
		}
		// each link its own length, turned as between the two ticks (a link turning fast would shrink)
		fitDrawn(blocks(SpineTuning.PITCH), this.free ? LENGTH + 1.0F : outNow);
		return this.free ? LENGTH + 1.0F : outNow;
	}

	/** {@link #fit} on a frame's nodes. */
	private void fitDrawn(double link, float outPixels) {
		int lastFree = NODES - 1;
		while (lastFree > 1 && outPixels <= LENGTH && lastFree * SpineTuning.PITCH > outPixels) {
			lastFree--;
		}
		if (lastFree < NODES - 1) {
			for (int pass = 0; pass < FIT_PASSES; pass++) {
				for (int i = lastFree; i >= 1; i--) {
					towardsDrawn(i + 1, i, link);
				}
				for (int i = 1; i <= lastFree; i++) {
					towardsDrawn(i - 1, i, link);
				}
			}
			return;
		}
		for (int i = 1; i < NODES; i++) {
			towardsDrawn(i - 1, i, link);
		}
	}

	/** A frame's node {@code node} a link's length from node {@code from}, the way it is from it. */
	private void towardsDrawn(int from, int node, double link) {
		double dx = this.drawnX[node] - this.drawnX[from], dy = this.drawnY[node] - this.drawnY[from], dz = this.drawnZ[node] - this.drawnZ[from];
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (length < 1.0E-6) {
			return;
		}
		double k = link / length;
		this.drawnX[node] = this.drawnX[from] + dx * k;
		this.drawnY[node] = this.drawnY[from] + dy * k;
		this.drawnZ[node] = this.drawnZ[from] + dz * k;
	}

	/**
	 * Each vertebra's turn for drawing, from the frame's nodes ({@link #drawn}), into {@link #turns}: its y along its link
	 * (towards the pelvis), its z towards the back, carried down the spine from the skull's back ({@code backX},
	 * {@code backY}, {@code backZ}, world, unit) without twisting (each turned only as much as its link turns from the one
	 * above).
	 */
	void turns(float backX, float backY, float backZ) {
		this.carried.set(backX, backY, backZ);
		boolean first = true;
		for (int i = 0; i < NODES - 1; i++) {
			float dx = (float) (this.drawnX[i + 1] - this.drawnX[i]), dy = (float) (this.drawnY[i + 1] - this.drawnY[i]),
				dz = (float) (this.drawnZ[i + 1] - this.drawnZ[i]);
			if (dx * dx + dy * dy + dz * dz < 1.0E-12F) {
				this.axis.set(0.0F, -1.0F, 0.0F);
			} else {
				this.axis.set(dx, dy, dz).normalize();
			}
			if (!first) {
				this.bend.rotationTo(this.previousAxis, this.axis).transform(this.carried);
			}
			first = false;
			// square to the link, then the third axis from the two
			this.scratch.set(this.axis).mul(this.carried.dot(this.axis));
			this.carried.sub(this.scratch);
			if (this.carried.lengthSquared() < 1.0E-8F) {
				boolean alongX = Math.abs(this.axis.x) >= 0.9F;
				this.carried.set(alongX ? 0.0F : 1.0F, alongX ? 1.0F : 0.0F, 0.0F);
				this.scratch.set(this.axis).mul(this.carried.dot(this.axis));
				this.carried.sub(this.scratch);
			}
			this.carried.normalize();
			this.side.set(this.axis).cross(this.carried);
			this.basis.set(this.side, this.axis, this.carried);
			this.turns[i].setFromNormalized(this.basis);
			this.previousAxis.set(this.axis);
		}
	}

	/** Blocks of {@code pixels} model pixels. */
	double blocks(float pixels) {
		return pixels * this.pixel;
	}

	private float pixels(double blocks) {
		return (float) (blocks / this.pixel);
	}
}
