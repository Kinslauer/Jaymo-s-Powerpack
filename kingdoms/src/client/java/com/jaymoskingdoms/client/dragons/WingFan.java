package com.jaymoskingdoms.client.dragons;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;
import java.util.Map;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Shuts the wings of one of Saint's dragons on the ground, over whatever its animation did with them: two arm bones, then
 * a hand whose finger bones close like a fan, each lying just off the one before. Saint's own clips for a walk, a bite or
 * a stamp say nothing of the wings, which would otherwise spring to their full span as modelled; his files stay as he made
 * them. Laid as {@link WingBoards} lays its boards.
 */
final class WingFan {
	/** One finger bone: where it points along the modelled wing, and where it points once shut (degrees from the hand). */
	record Finger(String bone, float from, float to) {
	}

	/** How far each finger lies off the one before (pixels). */
	static final float APART = 0.35F;

	private final String body;
	/** The arm's two bones and the hand's fingers, without their side's name. */
	private final String[] arm;
	private final Finger[] fingers;
	/** How the upper arm, the forearm and the hand lie shut (length, then skin's trail). */
	private final float[][] lay;
	private final float sway;

	WingFan(String body, String[] arm, float[][] lay, float sway, Finger... fingers) {
		this.body = body;
		this.arm = arm;
		this.lay = lay;
		this.sway = sway;
		this.fingers = fingers;
	}

	/** Ignivorus's wings: drawn in against his sides, the fingers bundled up and back over his hips. */
	static WingFan ignivorus() {
		return new WingFan("heightController", new String[] {"wing", "wingjoint"},
			new float[][] {{0.30F, 0.80F, 1.0F, -0.5F, -0.6F, 0.5F}, {0.10F, -1.0F, -0.42F, -0.12F, 0.1F, 1.0F}, {0.05F, 0.42F, 1.0F, -0.24F, -1.0F, 0.42F}}, 0.03F,
			new Finger("innerphalanges", 88.0F, 20.0F), new Finger("phalanges", 60.0F, 14.0F), new Finger("middlephalanges", 30.0F, 8.0F),
			new Finger("outerphalanges", 2.0F, 2.0F));
	}

	/**
	 * Part of the way from one turn to another by way of how the bone was modelled: a finger shuts through more than half a
	 * turn, and the shortest way would change sides as it went.
	 */
	private static Quaternionf by(GeoBone bone, Quaternionf from, Quaternionf to, float part) {
		Quaternionf made = new Quaternionf().rotationZYX(bone.baseRotZ(), bone.baseRotY(), bone.baseRotX()), back = new Quaternionf(made).conjugate();
		Quaternionf off = new Quaternionf().slerp(from.mul(back), 1.0F - part), on = new Quaternionf().slerp(to.mul(back), part);
		return on.mul(off).mul(made);
	}

	/** Shuts both wings {@code shut} of the way (0 leaves them as animated), breathing with its {@code age}. */
	void pose(BakedGeoModel model, BoneSnapshots snapshots, float shut, float age) {
		if (shut <= 0.0F) {
			return;
		}
		Map<String, GeoBone> bones = model.boneLookup().get();
		float breath = Mth.sin(age * Mth.TWO_PI / 50.0F) * this.sway;
		for (int side = -1; side <= 1; side += 2) {
			String name = side < 0 ? "left" : "right";
			// how the bone it hangs on lies once shut: each shuts on its own joint, whatever the ones before it are still doing
			Quaternionf on = new Quaternionf();
			for (int n = 0; n < this.arm.length + this.fingers.length; n++) {
				boolean arm = n < this.arm.length;
				Finger finger = arm ? null : this.fingers[n - this.arm.length];
				GeoBone bone = bones.get(name + (arm ? this.arm[n] : finger.bone));
				if (bone == null) {
					return;
				}
				float[] b = this.lay[Math.min(n, this.arm.length)];
				Quaternionf lie = WingBoards.board(1.0F, b[0] + (n == 0 ? breath : 0.0F), b[1], b[2], b[3], b[4], b[5]);
				if (!arm) {
					lie.rotateY((finger.from - finger.to) * Mth.DEG_TO_RAD);
				}
				if (side < 0) {
					// the other wing is this one in a mirror
					lie.set(lie.x, -lie.y, -lie.z, lie.w);
				}
				Quaternionf from = n == 0 ? WingBoards.within(bone.parent(), this.body, snapshots).conjugate() : on.conjugate(new Quaternionf());
				on.set(lie);
				BoneSnapshot snap = snapshots.get(bone);
				Quaternionf turn = WingBoards.turn(bone, snap), to = new Quaternionf(from).mul(lie);
				WingBoards.set(bone, snap, arm ? turn.slerp(to, shut) : by(bone, turn, to, shut));
				float left = 1.0F - shut;
				Vector3f step = from.transform(new Vector3f(arm ? 0.0F : APART * (n - this.arm.length) * side * shut, 0.0F, 0.0F));
				snap.setTranslation(snap.getTranslateX() * left - step.x, snap.getTranslateY() * left + step.y, snap.getTranslateZ() * left + step.z);
				String next = n + 1 < this.arm.length ? this.arm[n + 1] : n + 1 - this.arm.length < this.fingers.length ? this.fingers[n + 1 - this.arm.length].bone : "";
				for (GeoBone child : bone.children()) {
					if (!child.name().equals(name + next)) {
						BoneSnapshot flap = snapshots.get(child);
						flap.setRotation(flap.getRotX() * left, flap.getRotY() * left, flap.getRotZ() * left);
					}
				}
			}
		}
	}
}
