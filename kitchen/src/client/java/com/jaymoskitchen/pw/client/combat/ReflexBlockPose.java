package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.combat.ReflexBlock;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The arm that comes up when an enemy's poise catches a blow ({@link ReflexBlock}): the shield swung across the front, or the
 * weapon raised before the face. Set over whatever the model's own animation did with that arm, from
 * {@link com.jaymoskitchen.pw.client.HitReactionsClient}, so it works on every model with arms that those reactions work on.
 */
public final class ReflexBlockPose {
	/** Ticks to come up, and to go back down. */
	private static final float UP = 1.5F, DOWN = 4.0F;
	/** The arm's angles (radians), for a shield and for a weapon: raised, turned in, tilted. */
	private static final float SHIELD_X = -1.05F, SHIELD_Y = 0.55F, WEAPON_X = -1.5F, WEAPON_Y = 0.65F, WEAPON_Z = 0.25F;

	private ReflexBlockPose() {
	}

	/** Whether {@code body} is catching a blow now. */
	public static boolean on(LivingEntity body) {
		return weight(body, 0.0F) > 0.0F;
	}

	private static float weight(LivingEntity body, float partial) {
		Long shown = body.getAttached(ReflexBlock.SHOWN);
		if (shown == null) {
			return 0.0F;
		}
		float age = body.level().getGameTime() - (shown >> 1) + partial;
		if (age < 0.0F || age >= ReflexBlock.TICKS) {
			return 0.0F;
		}
		return KMth.clamp(Math.min((age + 1.0F) / UP, (ReflexBlock.TICKS - age) / DOWN), 0.0F, 1.0F);
	}

	public static void apply(LivingEntity body, @Nullable ModelPart rightArm, @Nullable ModelPart leftArm, float partial) {
		float w = weight(body, partial);
		Long shown = body.getAttached(ReflexBlock.SHOWN);
		if (w <= 0.0F || shown == null) {
			return;
		}
		boolean off = (shown & 1L) != 0L;
		HumanoidArm side = off ? body.getMainArm().getOpposite() : body.getMainArm();
		ModelPart arm = side == HumanoidArm.RIGHT ? rightArm : leftArm;
		if (arm == null) {
			return;
		}
		float in = side == HumanoidArm.RIGHT ? -1.0F : 1.0F;
		arm.xRot = Mth.lerp(w, arm.xRot, off ? SHIELD_X : WEAPON_X);
		arm.yRot = Mth.lerp(w, arm.yRot, in * (off ? SHIELD_Y : WEAPON_Y));
		arm.zRot = Mth.lerp(w, arm.zRot, off ? 0.0F : in * WEAPON_Z);
	}
}
