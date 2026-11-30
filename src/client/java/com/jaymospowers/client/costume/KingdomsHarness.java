package com.jaymospowers.client.costume;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kingdoms' harness worn over a costume (Andy, 2026-11-29: "you need to be able to wear harness gear over the
 * costumes. specifically pauldrons and shin gear and gauntlets and plate. only the metal and chain gear"). Kingdoms draws
 * the metal and mail of it over the costume (its {@code HeraldryLayer} and {@code UnderArmourLayer}); here the costume
 * keeps a metal cuirass or sabatons on the render state for it ({@link #metal}, {@link CostumeClient#extract}) and hides its
 * own trim where the metal sits ({@link #bands}, {@link CostumeModels}), so pads, bracers and boot cuffs don't poke through
 * the plate. Asked of Kingdoms by reflection when it's loaded; without it, nothing is.
 */
final class KingdomsHarness {
	private static final MethodHandle METAL, BANDS;

	static {
		MethodHandle metal = null, bands = null;
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				MethodHandles.Lookup lookup = MethodHandles.publicLookup();
				metal = lookup.findStatic(Class.forName("com.jaymoskingdoms.HeraldryArmour"), "metal", MethodType.methodType(boolean.class, ItemStack.class));
				bands = lookup.findStatic(Class.forName("com.jaymoskingdoms.client.HeraldryLayer"), "costumeBands",
					MethodType.methodType(float[][].class, Object.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				metal = bands = null;
			}
		}
		METAL = metal;
		BANDS = bands;
	}

	private KingdomsHarness() {
	}

	/** Whether {@code stack} is a piece of Kingdoms' harness in metal or mail (drawn over a costume). */
	static boolean metal(ItemStack stack) {
		if (METAL == null || stack.isEmpty()) {
			return false;
		}
		try {
			return (boolean)METAL.invokeExact(stack);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Where the harness's metal sits over the costume of the player whose render state this is: per bone (body, right arm,
	 * left arm, right leg, left leg) the heights it covers as pairs {minY, maxY...} in the bone's pixels, null for a bone with
	 * none; null when there is none at all.
	 */
	static float @Nullable [] @Nullable [] bands(Object state) {
		if (BANDS == null) {
			return null;
		}
		try {
			return (float[][])BANDS.invokeExact(state);
		} catch (Throwable e) {
			return null;
		}
	}
}
