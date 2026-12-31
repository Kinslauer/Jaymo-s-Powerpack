package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.RisenBodies.Body;
import com.jaymoskingdoms.night.undead.RisenBodies;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;

/** The risen dead's bodies ({@link RisenBodies}): the Gravebound's lid, the Starveling's frailty and reach, who gets up a soldier. */
public final class RisenBodiesTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static Zombie zombie(GameTestHelper helper, Body body) {
		final Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		zombie.setNoAi(true);
		zombie.setBaby(false);
		zombie.setYBodyRot(0.0F);
		RisenBodies.give(zombie, body);
		return zombie;
	}

	@GameTest
	public void theLidStopsBlowsFromBehindUntilItBreaks(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Zombie zombie = zombie(helper, Body.GRAVEBOUND);
		final Skeleton archer = helper.spawn(EntityTypes.SKELETON, new BlockPos(1, 2, 4));
		archer.setNoAi(true);
		final DamageSource shot = level.damageSources().arrow(new Arrow(level, archer, new ItemStack(Items.ARROW), null), archer);
		// (it faces south, toward the archer)
		check(helper, zombie.hurtServer(level, shot, 1.0F), "a shot from the front lands");
		zombie.setYBodyRot(180.0F);
		for (int i = 0; i < RisenBodies.LID_BLOWS; i++) {
			zombie.damageCooldownTime = 0;
			final float before = zombie.getHealth();
			check(helper, RisenBodies.lidOn(zombie), "the lid is still on");
			check(helper, !zombie.hurtServer(level, shot, 1.0F) && zombie.getHealth() == before, "the lid stops a shot from behind");
		}
		check(helper, !RisenBodies.lidOn(zombie), "the last blow breaks it off");
		zombie.damageCooldownTime = 0;
		check(helper, zombie.hurtServer(level, shot, 1.0F), "and the next lands");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest
	public void theLidDoesNotStopAnAvalanche(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Zombie zombie = zombie(helper, Body.GRAVEBOUND);
		final Skeleton above = helper.spawn(EntityTypes.SKELETON, new BlockPos(1, 2, 4));
		above.setNoAi(true);
		zombie.setYBodyRot(180.0F);
		// (as one brought down by a power strikes: thrown, by whoever called it, with nothing flying)
		check(helper, zombie.hurtServer(level, level.damageSources().thrown(above, above), 1.0F), "it strikes from behind, lid or no lid");
		check(helper, RisenBodies.lidOn(zombie), "and leaves the lid on");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest
	public void theStarvelingIsFrailAndReachesFurther(final GameTestHelper helper) {
		final Zombie zombie = zombie(helper, Body.NONE);
		final float whole = zombie.getMaxHealth();
		check(helper, RisenBodies.name(zombie) == null, "a plain zombie keeps its name");
		RisenBodies.give(zombie, Body.STARVELING);
		check(helper, Math.abs(zombie.getMaxHealth() - whole * 0.8F) < 0.01F && zombie.getHealth() <= zombie.getMaxHealth(), "a fifth less health");
		final Skeleton prey = helper.spawn(EntityTypes.SKELETON, new BlockPos(1, 2, 1));
		prey.setNoAi(true);
		// (the game's reach is about 0.83 past a zombie's box: this far is out of it, but not out of the long arms')
		prey.snapTo(zombie.getX(), zombie.getY(), zombie.getZ() + 1.65, 0.0F, 0.0F);
		check(helper, zombie.isWithinMeleeAttackRange(prey), "its long arms reach");
		RisenBodies.give(zombie, Body.NONE);
		check(helper, !zombie.isWithinMeleeAttackRange(prey) && Math.abs(zombie.getMaxHealth() - whole) < 0.01F, "a plain zombie's don't, and it is hale again");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest
	public void theArmedDeadRiseAsSoldiers(final GameTestHelper helper) {
		final RandomSource random = helper.getLevel().getRandom();
		int soldiers = 0;
		for (int i = 0; i < 200; i++) {
			if (RisenBodies.risesAs(EntityTypes.ZOMBIE_VILLAGER, EntityTypes.VILLAGER, true, Climate.PLAINS, random) == EntityTypes.ZOMBIE) {
				soldiers++;
			}
			check(helper, RisenBodies.risesAs(EntityTypes.ZOMBIE_VILLAGER, EntityTypes.VILLAGER, false, Climate.PLAINS, random) == EntityTypes.ZOMBIE_VILLAGER,
				"the unarmed rise as they did");
			check(helper, RisenBodies.risesAs(null, EntityTypes.COW, true, Climate.PLAINS, random) == null, "a beast doesn't rise");
		}
		check(helper, soldiers > 50 && soldiers < 150, "about half the armed get up as soldiers: " + soldiers);
		Leftovers.monsters(helper);
		helper.succeed();
	}
}
