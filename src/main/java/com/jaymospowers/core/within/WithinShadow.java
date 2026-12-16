package com.jaymospowers.core.within;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.level.Level;

/**
 * <b>The grey figure</b> of the Within (Andy's picks, 2026-12-16): a faceless grey shape of a person, the first on the editor's
 * list of opponents and its default. It wears nothing but what it's handed and holds the weapon of the string you were
 * setting. It has no fight of its own: {@link WithinFoes} walks it and throws its blows (through Kingdoms' mob combat, which
 * counts it a humanoid fighter), and nothing else uses it. Never saved past its bout ({@link WithinFoes} sends away one it
 * doesn't know).
 */
public class WithinShadow extends PathfinderMob {
	/** A person's health, a quick step, and a bare hand's blow (the weapon it holds adds its own). */
	static final double HEALTH = 20.0, SPEED = 0.3, DAMAGE = 1.0;

	public WithinShadow(EntityType<? extends WithinShadow> type, Level level) {
		super(type, level);
		this.xpReward = 0;
		this.setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.FOLLOW_RANGE, 24.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		// (only without Jaymo's Kingdoms to throw its blows: then it fights the one it's set on plainly)
		this.goalSelector.addGoal(2, new net.minecraft.world.entity.ai.goal.MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected boolean shouldDropLoot(net.minecraft.server.level.ServerLevel level) {
		return false;
	}
}
