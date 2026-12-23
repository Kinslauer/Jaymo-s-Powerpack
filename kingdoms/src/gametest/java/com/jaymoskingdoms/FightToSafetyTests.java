package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * One running for safety looks at every mob round them ({@link FightToSafety#pressed}): a goal mob's brain keeps no attack
 * target, and asking it for one stopped the server.
 */
public final class FightToSafetyTests {
	@GameTest
	public void aGoalMobBesideOneRunningIsNoCrash(final GameTestHelper helper) {
		final Villager runner = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
		final Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, 1, 1));
		if (zombie.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			throw helper.assertionException("a zombie's brain keeps an attack target now: this test needs another mob");
		}
		LivingEntity foe = FightToSafety.pressed(runner, runner.tickCount, null);
		if (foe != null) {
			throw helper.assertionException("a zombie after nobody shouldn't press them, %s did", foe);
		}
		zombie.setTarget(runner);
		foe = FightToSafety.pressed(runner, runner.tickCount, null);
		if (foe != zombie) {
			throw helper.assertionException("the zombie set on them, with nowhere to run, should press them, not %s", foe);
		}
		helper.succeed();
	}
}
