package com.jaymoskitchen.ragdoll.balance;

/**
 * What a balancing body stands on and runs into: the same solid boxes as {@code RagdollWorld.solids} gives, which
 * {@link RagdollGround} hands over. Its own small interface, so that a check or a film can make up a world of its own.
 */
public interface Ground {
	/** Adds every solid box overlapping the given bounds to {@code out}. Asked once a tick, and not while at rest. */
	void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Solids out);

	/**
	 * Which reading of the blocks {@link #solids} last gave. A body that still has that one needn't ask again as long as
	 * {@link #keeps} says so.
	 */
	default long reading() {
		return 0L;
	}

	/** Whether {@link #solids}, asked for these bounds, would give {@code reading} again. If so, this counts as having asked. */
	default boolean keeps(long reading, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		return false;
	}

	/** A growable list of boxes, six numbers each: min x y z, max x y z. */
	final class Solids {
		double[] at = new double[6 * 48];
		int count;

		public void clear() {
			count = 0;
		}

		public int size() {
			return count;
		}

		/** Number {@code k} (0-5: min x y z, max x y z) of box {@code box}. */
		public double get(int box, int k) {
			return at[box * 6 + k];
		}

		public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
			int o = count * 6;
			if (o == at.length) {
				at = java.util.Arrays.copyOf(at, at.length * 2);
			}
			at[o] = minX;
			at[o + 1] = minY;
			at[o + 2] = minZ;
			at[o + 3] = maxX;
			at[o + 4] = maxY;
			at[o + 5] = maxZ;
			count++;
		}
	}
}
