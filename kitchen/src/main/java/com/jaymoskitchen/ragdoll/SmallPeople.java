package com.jaymoskitchen.ragdoll;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Children who are built and drawn like grown people, only smaller: MCA's, once they can walk. The game's own young have
 * a body of their own, with other legs, and MCA's infants are drawn sitting, so neither is one. MCA is only asked, if it's there.
 */
public final class SmallPeople {
	private static final @Nullable Class<?> MCA = mca();
	private static final @Nullable MethodHandle AGE = age();

	private SmallPeople() {
	}

	private static @Nullable Class<?> mca() {
		if (!FabricLoader.getInstance().isModLoaded("mca")) {
			return null;
		}
		try {
			return Class.forName("net.conczin.mca.entity.VillagerLike");
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable MethodHandle age() {
		try {
			return MCA == null ? null : MethodHandles.publicLookup().unreflect(MCA.getMethod("getAgeState"))
				.asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** Whether {@code body}, a young one, stands and steps as a grown person does. Both sides. */
	public static boolean walks(LivingEntity body) {
		if (AGE == null || !MCA.isInstance(body)) {
			return false;
		}
		try {
			Object age = (Object) AGE.invokeExact((Object) body);
			return age instanceof Enum<?> is && switch (is.name()) {
				case "TODDLER", "CHILD", "TEEN" -> true;
				default -> false;
			};
		} catch (Throwable e) {
			return false;
		}
	}
}
