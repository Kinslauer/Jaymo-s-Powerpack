package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's tail fighting picks, 2026-12-14) A tail move under way, read from Jaymo's Powers ({@code combat.tail.TailStrike#pose})
 * by name when it's loaded: {pitch of the first segment (up), yaw of every segment (to its left), how stiff the rest is held}.
 * The modeled tails ({@link BeastParts}, {@link BioForms}) add it to their own swing. Without Powers no tail ever strikes.
 */
final class TailStrikeLook {
	private static final @Nullable MethodHandle POSE;

	static {
		MethodHandle pose = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				pose = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.tail.TailStrike"), "pose",
					MethodType.methodType(float[].class, LivingEntity.class, float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				pose = null;
			}
		}
		POSE = pose;
	}

	private TailStrikeLook() {
	}

	static float @Nullable [] of(LivingEntity entity, float ageInTicks) {
		if (POSE == null) {
			return null;
		}
		try {
			return (float[])POSE.invokeExact(entity, ageInTicks);
		} catch (Throwable e) {
			return null;
		}
	}

	/**
	 * A segment's pitch and yaw with {@code strike} added: the root swung by the move's keyframes, the rest held as stiff as
	 * the move wants (a little of the swing carried down it). {@code pose} is {pitch, yaw}, changed in place.
	 */
	static void apply(float @Nullable [] strike, int segment, float[] pose) {
		if (strike == null) {
			return;
		}
		float hold = 1.0F - strike[2];
		pose[0] = segment == 0 ? pose[0] * hold + strike[0] : pose[0] * hold;
		pose[1] = pose[1] * hold + strike[1] * (segment == 0 ? 1.0F : 0.35F);
	}
}
