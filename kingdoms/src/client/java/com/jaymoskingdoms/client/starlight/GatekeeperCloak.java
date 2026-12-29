package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.starlight.boss.TendrilFeet;
import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The Gatekeeper's cloak (Andy: "The long defense film shows a white cloak with a tendril cape. The gatekeeper should fight with a
 * similar one", and of its tendrils: "when the gatekeeper's suit goes white so too should the tendrils"). Made as the film's is
 * ({@code films.FilmActorRenderer}): whole and white on his back while he's calm, and whenever he leaps; in a fight all but its shoulders is apart,
 * in tendrils as white as it is that move by themselves, and cords
 * of the same run out from his shoulders to whoever he lashes at ({@link TheGatekeeper#EVENT_LASH}) or holds; four thick ones
 * carry him ({@link TheGatekeeper#STALK}), and a ring of them goes out when he bursts ({@link TheGatekeeper#BURST}). It's his own model with only
 * the cloak on it, so it goes with every move he makes.
 */
final class GatekeeperCloak extends TheGatekeeperModel {
	private static final int FOLDS = 4, TENDRILS = 5, JOINTS = 6, CORDS = 4, LEGS = TendrilFeet.COUNT, SPIKES = 12;
	/** How long the cords take to run out, and to come back (ticks). */
	private static final float OUT = TheGatekeeper.LASH_TICKS, BACK = 8.0F;
	private static final float JOINT = 4.6F;

	private final ModelPart[] folds = new ModelPart[FOLDS], cords = new ModelPart[CORDS], spikes = new ModelPart[SPIKES];
	/** Those that carry him, each in two: from his back to the knee, and on to the tip. */
	private final ModelPart[][] legs = new ModelPart[LEGS][2];
	private final ModelPart[][] tendrils = new ModelPart[TENDRILS][JOINTS];

	GatekeeperCloak() {
		super(mesh().bakeRoot());
		ModelPart body = this.root().getChild("root").getChild("body"), at = body;
		for (int i = 0; i < FOLDS; i++) {
			at = this.folds[i] = at.getChild("cape_" + i);
		}
		for (int t = 0; t < TENDRILS; t++) {
			at = body;
			for (int j = 0; j < JOINTS; j++) {
				at = this.tendrils[t][j] = at.getChild("tendril_" + t + "_" + j);
			}
		}
		for (int c = 0; c < CORDS; c++) {
			this.cords[c] = this.root().getChild("cord_" + c);
		}
		for (int i = 0; i < LEGS; i++) {
			this.legs[i][0] = this.root().getChild("thigh_" + i);
			this.legs[i][1] = this.root().getChild("shin_" + i);
		}
		for (int i = 0; i < SPIKES; i++) {
			this.spikes[i] = this.root().getChild("spike_" + i);
		}
	}

	/** A limb a block long, going from this wide to that. */
	private static CubeListBuilder limb(float wide, float tip) {
		CubeListBuilder limb = CubeListBuilder.create();
		for (int k = 0; k < 4; k++) {
			float w = Mth.lerp(k / 3.0F, wide, tip);
			limb.texOffs(34, k * 9).addBox(-w / 2.0F, -w / 2.0F, -(k + 1) * 4.0F - 0.2F, w, w, 4.4F);
		}
		return limb;
	}

	/** Lays one of {@link #limb}'s from one place to another (both on the model, in its own units). */
	private static void lay(ModelPart limb, float x, float y, float z, float tx, float ty, float tz) {
		float dx = tx - x, dy = ty - y, dz = tz - z, length = Math.max(0.5F, Mth.sqrt(dx * dx + dy * dy + dz * dz));
		limb.visible = true;
		limb.setPos(x, y, z);
		limb.yRot = (float) Math.atan2(-dx, -dz);
		limb.xRot = (float) Math.asin(Mth.clamp(dy / length, -1.0F, 1.0F));
		limb.zScale = length / 16.0F;
	}

	private static LayerDefinition mesh() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot().addOrReplaceChild("root", CubeListBuilder.create(), PartPose.offset(0.0F, 12.0F, 0.0F));
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		// (nothing on these: they're here for his moves to turn)
		body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, -10.0F, 0.0F)).addOrReplaceChild("left_hand", CubeListBuilder.create(), PartPose.ZERO);
		body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, -10.0F, 0.0F)).addOrReplaceChild("right_hand", CubeListBuilder.create(), PartPose.ZERO);
		body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, -12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(2.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-2.0F, 0.0F, 0.0F));
		// the cloak whole, widening to the hem
		PartDefinition at = body;
		for (int i = 0; i < FOLDS; i++) {
			int wide = 10 + i;
			at = at.addOrReplaceChild("cape_" + i, CubeListBuilder.create().texOffs(0, i * 7).addBox(-wide / 2.0F, 0.0F, 0.0F, wide, i == FOLDS - 1 ? 5.0F : 6.0F, 1.0F),
				i == 0 ? PartPose.offset(0.0F, -12.2F, 2.5F) : PartPose.offset(0.0F, 6.0F, 0.0F));
		}
		// and apart: each thinner to its point
		for (int t = 0; t < TENDRILS; t++) {
			at = body;
			for (int j = 0; j < JOINTS; j++) {
				float wide = 2.6F * (1.0F - j / (JOINTS + 0.6F)), deep = 1.5F * (1.0F - j / (JOINTS + 1.0F));
				at = at.addOrReplaceChild("tendril_" + t + "_" + j, CubeListBuilder.create().texOffs(34 + t * 4, j * 9).addBox(-wide / 2.0F, 0.0F, -deep / 2.0F, wide, JOINT + 0.4F, deep),
					j == 0 ? PartPose.offset((t - (TENDRILS - 1) / 2.0F) * 2.0F, -11.4F + Math.abs(t - 2) * 0.8F, 2.6F) : PartPose.offset(0.0F, JOINT, 0.0F));
			}
		}
		// the cords: two strands wound round each other, a block long, stretched to what they reach
		for (int c = 0; c < CORDS; c++) {
			CubeListBuilder cord = CubeListBuilder.create();
			for (int k = 0; k < 16; k++) {
				double a = k * 0.75;
				for (int s = 0; s < 2; s++, a += Math.PI) {
					cord.texOffs(40, k * 3).addBox((float) Math.cos(a) * 0.6F - 0.45F, (float) Math.sin(a) * 0.6F - 0.45F, -k - 1.0F, 0.9F, 0.9F, 1.0F);
				}
			}
			mesh.getRoot().addOrReplaceChild("cord_" + c, cord, PartPose.offset(c % 2 == 0 ? 3.4F : -3.4F, c < 2 ? 1.0F : 5.0F, 2.0F));
		}
		for (int i = 0; i < LEGS; i++) {
			mesh.getRoot().addOrReplaceChild("thigh_" + i, limb(3.0F, 2.5F), PartPose.ZERO);
			mesh.getRoot().addOrReplaceChild("shin_" + i, limb(2.4F, 0.8F), PartPose.ZERO);
		}
		for (int i = 0; i < SPIKES; i++) {
			mesh.getRoot().addOrReplaceChild("spike_" + i, limb(2.2F, 0.5F), PartPose.ZERO);
		}
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(GatekeeperState state) {
		super.setupAnim(state);
		for (int i = 0; i < LEGS; i++) {
			this.legs[i][0].visible = this.legs[i][1].visible = false;
		}
		for (ModelPart spike : this.spikes) {
			spike.visible = false;
		}
		TheGatekeeper g = state.entity;
		if (g == null) {
			return;
		}
		int move = g.behaviorState();
		// (the Kingslayer's is a king's cape: it stays whole, and what he throws out comes from under it)
		boolean apart = g.activated() && g.stage() != TheGatekeeper.KING && move != TheGatekeeper.STEP_BACK && move != TheGatekeeper.JUMP_START && move != TheGatekeeper.JUMP_TRANSITION;
		float age = state.ageInTicks, pace = Math.min(1.0F, state.walkAnimationSpeed);
		// (apart, the fold on his shoulders stays white and whole over where they come out)
		this.folds[1].visible = !apart;
		this.folds[0].xRot = 0.5F + pace * 0.25F + Mth.sin(age * 0.11F) * 0.05F;
		for (ModelPart[] tendril : this.tendrils) {
			tendril[0].visible = apart;
		}
		if (!apart) {
			boolean sits = !g.activated() && g.standDirection() == null, leans = !g.activated() && !sits, flies = move == TheGatekeeper.JUMP_START || move == TheGatekeeper.JUMP_TRANSITION;
			for (int i = 0; i < FOLDS; i++) {
				float breath = Mth.sin(age * 0.06F - i * 0.7F) * 0.025F;
				// sitting, its lower half lies out on the ground behind him
				this.folds[i].xRot = breath + (sits ? new float[] {0.26F, 0.12F, 1.0F, 0.32F}[i] : leans ? 0.01F : flies ? new float[] {0.75F, 0.3F, 0.2F, 0.15F}[i] : 0.06F + pace * (0.5F - i * 0.1F));
			}
		}
		// (drawn in under him before they burst out)
		float into = age - g.moveAt, curl = move == TheGatekeeper.BURST ? Mth.clamp(Math.min(into / 10.0F, (TheGatekeeper.BURST_OUT + 1 - into) / 2.0F), 0.0F, 1.0F) : 0.0F;
		for (int t = 0; apart && t < TENDRILS; t++) {
			float side = (t - (TENDRILS - 1) / 2.0F) / 2.0F, own = t * 1.9F;
			for (int j = 0; j < JOINTS; j++) {
				ModelPart part = this.tendrils[t][j];
				float wave = age * (0.13F + 0.012F * t) - j * 0.75F + own;
				part.xRot = (j == 0 ? 0.95F + pace * 0.35F - Math.abs(side) * 0.15F : 0.1F) + Mth.sin(wave) * (0.1F + j * 0.055F) - curl * (j == 0 ? 0.7F : 0.45F);
				part.zRot = (j == 0 ? -side * 0.95F : -side * 0.08F) + Mth.cos(wave * 0.8F) * (0.06F + j * 0.05F);
			}
		}
		float since = age - g.lashAt;
		float reach = !g.activated() || since < 0.0F || since > OUT + BACK ? 0.0F : since < OUT ? Mth.sin(since / OUT * Mth.HALF_PI) : 1.0F - (since - OUT) / BACK;
		Vec3 at = g.lashTo;
		if (g.holding != null) {
			reach = 1.0F;
			at = g.holding.getPosition(Mth.clamp(age - g.tickCount, 0.0F, 1.0F)).add(0.0, g.holding.getBbHeight() * 0.5, 0.0);
		}
		for (int c = 0; c < CORDS; c++) {
			ModelPart cord = this.cords[c];
			// the usual trial's two, and all four when he means it
			cord.visible = reach > 0.02F && (c < 2 || g.earnest() || move == TheGatekeeper.SEIZE);
			if (!cord.visible) {
				continue;
			}
			float yaw = state.bodyRot * Mth.DEG_TO_RAD;
			Vec3 to = at.subtract(state.x, state.y + 1.3 - (c < 2 ? 0.0 : 0.25), state.z);
			double ahead = -Mth.sin(yaw) * to.x + Mth.cos(yaw) * to.z, aside = -Mth.cos(yaw) * to.x - Mth.sin(yaw) * to.z, length = Math.max(0.1, to.length());
			// (they part on the way and close on him)
			float bow = Mth.sin(reach * Mth.PI) * (c % 2 == 0 ? 0.3F : -0.3F);
			cord.yRot = (float) Math.atan2(aside, ahead) - bow;
			cord.xRot = (float) -Math.asin(Mth.clamp(to.y / length, -1.0, 1.0));
			cord.zScale = (float) length * reach;
		}
		if (move == TheGatekeeper.STALK) {
			this.carry(g, state);
		} else if (move == TheGatekeeper.BURST) {
			this.burst(into, age);
		}
	}

	/** The four that carry him, from his back over a raised knee to where each stands. */
	private void carry(TheGatekeeper g, GatekeeperState state) {
		float yaw = state.bodyRot * Mth.DEG_TO_RAD, sin = Mth.sin(yaw), cos = Mth.cos(yaw);
		for (int i = 0; i < LEGS; i++) {
			Vec3 foot = g.feet.at(i, Mth.clamp(state.ageInTicks - g.tickCount, 0.0F, 1.0F));
			if (foot == null) {
				continue;
			}
			float x = (float) (foot.x - state.x), y = (float) (foot.y - state.y), z = (float) (foot.z - state.z);
			float fx = (cos * x + sin * z) * 16.0F, fy = (1.501F - y) * 16.0F, fz = (sin * x - cos * z) * 16.0F;
			float side = i % 2 == 0 ? 1.0F : -1.0F, fromX = side * 2.6F, fromY = i < 2 ? 2.0F : 5.0F, fromZ = 3.0F;
			float kneeX = (fromX + fx) * 0.5F + side * 9.0F, kneeY = Math.min(fromY, (fromY + fy) * 0.5F) - 11.0F, kneeZ = (fromZ + fz) * 0.5F + (i < 2 ? -3.0F : 5.0F);
			lay(this.legs[i][0], fromX, fromY, fromZ, kneeX, kneeY, kneeZ);
			lay(this.legs[i][1], kneeX, kneeY, kneeZ, fx, fy, fz);
		}
	}

	/** The ring of them that goes out all round him, some low and some high, and back. */
	private void burst(float into, float age) {
		float t = into - TheGatekeeper.BURST_OUT + 1.0F, out = t < 0.0F ? 0.0F : t < 3.0F ? Mth.sin(t / 3.0F * Mth.HALF_PI) : 1.0F - Mth.clamp((t - 8.0F) / 7.0F, 0.0F, 1.0F);
		for (int i = 0; out > 0.03F && i < SPIKES; i++) {
			float turn = i * Mth.TWO_PI / SPIKES + Mth.sin(age * 0.5F + i * 2.0F) * 0.04F, tilt = new float[] {-0.1F, 0.55F, 0.2F, 0.95F}[i % 4];
			float length = (float) TheGatekeeper.BURST_RANGE * 16.0F * out * (i % 4 == 3 ? 0.75F : 1.0F), flat = Mth.cos(tilt) * length;
			lay(this.spikes[i], 0.0F, 4.0F, 2.0F, Mth.sin(turn) * flat, 4.0F - Mth.sin(tilt) * length, 2.0F - Mth.cos(turn) * flat);
		}
	}
}
