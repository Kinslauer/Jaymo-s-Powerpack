package com.jaymoskingdoms.client.dragons;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * A dragon's grown wings, in place of its model's own boards: an arm with an elbow, a fan of long fingers off the wrist that
 * bend along their whole length, and one unbroken skin over all of it down to the hip. The beat starts at the shoulder and
 * runs out to the tips, a little later joint by joint. On the ground they shut like a fan: along the dragon's sides, or,
 * for one that stands on two legs, with the wrist set on the ground to lean and walk on.
 *
 * <p>How each is built, held, folded and painted is in {@code wings/<name>.json}, which {@code tools/gen_dragon_wings.py}
 * also reads to paint its skins. Lengths are the wearer's model pixels (x out to the side, y down, z behind). This is the
 * dragons' own copy of Jaymo's Powers' {@code WingRig}, which Kingdoms can't reach.
 *
 * <p>The smaller winged creatures (imps, manticores, the night horror, vampires, Valor's) wear it too, held as they ask
 * ({@link Hold}, painted by {@code tools/gen_creature_wings.py}).
 */
public final class GrownWings {
	/** A finger's lengths. */
	private static final int ALONG = 7;
	/** The skin's strips across a bay between two fingers, and across the sail between the arm and the body. */
	private static final int ACROSS = 4, SAIL = 6;
	/** How far the beat swings the upper arm, the forearm and a finger's tip (degrees up and down), and how much of that it swings forward. */
	private static final double UPPER_BEAT = 21.0, FORE_BEAT = 15.0, FINGER_BEAT = 15.0, FORWARD = 0.55;
	/** The elbow folding in on the way up (degrees). */
	private static final double RECOVER = 20.0;
	/** How late the wrist, then each finger, then a finger's own tip follow the shoulder (radians of the beat). */
	private static final double WRIST_LATE = 0.45, FINGER_LATE = 0.1, TIP_LATE = 1.25;
	private static final double RIPPLE = 0.014;
	/** How hard a glide still beats, and how far it tips the front edge of a wing that flies level up (radians). */
	private static final double GLIDE_BEAT = 0.1, LEVEL_TIP = 0.10;
	/** Rows of bone colour under the painted skin. */
	private static final int STRIP = 6;
	/** A hatchling's upper arm, forearm, fingers, thickness and claws, of a grown one's. */
	private static final double WEE_UPPER = 0.72, WEE_FORE = 0.66, WEE_FINGERS = 0.46, WEE_THICK = 0.86, WEE_CLAW = 0.5;

	/** What {@code wings/<name>.json} holds: see the class. */
	private static final class Shape {
		/** How far off the middle of the bone it hangs on the dragon's own middle is. */
		double mid;
		/** Keeps level in the air though the body it's on tips. */
		boolean level;
		double[] spine, shoulder, hip, fingers, rise, sweep, arm;
		double upper, fore, droop, curl, belly, cut, thick, claw;
		/** The thumb's and the elbow spur's share of a claw. */
		double thumb = 1.0, spur = 1.0;
		/** Texels of its painting to a pixel. */
		double dense = 1.0;
		/** Hung on someone who stands upright: how far the whole wing is turned up off the back (degrees), to lie behind them. */
		double tilt;
		/** How many times a beat the skin ripples. */
		double ripple = 3.4;
		Lean lean;
		Fold fold;
		Flare flare;
	}

	/** Leaning on its wrists: where they stand (from the shoulder), which way the elbow points, the shut fingers, and a step's length and lift. */
	private static final class Lean {
		double x, z, stride, lift;
		double[] pole, a, b, fan;
	}

	/** Shut along its sides: the upper arm's way, the forearm's, and the shut fingers'. */
	private static final class Fold {
		double sway;
		double[] u, f, a, b, fan;
	}

	/** Flung open to warn: how the arm is held and the fingers risen and spread. */
	private static final class Flare {
		double[] arm;
		double rise, fan;
	}

	/**
	 * What the wings do this frame: {@link WingBoards.Stance}'s, and how far into its walk it is (radians, and how much).
	 * {@code wrists}: the spots on the ground the wrists of one that leans on them are set (left, right; the dragon's own
	 * space), or null to step them by its walk.
	 */
	record Moment(WingBoards.Stance stance, float stride, float walk, Vec3 @Nullable [] wrists) {
		Moment(WingBoards.Stance stance, float stride, float walk) {
			this(stance, stride, walk, null);
		}
	}

	/**
	 * How a smaller creature holds them: {@code open} of the way from shut to spread (0-1), beating {@code power} hard,
	 * {@code phase} through the beat (radians); {@code breath} how far its back has risen (-1 to 1); {@code pitch} degrees
	 * further up off the back, for one that stands upright; {@code arm} held so instead of its own way (rise and sweep of
	 * the upper arm, then the forearm, and a feathered one's hand), or null; {@code lift} how far a feather bends up at its tip.
	 */
	public record Hold(double open, double power, double phase, double breath, double pitch, double @Nullable [] arm, double lift) {
	}

	/** Turned about the shoulder, from lying level to lying up a back. */
	private record Tilt(Vec3 about, double cos, double sin) {
		static final Tilt NONE = new Tilt(Vec3.ZERO, 1.0, 0.0);

		static Tilt of(Shape s, double pitch) {
			if (s.tilt == 0.0) {
				return NONE;
			}
			double by = (s.tilt + pitch) * Mth.DEG_TO_RAD;
			return new Tilt(vec(s.shoulder), Math.cos(by), Math.sin(by));
		}

		Vec3 way(Vec3 d) {
			return this == NONE ? d : new Vec3(d.x, d.y * this.cos + d.z * this.sin, d.z * this.cos - d.y * this.sin);
		}

		Vec3 point(Vec3 p) {
			return this == NONE ? p : way(p.subtract(this.about)).add(this.about);
		}

		/** A point of the wearer's own, as it lies for the wing before it's turned. */
		double[] back(double[] p) {
			double y = p[1] - this.about.y, z = p[2] - this.about.z;
			return new double[] {p[0], this.about.y + y * this.cos - z * this.sin, this.about.z + y * this.sin + z * this.cos};
		}
	}

	/** Which way each bone points, each one long. */
	private record Chain(Vec3 upper, Vec3 fore, Vec3[][] hand) {
	}

	private record Joints(Vec3 spine, Vec3 shoulder, Vec3 hip, Vec3 elbow, Vec3 wrist, Vec3[][] fingers) {
	}

	/** Both wings' quads, ready to draw: x, y, z (blocks), u, v, then the normal, for each corner. */
	public static final class Mesh {
		private float[] at = new float[8 * 4 * 1024];
		private int n;

		public void corner(double x, double y, double z, double u, double v, double nx, double ny, double nz) {
			if (this.n + 8 > this.at.length) {
				this.at = java.util.Arrays.copyOf(this.at, this.at.length * 2);
			}
			float[] a = this.at;
			a[this.n++] = (float) x;
			a[this.n++] = (float) y;
			a[this.n++] = (float) z;
			a[this.n++] = (float) u;
			a[this.n++] = (float) v;
			a[this.n++] = (float) nx;
			a[this.n++] = (float) ny;
			a[this.n++] = (float) nz;
			if (this.n % 32 == 0) {
				face(this.n - 32);
			}
		}

		/** The quad at {@code q} wound so that the side its normals point out of is its front: the two sides are lit apart. */
		private void face(int q) {
			float[] a = this.at;
			float ax = a[q + 16] - a[q], ay = a[q + 17] - a[q + 1], az = a[q + 18] - a[q + 2], bx = a[q + 24] - a[q + 8], by = a[q + 25] - a[q + 9], bz = a[q + 26] - a[q + 10];
			float nx = a[q + 5] + a[q + 13] + a[q + 21] + a[q + 29], ny = a[q + 6] + a[q + 14] + a[q + 22] + a[q + 30], nz = a[q + 7] + a[q + 15] + a[q + 23] + a[q + 31];
			if ((ay * bz - az * by) * nx + (az * bx - ax * bz) * ny + (ax * by - ay * bx) * nz < 0.0F) {
				for (int i = 8; i < 16; i++) {
					float was = a[q + i];
					a[q + i] = a[q + i + 16];
					a[q + i + 16] = was;
				}
			}
		}

		/** No longer than it is, to keep. */
		public Mesh trim() {
			this.at = java.util.Arrays.copyOf(this.at, this.n);
			return this;
		}

		/** How much room it takes (bytes). */
		public int size() {
			return this.at.length * 4;
		}

		void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
			draw(pose, out, light, overlay, -1);
		}

		public void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int colour) {
			draw(pose, out, light, overlay, colour, false);
		}

		/** What glows on it, seen from both sides: glowing things are drawn from the front only. */
		public void glow(PoseStack.Pose pose, VertexConsumer out, int light, int colour) {
			draw(pose, out, light, OverlayTexture.NO_OVERLAY, colour, false);
			draw(pose, out, light, OverlayTexture.NO_OVERLAY, colour, true);
		}

		private void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int colour, boolean back) {
			float[] a = this.at;
			for (int c = 0; c < this.n; c += 8) {
				// the back: each quad's corners the other way round
				int i = back ? c - c % 32 + 24 - c % 32 : c;
				out.addVertex(pose, a[i], a[i + 1], a[i + 2]).setColor(colour).setUv(a[i + 3], a[i + 4]).setOverlay(overlay).setLight(light)
					.setNormal(pose, a[i + 5], a[i + 6], a[i + 7]);
			}
		}
	}

	private final Shape shape;
	/** Where each corner of the skin lies in the painting, by piece, row and strip. */
	private final float[][][][] uv;
	private final int width, height;

	private GrownWings(Shape shape) {
		this.shape = shape;
		// the painting is the wing held out still, seen from above
		Shape laid = turned(shape, Tilt.of(shape, 0.0));
		Vec3[][][] still = stretch(laid, joints(laid, fly(laid, 0.0, 0.0, laid.arm, 0.0, 1.0, 1.0)), 0.0, 0.0, 0.0, 1);
		double x0 = 1.0E9, z0 = 1.0E9, x1 = -1.0E9, z1 = -1.0E9;
		for (Vec3[][] piece : still) {
			for (Vec3[] row : piece) {
				for (Vec3 p : row) {
					x0 = Math.min(x0, p.x);
					z0 = Math.min(z0, p.z);
					x1 = Math.max(x1, p.x);
					z1 = Math.max(z1, p.z);
				}
			}
		}
		this.width = Mth.ceil((x1 - x0) * shape.dense) + 2;
		this.height = Mth.ceil((z1 - z0) * shape.dense) + 2 + STRIP;
		this.uv = new float[still.length][][][];
		for (int i = 0; i < still.length; i++) {
			this.uv[i] = new float[still[i].length][still[i][0].length][];
			for (int a = 0; a < still[i].length; a++) {
				for (int c = 0; c < still[i][a].length; c++) {
					Vec3 p = still[i][a][c];
					this.uv[i][a][c] = new float[] {(float) (((p.x - x0) * shape.dense + 1.0) / this.width), (float) (((p.z - z0) * shape.dense + 1.0) / this.height)};
				}
			}
		}
	}

	/** The wings of {@code assets/jaymoskingdoms/wings/<name>.json}. */
	public static GrownWings load(String name) {
		String path = "/assets/jaymoskingdoms/wings/" + name + ".json";
		try (InputStream in = GrownWings.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("no wings " + path);
			}
			return new GrownWings(new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Shape.class));
		} catch (IOException e) {
			throw new IllegalStateException("couldn't read " + path, e);
		}
	}

	/**
	 * Both wings. {@code bone} takes a point of the bone they hang on (blocks) to the dragon's own space, y up with its feet at 0;
	 * {@code up} is whether that bone's own y points up (GeckoLib's) or down (a ModelPart's). {@code fine} draws the skin in narrow strips.
	 */
	Mesh mesh(Matrix4f bone, boolean up, Moment now, boolean fine) {
		Mesh out = new Mesh();
		WingBoards.Stance s = now.stance;
		double young = s.baby() ? 1.0 - s.grown() : 0.0;
		Shape shape = young > 0.0 ? wee(this.shape, young) : this.shape;
		double fly = s.fly(), air = ease(fly);
		double phase = fly > 0.0F ? s.flap() : s.age() * 0.05;
		double power = Mth.lerp(air, ease(s.open()) * (s.baby() ? 0.5 : 0.25), Mth.lerp(s.glide(), 1.0, 0.3));
		for (int side = 1; side >= -1; side -= 2) {
			Joints joints = joints(shape, pose(shape, bone, up, side, now));
			emit(out, shape, joints, stretch(shape, joints, power, phase, 1.0, fine ? 1 : 2), up, side, fine ? 1 : 2, Tilt.NONE, false);
		}
		return out;
	}

	/** One wing held so, in the bone it hangs on; {@code side} 1 or -1, {@code up} as in {@link #mesh}. Drawn with fewer bones unless {@code fine}. */
	public Mesh held(Hold h, int side, boolean up, boolean fine) {
		Tilt tilt = Tilt.of(this.shape, h.pitch);
		Shape s = turned(this.shape, tilt);
		Chain shut = h.open < 1.0 ? shut(s, h.breath) : null;
		Chain open = h.open > 0.0 ? fly(s, h.power, h.phase, h.arm == null ? s.arm : h.arm, 0.0, 1.0, 1.0) : null;
		Joints joints = joints(s, shut == null ? open : open == null ? shut : mix(shut, open, h.open, h.open));
		Mesh out = new Mesh();
		emit(out, s, joints, stretch(s, joints, h.power * h.open, h.phase, h.open, fine ? 1 : 2), up, side, fine ? 1 : 2, tilt, !fine);
		return out.trim();
	}

	/** The wing's shape with where it meets the body (given on the body) moved to where it lies before it's tilted. */
	private static Shape turned(Shape s, Tilt tilt) {
		if (tilt == Tilt.NONE) {
			return s;
		}
		Shape t = copy(s);
		t.spine = tilt.back(s.spine);
		t.hip = tilt.back(s.hip);
		return t;
	}

	private static double ease(double x) {
		double t = Mth.clamp(x, 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}

	/** An arm leads its hand: how far each is through a change {@code x} of the way done. */
	private static double lead(double x) {
		return ease(x * 1.25);
	}

	private static double follow(double x) {
		return ease(x * 1.25 - 0.25);
	}

	private static Shape copy(Shape s) {
		Shape w = new Shape();
		w.mid = s.mid;
		w.level = s.level;
		w.spine = s.spine;
		w.shoulder = s.shoulder;
		w.hip = s.hip;
		w.rise = s.rise;
		w.sweep = s.sweep;
		w.arm = s.arm;
		w.droop = s.droop;
		w.curl = s.curl;
		w.belly = s.belly;
		w.cut = s.cut;
		w.lean = s.lean;
		w.fold = s.fold;
		w.flare = s.flare;
		w.thumb = s.thumb;
		w.spur = s.spur;
		w.dense = s.dense;
		w.tilt = s.tilt;
		w.ripple = s.ripple;
		w.upper = s.upper;
		w.fore = s.fore;
		w.thick = s.thick;
		w.claw = s.claw;
		w.fingers = s.fingers;
		return w;
	}

	/** A hatchling's stubby wings, {@code young} of the way back from grown ones. */
	private static Shape wee(Shape s, double young) {
		Shape w = copy(s);
		w.upper = s.upper * Mth.lerp(young, 1.0, WEE_UPPER);
		w.fore = s.fore * Mth.lerp(young, 1.0, WEE_FORE);
		w.thick = s.thick * Mth.lerp(young, 1.0, WEE_THICK);
		w.claw = s.claw * Mth.lerp(young, 1.0, WEE_CLAW);
		w.fingers = s.fingers.clone();
		for (int i = 0; i < w.fingers.length; i++) {
			w.fingers[i] *= Mth.lerp(young, 1.0, WEE_FINGERS);
		}
		return w;
	}

	/** Everything it's doing with one wing, each part of it blended over the last. */
	private static Chain pose(Shape shape, Matrix4f bone, boolean up, int side, Moment now) {
		WingBoards.Stance s = now.stance;
		Chain lie = null;
		if (s.fly() < 1.0F) {
			lie = shape.lean != null ? leaning(shape, bone, up, side, now) : folded(shape, side, s.age());
			if (s.open() > 0.0F) {
				// a hatchling can't hold them still, nor open them all the way
				double far = s.baby() ? Mth.lerp(s.grown(), 0.8, 1.0) : 1.0, hard = s.baby() ? Mth.lerp(s.grown(), 0.9, 0.15) : 0.10 + 0.05 * Math.sin(s.age() * 0.25);
				Flare flare = shape.flare;
				Chain open = fly(shape, hard, s.age() * 0.8 + side * 0.17, flare.arm, flare.rise, flare.fan, s.baby() ? 1.3 : 1.0);
				lie = mix(lie, open, lead(s.open()) * far, follow(s.open()) * far);
			}
			if (s.ramp() > 0.0F) {
				lie = mix(lie, ramp(shape, bone, up, side), lead(s.ramp()), follow(s.ramp()));
			}
		}
		if (s.fly() <= 0.0F) {
			return lie;
		}
		Chain air = fly(shape, Mth.lerp(s.glide(), 1.0, GLIDE_BEAT), s.flap(), shape.arm, s.glide() * 2.0, 1.0, s.baby() ? 1.3 : 1.0);
		if (shape.level) {
			air = level(air, bone, up, side);
		}
		return lie == null ? air : mix(lie, air, lead(s.fly()), follow(s.fly()));
	}

	/** A way out from the body: {@code rise} degrees over level, swung {@code sweep} degrees back. */
	private static Vec3 way(double rise, double sweep) {
		double r = rise * Mth.DEG_TO_RAD, s = sweep * Mth.DEG_TO_RAD;
		return new Vec3(Math.cos(r) * Math.cos(s), -Math.sin(r), Math.cos(r) * Math.sin(s));
	}

	/** In the air, {@code phase} through its beat (radians), beating {@code power} hard (0 held out still). */
	private static Chain fly(Shape s, double power, double phase, double[] arm, double rise, double fan, double wild) {
		// pushed down faster than it's drawn up
		double at = phase + 0.35 * Math.cos(phase), hard = power * wild;
		double beat = Math.sin(at) * hard, rising = Math.max(0.0, Math.cos(at)) * power, wrist = Math.sin(at - WRIST_LATE) * hard;
		Vec3[][] hand = new Vec3[s.fingers.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				double t = (k + 0.5) / ALONG, whip = Math.sin(at - WRIST_LATE - FINGER_LATE * i - TIP_LATE * t) * hard;
				hand[i][k] = way(rise + s.rise[i] + s.droop * (0.45 - t) + FINGER_BEAT * (0.6 + 0.7 * t) * whip,
					s.sweep[i] * fan + s.curl * (t - 0.3) + FINGER_BEAT * FORWARD * (0.6 + t) * whip);
			}
		}
		return new Chain(way(arm[0] + UPPER_BEAT * beat, arm[1] + UPPER_BEAT * FORWARD * beat),
			way(arm[2] + FORE_BEAT * wrist - RECOVER * rising, arm[3] + FORE_BEAT * FORWARD * wrist + RECOVER * rising), hand);
	}

	/** Fingers shut like a fan: each runs from way {@code a} to way {@code b} along its length, one lying over the next. */
	private static Vec3[][] shut(Shape s, double[] a, double[] b, double[] fan) {
		Vec3 from = vec(a).normalize(), to = vec(b).normalize(), over = vec(fan);
		Vec3[][] hand = new Vec3[s.fingers.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				hand[i][k] = turn(from, to, k / (ALONG - 1.0)).add(over.scale(i - (hand.length - 1) / 2.0)).normalize();
			}
		}
		return hand;
	}

	private static Chain folded(Shape s, int side, double age) {
		return shut(s, Math.sin(age / 60.0 * Mth.TWO_PI + side * 0.3));
	}

	private static Chain shut(Shape s, double breathed) {
		Fold f = s.fold;
		double breath = breathed * f.sway;
		return new Chain(vec(f.u).add(breath, -breath, 0.0).normalize(), vec(f.f).normalize(), shut(s, f.a, f.b, f.fan));
	}

	/** Where its wrist stands on level ground (the dragon's own space, blocks). */
	private static Vec3 wrist(Shape s, Matrix4f bone, boolean up, int side, WingBoards.Stance stance) {
		Lean l = s.lean;
		double out = bone.m00() * side < 0.0F ? -1.0 : 1.0, small = stance.baby() ? Mth.lerp(stance.grown(), 0.68, 1.0) : 1.0;
		return new Vec3(bone.m30() + bone.m00() * s.mid / 16.0 + out * l.x * small / 16.0, 0.0, world(bone, up, side, s.mid, vec(s.shoulder)).z + l.z * small / 16.0);
	}

	/** Where the wrists of one that leans on them stand on level ground (left, right), {@code bone} as in {@link #mesh}. */
	Vec3[] wrists(Matrix4f bone, boolean up, WingBoards.Stance stance) {
		Shape s = stance.baby() ? wee(this.shape, 1.0 - stance.grown()) : this.shape;
		Vec3 one = wrist(s, bone, up, 1, stance), two = wrist(s, bone, up, -1, stance);
		return one.x < two.x ? new Vec3[] {one, two} : new Vec3[] {two, one};
	}

	/** How far either way of where it stands a wrist is set down, walking (blocks). */
	double stride() {
		return this.shape.lean.stride / 16.0;
	}

	/** A wrist that stands {@code at}, {@code walk} of the way into its step when it's {@code stride} (radians) into its stride. */
	Vec3 stepped(Vec3 at, boolean right, double stride, double walk) {
		return stepped(this.shape.lean, at, right, stride, walk);
	}

	private static Vec3 stepped(Lean l, Vec3 at, boolean right, double stride, double walk) {
		double step = stride + (right ? 0.0 : Math.PI), go = Math.cos(step) * l.stride * walk, lift = Math.max(0.0, -Math.sin(step)) * l.lift * walk;
		return at.add(0.0, lift / 16.0, go / 16.0);
	}

	/** The wrist set on the ground beside it, and swung forward a step at a time as it walks. */
	private static Chain leaning(Shape s, Matrix4f bone, boolean up, int side, Moment now) {
		Lean l = s.lean;
		double out = bone.m00() * side < 0.0F ? -1.0 : 1.0;
		Vec3 to;
		if (now.wrists != null) {
			to = now.wrists[out > 0.0 ? 1 : 0];
		} else {
			to = stepped(l, wrist(s, bone, up, side, now.stance), out > 0.0, now.stride, now.walk);
		}
		Chain arm = reach(s, body(bone, up, side, s.mid, to.add(0.0, s.thick * 1.1 / 16.0, 0.0)),
			vec(l.pole));
		return new Chain(arm.upper, arm.fore, shut(s, l.a, l.b, l.fan));
	}

	/** Lowered for someone to climb: the arm down to the ground beside it, its fingers half shut behind. */
	private static Chain ramp(Shape s, Matrix4f bone, boolean up, int side) {
		double out = bone.m00() * side < 0.0F ? -1.0 : 1.0;
		Vec3 shoulder = world(bone, up, side, s.mid, vec(s.shoulder));
		double far = Math.sqrt(Math.max(0.0, Mth.square((s.upper + s.fore) * 0.97 / 16.0) - shoulder.y * shoulder.y)) * 0.97;
		Chain arm = reach(s, body(bone, up, side, s.mid, new Vec3(shoulder.x + out * far, s.thick * 1.1 / 16.0, shoulder.z + 0.15 * far)), new Vec3(0.3, -1.0, 0.0));
		return new Chain(arm.upper, arm.fore, shut(s, new double[] {0.55, 0.05, 1.0}, new double[] {0.35, 0.05, 1.0}, new double[] {0.16, 0.0, 0.0}));
	}

	/** The arm reaching for a point, its elbow bent toward {@code pole}. */
	private static Chain reach(Shape s, Vec3 to, Vec3 pole) {
		Vec3 way = to.subtract(vec(s.shoulder));
		double a = s.upper, b = s.fore, d = Mth.clamp(way.length(), Math.abs(a - b) + 0.5, a + b - 0.5);
		Vec3 on = way.normalize();
		double x = (a * a - b * b + d * d) / (2.0 * d), h = Math.sqrt(Math.max(0.0, a * a - x * x));
		Vec3 elbow = on.scale(x).add(pole.subtract(on.scale(pole.dot(on))).normalize().scale(h));
		return new Chain(elbow.normalize(), on.scale(d).subtract(elbow).normalize(), new Vec3[0][]);
	}

	/** A point of the wing's (pixels) in the dragon's own space (blocks, y up), and back. */
	private static Vec3 world(Matrix4f m, boolean up, int side, double mid, Vec3 p) {
		double x = (p.x * side + mid) / 16.0, y = (up ? -p.y : p.y) / 16.0, z = p.z / 16.0;
		return new Vec3(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), m.m01() * x + m.m11() * y + m.m21() * z + m.m31(),
			m.m02() * x + m.m12() * y + m.m22() * z + m.m32());
	}

	private static Vec3 body(Matrix4f m, boolean up, int side, double mid, Vec3 w) {
		double x = w.x - m.m30(), y = w.y - m.m31(), z = w.z - m.m32(), s = (m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02()) / 16.0;
		double bx = (m.m00() * x + m.m01() * y + m.m02() * z) / s, by = (m.m10() * x + m.m11() * y + m.m12() * z) / s, bz = (m.m20() * x + m.m21() * y + m.m22() * z) / s;
		return new Vec3((bx - mid) * side, up ? -by : by, bz);
	}

	/** A dragon that stands up straight lies down to fly: its wings keep level with the ground, tipped up a little at the front. */
	private static Chain level(Chain c, Matrix4f m, boolean up, int side) {
		Vec3[][] hand = new Vec3[c.hand.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				hand[i][k] = level(c.hand[i][k], m, up, side);
			}
		}
		return new Chain(level(c.upper, m, up, side), level(c.fore, m, up, side), hand);
	}

	private static Vec3 level(Vec3 d, Matrix4f m, boolean up, int side) {
		double out = m.m00() * side < 0.0F ? -1.0 : 1.0, behind = m.m22() < 0.0F ? -1.0 : 1.0, cos = Math.cos(LEVEL_TIP), sin = Math.sin(LEVEL_TIP);
		double x = out * d.x, y = -d.y * cos - d.z * sin, z = behind * (d.z * cos - d.y * sin);
		double by = m.m10() * x + m.m11() * y + m.m12() * z;
		return new Vec3((m.m00() * x + m.m01() * y + m.m02() * z) * side, up ? -by : by, m.m20() * x + m.m21() * y + m.m22() * z).normalize();
	}

	/** Partway from one pose to another, each bone turning: the arm {@code arm} of it, the hand {@code fan}. */
	private static Chain mix(Chain a, Chain b, double arm, double fan) {
		Vec3[][] hand = new Vec3[a.hand.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				hand[i][k] = turn(a.hand[i][k], b.hand[i][k], fan);
			}
		}
		return new Chain(turn(a.upper, b.upper, arm), turn(a.fore, b.fore, arm), hand);
	}

	/** Turned {@code t} of the way from one way to another. */
	private static Vec3 turn(Vec3 a, Vec3 b, double t) {
		if (t <= 0.0) {
			return a;
		}
		double o = Math.acos(Mth.clamp(a.dot(b), -1.0, 1.0));
		if (o < 1.0E-3) {
			return a.lerp(b, t).normalize();
		}
		Vec3 to = o > 3.1 ? b.add(0.05, -0.05, 0.0).normalize() : b;
		double sin = Math.sin(o);
		return a.scale(Math.sin((1.0 - t) * o) / sin).add(to.scale(Math.sin(t * o) / sin)).normalize();
	}

	private static Joints joints(Shape s, Chain c) {
		Vec3 shoulder = vec(s.shoulder), elbow = shoulder.add(c.upper.scale(s.upper)), wrist = elbow.add(c.fore.scale(s.fore));
		Vec3[][] fingers = new Vec3[s.fingers.length][ALONG + 1];
		for (int i = 0; i < fingers.length; i++) {
			fingers[i][0] = wrist;
			for (int k = 0; k < ALONG; k++) {
				fingers[i][k + 1] = fingers[i][k].add(c.hand[i][k].scale(s.fingers[i] / ALONG));
			}
		}
		return new Joints(vec(s.spine), shoulder, vec(s.hip), elbow, wrist, fingers);
	}

	/** The skin hung on the bones: each bay's rows out from the wrist, then the sail's down from the arm. Every {@code skip}th strip of it. */
	private static Vec3[][][] stretch(Shape shape, Joints j, double power, double phase, double out, int skip) {
		double at = phase + 0.35 * Math.cos(phase);
		// it bellies out behind the way the wing is going: most as it's pushed down
		double belly = shape.belly * out * (0.75 - 0.45 * Math.cos(at) * power), cut = shape.cut;
		int count = j.fingers.length, across = ACROSS / skip;
		Vec3[][][] points = new Vec3[count][][];
		for (int i = 0; i < count - 1; i++) {
			Vec3[] near = j.fingers[i], far = j.fingers[i + 1];
			Vec3 behind = back(near[ALONG].subtract(j.wrist).cross(far[ALONG].subtract(j.wrist)));
			double reach = shape.fingers[i] * out;
			Vec3[][] bay = new Vec3[ALONG + 1][across + 1];
			for (int a = 0; a <= ALONG; a++) {
				for (int c = 0; c <= across; c++) {
					double w = c / (double) across, middle = Math.sin(Math.PI * w), s = a / (double) ALONG * (1.0 - cut * middle);
					double lift = belly * Math.sin(Math.PI * 0.8 * s) + ripple(shape, phase, s, i) * s * power;
					bay[a][c] = along(near, s).lerp(along(far, s), w).add(behind.scale(reach * middle * lift));
				}
			}
			points[i] = bay;
		}
		points[count - 1] = sail(shape, j, belly, phase, power, SAIL / skip);
		return points;
	}

	/** The skin from the arm down to its free edge, between the body (shoulder to hip) and the last finger: bent to all four edges. */
	private static Vec3[][] sail(Shape shape, Joints j, double belly, double phase, double power, int across) {
		Vec3 shoulder = j.shoulder, wrist = j.wrist, hip = j.hip;
		Vec3[] finger = j.fingers[j.fingers.length - 1];
		Vec3 tip = finger[ALONG], behind = back(wrist.subtract(shoulder).cross(tip.subtract(shoulder)));
		double bend = shape.upper / (shape.upper + shape.fore), reach = shape.upper + shape.fore;
		Vec3[][] sail = new Vec3[ALONG + 1][across + 1];
		for (int a = 0; a <= ALONG; a++) {
			double v = a / (double) ALONG;
			Vec3 inner = shoulder.lerp(hip, v), outer = finger[a];
			for (int c = 0; c <= across; c++) {
				double u = c / (double) across, middle = Math.sin(Math.PI * u);
				Vec3 top = u < bend ? shoulder.lerp(j.elbow, u / bend) : j.elbow.lerp(wrist, (u - bend) / (1.0 - bend));
				Vec3 foot = hip.lerp(tip, u).lerp(top, shape.cut * 1.3 * middle);
				Vec3 edges = top.scale(1.0 - v).add(foot.scale(v)).add(inner.scale(1.0 - u)).add(outer.scale(u));
				Vec3 corners = shoulder.scale((1.0 - u) * (1.0 - v)).add(wrist.scale(u * (1.0 - v))).add(hip.scale((1.0 - u) * v)).add(tip.scale(u * v));
				double lift = belly * 0.8 * Math.sin(Math.PI * 0.8 * v) + ripple(shape, phase, v, 5) * v * power;
				sail[a][c] = edges.subtract(corners).add(behind.scale(reach * middle * lift));
			}
		}
		return sail;
	}

	private static double ripple(Shape shape, double phase, double s, int piece) {
		return RIPPLE * Math.sin(phase * shape.ripple - s * 7.0 + piece * 1.4);
	}

	private static Vec3 along(Vec3[] finger, double s) {
		double at = s * ALONG;
		int k = Math.min(ALONG - 1, (int) at);
		return finger[k].lerp(finger[k + 1], at - k);
	}

	/** This way, one long, turned to point behind. */
	private static Vec3 back(Vec3 n) {
		return n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : n.normalize().scale(n.z < 0.0 ? -1.0 : 1.0);
	}

	private static Vec3 vec(double[] v) {
		return new Vec3(v[0], v[1], v[2]);
	}

	private void emit(Mesh out, Shape shape, Joints j, Vec3[][][] skin, boolean up, int side, int skip, Tilt tilt, boolean few) {
		Pen pen = new Pen(out, up ? -1.0 : 1.0, side, shape.mid, this.width, this.height, shape.dense, tilt);
		for (int i = 0; i < skin.length; i++) {
			Vec3[][] g = skin[i], n = normals(g);
			for (int a = 0; a < g.length - 1; a++) {
				for (int c = 0; c < g[0].length - 1; c++) {
					pen.skin(g[a][c], n[a][c], this.uv[i][a][c * skip]);
					pen.skin(g[a + 1][c], n[a + 1][c], this.uv[i][a + 1][c * skip]);
					pen.skin(g[a + 1][c + 1], n[a + 1][c + 1], this.uv[i][a + 1][(c + 1) * skip]);
					pen.skin(g[a][c + 1], n[a][c + 1], this.uv[i][a][(c + 1) * skip]);
				}
			}
		}
		bones(shape, j, pen, few);
	}

	private static Vec3[][] normals(Vec3[][] g) {
		int rows = g.length - 1, columns = g[0].length - 1;
		Vec3[][] out = new Vec3[rows + 1][columns + 1];
		for (int a = 0; a <= rows; a++) {
			for (int c = 0; c <= columns; c++) {
				// the first row may be a single point, the wrist: the next one's then
				int row = Math.max(a, 1);
				Vec3 down = g[Math.min(rows, row + 1)][c].subtract(g[row - 1][c]), over = g[row][Math.min(columns, c + 1)].subtract(g[row][Math.max(0, c - 1)]);
				Vec3 n = down.cross(over);
				n = n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, -1.0, 0.0) : n.normalize();
				out[a][c] = n.y > 0.0 ? n.reverse() : n;
			}
		}
		return out;
	}

	/** Puts the wing's points on its side of the bone it hangs on. */
	private record Pen(Mesh out, double y, int side, double mid, int width, int height, double dense, Tilt tilt) {
		private static final int ARM = 0, FINGER = 1, CLAW = 2;

		void skin(Vec3 p, Vec3 n, float[] uv) {
			corner(p, n, uv[0], uv[1]);
		}

		/** A length of bone: a square rod, thinner at one end, coloured from its own two rows of the painting. */
		void rod(Vec3 p, Vec3 q, double from, double to, int kind) {
			Vec3 on = q.subtract(p).normalize(), h = on.cross(Math.abs(on.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0)).normalize(), v = on.cross(h);
			double a = from / 2.0 * 1.05, b = Math.max(to / 2.0 * 1.05, 0.12), length = Mth.clamp(q.distanceTo(p) * this.dense, 1.0, this.width - 2);
			double start = Math.abs(Math.round(p.x * 7.0 + p.z * 13.0 + kind * 31)) % Math.max(1, (int) (this.width - length - 1)) / (double) this.width, end = start + length / this.width;
			for (int i = 0; i < 4; i++) {
				double x = i < 2 ? 1.0 : -1.0, y = i == 0 || i == 3 ? 1.0 : -1.0;
				int e = (i + 1) % 4;
				double ex = e < 2 ? 1.0 : -1.0, ey = e == 0 || e == 3 ? 1.0 : -1.0;
				double row = this.height - STRIP + kind * 2 + (i & 1), top = (row + 0.15) / this.height, low = (row + 0.85) / this.height;
				Vec3 n = h.scale(x + ex).add(v.scale(y + ey)).normalize();
				corner(p.add(h.scale(x * a)).add(v.scale(y * a)), n, start, top);
				corner(p.add(h.scale(ex * a)).add(v.scale(ey * a)), n, start, low);
				corner(q.add(h.scale(ex * b)).add(v.scale(ey * b)), n, end, low);
				corner(q.add(h.scale(x * b)).add(v.scale(y * b)), n, end, top);
			}
		}

		private void corner(Vec3 from, Vec3 facing, double u, double v) {
			Vec3 p = this.tilt.point(from), n = this.tilt.way(facing);
			this.out.corner((p.x * this.side + this.mid) / 16.0, p.y * this.y / 16.0, p.z / 16.0, u, v, n.x * this.side, n.y * this.y, n.z);
		}
	}

	/** {@code few}: a finger in three lengths and no claw at its end, for one far off. */
	private static void bones(Shape s, Joints j, Pen out, boolean few) {
		double t = s.thick, claw = s.claw;
		out.rod(j.spine, j.shoulder, 2.4 * t, 2.6 * t, Pen.ARM);
		limb(out, j.shoulder, j.elbow, 2.6 * t, 3.1 * t, 1.9 * t);
		limb(out, j.elbow, j.wrist, 2.0 * t, 2.2 * t, 1.5 * t);
		// a spur off the back of the elbow
		hook(out, j.elbow, j.elbow.subtract(j.shoulder).normalize().add(0.0, -0.5, 0.35), new Vec3(0.0, 0.1, 0.5), 7.5 * t * claw * s.spur, 1.5 * t);
		for (int i = 0; i < j.fingers.length; i++) {
			Vec3[] finger = j.fingers[i];
			double root = (1.45 - 0.12 * i) * t;
			for (int k = 0, next; k < ALONG; k = next) {
				next = few ? Math.min(ALONG, k + 3) : k + 1;
				out.rod(finger[k], finger[next], root * girth(k), root * girth(next), Pen.FINGER);
			}
			if (few) {
				continue;
			}
			hook(out, finger[ALONG], finger[ALONG].subtract(finger[ALONG - 1]), new Vec3(0.0, 0.35, 0.1), (5.0 - 0.5 * i) * t * claw, root * girth(ALONG));
		}
		// the thumb: up and out of the wrist, hooking forward over the leading edge
		Vec3 on = j.wrist.subtract(j.elbow).normalize();
		hook(out, j.wrist, on.scale(0.5).add(0.0, -1.0, -0.1), on.scale(0.55).add(0.0, 0.25, -0.35), 13.0 * t * claw * s.thumb, 1.7 * t);
	}

	/** How thick a finger is at its {@code k}th joint (of its root): narrowing, with a knuckle a third and two thirds down. */
	private static double girth(int k) {
		return 1.0 - 0.78 * k / ALONG + (k == 3 ? 0.28 : k == 5 ? 0.16 : 0.0);
	}

	/** A length of arm, swelling to its muscle a third of the way down. */
	private static void limb(Pen out, Vec3 from, Vec3 to, double start, double muscle, double end) {
		Vec3 swell = from.lerp(to, 0.35), narrow = from.lerp(to, 0.75);
		out.rod(from, swell, start, muscle, Pen.ARM);
		out.rod(swell, narrow, muscle, end * 1.1, Pen.ARM);
		out.rod(narrow, to, end * 1.1, end, Pen.ARM);
	}

	/** A claw {@code length} long from a point, setting off {@code way} and curling toward {@code curl}. */
	private static void hook(Pen out, Vec3 from, Vec3 way, Vec3 curl, double length, double thick) {
		Vec3 at = from, heading = way.normalize();
		for (int k = 0; k < 3; k++) {
			Vec3 next = at.add(heading.scale(length / 3.0));
			out.rod(at, next, thick * (1.0 - k * 0.33), thick * Math.max(0.0, 0.67 - k * 0.335), Pen.CLAW);
			at = next;
			heading = heading.add(curl.scale(0.7)).normalize();
		}
	}
}
