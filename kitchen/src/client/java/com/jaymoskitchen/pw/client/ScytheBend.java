package com.jaymoskitchen.pw.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;

/**
 * The Dark Scythe (ports/dark-scythe) bends elbows and knees by itself: a limb keeps an angle, and is drawn by that mod while it has
 * one. It finds no sides on a box of {@link KneeBend}'s, so a limb both of them bent wasn't drawn at all. Whatever we fold is taken
 * from it first ({@link #off}) and given back once it's drawn ({@link #back}). The render thread's own; nothing without that mod.
 */
final class ScytheBend {
	private static final String BEND = "com.wope.armorrebalance.core.client.Bend";
	private static final @Nullable MethodHandle ANGLE = find("darkscythe$bend"), JOINT = find("darkscythe$joint"), SET = set();
	private static final boolean HERE = ANGLE != null && JOINT != null && SET != null;

	private static ModelPart[] off = new ModelPart[8];
	private static float[] angles = new float[8], joints = new float[8];
	private static int count;

	private ScytheBend() {
	}

	private static @Nullable MethodHandle find(String name) {
		try {
			return MethodHandles.publicLookup().findVirtual(Class.forName(BEND + "$Limb", false, ScytheBend.class.getClassLoader()), name, MethodType.methodType(float.class))
				.asType(MethodType.methodType(float.class, ModelPart.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable MethodHandle set() {
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName(BEND, false, ScytheBend.class.getClassLoader()), "set",
				MethodType.methodType(void.class, ModelPart.class, float.class, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** How far that mod has {@code limb} bent (radians), 0 if it hasn't. */
	static float angle(ModelPart limb) {
		if (!HERE) {
			return 0.0F;
		}
		try {
			return (float) ANGLE.invokeExact(limb);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** And how far down it (pixels). */
	static float joint(ModelPart limb) {
		try {
			return HERE ? (float) JOINT.invokeExact(limb) : 0.0F;
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	private static void set(ModelPart limb, float angle, float joint) {
		try {
			SET.invokeExact(limb, angle, joint);
		} catch (Throwable e) {
			// (it stays as that mod has it)
		}
	}

	/** {@code limb} straight for that mod until {@link #back}. */
	static void off(ModelPart limb, float angle) {
		if (count == off.length) {
			off = Arrays.copyOf(off, count * 2);
			angles = Arrays.copyOf(angles, count * 2);
			joints = Arrays.copyOf(joints, count * 2);
		}
		off[count] = limb;
		angles[count] = angle;
		joints[count++] = joint(limb);
		set(limb, 0.0F, 0.0F);
	}

	/** Every limb as that mod had it. */
	static void back() {
		while (count > 0) {
			set(off[--count], angles[count], joints[count]);
			off[count] = null;
		}
	}
}
