package com.jaymoskitchen.ragdoll;

/**
 * What a ragdoll can bump into, asked once a tick around the body (see {@link RagdollBody#step}). The game's side is
 * {@code LevelRagdollWorld}; the checks in tools/ragdoll_sim build their own.
 */
public interface RagdollWorld {
	/** Adds every solid box overlapping the given box to {@code out}. */
	void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out);

	/** Adds every moving thing (a walker, a cart, a boat) overlapping the given box to {@code out}, with its speed. */
	default void movers(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
	}

	/** What's at a point: {@link #AIR}, {@link #WATER} or {@link #LAVA}. */
	default int fluid(double x, double y, double z) {
		return AIR;
	}

	int AIR = 0, WATER = 1, LAVA = 2;

	/**
	 * Something with no collision that a body sinks into and is held by, at a point: {@link #CLEAR}, {@link #WEB} (a
	 * cobweb catches it and holds it almost still), {@link #POWDER_SNOW} (sinks part way in and is held there) or
	 * {@link #BRAMBLE} (a sweet berry bush slows it). From Ragdoll Deaths' FluidForces (Frostfleee, MIT).
	 */
	default int medium(double x, double y, double z) {
		return CLEAR;
	}

	int CLEAR = 0, WEB = 1, POWDER_SNOW = 2, BRAMBLE = 3;

	/**
	 * Where the water at a point carries what's in it, blocks a second, into {@code out} (x, y, z): its current, and a
	 * bubble column's rise (soul sand) or pull down (magma). False where it carries nothing.
	 */
	default boolean current(double x, double y, double z, double[] out) {
		return false;
	}

	/**
	 * Every block a piston is moving overlapping the given box, as a box where it is now with the speed it moves at
	 * (blocks a tick), into {@code out}.
	 */
	default void pistons(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
	}

	/** How well an ordinary block grips a body lying on it. */
	double PLAIN_GRIP = 0.8;

	/** A growable list of boxes, six numbers each (min x y z, max x y z), with an optional speed (three more). */
	final class Boxes {
		double[] data = new double[9 * 16];
		/** Each box's surface: how well it grips (stone about 0.8, ice about 0.05) and how much it gives back (slime 0.8). */
		double[] grip = new double[16], bounce = new double[16];
		/** Whether box {@code b} is a point of another body (see {@link #addBody}), not a block. */
		boolean[] body = new boolean[16];
		int size;

		public void clear() {
			size = 0;
		}

		/** The grip of box {@code b}'s surface. */
		public double grip(int b) {
			return grip[b];
		}

		/** How much box {@code b}'s surface gives back of a body striking it. */
		public double bounce(int b) {
			return bounce[b];
		}

		/** A solid box with its own surface (ice, slime, honey...). */
		public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double grip, double bounce) {
			add(minX, minY, minZ, maxX, maxY, maxZ, 0, 0, 0);
			this.grip[size - 1] = grip;
			this.bounce[size - 1] = bounce;
		}

		/** Whether box {@code b} is a point of another body, not a block. */
		public boolean body(int b) {
			return body[b];
		}

		/** A point of another body lying under this one, as a solid box. */
		public void addBody(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
			add(minX, minY, minZ, maxX, maxY, maxZ, 0, 0, 0);
			body[size - 1] = true;
		}

		public int size() {
			return size;
		}

		/** Number {@code k} of box {@code b}: 0-5 its least x y z and greatest x y z, 6-8 its speed. */
		public double get(int b, int k) {
			return data[b * 9 + k];
		}

		public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
			add(minX, minY, minZ, maxX, maxY, maxZ, 0, 0, 0);
		}

		public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double vx,
			double vy, double vz) {
			if ((size + 1) * 9 > data.length) {
				data = java.util.Arrays.copyOf(data, data.length * 2);
			}
			if (size + 1 > grip.length) {
				grip = java.util.Arrays.copyOf(grip, grip.length * 2);
				bounce = java.util.Arrays.copyOf(bounce, bounce.length * 2);
				body = java.util.Arrays.copyOf(body, body.length * 2);
			}
			grip[size] = PLAIN_GRIP;
			bounce[size] = 0.0;
			body[size] = false;
			int o = size++ * 9;
			data[o] = minX;
			data[o + 1] = minY;
			data[o + 2] = minZ;
			data[o + 3] = maxX;
			data[o + 4] = maxY;
			data[o + 5] = maxZ;
			data[o + 6] = vx;
			data[o + 7] = vy;
			data[o + 8] = vz;
		}
	}
}
