package com.jaymoskingdoms.primal;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A raised eagle keeps by its owner (Andy's pick {@code ea_tame}): it sits where it's told, flies after one who walks off,
 * and flies beside one who flies, however fast. An eagle someone calls over from the hail wheel comes down by them the same
 * way. The rest of its day is {@link EagleDay}'s, near its owner. A chick runs after its owner on foot.
 */
final class EagleKeep extends Goal implements EagleMind.Ours {
	/** It sets off after its owner past this, has caught up within this, and is brought to them past this (blocks). */
	static final double FAR = 16.0, NEAR = 4.0, BACK = 48.0, CHICK_FAR = 6.0;
	/** This long after them without getting near (ticks), there's no way to them: it's brought as well. */
	static final int LOST = 200;
	/** The most it does to keep up (blocks a tick). */
	static final double FASTEST = 3.0;
	/** Nothing solid this far under its owner: they fly. */
	static final double HIGH = 4.0;

	private final EagleMind mind;
	private final Mob mob;
	private @Nullable Vec3 was;
	private boolean flies;
	/** How long it has been trying to get to them (ticks). */
	private int behind;

	EagleKeep(EagleMind mind) {
		this.mind = mind;
		this.mob = mind.mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
	}

	private boolean sitting() {
		return EagleBond.tame(this.mob) && EagleBond.sitting(this.mob);
	}

	/** Who it goes to, or null. */
	private @Nullable LivingEntity leader() {
		LivingEntity called = this.mind.calledBy();
		LivingEntity e = called != null ? called : EagleBond.owner(this.mob);
		return e != null && e.isAlive() && !e.isSpectator() && e.level() == this.mob.level() ? e : null;
	}

	@Override
	public boolean canUse() {
		if (this.mob.isPassenger() || this.mob.isVehicle() || this.mob.isLeashed()) {
			return false;
		}
		if (this.sitting()) {
			return true;
		}
		LivingEntity leader = this.leader();
		if (leader == null || this.mob.getTarget() != null) {
			return false;
		}
		this.flies = this.flying(leader);
		double far = this.mob.isBaby() ? CHICK_FAR : FAR;
		return this.mind.calledBy() != null || !this.mob.isBaby() && this.flies || leader.distanceToSqr(this.mob) > far * far;
	}

	@Override
	public boolean canContinueToUse() {
		if (this.canUse()) {
			return true;
		}
		LivingEntity leader = this.leader();
		// (on its way: right up to them, and down)
		return leader != null && this.mob.getTarget() == null && !this.mob.isPassenger() && !this.mob.isVehicle()
			&& (this.mind.aloft() || leader.distanceToSqr(this.mob) > NEAR * NEAR);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.was = null;
		this.behind = 0;
		this.mob.getNavigation().stop();
	}

	@Override
	public void stop() {
		this.mob.getNavigation().stop();
	}

	/** Whether {@code leader} is well off the ground and not on something. */
	private boolean flying(LivingEntity leader) {
		if (leader.onGround() || leader.isPassenger() || leader.isInWater()) {
			return false;
		}
		return leader.level().clip(new ClipContext(leader.position(), leader.position().subtract(0.0, HIGH, 0.0), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.ANY, leader)).getType() == HitResult.Type.MISS;
	}

	@Override
	public void tick() {
		if (!(this.mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.mind.dazed()) {
			this.mind.drop();
			return;
		}
		if (this.sitting()) {
			this.sitDown(level);
			return;
		}
		LivingEntity leader = this.leader();
		if (leader == null) {
			return;
		}
		Vec3 at = leader.position();
		double going = this.was == null ? 0.0 : Math.min(at.distanceTo(this.was), 8.0), d = Math.sqrt(leader.distanceToSqr(this.mob));
		this.was = at;
		this.behind = d > FAR && !this.flies ? this.behind + 1 : 0;
		if (d > BACK || this.behind > LOST) {
			this.behind = 0;
			this.bring(level, leader);
			return;
		}
		if (this.mob.isBaby()) {
			this.mob.getLookControl().setLookAt(leader);
			if (this.mob.tickCount % 10 == 0) {
				this.mob.getNavigation().moveTo(leader, 1.3);
			}
			return;
		}
		if (this.mob.tickCount % 10 == 0) {
			this.flies = this.flying(leader);
		}
		// (a little behind, to its own side, over their shoulder; or down beside them)
		Vec3 on = Vec3.directionFromRotation(0.0F, leader.getYRot());
		double side = (this.mob.getId() & 1) == 0 ? 1.0 : -1.0;
		if (this.flies || d > 7.0) {
			Vec3 aim = at.add(on.x * -1.5 - on.z * 2.5 * side, leader.getBbHeight() + 0.6, on.z * -1.5 + on.x * 2.5 * side);
			this.mind.fly(aim, Mth.clamp(going * 1.1 + Math.max(0.0, d - 3.5) * 0.06, EagleMind.PACE, FASTEST));
			return;
		}
		if (!this.mind.aloft()) {
			if (d > NEAR || this.mind.calledBy() != null && d > 1.8) {
				this.mind.takeOff();
			}
			return;
		}
		Vec3 aim = new Vec3(at.x - on.z * 1.3 * side, at.y, at.z + on.x * 1.3 * side);
		this.mind.fly(aim, EagleMind.PACE * 0.7);
		if (this.mob.onGround()) {
			this.mind.land();
		}
	}

	/** Down from where it is, and there it stays. */
	private void sitDown(ServerLevel level) {
		if (this.mob.isBaby()) {
			this.mob.getNavigation().stop();
			return;
		}
		if (this.mob.onGround()) {
			this.mind.land();
			if (this.mind.body.way() != EagleBody.Way.FOLDED) {
				this.mind.body.way(EagleBody.Way.FOLDED);
			}
			return;
		}
		if (this.mind.aloft()) {
			double y = Math.min(this.mob.getY() - 1.0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, this.mob.getBlockX(), this.mob.getBlockZ()));
			this.mind.fly(new Vec3(this.mob.getX(), y, this.mob.getZ()), EagleMind.PACE);
		}
	}

	/** Left behind: it comes out of the air over them. */
	private void bring(ServerLevel level, LivingEntity leader) {
		Vec3 at = leader.position().add(0.0, leader.getBbHeight() + 1.0, 0.0);
		if (!level.noCollision(this.mob, this.mob.getBoundingBox().move(at.subtract(this.mob.position())))) {
			at = leader.position();
		}
		this.mob.getNavigation().stop();
		this.mob.teleportTo(at.x, at.y, at.z);
		if (!this.mob.isBaby()) {
			this.mind.takeOff();
		}
		this.was = null;
	}
}
