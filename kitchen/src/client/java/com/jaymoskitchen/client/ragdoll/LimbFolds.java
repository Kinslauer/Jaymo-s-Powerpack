package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.freerun.KitchenFreerun;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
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
	private static final @Nullable MethodHandle POWERS = powers("KneeBend", "bend", void.class, ModelPart.class, float.class, float.class, boolean.class);
	/** All that Powers' own poses fold, how a limb is folded then, and every limb straight again. */
	private static final @Nullable MethodHandle LAY = powers("LimbBends", "lay", void.class, Model.class, Object.class),
		READ = powers("KneeBend", "read", boolean.class, ModelPart.class, float[].class, int.class), RESTORE = powers("KneeBend", "restore", void.class);

	private LimbFolds() {
	}

	private static @Nullable MethodHandle powers(String in, String name, Class<?> gives, Class<?>... takes) {
		if (KitchenFreerun.enabled()) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client." + in), name, MethodType.methodType(gives, takes));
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
		bend = ScytheLimbs.with(limb, bend);
		if (KitchenFreerun.enabled()) {
			ScytheLimbs.folded(limb, bend);
			com.jaymoskitchen.pw.client.KneeBend.bend(limb, bend, joint, false);
		} else if (POWERS != null) {
			try {
				POWERS.invokeExact(limb, bend, joint, false);
			} catch (Throwable e) {
				// (it stays straight)
			}
		}
	}

	/** After our own folds of {@code model}: those of every other pose, as they're laid on it when it's drawn. */
	static void others(HumanoidModel<?> model, Object state) {
		if (LAY != null) {
			try {
				LAY.invokeExact((Model<?>) model, state);
			} catch (Throwable e) {
				// (it stays as ours have it)
			}
		}
	}

	/** How {@code limb} is folded now, from {@code at} on in {@code out}: the angle, how far down the limb, and 1 if it's sideways. */
	static void read(ModelPart limb, float[] out, int at) {
		if (READ != null && !KitchenFreerun.enabled()) {
			try {
				boolean folded = (boolean) READ.invokeExact(limb, out, at);
			} catch (Throwable e) {
				// (as a straight one)
			}
		}
	}

	/** Every limb straight again, for what only asked how they fold. */
	static void restore() {
		if (KitchenFreerun.enabled()) {
			com.jaymoskitchen.pw.client.KneeBend.restore();
		} else if (RESTORE != null) {
			try {
				RESTORE.invokeExact();
			} catch (Throwable e) {
				// (they're put back once the model is drawn)
			}
		}
	}
}
