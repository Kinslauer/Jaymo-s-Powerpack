package com.jaymoskingdoms.bosses;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A {@link StagedBoss} that flies (the Astral Seraph, the Nebula Leviathan): no path-finding, it circles its target at a
 * height over it and steers straight there, and hangs where it is while a move holds it still. Ported from Celestial
 * Ascent's {@code FlyingBoss} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 */
public abstract class FlyingStagedBoss extends StagedBoss {
	protected FlyingStagedBoss(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
	}

	/** How high over its target it flies. */
	protected double hoverHeight() {
		return 6.0;
	}

	/** The circle it flies round its target. */
	protected double orbitRadius() {
		return 9.0;
	}

	protected double flySpeed() {
		return 0.45;
	}

	@Override
	protected boolean flies() {
		return true;
	}

	@Override
	protected String moveAnimation() {
		return "fly";
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 48.0F));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		LivingEntity target = this.getTarget();
		BossAttack move = this.currentAttack();
		if (this.inTransition() || move != null && move.locksMovement) {
			this.setDeltaMovement(this.getDeltaMovement().scale(0.6));
			return;
		}
		if (move != null) {
			// a move that flies it about (a dive, a lunge, its coils) steers it itself
			return;
		}
		if (target == null || !target.isAlive()) {
			this.setDeltaMovement(this.getDeltaMovement().scale(0.8).add(0, Math.sin(this.tickCount / 20.0) * 0.01, 0));
			return;
		}
		double angle = this.tickCount / 40.0;
		Vec3 desired = target.position().add(Math.cos(angle) * this.orbitRadius(), this.hoverHeight() + Math.sin(this.tickCount / 25.0),
			Math.sin(angle) * this.orbitRadius());
		Vec3 to = desired.subtract(this.position());
		Vec3 want = to.lengthSqr() > 1 ? to.normalize().scale(this.flySpeed()) : to.scale(0.3);
		this.setDeltaMovement(this.getDeltaMovement().scale(0.85).add(want.scale(0.15)));
		this.getLookControl().setLookAt(target, 30.0F, 30.0F);
		this.faceTowards(target.position());
	}

	@Override
	public void travel(Vec3 input) {
		this.move(MoverType.SELF, this.getDeltaMovement());
		this.setDeltaMovement(this.getDeltaMovement().scale(0.91));
	}

	@Override
	public boolean isNoGravity() {
		return true;
	}
}
