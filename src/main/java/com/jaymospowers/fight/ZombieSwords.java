package com.jaymospowers.fight;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

/** Vanilla still owns pursuit, sight and attack cooldown. Finish an in-flight stroke before handing back to vanilla. */
public final class ZombieSwords {
	static @org.jspecify.annotations.Nullable Boolean testEnabled;

	public static boolean nearby(Mob mob) {
		boolean enabled = testEnabled != null ? testEnabled : FightModules.ZOMBIE_SWORDS;
		return enabled && mob.getType() == EntityTypes.ZOMBIE && !mob.isBaby()
			&& Style.of(mob.getMainHandItem()) == Style.SWORD
			&& mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), 32);
	}

	public static boolean fight(Mob mob, boolean ready) {
		if (!ready || Swing.busy(mob)) {
			Guard.hold(mob, true, GuardStance.MIDDLE);
			return false;
		}
		release(mob);
		Swing.mobStroke(mob, null);
		return Swing.busy(mob);
	}

	public static void release(Mob mob) {
		Guard.hold(mob, false, GuardStance.MIDDLE);
		Guard.drop(mob);
	}
}
