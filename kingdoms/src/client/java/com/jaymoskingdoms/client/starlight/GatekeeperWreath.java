package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.jspecify.annotations.Nullable;

/**
 * Ashen Eclipse on the Gatekeeper: the black wreath over his chest, and the suit it becomes. Both are Jaymo's Powers' own drawing, the same a player who
 * wears it has ({@code client.wreaths.WreathLayer}, asked by name), put on his model. Without Powers he has neither.
 */
final class GatekeeperWreath {
	private static final int BONES = 5;
	private static final @Nullable MethodHandle SUIT, HANG;
	private static final int ECLIPSE;

	static {
		MethodHandle suit = null, hang = null;
		int eclipse = 0;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> layer = Class.forName("com.jaymospowers.client.wreaths.WreathLayer");
				eclipse = ((Enum<?>) Class.forName("com.jaymospowers.wreaths.SigilWreath").getField("ECLIPSE").get(null)).ordinal();
				MethodHandles.Lookup look = MethodHandles.publicLookup();
				MethodHandle found = look.findStatic(layer, "suitOn", MethodType.methodType(void.class, PoseStack.class, SubmitNodeCollector.class, int.class, int.class, float.class,
					float.class, int.class));
				hang = look.findStatic(layer, "hangOn", MethodType.methodType(void.class, PoseStack.class, SubmitNodeCollector.class, int.class, float.class, float.class));
				suit = found;
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no wreath for the Gatekeeper (older Powers?)", e);
			}
		}
		SUIT = suit;
		HANG = hang;
		ECLIPSE = eclipse;
	}

	private GatekeeperWreath() {
	}

	/** Whether there's a suit to put on him. */
	static boolean there() {
		return SUIT != null;
	}

	/** The suit on {@code model} as it's posed, {@code clock} seconds into its forming. */
	static void suit(PoseStack poseStack, SubmitNodeCollector collector, TheGatekeeperModel model, float clock, float time, int lightCoords) {
		if (SUIT == null) {
			return;
		}
		for (int bone = 0; bone < BONES; bone++) {
			poseStack.pushPose();
			at(poseStack, model, bone);
			try {
				SUIT.invokeExact(poseStack, collector, ECLIPSE, bone, clock, time, lightCoords);
			} catch (Throwable e) {
				// (not drawn)
			}
			poseStack.popPose();
		}
	}

	/** The wreath over his chest; {@code clock} the suit's, or under 0 without it. */
	static void hang(PoseStack poseStack, SubmitNodeCollector collector, TheGatekeeperModel model, float clock, float time) {
		if (HANG == null) {
			return;
		}
		poseStack.pushPose();
		at(poseStack, model, 0);
		try {
			HANG.invokeExact(poseStack, collector, ECLIPSE, clock, time);
		} catch (Throwable e) {
			// (not drawn)
		}
		poseStack.popPose();
	}

	/** To a bone's pivot as Powers has them: his body turns at the waist, a player's at the neck. */
	private static void at(PoseStack poseStack, TheGatekeeperModel model, int bone) {
		model.rootPart().translateAndRotate(poseStack);
		ModelPart body = model.bodyPart();
		switch (bone) {
			case 1 -> {
				body.translateAndRotate(poseStack);
				model.rightArmPart().translateAndRotate(poseStack);
			}
			case 2 -> {
				body.translateAndRotate(poseStack);
				model.leftArmPart().translateAndRotate(poseStack);
			}
			case 3 -> model.rightLegPart().translateAndRotate(poseStack);
			case 4 -> model.leftLegPart().translateAndRotate(poseStack);
			default -> {
				body.translateAndRotate(poseStack);
				poseStack.translate(0.0F, -12.0F / 16.0F, 0.0F);
			}
		}
	}
}
