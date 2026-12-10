package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.core.Expressions;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * An expression ({@link Expressions}) drawn on a player, laid on with the ] wheel's emotes ({@link EmotePose}): each its
 * own arms, head and body, eased in and out over its {@link Expressions#TICKS}. One that backfired ends slumped, head down
 * (a belch gone wrong doubled over with a hand at the mouth; a fart gone wrong with both hands behind). Set, not added: the
 * pose may be laid twice on one model.
 */
final class ExpressionPose {
	/** Which expression and how it went, packed ({@code index << 2 | how}), and how far into it (ticks); or none. */
	static final RenderStateDataKey<Integer> WHICH = RenderStateDataKey.create(() -> "jaymoskitchen:expression");
	static final RenderStateDataKey<Float> TIME = RenderStateDataKey.create(() -> "jaymoskitchen:expression_t");

	private ExpressionPose() {
	}

	static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		float t = entity instanceof Player player ? Expressions.showingTime(player, partialTicks) : -1.0F;
		Player player = entity instanceof Player p ? p : null;
		state.setData(WHICH, t >= 0.0F && player != null ? Expressions.showing(player) << 2 | Expressions.how(player) : null);
		state.setData(TIME, t >= 0.0F ? t : null);
	}

	static boolean on(AvatarRenderState state) {
		return state.getData(WHICH) != null;
	}

	static void apply(HumanoidModel<?> h, AvatarRenderState state) {
		Integer packed = state.getData(WHICH);
		Float time = state.getData(TIME);
		if (packed == null || time == null) {
			return;
		}
		int index = packed >> 2;
		int how = packed & 3;
		if (index < 0 || index >= Expressions.NAMES.length) {
			return;
		}
		float t = time;
		float length = Expressions.TICKS[index];
		float k = EmotePose.ease(t, length);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		// a backfire: the last half slumps
		float sag = how == Expressions.BACKFIRE ? KMth.clamp((t - length * 0.45F) / 6.0F, 0.0F, 1.0F) * k : 0.0F;
		float w = k * (1.0F - sag);
		switch (Expressions.NAMES[index]) {
			case "growl" -> {
				float shake = 0.05F * Mth.sin(t * 2.2F);
				h.body.xRot = Mth.lerp(w, h.body.xRot, 0.25F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, -0.15F + shake);
				arm(h.rightArm, w, -1.05F, 0.0F, 0.45F);
				arm(h.leftArm, w, -1.05F, 0.0F, -0.45F);
			}
			case "threaten" -> {
				float jab = 0.1F * Mth.sin(t * 1.6F);
				arm(main, w, -1.6F + jab, -out * 0.1F, 0.0F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, 0.1F);
			}
			case "knuckles" -> {
				float twitch = t > 8.0F && t < 10.0F || t > 15.0F && t < 17.0F ? 0.12F : 0.0F;
				arm(h.rightArm, w, -1.15F - twitch, -0.5F, 0.0F);
				arm(h.leftArm, w, -1.15F - twitch, 0.5F, 0.0F);
			}
			case "throat" -> {
				float across = KMth.clamp((t - 6.0F) / 10.0F, 0.0F, 1.0F);
				arm(main, w, -1.95F, -out * Mth.lerp(across, 0.8F, -0.2F), 0.0F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, -0.2F);
			}
			case "roar" -> {
				h.head.xRot = Mth.lerp(w, h.head.xRot, -0.55F);
				h.body.xRot = Mth.lerp(w, h.body.xRot, -0.12F);
				arm(h.rightArm, w, -0.6F, 0.0F, 1.2F);
				arm(h.leftArm, w, -0.6F, 0.0F, -1.2F);
			}
			case "kiss" -> {
				float blow = KMth.clamp((t - 10.0F) / 5.0F, 0.0F, 1.0F);
				arm(main, w, Mth.lerp(blow, -2.05F, -1.45F), -out * Mth.lerp(blow, 0.5F, 0.0F), 0.0F);
			}
			case "wink" -> {
				h.head.zRot = Mth.lerp(w, h.head.zRot, out * 0.22F);
				arm(main, w, -1.35F, -out * 0.2F, 0.0F);
			}
			case "pose" -> {
				arm(h.rightArm, w, -0.25F, 0.0F, 0.75F);
				arm(h.leftArm, w, -0.25F, 0.0F, -0.75F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, -0.2F);
				h.head.zRot = Mth.lerp(w, h.head.zRot, -out * 0.12F);
			}
			case "follow_me" -> arm(main, w, -2.45F + 0.45F * Mth.sin(t * 0.55F), 0.0F, out * 0.1F);
			case "beckon" -> {
				float curl = Math.max(0.0F, Mth.sin(t * 0.45F));
				arm(main, w, -1.35F + 0.65F * curl, -out * 0.2F, 0.0F);
				h.head.zRot = Mth.lerp(w, h.head.zRot, out * 0.1F);
			}
			case "dance" -> {
				float beat = Mth.sin(t * 0.45F);
				h.body.yRot = Mth.lerp(w, h.body.yRot, 0.3F * beat);
				arm(h.rightArm, w, -2.4F + 0.6F * beat, 0.0F, 0.4F);
				arm(h.leftArm, w, -2.4F - 0.6F * beat, 0.0F, -0.4F);
				h.rightLeg.xRot = Mth.lerp(w, h.rightLeg.xRot, -0.5F * Math.max(0.0F, beat));
				h.leftLeg.xRot = Mth.lerp(w, h.leftLeg.xRot, -0.5F * Math.max(0.0F, -beat));
			}
			case "flex" -> {
				float pump = 0.12F * Mth.sin(t * 0.8F);
				arm(h.rightArm, w, -0.2F, 0.0F, 1.6F + pump);
				arm(h.leftArm, w, -0.2F, 0.0F, -1.6F - pump);
				h.head.xRot = Mth.lerp(w, h.head.xRot, -0.15F);
			}
			case "chicken" -> {
				float flap = 0.45F * Math.abs(Mth.sin(t * 0.9F));
				arm(h.rightArm, w, 0.25F, 0.0F, 0.35F + flap);
				arm(h.leftArm, w, 0.25F, 0.0F, -0.35F - flap);
				h.head.xRot = Mth.lerp(w, h.head.xRot, 0.25F * Mth.sin(t * 1.3F));
				h.body.xRot = Mth.lerp(w, h.body.xRot, 0.12F);
			}
			case "belch" -> {
				h.head.xRot = Mth.lerp(w, h.head.xRot, -0.3F);
				arm(main, w, -0.8F, -out * 0.5F, 0.0F);
				if (sag > 0.0F) {
					h.body.xRot = Mth.lerp(sag, h.body.xRot, 0.55F);
					arm(main, sag, -2.0F, -out * 0.55F, 0.0F);
				}
			}
			case "fart" -> {
				h.body.xRot = Mth.lerp(w, h.body.xRot, 0.3F);
				ModelPart leg = right ? h.leftLeg : h.rightLeg;
				leg.xRot = Mth.lerp(w, leg.xRot, -0.25F);
				leg.zRot = Mth.lerp(w, leg.zRot, -out * 0.25F);
				if (sag > 0.0F) {
					arm(h.rightArm, sag, 0.7F, 0.0F, 0.2F);
					arm(h.leftArm, sag, 0.7F, 0.0F, -0.2F);
				}
			}
			case "bow" -> {
				h.body.xRot = Mth.lerp(w, h.body.xRot, 0.55F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, 0.45F);
				arm(h.rightArm, w, 0.55F, 0.0F, 0.05F);
				arm(h.leftArm, w, 0.55F, 0.0F, -0.05F);
			}
			case "curtsy" -> {
				float dip = KMth.clamp(Math.min(t, length - t) / 8.0F, 0.0F, 1.0F) * w;
				ModelPart back = right ? h.leftLeg : h.rightLeg;
				back.xRot = Mth.lerp(dip, back.xRot, 0.45F);
				arm(h.rightArm, w, -0.3F, 0.0F, 0.4F);
				arm(h.leftArm, w, -0.3F, 0.0F, -0.4F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, 0.3F);
				h.body.xRot = Mth.lerp(dip, h.body.xRot, 0.15F);
			}
			case "salute" -> arm(main, w, -2.35F, -out * 0.95F, 0.0F);
			case "kneel" -> {
				// a crouch's bend (HumanoidModel's own numbers), the leading knee forward
				h.body.xRot = Mth.lerp(w, h.body.xRot, 0.35F);
				h.body.y = Mth.lerp(w, h.body.y, 3.2F);
				h.head.y = Mth.lerp(w, h.head.y, 4.2F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, 0.4F);
				h.rightArm.y = Mth.lerp(w, h.rightArm.y, 5.2F);
				h.leftArm.y = Mth.lerp(w, h.leftArm.y, 5.2F);
				h.rightLeg.z = Mth.lerp(w, h.rightLeg.z, 4.0F);
				h.leftLeg.z = Mth.lerp(w, h.leftLeg.z, 4.0F);
				h.rightLeg.y = Mth.lerp(w, h.rightLeg.y, 12.2F);
				h.leftLeg.y = Mth.lerp(w, h.leftLeg.y, 12.2F);
				ModelPart lead = right ? h.rightLeg : h.leftLeg;
				lead.xRot = Mth.lerp(w, lead.xRot, -0.9F);
				arm(h.rightArm, w, 0.2F, 0.0F, 0.05F);
				arm(h.leftArm, w, 0.2F, 0.0F, -0.05F);
			}
			case "pray" -> {
				arm(h.rightArm, w, -1.0F, -0.45F, 0.0F);
				arm(h.leftArm, w, -1.0F, 0.45F, 0.0F);
				h.head.xRot = Mth.lerp(w, h.head.xRot, 0.38F);
			}
			default -> {
			}
		}
		if (sag > 0.0F && !"belch".equals(Expressions.NAMES[index])) {
			// gone wrong: a slump, head hung
			h.head.xRot = Mth.lerp(sag, h.head.xRot, 0.5F);
			h.body.xRot = Mth.lerp(sag, h.body.xRot, 0.2F);
		}
		if (sag > 0.0F) {
			off.zRot = Mth.lerp(sag, off.zRot, -out * 0.1F);
		}
	}

	private static void arm(ModelPart arm, float k, float x, float y, float z) {
		arm.xRot = Mth.lerp(k, arm.xRot, x);
		arm.yRot = Mth.lerp(k, arm.yRot, y);
		arm.zRot = Mth.lerp(k, arm.zRot, z);
	}
}
