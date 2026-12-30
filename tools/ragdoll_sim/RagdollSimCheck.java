import com.jaymoskitchen.ragdoll.KeelOver;
import com.jaymoskitchen.ragdoll.MeasuredRig;
import com.jaymoskitchen.ragdoll.ModelMeasure;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollWorld;
import com.jaymoskitchen.ragdoll.WallSlump;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks Jaymo's Kitchen's ragdoll physics on its own, without the game: bodies dropped, flung and laid over edges in
 * a little world of boxes. Run from the repository root (JDK 21+):
 *   javac -d build/ragdoll_sim kitchen/src/main/java/com/jaymoskitchen/ragdoll/{Ragdoll{Rig,Body,World},KeelOver,WallSlump,RigidParts,MeasuredRig,ModelMeasure}.java kitchen/src/main/java/com/jaymoskitchen/ragdoll/physics/*.java tools/ragdoll_sim/RagdollSimCheck.java
 *   java -cp build/ragdoll_sim RagdollSimCheck
 */
public final class RagdollSimCheck {
	static int failures;

	record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
	}

	/** Which way a person's chest faces, up (1) to down (-1): spine (hips to neck) x across (left shoulder to right). */
	static double chestY(RagdollBody b) {
		double sx = b.x[RagdollRig.NECK] - (b.x[RagdollRig.R_HIP] + b.x[RagdollRig.L_HIP]) * 0.5;
		double sy = b.y[RagdollRig.NECK] - (b.y[RagdollRig.R_HIP] + b.y[RagdollRig.L_HIP]) * 0.5;
		double sz = b.z[RagdollRig.NECK] - (b.z[RagdollRig.R_HIP] + b.z[RagdollRig.L_HIP]) * 0.5;
		double ax = b.x[RagdollRig.R_SHOULDER] - b.x[RagdollRig.L_SHOULDER], ay = b.y[RagdollRig.R_SHOULDER] - b.y[RagdollRig.L_SHOULDER];
		double az = b.z[RagdollRig.R_SHOULDER] - b.z[RagdollRig.L_SHOULDER];
		double cx = sy * az - sz * ay, cy = sz * ax - sx * az, cz = sx * ay - sy * ax;
		return cy / Math.max(1.0E-6, Math.sqrt(cx * cx + cy * cy + cz * cz));
	}

	static double sq(double v) {
		return v * v;
	}

	static final class World implements RagdollWorld {
		final List<Box> boxes = new ArrayList<>();
		/** Each box's grip and bounce (absent: an ordinary block's). */
		final java.util.Map<Box, double[]> surfaces = new java.util.HashMap<>();
		double waterBelow = Double.NEGATIVE_INFINITY;
		double[] mover;
		/** A region (min x y z, max x y z) of a soft block (RagdollWorld#medium), and which. */
		double[] soft;
		int softKind;
		/** The water's carry everywhere it is (blocks a second), or null for still water. */
		double[] current;
		/** A block a piston is moving: its box now, and its speed (blocks a tick); moved on each tick by the check. */
		double[] piston;

		World add(double a, double b, double c, double d, double e, double f) {
			boxes.add(new Box(a, b, c, d, e, f));
			return this;
		}

		World surface(double grip, double bounce) {
			surfaces.put(boxes.get(boxes.size() - 1), new double[] {grip, bounce});
			return this;
		}

		@Override
		public void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
			for (Box b : boxes) {
				if (b.maxX > minX && b.minX < maxX && b.maxY > minY && b.minY < maxY && b.maxZ > minZ && b.minZ < maxZ) {
					double[] s = surfaces.get(b);
					if (s != null) {
						out.add(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, s[0], s[1]);
					} else {
						out.add(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
					}
				}
			}
		}

		@Override
		public int medium(double x, double y, double z) {
			return soft != null && x >= soft[0] && x <= soft[3] && y >= soft[1] && y <= soft[4] && z >= soft[2] && z <= soft[5] ? softKind : CLEAR;
		}

		@Override
		public boolean current(double x, double y, double z, double[] out) {
			if (current == null || y >= waterBelow) {
				return false;
			}
			System.arraycopy(current, 0, out, 0, 3);
			return true;
		}

		@Override
		public void pistons(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
			if (piston != null) {
				out.add(piston[0], piston[1], piston[2], piston[3], piston[4], piston[5], piston[6], piston[7], piston[8]);
			}
		}

		@Override
		public void movers(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Boxes out) {
			if (mover != null) {
				out.add(mover[0], mover[1], mover[2], mover[3], mover[4], mover[5], mover[6], mover[7], mover[8]);
			}
		}

		@Override
		public int fluid(double x, double y, double z) {
			return y < waterBelow ? WATER : AIR;
		}

		/** How deep a point of radius r is inside any box (0 if clear). */
		/** How far a point is inside a block, to the nearest face. */
		double inside(double x, double y, double z) {
			double worst = 0;
			for (Box b : boxes) {
				if (x > b.minX && x < b.maxX && y > b.minY && y < b.maxY && z > b.minZ && z < b.maxZ) {
					worst = Math.max(worst, Math.min(Math.min(Math.min(x - b.minX, b.maxX - x), Math.min(y - b.minY, b.maxY - y)),
						Math.min(z - b.minZ, b.maxZ - z)));
				}
			}
			return worst;
		}

		double depth(double x, double y, double z, double r) {
			double worst = 0;
			for (Box b : boxes) {
				double cx = Math.max(b.minX, Math.min(x, b.maxX)), cy = Math.max(b.minY, Math.min(y, b.maxY)),
					cz = Math.max(b.minZ, Math.min(z, b.maxZ));
				double dx = x - cx, dy = y - cy, dz = z - cz;
				double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				boolean inside = x > b.minX && x < b.maxX && y > b.minY && y < b.maxY && z > b.minZ && z < b.maxZ;
				worst = Math.max(worst, inside ? r + 0.5 : r - d);
			}
			return worst;
		}
	}

	static World ground() {
		return new World().add(-50, 63, -50, 50, 64, 50);
	}

	static void check(String name, boolean ok, String detail) {
		System.out.println((ok ? "  ok   " : "  FAIL ") + name + (detail.isEmpty() ? "" : "  (" + detail + ")"));
		if (!ok) {
			failures++;
		}
	}

	static int run(RagdollBody body, World world, int ticks) {
		for (int t = 0; t < ticks; t++) {
			body.step(world);
			if (!body.sane()) {
				return -1;
			}
			if (body.asleep()) {
				return t;
			}
		}
		return ticks;
	}

	static double worstDepth(RagdollBody b, World w) {
		double[] corners = b.solidCorners();
		if (corners != null) {
			// lying as solid parts: how deep any box corner is in a block
			double worst = 0;
			for (int c = 0; c < corners.length; c += 3) {
				worst = Math.max(worst, w.inside(corners[c], corners[c + 1], corners[c + 2]));
			}
			return worst;
		}
		double worst = 0;
		for (int i = 0; i < b.rig.count; i++) {
			worst = Math.max(worst, w.depth(b.x[i], b.y[i], b.z[i], b.rig.radius[i]));
		}
		return worst;
	}

	static double worstStretch(RagdollBody b) {
		double worst = 0;
		RagdollRig r = b.rig;
		for (int s = 0; s < r.stickA.length; s++) {
			int i = r.stickA[s], j = r.stickB[s];
			double dx = b.x[i] - b.x[j], dy = b.y[i] - b.y[j], dz = b.z[i] - b.z[j];
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (bendable(r, i, j)) {
				// a person's arm or leg with an elbow or a knee: shorter as far as an 89-degree bend makes it, never longer
				double len = r.stickLength[s];
				worst = Math.max(worst, Math.max(d - len, len * Math.cos(Math.toRadians(44.5)) - 0.01 - d) / Math.max(len, 0.1));
				continue;
			}
			worst = Math.max(worst, Math.abs(d - r.stickLength[s]) / Math.max(r.stickLength[s], 0.1));
		}
		return worst;
	}

	/** Whether the stick from point i to j runs along a person's arm or leg (shoulder to hand, hip to foot). */
	static boolean bendable(RagdollRig r, int i, int j) {
		if (r.shape != RagdollRig.Shape.HUMANOID) {
			return false;
		}
		int[][] limbs = {{RagdollRig.R_SHOULDER, RagdollRig.R_HAND}, {RagdollRig.L_SHOULDER, RagdollRig.L_HAND}, {RagdollRig.R_HIP, RagdollRig.R_FOOT},
			{RagdollRig.L_HIP, RagdollRig.L_FOOT}};
		for (int[] l : limbs) {
			if (l[0] == i && l[1] == j || l[0] == j && l[1] == i) {
				return true;
			}
		}
		return false;
	}

	static String f(double v) {
		return String.format("%.3f", v);
	}

	/**
	 * A game model part as RigMeasure reads it: pivot and cube in model pixels (y down, facing -Z), turned {@code xRot}
	 * about x; added in the mob's space. Returns its index.
	 */
	static int part(List<ModelMeasure.Part> parts, String name, int parent, float px, float py, float pz, float xRot, float[] at, float[] size) {
		float[] box = null;
		if (at != null) {
			double c = Math.cos(xRot), s = Math.sin(xRot);
			for (int k = 0; k < 8; k++) {
				float x = at[0] + ((k & 1) == 0 ? 0 : size[0]), y = at[1] + ((k & 2) == 0 ? 0 : size[1]), z = at[2] + ((k & 4) == 0 ? 0 : size[2]);
				float ty = (float) (y * c - z * s), tz = (float) (y * s + z * c);
				float mx = (px + x) / 16.0F, my = 1.501F - (py + ty) / 16.0F, mz = -(pz + tz) / 16.0F;
				if (box == null) {
					box = new float[] {mx, my, mz, mx, my, mz};
				}
				box[0] = Math.min(box[0], mx);
				box[1] = Math.min(box[1], my);
				box[2] = Math.min(box[2], mz);
				box[3] = Math.max(box[3], mx);
				box[4] = Math.max(box[4], my);
				box[5] = Math.max(box[5], mz);
			}
		}
		parts.add(new ModelMeasure.Part(name, parent, px / 16.0F, 1.501F - py / 16.0F, -pz / 16.0F, box));
		return parts.size() - 1;
	}

	/** A GeckoLib bone as RigMeasure reads it, already in blocks (pivot, then its box's corners). */
	static int geoPart(List<ModelMeasure.Part> parts, String name, int parent, float px, float py, float pz, float x0, float y0, float z0,
		float x1, float y1, float z1) {
		parts.add(new ModelMeasure.Part(name, parent, px, py, pz, new float[] {x0, y0, z0, x1, y1, z1}));
		return parts.size() - 1;
	}

	public static void main(String[] args) {
		RagdollRig player = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
		RagdollRig cow = RagdollRig.of(RagdollRig.Shape.QUADRUPED, 0.9F, 1.4F);
		RagdollRig chicken = RagdollRig.of(RagdollRig.Shape.BOX, 0.4F, 0.7F);
		RagdollRig giant = RagdollRig.of(RagdollRig.Shape.HUMANOID, 3.6F, 12.0F);

		System.out.println("Standing body collapses where it stood");
		{
			World w = ground();
			RagdollBody b = RagdollBody.standing(player, 0.5, 64, 0.5, 30);
			b.shove(0.05, 0, 0.02);
			int t = run(b, w, 400);
			float[] fr = b.frame();
			check("settles asleep", t >= 0 && t < 400, "ticks " + t);
			check("lies down (torso level)", Math.abs(fr[4]) < 0.35, "up.y " + f(fr[4]));
			// (an arm caught under the trunk is pressed a little into the ground by its weight: under a pixel)
			check("nothing in the ground", worstDepth(b, w) < 0.05, "depth " + f(worstDepth(b, w)));
			check("bones keep length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
			double[] m = b.middle();
			check("stays near where it stood", Math.hypot(m[0] - 0.5, m[2] - 0.5) < 1.6, "moved " + f(Math.hypot(m[0] - 0.5, m[2] - 0.5)));
		}

		System.out.println("Thrown hard against a wall");
		{
			World w = ground().add(3, 64, -5, 4, 70, 5);
			RagdollBody b = RagdollBody.standing(player, 0, 64, 0, -90);
			b.shove(2.0, 0.3, 0);
			double furthest = -9;
			for (int t = 0; t < 300 && b.sane(); t++) {
				b.step(w);
				for (int i = 0; i < player.count; i++) {
					furthest = Math.max(furthest, b.x[i]);
				}
			}
			check("never passes through the wall", furthest < 3.0, "furthest x " + f(furthest));
			check("no blow-up", b.sane(), "");
			check("bones keep length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
		}

		System.out.println("Dropped from 20 blocks");
		{
			World w = ground();
			RagdollBody b = RagdollBody.lying(player, 0, 84, 0, 0, true, 7);
			int t = run(b, w, 600);
			check("lands and settles", t >= 0 && t < 600, "ticks " + t);
			check("lands on top, not through", b.bottom() > 63.9, "bottom " + f(b.bottom()));
			check("nothing in the ground", worstDepth(b, w) < 0.03, "depth " + f(worstDepth(b, w)));
		}

		System.out.println("Laid half over a ledge");
		{
			World w = new World().add(-50, 60, -50, 50, 61, 50).add(-50, 61, -50, 0, 64, 50);
			RagdollBody b = RagdollBody.lying(player, 0.1, 64, 0, -90, true, 3);
			int t = run(b, w, 600);
			check("settles", t >= 0 && t < 600, "ticks " + t);
			check("slides off or drapes over the edge", b.bottom() < 63.5, "bottom " + f(b.bottom()));
			check("nothing in a block", worstDepth(b, w) < 0.05, "depth " + f(worstDepth(b, w)));
		}

		System.out.println("Down a staircase");
		{
			World w = new World().add(-50, 55, -50, 50, 56, 50);
			for (int s = 0; s < 8; s++) {
				w.add(s, 56, -5, s + 1, 64 - s, 5);
			}
			RagdollBody b = RagdollBody.standing(player, 0.5, 64, 0, -90);
			b.shove(0.25, 0, 0);
			run(b, w, 800);
			check("tumbles down some stairs", b.bottom() < 63.5, "bottom " + f(b.bottom()));
			check("nothing in a block", worstDepth(b, w) < 0.05, "depth " + f(worstDepth(b, w)));
			check("bones keep length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
		}

		System.out.println("An arm left standing up from a body lying down falls (Andy's clip: \"the ragdoll arm stayed up\")");
		{
			int up = 0, tries = 0;
			for (int seed = 0; seed < 40; seed++) {
				World w = ground();
				RagdollBody b = RagdollBody.lying(player, 0, 64, 0, seed * 9, seed % 2 == 0, seed);
				int sh = seed % 4 < 2 ? RagdollRig.R_SHOULDER : RagdollRig.L_SHOULDER;
				int hand = sh == RagdollRig.R_SHOULDER ? RagdollRig.R_HAND : RagdollRig.L_HAND;
				double len = Math.sqrt(Math.pow(b.x[hand] - b.x[sh], 2) + Math.pow(b.y[hand] - b.y[sh], 2) + Math.pow(b.z[hand] - b.z[sh], 2));
				// the arm straight up from its shoulder, a hair off plumb
				b.x[hand] = b.px[hand] = b.x[sh] + 0.01 * (seed % 3 - 1);
				b.z[hand] = b.pz[hand] = b.z[sh];
				b.y[hand] = b.py[hand] = b.y[sh] + len;
				run(b, w, 600);
				tries++;
				if (b.y[hand] - b.y[sh] > 0.45 * len) {
					up++;
				}
			}
			check("no arm is left raised once it sleeps", up == 0, up + " of " + tries + " still up");
		}

		System.out.println("Four-legged and small bodies");
		for (RagdollRig rig : new RagdollRig[] {cow, chicken}) {
			World w = ground();
			RagdollBody b = RagdollBody.standing(rig, 0, 64.5, 0, 0);
			b.shove(0.08, 0.1, 0.0);
			int t = run(b, w, 600);
			check(rig.shape + " settles", t >= 0 && t < 600, "ticks " + t);
			check(rig.shape + " nothing in the ground", worstDepth(b, w) < 0.03, "depth " + f(worstDepth(b, w)));
			check(rig.shape + " bones keep length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
		}

		System.out.println("A giant falls");
		{
			World w = ground();
			RagdollBody b = RagdollBody.standing(giant, 0, 64, 0, 0);
			b.shove(0.0, 0, 0.05);
			int t = run(b, w, 800);
			float[] fr = b.frame();
			check("settles", t >= 0 && t < 800, "ticks " + t);
			check("lies down", Math.abs(fr[4]) < 0.35, "up.y " + f(fr[4]));
			check("nothing in the ground", worstDepth(b, w) < 0.05 * Math.max(1.0, giant.height / 1.8), "depth " + f(worstDepth(b, w)));
		}

		System.out.println("Floats in water");
		{
			World w = ground();
			w.waterBelow = 70;
			RagdollBody b = RagdollBody.lying(player, 0, 64, 0, 0, true, 1);
			for (int t = 0; t < 200; t++) {
				b.step(w);
			}
			check("rises toward the surface", b.middle()[1] > 67, "middle y " + f(b.middle()[1]));
		}

		System.out.println("A person floats face down (Visceral pick)");
		for (int seed = 1; seed <= 8; seed++) {
			World w = ground();
			w.waterBelow = 70;
			RagdollBody b = RagdollBody.lying(player, 0, 66, 0, seed * 70, seed % 2 == 0, seed);
			for (int t = 0; t < 600; t++) {
				b.step(w);
			}
			double chest = chestY(b);
			check("lying " + (seed % 2 == 0 ? "face up" : "face down") + " " + seed + ": ends face down", chest < -0.5, "chest y " + f(chest));
		}

		System.out.println("Kicked by a walker");
		{
			World w = ground();
			RagdollBody b = RagdollBody.lying(player, 0, 64, 0, 0, true, 5);
			run(b, w, 300);
			double[] before = b.middle();
			w.mover = new double[] {-0.3, 64, -0.3, 0.3, 65.8, 0.3, 0.2, 0, 0};
			for (int t = 0; t < 8; t++) {
				b.step(w);
			}
			w.mover = null;
			run(b, w, 300);
			double moved = Math.hypot(b.middle()[0] - before[0], b.middle()[2] - before[2]);
			check("moves when kicked", moved > 0.02, "moved " + f(moved));
			check("settles again", b.asleep(), "");
		}

		System.out.println("Asleep wakes when the ground goes");
		{
			World w = ground().add(-5, 64, -5, 5, 65, 5);
			RagdollBody b = RagdollBody.lying(player, 0, 65, 0, 0, true, 9);
			run(b, w, 300);
			double was = b.bottom();
			w.boxes.remove(1);
			for (int t = 0; t < 200; t++) {
				b.step(w);
			}
			check("falls to the new ground", b.bottom() < was - 0.5, "bottom " + f(was) + " -> " + f(b.bottom()));
		}

		System.out.println("Pinned on a butcher table: stays on through settling and chopping (0.5.24)");
		{
			RagdollRig sheep = RagdollRig.of(RagdollRig.Shape.QUADRUPED, 0.9F, 1.3F);
			java.util.Random r = new java.util.Random(1);
			Object[][] cases = {{cow, 2.0}, {sheep, 1.0}, {player, 2.0}, {chicken, 1.0}};
			for (Object[] c : cases) {
				RagdollRig rig = (RagdollRig) c[0];
				double size = (Double) c[1];
				int fell = 0, tries = 0;
				for (int yaw = 0; yaw < 360; yaw += 45) {
					for (int seed = 0; seed < 6; seed++) {
						tries++;
						World w = ground().add(0, 64, 0, size, 65, size);
						RagdollBody b = RagdollBody.lying(rig, size / 2, 65, size / 2, yaw, seed % 2 == 0, seed);
						b.stop();
						b.pin(0, 0, size, size);
						run(b, w, 100);
						for (int chop = 0; chop < 8; chop++) {
							// as CorpseRagdoll.jolt(true): a random part knocked, mostly upward
							int i = r.nextInt(rig.count);
							double a = r.nextDouble() * Math.PI * 2;
							b.hit(b.x[i], b.y[i], b.z[i], Math.cos(a) * 0.048, (0.5 + r.nextDouble() * 0.5) * 0.192, Math.sin(a) * 0.048, 0.35F);
							for (int t = 0; t < 8; t++) {
								b.step(w);
							}
						}
						run(b, w, 200);
						double[] m = b.middle();
						if (m[1] < 64.95 || m[0] < 0 || m[0] > size || m[2] < 0 || m[2] > size) {
							fell++;
						}
					}
				}
				check(rig.shape + " " + rig.width + "x" + rig.height + " on a " + (int) size + "x" + (int) size + " table", fell == 0, fell + "/" + tries + " fell off");
			}
		}

		System.out.println("A deer on a 2x4 table of butcher blocks never ends up inside it (0.5.70)");
		{
			RagdollRig deer = RagdollRig.of(RagdollRig.Shape.QUADRUPED, 0.9F, 1.5F);
			int inside = 0, tries = 0;
			for (int yaw = 0; yaw < 360; yaw += 45) {
				for (int seed = 0; seed < 4; seed++) {
					for (int dir = 0; dir < 4; dir++) {
						tries++;
						World w = ground();
						for (int bx = 0; bx < 2; bx++) {
							for (int bz = 0; bz < 4; bz++) {
								w.add(bx, 64, bz, bx + 1, 65, bz + 1);
							}
						}
						// set down pinned (as tableUnder would: 3 blocks long at most), then dragged off a side by a hind foot
						RagdollBody b = RagdollBody.lying(deer, 1, 65, 2, yaw, seed % 2 == 0, seed);
						b.stop();
						b.pin(0, 1, 2, 4);
						run(b, w, 100);
						int p = RagdollRig.BR_FOOT;
						double hx = b.x[p], hz = b.z[p];
						double dx = dir == 0 ? 1 : dir == 1 ? -1 : 0, dz = dir == 2 ? 1 : dir == 3 ? -1 : 0;
						for (int t = 0; t < 80; t++) {
							hx += dx * 0.06;
							hz += dz * 0.06;
							b.grip(0, p, hx, 64.9, hz);
							b.step(w);
						}
						b.release();
						b.wake();
						run(b, w, 300);
						if (worstDepth(b, w) > 0.15) {
							inside++;
						}
					}
				}
			}
			check("dragged off a pinned table", inside == 0, inside + "/" + tries + " left inside the table");
		}

		System.out.println("A snake goes limp (0.5.47)");
		{
			RagdollRig snake = RagdollRig.of(RagdollRig.Shape.CHAIN, 0.6F, 0.7F);
			// on flat ground, dropped from a little up
			World w = ground();
			RagdollBody b = RagdollBody.lying(snake, 0, 64.3, 0, 30, true, 7);
			int t = run(b, w, 600);
			check("snake settles", t >= 0 && t < 600, "ticks " + t);
			check("snake nothing in the ground", worstDepth(b, w) < 0.03, "depth " + f(worstDepth(b, w)));
			check("snake links keep length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
			double flat = 0;
			for (int i = 0; i < snake.count; i++) {
				flat = Math.max(flat, b.y[i] - 64 - snake.radius[i]);
			}
			check("snake lies flat along the ground", flat < 0.05, "highest " + f(flat));
			// across a one-block step: it bends over the edge, part on top and part down the face and below
			World step = new World().add(-50, 62, -50, 50, 63, 50).add(-50, 63, -50, 50, 64, 0);
			RagdollBody d = RagdollBody.standing(snake, 0, 64, -0.5, 180);
			run(d, step, 600);
			int tip = snake.tailTip();
			check("snake's tail hangs down the step", d.y[tip] < 63.3, "tail tip y " + f(d.y[tip]));
			check("snake's head stays on top", d.y[RagdollRig.TOP_RIGHT] > 63.9, "head y " + f(d.y[RagdollRig.TOP_RIGHT]));
			check("snake nothing in the step", worstDepth(d, step) < 0.03, "depth " + f(worstDepth(d, step)));
			check("snake links keep length on the step", worstStretch(d) < 0.05, "stretch " + f(worstStretch(d)));
			// over a one-block bump: it drapes over it, both ends on the ground either side
			World bump = ground().add(-0.5, 64, -0.5, 0.5, 64.4, 0.5);
			RagdollBody e = RagdollBody.standing(snake, 0, 64.6, 0, 0);
			run(e, bump, 600);
			check("snake drapes over a bump", e.y[RagdollRig.TOP_RIGHT] < 64.3 && e.y[tip] < 64.3,
				"head y " + f(e.y[RagdollRig.TOP_RIGHT]) + ", tail y " + f(e.y[tip]));
			check("snake nothing in the bump", worstDepth(e, bump) < 0.03, "depth " + f(worstDepth(e, bump)));
			// bends: no joint folded tighter than the rig allows
			double worst = 0;
			for (int s = 0; s < snake.strutA.length; s++) {
				int i = snake.strutA[s], j = snake.strutB[s];
				double dx = e.x[i] - e.x[j], dy = e.y[i] - e.y[j], dz = e.z[i] - e.z[j];
				worst = Math.max(worst, snake.strutMin[s] - Math.sqrt(dx * dx + dy * dy + dz * dz));
			}
			check("snake joints bend no further than they can", worst < 0.03, "over by " + f(worst));
		}

		System.out.println("(0.5.53) Let go of while held: falls from the pose it was held in, no snap");
		{
			RagdollRig held = RagdollRig.of(RagdollRig.Shape.CHAIN, 0.6F, 0.7F);
			Object[][] cases = {{"player across the arms", player, false}, {"cow across the arms", cow, false},
				{"chicken across the arms", chicken, false}, {"chicken in one hand", chicken, true},
				{"snake in one hand", held, true}, {"giant across the arms", giant, false}};
			for (Object[] c : cases) {
				RagdollRig rig = (RagdollRig) c[1];
				boolean hand = (Boolean) c[2];
				World w = ground();
				// held so its lowest point is a little off the ground (in the game a snake's tail trails on it)
				RagdollBody probe = RagdollBody.held(rig, 0.5, 100, 0.5, 30.0F, hand, 0.45F, 0.75F);
				double low = Double.MAX_VALUE;
				for (int i = 0; i < rig.count; i++) {
					low = Math.min(low, probe.y[i] - rig.radius[i]);
				}
				double hy = 100 - low + 64.3;
				RagdollBody b = RagdollBody.held(rig, 0.5, hy, 0.5, 30.0F, hand, 0.45F, 0.75F);
				b.setSpeed(0.25, 0.28, 0.1);
				double[] x0 = b.x.clone(), y0 = b.y.clone(), z0 = b.z.clone();
				b.step(w);
				// how far any point moved, against the body's average move: the snap into another pose
				double mx = 0, my = 0, mz = 0;
				for (int i = 0; i < rig.count; i++) {
					mx += b.x[i] - x0[i];
					my += b.y[i] - y0[i];
					mz += b.z[i] - z0[i];
				}
				mx /= rig.count;
				my /= rig.count;
				mz /= rig.count;
				double snap = 0;
				for (int i = 0; i < rig.count; i++) {
					snap = Math.max(snap, Math.sqrt(Math.pow(b.x[i] - x0[i] - mx, 2) + Math.pow(b.y[i] - y0[i] - my, 2)
						+ Math.pow(b.z[i] - z0[i] - mz, 2)));
				}
				String name = c[0].toString();
				check(name + ": no snap on the first tick", snap < 0.03 * Math.max(1.0, rig.height / 1.8), "worst point off " + f(snap));
				check(name + ": starts with bones their length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
				int t = run(b, w, 800);
				check(name + ": lands and settles", t >= 0 && t < 800, "ticks " + t);
				check(name + ": nothing in the ground", worstDepth(b, w) < 0.05, "depth " + f(worstDepth(b, w)));
			}
		}

		System.out.println("Killed by a blow, it falls along it without hopping (Andy: \"popping into the air\")");
		for (Object[] c : new Object[][] {{"player", player}, {"cow", cow}, {"giant", giant}}) {
			RagdollRig rig = (RagdollRig) c[1];
			for (double knock : new double[] {0.24, 0.42}) {
				World w = ground();
				RagdollBody b = RagdollBody.standing(rig, 0, 64, 0, -90);
				// as Corpses#deathBody: the knockback's share and its lift, then a topple at the head along it
				b.setSpeed(knock, 0.05, 0);
				int head = rig.shape == RagdollRig.Shape.HUMANOID ? RagdollRig.HEAD : RagdollRig.SNOUT;
				b.hit(b.x[head], b.y[head], b.z[head], 0.11, 0.0, 0.0, 0.3F);
				double highest = b.bottom(), startMiddle = b.middle()[1], highestMiddle = startMiddle;
				for (int t = 0; t < 20; t++) {
					b.step(w);
					highest = Math.max(highest, b.bottom());
					highestMiddle = Math.max(highestMiddle, b.middle()[1]);
				}
				String name = c[0] + " knocked " + knock;
				check(name + ": starts on the ground, not in it", worstDepth(RagdollBody.standing(rig, 0, 64, 0, -90), w) < 0.001, "");
				// (no more than a pixel, the blow's own small lift: more as tall as it is, a giant's limbs slam down from twelve
				// blocks up)
				if (rig.shape == RagdollRig.Shape.HUMANOID) {
					// (a person's knees buckle as the feet catch: the shins fold up behind, off the ground, while the body falls;
					// what mustn't rise is the body itself)
					check(name + ": never hops", highestMiddle < startMiddle + 0.0625 * Math.max(1.0, rig.height / 1.8),
						"middle up " + f(highestMiddle - startMiddle));
				} else {
					check(name + ": never leaves the ground", highest < 64.0 + 0.0625 * Math.max(1.0, rig.height / 1.8), "bottom up to " + f(highest));
				}
				run(b, w, 800);
				if (rig != giant) {
					// (a body twelve blocks tall has its feet swept and goes over backwards, as it did before)
					check(name + ": lies along the blow", b.middle()[0] > 0.3, "middle x " + f(b.middle()[0]));
				}
			}
		}

		System.out.println("Keeling over off a ledge, it's let go as it tips out over the drop (not held up by a foot)");
		for (Object[] c : new Object[][] {{"cow", cow}, {"player", player}}) {
			RagdollRig rig = (RagdollRig) c[1];
			// a ledge at x = 0.6: the floor at 64 runs to there, then a drop to 58
			World w = new World().add(-50, 63, -50, 0.6, 64, 50).add(-50, 57, -50, 50, 58, 50);
			RagdollBody b = RagdollBody.standing(rig, 0.4, 64, 0, 0);
			KeelOver keel = new KeelOver(rig, 0.4, 64, 0, 0, 1.0, 0.0, 7L);
			int t = 0, air = 0;
			while (keel.steer(b)) {
				b.step(w, 0.0F);
				t++;
				air = b.grounded() || b.nearGround(1.0F) ? 0 : air + 1;
				if (air >= 3) {
					break;
				}
			}
			check(c[0] + ": let go before the keel-over ends", t < keel.ticks(), "ticks " + t + " of " + keel.ticks());
		}

		System.out.println("Dying on its feet, it sways, keels over onto its side, then goes limp (KeelOver)");
		{
			Object[][] cases = {{"cow", cow, 0.0, 0.0}, {"chicken", chicken, 0.0, 0.0}, {"player pushed east", player, 0.2, 0.0},
				{"player any way", player, 0.0, 0.0}, {"giant", giant, 0.0, 0.1},
				{"cube animal", RagdollRig.of(RagdollRig.Shape.BOX, 0.9F, 0.9F), 0.0, 0.0},
				{"wolf", RagdollRig.of(RagdollRig.Shape.QUADRUPED, 0.6F, 0.85F), 0.0, 0.0}};
			for (Object[] c : cases) {
				RagdollRig rig = (RagdollRig) c[1];
				World w = ground();
				RagdollBody b = RagdollBody.standing(rig, 0.5, 64, 0.5, 40);
				KeelOver keel = new KeelOver(rig, 0.5, 64, 0.5, 40, (double) c[2], (double) c[3], 7L);
				double worst = 0, lowest = Double.MAX_VALUE;
				int t = 0, air = 0;
				while (keel.steer(b)) {
					b.step(w, 0.0F);
					t++;
					// (as CorpseRagdoll: three ticks off the ground and the keel-over is given up)
					air = b.grounded() || b.nearGround(1.0F) ? 0 : air + 1;
					if (air >= 3) {
						break;
					}
					worst = Math.max(worst, worstStretch(b));
					lowest = Math.min(lowest, b.bottom());
					if (!b.sane()) {
						break;
					}
				}
				float[] mid = b.frame().clone();
				double[] v = b.speed();
				double handSpeed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
				String name = (String) c[0];
				check(name + ": keels over for its whole time", b.sane() && t == keel.ticks(), "ticks " + t);
				check(name + ": bones keep their length as it sways", worst < 0.08, "stretch " + f(worst));
				check(name + ": stays on the ground", lowest > 63.95, "lowest " + f(lowest));
				int rest = run(b, w, 800);
				float[] fr = b.frame();
				check(name + ": goes limp and settles", rest >= 0 && rest < 800, "ticks " + rest);
				check(name + ": nothing in the ground", worstDepth(b, w) < 0.05 * Math.max(1.0, rig.height / 1.8), "depth " + f(worstDepth(b, w)));
				if (rig.shape == RagdollRig.Shape.HUMANOID) {
					check(name + ": let go of partway over", mid[4] > 0.2 && mid[4] < 0.8, "up y " + f(mid[4]));
					check(name + ": ends up lying down", Math.abs(fr[4]) < 0.5, "up y " + f(fr[4]));
				} else {
					// on its side: its right (or left) points at the sky or the ground. (A four-legged body's physics then
					// rolls it onto its legs; clients keep drawing it on its side, see ClientRagdolls.)
					check(name + ": let go of lying on its side", Math.abs(mid[1]) > 0.95, "right y " + f(mid[1]));
					check(name + ": let go of nearly still", handSpeed < 0.03, "speed " + f(handSpeed));
					if (rig.shape == RagdollRig.Shape.BOX) {
						check(name + ": stays on its side", Math.abs(fr[1]) > 0.95, "right y " + f(fr[1]));
					}
				}
				if ((double) c[2] > 0.0) {
					double[] m = b.middle();
					check(name + ": falls the way it was pushed", m[0] > 0.8, "middle x " + f(m[0]));
				}
			}
		}

		System.out.println("Flung into a wall, slides down it and sits (WallSlump)");
		// name, rig, its speed (sideways, up), how far the wall stands from its feet
		for (Object[] c : new Object[][] {{"player, thrown", player, 0.9, 0.2, 1.1}, {"player, thrown up", player, 0.9, 0.45, 1.1},
			{"player, killed by the wall", player, 0.3, 0.03, 0.5}, {"giant", giant, 0.9, 0.2, 4.1}}) {
			String name = (String) c[0];
			RagdollRig rig = (RagdollRig) c[1];
			// the wall's face at x = 3 + rig width, facing -x; a floor at 64
			double face = (double) c[4];
			World w = ground().add(face, 64, -20, face + 1, 90, 20);
			for (long seed = 0; seed < 6; seed++) {
				RagdollBody b = RagdollBody.standing(rig, 0, 64, 0, -90);
				b.shove((double) c[2], (double) c[3], 0);
				WallSlump slump = null;
				for (int t = 0; t < 200 && slump == null; t++) {
					double[] before = b.speed();
					b.step(w);
					double[] after = b.speed();
					// (CorpseRagdoll's test: the sideways speed lost in one step)
					if (WallSlump.struck(b, before[0] - after[0], before[2] - after[2])) {
						slump = new WallSlump(b, -1, 0, -face, 64, seed);
					}
				}
				check(name + " " + seed + ": strikes the wall", slump != null, "");
				if (slump == null) {
					continue;
				}
				double worst = 0;
				while (slump.steer(b)) {
					b.step(w, 0.0F);
					worst = Math.max(worst, worstStretch(b));
				}
				b.settle();
				// resting against the wall: stepped without gravity (CorpseRagdoll), it stays as it sat
				for (int t = 0; t < 100; t++) {
					b.step(w, 0.0F);
				}
				float[] fr = b.frame();
				// (slumped to one side, the lower hip)
				double hipY = Math.min(b.y[RagdollRig.R_HIP], b.y[RagdollRig.L_HIP]);
				double hipX = (b.x[RagdollRig.R_HIP] + b.x[RagdollRig.L_HIP]) * 0.5;
				double furthest = -99;
				for (int i = 0; i < rig.count; i++) {
					furthest = Math.max(furthest, b.x[i] + rig.radius[i]);
				}
				check(name + " " + seed + ": sits up (torso near upright)", fr[4] > 0.75, "up y " + f(fr[4]));
				check(name + " " + seed + ": faces out of the wall", fr[6] < -0.2, "forward x " + f(fr[6]));
				check(name + " " + seed + ": hips on the floor", hipY - rig.radius[RagdollRig.R_HIP] < 64.1, "hip y " + f(hipY));
				check(name + " " + seed + ": back to the wall", face - furthest < 0.1 && furthest <= face + 0.01, "gap " + f(face - furthest));
				check(name + " " + seed + ": legs out in front", b.x[RagdollRig.R_FOOT] < hipX - rig.height * 0.2
					&& b.x[RagdollRig.L_FOOT] < hipX - rig.height * 0.2, "feet x " + f(b.x[RagdollRig.R_FOOT]) + " " + f(b.x[RagdollRig.L_FOOT]));
				check(name + " " + seed + ": nothing in a block", worstDepth(b, w) < 0.04, "depth " + f(worstDepth(b, w)));
				// (its feet catch on the floor for the first ticks of the turn, tugging at it: the drawn model never stretches)
				check(name + " " + seed + ": bones keep length sliding", worst < 0.12, "stretch " + f(worst));
				check(name + " " + seed + ": at rest", b.asleep(), "");
				// gone through where it sits (looted): it stirs a little and stays sat (WallSlump.Stir, as CorpseRagdoll runs it)
				double[] sx = b.x.clone(), sy = b.y.clone(), sz = b.z.clone();
				WallSlump.Stir stir = new WallSlump.Stir(b, -1, 0);
				int stirTicks = 0;
				while (stir.steer(b)) {
					b.step(w, 0.0F);
					stirTicks++;
				}
				b.settle();
				for (int t = 0; t < 400; t++) {
					b.step(w, 0.0F);
				}
				double most = 0, headMoved = Math.sqrt(sq(b.x[RagdollRig.HEAD] - sx[RagdollRig.HEAD]) + sq(b.y[RagdollRig.HEAD] - sy[RagdollRig.HEAD])
					+ sq(b.z[RagdollRig.HEAD] - sz[RagdollRig.HEAD]));
				for (int i = 0; i < rig.count; i++) {
					most = Math.max(most, Math.sqrt(sq(b.x[i] - sx[i]) + sq(b.y[i] - sy[i]) + sq(b.z[i] - sz[i])));
				}
				double hipsMoved = Math.max(Math.abs(b.y[RagdollRig.R_HIP] - sy[RagdollRig.R_HIP]), Math.abs(b.x[RagdollRig.R_HIP] - sx[RagdollRig.R_HIP]));
				float[] fs = b.frame();
				furthest = -99;
				for (int i = 0; i < rig.count; i++) {
					furthest = Math.max(furthest, b.x[i] + rig.radius[i]);
				}
				check(name + " " + seed + ": looted, stirs where it sits", headMoved > 0.02 && stirTicks > 0, "head moved " + f(headMoved));
				check(name + " " + seed + ": looted, only a little", most < 0.15 * Math.sqrt(rig.height / 1.8), "most moved " + f(most));
				check(name + " " + seed + ": looted, hips stay put", hipsMoved < 0.03 * Math.sqrt(rig.height / 1.8), "hips moved " + f(hipsMoved));
				check(name + " " + seed + ": looted, still sits up", fs[4] > 0.7, "up y " + f(fs[4]));
				check(name + " " + seed + ": looted, back still to the wall", face - furthest < 0.1 && furthest <= face + 0.01, "gap " + f(face - furthest));
				check(name + " " + seed + ": looted, nothing in a block", worstDepth(b, w) < 0.04, "depth " + f(worstDepth(b, w)));
				check(name + " " + seed + ": looted, at rest again", b.asleep(), "");
			}
		}

		System.out.println("A body lying on the floor shoved into a wall stays lying");
		{
			World w = ground().add(1.5, 64, -20, 2.5, 90, 20);
			RagdollBody b = RagdollBody.lying(player, -0.5, 64, 0, -90, true, 3);
			run(b, w, 200);
			b.shove(0.4, 0, 0);
			boolean struck = false;
			for (int t = 0; t < 60; t++) {
				double[] before = b.speed();
				b.step(w);
				double[] after = b.speed();
				struck |= WallSlump.struck(b, before[0] - after[0], before[2] - after[2]);
			}
			check("not taken for a body flung into the wall", !struck, "");
		}

		System.out.println("Measured bodies (Ragdoll Deaths' rigs): fall, lie, are carried and let go like the guessed ones");
		try (java.io.InputStream in = new java.io.FileInputStream("kitchen/src/main/resources/jaymoskitchen/ragdoll/measured_rigs.txt")) {
			MeasuredRig.load(in);
		} catch (java.io.IOException e) {
			check("measured rigs read", false, e.toString());
		}
		Object[][] measured = {{"minecraft:zombie", RagdollRig.Shape.HUMANOID, 0.6F, 1.95F}, {"minecraft:villager", RagdollRig.Shape.HUMANOID, 0.6F, 1.95F},
			{"minecraft:iron_golem", RagdollRig.Shape.HUMANOID, 1.4F, 2.7F}, {"minecraft:enderman", RagdollRig.Shape.HUMANOID, 0.6F, 2.9F},
			{"minecraft:cow", RagdollRig.Shape.QUADRUPED, 0.9F, 1.4F}, {"minecraft:horse", RagdollRig.Shape.QUADRUPED, 1.3964844F, 1.6F},
			{"minecraft:wolf", RagdollRig.Shape.QUADRUPED, 0.6F, 0.85F}, {"minecraft:pig", RagdollRig.Shape.QUADRUPED, 0.9F, 0.9F},
			{"minecraft:zombie#baby", RagdollRig.Shape.HUMANOID, 0.3F, 0.975F}};
		for (Object[] c : measured) {
			String id = (String) c[0];
			RagdollRig.Shape shape = (RagdollRig.Shape) c[1];
			float wd = (Float) c[2], ht = (Float) c[3];
			RagdollRig rig = RagdollRig.of(shape, wd, ht, id);
			check(id + ": built from its measurements", id.equals(rig.measure), "measure " + rig.measure);
			check(id + ": feet on the ground", Math.abs(rig.restY[shape == RagdollRig.Shape.HUMANOID ? RagdollRig.R_FOOT : RagdollRig.FR_FOOT]) < 0.02,
				"foot y " + f(rig.restY[shape == RagdollRig.Shape.HUMANOID ? RagdollRig.R_FOOT : RagdollRig.FR_FOOT]));
			{
				World w = ground();
				RagdollBody b = RagdollBody.standing(rig, 0.5, 64, 0.5, 30);
				check(id + ": stands on the ground, not in it", worstDepth(b, w) < 0.05, "depth " + f(worstDepth(b, w)));
				b.shove(0.05, 0, 0.02);
				int t = run(b, w, 600);
				check(id + ": falls and settles", t >= 0 && t < 600, "ticks " + t);
				check(id + ": lies down", Math.abs(b.frame()[4]) < 0.45, "up.y " + f(b.frame()[4]));
				check(id + ": nothing in the ground", worstDepth(b, w) < 0.05 * Math.max(1.0, ht / 1.8), "depth " + f(worstDepth(b, w)));
				check(id + ": bones keep length", worstStretch(b) < 0.05, "stretch " + f(worstStretch(b)));
				// (within its own length: a body this tall falling flat lands its middle about half its height off)
				check(id + ": stays near where it stood", Math.hypot(b.middle()[0] - 0.5, b.middle()[2] - 0.5) < Math.max(1.6, ht),
					"moved " + f(Math.hypot(b.middle()[0] - 0.5, b.middle()[2] - 0.5)));
			}
			{
				World w = ground();
				RagdollBody b = RagdollBody.lying(rig, 0, 70, 0, 40, true, 3);
				int t = run(b, w, 600);
				check(id + ": dropped, lands and settles", t >= 0 && t < 600 && b.sane(), "ticks " + t);
				check(id + ": dropped, nothing in the ground", worstDepth(b, w) < 0.05 * Math.max(1.0, ht / 1.8), "depth " + f(worstDepth(b, w)));
			}
			{
				World w = ground();
				RagdollBody probe = RagdollBody.held(rig, 0.5, 100, 0.5, 30.0F, false, 0.45F, 0.75F);
				double low = Double.MAX_VALUE;
				for (int i = 0; i < rig.count; i++) {
					low = Math.min(low, probe.y[i] - rig.radius[i]);
				}
				RagdollBody b = RagdollBody.held(rig, 0.5, 100 - low + 64.3, 0.5, 30.0F, false, 0.45F, 0.75F);
				double[] x0 = b.x.clone(), y0 = b.y.clone(), z0 = b.z.clone();
				b.step(w);
				double snap = 0, mx = 0, my = 0, mz = 0;
				for (int i = 0; i < rig.count; i++) {
					mx += (b.x[i] - x0[i]) / rig.count;
					my += (b.y[i] - y0[i]) / rig.count;
					mz += (b.z[i] - z0[i]) / rig.count;
				}
				for (int i = 0; i < rig.count; i++) {
					snap = Math.max(snap, Math.sqrt(Math.pow(b.x[i] - x0[i] - mx, 2) + Math.pow(b.y[i] - y0[i] - my, 2) + Math.pow(b.z[i] - z0[i] - mz, 2)));
				}
				check(id + ": let go from the arms without a snap", snap < 0.03 * Math.max(1.0, ht / 1.8), "worst point off " + f(snap));
			}
		}
		check("no measured body for a mob nobody measured", MeasuredRig.fit("modded:thing", 0.6F, 1.8F, RagdollRig.Shape.HUMANOID) == null, "");
		check("a baby zombie gets the baby's measurements", "minecraft:zombie#baby".equals(MeasuredRig.fit("minecraft:zombie", 0.3F, 0.975F,
			RagdollRig.Shape.HUMANOID)), "");
		check("a cow guessed a person keeps the guess", RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.9F, 1.4F, "minecraft:cow").measure == null, "");

		System.out.println("The fall (Ragdoll Deaths' reflexes and twitches)");
		{
			RagdollRig person = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
			// how far ahead of the shoulders (the way it falls) the hands are as it goes over, with and without reflexes
			double[] ahead = new double[2];
			for (int k = 0; k < 2; k++) {
				RagdollBody.reflexes = k == 0;
				RagdollBody b = RagdollBody.standing(person, 0.5, 64, 0.5, 0);
				b.hit(b.x[RagdollRig.HEAD], b.y[RagdollRig.HEAD], b.z[RagdollRig.HEAD], 0, 0, 0.12, 0.3F);
				World w = ground();
				for (int t = 0; t < 10; t++) {
					b.step(w);
				}
				ahead[k] = (b.z[RagdollRig.R_HAND] + b.z[RagdollRig.L_HAND] - b.z[RagdollRig.R_SHOULDER] - b.z[RagdollRig.L_SHOULDER]) * 0.5;
				run(b, w, 400);
				check("falling on its face (reflexes " + (k == 0) + "): lies down", Math.abs(b.frame()[4]) < 0.35, "up.y " + f(b.frame()[4]));
			}
			RagdollBody.reflexes = true;
			check("falling on its face, the arms go out toward the ground", ahead[0] > ahead[1] + 0.08,
				"hands ahead " + f(ahead[0]) + " (limp " + f(ahead[1]) + ")");
			for (int k = 0; k < 2; k++) {
				boolean dead = k == 0;
				RagdollBody b = RagdollBody.lying(person, 0.5, 64, 0.5, 0, true, 3L);
				b.setDead(dead, 11L);
				World w = ground();
				double most = 0;
				int t = 0;
				for (; t < 200 && !b.asleep(); t++) {
					double[] x0 = b.x.clone(), y0 = b.y.clone(), z0 = b.z.clone();
					b.step(w);
					if (t >= 8) {
						for (int i = 0; i < person.count; i++) {
							most = Math.max(most, Math.sqrt(Math.pow(b.x[i] - x0[i], 2) + Math.pow(b.y[i] - y0[i], 2) + Math.pow(b.z[i] - z0[i], 2)));
						}
					}
				}
				if (dead) {
					check("a dead body twitches once it's down", most > 0.01, "fastest after landing " + f(most));
				} else {
					check("a downed body doesn't twitch", most < 0.005, "fastest after landing " + f(most));
				}
				check((dead ? "dead" : "downed") + ": then lies still", b.asleep(), "ticks " + t);
				check((dead ? "dead" : "downed") + ": nothing in the ground", worstDepth(b, w) < 0.05, "depth " + f(worstDepth(b, w)));
			}
		}

		System.out.println("Knees and elbows (Ragdoll Deaths' split limbs)");
		{
			RagdollRig person = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
			float most = 0, wrong = 0;
			boolean any = false;
			for (int k = 0; k < 6; k++) {
				World w = ground();
				RagdollBody b = RagdollBody.standing(person, 0.5, 64, 0.5, k * 60);
				b.setSpeed(0.3 * Math.cos(k), 0.0, 0.3 * Math.sin(k));
				for (int t = 0; t < 120; t++) {
					b.step(w);
					float[] bends = b.bends();
					if (bends == null) {
						continue;
					}
					any = true;
					for (int i = 0; i < 4; i++) {
						// arms bend forward only (0 to -89 degrees), legs back only (0 to 89)
						float bend = i < 2 ? -bends[i] : bends[i];
						most = Math.max(most, bend);
						wrong = Math.max(wrong, -bend);
					}
				}
			}
			check("a person falling bends its knees and elbows", any && most > 0.3F, "most " + f(Math.toDegrees(most)) + " degrees");
			check("never past 89 degrees", Math.toDegrees(most) <= 89.5, "most " + f(Math.toDegrees(most)));
			check("never the wrong way", wrong <= 0.0F, "worst " + f(Math.toDegrees(wrong)));
			RagdollBody beast = RagdollBody.standing(cow, 0.5, 64, 0.5, 0);
			beast.step(ground());
			check("a four-legged body keeps straight legs", beast.bends() == null, "");
			RagdollBody held = RagdollBody.lying(person, 0.5, 64, 0.5, 0, true, 3L);
			held.grip(0, RagdollRig.NECK, 0.5, 65.5, 0.5);
			held.step(ground());
			check("held in a hand (the point physics), drawn with straight limbs", held.bends() == null, "");
		}

		System.out.println("Held up in the air by a power (Lift, Nadir's Grip)");
		RagdollRig someone = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
		for (RagdollRig rig : new RagdollRig[] {someone, cow}) {
			int point = rig == someone ? RagdollRig.CHEST : RagdollRig.MIDDLE;
			World w = ground();
			RagdollBody b = RagdollBody.standing(rig, 0.5, 64, 0.5, 0);
			double hx = b.x[point], hy = b.y[point], hz = b.z[point], stretch = 0, off = 0;
			boolean sane = true;
			for (int t = 0; t < 300; t++) {
				// up three blocks, then swung from side to side as fast as Lift goes, then held still
				hy += t < 20 ? 0.15 : 0.0;
				hx += t >= 40 && t < 160 ? (t / 20 % 2 == 0 ? 0.7 : -0.7) * 0.5 : 0.0;
				b.grip(0, point, hx, hy, hz);
				b.gripOne();
				b.step(w, 0.022F);
				sane &= b.sane();
				stretch = Math.max(stretch, worstStretch(b));
				off = Math.max(off, Math.hypot(b.x[point] - hx, Math.hypot(b.y[point] - hy, b.z[point] - hz)));
			}
			String who = rig == someone ? "a person" : "a cow";
			check(who + " held up stays whole", sane && stretch < 0.5, "worst stretch " + f(stretch));
			check(who + " hangs from the hold", off < 0.3, "furthest off " + f(off));
			check(who + " is off the ground", b.bottom() > 64.5, "bottom " + f(b.bottom() - 64));
			if (rig == someone) {
				check("its legs hang under it", b.y[RagdollRig.R_FOOT] < b.y[point] - 0.4 && b.y[RagdollRig.L_FOOT] < b.y[point] - 0.4,
					f(b.y[RagdollRig.R_FOOT] - b.y[point]) + ", " + f(b.y[RagdollRig.L_FOOT] - b.y[point]));
			}
			b.release();
			b.wake();
			int fell = 0;
			while (fell < 60 && !b.landed()) {
				b.step(w);
				fell++;
			}
			check(who + " let go falls to the ground", b.landed() && fell > 3 && b.bottom() < 64.3, fell + " ticks");
			int slept = run(b, w, 400);
			check(who + " then lies still", slept >= 0 && slept < 400 && worstDepth(b, w) < 0.1, slept + " ticks, " + f(worstDepth(b, w)) + " deep");
		}

		System.out.println("Bodies measured from their models in play (modded and GeckoLib mobs)");
		{
			// the zombie's game model, as RigMeasure reads it: a measure of the vanilla one the rigs file holds
			List<ModelMeasure.Part> zombie = new ArrayList<>();
			part(zombie, "root", -1, 0, 0, 0, 0, null, null);
			int head = part(zombie, "head", 0, 0, 0, 0, 0, new float[] {-4, -8, -4}, new float[] {8, 8, 8});
			part(zombie, "hat", head, 0, 0, 0, 0, new float[] {-4.5F, -8.5F, -4.5F}, new float[] {9, 9, 9});
			part(zombie, "body", 0, 0, 0, 0, 0, new float[] {-4, 0, -2}, new float[] {8, 12, 4});
			part(zombie, "right_arm", 0, -5, 2, 0, 0, new float[] {-3, -2, -2}, new float[] {4, 12, 4});
			part(zombie, "left_arm", 0, 5, 2, 0, 0, new float[] {-1, -2, -2}, new float[] {4, 12, 4});
			part(zombie, "right_leg", 0, -1.9F, 12, 0, 0, new float[] {-2, 0, -2}, new float[] {4, 12, 4});
			part(zombie, "left_leg", 0, 1.9F, 12, 0, 0, new float[] {-2, 0, -2}, new float[] {4, 12, 4});
			String line = ModelMeasure.measure("modded:zombie", 0.6F, 1.95F, RagdollRig.Shape.HUMANOID, zombie);
			MeasuredRig.learn(line);
			MeasuredRig ours = MeasuredRig.get("modded:zombie"), theirs = MeasuredRig.get("minecraft:zombie");
			check("a person's model measures", ours != null && ours.shape == RagdollRig.Shape.HUMANOID, String.valueOf(line));
			if (ours != null) {
				float off = 0.0F;
				off = Math.max(off, Math.abs(ours.trunk.cy() - theirs.trunk.cy()));
				off = Math.max(off, Math.abs(ours.trunk.hy() - theirs.trunk.hy()));
				off = Math.max(off, Math.abs(ours.head.cy() - theirs.head.cy()));
				off = Math.max(off, Math.abs(ours.head.hx() - theirs.head.hx()));
				off = Math.max(off, Math.abs(ours.neckY - theirs.neckY));
				for (int l = 0; l < 4; l++) {
					off = Math.max(off, Math.abs(ours.limbs[l].px() - theirs.limbs[l].px()));
					off = Math.max(off, Math.abs(ours.limbs[l].py() - theirs.limbs[l].py()));
					off = Math.max(off, Math.abs(ours.limbs[l].reach() - theirs.limbs[l].reach()));
				}
				check("as Ragdoll Deaths measured the zombie (the hat left out)", off < 0.02F, "furthest off " + f(off));
			}
			// the pig's game model: its body modelled lying on its side (turned a quarter about x)
			List<ModelMeasure.Part> pig = new ArrayList<>();
			part(pig, "root", -1, 0, 0, 0, 0, null, null);
			part(pig, "body", 0, 0, 11, 2, (float) (Math.PI / 2), new float[] {-5, -10, -7}, new float[] {10, 16, 8});
			int snout = part(pig, "head", 0, 0, 12, -6, 0, new float[] {-4, -4, -8}, new float[] {8, 8, 8});
			part(pig, "snout", snout, 0, 0, 0, 0, new float[] {-2, 0, -9}, new float[] {4, 3, 1});
			part(pig, "right_hind_leg", 0, -3, 18, 7, 0, new float[] {-2, 0, -2}, new float[] {4, 6, 4});
			part(pig, "left_hind_leg", 0, 3, 18, 7, 0, new float[] {-2, 0, -2}, new float[] {4, 6, 4});
			part(pig, "right_front_leg", 0, -3, 18, -5, 0, new float[] {-2, 0, -2}, new float[] {4, 6, 4});
			part(pig, "left_front_leg", 0, 3, 18, -5, 0, new float[] {-2, 0, -2}, new float[] {4, 6, 4});
			MeasuredRig.learn(ModelMeasure.measure("modded:pig", 0.9F, 0.9F, RagdollRig.Shape.QUADRUPED, pig));
			MeasuredRig hog = MeasuredRig.get("modded:pig"), real = MeasuredRig.get("minecraft:pig");
			float pigOff = hog == null ? 9 : Math.max(Math.abs(hog.trunk.cy() - real.trunk.cy()), Math.max(Math.abs(hog.trunk.hz() - real.trunk.hz()),
				Math.max(Math.abs(hog.limbs[0].pz() - real.limbs[0].pz()), Math.abs(hog.limbs[2].pz() - real.limbs[2].pz()))));
			check("a beast modelled lying measures as Ragdoll Deaths' pig", pigOff < 0.02F, "furthest off " + f(pigOff));
			// a GeckoLib-style beast: capital-letter names, legs inside the body, a shin in each leg, drawn facing -Z
			List<ModelMeasure.Part> geo = new ArrayList<>();
			int body = geoPart(geo, "Body", -1, 0, 0.9F, 0, -0.35F, 0.6F, -0.7F, 0.35F, 1.2F, 0.7F);
			geoPart(geo, "Head", body, 0, 1.1F, -0.7F, -0.25F, 0.9F, -1.2F, 0.25F, 1.4F, -0.7F);
			String[] legs = {"LegFrontRight", "LegFrontLeft", "LegBackRight", "LegBackLeft"};
			for (int l = 0; l < 4; l++) {
				// GeckoLib x is the game's turned round: drawn facing -Z, the right legs are on +X
				float x = (l % 2 == 0 ? 1 : -1) * 0.25F, z = l < 2 ? -0.5F : 0.5F;
				int leg = geoPart(geo, legs[l], body, x, 0.7F, z, x - 0.1F, 0.35F, z - 0.1F, x + 0.1F, 0.7F, z + 0.1F);
				geoPart(geo, legs[l].replace("Leg", "Shin"), leg, x, 0.35F, z, x - 0.08F, 0, z - 0.08F, x + 0.08F, 0.35F, z + 0.08F);
			}
			String beastLine = ModelMeasure.measure("modded:geo_beast", 1.4F, 1.4F, RagdollRig.Shape.QUADRUPED, geo);
			MeasuredRig.learn(beastLine);
			MeasuredRig gb = MeasuredRig.get("modded:geo_beast");
			check("a GeckoLib beast measures", gb != null, String.valueOf(beastLine));
			if (gb != null) {
				check("turned to face +Z: head in front, front legs in front", gb.head.cz() > gb.trunk.cz() && gb.limbs[0].pz() > gb.limbs[2].pz(),
					"head z " + f(gb.head.cz()) + ", front leg z " + f(gb.limbs[0].pz()));
				check("its right legs toward -X", gb.limbs[0].px() < 0 && gb.limbs[2].px() < 0, "front right x " + f(gb.limbs[0].px()));
				check("a leg reaches the ground, shin and all", Math.abs(gb.limbs[0].py() - gb.limbs[0].reach()) < 0.01F, "foot " + f(gb.limbs[0].py() - gb.limbs[0].reach()));
				RagdollRig rig = RagdollRig.of(RagdollRig.Shape.QUADRUPED, 1.4F, 1.4F, "modded:geo_beast");
				RagdollBody b = RagdollBody.standing(rig, 0.5, 64, 0.5, 0);
				World w = ground();
				b.shove(0.1, 0, 0);
				int t = run(b, w, 600);
				check("its body falls and settles", "modded:geo_beast".equals(rig.measure) && t >= 0 && b.sane(), "ticks " + t);
				check("nothing in the ground", worstDepth(b, w) < 0.06, "depth " + f(worstDepth(b, w)));
			}
			// not bodies: a slime's lone cube; a person floating off the ground; six legs
			List<ModelMeasure.Part> lump = new ArrayList<>();
			part(lump, "cube", -1, 0, 24, 0, 0, new float[] {-4, -8, -4}, new float[] {8, 8, 8});
			check("a lump with no parts isn't measured", ModelMeasure.measure("modded:lump", 0.5F, 0.5F, RagdollRig.Shape.QUADRUPED, lump) == null, "");
			List<ModelMeasure.Part> floating = new ArrayList<>();
			for (ModelMeasure.Part p : zombie) {
				float[] b = p.box();
				floating.add(new ModelMeasure.Part(p.name(), p.parent(), p.px(), p.py() + 1.0F, p.pz(),
					b == null ? null : new float[] {b[0], b[1] + 1.0F, b[2], b[3], b[4] + 1.0F, b[5]}));
			}
			check("a model drawn off the ground isn't measured", ModelMeasure.measure("modded:ghost", 0.6F, 1.95F, RagdollRig.Shape.HUMANOID, floating) == null, "");
			List<ModelMeasure.Part> bug = new ArrayList<>(geo);
			bug.add(new ModelMeasure.Part("LegMiddleLeft", 0, 0, 0.7F, 0, new float[] {-0.1F, 0, -0.1F, 0.1F, 0.7F, 0.1F}));
			check("six legs aren't four", ModelMeasure.measure("modded:bug", 1.4F, 1.4F, RagdollRig.Shape.QUADRUPED, bug) == null, "");
			check("a mob measured beforehand isn't measured over", !MeasuredRig.learn(line.replace("modded:zombie", "minecraft:zombie")), "");
			check("names read as words", ModelMeasure.hangsStraight("leftArm") && ModelMeasure.hangsStraight("LegFrontRight")
				&& ModelMeasure.hangsStraight("armR") && !ModelMeasure.hangsStraight("Body") && !ModelMeasure.hangsStraight("tail2"), "");
			MeasuredRig.forgetLearned();
			check("forgotten on leaving", MeasuredRig.get("modded:zombie") == null, "");
		}

		System.out.println("Meeting the world (Ragdoll Deaths' surfaces, holds, currents, pistons, landings)");
		{
			RagdollRig person = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
			// slid along the ground: further on ice
			double[] slid = new double[2];
			for (int s = 0; s < 2; s++) {
				World w = new World().add(-50, 63, -50, 50, 64, 50);
				if (s == 1) {
					w.surface(0.02, 0.0);
				}
				RagdollBody b = RagdollBody.lying(person, 0.5, 64.2, 0.5, 0, true, 7L);
				b.step(w);
				b.shove(0.4, 0, 0);
				run(b, w, 400);
				slid[s] = b.middle()[0] - 0.5;
			}
			check("slides further on ice than on stone", slid[1] > slid[0] * 1.5 && slid[1] > slid[0] + 0.5,
				"stone " + f(slid[0]) + ", ice " + f(slid[1]));
			// dropped from 6 blocks: bounces back up off slime, not off stone
			double[] rose = new double[2];
			for (int s = 0; s < 2; s++) {
				World w = new World().add(-50, 63, -50, 50, 64, 50);
				if (s == 1) {
					w.surface(0.8, 0.8);
				}
				RagdollBody b = RagdollBody.lying(person, 0.5, 70, 0.5, 0, true, 7L);
				boolean landed = false;
				double low = 99, high = 0;
				for (int t = 0; t < 120; t++) {
					b.step(w);
					double y = b.middle()[1];
					if (!landed && y < 64.6) {
						landed = true;
						low = y;
					} else if (landed) {
						low = Math.min(low, y);
						high = Math.max(high, y);
					}
				}
				rose[s] = high - low;
			}
			check("bounces off slime", rose[1] > 0.5 && rose[1] > rose[0] + 0.4, "stone " + f(rose[0]) + ", slime " + f(rose[1]));
			// falling into a cobweb: caught, nearly still
			World web = ground();
			web.soft = new double[] {-1, 66, -1, 2, 69, 2};
			web.softKind = RagdollWorld.WEB;
			RagdollBody caught = RagdollBody.lying(person, 0.5, 70, 0.5, 0, true, 7L);
			for (int t = 0; t < 40; t++) {
				caught.step(web);
			}
			check("caught in a cobweb, held off the ground", caught.middle()[1] > 66.0, "middle " + f(caught.middle()[1]));
			// powder snow two deep: sinks part way, held there
			World snow = ground();
			snow.soft = new double[] {-3, 64, -3, 4, 66, 4};
			snow.softKind = RagdollWorld.POWDER_SNOW;
			RagdollBody sunk = RagdollBody.lying(person, 0.5, 66.4, 0.5, 0, true, 7L);
			for (int t = 0; t < 120; t++) {
				sunk.step(snow);
			}
			check("sinks part way into powder snow, not to the bottom", sunk.middle()[1] < 66.3 && sunk.middle()[1] > 64.4,
				"middle " + f(sunk.middle()[1]));
			// a current carries a floating body along; a soul sand column lifts it
			World river = ground().add(-50, 50, -50, 50, 51, 50);
			river.waterBelow = 63.0;
			river.boxes.remove(0);
			river.current = new double[] {3.2, 0, 0};
			RagdollBody floater = RagdollBody.lying(person, 0.5, 60, 0.5, 0, true, 7L);
			for (int t = 0; t < 60; t++) {
				floater.step(river);
			}
			check("carried along by the current", floater.middle()[0] - 0.5 > 4.0, "moved " + f(floater.middle()[0] - 0.5));
			World column = new World().add(-50, 50, -50, 50, 51, 50);
			column.waterBelow = 63.0;
			column.current = new double[] {0, 14.0, 0};
			RagdollBody lifted = RagdollBody.lying(person, 0.5, 52, 0.5, 0, true, 7L);
			for (int t = 0; t < 30; t++) {
				lifted.step(column);
			}
			check("carried up a soul sand column", lifted.middle()[1] > 58.0, "middle " + f(lifted.middle()[1]));
			// a piston's block moving into it carries it along
			World pushed = ground();
			RagdollBody shoved = RagdollBody.lying(person, 0.5, 64.2, 0.5, 90, true, 7L);
			run(shoved, pushed, 200);
			double start = shoved.middle()[0];
			double minX = shoved.bounds()[0];
			for (int t = 0; t < 2; t++) {
				double front = minX - 0.05 + 0.5 * t;
				pushed.piston = new double[] {front - 1.0, 64, -1, front, 65, 2, 0.5, 0, 0};
				shoved.step(pushed);
			}
			pushed.piston = null;
			for (int t = 0; t < 5; t++) {
				shoved.step(pushed);
			}
			check("a piston's block shoves it along", shoved.middle()[0] - start > 0.6, "moved " + f(shoved.middle()[0] - start));
			// a landing is heard: the trunk thuds; one into water splashes
			World hard = ground();
			RagdollBody dropped = RagdollBody.lying(person, 0.5, 70, 0.5, 0, true, 7L);
			boolean thud = false, heavy = false;
			for (int t = 0; t < 60; t++) {
				dropped.step(hard);
				double[] im = dropped.impacts();
				for (int o = 0; o + 5 < im.length; o += 6) {
					thud |= im[o] == 0;
					heavy |= im[o] == 0 && im[o + 1] == 1;
				}
			}
			check("a body dropped six blocks thuds, the trunk loudest", thud && heavy, "");
			RagdollBody resting = RagdollBody.lying(person, 0.5, 64.15, 0.5, 0, true, 7L);
			int quietThuds = 0;
			for (int t = 0; t < 60; t++) {
				resting.step(hard);
				quietThuds += resting.impacts().length / 6;
			}
			check("one laid down gently makes no sound", quietThuds == 0, quietThuds + " thuds");
			World pool = new World().add(-50, 50, -50, 50, 51, 50);
			pool.waterBelow = 63.0;
			RagdollBody diver = RagdollBody.lying(person, 0.5, 68, 0.5, 0, true, 7L);
			boolean splash = false;
			for (int t = 0; t < 40; t++) {
				diver.step(pool);
				double[] im = diver.impacts();
				for (int o = 0; o + 5 < im.length; o += 6) {
					splash |= im[o] == 1;
				}
			}
			check("one falling into water splashes", splash, "");
			// Andy's "keep the blast throws": BlastThrows' killing throw (58 blocks a second at the blast falling to 4 at
			// twice its radius, as closeness to the power 1.6, outward and up), with no walls about, for a creeper's (radius 3)
			double[] went = new double[2];
			for (int s = 0; s < 2; s++) {
				World open = new World().add(-200, 63, -200, 200, 64, 200);
				RagdollBody b = RagdollBody.standing(person, 0.5, 64, 0.5, 0);
				double cx = s == 0 ? -0.3 : 0.5 - 3.0, cy = 64.3, cz = 0.5, reach = 6.0;
				for (int i = 0; i < person.count; i++) {
					double dx = b.x[i] - cx, dy = b.y[i] - cy, dz = b.z[i] - cz;
					double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
					double closeness = Math.max(0, 1 - d / reach);
					double speed = 4.0 + 54.0 * Math.pow(closeness, 1.6);
					dx /= d;
					dy = dy / d + 0.55;
					dz /= d;
					double way = Math.sqrt(dx * dx + dy * dy + dz * dz);
					b.shovePoint(i, dx * speed / way / 20, dy * speed / way / 20, dz * speed / way / 20);
				}
				run(b, open, 900);
				went[s] = Math.hypot(b.middle()[0] - 0.5, b.middle()[2] - 0.5);
			}
			check("a blast at its feet throws a body far (Ragdoll Deaths: about 35 blocks)", went[0] > 28 && went[0] < 45, "went " + f(went[0]));
			check("one at the blast's radius goes 10 to 15", went[1] > 7 && went[1] < 18, "went " + f(went[1]));
		}

		System.out.println("Thrown onto a step: a knocked-down mob stands where its torso lies (MobRagdolls#write, getUp)");
		{
			// a husk knocked up and back at a one-block step: wherever it lands, the ground under its middle is within
			// a lift (MobRagdolls.STAND_LIFT, 0.6) over its torso's underside, where MobRagdolls#standY looks for the
			// floor it stands on, even when its legs hang down the step's side (from them the step's top is out of reach)
			RagdollRig husk = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.95F);
			double worstTorso = 0, worstWhole = 0;
			int landings = 0;
			for (double sx = 0.6; sx <= 3.6; sx += 0.15) {
				for (float yaw : new float[] {-90, 90}) {
					World w = ground().add(sx, 64, -50, 60, 65, 50);
					RagdollBody b = RagdollBody.standing(husk, 0, 64, 0, yaw);
					b.setSpeed(0.25, 0.35, 0);
					for (int t = 0; t < 140 && b.sane(); t++) {
						b.step(w);
						if (t >= 30 && b.asleep()) {
							break;
						}
					}
					double under = b.middle()[0] >= sx ? 65 : 64;
					worstTorso = Math.max(worstTorso, under - b.torsoBottom());
					worstWhole = Math.max(worstWhole, under - b.bottom());
					landings++;
				}
			}
			check("torso's underside within a lift of the ground under it", worstTorso < 0.6,
				"worst " + f(worstTorso) + " over " + landings + " landings; lowest limb's worst " + f(worstWhole));
		}

		System.out.println("Held out at arm's length, swung round fast and heaved (Andy 2026-12-26: ragdolls fly all over)");
		{
			// held out two blocks ahead (hold-scroll) or dragged at your side, walked, turned half round in two ticks, let go
			// with a heave: the hand moves no faster than RagdollBody#HAND_SPEED, and what's let go keeps little of a swing
			double worstPeak = 0, worstWent = 0;
			for (RagdollRig rig : new RagdollRig[] {cow, player}) {
				int grip = rig == cow ? RagdollRig.BR_FOOT : RagdollRig.R_FOOT;
				for (boolean heldOut : new boolean[] {false, true}) {
					for (long seed = 1; seed <= 6; seed++) {
						World w = ground();
						RagdollBody b = RagdollBody.lying(rig, 0, 64, 0, 40, true, seed);
						b.setDead(true, seed);
						run(b, w, 400);
						double plx = b.x[grip] - 1.0, plz = b.z[grip], yaw = 0;
						for (int t = 0; t < 62; t++) {
							if (t < 60) {
								plx += 0.2;
							} else {
								yaw += Math.PI / 2;
							}
							double ax = Math.cos(yaw), az = Math.sin(yaw);
							if (heldOut) {
								b.swing(0, grip, plx + ax * 2.0, 65.1, plz + az * 2.0);
							} else {
								b.swing(0, grip, plx - ax * 0.3 + az * 0.35, 64.9, plz - az * 0.3 - ax * 0.35);
							}
							b.step(w);
						}
						double[] from = b.middle();
						b.release();
						b.setSpeed(0.4, 0.2, 0.0);
						double peak = 0;
						for (int t = 0; t < 300; t++) {
							b.step(w);
							peak = Math.max(peak, b.bottom() - 64);
						}
						double[] to = b.middle();
						worstPeak = Math.max(worstPeak, peak);
						worstWent = Math.max(worstWent, Math.hypot(to[0] - from[0], to[2] - from[2]));
					}
				}
			}
			check("never flung up high", worstPeak < 1.0, "highest " + f(worstPeak));
			check("lands within a few blocks", worstWent < 5.0, "furthest " + f(worstWent));
		}

		System.out.println("Dies lying (finished while downed, or flat): slumps and settles by itself");
		{
			// RagdollBody#slump: each body lies its own way, where it died, settled and nothing in the ground
			for (RagdollRig rig : new RagdollRig[] {cow, player}) {
				double[][] poses = new double[6][];
				double worstMoved = 0, worstDepth = 0;
				int slowest = 0;
				boolean sane = true;
				for (int s = 0; s < 6; s++) {
					World w = ground();
					RagdollBody b = RagdollBody.lying(rig, 0.5, 64, 0.5, 30, s % 2 == 0, s + 1).slump(s * 7919L + 1);
					b.setDead(true, s + 1);
					double[] from = b.middle();
					int t = run(b, w, 600);
					sane &= t >= 0;
					slowest = Math.max(slowest, t < 0 ? 600 : t);
					double[] to = b.middle();
					worstMoved = Math.max(worstMoved, Math.hypot(to[0] - from[0], to[2] - from[2]));
					worstDepth = Math.max(worstDepth, worstDepth(b, w));
					float[] fr = b.frame();
					double[] rel = new double[rig.count * 3];
					for (int i = 0; i < rig.count; i++) {
						double dx = b.x[i] - to[0], dy = b.y[i] - to[1], dz = b.z[i] - to[2];
						rel[i * 3] = dx * fr[0] + dy * fr[1] + dz * fr[2];
						rel[i * 3 + 1] = dx * fr[3] + dy * fr[4] + dz * fr[5];
						rel[i * 3 + 2] = dx * fr[6] + dy * fr[7] + dz * fr[8];
					}
					poses[s] = rel;
				}
				double spread = 0;
				int pairs = 0;
				for (int i = 0; i < poses.length; i++) {
					for (int j = i + 1; j < poses.length; j++) {
						double d = 0;
						for (int k = 0; k < poses[i].length; k += 3) {
							d += Math.sqrt(Math.pow(poses[i][k] - poses[j][k], 2) + Math.pow(poses[i][k + 1] - poses[j][k + 1], 2)
								+ Math.pow(poses[i][k + 2] - poses[j][k + 2], 2));
						}
						spread += d / (poses[i].length / 3);
						pairs++;
					}
				}
				String who = rig == cow ? "cow" : "person";
				check(who + ": settles, nothing blows up", sane && slowest < 600, "slowest " + slowest + " ticks");
				check(who + ": stays where it died", worstMoved < 0.4, "moved " + f(worstMoved));
				check(who + ": nothing in the ground", worstDepth < 0.05, "depth " + f(worstDepth));
				check(who + ": not all laid out alike", spread / pairs > 0.05, "pose spread " + f(spread / pairs));
			}
		}

		System.out.println("No body dances: dropped on flat ground, steps and rough ground, whole or missing a part, each lies still");
		{
			// Andy (2026-12-27): a dead horse turned round on the spot for ever (PhysicsWorld#prepareJoint's swing stop)
			for (Object[] c : measured) {
				RagdollRig rig = RagdollRig.of((RagdollRig.Shape) c[1], (Float) c[2], (Float) c[3], (String) c[0]);
				int restless = 0, slow = 0, dropped = 0;
				double mostTurned = 0, leapt = 0;
				for (int s = 0; s < 90; s++) {
					java.util.Random r = new java.util.Random(s * 7919L + 13);
					World w = new World();
					int kind = s % 3;
					if (kind == 0) {
						w = ground();
					} else {
						for (int x = -16; x <= 16; x++) {
							for (int z = -16; z <= 16; z++) {
								w.add(x, 60, z, x + 1, 64 + (kind == 1 ? Math.floorMod(x, 3) * 0.5 : r.nextInt(4) == 0 ? 1.0 : 0.0), z + 1);
							}
						}
					}
					double y = kind == 0 ? 64.0 : 65.1;
					float yaw = r.nextFloat() * 360.0F;
					RagdollBody b = s % 2 == 0 ? RagdollBody.held(rig, 0.5, y + 1.0, 0.5, yaw, r.nextBoolean(), 0.45F, 0.75F)
						: RagdollBody.standing(rig, 0.5, y, 0.5, yaw);
					if (s % 4 >= 2) {
						b.setLost(1 << r.nextInt(5));
					}
					b.setDead(true, s);
					double hard = r.nextDouble() * 0.5;
					b.shove((r.nextDouble() - 0.5) * hard * 2.0, r.nextDouble() * hard * 0.6, (r.nextDouble() - 0.5) * hard * 2.0);
					double turned = 0;
					float last = b.yaw();
					int t = 0;
					int torn = 5 + r.nextInt(40), tornPart = 1 << r.nextInt(5);
					for (; t < 600 && !b.asleep(); t++) {
						if (t == torn && s % 4 == 1) {
							// (a limb torn off as it falls or lies)
							b.setLost(tornPart);
						}
						double[] was = b.middle();
						b.step(w);
						double[] now = b.middle();
						leapt = Math.max(leapt, Math.hypot(now[0] - was[0], Math.hypot(now[1] - was[1], now[2] - was[2])));
						double d = b.yaw() - last;
						if (t > 100) {
							turned += d - 360.0 * Math.rint(d / 360.0);
						}
						last = b.yaw();
					}
					dropped++;
					restless += b.asleep() ? 0 : 1;
					slow += t > 260 ? 1 : 0;
					mostTurned = Math.max(mostTurned, Math.abs(turned));
				}
				check(c[0] + ": every one lies still", restless == 0, restless + " of " + dropped + " never did");
				check(c[0] + ": nearly all within 13 seconds", slow <= dropped / 20, slow + " slower");
				check(c[0] + ": none leaps away as a limb comes off", leapt < 3.0, "most " + f(leapt) + " blocks in a tick");
				check(c[0] + ": none turns round and round", mostTurned < 1080.0, "most " + f(mostTurned) + " degrees");
			}
		}

		System.out.println(failures == 0 ? "All good." : failures + " failed.");
		System.exit(failures == 0 ? 0 : 1);
	}
}
