package com.jaymoskitchen.ragdoll.balance;

import com.jaymoskitchen.ragdoll.physics.Body;
import com.jaymoskitchen.ragdoll.physics.BoxBuffer;
import com.jaymoskitchen.ragdoll.physics.ColliderProvider;
import com.jaymoskitchen.ragdoll.physics.Island;
import com.jaymoskitchen.ragdoll.physics.Joint;
import com.jaymoskitchen.ragdoll.physics.PhysicsWorld;

/**
 * Trunk, head and arms: real weights on the pack's own solver, each pulled toward the posture wanted by muscles that can
 * lose. They hang from a hip that stays at the middle of its world, and what the hips do is felt as a pull the other way
 * ({@link #jolt}), so the numbers stay small and alike wherever in the world the body is.
 */
final class UpperBody implements ColliderProvider {
	static final int RIGHT = 0, LEFT = 1;
	/** Share of a person's weight: trunk, head, one upper arm, one forearm with its hand. */
	private static final double TRUNK = 0.50, HEAD = 0.08, UPPER = 0.028, FORE = 0.022;
	private static final double R = Math.PI / 180.0;

	private final PhysicsWorld world = new PhysicsWorld();
	private final Island island;
	private final Body hip, trunk, head;
	private final Body[] upper = new Body[2], fore = new Body[2];
	private final Joint waist, neck;
	private final Joint[] shoulder = new Joint[2], elbow = new Joint[2];
	private final double u, mass;
	private final double[] load = new double[2];
	/** What the muscles pull toward, each as seen from the part it hangs from: trunk, head, right and left upper arm. */
	final double[] want = {0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1};
	/** The elbows wanted: 0 straight, minus is bent (the hand coming forward). */
	final double[] wantElbow = new double[2];
	/** How each part lies now, the same way round, and the elbows. */
	final double[] is = {0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1};
	final double[] isElbow = new double[2];
	/** Muscle speeds (hertz) this tick, and a share of their strength. */
	double trunkHertz = 2.4, armHertz = 2.2, tone = 1.0;
	/** An arm braced on a wall pulls this much faster. */
	final boolean[] firm = new boolean[2];
	private final double[] q = new double[12], v = new double[3];
	private Footholds walls;
	private double hipX, hipY, hipZ;

	UpperBody(Build build) {
		u = build.pixel();
		mass = build.mass();
		hip = new Body().box(4 * u, u, 2 * u, 1.0).fixed();
		trunk = new Body().box(4 * u, 6 * u, 2 * u, mass * TRUNK);
		head = new Body().box(4 * u, 4 * u, 4 * u, mass * HEAD);
		trunk.position(0, 6 * u, 0);
		head.position(0, 16 * u, 0);
		for (int i = 0; i < 2; i++) {
			double s = i == RIGHT ? -1 : 1;
			upper[i] = new Body().box(2 * u, 3 * u, 2 * u, mass * UPPER).position(s * 6 * u, 9 * u, 0);
			fore[i] = new Body().box(2 * u, 3 * u, 2 * u, mass * FORE).position(s * 6 * u, 3 * u, 0);
		}
		waist = Joint.ball(hip, trunk, 0, 0, 0, 0, 1, 0, 1, 0, 0).swing(-28 * R, 40 * R, -28 * R, 28 * R).twist(-35 * R, 35 * R).damping(1.0);
		neck = Joint.ball(trunk, head, 0, 12 * u, 0, 0, 1, 0, 1, 0, 0).swing(-32 * R, 32 * R, -24 * R, 24 * R).twist(-45 * R, 45 * R).damping(2.0);
		for (int i = 0; i < 2; i++) {
			double s = i == RIGHT ? -1 : 1;
			// (plus about x is the arm going back, and the right arm goes out the minus way about z)
			shoulder[i] = Joint.ball(trunk, upper[i], s * 5 * u, 10 * u, 0, 0, -1, 0, 1, 0, 0)
				.swing(-125 * R, 50 * R, i == RIGHT ? -105 * R : -2 * R, i == RIGHT ? 2 * R : 105 * R).twist(-45 * R, 45 * R).damping(1.0);
			elbow[i] = Joint.hinge(upper[i], fore[i], s * 6 * u, 6 * u, 0, 1, 0, 0).limits(-115 * R, 0.0).damping(1.5);
			load(i, 0.0);
		}
		island = new Island(new Body[] {hip, trunk, head, upper[0], upper[1], fore[0], fore[1]},
			new Joint[] {waist, neck, shoulder[0], shoulder[1], elbow[0], elbow[1]});
		// arms are kept off the trunk by where their muscles may pull them and by the joints' stops; contacts between the
		// parts would cost more than everything else here together
		island.selfCollide = false;
		world.bodyCollisions = false;
		world.add(island);
	}

	void load(int arm, double kilograms) {
		load[arm] = Math.max(0.0, kilograms);
		Body f = fore[arm];
		// the load sits in the hand: as a heavier forearm, longer than it is drawn, for its swing
		f.box(2 * u, (3 + Math.min(4.0, load[arm])) * u, 2 * u, mass * FORE + load[arm]);
		f.hy = 3 * u;
		if (fore[1] != null) {
			reckon();
		}
	}

	/** Everything straight and still, facing the way {@code yaw} turns it. */
	void reset(double[] yaw) {
		for (int i = 0; i < 16; i++) {
			is[i] = want[i] = i % 4 == 3 ? 1.0 : 0.0;
		}
		isElbow[0] = isElbow[1] = wantElbow[0] = wantElbow[1] = 0.0;
		put(hip, 0, 0, 0, yaw);
		put(trunk, 0, 6 * u, 0, yaw);
		put(head, 0, 16 * u, 0, yaw);
		for (int i = 0; i < 2; i++) {
			double s = i == RIGHT ? -1 : 1;
			put(upper[i], s * 6 * u, 9 * u, 0, yaw);
			put(fore[i], s * 6 * u, 3 * u, 0, yaw);
		}
		island.failed = false;
		island.wake();
	}

	/** Still, in the pose given (trunk, head, arms, each as seen from what it hangs from), facing the way {@code yaw} turns it. */
	void stand(double[] turns, double[] elbows, double[] yaw) {
		reset(yaw);
		System.arraycopy(turns, 0, is, 0, 16);
		System.arraycopy(turns, 0, want, 0, 16);
		Quat.mul(yaw, 0, turns, 0, t, 0);
		lay(trunk, t, 0, 0, 0, 0, 6 * u);
		at(t, 0, 12 * u);
		double nx = v[0], ny = v[1], nz = v[2];
		Quat.mul(t, 0, turns, 4, t, 4);
		lay(head, t, 4, nx, ny, nz, 4 * u);
		for (int i = 0; i < 2; i++) {
			double s = i == RIGHT ? -1 : 1;
			isElbow[i] = wantElbow[i] = elbows[i];
			at(t, s * 5 * u, 10 * u);
			nx = v[0];
			ny = v[1];
			nz = v[2];
			Quat.mul(t, 0, turns, 8 + i * 4, t, 4);
			v[0] = s * u;
			v[1] = -u;
			v[2] = 0.0;
			Quat.rotate(t, 4, v, 0);
			upper[i].position(nx + v[0], ny + v[1], nz + v[2]).rotation(t[4], t[5], t[6], t[7]);
			v[0] = s * u;
			v[1] = -4 * u;
			v[2] = 0.0;
			Quat.rotate(t, 4, v, 0);
			nx += v[0];
			ny += v[1];
			nz += v[2];
			Quat.turn(elbows[i], 0, 0, q, 0);
			Quat.mul(t, 4, q, 0, t, 8);
			lay(fore[i], t, 8, nx, ny, nz, -3 * u);
		}
	}

	private final double[] t = new double[12];

	private void at(double[] turn, double x, double y) {
		v[0] = x;
		v[1] = y;
		v[2] = 0.0;
		Quat.rotate(turn, 0, v, 0);
	}

	/** Turns a part, its middle {@code up} along itself from the point given. */
	private void lay(Body b, double[] turn, int o, double x, double y, double z, double up) {
		v[0] = 0.0;
		v[1] = up;
		v[2] = 0.0;
		Quat.rotate(turn, o, v, 0);
		b.position(x + v[0], y + v[1], z + v[2]).rotation(turn[o], turn[o + 1], turn[o + 2], turn[o + 3]);
	}

	private void put(Body b, double x, double y, double z, double[] yaw) {
		v[0] = x;
		v[1] = y;
		v[2] = z;
		Quat.rotate(yaw, 0, v, 0);
		b.position(v[0], v[1], v[2]).rotation(yaw[0], yaw[1], yaw[2], yaw[3]).velocity(0, 0, 0).spin(0, 0, 0);
	}

	/** The hips' speed has changed by this much (blocks a second): everything above is left behind by it. */
	void jolt(double dx, double dy, double dz) {
		for (int i = 1; i < island.bodies.length; i++) {
			Body b = island.bodies[i];
			b.vx -= dx;
			b.vy -= dy;
			b.vz -= dz;
		}
	}

	/** A blow that tips everything above the hips the way given: {@code x}, {@code z} the speed the shoulders take, blocks a second. */
	void tip(double x, double z) {
		double top = 12 * u;
		// turning about the hips: w = up x v / height
		double wx = z / top, wz = -x / top;
		for (int i = 1; i < island.bodies.length; i++) {
			Body b = island.bodies[i];
			b.vx += -wz * b.y;
			b.vz += wx * b.y;
			b.vy += wz * b.x - wx * b.z;
			b.wx += wx;
			b.wz += wz;
		}
	}

	/** The head snaps a little further than the trunk does. */
	void snap(double wx, double wz) {
		head.wx += wx;
		head.wz += wz;
	}

	/** Walls it may lean and bump against, or null for none near. */
	void walls(Footholds near) {
		walls = near;
		world.colliders = near == null ? null : this;
	}

	@Override
	public void collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, BoxBuffer out) {
		for (int i = 0; i < walls.count(); i++) {
			double x0 = walls.get(i, 0) - hipX, y0 = walls.get(i, 1) - hipY, z0 = walls.get(i, 2) - hipZ, x1 = walls.get(i, 3) - hipX,
				y1 = walls.get(i, 4) - hipY, z1 = walls.get(i, 5) - hipZ;
			if (y0 < 0.0 && y1 > 6 * u) {
				// the game stands a body so near a wall that its arms are in it even at rest: not pushed off by that much
				double least = 7.2 * u;
				x0 = x0 > 0.0 ? Math.max(x0, least) : x0;
				z0 = z0 > 0.0 ? Math.max(z0, least) : z0;
				x1 = x1 < 0.0 ? Math.min(x1, -least) : x1;
				z1 = z1 < 0.0 ? Math.min(z1, -least) : z1;
			}
			if (y1 > 0.1 && x0 <= maxX && x1 >= minX && y0 <= maxY && y1 >= minY && z0 <= maxZ && z1 >= minZ) {
				out.add(x0, y0, z0, x1, y1, z1, 0.5, 0.0);
			}
		}
	}

	/** One sixtieth of a second, the hips at a place in the world and turned by {@code yaw}. */
	void step(double x, double y, double z, double[] yaw) {
		hipX = x;
		hipY = y;
		hipZ = z;
		world.worldStamp++;
		hip.rotation(yaw[0], yaw[1], yaw[2], yaw[3]);
		pull(waist, want[0], want[1], want[2], want[3], WAIST, trunkHertz, 0.55);
		pull(neck, want[4], want[5], want[6], want[7], NECK, 3.0, 0.6);
		for (int i = 0; i < 2; i++) {
			int o = 8 + i * 4;
			pull(shoulder[i], want[o], want[o + 1], want[o + 2], want[o + 3], SHOULDER + i, firm[i] ? 5.0 : armHertz, firm[i] ? 1.0 : 0.45);
			Quat.turn(wantElbow[i], 0, 0, q, 0);
			pull(elbow[i], q[0], q[1], q[2], q[3], ELBOW + i, firm[i] ? 6.0 : armHertz * 1.3, firm[i] ? 1.0 : 0.5);
		}
		world.step();
		read(hip, trunk, 0);
		read(trunk, head, 4);
		for (int i = 0; i < 2; i++) {
			read(trunk, upper[i], 8 + i * 4);
			lay(upper[i], fore[i], q, 0);
			double a = 2.0 * StrictMath.atan2(q[0], q[3]);
			isElbow[i] = Math.max(-115 * R, Math.min(0.0, a > Math.PI ? a - 2 * Math.PI : a < -Math.PI ? a + 2 * Math.PI : a));
		}
	}

	private static final int WAIST = 0, NECK = 1, SHOULDER = 2, ELBOW = 4;
	/**
	 * For each joint: what its muscle's spring is reckoned against by the solver (the two parts' own resistance to
	 * turning), what it really has to turn (everything hanging from it, about the joint), and the most its weight pulls.
	 */
	private final double[] felt = new double[6], moved = new double[6], weight = new double[6];

	/**
	 * Sets a muscle so that what hangs from it swings at {@code hertz} with that share of critical damping. The solver's
	 * own spring is stiffened by the two parts' turning alone, which is far less than what a waist carries: left at 2.5
	 * hertz it could not even hold the trunk up.
	 */
	private void pull(Joint joint, double x, double y, double z, double w, int j, double hertz, double damping) {
		double omega = 2.0 * Math.PI * hertz, k = moved[j] * omega * omega + 0.9 * weight[j], c = 2.0 * damping * Math.sqrt(k * moved[j]);
		double own = Math.sqrt(k / felt[j]);
		joint.muscle(x, y, z, w, own / (2.0 * Math.PI), c / (2.0 * own * felt[j]), tone * (2.6 * weight[j] + 0.35 * k));
	}

	/** Works the above out, once the loads are known. */
	private void reckon() {
		double t = mass * TRUNK, h = mass * HEAD, a = mass * UPPER, g = 32.0;
		double trunkOwn = t * (36 + 4) * u * u / 3.0, headOwn = h * 32 * u * u / 3.0, armOwn = a * 13 * u * u / 3.0;
		felt[WAIST] = trunkOwn;
		felt[NECK] = 1.0 / (1.0 / trunkOwn + 1.0 / headOwn);
		moved[NECK] = headOwn + h * 16 * u * u;
		weight[NECK] = h * 4 * u * g;
		moved[WAIST] = trunkOwn + t * 36 * u * u + headOwn + h * 256 * u * u;
		weight[WAIST] = (t * 6 + h * 16) * u * g;
		for (int i = 0; i < 2; i++) {
			double f = mass * FORE + load[i], foreOwn = 1.0 / fore[i].invIx;
			felt[SHOULDER + i] = 1.0 / (1.0 / trunkOwn + 1.0 / armOwn);
			moved[SHOULDER + i] = armOwn + a * u * u + foreOwn + f * 49 * u * u;
			weight[SHOULDER + i] = (a + f * 7) * u * g;
			felt[ELBOW + i] = 1.0 / (1.0 / armOwn + 1.0 / foreOwn);
			moved[ELBOW + i] = foreOwn + f * 9 * u * u;
			weight[ELBOW + i] = f * 3 * u * g;
			moved[WAIST] += (a + f) * 100 * u * u;
			weight[WAIST] += (a + f) * 7 * u * g;
		}
	}

	boolean failed() {
		return island.failed;
	}

	private void read(Body a, Body b, int o) {
		lay(a, b, is, o);
	}

	/** b's turn as seen from a. */
	private void lay(Body a, Body b, double[] out, int o) {
		double ax = -a.qx, ay = -a.qy, az = -a.qz, aw = a.qw, bx = b.qx, by = b.qy, bz = b.qz, bw = b.qw;
		out[o] = aw * bx + ax * bw + ay * bz - az * by;
		out[o + 1] = aw * by - ax * bz + ay * bw + az * bx;
		out[o + 2] = aw * bz + ax * by - ay * bx + az * bw;
		out[o + 3] = aw * bw - ax * bx - ay * by - az * bz;
	}
}
