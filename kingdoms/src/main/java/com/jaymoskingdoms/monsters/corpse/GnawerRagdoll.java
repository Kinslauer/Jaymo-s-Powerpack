package com.jaymoskingdoms.monsters.corpse;

import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A grave-gnawer knocked down as Jaymo's Kitchen's ragdoll (its {@code MobRagdolls} and {@code GetUp}), reached by
 * reflection so Kingdoms needs no Kitchen jar: thrown limp away from the blow, its limbs flailing, until it has got up
 * again. Without Kitchen, or with one too old, every call fails soft and the gnawer lies down its own drawn way.
 */
final class GnawerRagdoll {
	private static final String KITCHEN = "jaymoskitchen";
	private static @Nullable MethodHandle thrown, thrash, limp, rising;
	private static boolean looked;

	private GnawerRagdoll() {
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded(KITCHEN)) {
			return;
		}
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			Class<?> ragdolls = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls");
			MethodType throwType = MethodType.methodType(boolean.class, Mob.class, double.class, double.class, double.class);
			try {
				// a knockdown goes down even if it has only just got up from the last one
				thrown = lookup.findStatic(ragdolls, "knockedBack", throwType);
			} catch (NoSuchMethodException e) {
				thrown = lookup.findStatic(ragdolls, "thrown", throwType);
			}
			limp = lookup.findStatic(ragdolls, "isLimp", MethodType.methodType(boolean.class, Entity.class));
			rising = lookup.findStatic(Class.forName("com.jaymoskitchen.ragdoll.GetUp"), "rising", MethodType.methodType(boolean.class, Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Kitchen's mob ragdolls for the grave-gnawer's knockdown: {}", e.toString());
			thrown = null;
			return;
		}
		try {
			thrash = lookup.findStatic(Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls"), "thrash", MethodType.methodType(boolean.class, Mob.class, double.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			// an older Kitchen: it goes down limp, only without flailing
		}
	}

	/**
	 * Throws {@code mob} limp away from {@code from} (null: backwards from where it faces), {@code flat} along the ground
	 * and {@code lift} up (blocks a tick). Whether it's a ragdoll now (false: it lies down its own way).
	 */
	static boolean throwDown(Mob mob, @Nullable Vec3 from, double flat, double lift) {
		look();
		if (thrown == null) {
			return false;
		}
		double dx, dz;
		if (from != null && from.distanceToSqr(mob.position()) > 1.0E-4) {
			dx = mob.getX() - from.x;
			dz = mob.getZ() - from.z;
		} else {
			Vec3 look = mob.getLookAngle();
			dx = -look.x;
			dz = -look.z;
		}
		double len = Math.hypot(dx, dz);
		if (len < 1.0E-4) {
			dx = 0.0;
			dz = 0.0;
		} else {
			dx *= flat / len;
			dz *= flat / len;
		}
		try {
			return (boolean) thrown.invoke(mob, dx, lift, dz);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Flings its limbs about at up to {@code strength} (blocks a tick) while it's limp; nothing with an older Kitchen. */
	static void thrash(Mob mob, double strength) {
		look();
		if (thrash == null) {
			return;
		}
		try {
			thrash.invoke(mob, strength);
		} catch (Throwable e) {
			// (gone limp a moment ago and up already: nothing to fling)
		}
	}

	/** Whether it's still down: limp, or getting up off the ground. */
	static boolean down(Entity mob) {
		look();
		try {
			return (limp != null && (boolean) limp.invoke(mob)) || (rising != null && (boolean) rising.invoke(mob));
		} catch (Throwable e) {
			return false;
		}
	}
}
