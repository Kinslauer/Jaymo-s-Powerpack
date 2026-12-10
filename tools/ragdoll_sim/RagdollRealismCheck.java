import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import java.util.Random;

/**
 * Checks how believable Jaymo's Kitchen's ragdolls look once they come to rest, on top of RagdollSimCheck's "does it
 * work" checks: bodies dropped and flung at random onto flat ground and onto rubble (scattered single blocks), then
 * measured for what a player would see as wrong. Run from the repository root (JDK 21+):
 *   javac -d build/ragdoll_sim kitchen/src/main/java/com/jaymoskitchen/ragdoll/{Ragdoll{Rig,Body,World},KeelOver,WallSlump,RigidParts,MeasuredRig,ModelMeasure}.java kitchen/src/main/java/com/jaymoskitchen/ragdoll/physics/*.java tools/ragdoll_sim/*.java
 *   java -cp build/ragdoll_sim RagdollRealismCheck
 * <ul>
 * <li>a hand or foot sunk through the body's own chest or back, and arms or legs passing through each other;</li>
 * <li>the middle of an arm, leg or the torso's edge sunk into a block (only the joints used to be kept out);</li>
 * <li>a body still sliding long after it landed;</li>
 * <li>a body that lost its legs (or arms) propped up on the ones it hasn't got.</li>
 * </ul>
 */
public final class RagdollRealismCheck {
	static int failures;

	static void check(String name, boolean ok, String detail) {
		System.out.println((ok ? "  ok   " : "  FAIL ") + name + (detail.isEmpty() ? "" : "  (" + detail + ")"));
		if (!ok) {
			failures++;
		}
	}

	static String f(double v) {
		return String.format("%.3f", v);
	}

	static RagdollSimCheck.World rubble(long seed) {
		RagdollSimCheck.World w = RagdollSimCheck.ground();
		Random r = new Random(seed);
		for (int i = 0; i < 14; i++) {
			int bx = r.nextInt(7) - 3, bz = r.nextInt(7) - 3;
			w.add(bx, 64, bz, bx + 1, 65, bz + 1);
		}
		return w;
	}

	/** How far (blocks) a point of radius r at (x, y, z) is inside the torso's slab (0 if clear of it). */
	static double inTorso(RagdollBody b, double x, double y, double z, double r) {
		float[] fr = b.frame();
		double[] m = b.middle();
		RagdollRig rig = b.rig;
		double dx = x - m[0], dy = y - m[1], dz = z - m[2];
		double lx = dx * fr[0] + dy * fr[1] + dz * fr[2];
		double ly = dx * fr[3] + dy * fr[4] + dz * fr[5];
		double lz = dx * fr[6] + dy * fr[7] + dz * fr[8];
		double hx = Math.abs(rig.restX[RagdollRig.R_SHOULDER]) * 0.8;
		double hy = (rig.restY[RagdollRig.R_SHOULDER] - rig.restY[RagdollRig.R_HIP]) * 0.5;
		double hz = rig.radius[RagdollRig.CHEST];
		if (Math.abs(lx) >= hx || Math.abs(ly) >= hy) {
			return 0;
		}
		return Math.max(0, hz + r - Math.abs(lz));
	}

	/** The worst a hand or foot (or the middle of its limb) has sunk into the torso. */
	static double worstSelf(RagdollBody b) {
		double worst = 0;
		int[][] limbs = {{RagdollRig.R_SHOULDER, RagdollRig.R_HAND}, {RagdollRig.L_SHOULDER, RagdollRig.L_HAND},
			{RagdollRig.R_HIP, RagdollRig.R_FOOT}, {RagdollRig.L_HIP, RagdollRig.L_FOOT}};
		for (int[] l : limbs) {
			for (double t : new double[] {0.6, 1.0}) {
				double x = b.x[l[0]] + (b.x[l[1]] - b.x[l[0]]) * t, y = b.y[l[0]] + (b.y[l[1]] - b.y[l[0]]) * t,
					z = b.z[l[0]] + (b.z[l[1]] - b.z[l[0]]) * t;
				worst = Math.max(worst, inTorso(b, x, y, z, b.rig.radius[l[1]] * 0.5));
			}
		}
		return worst;
	}

	/** How deep the two limbs' capsules overlap, away from their roots (0 if apart). */
	static double limbOverlap(RagdollBody b, int a0, int a1, int b0, int b1) {
		double worst = 0;
		double r = b.rig.radius[a1] + b.rig.radius[b1];
		for (int i = 4; i <= 10; i++) {
			double s = i / 10.0;
			double ax = b.x[a0] + (b.x[a1] - b.x[a0]) * s, ay = b.y[a0] + (b.y[a1] - b.y[a0]) * s, az = b.z[a0] + (b.z[a1] - b.z[a0]) * s;
			for (int j = 4; j <= 10; j++) {
				double t = j / 10.0;
				double bx = b.x[b0] + (b.x[b1] - b.x[b0]) * t, by = b.y[b0] + (b.y[b1] - b.y[b0]) * t, bz = b.z[b0] + (b.z[b1] - b.z[b0]) * t;
				double d = Math.sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by) + (az - bz) * (az - bz));
				worst = Math.max(worst, r * 0.6 - d);
			}
		}
		return worst;
	}

	static double worstCross(RagdollBody b) {
		return Math.max(limbOverlap(b, RagdollRig.R_HIP, RagdollRig.R_FOOT, RagdollRig.L_HIP, RagdollRig.L_FOOT),
			limbOverlap(b, RagdollRig.R_SHOULDER, RagdollRig.R_HAND, RagdollRig.L_SHOULDER, RagdollRig.L_HAND));
	}

	/** The worst any limb's or torso edge's middle has sunk into a block. */
	static double worstSegment(RagdollBody b, RagdollSimCheck.World w) {
		double worst = 0;
		RagdollRig rig = b.rig;
		for (int s = 0; s < rig.stickA.length; s++) {
			int i = rig.stickA[s], j = rig.stickB[s];
			double r = Math.min(rig.radius[i], rig.radius[j]);
			for (double t : new double[] {0.33, 0.5, 0.67}) {
				worst = Math.max(worst, w.depth(b.x[i] + (b.x[j] - b.x[i]) * t, b.y[i] + (b.y[j] - b.y[i]) * t,
					b.z[i] + (b.z[j] - b.z[i]) * t, (float) r * 0.7));
			}
		}
		return worst;
	}

	static RagdollBody fling(RagdollRig rig, Random r) {
		RagdollBody b = RagdollBody.standing(rig, 0.5, 64.5 + r.nextDouble() * 2, 0.5, r.nextFloat() * 360);
		b.shove((r.nextDouble() - 0.5) * 0.6, r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.6);
		// a blow somewhere on it, so it spins
		int p = r.nextInt(rig.count);
		b.hit(b.x[p], b.y[p], b.z[p], (r.nextDouble() - 0.5) * 0.8, r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.8, 0.35F);
		return b;
	}

	public static void main(String[] args) {
		RagdollRig player = RagdollRig.of(RagdollRig.Shape.HUMANOID, 0.6F, 1.8F);
		int tries = 120;

		System.out.println("Flung bodies come to rest without passing through themselves or the blocks");
		for (boolean rough : new boolean[] {false, true}) {
			Random r = new Random(rough ? 99 : 11);
			double self = 0, cross = 0, seg = 0, sumSelf = 0, sumSeg = 0;
			int badSelf = 0, badSeg = 0, badCross = 0, unsettled = 0;
			long settleSum = 0;
			for (int k = 0; k < tries; k++) {
				RagdollSimCheck.World w = rough ? rubble(k) : RagdollSimCheck.ground();
				RagdollBody b = fling(player, r);
				int t = RagdollSimCheck.run(b, w, 600);
				if (t < 0 || t >= 600) {
					unsettled++;
				} else {
					settleSum += t;
				}
				double s = worstSelf(b), c = worstCross(b), g = worstSegment(b, w);
				self = Math.max(self, s);
				cross = Math.max(cross, c);
				seg = Math.max(seg, g);
				sumSelf += s;
				sumSeg += g;
				badSelf += s > 0.04 ? 1 : 0;
				badCross += c > 0.04 ? 1 : 0;
				badSeg += g > 0.05 ? 1 : 0;
			}
			String where = rough ? "rubble" : "flat ground";
			System.out.println("    " + where + ": hand/foot in torso worst " + f(self) + " mean " + f(sumSelf / tries)
				+ "; limbs crossed worst " + f(cross) + "; limb middle in a block worst " + f(seg) + " mean " + f(sumSeg / tries)
				+ "; settle mean " + (settleSum / Math.max(1, tries - unsettled)) + " ticks");
			check(where + ": no hand or foot sunk through the body", badSelf <= tries / 30, badSelf + "/" + tries);
			check(where + ": arms and legs don't pass through each other", badCross <= tries / 30, badCross + "/" + tries);
			check(where + ": no limb's middle sunk into a block", badSeg <= tries / 30, badSeg + "/" + tries);
			check(where + ": every body settles", unsettled <= tries / 40, unsettled + "/" + tries + " still moving");
		}

		System.out.println("A body that lost parts isn't held up by them");
		{
			int[][] cases = {{CorpseBits.LEGS, 0}, {CorpseBits.ARMS, 1}, {CorpseBits.LEGS | CorpseBits.ARMS, 2}};
			for (int[] c : cases) {
				Random r = new Random(5 + c[1]);
				int propped = 0;
				double worstGap = 0;
				for (int k = 0; k < 40; k++) {
					RagdollSimCheck.World w = RagdollSimCheck.ground();
					RagdollBody b = fling(player, r);
					b.setLost(c[0]);
					RagdollSimCheck.run(b, w, 600);
					// the torso's lowest corner, less its size, over the ground
					double low = Double.MAX_VALUE;
					for (int i = 0; i < 4; i++) {
						low = Math.min(low, b.y[i] - player.radius[i]);
					}
					double gap = low - 64;
					worstGap = Math.max(worstGap, gap);
					propped += gap > 0.12 ? 1 : 0;
				}
				String name = c[0] == CorpseBits.LEGS ? "legless" : c[0] == CorpseBits.ARMS ? "armless" : "limbless";
				check(name + ": the torso lies on the ground", propped <= 2, propped + "/40 held up, worst gap " + f(worstGap));
			}
		}

		System.out.println("An upper body cut off at the waist drops to the ground, not standing on legs it hasn't got");
		{
			RagdollBody b = RagdollBody.standing(player, 0.5, 64, 0.5, 0);
			b.setLost(CorpseBits.LEGS);
			double was = b.middle()[1];
			for (int t = 0; t < 15; t++) {
				b.step(RagdollSimCheck.ground());
			}
			double low = Double.MAX_VALUE;
			for (int i = 0; i < 4; i++) {
				low = Math.min(low, b.y[i] - player.radius[i]);
			}
			check("drops at once", was - b.middle()[1] > 0.4, "middle fell " + f(was - b.middle()[1]) + " in 15 ticks");
			check("its stump on the ground", low < 64.05, "lowest corner " + f(low));
			RagdollSimCheck.run(b, RagdollSimCheck.ground(), 600);
			check("its lost feet left where the skeleton puts them, but nothing it has is in the ground",
				RagdollSimCheck.worstDepth(b, RagdollSimCheck.ground()) >= 0 && b.bottom() > 63.97, "bottom " + f(b.bottom()));
		}

		System.out.println(failures == 0 ? "All good." : failures + " failed.");
		System.exit(failures == 0 ? 0 : 1);
	}

	/** The corpse's part bits, as RagdollBody#setLost takes them (CorpseEntity#PART_*). */
	static final class CorpseBits {
		static final int HEAD = 1, ARMS = 2 | 4, LEGS = 8 | 16;
	}
}
