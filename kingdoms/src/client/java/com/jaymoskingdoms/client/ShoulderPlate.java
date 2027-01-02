package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.bb.BbModel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A plate that stands over the shoulder on a bone of its own, under the arm's ({@link ReverentLayer}). It turned with the arm all the way, so an
 * arm stretched out ahead (crawling, lying limp, getting up) put it into the wearer's face. It goes with the arm as far as {@link #FREE}, which is
 * all of walking, and less than the arm beyond that, as a plate on straps does; an arm turned right round has it turned right round too
 * ({@link #turn}), or it would leap from one side to the other there.
 */
final class ShoulderPlate {
	/** Up to where a plate goes with its arm, up to where it lags, and by how much of the arm's turn it still goes in between (radians). */
	static final float FREE = 0.6F, LAGS = 2.5F, SHARE = 0.35F;
	/** Nothing that reaches lower than this down the arm is such a plate, but a sleeve (pixels from the arm's joint). */
	private static final float LOWEST = 5.0F;
	// (the render thread's own, used over and over)
	private static final Quaternionf ARM = new Quaternionf(), BACK = new Quaternionf();
	private static final Vector3f AT = new Vector3f(), EULER = new Vector3f();

	/** The plate, and the bone between it and the arm. */
	private final ModelPart plate, on;
	private final boolean right;

	private ShoulderPlate(ModelPart plate, ModelPart on, boolean right) {
		this.plate = plate;
		this.on = on;
		this.right = right;
	}

	/** {@code model}'s plates on the two arms' bones; empty for most. */
	static List<ShoulderPlate> of(BbModel model, String rightArm, String leftArm) {
		List<ShoulderPlate> out = new ArrayList<>();
		for (String arm : List.of(rightArm, leftArm)) {
			ModelPart on = model.find(arm);
			if (on != null && straight(on.getInitialPose())) {
				model.children(arm).forEach((name, plate) -> {
					float[] box = model.bounds(name);
					if (box != null && straight(plate.getInitialPose()) && box[3] + plate.getInitialPose().y() + on.getInitialPose().y() < LOWEST) {
						out.add(new ShoulderPlate(plate, on, arm.equals(rightArm)));
					}
				});
			}
		}
		return List.copyOf(out);
	}

	private static boolean straight(PartPose pose) {
		return pose.xRot() == 0.0F && pose.yRot() == 0.0F && pose.zRot() == 0.0F;
	}

	/** How far a plate is turned when its arm is turned by {@code arm} from hanging down (radians, both). */
	static float turn(float arm) {
		if (arm <= FREE) {
			return arm;
		}
		if (arm <= LAGS) {
			return FREE + (arm - FREE) * SHARE;
		}
		float lagged = FREE + (LAGS - FREE) * SHARE;
		return lagged + (arm - LAGS) * ((float)Math.PI - lagged) / ((float)Math.PI - LAGS);
	}

	/** Set by {@code piece}'s arm as it is now. */
	void hang(HumanoidModel<?> piece) {
		ModelPart body = piece.body, arm = this.right ? piece.rightArm : piece.leftArm;
		PartPose made = this.plate.getInitialPose();
		ARM.rotationZYX(body.zRot, body.yRot, body.xRot).conjugate().mul(BACK.rotationZYX(arm.zRot, arm.yRot, arm.xRot));
		if (ARM.w < 0.0F) {
			ARM.set(-ARM.x, -ARM.y, -ARM.z, -ARM.w);
		}
		float sin = (float)Math.sqrt(ARM.x * ARM.x + ARM.y * ARM.y + ARM.z * ARM.z), by = 2.0F * (float)Math.atan2(sin, ARM.w), back = turn(by) - by;
		if (back > -1.0E-4F || sin < 1.0E-4F) {
			this.plate.loadPose(made);
			return;
		}
		// (about the arm's joint, not the plate's own bone)
		BACK.rotationAxis(back, ARM.x / sin, ARM.y / sin, ARM.z / sin);
		float x = this.on.x, y = this.on.y, z = this.on.z;
		BACK.transform(AT.set(x + made.x(), y + made.y(), z + made.z()));
		BACK.getEulerAnglesZYX(EULER);
		this.plate.setPos(AT.x - x, AT.y - y, AT.z - z);
		this.plate.setRotation(EULER.x, EULER.y, EULER.z);
	}
}
