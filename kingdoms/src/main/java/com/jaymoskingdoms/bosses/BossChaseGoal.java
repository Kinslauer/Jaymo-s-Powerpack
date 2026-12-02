package com.jaymoskingdoms.bosses;

import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * A {@link StagedBoss} walks after its target unless the move it is making holds it in place, and stands still while it
 * changes stage. Ported from Celestial Ascent by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 */
public class BossChaseGoal extends Goal {
	private final StagedBoss boss;
	private int repath;

	public BossChaseGoal(StagedBoss boss) {
		this.boss = boss;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		LivingEntity t = this.boss.getTarget();
		return t != null && t.isAlive() && !this.boss.inTransition();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		LivingEntity t = this.boss.getTarget();
		if (t == null) {
			return;
		}
		BossAttack a = this.boss.currentAttack();
		if (a != null && a.locksMovement) {
			return;
		}
		if (this.boss.distanceTo(t) < 2.5 + this.boss.getBbWidth() / 2) {
			this.boss.getNavigation().stop();
			return;
		}
		if (--this.repath <= 0) {
			this.repath = 10;
			this.boss.getNavigation().moveTo(t, 1.0);
		}
	}

	@Override
	public void stop() {
		this.boss.getNavigation().stop();
	}
}
