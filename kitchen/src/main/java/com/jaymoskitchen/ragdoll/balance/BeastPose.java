package com.jaymoskitchen.ragdoll.balance;

/**
 * How a balancing body on four legs is to be drawn at one instant: how far each part is from where it stands at rest.
 * <p>
 * Everything is in body space at the root: blocks, feet on y = 0, +x to its left, +y <b>up</b>, +z to its front. A model's own
 * space has y and z the other way: a place (x, y, z) is (x, -y, -z) there, in pixels, and a turn (x, y, z, w) is
 * (x, -y, -z, w). Turns are whole ones about the part's own joint, made from the way it hangs at rest (legs straight down).
 * A body at rest gives no move and no turn, to the last bit.
 */
public final class BeastPose {
	/** The trunk's move at its pivot ({@link BeastBuild#pivotY}), and its turn. */
	public double x, y, z;
	public final double[] turn = {0, 0, 0, 1};
	/** The head's turn at the neck, over whatever the trunk does and wherever it looks. */
	public final double[] head = {0, 0, 0, 1};
	/** Each leg's joint's move, and its turn (four numbers each). Where they are on the ground, whatever the trunk does. */
	public final double[] legX = new double[4], legY = new double[4], legZ = new double[4], legTurn = new double[16];
	/**
	 * How far the lower half of each leg is turned about its own x, half way down ({@link BeastBuild#joint}), radians, as
	 * {@code KneeBend} takes it: a front knee carries it back (plus), a hock forward (minus).
	 */
	public final double[] bend = new double[4];
	/** Where it stands and the way it faces (blocks, degrees). A followed body's is the place it was given. */
	public double rootX, rootY, rootZ;
	public float yaw;

	public BeastPose() {
		rest();
	}

	public void rest() {
		x = y = z = 0.0;
		Quat.identity(turn, 0);
		Quat.identity(head, 0);
		for (int i = 0; i < 4; i++) {
			legX[i] = legY[i] = legZ[i] = bend[i] = 0.0;
			Quat.identity(legTurn, i * 4);
		}
	}

	public boolean isRest() {
		if (x != 0.0 || y != 0.0 || z != 0.0 || turn[3] != 1.0 || head[3] != 1.0) {
			return false;
		}
		for (int i = 0; i < 4; i++) {
			if (legX[i] != 0.0 || legY[i] != 0.0 || legZ[i] != 0.0 || bend[i] != 0.0 || legTurn[i * 4 + 3] != 1.0) {
				return false;
			}
		}
		return true;
	}
}
