package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** Jaymo's Powers' fish and crabs ({@code com.jaymospowers.fishing}), reached by reflection: without Powers every call does nothing. */
public final class WildSea {
	private static @Nullable Class<?> critter, wildFish;
	private static @Nullable MethodHandle goTo, taken, setWeight, weight;
	private static boolean looked;

	private WildSea() {
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			critter = Class.forName("com.jaymospowers.fishing.Critter");
			wildFish = Class.forName("com.jaymospowers.fishing.WildFish");
			goTo = lookup.findVirtual(critter, "goTo", MethodType.methodType(void.class, BlockPos.class));
			setWeight = lookup.findVirtual(wildFish, "setWeight", MethodType.methodType(void.class, float.class));
			weight = lookup.findVirtual(wildFish, "weight", MethodType.methodType(float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' fish (older Powers?)", e);
		}
		try {
			taken = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.fishing.FishBites"), "taken",
				MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			// (an older Powers: a fish going for a hook isn't told apart)
			taken = null;
		}
	}

	/** Sends a crab, lobster or crayfish to {@code pos} (false: {@code e} isn't one). */
	public static boolean walkTo(Entity e, BlockPos pos) {
		look();
		if (critter == null || goTo == null || !critter.isInstance(e)) {
			return false;
		}
		try {
			goTo.invoke(e, pos);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Whether a hook has {@code fish}, or it's on its way to one. */
	public static boolean hooked(LivingEntity fish) {
		look();
		if (taken != null) {
			try {
				return (boolean)taken.invoke(fish);
			} catch (Throwable t) {
				// (then it isn't)
			}
		}
		return false;
	}

	/** One of Powers' fish's weight (kg), or -1 for any other. */
	public static float weight(Entity fish) {
		look();
		if (weight != null && wildFish != null && wildFish.isInstance(fish)) {
			try {
				return (float)weight.invoke(fish);
			} catch (Throwable t) {
				// (no weight, then)
			}
		}
		return -1.0F;
	}

	/** Makes one of Powers' fish weigh {@code kg} (false: it isn't one). */
	public static boolean weigh(Entity fish, float kg) {
		look();
		if (setWeight != null && wildFish != null && wildFish.isInstance(fish)) {
			try {
				setWeight.invoke(fish, kg);
				return true;
			} catch (Throwable t) {
				// (it keeps its own)
			}
		}
		return false;
	}
}
