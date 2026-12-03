package com.jaymoskingdoms.stars;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.Level;

/**
 * A Void Wraith: a phasing spirit the Void Sovereign calls to its side ({@link VoidSovereign}), drifting through walls as a
 * vex does and putting out the light of whoever it touches (darkness). It fades after half a minute. Ported from Celestial
 * Ascent's {@code VoidWraith} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 */
public class VoidWraith extends Vex {
	/** How long a called wraith lasts (ticks). */
	public static final int LIFE_TICKS = 600;

	public VoidWraith(EntityType<? extends Vex> type, Level level) {
		super(type, level);
		this.xpReward = 12;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40.0).add(Attributes.ATTACK_DAMAGE, 8.0)
			.add(Attributes.FLYING_SPEED, 0.6).add(Attributes.MOVEMENT_SPEED, 0.6).add(Attributes.FOLLOW_RANGE, 32.0);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit && target instanceof LivingEntity l) {
			l.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0), this);
		}
		return hit;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return true;
	}
}
