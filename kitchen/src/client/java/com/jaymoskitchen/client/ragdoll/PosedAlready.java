package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.pw.client.PosedCopy;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.HumanoidModel;
import org.jspecify.annotations.Nullable;

/**
 * Whether a model took its pose over from a body we have posed already, so that ours mustn't be laid on it again: MCA's
 * skin, clothes, face and hair ({@link PosedCopy}), and what Jaymo's Powers hangs on such a body (bandages, costumes, the
 * rest of one that lost a limb), which only its own {@code PosedCopy} knows. Render thread only.
 */
final class PosedAlready {
	private static final @Nullable MethodHandle POWERS = powers();

	private PosedAlready() {
	}

	private static @Nullable MethodHandle powers() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.PosedCopy"), "of",
				MethodType.methodType(boolean.class, HumanoidModel.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	static boolean of(HumanoidModel<?> model) {
		if (PosedCopy.of(model)) {
			return true;
		}
		if (POWERS == null) {
			return false;
		}
		try {
			return (boolean) POWERS.invokeExact((HumanoidModel) model);
		} catch (Throwable e) {
			return false;
		}
	}
}
