package com.jaymospowers.power.web;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Where the {@link Pallbearer} can be reached: an ankle, a knee, or its chest while it's down. Not seen, never saved, and put where that
 * part of it is every tick; a blow on it goes to the giant. It's a living thing only so that everything that can strike one can strike it.
 */
public class PallJoint extends Mob {
	/** Which it is: the left ankle, the right, the left knee, the right, and its chest. */
	public static final int KNEES = 2, CHEST = 4, MANY = 5;
	public static final float WIDE = 11.0F, HIGH = 10.0F;

	@Nullable Pallbearer giant;
	int which;

	public PallJoint(EntityType<? extends PallJoint> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.setNoAi(true);
		this.noPhysics = true;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, Pallbearer.LEG).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.MOVEMENT_SPEED, 0.0);
	}

	@Override
	public void tick() {
		// (it does nothing by itself: the giant carries it)
		if (this.level().isClientSide()) {
			super.tick();
		} else if (this.giant == null || this.giant.isRemoved()) {
			this.discard();
		} else {
			this.baseTick();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return this.giant != null && this.giant.struck(level, this.which, source, amount);
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (this.level().isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		return this.giant != null && this.which == CHEST && player instanceof net.minecraft.server.level.ServerPlayer one && this.giant.climbs(one) ? InteractionResult.SUCCESS_SERVER : InteractionResult.PASS;
	}

	@Override
	public void checkDespawn() {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity entity) {
		return false;
	}

	@Override
	public boolean canBeSeenAsEnemy() {
		return false;
	}

	@Override
	public boolean isAffectedByPotions() {
		return false;
	}
}
