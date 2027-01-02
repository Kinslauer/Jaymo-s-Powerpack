package com.jaymoskingdoms.client.dragons;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;
import com.jaymoskingdoms.dragons.WindDragon;
import java.util.Map;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Drives a GeckoLib dragon's wings from its state instead of its animations, for a wing made of three stiff boards
 * (shoulder, forearm, hand). In the air the beat leaves the shoulder and runs out, each board a little behind the one
 * before it, drawn in as it rises; gliding, the boards are held out and breathe. On the ground they fold along its
 * flanks, one over the next, and swing open when it roars, warns someone off or lands ({@link WindDragon#wingsAnim}).
 * Each board is laid by where its length points and where its skin trails, in the space of the body bone it hangs from
 * (x out to the wing's own side, y up, z behind), then turned into that bone's own angles, so the body can pitch and sway
 * underneath. A hatchling's wings are short, and grow with it.
 */
final class WingBoards {
	/** How far the stroke is held back from a plain sine: a quick drive down, a slower lift. */
	static final float DRIVE = 0.35F;
	/** A hatchling's wings, just hatched and all but grown, of the full wing; and how hard it flutters them. */
	static final float HATCHED = 0.5F, FLEDGED = 0.85F, FLUTTER = 2.2F;
	/** How much of its full beat is left in a glide. */
	static final float GLIDE_BEAT = 0.12F;
	/** A wing let down for a rider to climb: how far below level it slopes (degrees), and how far back it lies. */
	static final float RAMP_DOWN = -26.0F, RAMP_BACK = 12.0F;

	/** One side's boards, root to tip, and the side they're on (+1 or -1 along x). */
	record Side(String[] boards, float sign) {
	}

	/**
	 * How it beats (degrees): each board's rest rise ({@code hold}), how far it swings ({@code beat}), how it's drawn in as
	 * it rises ({@code tuck}: forearm and hand down, then back), how far back it lies ({@code back}), how its skin lags the
	 * stroke ({@code twist}); {@code late} is how far each board trails the one before (radians).
	 */
	record Beat(float late, float[] hold, float[] beat, float[] tuck, float[] back, float[] twist) {
	}

	/** A pose: each board's length (x, y, z) and its skin's trail (x, y, z); {@code sway} breathes the first board's x. */
	record Lay(float[][] boards, float sway) {
	}

	/** What the dragon is doing with them this frame. {@code own}: how much of them is ours (the rest is its animation's). */
	record Stance(float fly, float glide, float flap, float open, float ramp, float age, boolean baby, float grown, float own) {
	}

	private final String body;
	private final Side[] sides;
	private final Beat beat;
	private final Lay fold, flare;
	/** How far each board stands off the one under it when folded (pixels). */
	private final float[] off;

	WingBoards(String body, Side one, Side two, Beat beat, Lay fold, Lay flare, float... off) {
		this.body = body;
		this.sides = new Side[] {one, two};
		this.beat = beat;
		this.fold = fold;
		this.flare = flare;
		this.off = off;
	}

	/** Notus's and Boreas's wings: folded down along the flanks like a cloak, flung open high, beaten from the shoulder out to the tip. */
	static WingBoards fireDragon() {
		return new WingBoards("body", new Side(new String[] {"leftAla", "ala1", "ala2"}, 1.0F),
			new Side(new String[] {"righAla", "ala3", "ala4"}, -1.0F),
			new Beat(0.55F, new float[] {10.0F, 4.0F, -6.0F}, new float[] {30.0F, 24.0F, 26.0F}, new float[] {14.0F, 34.0F, 16.0F, 30.0F},
				new float[] {4.0F, 2.0F, 10.0F}, new float[] {16.0F, 26.0F, 38.0F}),
			new Lay(new float[][] {{0.22F, 0.34F, 1.0F, -0.35F, -1.0F, 0.34F}, {0.06F, -0.30F, -1.0F, -0.25F, -1.0F, 0.30F}, {0.04F, 0.05F, 1.0F, -0.30F, -1.0F, 0.05F}}, 0.02F),
			new Lay(new float[][] {way(38.0F, 18.0F, 0.0F, -0.55F, 1.0F), way(30.0F, -8.0F, 0.0F, -0.8F, 1.0F),
				way(2.0F, 28.0F, 0.0F, -1.0F, 0.9F)}, 0.0F),
			0.0F, 1.6F, 1.6F);
	}

	/** The Aether Dragon's feathered wings: shut along its sides, flung open to warn, and a high, wide beat whose tips follow through. */
	static WingBoards aetherDragon() {
		return new WingBoards("body2", new Side(new String[] {"wing_right3", "wing_right4", "wingtip_right"}, 1.0F),
			new Side(new String[] {"wing_left", "wing_left2", "wingtip_left"}, -1.0F),
			new Beat(0.5F, new float[] {20.0F, 10.0F, 0.0F}, new float[] {42.0F, 30.0F, 28.0F}, new float[] {12.0F, 30.0F, 14.0F, 26.0F},
				new float[] {3.0F, 0.0F, 8.0F}, new float[] {14.0F, 22.0F, 32.0F}),
			new Lay(new float[][] {{0.10F, 0.10F, 1.0F, -0.25F, -1.0F, 0.10F}, {0.05F, -0.10F, -1.0F, -0.16F, -1.0F, -0.10F}, {0.03F, -0.05F, 1.0F, -0.22F, -1.0F, 0.05F}}, 0.02F),
			new Lay(new float[][] {way(42.0F, 22.0F, 0.0F, -0.5F, 1.0F), way(40.0F, -6.0F, 0.0F, -0.75F, 1.0F),
				way(12.0F, 24.0F, 0.0F, -0.9F, 0.9F)}, 0.0F),
			0.0F, 2.2F, 2.2F);
	}

	/** A board pointing {@code rise} degrees up and {@code sweep} degrees back. */
	static float[] way(float rise, float sweep, float cx, float cy, float cz) {
		float r = rise * Mth.DEG_TO_RAD, s = sweep * Mth.DEG_TO_RAD;
		return new float[] {Mth.cos(r) * Mth.cos(s), Mth.sin(r), Mth.cos(r) * Mth.sin(s), cx, cy, cz};
	}

	/** A board's turn: its length along {@code d}, its skin trailing along {@code c} (squared to it), on side {@code sign}. */
	static Quaternionf board(float sign, float dx, float dy, float dz, float cx, float cy, float cz) {
		Vector3f d = new Vector3f(dx, dy, dz).normalize();
		Vector3f c = new Vector3f(cx, cy, cz);
		c.fma(-c.dot(d), d).normalize();
		Vector3f up = new Vector3f(c).cross(d);
		// the other wing is this one in a mirror
		Matrix3f m = new Matrix3f(d.x, sign * d.y, sign * d.z, sign * up.x, up.y, up.z, sign * c.x, c.y, c.z);
		return new Quaternionf().setFromNormalized(m);
	}

	private static Quaternionf board(float sign, float[] b, float sway) {
		return board(sign, b[0] + sway, b[1], b[2], b[3], b[4], b[5]);
	}

	/** Board {@code n} at {@code phase} of the beat (radians), {@code power} of a full stroke. */
	Quaternionf flying(int n, float sign, float phase, float power) {
		Beat k = this.beat;
		float a = phase + DRIVE * Mth.cos(phase);
		float rising = Math.max(0.0F, Mth.cos(a)) * power;
		float swing = Mth.sin(a - n * k.late) * power, speed = Mth.cos(a - n * k.late) * power;
		float rise = k.hold[n] + k.beat[n] * swing - (n > 0 ? k.tuck[n - 1] * rising : 0.0F);
		float sweep = k.back[n] + (n > 0 ? k.tuck[n + 1] * rising : -0.3F * k.beat[0] * swing);
		float lag = k.twist[n] * speed * Mth.DEG_TO_RAD;
		float[] d = way(rise, sweep, 0.0F, -Mth.sin(lag) - 0.04F, Mth.cos(lag));
		return board(sign, d, 0.0F);
	}

	private static float ease(float x) {
		float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Lays both wings for {@code s}, over whatever its animation did with them. */
	void pose(BakedGeoModel model, BoneSnapshots snapshots, Stance s) {
		if (s.own <= 0.0F) {
			return;
		}
		Map<String, GeoBone> bones = model.boneLookup().get();
		float fly = ease(s.fly), open = ease(s.open) * (1.0F - fly), ramp = ease(s.ramp) * (1.0F - fly);
		float shut = (1.0F - fly) * (1.0F - open) * (1.0F - ramp) * s.own;
		float power = Mth.lerp(s.glide, 1.0F, GLIDE_BEAT);
		// flung open they shiver; a hatchling's flap for all they're worth
		float shiver = s.baby ? Mth.sin(s.age * 0.8F) * FLUTTER : Mth.sin(s.age * 0.25F) * 0.5F + Mth.sin(s.age * 0.7F) * 0.25F;
		float breath = Mth.sin(s.age * 0.105F) * this.fold.sway;
		for (Side side : this.sides) {
			for (int n = 0; n < side.boards.length; n++) {
				GeoBone bone = bones.get(side.boards[n]);
				if (bone == null) {
					return;
				}
				Quaternionf lie = board(side.sign, this.fold.boards[n], n == 0 ? breath : 0.0F);
				if (open > 0.0F) {
					float[] f = this.flare.boards[n];
					float lift = shiver * (2.0F + n * 1.5F) * Mth.DEG_TO_RAD;
					lie.slerp(board(side.sign, f[0], f[1] + lift, f[2], f[3], f[4], f[5]), open);
				}
				if (ramp > 0.0F) {
					lie.slerp(board(side.sign, way(RAMP_DOWN, RAMP_BACK, 0.0F, 0.0F, 1.0F), 0.0F), ramp);
				}
				if (fly > 0.0F) {
					lie.slerp(flying(n, side.sign, s.flap, power), fly);
				}
				lay(bone, snapshots, lie, s.own, n < this.off.length ? this.off[n] * shut * side.sign : 0.0F);
				if (n == 0 && s.baby) {
					float size = Mth.lerp(s.grown, HATCHED, FLEDGED);
					snapshots.get(bone).setScale(size, size, size);
				}
				// what hangs on a board keeps its own turn on it
				for (GeoBone child : bone.children()) {
					if (n + 1 >= side.boards.length || !child.name().equals(side.boards[n + 1])) {
						BoneSnapshot flap = snapshots.get(child);
						float left = 1.0F - s.own;
						flap.setRotation(flap.getRotX() * left, flap.getRotY() * left, flap.getRotZ() * left);
					}
				}
			}
		}
	}

	/** Turns {@code bone} to lie as {@code lie} in the body bone's space, {@code own} of the way from its animation's turn. */
	private void lay(GeoBone bone, BoneSnapshots snapshots, Quaternionf lie, float own, float out) {
		Quaternionf from = within(bone.parent(), this.body, snapshots).conjugate();
		Quaternionf turn = new Quaternionf(from).mul(lie);
		BoneSnapshot snap = snapshots.get(bone);
		if (own < 1.0F) {
			turn = turn(bone, snap).slerp(turn, own);
		}
		set(bone, snap, turn);
		Vector3f step = from.transform(new Vector3f(out, 0.0F, 0.0F));
		float left = 1.0F - own;
		snap.setTranslation(snap.getTranslateX() * left - step.x, snap.getTranslateY() * left + step.y, snap.getTranslateZ() * left + step.z);
	}

	/** How {@code bone} is turned within {@code body}'s space, as posed so far. */
	static Quaternionf within(GeoBone bone, String body, BoneSnapshots snapshots) {
		if (bone == null || bone.name().equals(body)) {
			return new Quaternionf();
		}
		return within(bone.parent(), body, snapshots).mul(turn(bone, snapshots.get(bone)));
	}

	/** A bone's whole turn: as modelled and as posed. */
	static Quaternionf turn(GeoBone bone, BoneSnapshot snap) {
		return turn(bone, snap, new Quaternionf());
	}

	/** The same, set in {@code into}. */
	static Quaternionf turn(GeoBone bone, BoneSnapshot snap, Quaternionf into) {
		return into.rotationZYX(bone.baseRotZ() + snap.getRotZ(), bone.baseRotY() + snap.getRotY(), bone.baseRotX() + snap.getRotX());
	}

	/** Poses a bone so its whole turn is {@code turn}. */
	static void set(GeoBone bone, BoneSnapshot snap, Quaternionf turn) {
		set(bone, snap, turn, new Vector3f());
	}

	/** The same, worked out in {@code angles}. */
	static void set(GeoBone bone, BoneSnapshot snap, Quaternionf turn, Vector3f angles) {
		turn.normalize().getEulerAnglesZYX(angles);
		snap.setRotation(angles.x - bone.baseRotX(), angles.y - bone.baseRotY(), angles.z - bone.baseRotZ());
	}
}
