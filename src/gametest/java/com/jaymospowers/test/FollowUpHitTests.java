package com.jaymospowers.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;

/** The pause after a hit is {@code damageCooldownTime}: every power's follow-up blow clears that one, so this holds the game to it. */
public final class FollowUpHitTests {
	@GameTest
	public void clearingTheDamageCooldownLetsTheNextBlowIn(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Zombie body = helper.spawn(EntityTypes.ZOMBIE, new Vec3(2.5, 1.0, 2.5), EntitySpawnReason.MOB_SUMMONED);
		Zombie by = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 2.5), EntitySpawnReason.MOB_SUMMONED);
		body.setNoAi(true);
		by.setNoAi(true);
		body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
		body.setHealth(100.0F);
		DamageSource blow = level.damageSources().mobAttack(by);
		body.hurtServer(level, blow, 5.0F);
		float first = body.getHealth();
		body.setInvulnerableTime(0);
		body.hurtServer(level, blow, 5.0F);
		float second = body.getHealth();
		body.damageCooldownTime = 0;
		body.hurtServer(level, blow, 5.0F);
		float third = body.getHealth();
		if (first >= 100.0F || second != first || third >= second) {
			throw helper.assertionException("the pause swallows a second blow until damageCooldownTime is cleared: %s, %s, %s", first, second, third);
		}
		helper.succeed();
	}
}
