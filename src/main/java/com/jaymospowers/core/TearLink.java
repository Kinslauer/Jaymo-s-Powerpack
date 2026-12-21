package com.jaymospowers.core;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen's tear ({@code com.jaymoskitchen.blood.Tear}: Limb by Limb's jolt, cry and crack, bits of flesh, the
 * heartbeat's spurts and the run down the side, drawn by each client with its own blood settings), reached by name: Powers
 * builds against an older Kitchen. Without it (an older Kitchen) {@link #on} is false and {@link Dismember} spurts its own
 * blood on each beat as before.
 */
public final class TearLink {
	/** Kitchen's {@code Tear} flags: the body bleeds, it's bone, it can cry out, its tearing sound was played here. */
	public static final int FLESH = 1, BONE = 2, CRY = 4, SOUNDED = 8;

	private static final @Nullable MethodHandle TORN, BEAT;

	static {
		MethodHandle torn = null, beat = null;
		try {
			Class<?> tear = Class.forName("com.jaymoskitchen.blood.Tear");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			torn = lookup.findStatic(tear, "torn", MethodType.methodType(void.class, LivingEntity.class, int.class, int.class, int.class));
			beat = lookup.findStatic(tear, "beat", MethodType.methodType(void.class, LivingEntity.class, int.class, int.class, float.class));
		} catch (Throwable e) {
			torn = beat = null;
		}
		TORN = torn;
		BEAT = beat;
	}

	private TearLink() {
	}

	/** Whether the Kitchen's tear is there. */
	public static boolean on() {
		return BEAT != null;
	}

	/** {@code parts} ({@link Dismember} bits) came off {@code body} just now, its blood {@code color} (RGB), with {@code flags}. */
	public static void torn(LivingEntity body, int parts, int color, int flags) {
		if (TORN != null) {
			try {
				TORN.invokeExact(body, parts & ALL, color, flags);
			} catch (Throwable e) {
				// (nothing shown this time)
			}
		}
	}

	/** One heartbeat of {@code body}'s stumps {@code parts}, {@code strength} (0 to 1) hard. True if the Kitchen took it. */
	public static boolean beat(LivingEntity body, int parts, int color, float strength) {
		if (BEAT == null) {
			return false;
		}
		try {
			BEAT.invokeExact(body, parts & ALL, color, strength);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** The head, arms and legs: the parts Kitchen's tear knows. */
	private static final int ALL = Dismember.HEAD | Dismember.ARMS | Dismember.LEGS;
}
