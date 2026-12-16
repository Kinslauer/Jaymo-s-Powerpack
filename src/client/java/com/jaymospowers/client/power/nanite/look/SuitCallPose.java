package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The body's reaction as a suit piece is called on (SuitCall), short enough to play mid-stride or mid-fall: the mask
 * seals hands-free, the chest pushes out and the arms open as the chest plates pour on, the
 * legs brace apart for the leg plates, one foot stamps down into the boots, the hands come up for the gloves, and for the
 * flight set the arms sweep down and back, palms to the ground. Set from the call's progress, so
 * applying it twice changes nothing.
 */
public final class SuitCallPose {
	private SuitCallPose() {
	}

	/** The call's progress (0-1) and which piece (SuitRules.bit; 0 the whole suit). */
	public record Call(float p, int piece) {
	}

	public static final RenderStateDataKey<Call> KEY = RenderStateDataKey.create(() -> "jaymosnanites suit_call");

	/** How long the reaction takes (ticks). */
	private static final float TICKS = 12.0F;

	public static void extract(final Player player, final Object state, final float partialTicks) {
		if (!(state instanceof FabricRenderState data)) {
			return;
		}
		final Long call = player.getAttached(NanoAttachments.SUIT_CALL);
		if (call == null || !NanoAttachments.get(player).suited()) {
			data.setData(KEY, null);
			return;
		}
		final float p = (player.level().getGameTime() - (call >> 6) + partialTicks) / TICKS;
		data.setData(KEY, p >= 0.0F && p < 1.0F ? new Call(p, (int) (call & 63L)) : null);
	}

	/** Up fast, held a moment, eased back. */
	private static float weight(final float p) {
		final float e = p < 0.25F ? p / 0.25F : p < 0.55F ? 1.0F : 1.0F - (p - 0.55F) / 0.45F;
		return e * e * (3.0F - 2.0F * e);
	}

	/** After the model animates. */
	public static void applyModel(final Model<?> model, final Object state) {
		if (!(model instanceof PlayerModel player) || !(state instanceof AvatarRenderState living)) {
			return;
		}
		var suit = living.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.SUIT);
		if (suit != null && suit.offer() != 0) {
			var hand = suit.right() ? player.leftArm : player.rightArm;
			hand.xRot = -1.35F;
			hand.yRot = suit.right() ? 0.2F : -0.2F;
		}
		if (suit != null && suit.shield() > 0) {
			var arm = suit.right() ? player.rightArm : player.leftArm;
			arm.xRot += (-1.4F - arm.xRot) * suit.shield();
			arm.yRot = (suit.right() ? -0.5F : 0.5F) * suit.shield();
		}
		final @Nullable Call call = living.getData(KEY);
		if (call == null || living.deathTime > 0.0F) {
			return;
		}
		final float e = weight(call.p());
		final boolean right = living.mainArm == HumanoidArm.RIGHT;
		final float side = right ? 1.0F : -1.0F;
		switch (call.piece()) {
			case 1 -> { } // The mask flows from the collar without a hand gesture.
			case 4 -> {
				// the legs brace apart as the leg plates lock
				player.rightLeg.zRot += 0.16F * e;
				player.leftLeg.zRot -= 0.16F * e;
				player.rightArm.zRot += 0.15F * e;
				player.leftArm.zRot -= 0.15F * e;
			}
			case 8 -> {
				// one foot lifts and stamps down into its boot
				final var leg = right ? player.rightLeg : player.leftLeg;
				final float lift = call.p() < 0.4F ? call.p() / 0.4F : Math.max(0.0F, 1.0F - (call.p() - 0.4F) / 0.15F);
				leg.xRot -= 0.7F * lift * lift * (3.0F - 2.0F * lift);
				player.head.xRot += 0.2F * e;
			}
			case NanoAttachments.SUIT_GLOVES -> {
				// both hands come up in front, as if pulling the gloves on, and the fingers flex
				player.rightArm.xRot += (-1.2F - player.rightArm.xRot) * e;
				player.leftArm.xRot += (-1.2F - player.leftArm.xRot) * e;
				player.rightArm.yRot += (-0.35F - player.rightArm.yRot) * e;
				player.leftArm.yRot += (0.35F - player.leftArm.yRot) * e;
				player.head.xRot += 0.3F * e;
			}
			case NanoAttachments.SUIT_FLIGHT -> {
				// the flight set: arms swept down and back with the palms to the ground, feet together, ready to fire
				player.rightArm.xRot += (0.35F - player.rightArm.xRot) * e;
				player.leftArm.xRot += (0.35F - player.leftArm.xRot) * e;
				player.rightArm.zRot += (0.3F - player.rightArm.zRot) * e;
				player.leftArm.zRot += (-0.3F - player.leftArm.zRot) * e;
				player.rightLeg.zRot += (-0.04F - player.rightLeg.zRot) * e;
				player.leftLeg.zRot += (0.04F - player.leftLeg.zRot) * e;
				player.head.xRot -= 0.15F * e;
			}
			default -> {
				// the chest plates pour out from the chest: it pushes out, the arms open, the chin comes up
				player.rightArm.zRot += 0.5F * e;
				player.leftArm.zRot -= 0.5F * e;
				player.rightArm.xRot += 0.25F * e;
				player.leftArm.xRot += 0.25F * e;
				player.head.xRot -= 0.2F * e;
			}
		}
	}
}
