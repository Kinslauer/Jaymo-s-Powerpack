package com.jaymospowers.client.fight;

import com.jaymospowers.fight.anim.BodyRig;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The arms of one frame once a change of pose is eased ({@link PoseEase}): kept out of the chest and the head ({@link ArmClear}),
 * and a weapon that a fight's pose draws off its {@link BodyRig} taken along, so it stays in the fists. The sums of {@link PoseGuard}.
 */
final class HeldArms {
	/** The arms among {@link PoseEase}'s parts. */
	static final int RIGHT = 2, LEFT = 3;

	// (the render thread's own, used over and over)
	private static final ArmClear CLEAR = new ArmClear();
	private static final ArmClear.Limb ONE = new ArmClear.Limb(), OTHER = new ArmClear.Limb();

	private HeldArms() {
	}

	/**
	 * {@code now} is {@code posed} eased, {@code left} of the change still to go. {@code held}: the fight's pose if its weapon is
	 * drawn off the rig, which then goes along with the fist; {@code fight}: that pose either way.
	 */
	static void lay(PoseEase.Parts posed, PoseEase.Parts now, SwingPose.@Nullable Posed held, SwingPose.@Nullable Posed fight, float left, boolean clear,
		float[] chest, float[] head, float[] right, float[] leftArm) {
		int main = held == null ? 0 : held.hand > 0 ? RIGHT : LEFT, other = RIGHT + LEFT - main;
		boolean both = held != null && held.hold.both() && !held.offFree && held.shieldSide == 0 && held.wardSide == 0;
		boolean pair = held != null && held.rig.second != null;
		if (held != null && left > 0.0F) {
			if (both) {
				// the other hand goes back to its own place on the weapon as the change runs out
				Vector3f fist = posed.turn[other].transform(fist(other, right, leftArm)).add(posed.at[other]);
				with(posed, now, main, fist);
				Vector3f is = now.turn[other].transform(fist(other, right, leftArm)), to = fist.sub(now.at[other]);
				if (to.lengthSquared() > 1.0F) {
					now.turn[other].premul(new Quaternionf().slerp(new Quaternionf().rotationTo(is, to), 1.0F - left)).normalize();
				}
			}
			with(posed, now, main, held.rig.grip);
			held.rig.blade.premul(new Quaternionf(posed.turn[main]).conjugate().premul(now.turn[main]));
			if (pair) {
				with(posed, now, other, held.rig.offGrip);
				held.rig.offBlade.premul(new Quaternionf(posed.turn[other]).conjugate().premul(now.turn[other]));
			}
		}
		if (!clear) {
			return;
		}
		CLEAR.part(0, chest, now.at[1].x, now.at[1].y, now.at[1].z, now.turn[1]);
		CLEAR.part(1, head, now.at[0].x, now.at[0].y, now.at[0].z, now.turn[0]);
		boolean fists = fight != null && fight.hold == BodyRig.Grip.FISTS;
		limb(ONE, now, RIGHT, right, fists ? fight.rig.rightArm.bend : 0.0F);
		limb(OTHER, now, LEFT, leftArm, fists ? fight.rig.leftArm.bend : 0.0F);
		if (fists) {
			// (bent arms, as quick as a punch: swung out, they'd come out now this way, now that)
			Vector3f way = now.turn[1].transform(new Vector3f(0, 0, -1));
			CLEAR.ahead(ONE, null, way);
			CLEAR.ahead(OTHER, null, way);
		} else if (held != null) {
			ArmClear.Limb mine = main == RIGHT ? ONE : OTHER, others = main == RIGHT ? OTHER : ONE;
			Vector3f way = now.turn[1].transform(new Vector3f(0, 0, -1));
			held.rig.grip.fma(CLEAR.ahead(mine, both ? others : null, way), way);
			if (pair) {
				held.rig.offGrip.fma(CLEAR.ahead(others, null, way), way);
			} else if (!both) {
				CLEAR.swing(others);
			}
		} else {
			CLEAR.swing(ONE);
			CLEAR.swing(OTHER);
		}
		now.at[RIGHT].set(ONE.x, ONE.y, ONE.z);
		now.turn[RIGHT].set(ONE.turn);
		now.at[LEFT].set(OTHER.x, OTHER.y, OTHER.z);
		now.turn[LEFT].set(OTHER.turn);
	}

	private static void limb(ArmClear.Limb limb, PoseEase.Parts now, int part, float[] box, float bend) {
		limb.set(box, part == RIGHT ? -1 : 1, now.at[part].x, now.at[part].y, now.at[part].z, now.turn[part], bend);
	}

	private static Vector3f fist(int arm, float[] right, float[] left) {
		float[] box = arm == RIGHT ? right : left;
		return new Vector3f((box[0] + box[3]) * 0.5F, BodyRig.FIST, 0.0F);
	}

	/** {@code point} taken along from where {@code part} was to where it is. */
	private static void with(PoseEase.Parts posed, PoseEase.Parts now, int part, Vector3f point) {
		point.sub(posed.at[part]).rotate(new Quaternionf(posed.turn[part]).conjugate()).rotate(now.turn[part]).add(now.at[part]);
	}
}
