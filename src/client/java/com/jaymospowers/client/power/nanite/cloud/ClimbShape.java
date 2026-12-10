package com.jaymospowers.client.power.nanite.cloud;

import java.util.Arrays;
import java.util.SplittableRandom;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.client.power.nanite.look.ClimbLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The wall climber: the body's own cubes, flowed onto the wall as one mound of living goo, with the
 * arms and legs stretched out into four limbs that grip the wall and let go again as you move.
 *
 * Nothing is added. The head and chest become the mound (a few of its rim cubes curl out as short
 * feelers), each arm and leg becomes the limb on its side (arms reach up, legs reach down), and the
 * hands and feet end up in the pads that grip. The limbs move in diagonal pairs: a pair whose grip
 * falls too far behind lets go, lifts off the wall and slaps down ahead, so climbing looks like
 * something slimy crawling up it.
 *
 * Shape space here: x = the body's left (along the wall), y = up, z = toward the wall, origin at the feet.
 */
final class ClimbShape implements LiveShape {
	private static final float GOLDEN = 2.3999632F;
	private static final int LIMBS = 4;
	private static final int FEELERS = 4;
	/** Limbs: 0 left arm (up and left), 1 right arm (up and right), 2 left leg (down and left), 3 right leg. */
	private static final float[] ROOT_ANGLE = {0.78F, Mth.PI - 0.78F, -0.85F, -Mth.PI + 0.85F};
	/** Where each limb's pad rests on the wall, from the middle of the mound (left, up; blocks). */
	private static final float[] REST_X = {0.66F, -0.66F, 0.52F, -0.52F};
	private static final float[] REST_Y = {0.62F, 0.62F, -0.66F, -0.66F};
	/** Small differences, so the limbs don't all let go at the same moment. */
	private static final float[] REGRIP = {0.50F, 0.44F, 0.46F, 0.52F};
	/** Which diagonal pair each limb moves with. */
	private static final int[] PAIR = {0, 1, 1, 0};
	/** Feelers curl out between the limbs: left, up, right, down. */
	private static final float[] FEELER_ANGLE = {0.0F, Mth.HALF_PI, Mth.PI, -Mth.HALF_PI};

	/** The middle of the mound, above the feet. */
	private static final float MASS_Y = 0.98F;
	private static final float HALF_WIDTH = 0.50F;
	private static final float HALF_HEIGHT = 0.46F;
	/** How far the mound stands out from the wall. */
	private static final float BULGE = 0.24F;
	/** The inner layer of the mound, as a share of the outer one's size. */
	private static final float INNER = 0.74F;
	/** Of the mound's outer cubes near a feeler's spot on the rim, the share that curls out into it. */
	private static final float FEELER_SHARE = 0.4F;
	/** A limb's last cubes (its hand or foot) make its pad. */
	private static final float PAD_SHARE = 0.24F;
	private static final float PAD_RADIUS = 0.12F;
	private static final float BALL_RADIUS = 0.055F;
	/** Limb thickness at the mound and at the pad. */
	private static final float ROOT_RADIUS = 0.085F;
	private static final float TIP_RADIUS = 0.04F;
	/** A limb this long keeps its normal thickness; longer ones thin out, shorter ones thicken (the cubes are the same). */
	private static final float LIMB_LENGTH = 0.55F;
	/** How far ahead, the way you're moving, a new grip lands (more when moving fast). */
	private static final float LEAD = 0.24F;
	private static final float REACH_TIME = 0.17F;

	/** Body parts, by where a cube sat on the body (blocks): legs below the hips, arms out past the chest. */
	private static final float HIPS = 0.75F;
	private static final float CHEST_HALF_WIDTH = 0.255F;

	private static final byte HIDDEN = -2;
	private static final byte MASS = -1;
	/** Limbs are 0 to 3; feelers start here. */
	private static final byte FEELER = 4;

	private final int n;
	/** {@link #MASS}, a limb (0 to 3), a feeler ({@link #FEELER} and up), or {@link #HIDDEN} (a cube that can't be seen). */
	private final byte[] role;
	/** Mound: angle around its middle. Limb or feeler: how far along (0 where it starts, 1 at its end); pad: how far out. */
	private final float[] p1;
	/** Mound: how far out from its middle (0 to 1). Limb or feeler: angle around it. */
	private final float[] p2;
	/** Mound: which layer (1 outside, {@link #INNER} inside). Limb: 0 along it, 1 in the pad. */
	private final float[] p3;
	private final float[] phase;

	/** Each pad's grip on the wall (world). */
	private final double[] anchor = new double[LIMBS * 3];
	/** Where a reaching pad left from (world). */
	private final double[] from = new double[LIMBS * 3];
	/** When the current reach started; NaN while gripping. */
	private final float[] reachAt = new float[LIMBS];
	/** When the pad last landed (it spreads flat over a moment). */
	private final float[] landedAt = new float[LIMBS];
	private boolean anchored;
	private double lastX = Double.NaN;
	private double lastY;
	private double lastZ;
	private float lastTime = Float.NaN;
	/** How fast you're moving along the wall, smoothed (blocks per second): to your left, and up. */
	private float moveLeft;
	private float moveUp;
	private float wallDistance = 0.34F;
	private final SplittableRandom random = new SplittableRandom(77L);

	private ClimbShape(final int n) {
		this.n = n;
		this.role = new byte[n];
		this.p1 = new float[n];
		this.p2 = new float[n];
		this.p3 = new float[n];
		this.phase = new float[n];
		Arrays.fill(this.reachAt, Float.NaN);
		Arrays.fill(this.landedAt, -10.0F);
	}

	/**
	 * Hands out the parts: each cube's place on the body (positions relative to the feet, the body turned
	 * {@code bodyYaw} degrees) decides whether it joins the mound or a limb, and where in it.
	 */
	static ClimbShape of(final int n, final float[] pos, final float[] phase, final byte[] priority, final float bodyYaw) {
		final ClimbShape shape = new ClimbShape(n);
		final float yaw = bodyYaw * Mth.DEG_TO_RAD;
		final float leftX = Mth.cos(yaw);
		final float leftZ = Mth.sin(yaw);
		final int[] count = new int[LIMBS + 1];
		for (int i = 0; i < n; i++) {
			shape.phase[i] = phase[i];
			if (priority[i] <= 0) {
				shape.role[i] = HIDDEN; // can't be seen anyway (an empty spot of the skin's outer layer)
				continue;
			}
			final float x = pos[i * 3] * leftX + pos[i * 3 + 2] * leftZ;
			final float y = pos[i * 3 + 1];
			final int limb;
			if (y < HIPS) {
				limb = x > 0.0F ? 2 : 3;
			} else if (Math.abs(x) > CHEST_HALF_WIDTH && y < 1.55F) {
				limb = x > 0.0F ? 0 : 1;
			} else {
				limb = MASS;
			}
			shape.role[i] = (byte) limb;
			count[limb + 1]++;
		}

		// Each part's cubes from top to bottom: high parts of the body go to high parts of the mound,
		// and along a limb from where it joins (shoulder, hip) out to its end (hand, foot).
		final Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) {
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Float.compare(pos[b * 3 + 1], pos[a * 3 + 1]));

		// the mound: two layers of spots spread evenly over it (a sunflower pattern), highest first
		final int massCount = count[0];
		final int outer = (int) Math.ceil(massCount * 0.62);
		final float[][] spots = new float[massCount][];
		for (int k = 0; k < massCount; k++) {
			final boolean inside = k >= outer;
			final int index = inside ? k - outer : k;
			final int total = inside ? massCount - outer : outer;
			final float radius = (float) Math.sqrt((index + 0.5) / Math.max(1, total));
			final float angle = index * GOLDEN + (inside ? 0.7F : 0.0F);
			final float layer = inside ? INNER : 1.0F;
			spots[k] = new float[] {angle, radius, layer, radius * Mth.sin(angle) * layer};
		}
		Arrays.sort(spots, (a, b) -> Float.compare(b[3], a[3]));

		final int[] seen = new int[LIMBS + 1];
		for (final int i : order) {
			final int limb = shape.role[i];
			if (limb == HIDDEN) {
				continue;
			}
			final int rank = seen[limb + 1]++;
			if (limb == MASS) {
				final float[] spot = spots[rank];
				shape.p1[i] = spot[0];
				shape.p2[i] = spot[1];
				shape.p3[i] = spot[2];
			} else {
				final int total = count[limb + 1];
				final float f = total <= 1 ? 0.0F : (float) rank / (total - 1);
				shape.p2[i] = rank * GOLDEN;
				if (f > 1.0F - PAD_SHARE) {
					shape.p1[i] = (f - (1.0F - PAD_SHARE)) / PAD_SHARE;
					shape.p3[i] = 1.0F;
				} else {
					shape.p1[i] = f / (1.0F - PAD_SHARE);
					shape.p3[i] = 0.0F;
				}
			}
		}

		// feelers: some of the mound's rim cubes near each feeler's direction curl out from there
		for (int f = 0; f < FEELERS; f++) {
			final float want = FEELER_ANGLE[f];
			int members = 0;
			for (int i = 0; i < n; i++) {
				if (onRimNear(shape, i, want)) {
					members++;
				}
			}
			final int take = Math.round(members * FEELER_SHARE);
			int taken = 0;
			for (int i = 0; i < n && taken < take; i++) {
				if (onRimNear(shape, i, want) && (members <= take || shape.random.nextDouble() < (double) take / members)) {
					shape.role[i] = (byte) (FEELER + f);
					shape.p1[i] = take <= 1 ? 0.0F : (float) taken / (take - 1);
					shape.p2[i] = taken * GOLDEN;
					shape.p3[i] = 0.0F;
					taken++;
				}
			}
		}
		return shape;
	}

	private static boolean onRimNear(final ClimbShape shape, final int i, final float angle) {
		return shape.role[i] == MASS && shape.p3[i] == 1.0F && shape.p2[i] > 0.8F
			&& Math.abs(Mth.wrapDegrees((shape.p1[i] - angle) * Mth.RAD_TO_DEG)) < 24.0F;
	}

	/** The spots for this moment: every cube's target, turned to face the wall. */
	@Override
	public void place(final PlayerFrame frame, final float time, final float half,
		final float[] targetPos, final float[] targetRot, final float[] targetSize) {
		final float yaw = frame.bodyYaw * Mth.DEG_TO_RAD;
		final Vector3f left = new Vector3f(Mth.cos(yaw), 0.0F, Mth.sin(yaw));
		final Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
		final Vector3f forward = new Vector3f(-Mth.sin(yaw), 0.0F, Mth.cos(yaw));
		final Quaternionf turn = new Matrix3f(left, up, forward).getNormalizedRotation(new Quaternionf());

		// how far the wall is in front of the body's middle
		final ClimbLook.Pose pose = frame.climb;
		if (pose.active()) {
			final double toWall = pose.dx() != 0 ? (pose.surface() - frame.worldX) * pose.dx() : (pose.surface() - frame.worldZ) * pose.dz();
			this.wallDistance = (float) Mth.clamp(toWall, 0.15, 0.7);
		}
		final float wall = this.wallDistance;

		// how you're moving along the wall (smoothed)
		final float dt = Float.isNaN(this.lastTime) ? 0.0F : time - this.lastTime;
		this.lastTime = time;
		if (!Double.isNaN(this.lastX)) {
			final double mx = frame.worldX - this.lastX;
			final double my = frame.worldY - this.lastY;
			final double mz = frame.worldZ - this.lastZ;
			if (mx * mx + my * my + mz * mz > 4.0) {
				this.anchored = false; // teleported: grip the wall afresh
			} else if (dt > 1.0E-4F) {
				final float blend = 1.0F - (float) Math.exp(-dt / 0.12F);
				final float alongNow = (float) ((mx * left.x + mz * left.z) / dt);
				final float upNow = (float) (my / dt);
				this.moveLeft += (Mth.clamp(alongNow, -8.0F, 8.0F) - this.moveLeft) * blend;
				this.moveUp += (Mth.clamp(upNow, -8.0F, 8.0F) - this.moveUp) * blend;
			}
		}
		this.lastX = frame.worldX;
		this.lastY = frame.worldY;
		this.lastZ = frame.worldZ;

		// the mound: trails a little behind the way you move, stretches when you're fast, and breathes
		final float speed = (float) Math.sqrt(this.moveLeft * this.moveLeft + this.moveUp * this.moveUp);
		final float centerX = Mth.clamp(-0.035F * this.moveLeft, -0.1F, 0.1F);
		final float centerY = MASS_Y + Mth.clamp(-0.03F * this.moveUp, -0.1F, 0.1F) + 0.015F * Mth.sin(time * 1.7F);
		final float breathe = 1.0F + 0.035F * Mth.sin(time * 1.3F);
		final float stretchY = 1.0F + 0.08F * Math.min(Math.abs(this.moveUp), 4.0F) / 4.0F;
		final float stretchX = 1.0F + 0.08F * Math.min(Math.abs(this.moveLeft), 4.0F) / 4.0F;

		if (!this.anchored) {
			this.anchored = true;
			for (int limb = 0; limb < LIMBS; limb++) {
				this.toWorld(frame, left, forward, centerX + REST_X[limb], centerY + REST_Y[limb], wall, this.anchor, limb);
				this.reachAt[limb] = Float.NaN;
				this.landedAt[limb] = time;
			}
		}

		// limbs: they move in diagonal pairs, like something crawling (left arm with right leg, then the
		// other two). When a pair's grip falls too far behind, it lets go and both reach ahead for a new one,
		// farther the faster you're going.
		final float lead = Math.min(LEAD + speed * 0.2F, 0.85F);
		final float leadX = speed > 0.3F ? lead * this.moveLeft / speed : 0.0F;
		final float leadY = speed > 0.3F ? lead * this.moveUp / speed : 0.0F;
		final float[] behind = new float[2];
		final boolean[] pairReaching = new boolean[2];
		for (int limb = 0; limb < LIMBS; limb++) {
			final int pair = PAIR[limb];
			if (!Float.isNaN(this.reachAt[limb])) {
				pairReaching[pair] = true;
				continue;
			}
			final float gx = (float) ((this.anchor[limb * 3] - frame.worldX) * left.x + (this.anchor[limb * 3 + 2] - frame.worldZ) * left.z);
			final float gy = (float) (this.anchor[limb * 3 + 1] - frame.worldY);
			final float offX = gx - (centerX + REST_X[limb]);
			final float offY = gy - (centerY + REST_Y[limb]);
			behind[pair] = Math.max(behind[pair], (float) Math.sqrt(offX * offX + offY * offY) - REGRIP[limb]);
		}
		for (int pair = 0; pair < 2; pair++) {
			final boolean otherReaching = pairReaching[1 - pair];
			// one pair at a time, unless the other has fallen far behind
			if (pairReaching[pair] || behind[pair] <= (otherReaching ? 0.25F : 0.0F)) {
				continue;
			}
			if (!otherReaching && behind[1 - pair] > behind[pair]) {
				continue; // the other pair goes first
			}
			pairReaching[pair] = true;
			for (int limb = 0; limb < LIMBS; limb++) {
				if (PAIR[limb] == pair) {
					System.arraycopy(this.anchor, limb * 3, this.from, limb * 3, 3);
					this.toWorld(frame, left, forward, centerX + REST_X[limb] + leadX, centerY + REST_Y[limb] + leadY, wall, this.anchor, limb);
					this.reachAt[limb] = time;
				}
			}
		}

		final float[] tipX = new float[LIMBS];
		final float[] tipY = new float[LIMBS];
		final float[] tipZ = new float[LIMBS];
		final float[] lift = new float[LIMBS];
		final float[] splat = new float[LIMBS];
		for (int limb = 0; limb < LIMBS; limb++) {
			final double ax = this.anchor[limb * 3] - frame.worldX;
			final double ay = this.anchor[limb * 3 + 1] - frame.worldY;
			final double az = this.anchor[limb * 3 + 2] - frame.worldZ;
			final float gripX = (float) (ax * left.x + az * left.z);
			final float gripY = (float) ay;
			if (Float.isNaN(this.reachAt[limb])) {
				tipX[limb] = gripX;
				tipY[limb] = gripY;
				tipZ[limb] = wall;
				splat[limb] = Mth.clamp((time - this.landedAt[limb]) / 0.1F, 0.0F, 1.0F);
			} else {
				final float u = Mth.clamp((time - this.reachAt[limb]) / REACH_TIME, 0.0F, 1.0F);
				final float e = u * u * (3.0F - 2.0F * u);
				final double fx = this.from[limb * 3] - frame.worldX;
				final double fz = this.from[limb * 3 + 2] - frame.worldZ;
				final float fromX = (float) (fx * left.x + fz * left.z);
				final float fromY = (float) (this.from[limb * 3 + 1] - frame.worldY);
				final float arc = Mth.sin(Mth.PI * e);
				tipX[limb] = Mth.lerp(e, fromX, gripX);
				tipY[limb] = Mth.lerp(e, fromY, gripY);
				tipZ[limb] = wall - 0.2F * arc;
				lift[limb] = arc;
				if (u >= 1.0F) {
					this.reachAt[limb] = Float.NaN;
					this.landedAt[limb] = time;
					this.slap(limb);
				}
			}
		}

		for (int i = 0; i < this.n; i++) {
			final int role = this.role[i];
			float x;
			float y;
			float z;
			if (role == HIDDEN) {
				x = centerX;
				y = centerY;
				z = wall - BULGE * 0.5F;
			} else if (role == MASS) {
				// a lumpy, slowly churning mound of goo pressed to the wall, pulled out toward each limb
				final float angle = this.p1[i] + 0.05F * Mth.sin(time * 0.9F + this.phase[i] * 6.0F);
				final float radius = this.p2[i];
				final float layer = this.p3[i];
				float lump = 1.0F + 0.07F * Mth.sin(3.0F * angle + time * 0.8F) + 0.05F * Mth.sin(5.0F * angle - time * 1.15F + 1.3F);
				for (int limb = 0; limb < LIMBS; limb++) {
					final float toward = Math.max(0.0F, Mth.cos(angle - ROOT_ANGLE[limb]));
					final float webbing = toward * toward * toward * toward;
					lump += 0.16F * webbing * webbing * (1.0F + 0.5F * lift[limb]);
				}
				final float scale = layer * breathe * lump;
				x = centerX + HALF_WIDTH * stretchX * radius * Mth.cos(angle) * scale;
				y = centerY + HALF_HEIGHT * stretchY * radius * Mth.sin(angle) * scale;
				final float dome = (float) Math.pow(Math.max(0.0F, 1.0F - radius * radius), 0.4);
				z = wall - 0.01F - BULGE * layer * breathe * dome;
			} else if (role >= FEELER) {
				// a feeler: a short tendril curling out from the rim, waving slowly, lifting off the wall at its end
				final int f = role - FEELER;
				final float s = this.p1[i];
				final float baseAngle = FEELER_ANGLE[f] + 0.12F * Mth.sin(time * 0.7F + f * 2.1F);
				final float dirX = Mth.cos(baseAngle);
				final float dirY = Mth.sin(baseAngle);
				final float rootX = centerX + HALF_WIDTH * 0.92F * dirX;
				final float rootY = centerY + HALF_HEIGHT * 0.92F * dirY;
				final float length = 0.26F + 0.07F * Mth.sin(time * 1.1F + f * 1.7F);
				final float wave = 0.07F * Mth.sin(Mth.PI * s) * Mth.sin(3.0F * s - time * 2.3F + f * 1.3F);
				final float bx = rootX + dirX * length * s - dirY * wave;
				final float by = rootY + dirY * length * s + dirX * wave;
				final float bz = wall - 0.03F - 0.14F * s * s;
				final float radius = Mth.lerp(s, 0.035F, 0.012F);
				final float a = this.p2[i];
				// across the feeler: along the wall, and out of it
				x = bx - dirY * Mth.cos(a) * radius;
				y = by + dirX * Mth.cos(a) * radius;
				z = Math.min(bz - Mth.sin(a) * radius, wall - 0.005F);
			} else {
				final int limb = role;
				// a limb: from where it leaves the mound, arching off the wall, to its pad
				final float rootAngle = ROOT_ANGLE[limb];
				final float rootX = centerX + HALF_WIDTH * 0.8F * Mth.cos(rootAngle);
				final float rootY = centerY + HALF_HEIGHT * 0.8F * Mth.sin(rootAngle);
				final float rootZ = wall - BULGE * 0.5F;
				final float endX = tipX[limb];
				final float endY = tipY[limb];
				final float endZ = tipZ[limb];
				if (this.p3[i] > 0.5F) {
					// the pad: a ball on the way, spread flat once it lands
					final float q = this.p1[i];
					final float a = this.p2[i];
					final float flat = splat[limb];
					final float discRadius = PAD_RADIUS * (float) Math.sqrt(q);
					final float discX = endX + discRadius * Mth.cos(a);
					final float discY = endY + discRadius * Mth.sin(a);
					final float discZ = endZ - 0.015F - 0.03F * (1.0F - q);
					final float h = 2.0F * q - 1.0F;
					final float ring = (float) Math.sqrt(Math.max(0.0F, 1.0F - h * h)) * BALL_RADIUS;
					final float ballX = endX + ring * Mth.cos(a);
					final float ballY = endY + ring * Mth.sin(a);
					final float ballZ = endZ - BALL_RADIUS + h * BALL_RADIUS;
					x = Mth.lerp(flat, ballX, discX);
					y = Mth.lerp(flat, ballY, discY);
					z = Math.min(Mth.lerp(flat, ballZ, discZ), wall - 0.005F);
				} else {
					final float s = this.p1[i];
					final float bow = 0.1F + 0.12F * lift[limb];
					final float midX = (rootX + endX) * 0.5F;
					final float midY = (rootY + endY) * 0.5F;
					final float midZ = (rootZ + endZ) * 0.5F - bow;
					final float r = 1.0F - s;
					float bx = r * r * rootX + 2.0F * r * s * midX + s * s * endX;
					float by = r * r * rootY + 2.0F * r * s * midY + s * s * endY;
					final float bz = r * r * rootZ + 2.0F * r * s * midZ + s * s * endZ;
					float tx = 2.0F * r * (midX - rootX) + 2.0F * s * (endX - midX);
					float ty = 2.0F * r * (midY - rootY) + 2.0F * s * (endY - midY);
					float tz = 2.0F * r * (midZ - rootZ) + 2.0F * s * (endZ - midZ);
					final float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1.0E-5F;
					tx /= tl;
					ty /= tl;
					tz /= tl;
					// across the limb: one way along the wall, the other out of it
					float nx = ty;
					float ny = -tx;
					final float nl = (float) Math.sqrt(nx * nx + ny * ny) + 1.0E-5F;
					nx /= nl;
					ny /= nl;
					// a slow wave runs down the limb, so it never looks stiff
					final float wave = (0.03F + 0.05F * lift[limb]) * Mth.sin(Mth.PI * s) * Mth.sin(4.0F * s - time * 3.0F + limb * 1.7F);
					bx += nx * wave;
					by += ny * wave;
					final float ox = ny * tz;
					final float oy = -nx * tz;
					final float oz = nx * ty - ny * tx;
					final float dxl = endX - rootX;
					final float dyl = endY - rootY;
					final float dzl = endZ - rootZ;
					final float length = (float) Math.sqrt(dxl * dxl + dyl * dyl + dzl * dzl);
					final float thick = Mth.clamp((float) Math.sqrt(LIMB_LENGTH / Math.max(length, 0.05F)), 0.7F, 1.3F);
					final float radius = Mth.lerp(s, ROOT_RADIUS, TIP_RADIUS) * thick;
					final float a = this.p2[i];
					final float ca = Mth.cos(a) * radius;
					final float sa = Mth.sin(a) * radius;
					x = bx + nx * ca + ox * sa;
					y = by + ny * ca + oy * sa;
					z = Math.min(bz + oz * sa, wall - 0.005F);
				}
			}
			targetPos[i * 3] = left.x * x + up.x * y + forward.x * z;
			targetPos[i * 3 + 1] = left.y * x + up.y * y + forward.y * z;
			targetPos[i * 3 + 2] = left.z * x + up.z * y + forward.z * z;
			targetRot[i * 4] = turn.x;
			targetRot[i * 4 + 1] = turn.y;
			targetRot[i * 4 + 2] = turn.z;
			targetRot[i * 4 + 3] = turn.w;
			final float size = role == HIDDEN ? 0.0F : half;
			targetSize[i * 3] = size;
			targetSize[i * 3 + 1] = size;
			targetSize[i * 3 + 2] = size;
		}
	}

	/** How far the wall is in front of the body's middle (for the ring of light where the body lands on it). */
	float wallDistance() {
		return this.wallDistance;
	}

	private void toWorld(final PlayerFrame frame, final Vector3f left, final Vector3f forward,
		final float x, final float y, final float z, final double[] out, final int limb) {
		out[limb * 3] = frame.worldX + left.x * x + forward.x * z;
		out[limb * 3 + 1] = frame.worldY + y;
		out[limb * 3 + 2] = frame.worldZ + left.z * x + forward.z * z;
	}

	/** A pad slaps onto the wall: a soft wet sound, only for players close by. */
	private void slap(final int limb) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		level.playLocalSound(this.anchor[limb * 3], this.anchor[limb * 3 + 1], this.anchor[limb * 3 + 2], NanoSounds.STRAND,
			SoundSource.PLAYERS, 0.16F, 0.9F + (float) this.random.nextDouble() * 0.35F, false);
	}
}
