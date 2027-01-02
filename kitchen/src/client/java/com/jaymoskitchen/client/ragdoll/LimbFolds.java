package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.freerun.KitchenFreerun;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;

/**
 * A living body's knees and elbows, folded for the one draw by {@code KneeBend}: Jaymo's Powers' where it's installed, else
 * Kitchen's copy of it, whichever one unfolds them again once the model is drawn. {@link LimbSplitter} isn't used here: it
 * cuts its halves from the limb's own boxes, which another pose may have swapped for folded ones by then.
 */
final class LimbFolds {
	/** How far down the limb the joint is (pixels). */
	static final float KNEE = 6.0F, ELBOW = 4.0F;
	/** The least fold: a limb we keep straight is still folded by this, so no other pose folds it over ours. */
	private static final float LEAST = 0.002F;
	private static final @Nullable MethodHandle POWERS = powers();

	private LimbFolds() {
	}

	private static @Nullable MethodHandle powers() {
		if (KitchenFreerun.enabled()) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.KneeBend"), "bend",
				MethodType.methodType(void.class, ModelPart.class, float.class, float.class, boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** The shin of {@code leg} swung back {@code bend} radians. */
	static void knee(ModelPart leg, float bend) {
		fold(leg, Math.max(LEAST, bend), KNEE);
	}

	/** The fold {@code bend} (radians, 0 or less: forward) is drawn as. */
	static float elbow(float bend) {
		return Math.min(-LEAST, bend);
	}

	/** The forearm of {@code arm} folded by {@link #elbow(float)}'s {@code bend}. */
	static void elbow(ModelPart arm, float bend) {
		fold(arm, bend, ELBOW);
	}

	/** Whether anything folds here at all (a Powers without the fold leaves limbs straight). */
	static boolean works() {
		return KitchenFreerun.enabled() || POWERS != null;
	}

	static void fold(ModelPart limb, float bend, float joint) {
		if (ScytheLimbs.asked(limb, bend)) {
			return;
		}
		bend = ScytheLimbs.with(limb, bend);
		if (KitchenFreerun.enabled()) {
			com.jaymoskitchen.pw.client.KneeBend.bend(limb, bend, joint, false);
		} else if (POWERS != null) {
			try {
				POWERS.invokeExact(limb, bend, joint, false);
			} catch (Throwable e) {
				// (it stays straight)
			}
		}
	}
}
