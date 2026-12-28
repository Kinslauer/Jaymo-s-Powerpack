package com.jaymospowers.client.wreaths;

import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.wreaths.SigilWreath;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * How somebody holds themselves while a wreath's suit comes together: arms out from the sides, each element its own way, and air, death
 * and restoration lift them a little off the ground (only as they're drawn: they don't move). Left out for anybody who's walking off,
 * swinging, using something, or not simply on their feet, and with Reduced motion.
 */
public final class WreathPose {
	/** {@code amount}: how far into the pose (0-1). */
	public record Held(SigilWreath wreath, float amount) {
	}

	public static final RenderStateDataKey<Held> KEY = RenderStateDataKey.create(() -> "jaymospowers:wreath_pose");
	/** Taking the pose, and leaving it after the suit has closed (seconds). */
	private static final float IN = 0.35F, OUT = 0.6F, HOLD = 0.4F;
	/** At this share of a walk's full pace the pose is gone. */
	private static final float WALKING = 0.4F;

	private WreathPose() {
	}

	static void extract(Player player, AvatarRenderState state, SigilWreath wreath, float clock) {
		if (MotionSettings.reduced() || player.getPose() != Pose.STANDING || !player.onGround() || player.isPassenger() || state.swingAnimation > 0.0F || player.isUsingItem()) {
			return;
		}
		float amount = Mth.clamp(clock / IN, 0.0F, 1.0F) * Mth.clamp((WreathLayer.UP + HOLD - clock) / OUT, 0.0F, 1.0F)
			* (1.0F - Mth.clamp(state.walkAnimationSpeed / WALKING, 0.0F, 1.0F));
		if (amount > 0.0F) {
			state.setData(KEY, new Held(wreath, amount * amount * (3.0F - 2.0F * amount)));
		}
	}

	/** After a player's model animates, and whatever is worn on it. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Held held = avatar.getData(KEY);
		if (held == null) {
			return;
		}
		float w = held.amount;
		switch (held.wreath) {
			case RESOLVE -> {
				arms(h, 0.35F, 0.25F, w);
				h.rightLeg.zRot += 0.2F * w;
				h.leftLeg.zRot -= 0.2F * w;
			}
			case HOPE -> arms(h, 0.55F, 0.35F, w);
			case WRATH -> {
				arms(h, 0.7F, -0.15F, w);
				h.head.xRot -= 0.25F * w;
			}
			case DREAD -> arms(h, 0.45F, -0.1F, w);
			case AVARICE -> {
				arms(h, 0.3F, 0.5F, w);
				h.head.xRot += 0.25F * w;
			}
			case MERCY -> {
				arms(h, 1.0F, 0.0F, w);
				h.head.xRot -= 0.2F * w;
				rise(h, 5.0F * w);
			}
			case DEVOTION -> {
				// crossed over the chest
				set(h.rightArm, -0.7F, -0.45F, 0.0F, w);
				set(h.leftArm, -0.7F, 0.45F, 0.0F, w);
				h.head.xRot += 0.15F * w;
			}
			case ECLIPSE -> {
				arms(h, 0.5F, -0.1F, w);
				h.head.xRot += 0.4F * w;
				rise(h, 1.5F * w);
			}
			case DAWN -> {
				arms(h, 0.9F, 0.1F, w);
				h.head.xRot -= 0.3F * w;
				rise(h, 3.0F * w);
			}
		}
	}

	/** Both arms {@code out} from the sides and {@code forward} (radians). */
	private static void arms(HumanoidModel<?> h, float out, float forward, float amount) {
		set(h.rightArm, -forward, 0.0F, out, amount);
		set(h.leftArm, -forward, 0.0F, -out, amount);
	}

	private static void set(ModelPart part, float x, float y, float z, float amount) {
		part.xRot = Mth.lerp(amount, part.xRot, x);
		part.yRot = Mth.lerp(amount, part.yRot, y);
		part.zRot = Mth.lerp(amount, part.zRot, z);
	}

	/** Every part {@code by} pixels up. */
	private static void rise(HumanoidModel<?> h, float by) {
		for (ModelPart part : new ModelPart[] {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg}) {
			part.y -= by;
		}
	}
}
