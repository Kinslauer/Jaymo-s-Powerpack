package com.jaymospowers.client.blood;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Prosthetics;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Breaks;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiPredicate;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen's tear on this client ({@code com.jaymoskitchen.client.gore.blood}: Limb by Limb's jolt, bits of flesh,
 * heartbeat and blood run, which Kitchen draws), reached by name: Powers builds against an older Kitchen. Powers tells it what
 * only Powers knows: whether a stump still bleeds (our {@link Bleeding}, synced to everyone: a scabbed, seared, bound or
 * crusted stump stops at once), and which arm stumps of a body being drawn bleed now, for the run down its side
 * ({@link BloodCoatLayer#extract} asks every frame). Without it (an older Kitchen) nothing here does anything.
 */
public final class KitchenTear {
	/** Kitchen's part bits for the arms ({@code Tear.RIGHT_ARM}, {@code Tear.LEFT_ARM}): the same as {@link Dismember}'s. */
	private static final int ARMS = Dismember.RIGHT_ARM | Dismember.LEFT_ARM;
	private static @Nullable MethodHandle run;
	/** Kitchen's run on a body's render state ({@code BloodRun.KEY}), cleared straight off a body with both arms. */
	private static net.fabricmc.fabric.api.client.rendering.v1.@Nullable RenderStateDataKey<Object> runKey;

	private KitchenTear() {
	}

	static void init() {
		try {
			Class<?> bridge = Class.forName("com.jaymoskitchen.client.gore.blood.TearBridge");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			BiPredicate<Entity, Integer> bleeding = KitchenTear::bleeding;
			lookup.findStatic(bridge, "bleeding", MethodType.methodType(void.class, BiPredicate.class)).invoke(bleeding);
			run = lookup.findStatic(bridge, "run", MethodType.methodType(void.class, Object.class, Object.class, int.class));
			@SuppressWarnings("unchecked")
			var key = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<Object>) Class.forName(
				"com.jaymoskitchen.client.gore.blood.BloodRun").getField("KEY").get(null);
			runKey = key;
		} catch (Throwable e) {
			// an older Kitchen: no tear to tell
			run = null;
			runKey = null;
		}
	}

	/** Whether {@code body}'s stump {@code part} (a {@link Dismember} bit) still bleeds. */
	static boolean bleeding(Entity body, Integer part) {
		if (!(body instanceof LivingEntity living) || !living.isAlive() || part == null) {
			return false;
		}
		int bit = part;
		if ((Dismember.missing(living) & bit) == 0 || (Prosthetics.fitted(living) & bit) != 0) {
			// grown back, or a limb fitted over it
			return false;
		}
		BodyPart lost = Breaks.part(bit);
		BodyPlan plan = BodyPlan.of(living);
		if (lost == null || lost.vital() || plan == null || plan.index(lost) < 0 || Dismember.rubber(living)) {
			// a part our bleeding doesn't keep (the neck, a body with no plan): it bleeds its beats out
			return true;
		}
		return (Bleeding.bleeding(living) & 1 << lost.ordinal()) != 0;
	}

	/** Whether our bleeding has {@code body}'s stump {@code part} open now (strictly: a part it doesn't keep doesn't count). */
	private static boolean bleedsNow(LivingEntity body, int part) {
		BodyPart lost = Breaks.part(part);
		return lost != null && (Prosthetics.fitted(body) & part) == 0 && (Bleeding.bleeding(body) & 1 << lost.ordinal()) != 0;
	}

	/** From every living renderer's extractRenderState: the arm stumps of {@code entity} bleeding now, for the run. */
	static void extract(LivingEntity entity, LivingEntityRenderState state) {
		MethodHandle to = run;
		if (to == null) {
			return;
		}
		int missing = Dismember.missing(entity) & ARMS;
		if (missing == 0) {
			// both arms on: no run (most bodies, every frame: no call into the Kitchen)
			if (runKey != null) {
				state.setData(runKey, null);
			}
			return;
		}
		int arms = 0;
		if (Bleeding.bleeding(entity) != 0) {
			for (int arm = Dismember.RIGHT_ARM; arm <= Dismember.LEFT_ARM; arm <<= 1) {
				if ((missing & arm) != 0 && bleedsNow(entity, arm)) {
					arms |= arm;
				}
			}
		}
		try {
			to.invokeExact((Object) entity, (Object) state, arms);
		} catch (Throwable e) {
			run = null;
		}
	}
}
