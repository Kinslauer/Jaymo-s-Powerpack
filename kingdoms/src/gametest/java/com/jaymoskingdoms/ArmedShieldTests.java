package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.MobShields;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A monster with a shield that fights with Powers' strokes: the shield still has its say, and never comes up mid-stroke. */
public final class ArmedShieldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void aShieldComesBeforeTheStrokeButNotDuringIt(final GameTestHelper helper) throws ReflectiveOperationException {
		for (int x = 0; x < 6; x++) {
			for (int z = 0; z < 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final Field on = Class.forName("com.jaymospowers.fight.ArmedHumanoids").getDeclaredField("testArmed");
		on.setAccessible(true);
		final var player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final var foe = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(2.5, 1, 4), EntitySpawnReason.MOB_SUMMONED);
		final Zombie mob = helper.spawn(EntityTypes.ZOMBIE, new Vec3(2.5, 1, 2.5), EntitySpawnReason.MOB_SUMMONED);
		// (a monster may be moved as it spawns)
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
		mob.snapTo(at.x, at.y, at.z, 0, 0);
		player.snapTo(at.x + 3, at.y, at.z, 0, 0);
		mob.setBaby(false);
		mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		mob.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		mob.setTarget(foe);
		check(helper, mob.getTarget() == foe && mob.distanceTo(foe) < 2, "its foe is before it, " + mob.distanceTo(foe) + " off, target " + mob.getTarget());
		try {
			on.set(null, true);
			check(helper, PowersCompat.armedFighter(mob), "it fights with strokes");
			final MeleeAttackGoal goal = new MeleeAttackGoal(mob, 1, false);
			// its shield up for a shot on its way: no stroke, however near its foe
			mob.setTarget(null);
			check(helper, MobShields.incoming(mob, 40, 0, 20), "shield up for a shot");
			mob.setTarget(foe);
			goal.tick();
			check(helper, MobShields.guarding(mob) && !PowersCompat.striking(mob), "the shield comes first");
			mob.stopUsingItem();
			check(helper, MobShields.guard(mob, foe) && MobShields.guarding(mob), "it would raise it again");
			mob.stopUsingItem();
			// mid-stroke the shield stays down
			Class.forName("com.jaymospowers.fight.ArmedHumanoids").getMethod("fight", net.minecraft.world.entity.Mob.class, boolean.class).invoke(null, mob, true);
			check(helper, PowersCompat.striking(mob), "a stroke under way");
			check(helper, !MobShields.guard(mob, foe) && !MobShields.guarding(mob), "no shield mid-stroke");
		} finally {
			on.set(null, null);
			mob.discard();
			foe.discard();
			player.discard();
		}
		helper.succeed();
	}
}
