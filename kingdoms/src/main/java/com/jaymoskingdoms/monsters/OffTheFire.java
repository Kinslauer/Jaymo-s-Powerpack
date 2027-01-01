package com.jaymoskingdoms.monsters;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.PanicGoal;

/**
 * One too big for the room round a campfire (an ogre, a Bogre, in the orc camp it lives in) walks off it when it burns. Nothing
 * else moves a monster with no foe, so it would stand there until it was dead. Only a campfire's heat does this, and only
 * with no foe: a burning arrow sends no ogre running from a fight.
 */
public final class OffTheFire extends PanicGoal {
	public OffTheFire(PathfinderMob mob, double speed) {
		super(mob, speed);
	}

	@Override
	protected boolean shouldPanic() {
		DamageSource last = this.mob.getLastDamageSource();
		return last != null && last.is(DamageTypes.CAMPFIRE) && this.mob.getTarget() == null;
	}
}
