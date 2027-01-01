import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollWorld;
import com.jaymoskitchen.ragdoll.balance.BalanceBody;
import com.jaymoskitchen.ragdoll.balance.BalancePose;
import com.jaymoskitchen.ragdoll.balance.Build;
import com.jaymoskitchen.ragdoll.balance.Ground;
import com.jaymoskitchen.ragdoll.balance.RagdollGround;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Checks Jaymo's Kitchen's balance engine on its own, without the game: people shoved about on flat ground, stairs, a
 * ledge, a slab and a bridge and against walls, measured on the boxes a model would draw from the pose given (rebuilt here
 * from the angles alone). Run from the repository root (JDK 21+), with K=kitchen/src/main/java/com/jaymoskitchen/ragdoll:
 *   javac -d build/balance_sim $K/{RagdollRig,RagdollBody,RagdollWorld,KeelOver,WallSlump,RigidParts,MeasuredRig,ModelMeasure}.java $K/physics/*.java $K/balance/*.java tools/balance_sim/BalanceSimCheck.java
 *   java -Xmx512m -cp build/balance_sim BalanceSimCheck                    everything, tuning seeds then held-back ones
 *   java ... BalanceSimCheck tuning|held free|follow|other [seeds]         one share of it, to run side by side
 *   java ... BalanceSimCheck dump <place> <speed> <lift> <degrees> <free|own|seen|reel> <seed> [hurtRight hurtLeft]    a motion as JSON, for films
 * Random shoves are for finding faults. They are never the project's score.
 *
 * Shove sizes are the game's own (blocks a tick, flat and up):
 *   pw/combat/Stagger.java    STEP 0.28, STEP_LIFT 0.06; reels LEAST_TICKS 10, MOST_TICKS 20, HEAVY_TICKS 24
 *   pw/combat/Shove.java      POMMEL_SHOVE 0.45, PUSH_SHOVE 0.5, SHOULDER_SHOVE 0.55, LIFT 0.1 (the quick tap)
 *   pw/combat/Bash.java       KICK_SHOVE 0.7, KICK_LIFT 0.15; SHOVE_LEAST 0.55, SHOVE_FULL 0.85, LIFT 0.18
 *   fight/Stagger.java        fling 0.55, 0.22: the blow that throws a body down
 */
public final class BalanceSimCheck {
	static final int SIDES = 16;
	static final String[] PARTS = {"body", "head", "right arm", "left arm", "right leg", "left leg"};
	static final double[][] REST = {{0, 0, 0}, {0, 0, 0}, {-5, 2, 0}, {5, 2, 0}, {-1.9, 12, 0}, {1.9, 12, 0}};
	/** Each drawn box: its part, whether it is the lower half, and its corners in the part's pixels. */
	static final double[][] BOXES = {
		{0, 0, -4, 0, -2, 4, 12, 2}, {1, 0, -4, -8, -4, 4, 0, 4},
		{2, 0, -3, -2, -2, 1, 4, 2}, {2, 1, -3, 4, -2, 1, 10, 2}, {3, 0, -1, -2, -2, 3, 4, 2}, {3, 1, -1, 4, -2, 3, 10, 2},
		{4, 0, -2, 0, -2, 2, 6, 2}, {4, 1, -2, 6, -2, 2, 12, 2}, {5, 0, -2, 0, -2, 2, 6, 2}, {5, 1, -2, 6, -2, 2, 12, 2}};
	static final String[] NAMES = {"trunk", "head", "r.upper arm", "r.forearm", "l.upper arm", "l.forearm", "r.thigh", "r.shin", "l.thigh", "l.shin"};

	static final class Blocks implements Ground, RagdollWorld {
		final List<double[]> boxes = new ArrayList<>();

		Blocks add(double a, double b, double c, double d, double e, double f) {
			boxes.add(new double[] {a, b, c, d, e, f});
			return this;
		}

		@Override
		public void solids(double x0, double y0, double z0, double x1, double y1, double z1, Solids out) {
			for (int i = 0; i < boxes.size(); i++) {
				double[] b = boxes.get(i);
				if (b[3] > x0 && b[0] < x1 && b[4] > y0 && b[1] < y1 && b[5] > z0 && b[2] < z1) {
					out.add(b[0], b[1], b[2], b[3], b[4], b[5]);
				}
			}
		}

		@Override
		public void solids(double x0, double y0, double z0, double x1, double y1, double z1, Boxes out) {
			for (double[] b : boxes) {
				if (b[3] > x0 && b[0] < x1 && b[4] > y0 && b[1] < y1 && b[5] > z0 && b[2] < z1) {
					out.add(b[0], b[1], b[2], b[3], b[4], b[5]);
				}
			}
		}

		/** How far a point is over the ground under it, blocks. */
		double over(double[] c) {
			double best = 99;
			for (double[] b : boxes) {
				if (c[0] > b[0] && c[0] < b[3] && c[2] > b[2] && c[2] < b[5] && b[4] < c[1] + 0.06) {
					best = Math.min(best, Math.abs(c[1] - b[4]));
				}
			}
			return best;
		}

		double inside(double x, double y, double z) {
			double worst = 0;
			for (double[] b : boxes) {
				if (x > b[0] && x < b[3] && y > b[1] && y < b[4] && z > b[2] && z < b[5]) {
					double d = Math.min(b[4] - y, Math.min(Math.min(x - b[0], b[3] - x), Math.min(z - b[2], b[5] - z)));
					// (a point between two blocks of one floor is under it, not beside one of them)
					worst = Math.max(worst, covered(b, x, y, z) ? b[4] - y : d);
				}
			}
			return worst;
		}

		private boolean covered(double[] own, double x, double y, double z) {
			for (double[] b : boxes) {
				if (b != own && Math.abs(b[4] - own[4]) < 1e-6 && x > b[0] - 0.3 && x < b[3] + 0.3 && z > b[2] - 0.3 && z < b[5] + 0.3) {
					return true;
				}
			}
			return false;
		}
	}

	static Blocks world(String place) {
		Blocks w = new Blocks();
		switch (place) {
			case "flat" -> w.add(-20, -1, -20, 20, 0, 20);
			case "stair" -> {
				// up toward +x, down toward -x, half a block at a time, flat at z beyond
				w.add(-1, -4, -20, 1, 0, 20);
				for (int i = 0; i < 12; i++) {
					w.add(1 + i * 0.5, -4, -20, 1.5 + i * 0.5, 0.5 + i * 0.5, 20);
					w.add(-1.5 - i * 0.5, -12, -20, -1 - i * 0.5, -0.5 - i * 0.5, 20);
				}
				w.add(7, -4, -20, 30, 6, 20).add(-30, -12, -20, -7, -6, 20);
			}
			case "ledge" -> w.add(-20, -2, -20, 0.8, 0, 20).add(0.8, -2, -20, 20, -1, 20);
			case "wall" -> w.add(-20, -1, -20, 20, 0, 20).add(0.9, 0, -20, 2, 3, 20);
			case "slab" -> w.add(-20, -1, -20, 20, 0, 20).add(0.5, 0, -20, 20, 0.5, 20);
			case "drop" -> w.add(-5, -8, -20, 20, 0, 20).add(-20, -8, -20, -5, -4, 20);
			case "cliff" -> w.add(-0.9, -12, -20, 20, 0, 20).add(-20, -12, -20, -0.9, -8, 20);
			case "bridge" -> w.add(-0.5, -1, -20, 0.5, 0, 20).add(-20, -8, -20, 20, -7, 20);
			default -> throw new IllegalArgumentException(place);
		}
		return w;
	}

	// ---- What a model would draw ----

	/** The world corners of every box of a pose: [box][corner][xyz], and each box's three axes. */
	static final class Drawn {
		final double[][][] at = new double[10][8][3];
		final double[][] mid = new double[10][3];
		final double[][][] axis = new double[10][3][3];
		final double[][] half = new double[10][3];
		final double[][] sole = new double[2][3];
		final double[][] turn = new double[6][9];
		double px;

		void of(BalancePose p, double pixel) {
			px = pixel;
			double r = Math.toRadians(p.yaw), sn = Math.sin(r), cs = Math.cos(r);
			for (int i = 0; i < 6; i++) {
				double cx = Math.cos(p.xRot[i]), sx = Math.sin(p.xRot[i]), cy = Math.cos(p.yRot[i]), sy = Math.sin(p.yRot[i]), cz = Math.cos(p.zRot[i]),
					sz = Math.sin(p.zRot[i]);
				turn[i] = new double[] {cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx, sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx, -sy, cy * sx, cy * cx};
			}
			for (int b = 0; b < 10; b++) {
				double[] box = BOXES[b];
				int part = (int) box[0];
				for (int c = 0; c < 9; c++) {
					double lx, ly, lz;
					if (c < 8) {
						lx = (c & 1) == 0 ? box[2] : box[5];
						ly = (c & 2) == 0 ? box[3] : box[6];
						lz = (c & 4) == 0 ? box[4] : box[7];
					} else {
						lx = (box[2] + box[5]) / 2;
						ly = (box[3] + box[6]) / 2;
						lz = (box[4] + box[7]) / 2;
					}
					put(p, part, box[1] > 0, lx, ly, lz, sn, cs, c < 8 ? at[b][c] : mid[b]);
				}
				for (int a = 0; a < 3; a++) {
					int step = 1 << a;
					double l = 0;
					for (int k = 0; k < 3; k++) {
						axis[b][a][k] = at[b][step][k] - at[b][0][k];
						l += axis[b][a][k] * axis[b][a][k];
					}
					l = Math.sqrt(l);
					half[b][a] = l / 2;
					for (int k = 0; k < 3; k++) {
						axis[b][a][k] /= l;
					}
				}
			}
			put(p, 4, true, 0, 12, 0, sn, cs, sole[0]);
			put(p, 5, true, 0, 12, 0, sn, cs, sole[1]);
		}

		private void put(BalancePose p, int part, boolean lower, double x, double y, double z, double sn, double cs, double[] out) {
			if (lower) {
				double joint = part >= 4 ? 6 : 4, a = p.bend[part - 2], dy = y - joint;
				y = joint + dy * Math.cos(a) - z * Math.sin(a);
				z = dy * Math.sin(a) + z * Math.cos(a);
			}
			double[] t = turn[part];
			double mx = REST[part][0] + p.x[part] + t[0] * x + t[1] * y + t[2] * z, my = REST[part][1] + p.y[part] + t[3] * x + t[4] * y + t[5] * z,
				mz = REST[part][2] + p.z[part] + t[6] * x + t[7] * y + t[8] * z;
			double bx = mx * px, by = (24 - my) * px, bz = -mz * px;
			out[0] = p.rootX + bx * cs - bz * sn;
			out[1] = p.rootY + by;
			out[2] = p.rootZ + bx * sn + bz * cs;
		}

		/** How far two boxes are through each other, pixels (the least way out), 0 if apart. */
		double overlap(int a, int b) {
			double least = Double.MAX_VALUE;
			double dx = mid[b][0] - mid[a][0], dy = mid[b][1] - mid[a][1], dz = mid[b][2] - mid[a][2];
			for (int i = 0; i < 15; i++) {
				double nx, ny, nz;
				if (i < 6) {
					double[] n = i < 3 ? axis[a][i] : axis[b][i - 3];
					nx = n[0];
					ny = n[1];
					nz = n[2];
				} else {
					double[] u = axis[a][(i - 6) / 3], v = axis[b][(i - 6) % 3];
					nx = u[1] * v[2] - u[2] * v[1];
					ny = u[2] * v[0] - u[0] * v[2];
					nz = u[0] * v[1] - u[1] * v[0];
					double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
					if (l < 1e-4) {
						continue;
					}
					nx /= l;
					ny /= l;
					nz /= l;
				}
				double ra = 0, rb = 0;
				for (int k = 0; k < 3; k++) {
					ra += half[a][k] * Math.abs(axis[a][k][0] * nx + axis[a][k][1] * ny + axis[a][k][2] * nz);
					rb += half[b][k] * Math.abs(axis[b][k][0] * nx + axis[b][k][1] * ny + axis[b][k][2] * nz);
				}
				double gap = ra + rb - Math.abs(dx * nx + dy * ny + dz * nz);
				if (gap <= 0) {
					return 0;
				}
				least = Math.min(least, gap);
			}
			return least / px;
		}
	}

	/** The worst and the counts of a group of runs. */
	static final class Tally {
		int runs, stood, fell, unsettled, snaps, clipFrames, sunkFrames, slideFeet, frames, steps, legTicks, legFast, legWild;
		int kneeTicks40, kneeTicks30, clipTwice, clipDeep, overFolded, wallFrames;
		/** The furthest the drawn hips went up or down in a tick past what the body's own place did, pixels. */
		double kneeTurn, hipJump;
		/** Ticks a shin's corner stayed on the ground, those in which it moved over it by more than half a pixel, and the furthest. */
		int onGround, dragged;
		/** Ticks in which the trunk, on the ground, turned back from going up to going down or the other way, by over 0.3 px each. */
		int bobs;
		String bobAt = "";
		/** Ticks the game had the body standing and its lower foot was drawn over 2 pixels off the ground, and the furthest. */
		int hangs, stands;
		double hang;
		String hangAt = "";
		/** Times a foot stood and then went over the ground by more than a pixel without being seen to lift, as the measurer of the drawn game counts it. */
		/** Times a knee went one way by over 15 degrees in a tick and back by as much in the next. */
		int flicks;
		String flickAt = "";
		final Map<String, Integer> flickWhen = new TreeMap<>();
		int glides, stances, scrapes;
		/**
		 * Turns of a part, seen in the world, far bigger than the ticks beside them, or there and back in two, as the measurer of
		 * the drawn game counts them; and the ticks a walk on a hurt leg has neither foot down (by over a pixel), and the furthest.
		 */
		int jolts, hovers, limped;
		/** Quarter seconds and longer that a body the game has on the ground has no foot within a pixel of it, and the longest (ticks). */
		int floats, floatMost;
		String floatAt = "";
		double jolt, hover;
		String joltAt = "", hoverAt = "";
		final Map<String, Integer> joltWhen = new TreeMap<>();
		/** Ticks a foot within a pixel of the ground went over it by more than a pixel, and the furthest. */
		double scrape;
		String scrapeAt = "";
		double glide;
		String glideAt = "";
		final Map<String, Integer> glideWhen = new TreeMap<>();
		double drag, dragSum;
		String dragAt = "";
		final Map<String, Double> dragWhen = new TreeMap<>();
		String hipAt = "";
		double slide, jump, legTurn, sunk, kneeMin = 9, kneeMax, clip, hip, lean, wall;
		String legAt = "", jumpAt = "", sunkAt = "", clipAt = "", slideAt = "", kneeAt = "", wallAt = "";
		long ticksToRest;
		final Map<String, Double> pairs = new TreeMap<>();
		final Map<String, Integer> snapAt = new TreeMap<>();
		/** Corners of each part found in a block, where there is more than a floor. */
		final Map<String, Integer> inside = new TreeMap<>();
		final List<String> falls = new ArrayList<>();
	}

	/** One body being watched: everything measured from what would be drawn. */
	static final class Watch {
		final Tally t;
		final Drawn now = new Drawn(), stood = new Drawn();
		final BalancePose still = new BalancePose();
		final double pixel;
		final Blocks world;
		final String label;
		final boolean free;
		double[][] last;
		double[][][] back = new double[2][][];
		final double[] turned = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, turnedBefore = new double[10];
		final double[][] planted = new double[2][];
		int sunkFor, clipFor;
		double[] bendLast;
		/** Each part's turn in the world at the last three ticks (trunk, head, arms, thighs, then forearms and shins), and the steps between. */
		final double[][][] seen = new double[3][][];
		double[] stepA, stepB;
		int floatFor;
		double hipLast, rootLast, stepLast;
		final double[] kneeStep = new double[2];
		final double[][][] tips = new double[2][][];
		/** How each foot went over the ground, and the body's own place, tick by tick since it came down (blocks). */
		@SuppressWarnings("unchecked")
		final List<double[]>[] stance = new List[]{new ArrayList<double[]>(), new ArrayList<double[]>()};
		double[] rootWas;

		double half = 0.3;

		Watch(Tally t, Blocks world, double pixel, String label) {
			this.t = t;
			this.world = world;
			this.pixel = pixel;
			this.label = label;
			free = label.contains("/free");
		}

		/** A frame, at a whole tick or between two. */
		void frame(BalancePose p, int tick, boolean whole, BalanceBody body, boolean[] foot) {
			now.of(p, pixel);
			String when = label + " t" + tick;
			t.frames++;
			for (int i = 0; i < 2; i++) {
				if (foot[i]) {
					if (planted[i] == null) {
						planted[i] = now.sole[i].clone();
					}
					double d = Math.hypot(now.sole[i][0] - planted[i][0], now.sole[i][2] - planted[i][2]) / pixel;
					if (d > t.slide) {
						t.slide = d;
						t.slideAt = when;
					}
				} else {
					planted[i] = null;
				}
				double k = Math.toDegrees(p.bend[2 + i]);
				t.kneeMin = Math.min(t.kneeMin, k);
				if (k > t.kneeMax) {
					t.kneeMax = k;
					t.kneeAt = when;
				}
			}
			t.overFolded += Math.max(p.bend[2], p.bend[3]) > Math.toRadians(130) ? 1 : 0;
			double deep = 0, wall = 0;
			for (int b = 0; b < 10; b++) {
				for (double[] c : now.at[b]) {
					double d = world.inside(c[0], c[1], c[2]) / pixel;
					if (d > 0.5 && world.boxes.size() > 1) {
						t.inside.merge(NAMES[b], 1, Integer::sum);
					}
					if (b >= 6) {
						deep = Math.max(deep, d);
					} else {
						wall = Math.max(wall, d);
					}
				}
			}
			if (wall > 0) {
				// (less what the game's own standing pose would be in it, standing there: its arms are wider than its box)
				still.rest();
				still.rootX = p.rootX;
				still.rootY = p.rootY;
				still.rootZ = p.rootZ;
				still.yaw = p.yaw;
				stood.of(still, pixel);
				double own = 0;
				for (int b = 0; b < 6; b++) {
					for (double[] c : stood.at[b]) {
						own = Math.max(own, world.inside(c[0], c[1], c[2]) / pixel);
					}
				}
				wall = Math.max(0, wall - own);
			}
			if (deep > t.sunk) {
				t.sunk = deep;
				t.sunkAt = when;
			}
			if (wall > t.wall) {
				t.wall = wall;
				t.wallAt = when;
			}
			t.sunkFrames += deep > 0.5 ? 1 : 0;
			t.wallFrames += wall > 0.5 ? 1 : 0;
			boolean clips = false;
			double through = 0;
			for (int a = 0; a < 10; a++) {
				for (int b = a + 1; b < 10; b++) {
					if (joined(a, b)) {
						continue;
					}
					double o = now.overlap(a, b);
					// (the legs of the model touch and overlap by 0.2 at rest)
					if (o > (a >= 6 ? 0.7 : 0.5)) {
						clips = true;
						through = Math.max(through, o);
						t.pairs.merge(NAMES[a] + "/" + NAMES[b], o, Math::max);
						if (o > t.clip) {
							t.clip = o;
							t.clipAt = when + " " + NAMES[a] + "/" + NAMES[b];
						}
					}
				}
			}
			t.clipFrames += clips ? 1 : 0;
			t.clipDeep += through > 2 ? 1 : 0;
			if (whole) {
				// (as the checker of the drawn game counts them: two frames running at 20 a second)
				clipFor = clips ? clipFor + 1 : 0;
				t.clipTwice += clipFor == 2 ? 1 : 0;
			}
			t.hip = Math.max(t.hip, Math.max(now.overlap(0, 6), now.overlap(0, 8)));
			if (!whole) {
				return;
			}
			t.lean = Math.max(t.lean, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, now.turn[0][4])))));
			double[][] cur = new double[6][];
			for (int i = 0; i < 6; i++) {
				cur[i] = now.turn[i].clone();
			}
			double[] bends = {p.bend[0], p.bend[1], p.bend[2], p.bend[3]};
			jolts(cur, bends, when, body, tick);
			if (!free && body.state() == BalanceBody.State.STEADY && !body.resting() && body.share(1.0F) >= 1.0F && label.contains("walk")) {
				double low = 99;
				for (int b = 7; b < 10; b += 2) {
					for (double[] q : now.at[b]) {
						low = Math.min(low, (q[1] - p.rootY) * 16);
					}
				}
				t.limped++;
				t.hovers += low > 1 ? 1 : 0;
				if (low > t.hover) {
					t.hover = low;
					t.hoverAt = when;
				}
			}
			if (last != null) {
				double[] d = new double[10];
				for (int i = 0; i < 2; i++) {
					double by = Math.toDegrees(bends[2 + i] - bendLast[2 + i]);
					if (Math.min(Math.abs(by), Math.abs(kneeStep[i])) > 15 && by * kneeStep[i] < 0) {
						t.flicks++;
						t.flickAt = when;
						if (WHY) {
							t.flickWhen.merge(String.format("%s t%02d", body.state(), Math.min(60, tick / 4 * 4)), 1, Integer::sum);
						}
					}
					kneeStep[i] = by;
				}
				for (int i = 0; i < 10; i++) {
					d[i] = i < 6 ? angle(last[i], cur[i]) : Math.toDegrees(Math.abs(bends[i - 6] - bendLast[i - 6]));
					if (i == 4 || i == 5) {
						t.legTicks++;
						t.legFast += d[i] > 40 ? 1 : 0;
						t.legWild += d[i] > 45 ? 1 : 0;
						if (d[i] > t.legTurn) {
							t.legTurn = d[i];
							t.legAt = when;
						}
					}
					if (i >= 8) {
						t.kneeTicks40 += d[i] > 40 ? 1 : 0;
						t.kneeTicks30 += d[i] > 30 ? 1 : 0;
						t.kneeTurn = Math.max(t.kneeTurn, d[i]);
					}
					if (d[i] > t.jump) {
						t.jump = d[i];
						t.jumpAt = when + " " + (i < 6 ? PARTS[i] : "bend " + (i - 6));
					}
					// a snap: one tick far quicker than the ticks either side of it
					if (turned[i] > 40 && turnedBefore[i] < 10 && d[i] < 10) {
						t.snaps++;
						t.snapAt.merge((i < 6 ? PARTS[i] : "bend " + (i - 6)) + " t" + (tick - 1), 1, Integer::sum);
					}
					turnedBefore[i] = turned[i];
					turned[i] = d[i];
				}
			}
			if (!free && body.share(1.0F) >= 1.0F) {
				boolean stands = false;
				for (double[] b : world.boxes) {
					stands |= Math.abs(b[4] - p.rootY) < 0.02 && b[3] > p.rootX - half && b[0] < p.rootX + half && b[5] > p.rootZ - half && b[2] < p.rootZ + half;
				}
				double low = 99;
				for (int b = 7; b < 10; b += 2) {
					for (double[] q : now.at[b]) {
						low = Math.min(low, (q[1] - p.rootY) / pixel);
					}
				}
				floatFor = stands && low * pixel * 16 > 1 ? floatFor + 1 : 0;
				t.floats += floatFor == 5 ? 1 : 0;
				if (floatFor > t.floatMost) {
					t.floatMost = floatFor;
					t.floatAt = when;
				}
				if (stands) {
					t.stands++;
					t.hangs += low > 2 ? 1 : 0;
					if (low > t.hang) {
						t.hang = low;
						t.hangAt = when;
					}
				}
			}
			double[] root = {p.rootX, p.rootZ};
			for (int i = 0; i < 2; i++) {
				double[] went = null;
				double[][] at = now.at[7 + i * 2], was = tips[i];
				for (int k = 0; was != null && rootWas != null && k < at.length; k++) {
					if (world.over(at[k]) < 0.51 / 16 && world.over(was[k]) < 0.51 / 16) {
						double dx = at[k][0] - was[k][0], dz = at[k][2] - was[k][2];
						if (went == null || Math.hypot(dx, dz) < Math.hypot(went[0], went[1])) {
							went = new double[]{dx, dz, root[0] - rootWas[0], root[1] - rootWas[1], tick, body.state().ordinal(), foot[i] ? 1 : 0};
						}
					}
				}
				double speed = went == null ? 0 : Math.hypot(went[2], went[3]);
				if (went == null || free || body.share(1.0F) < 1.0F || speed > 0.3 / 16 && (went[0] * went[2] + went[1] * went[3]) / speed > 1.25 * speed + 0.5 / 16) {
					glides(i, when);
				} else {
					stance[i].add(went);
				}
			}
			rootWas = root;
			for (int i = 0; i < 2; i++) {
				double[][] at = now.at[7 + i * 2], was = tips[i];
				double near = -1;
				for (int k = 0; was != null && k < at.length; k++) {
					if (world.over(at[k]) < 1.0 / 16 && world.over(was[k]) < 1.0 / 16) {
						double d = Math.hypot(at[k][0] - was[k][0], at[k][2] - was[k][2]) * 16;
						near = near < 0 ? d : Math.min(near, d);
					}
				}
				if (near > 1 && !free && body.share(1.0F) >= 1.0F) {
					t.scrapes++;
					if (TRACE != Long.MIN_VALUE && label.endsWith("s" + TRACE)) {
						System.out.printf(Locale.ROOT, "   foot %d scrapes %.1f px%n", i, near);
					}
					if (near > t.scrape) {
						t.scrape = near;
						t.scrapeAt = when;
					}
				}
				double least = -1;
				for (int k = 0; was != null && k < at.length; k++) {
					// (told from the drawn corner itself, whatever the engine says of its feet)
					if (world.over(at[k]) < 0.3 * pixel && world.over(was[k]) < 0.3 * pixel) {
						double d = Math.hypot(at[k][0] - was[k][0], at[k][2] - was[k][2]) / pixel;
						least = least < 0 ? d : Math.min(least, d);
					}
				}
				if (least >= 0 && !free && body.share(1.0F) >= 1.0F) {
					if (TRACE != Long.MIN_VALUE && label.endsWith("s" + TRACE) && least > 0.3) {
						System.out.printf(Locale.ROOT, "   foot %d drags %.2f px%n", i, least);
					}
					t.onGround++;
					t.dragged += least > 0.5 ? 1 : 0;
					if (WHY && least > 0.5) {
						t.dragWhen.merge(String.format("t%02d %s %s", Math.min(tick, 30), body.state(), foot[i] ? "planted" : "swinging"), least, Double::sum);
					}
					t.dragSum += least;
					if (least > t.drag) {
						t.drag = least;
						t.dragAt = when;
					}
				}
				tips[i] = new double[at.length][];
				for (int k = 0; k < at.length; k++) {
					tips[i][k] = at[k].clone();
				}
			}
			double hipIs = now.mid[0][1], rootIs = body.state() == BalanceBody.State.FALLING ? hipIs : free ? 0 : p.rootY;
			if (last != null) {
				double up = Math.abs(hipIs - hipLast - (rootIs - rootLast)) / pixel;
				double step = (hipIs - hipLast - (rootIs - rootLast)) / pixel;
				if (step * stepLast < 0 && Math.min(Math.abs(step), Math.abs(stepLast)) > 0.3) {
					t.bobs++;
					t.bobAt = when;
				}
				stepLast = step;
				if (up > t.hipJump) {
					t.hipJump = up;
					t.hipAt = when;
				}
			}
			hipLast = hipIs;
			rootLast = rootIs;
			last = cur;
			bendLast = bends;
		}

		/** Counts the turns that are jumps: see {@link Tally#jolts}. */
		void jolts(double[][] cur, double[] bends, String when, BalanceBody body, int tick) {
			double[][] is = new double[10][];
			for (int i = 0; i < 10; i++) {
				if (i < 6) {
					is[i] = cur[i];
				} else {
					double[] m = cur[i - 4];
					double c = Math.cos(bends[i - 6]), s = Math.sin(bends[i - 6]);
					is[i] = new double[]{m[0], m[1] * c + m[2] * s, m[2] * c - m[1] * s, m[3], m[4] * c + m[5] * s, m[5] * c - m[4] * s, m[6], m[7] * c + m[8] * s, m[8] * c - m[7] * s};
				}
			}
			double[] step = null;
			if (seen[2] != null) {
				step = new double[10];
				for (int i = 0; i < 10; i++) {
					step[i] = angle(seen[2][i], is[i]);
				}
			}
			for (int i = 0; stepB != null && step != null && i < 10; i++) {
				double b = stepB[i], near = Math.max(stepA == null ? 0 : stepA[i], step[i]), least = Math.min(b, step[i]);
				boolean pop = least > 15 && angle(seen[1][i], is[i]) < 0.35 * least;
				if (b > 15 + 2.5 * near || pop) {
					t.jolts++;
					if (WHY) {
						t.joltWhen.merge(String.format("%s%s t%02d", i < 6 ? PARTS[i] : new String[]{"r.forearm", "l.forearm", "r.shin", "l.shin"}[i - 6], pop ? " back" : "", Math.min(60, tick / 4 * 4)), 1, Integer::sum);
					}
					if (b > t.jolt) {
						t.jolt = b;
						t.joltAt = when + " " + (i < 6 ? PARTS[i] : "lower " + (i - 6));
					}
				}
			}
			stepA = stepB;
			stepB = step;
			seen[0] = seen[1];
			seen[1] = seen[2];
			seen[2] = is;
		}

		/** The foot is up, or the film over: how far it went while it seemed to stand, but for the quarter second after it came down and before it left. */
		void glides(int i, String when) {
			List<double[]> went = stance[i];
			int n = went.size();
			if (n == 0) {
				return;
			}
			double[][] path = new double[n + 1][2];
			for (int k = 0; k < n; k++) {
				double[] w = went.get(k);
				boolean own = (k < 5 || k >= n - 5) && Math.hypot(w[0], w[1]) > 2 * Math.hypot(w[2], w[3]);
				path[k + 1][0] = path[k][0] + (own ? 0 : w[0]);
				path[k + 1][1] = path[k][1] + (own ? 0 : w[1]);
			}
			double worst = 0;
			for (int a = 0; a <= n; a++) {
				for (int b = a + 1; b <= Math.min(n, a + 20); b++) {
					worst = Math.max(worst, Math.hypot(path[b][0] - path[a][0], path[b][1] - path[a][1]) * 16);
				}
			}
			t.stances++;
			t.glides += worst > 1 ? 1 : 0;
			if (WHY && worst > 1) {
				double[] big = went.get(0);
				for (double[] w : went) {
					big = Math.hypot(w[0], w[1]) > Math.hypot(big[0], big[1]) ? w : big;
				}
				t.glideWhen.merge(String.format("t%02d %s %s", Math.min(40, (int) big[4] / 4 * 4), BalanceBody.State.values()[(int) big[5]], big[6] > 0 ? "planted" : "swinging"), 1, Integer::sum);
			}
			if (worst > t.glide) {
				t.glide = worst;
				t.glideAt = when;
			}
			went.clear();
		}

		static boolean joined(int a, int b) {
			return a == 0 && (b == 6 || b == 8 || b == 1) || a == 2 && b == 3 || a == 4 && b == 5 || a == 6 && b == 7 || a == 8 && b == 9;
		}

		static double angle(double[] a, double[] b) {
			double tr = 0;
			for (int i = 0; i < 9; i++) {
				tr += a[i] * b[i];
			}
			return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (tr - 1) / 2))));
		}
	}

	// ---- The game's own movement of a shoved body, and what a client sees of it ----

	/** Ways the game really moved a pushed body on film, as a client saw it: how far along and up, tick by tick. */
	static final double[][] FILMED = {
		{0, 0, 0, 0, 1.23, .541, 1.23, .541, 1.23, .541, 1.454, .613, 1.678, .686, 1.902, .759, 2.459, .889, 3.017, 1.019, 3.575, 1.148, 3.995, 1.04, 4.416, .932, 4.836, .824,
			5.153, .549, 5.469, .275, 5.786, 0, 5.947, 0, 6.108, 0, 6.269, 0, 6.295, 0, 6.321, 0, 6.347, 0, 6.351, 0, 6.354, 0, 6.358, 0},
		{0, 0, 0, 0, 1.23, .541, 1.23, .541, 1.23, .541, 1.454, .613, 1.678, .686, 1.902, .759, 2.459, .889, 3.017, 1.019, 3.575, 1.148, 3.995, 1.04, 4.416, .932, 4.836, .824,
			5.153, .492, 5.469, .159, 5.786, -.173, 6.025, -.717, 6.264, -1.26, 6.502, -1.803, 6.682, -2.536, 6.862, -3.268, 7.042, -4, 7.133, -4, 7.224, -4, 7.316, -4, 7.331, -4,
			7.345, -4, 7.36, -4, 7.362, -4},
		// Powers' shield bash: told of three ticks before it's seen to move, then dragged along the ground at up to 0.8 blocks a tick
		{0, 0, 0, 0, 0, 0, 0, 0, .812, .002, 1.623, .004, 1.623, .004, 2.042, .003, 2.46, .001, 2.879, 0, 2.966, 0, 3.053, 0, 3.14, 0, 3.154, 0, 3.168, 0, 3.182, 0, 3.184, 0, 3.185, 0, 3.186, 0}};

	static final class Mover {
		final Blocks world;
		final double half, tall;
		double x, y, z, vx, vy, vz;
		boolean ground = true;
		/** What a client is shown: the last sent place, run up to over three ticks. */
		double sentX, sentY, sentZ, seenX, seenY, seenZ;
		int left, since;

		Mover(Blocks world, Build b, double x, double y, double z) {
			this.world = world;
			half = b.width() / 2;
			tall = b.height();
			this.x = sentX = seenX = x;
			this.y = sentY = seenY = y;
			this.z = sentZ = seenZ = z;
		}

		void push(double px, double py, double pz) {
			vx += px;
			vy += py;
			vz += pz;
			since = 99;
		}

		boolean hits(double x, double y, double z) {
			for (double[] b : world.boxes) {
				if (b[3] > x - half + 1e-7 && b[0] < x + half - 1e-7 && b[4] > y + 1e-7 && b[1] < y + tall && b[5] > z - half + 1e-7 && b[2] < z + half - 1e-7) {
					return true;
				}
			}
			return false;
		}

		void tick(double walkX, double walkZ) {
			double grip = ground ? 0.546 : 0.91;
			vx += walkX * (ground ? 1 : 0.1);
			vz += walkZ * (ground ? 1 : 0.1);
			slide(vx, 0);
			slide(0, vz);
			double ny = y + vy;
			ground = false;
			if (hits(x, ny, z)) {
				double lo = vy < 0 ? ny : y, hi = vy < 0 ? y : ny;
				for (int i = 0; i < 30; i++) {
					double m = (lo + hi) / 2;
					if (hits(x, m, z) == vy < 0) {
						lo = m;
					} else {
						hi = m;
					}
				}
				ny = vy < 0 ? Math.round(hi * 1e6) / 1e6 : lo;
				ground = vy < 0;
				vy = 0;
			}
			y = ny;
			vx *= grip;
			vz *= grip;
			vy = (vy - 0.08) * 0.98;
			if (++since >= 3) {
				since = 0;
				sentX = x;
				sentY = y;
				sentZ = z;
				left = 3;
			}
			if (left > 0) {
				seenX += (sentX - seenX) / left;
				seenY += (sentY - seenY) / left;
				seenZ += (sentZ - seenZ) / left;
				left--;
			}
		}

		private void slide(double dx, double dz) {
			if (dx == 0 && dz == 0) {
				return;
			}
			if (!hits(x + dx, y, z + dz)) {
				x += dx;
				z += dz;
				return;
			}
			if (ground) {
				for (double up = 0.05; up <= 0.6; up += 0.05) {
					if (!hits(x + dx, y + up, z + dz)) {
						x += dx;
						z += dz;
						y += Math.round(up * 20) / 20.0;
						return;
					}
				}
			}
			if (dx != 0) {
				vx = 0;
			} else {
				vz = 0;
			}
		}
	}

	// ---- Runs ----

	static final class Case {
		String place = "flat", mode = "free";
		double speed = 0.28, up = 0.06, way, x, z, hurtR, hurtL, loadR, loadL, brace, walk, hold;
		/** One more than the filmed path it's taken along instead of the game's own sums, and how much wider. */
		int film;
		/** How far its legs were swung by the game's own walk as it was shoved, radians. */
		double met;
		double wide = 1;
		float yaw;
		int reel;
		double reelHard;
		Build build = Build.PLAYER;
		long seed;
		/** A client nobody told of the shove: it has only the movement it sees to go by. */
		boolean mayFall = true, untold;
	}

	static long ticks, nanos;
	/** {@code -Dtrace=<the seed a fault was reported with, after its s>} prints that run tick by tick. */
	static final boolean WHY = Boolean.getBoolean("drags");
	static final long TRACE = Long.getLong("trace", Long.MIN_VALUE);

	static double deg(double radians) {
		return Math.toDegrees(radians);
	}

	static StringBuilder dump;

	static void run(Case c, Tally t) {
		Blocks world = world(c.place);
		BalanceBody body = new BalanceBody(c.build, c.seed);
		body.load(c.loadR, c.loadL);
		body.mayFall(c.mayFall);
		body.hurt((float) c.hurtR, (float) c.hurtL);
		body.place(c.x, 0, c.z, c.yaw);
		BalancePose pose = new BalancePose();
		String label = String.format(Locale.ROOT, "%s/%s" + (c.walk > 0 && c.hurtR + c.hurtL > 0 ? " walk " + Math.round(c.walk * 100) / 100.0 : "") + " %.2f,%.2f way%.0f yaw%.0f at%.2f h%.1f,%.1f tall%.2f s%d", c.place, c.mode, c.speed, c.up, Math.toDegrees(c.way), c.yaw, c.x,
			c.hurtR, c.hurtL, c.build.height(), c.seed);
		Watch watch = new Watch(t, world, c.build.pixel(), label);
		watch.half = c.build.width() / 2;
		Mover mover = c.mode.equals("free") ? null : new Mover(world, c.build, c.x, 0, c.z);
		double wx = Math.cos(c.way), wz = Math.sin(c.way);
		int end = 200, rested = -1;
		boolean fell = false;
		RagdollBody limp = null;
		boolean[] foot = new boolean[2];
		Feet feet = new Feet();
		if (c.brace > 0) {
			body.brace(wx, wz, c.brace, 16);
		}
		int hit = c.brace > 0 ? 12 : 2;
		for (int k = 0; k < end; k++) {
			if (k == hit) {
				if (c.met != 0) {
					body.met(c.met, -c.met);
					// (the game drew the swing before this: that isn't a jump of ours)
					watch.last = null;
					watch.seen[2] = null;
					watch.stepA = watch.stepB = null;
					watch.tips[0] = watch.tips[1] = null;
				}
				if (mover != null) {
					if (c.speed > 0) {
						mover.push(wx * c.speed, c.up, wz * c.speed);
						if (!c.untold) {
							body.shove(wx * c.speed, c.up, wz * c.speed, 0.6);
						}
					}
				} else {
					body.shove(wx * c.speed, c.up, wz * c.speed, 0.6);
				}
				if (c.reel > 0) {
					body.stagger(wx, wz, c.reelHard, c.reel);
				}
			}
			if (c.hold > 0 && k > 4 && k < 50) {
				// (told again every tick, as the game does behind a raised shield)
				body.brace(wx, wz, c.hold, 4);
			}
			double wk = c.walk > 0 && k > hit + 20 && k < hit + 70 ? c.walk * 0.454 : 0;
			if (mover != null) {
				mover.tick(-wx * wk, -wz * wk);
			}
			boolean busy = !body.resting();
			long from = System.nanoTime();
			if (mover == null) {
				body.tickFree(world);
			} else if (c.mode.equals("own")) {
				if (c.film > 0) {
					double[] path = FILMED[c.film - 1];
					int at = Math.min(Math.max(0, k - hit), path.length / 2 - 1) * 2;
					mover.x = c.x + wx * path[at] * c.wide;
					mover.y = path[at + 1];
					mover.z = c.z + wz * path[at] * c.wide;
				}
				body.tickFollowed(world, mover.x, mover.y, mover.z, c.yaw);
			} else {
				body.tickFollowed(world, mover.seenX, mover.seenY, mover.seenZ, c.yaw);
			}
			if (busy && !fell) {
				nanos += System.nanoTime() - from;
				ticks++;
			}
			if (body.state() == BalanceBody.State.FALLING && !fell) {
				fell = true;
				t.falls.add(label + " t" + (k - hit));
				if (dump == null) {
					break;
				}
				limp = body.handover(RagdollRig.of(RagdollRig.Shape.HUMANOID, (float) c.build.width(), (float) c.build.height()));
			}
			if (dump != null) {
				dumpFrame(k, body, pose, limp);
				if (limp != null) {
					limp.step(world);
				}
				if (k > 110 || limp != null && limp.asleep()) {
					break;
				}
				continue;
			}
			boolean drawn = c.mode.equals("free") || body.share(1.0F) >= 1.0F;
			for (int f = 1; f <= 4; f++) {
				body.sample(f * 0.25F, pose);
				feet.look(body, f, foot);
				if (!drawn) {
					foot[0] = foot[1] = false;
				}
				watch.frame(pose, k - hit, f == 4, body, foot);
			}
			if (c.seed == TRACE) {
				System.out.printf(Locale.ROOT, "t%d %s%s root %.2f %.2f %.2f | trunk %.0f %.0f | R %.0f %.0f knee %.0f | L %.0f %.0f knee %.0f | planted %b %b soles %s %s%n", k - hit, body.state(), body.resting() ? " resting" : "",
					pose.rootX, pose.rootY, pose.rootZ, deg(pose.xRot[0]), deg(pose.zRot[0]), deg(pose.xRot[4]), deg(pose.zRot[4]), deg(pose.bend[2]), deg(pose.xRot[5]), deg(pose.zRot[5]),
					deg(pose.bend[3]), foot[0], foot[1], list(watch.now.sole[0]), list(watch.now.sole[1]));
			}
			if (body.resting() && k > hit + (c.hold > 0 ? 50 : 14)) {
				rested = k - hit;
				if (c.hurtR == 0 && c.hurtL == 0) {
					body.sample(1.0F, pose);
					if (!pose.isRest()) {
						throw new IllegalStateException("at rest but not the vanilla pose: " + label);
					}
				}
				if (c.walk == 0 || k > hit + 80) {
					break;
				}
			}
		}
		watch.glides(0, label + " end");
		watch.glides(1, label + " end");
		t.runs++;
		if (fell) {
			t.fell++;
		} else if (rested < 0) {
			t.unsettled++;
			t.stood++;
			t.falls.add("UNSETTLED " + label);
		} else {
			t.stood++;
			t.ticksToRest += rested;
		}
	}

	/** Which feet bear weight through a whole tick, told from the engine's own planting. */
	static final class Feet {
		void look(BalanceBody body, int f, boolean[] out) {
			out[0] = body.planted(0);
			out[1] = body.planted(1);
		}
	}

	static void dumpFrame(int k, BalanceBody body, BalancePose p, RagdollBody limp) {
		dump.append(k == 0 ? "" : ",\n").append("{\"t\":").append(k).append(",\"state\":\"").append(limp != null ? "DOWN" : body.state()).append('"');
		if (limp == null) {
			body.sample(1.0F, p);
			dump.append(",\"root\":").append(list(p.rootX, p.rootY, p.rootZ)).append(",\"yaw\":").append(num(p.yaw)).append(",\"x\":").append(list(p.x))
				.append(",\"y\":").append(list(p.y)).append(",\"z\":").append(list(p.z)).append(",\"xRot\":").append(list(p.xRot)).append(",\"yRot\":")
				.append(list(p.yRot)).append(",\"zRot\":").append(list(p.zRot)).append(",\"bend\":").append(list(p.bend)).append(",\"planted\":[")
				.append(body.planted(0)).append(',').append(body.planted(1)).append("]}");
		} else {
			dump.append(",\"points\":[");
			for (int i = 0; i < limp.x.length; i++) {
				dump.append(i == 0 ? "" : ",").append(list(limp.x[i], limp.y[i], limp.z[i]));
			}
			dump.append("]}");
		}
	}

	static String num(double v) {
		return String.format(Locale.ROOT, "%.4f", v);
	}

	static String list(double... v) {
		StringBuilder s = new StringBuilder("[");
		for (int i = 0; i < v.length; i++) {
			s.append(i == 0 ? "" : ",").append(num(v[i]));
		}
		return s.append(']').toString();
	}

	static String list(float[] v) {
		double[] d = new double[v.length];
		for (int i = 0; i < v.length; i++) {
			d[i] = v[i];
		}
		return list(d);
	}

	static final Build[] BUILDS = {Build.PLAYER, Build.of(1.95, 0.6).pixel(1 / 16.0), Build.of(0.98, 0.49), Build.of(2.35, 0.9), Build.of(1.7, 0.5)};

	static Case base(java.util.Random r, int side, long seed) {
		Case c = new Case();
		c.seed = seed;
		c.way = (side + r.nextDouble() * 0.8 - 0.4) * 2 * Math.PI / SIDES;
		c.yaw = (float) (r.nextDouble() * 360 - 180);
		c.x = r.nextDouble() * 0.5 - 0.25;
		c.z = r.nextDouble() * 4;
		return c;
	}

	static void report(String name, Tally t) {
		System.out.printf(Locale.ROOT, "%-34s %5d  stand %5.1f%%  rest in %3.0f  slide %.3f  turn %3.0f  leg %.0f (%d over 40 of %d)  snaps %d  sunk %.2f (%.2f%%)  wall %.2f  knee %.0f-%.0f  overlap %.2f (%.2f%%)  hips %.1f  lean %.0f  unsettled %d%n",
			name, t.runs, 100.0 * t.stood / t.runs, t.stood == 0 ? 0.0 : (double) t.ticksToRest / t.stood, t.slide, t.jump, t.legTurn, t.legFast, t.legTicks, t.snaps, t.sunk,
			100.0 * t.sunkFrames / Math.max(1, t.frames), t.wall, t.kneeMin, t.kneeMax, t.clip, 100.0 * t.clipFrames / Math.max(1, t.frames), t.hip, t.lean, t.unsettled);
		System.out.printf(Locale.ROOT, "      knee a tick %.0f (%d over 40, %d over 30)  overlaps of two frames %d, over 2 px %d frames  knee over 130 %.2f%%  wall %.2f%% of frames  trunk up or down in a tick %.1f px  foot dragged %.2f px at worst, %.3f on average, %.2f%% of its ticks on the ground  hanging %d of %d ticks, %.1f px  bobs %d in %d frames%n", t.kneeTurn, t.kneeTicks40, t.kneeTicks30, t.clipTwice, t.clipDeep,
			100.0 * t.overFolded / Math.max(1, t.frames), 100.0 * t.wallFrames / Math.max(1, t.frames), t.hipJump, t.drag, t.dragSum / Math.max(1, t.onGround), 100.0 * t.dragged / Math.max(1, t.onGround), t.hangs, t.stands, t.hang, t.bobs, t.frames);
		if (System.getProperty("why") != null) {
			System.out.printf(Locale.ROOT, "      feet that seem to slide, as the measurer counts: %d of %d stances, %.1f px at worst, %s; ticks within a pixel of the ground and moving over one: %d of %d, %.1f px at worst, %s%n      knees that flick %d, %s%n", t.glides, t.stances, t.glide, t.glideAt,
				t.scrapes, t.onGround, t.scrape, t.scrapeAt, t.flicks, t.flickAt + (WHY ? " " + t.flickWhen : ""));
			System.out.printf(Locale.ROOT, "      turns that jump, as the measurer counts: %d, %.0f degrees at worst, %s%s%n      neither foot down on a walk: %d of %d ticks, %.1f px at worst, %s; no foot down for a quarter second %d times, %d ticks at most, %s%n", t.jolts, t.jolt, t.joltAt, WHY ? " " + t.joltWhen : "",
				t.hovers, t.limped, t.hover, t.hoverAt, t.floats, t.floatMost, t.floatAt);
			System.out.println("    slide " + t.slideAt + " | leg " + t.legAt + " | turn " + t.jumpAt + " | sunk " + t.sunkAt + " | wall " + t.wallAt + " | knee " + t.kneeAt + " | overlap " + t.clipAt + " | hips " + t.hipAt + " | drag " + t.dragAt + " | hang " + t.hangAt + " | bob " + t.bobAt);
			System.out.println("    " + t.pairs + " snaps " + t.snapAt + " in blocks " + t.inside + (WHY ? "\n    DRAGS " + t.dragWhen + "\n    GLIDES " + t.glideWhen : ""));
			for (int i = 0; i < Math.min(6, t.falls.size()); i++) {
				System.out.println("    " + t.falls.get(i));
			}
		}
	}

	interface Make {
		Case of(java.util.Random r, int side, int n, long seed);
	}

	static Tally all = new Tally();

	static Tally group(String name, long seedBase, int seeds, Make make) {
		Tally t = new Tally();
		for (int n = 0; n < seeds; n++) {
			for (int side = 0; side < SIDES; side++) {
				long seed = seedBase + name.hashCode() * 7919L + n * 31L + side;
				run(make.of(new java.util.Random(seed), side, n, seed), t);
			}
		}
		report(name, t);
		return t;
	}

	/** The pushes that should only stagger: a light one, the stagger's own step, and a little over it. */
	static void staggering(Case c, java.util.Random r) {
		c.speed = 0.18 + r.nextDouble() * 0.17;
		c.up = 0.06;
	}

	static int[] tally(int[] sum, Tally t) {
		sum[0] += t.runs;
		sum[1] += t.stood;
		return sum;
	}

	static void free(long base, int n) {
		int[] s = new int[2], h = new int[2];
		tally(s, group("free flat, stagger's step 0.28", base, n, (r, d, i, seed) -> base(r, d, seed)));
		tally(s, group("free flat, 0.18-0.35", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			staggering(c, r);
			return c;
		}));
		tally(s, group("free flat, every build", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			staggering(c, r);
			c.build = BUILDS[i % BUILDS.length];
			double k = Math.sqrt(c.build.pixel() / Build.PLAYER.pixel());
			c.speed *= k;
			return c;
		}));
		tally(s, group("free flat, a hurt leg", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			staggering(c, r);
			c.hurtR = (i & 1) == 0 ? 0.3 + 0.7 * r.nextDouble() : 0;
			c.hurtL = (i & 1) == 1 ? 0.3 + 0.7 * r.nextDouble() : 0;
			return c;
		}));
		tally(s, group("free flat, shield and hammer", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			staggering(c, r);
			c.loadR = 8;
			c.loadL = 6;
			return c;
		}));
		for (String place : new String[] {"stair", "slab", "wall", "ledge"}) {
			tally(s, group("free " + place, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				staggering(c, r);
				c.place = place;
				if (place.equals("slab")) {
					// (no nearer than the game lets its box stand)
					c.x = Math.min(c.x, 0.5 - c.build.width() / 2);
				}
				return c;
			}));
		}
		for (double speed : new double[] {0.7, 0.85}) {
			// a charged bash the game leaves standing says so with a short reel
			tally(s, group(String.format(Locale.ROOT, "free bash %.2f that only reels", speed), base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.speed = speed;
				c.up = 0.18;
				c.reel = 8;
				c.reelHard = 0.5;
				return c;
			}));
		}
		System.out.printf(Locale.ROOT, "FREE: shoves that should only stagger, standing: %d of %d = %.1f%%%n", s[1], s[0], 100.0 * s[1] / s[0]);
		group("  (not counted) a 1 block bridge", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			staggering(c, r);
			c.place = "bridge";
			return c;
		});
		group("  (not counted) braced, 0.45/0.1", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			c.speed = 0.45;
			c.up = 0.1;
			c.brace = 1;
			return c;
		});
		for (double[] v : new double[][] {{0.45, 0.1}, {0.5, 0.1}, {0.55, 0.1}}) {
			group(String.format(Locale.ROOT, "  (not counted) tap shove %.2f/%.2f", v[0], v[1]), base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.speed = v[0];
				c.up = v[1];
				return c;
			});
		}
		for (double[] v : new double[][] {{0.55, 0.22}, {0.7, 0.15}, {0.7, 0.18}, {0.85, 0.18}}) {
			tally(h, group(String.format(Locale.ROOT, "free HARD %.2f/%.2f", v[0], v[1]), base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.speed = v[0];
				c.up = v[1];
				return c;
			}));
		}
		System.out.printf(Locale.ROOT, "FREE: hard blows that put it down: %d of %d = %.1f%%%n", h[0] - h[1], h[0], 100.0 * (h[0] - h[1]) / h[0]);
	}

	static void follow(long base, int n) {
		int[] s = new int[2];
		for (String mode : new String[] {"own", "seen"}) {
			String who = mode.equals("own") ? "followed exactly, " : "followed as seen, ";
			for (String place : new String[] {"flat", "stair", "slab", "wall", "ledge"}) {
				tally(s, group(who + place, base, n, (r, d, i, seed) -> {
					Case c = base(r, d, seed);
					staggering(c, r);
					c.place = place;
					c.mode = mode;
					c.build = BUILDS[i % BUILDS.length];
					return c;
				}));
			}
			tally(s, group(who + "a hurt leg", base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				staggering(c, r);
				c.mode = mode;
				c.hurtR = (i & 1) == 0 ? 0.3 + 0.7 * r.nextDouble() : 0;
				c.hurtL = (i & 1) == 1 ? 0.3 + 0.7 * r.nextDouble() : 0;
				return c;
			}));
			tally(s, group(who + "tap 0.45-0.55", base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.speed = 0.45 + r.nextDouble() * 0.1;
				c.up = 0.1;
				return c;
			}));
		}
		tally(s, group("followed as seen, nobody told it", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			staggering(c, r);
			c.mode = "seen";
			c.untold = true;
			return c;
		}));
		System.out.printf(Locale.ROOT, "FOLLOWED: shoves that should only stagger, standing: %d of %d = %.1f%%%n", s[1], s[0], 100.0 * s[1] / s[0]);
		// the game's own case: any push it gives a body that is to stay up, the client told of it and of the reel after it
		for (String mode : new String[] {"own", "seen"}) {
			for (double speed : new double[] {0.25, 0.4, 0.55, 0.7, 0.85}) {
				tally(s, group(String.format(Locale.ROOT, "as the game pushes %.2f, %s", speed, mode), base, n, (r, d, i, seed) -> {
					Case c = base(r, d, seed);
					c.mode = mode;
					c.mayFall = false;
					c.speed = speed;
					c.up = speed < 0.3 ? 0.06 : speed < 0.6 ? 0.1 : 0.18;
					c.reel = i % 2 * 8;
					c.reelHard = 0.5;
					return c;
				}));
			}
		}
		for (String mode : new String[] {"own", "seen"}) {
			group("  (not counted) " + mode + " kick, bash", base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.speed = 0.55 + r.nextDouble() * 0.3;
				c.up = 0.15 + r.nextDouble() * 0.03;
				return c;
			});
			group("  (not counted) " + mode + " the same, may not fall", base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.mayFall = false;
				c.speed = 0.55 + r.nextDouble() * 0.3;
				c.up = 0.15 + r.nextDouble() * 0.03;
				return c;
			});
		}
	}

	static void other(long base, int n) {
		int[] s = new int[2];
		for (String mode : new String[] {"own", "seen", "free"}) {
			tally(s, group("reel 30 ticks, strong, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.reel = 30;
				c.reelHard = 1;
				return c;
			}));
			tally(s, group("reel 10-24 ticks, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.reel = 10 + r.nextInt(15);
				c.reelHard = 0.3 + 0.5 * r.nextDouble();
				return c;
			}));
			tally(s, group("reel 30, no push at all, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.speed = c.up = 0;
				c.reel = 30;
				c.reelHard = 1;
				c.place = new String[] {"flat", "stair", "wall", "slab"}[i % 4];
				return c;
			}));
		}
		for (String mode : new String[] {"own", "seen"}) {
			tally(s, group("shoved, then walks on, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.walk = 0.08 + r.nextDouble() * 0.14;
				c.hurtR = i % 3 == 1 ? 0.8 : 0;
				return c;
			}));
			tally(s, group("braced 0.28-0.5, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.brace = 1;
				c.speed = 0.28 + r.nextDouble() * 0.22;
				return c;
			}));
		}
		for (String mode : new String[] {"own", "seen"}) {
			tally(s, group("thrown up 0.3-0.5, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.mayFall = false;
				c.speed = 0.1 + 0.6 * r.nextDouble();
				c.up = 0.3 + 0.2 * r.nextDouble();
				return c;
			}));
			tally(s, group("thrown off an 8 block cliff, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.mayFall = false;
				c.place = "cliff";
				c.way = Math.PI + r.nextDouble() - 0.5;
				c.speed = 0.4 + 0.3 * r.nextDouble();
				c.up = 0.1 + 0.3 * r.nextDouble();
				return c;
			}));
		}
		tally(s, group("the filmed push, flat", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			c.mode = "own";
			c.mayFall = false;
			c.speed = 0.6;
			c.up = 0.18;
			c.film = 1;
			c.wide = i % 2 == 0 ? 1 : 1.244;
			c.build = BUILDS[i % 2];
			return c;
		}));
		tally(s, group("the filmed push, down 4 blocks", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			c.mode = "own";
			c.place = "drop";
			c.mayFall = false;
			c.speed = 0.6;
			c.up = 0.18;
			c.film = 2;
			c.way = Math.PI;
			c.x = 0;
			c.build = BUILDS[i % 2];
			return c;
		}));
		tally(s, group("the filmed shield bash", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			c.mode = "own";
			c.place = "flat";
			c.mayFall = false;
			c.speed = 0.8;
			c.up = 0.05;
			c.film = 3;
			c.way = Math.PI;
			c.x = 0;
			c.build = BUILDS[i % 2];
			return c;
		}));
		for (String mode : new String[] {"own", "seen"}) {
			tally(s, group("shoved in mid stride, " + mode, base, n, (r, d, i, seed) -> {
				Case c = base(r, d, seed);
				c.mode = mode;
				c.mayFall = false;
				c.speed = 0.2 + 0.5 * r.nextDouble();
				c.up = 0.06 + 0.1 * r.nextDouble();
				c.met = (r.nextDouble() * 2 - 1) * (i % 2 == 0 ? 0.7 : 1.0);
				c.build = BUILDS[i % BUILDS.length];
				return c;
			}));
		}
		for (String mode : new String[] {"own", "seen"}) {
			tally(s, group("stands hurt, then limps, " + mode, base, n, (r, d, i, seed) -> {
				Case c = limping(base(r, d, seed), r, i);
				c.mode = mode;
				c.yaw = ahead(c, i % 4 == 3 ? c.yaw : (float) (r.nextDouble() * 50 - 25));
				return c;
			}));
		}
		tally(s, group("limps, every build", base, n, (r, d, i, seed) -> {
			Case c = limping(base(r, d, seed), r, i);
			c.mode = "own";
			c.build = BUILDS[i % BUILDS.length];
			c.yaw = ahead(c, 0);
			return c;
		}));
		tally(s, group("limps over a stair, slab, ledge", base, n, (r, d, i, seed) -> {
			Case c = limping(base(r, d, seed), r, i);
			c.mode = "seen";
			c.place = new String[] {"stair", "slab", "ledge"}[i % 3];
			c.yaw = ahead(c, 0);
			return c;
		}));
		tally(s, group("holds a brace, not struck", base, n, (r, d, i, seed) -> {
			Case c = base(r, d, seed);
			c.mode = "own";
			c.speed = c.up = 0;
			c.hold = i % 3 == 0 ? 1 : 0.8;
			c.loadL = i % 2 == 0 ? 6 : 0;
			c.loadR = i % 2 == 0 ? 1.5 : 6;
			c.yaw = i % 4 == 3 ? c.yaw : ahead(c, 0);
			return c;
		}));
		System.out.printf(Locale.ROOT, "REELS, WALKS, BRACES: standing: %d of %d = %.1f%%%n", s[1], s[0], 100.0 * s[1] / s[0]);
		handovers(base, n);
		same(base);
		cost();
		slow();
	}

	/** Not shoved: one leg hurt, now and then both, it stands and then the game walks it. */
	static Case limping(Case c, java.util.Random r, int i) {
		c.speed = c.up = 0;
		c.walk = 0.05 + r.nextDouble() * 0.16;
		double h = 0.2 + 0.8 * r.nextDouble();
		c.hurtR = (i & 1) == 0 || i % 5 == 4 ? h : 0;
		c.hurtL = (i & 1) == 1 || i % 5 == 4 ? 0.2 + 0.8 * r.nextDouble() : 0;
		return c;
	}

	/** The yaw that faces against its {@code way} (the way a walk goes, and a blow comes from), turned by {@code off} degrees. */
	static float ahead(Case c, float off) {
		return (float) Math.toDegrees(Math.atan2(Math.cos(c.way), -Math.sin(c.way))) + off;
	}

	/**
	 * Which ticks are slow, and whose doing it is: the same bodies go through the same ticks many times over. A tick that is
	 * dear in itself is dear every time; one that is dear once was held up by something else (the compiler, the collector, the
	 * machine's other work).
	 */
	/** Shoved, then walked on at an even pace: when is it done? And does a hurt body's share ever drop out for a tick? */
	static void evens() {
		Ground ground = new RagdollGround(world("flat"));
		StringBuilder out = new StringBuilder();
		int never = 0, runs = 0;
		for (double pace : new double[]{0.03, 0.06, 0.10, 0.12, 0.16, 0.216, 0.28, 0.35}) {
			int slowest = 0, stuck = 0;
			for (int i = 0; i < 96; i++) {
				boolean seen = i % 2 == 1;
				double way = i * 0.77, on = i * 1.91, x = 0, z = 0, go = 0.2 + 0.1 * (i % 3), sx = 0, sz = 0;
				BalanceBody b = new BalanceBody(Build.PLAYER, 900 + i);
				b.mayFall(false);
				b.place(0, 0, 0, i * 31);
				b.shove(Math.cos(way) * go, 0, Math.sin(way) * go, 0.6);
				int done = -1;
				for (int k = 0; k < 90 && done < 0; k++) {
					if (k < 8) {
						x += Math.cos(way) * go;
						z += Math.sin(way) * go;
						go *= 0.546;
					} else {
						x += Math.cos(on) * pace;
						z += Math.sin(on) * pace;
					}
					sx += (x - sx) / (seen ? 3 : 1);
					sz += (z - sz) / (seen ? 3 : 1);
					b.tickFollowed(ground, sx, 0, sz, i * 31);
					if (k > 8 && (b.resting() || b.share(1f) <= 0.01f)) {
						done = k - 8;
					}
				}
				runs++;
				stuck += done < 0 ? 1 : 0;
				slowest = Math.max(slowest, done);
			}
			never += stuck;
			out.append(String.format(Locale.ROOT, " %.3f: %d ticks%s,", pace, slowest, stuck > 0 ? " (" + stuck + " never)" : ""));
		}
		System.out.println("EVEN WALK after a shove, blocks a tick and the longest till the game has its legs back:" + out + " never done " + never + " of " + runs);
		double low = 1, step = 0;
		for (int i = 0; i < 64; i++) {
			BalanceBody b = new BalanceBody(Build.PLAYER, 1900 + i);
			b.mayFall(false);
			b.place(0, 0, 0, 0);
			float r = i % 2 == 0 ? 0.6f : 0f, l = i % 2 == 0 ? 0f : 0.6f;
			boolean heals = i % 4 > 1;
			double x = 0, go = 0.3, was = 1;
			for (int k = 0; k < 130; k++) {
				b.hurt(heals && k >= 80 ? 0 : r, heals && k >= 80 ? 0 : l);
				if (!heals && k == 80) {
					b.shove(go, 0, 0, 0.6);
				}
				if (!heals && k >= 80) {
					x += go;
					go *= 0.546;
				}
				b.tickFollowed(ground, x, 0, 0, 0);
				double is = b.share(1f);
				if (k >= 79 && k < 84) {
					low = Math.min(low, is);
				}
				// (once at rest and sound it's the plain standing pose: the game draws that itself)
				if (k >= 80 && !(heals && b.resting())) {
					step = Math.max(step, was - is);
				}
				was = is;
			}
		}
		System.out.printf(Locale.ROOT, "SHARE of a resting hurt body, shoved or healed: lowest in the 4 ticks after %.2f, biggest drop in one tick %.2f before it's back in the plain standing pose%n", low, step);
	}

	static void slow() {
		Ground ground = new RagdollGround(world("flat"));
		int bodies = 40, most = 70, times = 60;
		long[] least = new long[bodies * most], first = new long[bodies * most];
		java.util.Arrays.fill(least, Long.MAX_VALUE);
		long worst = 0, over = 0, all = 0, late = 0;
		for (int n = 0; n < times; n++) {
			for (int i = 0; i < bodies; i++) {
				BalanceBody b = new BalanceBody(Build.PLAYER, i);
				double way = i * 0.7, go = 0.25 + 0.01 * i, x = 0, z = 0;
				b.place(0, 0, 0, i * 7);
				b.shove(Math.cos(way) * go, 0.06, Math.sin(way) * go, 0.6);
				if (i % 3 == 0) {
					b.stagger(Math.cos(way), Math.sin(way), 0.6, 16);
				}
				for (int k = 0; k < most && !b.resting() && b.state() != BalanceBody.State.FALLING; k++) {
					x += Math.cos(way) * go;
					z += Math.sin(way) * go;
					go *= 0.546;
					long t0 = System.nanoTime();
					if (i % 2 == 0) {
						b.tickFree(ground);
					} else {
						b.tickFollowed(ground, x, 0, z, i * 7);
					}
					long t = System.nanoTime() - t0;
					int at = i * most + k;
					least[at] = Math.min(least[at], t);
					if (n == 0) {
						first[at] = t;
					} else if (n >= times / 2) {
						all++;
						over += t > 200_000 ? 1 : 0;
						worst = Math.max(worst, t);
					}
				}
			}
		}
		long dearest = 0, cold = 0;
		for (int i = 0; i < least.length; i++) {
			dearest = least[i] == Long.MAX_VALUE ? dearest : Math.max(dearest, least[i]);
			cold = Math.max(cold, first[i]);
		}
		System.out.printf(Locale.ROOT, "SLOW TICKS: the dearest tick there is takes %.0f microseconds (the quickest of its %d times); the slowest once warm %.0f, over 200 in %d of %d; the slowest the very first time round, before it's compiled, %.0f%n",
			dearest / 1000.0, times, worst / 1000.0, over, all, cold / 1000.0);
	}

	/** What a tick costs once it's warm, and whether it makes anything for the collector. */
	static void cost() {
		com.sun.management.ThreadMXBean memory = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
		for (boolean alone : new boolean[] {true, false}) {
			BalanceBody b = new BalanceBody(Build.PLAYER, 1);
			Ground ground = new RagdollGround(world("flat"));
			BalancePose p = new BalancePose();
			double ticked = 0, sampled = 0;
			long count = 0, bytes = 0;
			for (int run = 0; run < 1500; run++) {
				if (run == 700) {
					ticked = sampled = count = 0;
					bytes = memory.getCurrentThreadAllocatedBytes();
				}
				double way = run * 0.7, speed = 0.3 + 0.0003 * run, go = speed, x = 0, z = 0;
				b.place(0, 0, 0, run * 7);
				b.hurt(run % 5 == 0 ? 0.5F : 0, 0);
				b.shove(Math.cos(way) * speed, 0.06, Math.sin(way) * speed, 0.6);
				if (run % 3 == 0) {
					b.stagger(Math.cos(way), Math.sin(way), 0.6, 16);
				}
				for (int k = 0; k < 60 && !b.resting() && b.state() != BalanceBody.State.FALLING; k++) {
					x += Math.cos(way) * go;
					z += Math.sin(way) * go;
					go *= 0.546;
					long t0 = System.nanoTime();
					if (alone) {
						b.tickFree(ground);
					} else {
						b.tickFollowed(ground, x, 0, z, run * 7);
					}
					long t1 = System.nanoTime();
					b.sample(0.5F, p);
					sampled += System.nanoTime() - t1;
					ticked += t1 - t0;
					count++;
				}
			}
			System.out.printf(Locale.ROOT, "COST warm, %s: %.1f microseconds a tick, %.1f a sampled frame, %.2f bytes made a tick, over %d ticks%n", alone ? "free" : "followed",
				ticked / count / 1000, sampled / count / 1000, (memory.getCurrentThreadAllocatedBytes() - bytes) / (double) count, count);
		}
	}

	/** What the ragdoll starts with against what was drawn, and how far its first tick goes past where it was heading. */
	static void handovers(long base, int n) {
		double worstGap = 0, worstJump = 0, sum = 0;
		int count = 0, down = 0;
		RagdollRig rig = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
		for (int i = 0; i < n * SIDES; i++) {
			java.util.Random r = new java.util.Random(base + i);
			Blocks world = world("flat");
			BalanceBody b = new BalanceBody(Build.PLAYER, base + i);
			b.place(0, 0, 0, (float) (r.nextDouble() * 360));
			double way = r.nextDouble() * 7;
			b.shove(Math.cos(way) * 0.8, 0.2, Math.sin(way) * 0.8, 0.6);
			int k = 0;
			while (b.tickFree(world) != BalanceBody.State.FALLING && k++ < 60) {
			}
			if (k >= 60) {
				continue;
			}
			RagdollBody limp = b.handover(rig);
			count++;
			double[] x = limp.x.clone(), y = limp.y.clone(), z = limp.z.clone(), px = limp.px.clone(), py = limp.py.clone(), pz = limp.pz.clone();
			limp.step(world);
			for (int p = 0; p < x.length; p++) {
				double ahead = Math.sqrt(sq(limp.x[p] - 2 * x[p] + px[p]) + sq(limp.y[p] - 2 * y[p] + py[p]) + sq(limp.z[p] - 2 * z[p] + pz[p]));
				double moved = Math.sqrt(sq(limp.x[p] - x[p]) + sq(limp.y[p] - y[p]) + sq(limp.z[p] - z[p]));
				worstGap = Math.max(worstGap, ahead);
				worstJump = Math.max(worstJump, moved);
				sum += ahead;
			}
			for (int j = 0; j < 80; j++) {
				limp.step(world);
			}
			down += limp.y[RagdollRig.NECK] < 0.7 ? 1 : 0;
		}
		System.out.printf(Locale.ROOT, "HANDOVER to the ragdoll: %d falls, %d lie down within 4 s; on its first tick a joint strays from its path by %.3f blocks at worst, %.3f on average (fastest joint %.2f a tick)%n",
			count, down, worstGap, sum / Math.max(1, count * 11), worstJump);
	}

	static double sq(double v) {
		return v * v;
	}

	/** The same calls give the same motion, to the last bit, and a place far out in the world gives it too, nearly. */
	static void same(long base) {
		double far = 0;
		for (int i = 0; i < 40; i++) {
			BalanceBody a = new BalanceBody(Build.PLAYER, base + i), b = new BalanceBody(Build.PLAYER, base + i);
			BalancePose p = new BalancePose(), q = new BalancePose();
			a.place(0.5, 0, 0.5, i * 9);
			b.place(0.5, 0, 0.5, i * 9);
			Blocks w = world("flat");
			a.shove(0.3, 0.06, 0.05, 0.6);
			b.shove(0.3, 0.06, 0.05, 0.6);
			for (int k = 0; k < 80; k++) {
				a.tickFree(w);
				b.tickFree(w);
				a.sample(0.5F, p);
				b.sample(0.5F, q);
				for (int j = 0; j < 6; j++) {
					if (p.xRot[j] != q.xRot[j] || p.zRot[j] != q.zRot[j] || p.x[j] != q.x[j]) {
						throw new IllegalStateException("not the same twice");
					}
				}
			}
		}
		System.out.println("SAME TWICE: yes, to the last bit, 40 motions");
	}

	public static void main(String[] args) {
		if (args.length > 0 && args[0].equals("dump")) {
			Case c = new Case();
			c.place = args[1];
			c.speed = Double.parseDouble(args[2]);
			c.up = Double.parseDouble(args[3]);
			c.way = Math.toRadians(Double.parseDouble(args[4]));
			c.mode = args[5].equals("reel") ? "own" : args[5];
			if (args[5].equals("reel")) {
				c.reel = 30;
				c.reelHard = 1;
			}
			c.seed = Long.parseLong(args[6]);
			if (args.length > 8) {
				c.hurtR = Double.parseDouble(args[7]);
				c.hurtL = Double.parseDouble(args[8]);
			}
			dump = new StringBuilder();
			run(c, new Tally());
			StringBuilder boxes = new StringBuilder();
			for (double[] b : world(c.place).boxes) {
				boxes.append(boxes.length() == 0 ? "" : ",").append(list(b));
			}
			System.out.println("{\"v\":1,\"place\":\"" + c.place + "\",\"fps\":20,\"pixel\":" + c.build.pixel() + ",\"ground\":[" + boxes + "],\"frames\":[\n" + dump + "\n]}");
			return;
		}
		List<String> sets = new ArrayList<>(), shares = new ArrayList<>();
		int n = 30;
		for (String a : args) {
			switch (a) {
				case "tuning", "held" -> sets.add(a);
				case "free", "follow", "other", "even" -> shares.add(a);
				default -> n = Integer.parseInt(a);
			}
		}
		if (sets.isEmpty()) {
			sets = List.of("tuning", "held");
		}
		if (shares.isEmpty()) {
			shares = List.of("free", "follow", "other");
		}
		for (String set : sets) {
			long base = set.equals("tuning") ? 1_000L : 5_318_000_000_000L + 1_000_000_007L * Long.getLong("part", 0);
			System.out.println("== " + (set.equals("tuning") ? "TUNING seeds" : "HELD-BACK seeds (never used to set a number)") + ", " + n + " rounds of " + SIDES + " directions each");
			System.out.println("   Random shoves find faults. This is not the project's score: that is measured in the real game.");
			for (String share : shares) {
				switch (share) {
					case "free" -> free(base, n);
					case "follow" -> follow(base, n);
					case "even" -> {
						// (told at the end)
					}
					default -> other(base, n);
				}
			}
		}
		evens();
		System.out.printf(Locale.ROOT, "TIME: %.1f microseconds a tick while moving, over %d ticks (the first ones, not yet warm, included)%n", nanos / 1000.0 / Math.max(1, ticks), ticks);
	}
}
