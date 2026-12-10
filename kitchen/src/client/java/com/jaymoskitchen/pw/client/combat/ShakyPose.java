package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.combat.Tempo;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A shaky block ({@link Tempo#SHAKY}), as everyone sees it: both arms thrown up over the head, crossed in front of the face,
 * and shaking, for as long as the guard is held back. Set over the model's own arms from
 * {@link com.jaymoskitchen.pw.client.HitReactionsClient}, as {@link ReflexBlockPose} is.
 */
public final class ShakyPose {
	/** The arms' angles (radians): raised over the head and turned in across the face. */
	private static final float RAISE = -2.3F, IN = 0.6F, CROSS = 0.35F;
	/** How hard they shake (radians) and how fast. */
	private static final float SHAKE = 0.08F, SHAKE_RATE = 2.6F;

	private ShakyPose() {
	}

	/** Whether {@code body} is in a shaky block now. */
	public static boolean on(LivingEntity body) {
		return body instanceof Player player && Tempo.shaky(player);
	}

	public static void apply(LivingEntity body, @Nullable ModelPart rightArm, @Nullable ModelPart leftArm, float partial) {
		float t = body.tickCount + partial;
		float shake = Mth.sin(t * SHAKE_RATE) * SHAKE;
		if (rightArm != null) {
			rightArm.xRot = RAISE + shake;
			rightArm.yRot = -IN;
			rightArm.zRot = CROSS - shake;
		}
		if (leftArm != null) {
			leftArm.xRot = RAISE - shake;
			leftArm.yRot = IN;
			leftArm.zRot = -CROSS + shake;
		}
	}
}
