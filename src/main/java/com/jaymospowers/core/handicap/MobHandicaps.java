package com.jaymospowers.core.handicap;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.ToIntFunction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Andy's Limb by Limb pick (2026-12-21), "Mobs hop and crawl too", and "A bow or crossbow needs both arms": a mob's lost
 * limbs are worked by Jaymo's Kitchen's {@code handicap.MobHandicaps}, the same in both packs (half speed on one leg, a
 * crawl drawn lying with none, slower on one arm, no jump; a bow or a crossbow dropped on one arm). This is Powers' end of
 * it (our own code): Kitchen is reached by name (Powers builds against an older Kitchen jar), told which parts a mob has
 * lost with nothing fitted in their place ({@link Dismember#standIn}: a smith's limb on a Kingdoms villager counts), and
 * asked to rework a mob on each change ({@code Dismember#legs}, {@code ArmlessMobs#sync}) and on ArmlessMobs' own
 * check every {@code ArmlessMobs#CHECK_TICKS}.
 */
public final class MobHandicaps {
	private static final String KITCHEN = "com.jaymoskitchen.handicap.MobHandicaps";
	/** Kitchen's own modifiers, to tell a mob it reworked from one it never touched. */
	private static final Identifier KITCHEN_SPEED = Identifier.fromNamespaceAndPath("jaymoskitchen", "lost_limbs_speed");
	private static final Identifier KITCHEN_JUMP = Identifier.fromNamespaceAndPath("jaymoskitchen", "lost_limbs_jump");

	private static boolean looked;
	private static @org.jspecify.annotations.Nullable MethodHandle update;

	private MobHandicaps() {
	}

	/** Whether Kitchen works mobs' handicaps (else Dismember keeps its old flat slowness for them). */
	public static boolean available() {
		return handle() != null;
	}

	/** {@code mob}'s limbs changed: Kitchen reworks its gait, speed, jump and hands. False if Kitchen can't. */
	public static boolean update(Mob mob) {
		MethodHandle handle = handle();
		if (handle == null) {
			return false;
		}
		try {
			handle.invokeExact(mob);
			return true;
		} catch (Throwable e) {
			JaymosPowers.LOGGER.warn("Couldn't have Jaymo's Kitchen rework a mob's lost limbs", e);
			update = null;
			return false;
		}
	}

	/**
	 * ArmlessMobs' check ({@code gone}: the parts lost with nothing fitted): a mob with something lost, or one Kitchen
	 * slowed before, is reworked; a whole mob never touched costs two attribute lookups.
	 */
	public static void sync(Mob mob, int gone) {
		if ((gone & (Dismember.ARMS | Dismember.LEGS)) == 0 && !reworked(mob)) {
			return;
		}
		if (Dismember.legsSlowed(mob)) {
			// the old flat slowness (saved on mobs from before): taken off, and the rest reworked with it
			Dismember.legs(mob, Dismember.missing(mob));
			return;
		}
		update(mob);
	}

	private static boolean reworked(LivingEntity mob) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = mob.getAttribute(Attributes.JUMP_STRENGTH);
		return speed != null && speed.getModifier(KITCHEN_SPEED) != null || jump != null && jump.getModifier(KITCHEN_JUMP) != null;
	}

	@SuppressWarnings("unchecked")
	private static @org.jspecify.annotations.Nullable MethodHandle handle() {
		if (!looked) {
			looked = true;
			try {
				Class<?> kitchen = Class.forName(KITCHEN);
				update = MethodHandles.publicLookup().findStatic(kitchen, "update", MethodType.methodType(void.class, Mob.class));
				// what counts as lost: Powers' own mask, less what's fitted in its place
				ToIntFunction<LivingEntity> lost = body -> Dismember.missing(body) & ~Dismember.standIn(body);
				kitchen.getMethod("lostBy", ToIntFunction.class).invoke(null, lost);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no mob handicaps (older Kitchen?): lost legs only slow mobs", e);
				update = null;
			}
		}
		return update;
	}
}
