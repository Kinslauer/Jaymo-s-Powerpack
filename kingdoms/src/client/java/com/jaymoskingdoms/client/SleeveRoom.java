package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.bb.BbModel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A sleeve of plate ({@link ReverentLayer}) whose arm is turned in over the chest went into the breastplate by the arm's share and its own. It
 * gives on the arm, away from the breastplate by as much as it would go further in than it was made, and no further than it covers the arm.
 */
final class SleeveRoom {
	/** The most it gives, and how much of it stays over the arm's own face (pixels). */
	private static final float GIVES = 1.25F, COVERS = 0.3F;
	/** The arm from the shoulder to the elbow: its inner and outer face, how high it starts, where it's bent, half as deep as it is (pixels from its joint). */
	private static final float INNER = 1.0F, OUTER = 3.0F, UP = 2.0F, ELBOW = 4.0F, DEEP = 2.0F;
	private static final Quaternionf ARM = new Quaternionf(), BODY = new Quaternionf();
	private static final Vector3f AT = new Vector3f();

	private final ModelPart sleeve;
	private final boolean right;
	/** How much further than the arm it reaches: inward, outward, up, and before and behind. */
	private final float in, out, up, deep;

	private SleeveRoom(ModelPart sleeve, boolean right, float[] room) {
		this.sleeve = sleeve;
		this.right = right;
		this.in = room[0];
		this.out = room[1];
		this.up = room[2];
		this.deep = room[3];
	}

	/** {@code model}'s two sleeves, as far as they have room round the arm. */
	static List<SleeveRoom> of(BbModel model, String rightArm, String leftArm) {
		List<SleeveRoom> out = new ArrayList<>();
		for (String name : List.of(rightArm, leftArm)) {
			ModelPart on = model.find(name);
			if (on != null && !WaistDrape.turned(on)) {
				boolean right = name.equals(rightArm);
				float[] room = room(model.quads(name), on.getInitialPose(), right ? 1.0F : -1.0F);
				if (room != null) {
					out.add(new SleeveRoom(on, right, room));
				}
			}
		}
		return List.copyOf(out);
	}

	/** Of the boxes that go right round the arm, the room in the closest; null if none does. */
	private static float @Nullable [] room(List<float[]> quads, PartPose at, float inward) {
		float[] room = null;
		for (int start = 0; start < quads.size(); start += 6) {
			List<float[]> box = WaistDrape.moved(quads.subList(start, Math.min(start + 6, quads.size())), at.x(), at.y(), at.z());
			float in = WaistDrape.most(box, 0, inward) - INNER, out = WaistDrape.most(box, 0, -inward) - OUTER,
				deep = Math.min(WaistDrape.most(box, 2, 1.0F), WaistDrape.most(box, 2, -1.0F)) - DEEP, up = WaistDrape.most(box, 1, -1.0F) - UP;
			if (in > COVERS && out > COVERS && deep > COVERS && up > COVERS) {
				if (room == null) {
					room = new float[] {in, out, up, deep};
				} else {
					room[0] = Math.min(room[0], in);
					room[1] = Math.min(room[1], out);
					room[2] = Math.min(room[2], up);
					room[3] = Math.min(room[3], deep);
				}
			}
		}
		return room;
	}

	/** Set by {@code piece}'s arm as it is now. */
	void hang(HumanoidModel<?> piece) {
		ModelPart body = piece.body, arm = this.right ? piece.rightArm : piece.leftArm;
		float way = this.right ? 1.0F : -1.0F;
		BODY.rotationZYX(body.zRot, body.yRot, body.xRot).conjugate();
		float joint = BODY.transform(AT.set(arm.x - body.x, arm.y - body.y, arm.z - body.z)).x;
		BODY.mul(ARM.rotationZYX(arm.zRot, arm.yRot, arm.xRot), ARM);
		float past = 0.0F;
		for (int i = 0; i < 8; i++) {
			AT.set((i & 1) == 0 ? way * (INNER + this.in) : -way * (OUTER + this.out), (i & 2) == 0 ? -UP - this.up : ELBOW, (i & 4) == 0 ? -DEEP - this.deep : DEEP + this.deep);
			past = Math.max(past, (joint + ARM.transform(AT).x) * way + 5.0F - INNER - this.in);
		}
		this.sleeve.loadPose(this.sleeve.getInitialPose());
		if (past <= 0.0F) {
			return;
		}
		ARM.conjugate().transform(AT.set(-way * Math.min(past, GIVES), 0.0F, 0.0F));
		// (it covers the arm wherever it's moved to: toward its inner face as far as it has room at the outer, and so on)
		float across = AT.x * way;
		this.sleeve.x += way * Math.clamp(across, COVERS - this.in, this.out - COVERS);
		this.sleeve.y += Math.clamp(AT.y, -UP, this.up - COVERS);
		this.sleeve.z += Math.clamp(AT.z, COVERS - this.deep, this.deep - COVERS);
	}
}
