import com.jaymoskitchen.ragdoll.MeasuredRig;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.balance.BalanceBody;
import com.jaymoskitchen.ragdoll.balance.BeastBody;
import com.jaymoskitchen.ragdoll.balance.BeastBuild;
import com.jaymoskitchen.ragdoll.balance.BeastGait;
import com.jaymoskitchen.ragdoll.balance.BeastPose;
import com.jaymoskitchen.ragdoll.balance.Ground;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Checks Jaymo's Kitchen's balance engine for bodies on four legs without the game, as BalanceSimCheck does for people: every
 * such body measured from a real model (measured_rigs.txt) is shoved about, and measured on the boxes that would be drawn,
 * rebuilt here from the pose alone. Run from the repository root (JDK 21+), K=kitchen/src/main/java/com/jaymoskitchen/ragdoll:
 *   javac -d build/balance_sim $K/{RagdollRig,RagdollBody,RagdollWorld,KeelOver,WallSlump,RigidParts,MeasuredRig,ModelMeasure}.java $K/physics/*.java $K/balance/*.java tools/balance_sim/BeastSimCheck.java
 *   java -Xmx512m [-Dpart=N] -cp build/balance_sim BeastSimCheck tuning|held free|follow|other|all [rounds]
 *   -Dbabies=true takes the young ones too, which the game leaves alone
 *   java ... BeastSimCheck dump <body> <group> <seed>      one motion, its boxes as JSON lines, for pictures
 *   java ... BeastSimCheck film <body> <file> <shoved at> <vx> <vz> <reel>      along the way a film had it: x y z yaw, a line a tick
 *   Each body is drawn as the game draws it, the pose over the game's own walk; -Down=true judges the pose alone.
 * Random shoves are for finding faults. They are never the project's score.
 */
public final class BeastSimCheck {
	static final String RIGS = "kitchen/src/main/resources/jaymoskitchen/ragdoll/measured_rigs.txt";
	static final double PX = 1 / 16.0;
	static final int SIDES = 16;
	static final String[] NAMES = {"trunk", "head", "fr.upper", "fr.lower", "fl.upper", "fl.lower", "br.upper", "br.lower", "bl.upper", "bl.lower"};
	static final int PART = Integer.getInteger("part", 3);

	static final class Blocks implements Ground {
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

		/** How far a point is over (or under) the top of the ground there. */
		double over(double[] c) {
			double best = 99;
			for (double[] b : boxes) {
				if (c[0] > b[0] && c[0] < b[3] && c[2] > b[2] && c[2] < b[5] && b[4] < c[1] + 0.06) {
					best = Math.min(best, Math.abs(c[1] - b[4]));
				}
			}
			return best;
		}

		/** How deep a point is in a block, the least way out: {up, sideways}, blocks. */
		double[] inside(double[] c) {
			double up = 0, side = 0;
			for (double[] b : boxes) {
				if (c[0] > b[0] && c[0] < b[3] && c[1] > b[1] && c[1] < b[4] && c[2] > b[2] && c[2] < b[5]) {
					double u = b[4] - c[1], s = Math.min(Math.min(c[0] - b[0], b[3] - c[0]), Math.min(c[2] - b[2], b[5] - c[2]));
					if (u <= s || u < 0.07) {
						up = Math.max(up, u);
					} else {
						side = Math.max(side, s);
					}
				}
			}
			return new double[] {up, side};
		}

		boolean hits(double x, double y, double z, double half, double high) {
			for (double[] b : boxes) {
				if (b[3] > x - half + 1e-7 && b[0] < x + half - 1e-7 && b[4] > y + 1e-7 && b[1] < y + high && b[5] > z - half + 1e-7 && b[2] < z + half - 1e-7) {
					return true;
				}
			}
			return false;
		}
	}

	static Blocks world(String place, double half) {
		Blocks w = new Blocks();
		switch (place) {
			case "flat" -> w.add(-40, -1, -40, 40, 0, 40);
			case "stair" -> {
				w.add(-1, -4, -40, 1, 0, 40);
				for (int i = 0; i < 16; i++) {
					w.add(1 + i, -4, -40, 2 + i, 0.5 + i * 0.5, 40);
					w.add(-2 - i, -12, -40, -1 - i, -0.5 - i * 0.5, 40);
				}
				w.add(17, -4, -40, 40, 8, 40).add(-40, -12, -40, -17, -8, 40);
			}
			case "slab" -> w.add(-40, -1, -40, 40, 0, 40).add(half + 0.2, 0, -40, 40, 0.5, 40);
			case "ledge" -> w.add(-40, -2, -40, half + 0.3, 0, 40).add(half + 0.3, -2, -40, 40, -1, 40);
			case "wall" -> w.add(-40, -1, -40, 40, 0, 40).add(half + 0.5, 0, -40, half + 3, 4, 40);
			default -> throw new IllegalArgumentException(place);
		}
		return w;
	}

	/** A body as its model has it, and its boxes at rest: {part, lower, x0 y0 z0 x1 y1 z1} in body space, blocks. */
	static final class Beast {
		final String name;
		final MeasuredRig rig;
		final BeastBuild build;
		final double[][] boxes = new double[10][];

		Beast(MeasuredRig rig, BeastBuild build) {
			this.rig = rig;
			this.build = build;
			name = rig.id.replace("minecraft:", "");
			MeasuredRig.Box t = rig.trunk, h = rig.head;
			boxes[0] = new double[] {t.cx() - t.hx(), t.cy() - t.hy(), t.cz() - t.hz(), t.cx() + t.hx(), t.cy() + t.hy(), t.cz() + t.hz()};
			boxes[1] = h == null ? null : new double[] {h.cx() - h.hx(), h.cy() - h.hy(), h.cz() - h.hz(), h.cx() + h.hx(), h.cy() + h.hy(), h.cz() + h.hz()};
			for (int i = 0; i < 4; i++) {
				double x = build.legAt(i, 0), y = build.legAt(i, 1), z = build.legAt(i, 2), a = build.legAt(i, 3), b = build.legAt(i, 4), j = build.joint(i);
				boxes[2 + i * 2] = new double[] {x - a, y - j, z - b, x + a, y, z + b};
				boxes[3 + i * 2] = new double[] {x - a, y - 2 * j, z - b, x + a, y - j, z + b};
			}
		}
	}

	static List<Beast> beasts() throws Exception {
		try (FileInputStream in = new FileInputStream(RIGS)) {
			MeasuredRig.load(in);
		}
		List<Beast> out = new ArrayList<>();
		StringBuilder none = new StringBuilder();
		try (BufferedReader in = new BufferedReader(new FileReader(RIGS))) {
			for (String line = in.readLine(); line != null; line = in.readLine()) {
				if (!line.contains("QUADRUPED") || line.contains("#baby") && !Boolean.getBoolean("babies")) {
					continue;
				}
				MeasuredRig rig = MeasuredRig.get(line.split("\\|")[0].trim());
				BeastBuild build = BeastBuild.of(rig, 1.0);
				if (build == null) {
					none.append(' ').append(rig.id);
				} else {
					out.add(new Beast(rig, build));
				}
			}
		}
		System.out.println("bodies on four legs with measured proportions: " + out.size() + "; measured but not ones that step:" + none);
		BeastPose stand = new BeastPose();
		Drawn d = new Drawn();
		for (Beast b : out) {
			StringBuilder s = new StringBuilder();
			d.of(b, stand);
			for (int i = 0; i < 10; i++) {
				for (int j = i + 1; j < 10; j++) {
					if (!Watch.joined(i, j) && b.boxes[i] != null && b.boxes[j] != null && d.overlap(i, j) > 0) {
						s.append(' ').append(NAMES[i]).append('/').append(NAMES[j]);
					}
				}
			}
			if (s.length() > 0) {
				System.out.println("   " + b.name + ": measured boxes through each other at rest, not judged:" + s);
			}
		}
		return out;
	}

	static void rotate(double[] q, int o, double[] v) {
		double x = q[o], y = q[o + 1], z = q[o + 2], w = q[o + 3], tx = 2 * (y * v[2] - z * v[1]), ty = 2 * (z * v[0] - x * v[2]), tz = 2 * (x * v[1] - y * v[0]);
		double a = v[0] + w * tx + y * tz - z * ty, b = v[1] + w * ty + z * tx - x * tz, c = v[2] + w * tz + x * ty - y * tx;
		v[0] = a;
		v[1] = b;
		v[2] = c;
	}

	/** The world corners of every box. */
	static final class Drawn {
		final double[][][] at = new double[10][8][3];
		final double[][] mid = new double[10][3], half = new double[10][3];
		final double[][][] axis = new double[10][3][3];

		void of(Beast b, BeastPose p) {
			double r = Math.toRadians(p.yaw), sn = Math.sin(r), cs = Math.cos(r);
			for (int n = 0; n < 10; n++) {
				double[] box = b.boxes[n];
				if (box == null) {
					continue;
				}
				for (int c = 0; c < 9; c++) {
					double[] v = {c == 8 ? (box[0] + box[3]) / 2 : box[(c & 1) == 0 ? 0 : 3], c == 8 ? (box[1] + box[4]) / 2 : box[(c & 2) == 0 ? 1 : 4],
						c == 8 ? (box[2] + box[5]) / 2 : box[(c & 4) == 0 ? 2 : 5]};
					if (n < 2) {
						if (n == 1) {
							v[0] -= b.rig.neckX;
							v[1] -= b.rig.neckY;
							v[2] -= b.rig.neckZ;
							rotate(p.head, 0, v);
							v[0] += b.rig.neckX;
							v[1] += b.rig.neckY;
							v[2] += b.rig.neckZ;
						}
						v[1] -= b.build.pivotY();
						v[2] -= b.build.pivotZ();
						rotate(p.turn, 0, v);
						v[0] += p.x;
						v[1] += p.y + b.build.pivotY();
						v[2] += p.z + b.build.pivotZ();
					} else {
						int leg = (n - 2) / 2;
						v[0] -= b.build.legAt(leg, 0);
						v[1] -= b.build.legAt(leg, 1);
						v[2] -= b.build.legAt(leg, 2);
						if ((n & 1) == 1) {
							// as KneeBend folds it: in the model's own space y is down and z to the back
							double joint = b.build.joint(leg), y = -v[1] - joint, z = -v[2], a = p.bend[leg];
							v[1] = -(joint + y * Math.cos(a) - z * Math.sin(a));
							v[2] = -(y * Math.sin(a) + z * Math.cos(a));
						}
						rotate(p.legTurn, leg * 4, v);
						v[0] += b.build.legAt(leg, 0) + p.legX[leg];
						v[1] += b.build.legAt(leg, 1) + p.legY[leg];
						v[2] += b.build.legAt(leg, 2) + p.legZ[leg];
					}
					double[] out = c == 8 ? mid[n] : at[n][c];
					out[0] = p.rootX + v[0] * cs - v[2] * sn;
					out[1] = p.rootY + v[1];
					out[2] = p.rootZ + v[0] * sn + v[2] * cs;
				}
				for (int a = 0; a < 3; a++) {
					double l = 0;
					for (int k = 0; k < 3; k++) {
						axis[n][a][k] = at[n][1 << a][k] - at[n][0][k];
						l += axis[n][a][k] * axis[n][a][k];
					}
					l = Math.sqrt(l);
					half[n][a] = l / 2;
					for (int k = 0; k < 3; k++) {
						axis[n][a][k] /= l;
					}
				}
			}
		}

		/** How far two boxes are through each other, pixels, the least way out. */
		double overlap(int a, int b) {
			double least = 99;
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
			return least / PX;
		}
	}

	/** A count and the worst of one thing. */
	static final class Worst {
		int n, of;
		double most;
		String at = "";
		final Map<String, Integer> who = new TreeMap<>();

		void see(double v, double over, String when) {
			of++;
			if (v > over) {
				n++;
				who.merge(when.substring(0, when.indexOf('/')), 1, Integer::sum);
			}
			if (v > most) {
				most = v;
				at = when;
			}
		}

		void add(Worst w) {
			n += w.n;
			of += w.of;
			w.who.forEach((k, v) -> who.merge(k, v, Integer::sum));
			if (w.most > most) {
				most = w.most;
				at = w.at;
			}
		}

		String say() {
			return String.format(Locale.ROOT, "%d of %d (%.2f%%), worst %.1f %s", n, of, 100.0 * n / Math.max(1, of), most, at);
		}

		String whose() {
			List<Map.Entry<String, Integer>> l = new ArrayList<>(who.entrySet());
			l.sort((a, b) -> b.getValue() - a.getValue());
			StringBuilder s = new StringBuilder();
			for (int i = 0; i < Math.min(5, l.size()); i++) {
				s.append(' ').append(l.get(i).getKey()).append(' ').append(l.get(i).getValue());
			}
			return s.toString();
		}
	}

	static final class Tally {
		int runs, stood, fell, unsettled;
		final Worst scrape = new Worst(), glide = new Worst(), sunk = new Worst(), wall = new Worst(), clip = new Worst(), flick = new Worst(), turn = new Worst(),
			bob = new Worst(), hang = new Worst(), apart = new Worst(), jolt = new Worst(), meets = new Worst();
		final Map<String, Double> pairs = new TreeMap<>();
		final Map<String, String> pairAt = new TreeMap<>();
		final Map<String, Integer> pairBy = new TreeMap<>(), jolts = new TreeMap<>();
		final List<String> odd = new ArrayList<>();

		Worst[] all() {
			return new Worst[] {scrape, glide, sunk, wall, clip, flick, turn, bob, hang, apart, jolt, meets};
		}

		void add(Tally t) {
			runs += t.runs;
			stood += t.stood;
			fell += t.fell;
			unsettled += t.unsettled;
			Worst[] a = all(), b = t.all();
			for (int i = 0; i < a.length; i++) {
				a[i].add(b[i]);
			}
			t.pairs.forEach((k, v) -> pairs.merge(k, v, Math::max));
			t.pairBy.forEach((k, v) -> pairBy.merge(k, v, Integer::sum));
			t.jolts.forEach((k, v) -> jolts.merge(k, v, Integer::sum));
		}
	}

	static final String[] WHAT = {"scrapes: ticks a foot within 1 px of the ground moves over 1 px", "slides: stances, as the measurer counts them (over 1 px)",
		"in the ground over 0.5 px, drawn frames", "in a wall or step over 0.5 px, drawn frames", "overlaps over 0.5 px (leg and leg: past rest; leg and trunk or head: past the game's own walk), two frames running",
		"knees that reverse over 15 degrees", "a part turning over 40 degrees in a tick", "trunk bobbing", "hanging over 2 px off the ground", "a leg over 1 px out of its socket",
		"turns that jump, as the measurer counts them (15 degrees and 2.5 times the ticks beside it, or there and back)", "a front leg through the hind one on its side over 0.5 px, drawn ticks"};

	static void report(String name, Tally t) {
		System.out.printf(Locale.ROOT, "%n%s: %d runs, stood %d, fell %d, never settled %d%n", name, t.runs, t.stood, t.fell, t.unsettled);
		Worst[] a = t.all();
		for (int i = 0; i < a.length; i++) {
			if (a[i].n > 0) {
				System.out.println("   " + WHAT[i] + ": " + a[i].say() + " |" + a[i].whose());
			}
		}
		if (!t.pairs.isEmpty()) {
			System.out.println("   pairs " + t.pairs);
			if (Boolean.getBoolean("drags")) {
				System.out.println("   at " + t.pairAt);
				List<Map.Entry<String, Integer>> by = new ArrayList<>(t.pairBy.entrySet());
				by.sort((o, q) -> q.getValue() - o.getValue());
				System.out.println("   by " + by.subList(0, Math.min(24, by.size())));
			}
		}
		if (Boolean.getBoolean("drags") && !t.jolts.isEmpty()) {
			List<Map.Entry<String, Integer>> by = new ArrayList<>(t.jolts.entrySet());
			by.sort((o, q) -> q.getValue() - o.getValue());
			System.out.println("   jumps by " + by.subList(0, Math.min(16, by.size())));
		}
		if (!t.odd.isEmpty()) {
			System.out.println("   odd " + t.odd.subList(0, Math.min(4, t.odd.size())));
		}
	}

	static final class Watch {
		final Tally t;
		final Beast b;
		final Blocks world;
		final String label;
		final boolean free;
		final Drawn now = new Drawn(), stands = new Drawn();
		final BeastPose still = new BeastPose();
		final double[] clipAtRest = new double[100], clipInWalk = new double[100];
		double[][][] last;
		double[][] stance = new double[4][];
		final List<List<double[]>> path = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		final int[] clipFor = new int[100];
		double[] bendLast, bendStep = new double[4], turnLast, rootLast;
		final double[][][] axisLast = new double[10][3][];
		double midLast, stepLast;
		/** Every part's turn in the world the last three ticks (as its axes), and the steps between them. */
		final double[][][][] turned = new double[3][][][];
		double[] stepA, stepB;
		final boolean[] stood = new boolean[4];
		final String[] did = {"", "", "", ""};

		Watch(Tally t, Beast b, Blocks world, String label, boolean free) {
			this.t = t;
			this.b = b;
			this.world = world;
			this.label = label;
			this.free = free;
			stands.of(b, still);
			for (int i = 0; i < 10; i++) {
				for (int j = i + 1; j < 10; j++) {
					clipAtRest[i * 10 + j] = b.boxes[i] == null || b.boxes[j] == null ? 99 : stands.overlap(i, j);
				}
			}
			// how far the game's own walk swings the legs into the trunk, the neck and the head
			BeastPose walk = new BeastPose();
			for (double turn = -0.7; turn < 0.71; turn += 0.05) {
				for (int i = 0; i < 4; i++) {
					walk.legTurn[i * 4] = Math.sin(turn / 2);
					walk.legTurn[i * 4 + 3] = Math.cos(turn / 2);
				}
				now.of(b, walk);
				for (int i = 0; i < 2; i++) {
					for (int j = 2; j < 10; j++) {
						if (b.boxes[i] != null) {
							clipInWalk[i * 10 + j] = Math.max(clipInWalk[i * 10 + j], now.overlap(i, j));
						}
					}
				}
			}
		}

		static boolean joined(int a, int b) {
			return a == 0 && (b == 1 || (b & 1) == 0) || a >= 2 && (a & 1) == 0 && b == a + 1;
		}

		int in_;
		/** What the game's own walk alone would have drawn, if any of it shows: what that has through itself isn't ours. */
		final Drawn plain = new Drawn();
		boolean walks;
		BeastBody body;

		void frame(BeastPose p, int tick, boolean whole, boolean shown, boolean falling) {
			now.of(b, p);
			String when = label + " t" + tick;
			if (!shown || falling) {
				last = null;
				bendLast = turnLast = null;
				turned[0] = turned[1] = turned[2] = null;
				stepA = stepB = null;
				for (int i = 0; i < 4; i++) {
					glides(i, when);
				}
				return;
			}
			// (what the game's own standing pose has in a wall there isn't ours)
			still.rootX = p.rootX;
			still.rootY = p.rootY;
			still.rootZ = p.rootZ;
			still.yaw = p.yaw;
			stands.of(b, still);
			double deep = 0, side = 0, own = 0, ownDeep = 0;
			for (int n = 2; n < 10; n++) {
				for (int c = 0; c < 8; c++) {
					double[] in = world.inside(now.at[n][c]);
					deep = Math.max(deep, in[0] / PX);
					if (in[1] / PX > side) {
						side = in[1] / PX;
						in_ = n;
					}
					double[] had = world.inside(stands.at[n][c]);
					own = Math.max(own, had[1] / PX);
					ownDeep = Math.max(ownDeep, had[0] / PX);
				}
			}
			for (int c = 0; c < 8; c++) {
				deep = Math.max(deep, world.inside(now.at[0][c])[0] / PX);
				ownDeep = Math.max(ownDeep, world.inside(stands.at[0][c])[0] / PX);
			}
			t.sunk.see(Math.max(0, deep - ownDeep), 0.5, when);
			double wall = Math.max(0, side - own);
			t.wall.see(wall, 0.5, when);
			if (wall > 0.5) {
				t.pairBy.merge("WALL " + (in_ < 2 ? "?" : ((in_ & 1) == 0 ? "upper " : "lower ") + (body.planted((in_ - 2) / 2) ? "planted" : "swinging")), 1, Integer::sum);
			}
			double out = 0;
			for (int i = 0; i < 4; i++) {
				double[] v = {b.build.legAt(i, 0), b.build.legAt(i, 1) - b.build.pivotY(), b.build.legAt(i, 2) - b.build.pivotZ()};
				rotate(p.turn, 0, v);
				double dx = v[0] + p.x - b.build.legAt(i, 0) - p.legX[i], dy = v[1] + p.y + b.build.pivotY() - b.build.legAt(i, 1) - p.legY[i],
					dz = v[2] + p.z + b.build.pivotZ() - b.build.legAt(i, 2) - p.legZ[i];
				out = Math.max(out, Math.sqrt(dx * dx + dy * dy + dz * dz) / PX / (b.build.pixel() * 16));
			}
			t.apart.see(out, 1.0, when);
			if (!whole) {
				return;
			}
			jolts(when);
			double through = 0;
			for (int i = 0; i < 10; i++) {
				for (int j = i + 1; j < 10; j++) {
					// (boxes measured as one round several parts: through each other as it stands, they say nothing of how it moves)
					if (joined(i, j) || clipAtRest[i * 10 + j] > 0 || b.boxes[i] == null || b.boxes[j] == null) {
						continue;
					}
					double o = now.overlap(i, j) - Math.max(Math.max(clipAtRest[i * 10 + j], clipInWalk[i * 10 + j]), walks && i > 1 ? plain.overlap(i, j) : 0);
					int k = i * 10 + j;
					clipFor[k] = o > 0.5 ? clipFor[k] + 1 : 0;
					if (clipFor[k] >= 2 || o > 2) {
						through = Math.max(through, o);
						String pair = NAMES[i] + "/" + NAMES[j];
						t.pairs.merge(pair, Math.rint(o * 10) / 10, Math::max);
						t.pairBy.merge(pair.replaceAll("\\b[fb]([rl])\\.", "$1.") + " " + b.name, 1, Integer::sum);
						if (t.pairs.get(pair) <= o) {
							t.pairAt.put(pair, when);
						}
					}
				}
			}
			t.clip.see(through, 0.5, when);
			double meets = 0;
			for (int hand = 0; hand < 2; hand++) {
				for (int k = 0; k < 4; k++) {
					int i = 2 + hand * 2 + (k & 1), j = 6 + hand * 2 + (k >> 1);
					if (b.boxes[i] != null && b.boxes[j] != null) {
						meets = Math.max(meets, now.overlap(i, j));
					}
				}
			}
			t.meets.see(meets, 0.5, when);
			double[] root = {p.rootX, p.rootY, p.rootZ};
			double low = 99;
			for (int i = 0; i < 4; i++) {
				double[][] at = now.at[3 + i * 2], was = last == null ? null : last[i];
				double near = -1;
				double[] went = null;
				for (int c = 0; c < 8; c++) {
					low = Math.min(low, (at[c][1] - p.rootY) / PX);
					if (was == null) {
						continue;
					}
					double dx = at[c][0] - was[c][0], dz = at[c][2] - was[c][2], d = Math.hypot(dx, dz);
					double over = Math.max(world.over(at[c]), world.over(was[c]));
					if (over < PX) {
						near = near < 0 ? d / PX : Math.min(near, d / PX);
					}
					if (over < 0.51 * PX && (went == null || d < Math.hypot(went[0], went[1]))) {
						went = new double[] {dx, dz, root[0] - rootLast[0], root[2] - rootLast[2]};
					}
				}
				if (near >= 0) {
					t.scrape.see(near, 1, when + " " + NAMES[2 + i * 2].substring(0, 2));
				}
				double speed = went == null ? 0 : Math.hypot(went[2], went[3]);
				if (went == null || !free && !OWN && body.share(i, 1) <= 0 || speed > 0.3 * PX && (went[0] * went[2] + went[1] * went[3]) / speed > 1.25 * speed + 0.5 * PX) {
					glides(i, when);
				} else {
					path.get(i).add(went);
				}
			}
			boolean ground = world.hits(p.rootX, p.rootY - 0.03, p.rootZ, b.rig.width / 2, 0.02);
			if (ground && !free) {
				t.hang.see(low, 2, when);
			}
			if (bendLast != null) {
				for (int i = 0; i < 4; i++) {
					double by = Math.toDegrees(p.bend[i] - bendLast[i]);
					t.flick.see(by * bendStep[i] < 0 ? Math.min(Math.abs(by), Math.abs(bendStep[i])) : 0, 15, when);
					bendStep[i] = by;
					for (int half = 2; half < 4; half++) {
						double d = 0;
						for (int k = 0; k < 3; k++) {
							for (int m = 0; m < 3; m++) {
								d += now.axis[half + i * 2][k][m] * axisLast[half + i * 2][k][m];
							}
						}
						t.turn.see(Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (d - 1) / 2)))), 40, when + " " + NAMES[half + i * 2]);
					}
				}
				double d = 0;
				for (int k = 0; k < 4; k++) {
					d += p.turn[k] * turnLast[16 + k];
				}
				t.turn.see(Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(d)))), 40, when + " trunk");
				double step = now.mid[0][1] - midLast - (free ? 0 : p.rootY - rootLast[1]);
				t.bob.see(step * stepLast < 0 ? Math.min(Math.abs(step), Math.abs(stepLast)) / PX : 0, 0.3, when);
				stepLast = step;
			} else {
				stepLast = 0;
				Arrays.fill(bendStep, 0);
			}
			for (int n = 2; n < 10; n++) {
				for (int k = 0; k < 3; k++) {
					axisLast[n][k] = now.axis[n][k].clone();
				}
			}
			midLast = now.mid[0][1];
			bendLast = p.bend.clone();
			turnLast = Arrays.copyOf(p.legTurn, 20);
			System.arraycopy(p.turn, 0, turnLast, 16, 4);
			rootLast = root;
			last = new double[4][8][];
			for (int i = 0; i < 4; i++) {
				for (int c = 0; c < 8; c++) {
					last[i][c] = now.at[3 + i * 2][c].clone();
				}
			}
		}

		static double angle(double[][] a, double[][] b) {
			double d = 0;
			for (int k = 0; k < 3; k++) {
				for (int m = 0; m < 3; m++) {
					d += a[k][m] * b[k][m];
				}
			}
			return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (d - 1) / 2))));
		}

		/** The turns that are jumps, a tick late: each is judged by the ticks on both sides of it. */
		void jolts(String when) {
			double[][][] is = new double[10][3][];
			for (int n = 0; n < 10; n++) {
				for (int k = 0; k < 3; k++) {
					is[n][k] = now.axis[n][k].clone();
				}
			}
			double[] step = null;
			if (turned[2] != null) {
				step = new double[10];
				for (int n = 0; n < 10; n++) {
					step[n] = b.boxes[n] == null ? 0 : angle(turned[2][n], is[n]);
				}
			}
			for (int n = 0; step != null && stepB != null && n < 10; n++) {
				double by = stepB[n], near = Math.max(stepA == null ? 0 : stepA[n], step[n]), least = Math.min(by, step[n]);
				boolean bad = by > 15 + 2.5 * near || by > 120 || least > 15 && angle(turned[1][n], is[n]) < 0.35 * least;
				t.jolt.see(bad ? by : 0, 15, when + " " + NAMES[n]);
				if (bad) {
					t.jolts.merge(b.name + " " + (n < 2 ? NAMES[n] : (n % 2 == 0 ? "upper " : "lower ") + did[(n - 2) / 2]), 1, Integer::sum);
				}
			}
			for (int i = 0; i < 4; i++) {
				did[i] = (stood[i] ? "down" : "up") + (body.planted(i) ? "-down" : "-up");
				stood[i] = body.planted(i);
			}
			stepA = stepB;
			stepB = step;
			turned[0] = turned[1];
			turned[1] = turned[2];
			turned[2] = is;
		}

		void glides(int i, String when) {
			List<double[]> went = path.get(i);
			int n = went.size();
			if (n == 0) {
				return;
			}
			double[][] at = new double[n + 1][2];
			for (int k = 0; k < n; k++) {
				double[] w = went.get(k);
				boolean leg = (k < 5 || k >= n - 5) && Math.hypot(w[0], w[1]) > 2 * Math.hypot(w[2], w[3]);
				at[k + 1][0] = at[k][0] + (leg ? 0 : w[0]);
				at[k + 1][1] = at[k][1] + (leg ? 0 : w[1]);
			}
			double worst = 0;
			for (int a = 0; a <= n; a++) {
				for (int b = a + 1; b <= Math.min(n, a + 20); b++) {
					worst = Math.max(worst, Math.hypot(at[b][0] - at[a][0], at[b][1] - at[a][1]) / PX);
				}
			}
			t.glide.see(worst, 1, when);
			went.clear();
		}
	}

	/** One case: how the body is shoved and how the game moves it. */
	static final class Case {
		String place = "flat", how = "own";
		double degrees, speed, lift, height = 0.5, along = 0.4;
		double pace, paceTurn, turnBy;
		/** The game turns its body this far (degrees a tick) for so many ticks, as it does one that runs off the other way. */
		double spins;
		int spinsFor;
		int walksAt = 0, ticks = 90, reel, brace, shoveAt = 6;
		double strength = 0.8;
		float[] hurt = new float[4];
		double[] met;
		double[] path;
		/** Where the body was drawn, each tick of a film: x, y, z and its yaw. */
		double[][] film;
		float yaw;
		long seed;
		boolean shove = true;
	}

	/** The game's own walk under the pose, and how much of it a client shows: as BeastClient's Track and the models have them. */
	static final class Walk {
		final Beast b;
		final BeastBody body;
		double x, y, z, speed, speedO, at, walk, walkO, yaw, yawO;
		float weight, weightO;
		int since = 10, reel;
		boolean catching;

		Walk(Beast b, BeastBody body, float yaw) {
			this.b = b;
			this.body = body;
			this.yaw = yawO = yaw;
		}

		void shoved(int ticks) {
			reel = Math.max(reel - since, ticks);
			since = 0;
			catching = true;
		}

		/** The walk it's drawn with (-Dskate=true: the game's own, whose feet slide). */
		final BeastGait gait = Boolean.getBoolean("skate") ? null : new BeastGait();
		double goes;
		boolean went;

		/** Before the body's own tick, which goes to (nx, nz). */
		void gait(double nx, double nz) {
			if (gait == null) {
				body.gait((at + speed) * 0.6662, speed * 0.6662, swings(0) * shown(), swings(2) * shown());
				return;
			}
			if (!went) {
				gait.legs(b.build);
				went = true;
			}
			double real = Math.hypot(nx - x, nz - z);
			goes += (real - goes) * 0.7;
			gait.tick(goes, real);
			body.gait(gait);
		}

		/** How the game's walk, or the one drawn instead, has leg {@code i}: its turn, and how far its joint is up. */
		double turn(int i, double c, double sp, double partial, double shows) {
			up = 0;
			if (gait == null) {
				return -b.build.walks(i, (i == 0 || i == 3 ? 1 : -1) * c * swings(i) * sp);
			}
			double turn = gait.turn(i, partial - 1), share = Math.min(1, sp / Math.max(0.01, shows)); share = body.walksOn() || body.resting() ? Math.max(share, 1 - held) : share;
			up = -gait.lower(i, partial - 1, turn) * share;
			return turn * share;
		}

		double up, held;

		/** How far the game's models swing their legs at a full walk (radians). */
		double swings(int i) {
			return b.name.matches(".*(horse|donkey|mule|camel).*") ? i < 2 ? -0.8 : -0.5 : b.name.equals("ravager") ? 0.4 : b.name.matches("hoglin|zoglin") ? -1.2 : 1.4;
		}

		/** How much of that shows by the time a step is done. */
		double shown() {
			return Math.min(speed, walk + 0.15 * 5);
		}

		/** After the body's own tick. */
		void tick(double nx, double ny, double nz, double yaw) {
			speedO = speed;
			speed += (Math.min(1, 4 * Math.hypot(nx - x, nz - z)) - speed) * 0.4;
			at += speed;
			x = nx;
			y = ny;
			z = nz;
			yawO = this.yaw;
			this.yaw = yaw;
			walkO = walk;
			walk += Math.max(-0.15, Math.min(0.15, (catching && !body.walksOn() ? 0 : Math.min(1, speed)) - walk));
			since++;
			if (body.resting() && since > 10 || since > reel + 80) {
				catching = false;
			}
			weightO = weight;
			weight = Math.max(0, Math.min(1, weight + (catching ? 0.5F : -1 / 6.0F)));
		}

		boolean shows() {
			return (weight > 0 || weightO > 0) && !body.resting();
		}

		boolean whole() {
			return weightO >= 1 && body.share(0) >= 1 && body.share(1) >= 1;
		}

		/** Lays the pose over the walk, in place. */
		void under(BeastPose p, float partial) {
			double w = weightO + (weight - weightO) * partial, all = w * body.share(partial);
			double sp = Math.min(speedO + (speed - speedO) * partial, walkO + (walk - walkO) * partial), c = Math.cos((at - speed * (1 - partial)) * 0.6662);
			p.x *= all;
			p.y *= all;
			p.z *= all;
			mix(p.turn, 0, 0, 1, all);
			mix(p.head, 0, 0, 1, all);
			double game = yawO + (yaw - yawO) * partial;
			p.yaw = (float) (game + Math.IEEEremainder(p.yaw - game, 360) * all);
			for (int i = 0; i < 4; i++) {
				held = w * body.share(i, partial);
				double s = held, turn = turn(i, c, sp, partial, speedO + (speed - speedO) * partial);
				p.legX[i] *= s;
				p.legY[i] = p.legY[i] * s + up * (1 - s);
				p.legZ[i] *= s;
				p.bend[i] *= BeastBody.folds((float) s);
				mix(p.legTurn, i * 4, Math.sin(turn / 2), Math.cos(turn / 2), s);
			}
		}

		void game(BeastPose p, float partial) {
			double sp = Math.min(speedO + (speed - speedO) * partial, walkO + (walk - walkO) * partial), c = Math.cos((at - speed * (1 - partial)) * 0.6662);
			p.yaw = (float) (yawO + (yaw - yawO) * partial);
			for (int i = 0; i < 4; i++) {
				double turn = turn(i, c, sp, partial, speedO + (speed - speedO) * partial);
				p.legY[i] = up;
				p.legTurn[i * 4] = Math.sin(turn / 2);
				p.legTurn[i * 4 + 3] = Math.cos(turn / 2);
			}
		}

		static void mix(double[] q, int o, double x, double w, double share) {
			double[] g = {x, 0, 0, w};
			double d = 0, l = 0;
			for (int k = 0; k < 4; k++) {
				d += g[k] * q[o + k];
			}
			double a = Math.acos(Math.min(1, Math.abs(d))), sn = Math.sin(a), f = a < 1e-6 ? 1 - share : Math.sin((1 - share) * a) / sn, h = a < 1e-6 ? share : Math.sin(share * a) / sn;
			for (int k = 0; k < 4; k++) {
				q[o + k] = g[k] * f + (d < 0 ? -1 : 1) * q[o + k] * h;
				l += q[o + k] * q[o + k];
			}
			for (int k = 0; k < 4; k++) {
				q[o + k] /= Math.sqrt(l);
			}
		}
	}

	interface Make {
		void of(Case c, Random r, int side, double root);
	}

	static List<Beast> all;

	static boolean run(Beast b, Case c, Tally t, String label, StringBuilder dump) {
		Blocks world = world(c.place, Math.max(b.rig.width / 2, 0.45));
		BeastBody body = new BeastBody(b.build, c.seed);
		boolean free = c.how.equals("free"), seen = c.how.equals("seen");
		double half = Math.min(b.rig.width, 1.4) / 2;
		double x = 0, y = 0, z = 0, vx = 0, vy = 0, vz = 0;
		double ex = 0, ey = 0, ez = 0;
		body.place(0, 0, 0, c.yaw);
		if (!free) {
			body.mayFall(false);
		}
		body.hurt(c.hurt[0], c.hurt[1], c.hurt[2], c.hurt[3]);
		double a = Math.toRadians(c.degrees), sx = Math.cos(a) * c.speed, sz = Math.sin(a) * c.speed;
		Watch watch = new Watch(t, b, world, label, free);
		BeastPose p = new BeastPose();
		Walk walk = new Walk(b, body, c.yaw);
		if (c.hurt[0] + c.hurt[1] + c.hurt[2] + c.hurt[3] > 0) {
			walk.weight = walk.weightO = 1;
			walk.shoved(1000);
		}
		watch.body = body;
		float yaw = c.yaw;
		boolean ground = true, fell = false;
		int quiet = 0;
		double pace = c.pace;
		for (int k = 0; k < c.ticks; k++) {
			if (k == c.shoveAt && c.shove) {
				if (c.met != null) {
					body.met(c.met[0], c.met[1], c.met[2], c.met[3]);
				}
				body.shove(sx, c.lift, sz, c.height, c.along);
				if (c.reel > 0) {
					body.stagger(sx, sz, c.strength, c.reel);
				}
				if (c.met != null) {
					walk.weight = walk.weightO = 1;
				}
				walk.shoved(c.reel);
				if (c.path == null) {
					vx += sx;
					vz += sz;
					vy = Math.max(vy, c.lift);
				}
			}
			if (c.brace > 0 && k < c.brace) {
				body.brace(sx, sz, 0.8, 4);
			}
			if (free) {
				body.tickFree(world);
			} else {
				if (c.path != null) {
					int i = Math.max(0, Math.min(c.path.length / 2 - 1, k - c.shoveAt));
					x = ex = c.path[i * 2] * Math.cos(a);
					z = ez = c.path[i * 2] * Math.sin(a);
					y = ey = c.path[i * 2 + 1];
				} else {
					if (pace > 0 && k >= c.walksAt) {
						double w = Math.toRadians(c.yaw + c.paceTurn);
						double grip = ground ? 0.546 : 0.91;
						vx += -Math.sin(w) * pace * (1 - grip);
						vz += Math.cos(w) * pace * (1 - grip);
					}
					double nx = x + vx;
					if (!world.hits(nx, y, z, half, 1)) {
						x = nx;
					} else if (ground && !world.hits(nx, y + 0.6, z, half, 1)) {
						x = nx;
						y += 0.6;
						while (!world.hits(x, y - 0.02, z, half, 1)) {
							y -= 0.02;
						}
						y = Math.rint(y * 50) / 50;
						y = Math.rint(y * 2) / 2;
					} else {
						vx = 0;
					}
					if (!world.hits(x, y, z + vz, half, 1)) {
						z += vz;
					} else {
						vz = 0;
					}
					vy -= 0.08;
					double ny = y + vy;
					if (world.hits(x, ny, z, half, 1)) {
						ground = true;
						double top = -99;
						for (double[] q : world.boxes) {
							if (q[3] > x - half && q[0] < x + half && q[5] > z - half && q[2] < z + half && q[4] <= y + 1e-6) {
								top = Math.max(top, q[4]);
							}
						}
						y = top;
						vy = 0;
					} else {
						ground = false;
						y = ny;
						vy *= 0.98;
					}
					double grip = ground ? 0.546 : 0.91;
					vx *= grip;
					vz *= grip;
					if (seen) {
						// the client goes a third of what is left each tick, told every third
						if (k % 3 == 0) {
							toldX = x;
							toldY = y;
							toldZ = z;
							left = 3;
						}
						if (left > 0) {
							ex += (toldX - ex) / left;
							ey += (toldY - ey) / left;
							ez += (toldZ - ez) / left;
							left--;
						}
					} else {
						ex = x;
						ey = y;
						ez = z;
					}
				}
				if (k >= c.walksAt) {
					yaw += (float) c.turnBy;
					if (k < c.walksAt + c.spinsFor) {
						yaw += (float) c.spins;
					}
				}
				if (c.film != null) {
					double[] f = c.film[Math.min(k, c.film.length - 1)];
					ex = f[0];
					ey = f[1];
					ez = f[2];
					yaw = (float) f[3];
				}
				walk.gait(ex, ez);
				body.tickFollowed(world, ex, ey, ez, yaw);
				walk.tick(ex, ey, ez, yaw);
			}
			boolean falling = body.state() == BalanceBody.State.FALLING;
			fell |= falling;
			boolean shown = free || (OWN ? body.share(1.0F) >= 1.0F && body.share(0.0F) >= 1.0F : walk.shows());
			for (int f = 1; f <= 2; f++) {
				body.sample(f / 2.0F, p);
				if (!free && !OWN) {
					watch.walks = !(body.share(0, f / 2F) >= 1 && body.share(1, f / 2F) >= 1 && body.share(2, f / 2F) >= 1 && body.share(3, f / 2F) >= 1);
					BeastPose game = new BeastPose();
					game.rootX = p.rootX;
					game.rootY = p.rootY;
					game.rootZ = p.rootZ;
					walk.game(game, f / 2.0F);
					watch.plain.of(b, game);
					walk.under(p, f / 2.0F);
				}
				watch.frame(p, k, f == 2, shown, falling);
				if (TRACE.equals(label) && f == 2) {
					System.out.printf(Locale.ROOT, "t%d %s share %.1f root %.3f %.3f %.3f trunk %.2f %.2f %.2f roll %.0f", k, body.state(), body.share(1), p.rootX, p.rootY, p.rootZ, p.x * 16, p.y * 16,
						p.z * 16, Math.toDegrees(2 * p.turn[2]));
					for (int i = 0; i < 4; i++) {
						double low = 99;
						for (double[] q : watch.now.at[3 + i * 2]) {
							low = Math.min(low, q[1]);
						}
						double[] d = {0, -1, 0};
						rotate(p.legTurn, i * 4, d);
						System.out.printf(Locale.ROOT, " | %s%.1f x%.2f %.2f o%.1f f%.0f s%.0f k%.0f", body.planted(i) ? "_" : "^", low * 16, sole(watch.now.at[3 + i * 2], 0), sole(watch.now.at[3 + i * 2], 2), body.share(i, 1), Math.toDegrees(Math.atan2(d[2], -d[1])), Math.toDegrees(Math.atan2(d[0], -d[1])),
							Math.toDegrees(p.bend[i]));
					}
					System.out.println();
				}
				if (dump != null) {
					watch.now.of(b, p);
					dump.append("{\"t\":").append(k + f / 2.0).append(",\"state\":\"").append(body.state()).append("\",\"share\":").append(body.share(f / 2.0F)).append(",\"boxes\":[");
					for (int n = 0; n < 10; n++) {
						dump.append(n == 0 ? "" : ",").append(b.boxes[n] == null ? "null" : Arrays.deepToString(watch.now.at[n]));
					}
					dump.append("]}\n");
				}
			}
			quiet = body.resting() || body.state() == BalanceBody.State.STEADY || body.state() == BalanceBody.State.BRACING ? quiet + 1 : 0;
			if (fell && falling && k > c.shoveAt + 12) {
				break;
			}
		}
		for (int i = 0; i < 4; i++) {
			watch.glides(i, label + " end");
		}
		t.runs++;
		if (fell) {
			t.fell++;
		} else {
			t.stood++;
			if (quiet < 3) {
				t.unsettled++;
				t.odd.add(label);
			}
		}
		return !fell;
	}

	static double sole(double[][] c, int k) {
		return (c[0][k] + c[1][k] + c[4][k] + c[5][k]) / 4;
	}

	/** Judges the pose alone, and only while nothing of the game's walk shows. */
	static final boolean OWN = Boolean.getBoolean("own");
	static final String TRACE = System.getProperty("trace", "");
	static double toldX, toldY, toldZ;
	static int left;
	static Tally sum = new Tally();
	static long base;
	static int rounds;
	static String only = System.getProperty("only", "");

	static Tally group(String name, Make make) {
		Tally t = new Tally();
		if (!name.contains(only)) {
			return t;
		}
		for (Beast b : all) {
			for (int n = 0; n < rounds; n++) {
				for (int side = 0; side < SIDES; side++) {
					long seed = base + name.hashCode() * 31L + n * 1009L + side;
					run(b, make(make, b, side, seed), t, b.name + "/" + name + " " + side + " s" + seed, null);
				}
			}
		}
		report(name, t);
		sum.add(t);
		return t;
	}

	static Case make(Make make, Beast b, int side, long seed) {
		Random r = new Random(seed * 7919L + b.name.hashCode());
		Case c = new Case();
		c.seed = seed;
		c.degrees = side * 360.0 / SIDES + r.nextDouble() * 20 - 10;
		c.yaw = r.nextInt(8) * 45 + r.nextFloat() * 20 - 10;
		c.height = 0.2 + r.nextDouble() * 0.8;
		c.along = r.nextDouble() * 2 - 1;
		toldX = toldY = toldZ = 0;
		left = 0;
		make.of(c, r, side, Math.sqrt(b.build.size()));
		return c;
	}

	static final String[] PLACES = {"flat", "flat", "stair", "slab", "ledge", "wall"};
	/** Powers' shield bash as filmed: dragged along the ground at up to 0.8 blocks a tick, and stopped. */
	static final double[] BASH = {0, 0, 0, 0, 0, 0, 0, 0, .812, .002, 1.623, .004, 1.623, .004, 2.042, .003, 2.46, .001, 2.879, 0, 2.966, 0, 3.053, 0, 3.14, 0, 3.154, 0, 3.168, 0,
		3.182, 0, 3.184, 0, 3.185, 0, 3.186, 0};
	static final Map<String, Make> MAKES = new java.util.LinkedHashMap<>();

	static {
		for (String place : new String[] {"flat", "stair", "slab"}) {
			MAKES.put("free: light shove, " + place, (c, r, side, root) -> {
				c.how = "free";
				c.place = place;
				c.speed = (0.15 + 0.3 * r.nextDouble()) * Math.min(1, root * 1.1);
				c.lift = r.nextInt(3) == 0 ? 0.1 : 0;
			});
		}
		MAKES.put("free: hard blow, flat", (c, r, side, root) -> {
			c.how = "free";
			c.speed = (1.3 + 0.5 * r.nextDouble()) * root;
			c.lift = r.nextInt(2) * 0.2;
		});
		for (String how : new String[] {"own", "seen"}) {
			MAKES.put("follow: light shove, " + how, (c, r, side, root) -> {
				c.how = how;
				c.place = PLACES[r.nextInt(PLACES.length)];
				c.speed = 0.15 + 0.4 * r.nextDouble();
				c.lift = r.nextInt(3) == 0 ? 0.1 : 0;
			});
			MAKES.put("follow: knocked back with a hop, " + how, (c, r, side, root) -> {
				c.how = how;
				c.place = PLACES[r.nextInt(PLACES.length)];
				c.speed = 0.3 + 0.3 * r.nextDouble();
				c.lift = 0.3 + 0.1 * r.nextDouble();
			});
			MAKES.put("follow: walks on after, " + how, (c, r, side, root) -> {
				c.how = how;
				c.speed = 0.2 + 0.3 * r.nextDouble();
				c.pace = 0.05 + 0.15 * r.nextDouble();
				c.walksAt = 10 + r.nextInt(12);
				c.turnBy = r.nextInt(2) * (r.nextDouble() * 4 - 2);
				c.paceTurn = 0;
			});
			MAKES.put("follow: runs off another way, " + how, (c, r, side, root) -> {
				c.how = how;
				c.speed = 0.2 + 0.3 * r.nextDouble();
				c.lift = r.nextInt(2) * 0.36;
				c.pace = 0.12 + 0.1 * r.nextDouble();
				c.walksAt = 10 + r.nextInt(8);
				c.spinsFor = 2 + r.nextInt(2);
				c.spins = (r.nextBoolean() ? 1 : -1) * (15 + 45 * r.nextDouble());
				c.paceTurn = c.spins * c.spinsFor;
			});
			MAKES.put("follow: shoved in mid stride, " + how, (c, r, side, root) -> {
				c.how = how;
				c.speed = 0.2 + 0.3 * r.nextDouble();
				double s = r.nextDouble() * 0.9 - 0.45;
				c.met = new double[] {s, -s, -s, s};
			});
		}
		MAKES.put("follow: dragged at 0.8 a tick, as filmed", (c, r, side, root) -> c.path = BASH);
		MAKES.put("other: reels on the spot", (c, r, side, root) -> {
			c.speed = 0.01;
			c.reel = 16 + r.nextInt(24);
			c.strength = 0.5 + 0.5 * r.nextDouble();
		});
		MAKES.put("other: braces, then is shoved", (c, r, side, root) -> {
			c.brace = 26;
			c.shoveAt = 20;
			c.speed = 0.2 + 0.3 * r.nextDouble();
		});
		MAKES.put("other: stands on three", (c, r, side, root) -> {
			c.hurt[r.nextInt(4)] = 1;
			c.shove = false;
			c.ticks = 60;
		});
		MAKES.put("other: limps along on three", (c, r, side, root) -> {
			c.hurt[r.nextInt(4)] = 1;
			c.shove = false;
			c.how = r.nextBoolean() ? "own" : "seen";
			c.pace = 0.03 + 0.1 * r.nextDouble();
			c.walksAt = 8;
			c.turnBy = r.nextInt(2) * (r.nextDouble() * 3 - 1.5);
		});
		MAKES.put("other: limps along slowly, as filmed", (c, r, side, root) -> {
			c.hurt[r.nextInt(4)] = 1;
			c.shove = false;
			c.pace = 0.05;
			c.walksAt = 8;
		});
		MAKES.put("other: shoved on three", (c, r, side, root) -> {
			c.hurt[r.nextInt(4)] = 1;
			c.shoveAt = 20;
			c.speed = 0.15 + 0.3 * r.nextDouble();
			c.place = PLACES[r.nextInt(PLACES.length)];
		});
	}

	public static void main(String[] args) throws Exception {
		all = beasts();
		if (args[0].equals("film")) {
			// film <body> <file of x y z yaw a tick> <shoved at> <vx> <vz> <reel>
			double[][] film = java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[2])).stream()
				.map(l -> Arrays.stream(l.trim().split(" +")).mapToDouble(Double::parseDouble).toArray()).toArray(double[][]::new);
			for (Beast b : all) {
				if (b.name.equals(args[1])) {
					Case c = new Case();
					c.film = film;
					c.shoveAt = Integer.parseInt(args[3]);
					double vx = Double.parseDouble(args[4]), vz = Double.parseDouble(args[5]);
					c.degrees = Math.toDegrees(Math.atan2(vz, vx));
					c.speed = Math.hypot(vx, vz);
					c.reel = Integer.parseInt(args[6]);
					c.ticks = film.length;
					c.seed = Long.getLong("seed", 1);
					Tally t = new Tally();
					run(b, c, t, b.name + "/film", null);
					report("film of " + b.name, t);
				}
			}
			return;
		}
		if (args[0].equals("dump")) {
			for (Beast b : all) {
				if (b.name.equals(args[1])) {
					StringBuilder s = new StringBuilder();
					for (Map.Entry<String, Make> e : MAKES.entrySet()) {
						if (e.getKey().startsWith(args[2])) {
							run(b, make(e.getValue(), b, Integer.parseInt(args[4]), Long.parseLong(args[3])), new Tally(), b.name + "/dump", s);
							break;
						}
					}
					System.out.print(s);
				}
			}
			return;
		}
		base = args[0].equals("held") ? 900_000_000L + PART * 10_000_000L : 1000L;
		rounds = args.length > 2 ? Integer.parseInt(args[2]) : 2;
		System.out.println("Random shoves are for finding faults; they are not the project's score. " + (args[0].equals("held") ? "Held-back seeds, part " + PART : "Tuning seeds"));
		for (Map.Entry<String, Make> e : MAKES.entrySet()) {
			if (args[1].equals("all") || e.getKey().startsWith(args[1])) {
				group(e.getKey(), e.getValue());
			}
		}
		report("ALL of " + args[1], sum);
		if (args[1].equals("all") || args[1].equals("other")) {
			same();
			cost();
		}
	}

	/** The same calls give the same motion, to the last bit. */
	static void same() {
		boolean same = true;
		for (Beast b : all) {
			long[] had = new long[2];
			for (int k = 0; k < 2; k++) {
				StringBuilder s = new StringBuilder();
				run(b, make(MAKES.get("follow: knocked back with a hop, own"), b, 3, 77), new Tally(), b.name + "/same", s);
				had[k] = s.toString().hashCode() * 31L + s.length();
			}
			same &= had[0] == had[1];
		}
		BeastBody body = new BeastBody(all.get(0).build, 5);
		BeastPose p = new BeastPose();
		body.tickFollowed(world("flat", 1), 0, 0, 0, 30);
		body.sample(0.5F, p);
		System.out.println("SAME TWICE " + (same ? "yes" : "NO") + "; AT REST exactly the standing pose " + (p.isRest() && body.resting() ? "yes" : "NO"));
	}

	static void cost() {
		com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
		Beast b = all.get(3);
		Blocks w = world("flat", 1);
		BeastBody body = new BeastBody(b.build, 9);
		BeastPose p = new BeastPose();
		long bytes = 0, nanos = 0;
		int n = 40000;
		for (int round = 0; round < 3; round++) {
			long b0 = bean.getThreadAllocatedBytes(Thread.currentThread().threadId()), t0 = System.nanoTime();
			double x = 0;
			for (int k = 0; k < n; k++) {
				if (k % 30 == 0) {
					body.shove(0.3, 0, 0.1, 0.5, 0.3);
				}
				x += k % 30 < 8 ? 0.1 : 0;
				if (x > 20) {
					x = 0;
				}
				body.tickFollowed(w, x, 0, 0, 20);
				body.sample(0.5F, p);
			}
			nanos = System.nanoTime() - t0;
			bytes = bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) - b0;
		}
		System.out.printf(Locale.ROOT, "COST %.1f us a tick with a frame, %.2f bytes made a tick%n", nanos / 1000.0 / n, (double) bytes / n);
	}
}
