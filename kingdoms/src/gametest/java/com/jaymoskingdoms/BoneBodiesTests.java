package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.night.undead.BoneBodies.Body;
import com.jaymoskingdoms.night.undead.BoneBodies;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;

/** The skeletons' bodies ({@link BoneBodies}): the Cavegrown's crust, the Bronze Guard's shield, Ragbones' rush, the Stagbone's range. */
public final class BoneBodiesTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static Skeleton skeleton(GameTestHelper helper, Body body) {
		final Skeleton skeleton = helper.spawn(EntityTypes.SKELETON, new BlockPos(1, 2, 1));
		skeleton.setNoAi(true);
		skeleton.setYBodyRot(0.0F);
		skeleton.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		BoneBodies.give(skeleton, body);
		return skeleton;
	}

	private static DamageSource blow(GameTestHelper helper, Item weapon) {
		final Zombie foe = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 3));
		foe.setNoAi(true);
		foe.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		return helper.getLevel().damageSources().mobAttack(foe);
	}

	@GameTest
	public void theCrustTakesThreeBlows(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Skeleton skeleton = skeleton(helper, Body.CAVEGROWN);
		final DamageSource sword = blow(helper, Items.STONE_SWORD);
		for (int i = 0; i < BoneBodies.CRUST_BLOWS; i++) {
			skeleton.damageCooldownTime = 0;
			check(helper, BoneBodies.crustLost(skeleton) == i, "a layer off for each blow");
			check(helper, !skeleton.hurtServer(level, sword, 1.0F), "the crust takes blow " + (i + 1));
		}
		skeleton.damageCooldownTime = 0;
		check(helper, skeleton.hurtServer(level, sword, 1.0F), "and the next lands");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest
	public void aPickaxeBreaksTheCrustAtOnce(final GameTestHelper helper) {
		final Skeleton skeleton = skeleton(helper, Body.CAVEGROWN);
		check(helper, skeleton.hurtServer(helper.getLevel(), blow(helper, Items.IRON_PICKAXE), 1.0F), "a pickaxe's blow lands");
		check(helper, BoneBodies.crustLost(skeleton) == BoneBodies.CRUST_BLOWS, "and all the crust is off");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest
	public void theBronzeShieldStopsArrowsFromTheFront(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Skeleton guard = skeleton(helper, Body.BRONZE_GUARD);
		check(helper, Rearm.isMelee(guard.getMainHandItem()), "a Bronze Guard has a blade");
		check(helper, !MobAmmo.wearsQuiver(guard), "and no quiver");
		final Skeleton archer = helper.spawn(EntityTypes.SKELETON, new BlockPos(1, 2, 4));
		archer.setNoAi(true);
		final DamageSource shot = level.damageSources().arrow(new Arrow(level, archer, new ItemStack(Items.ARROW), null), archer);
		// (it faces south, toward the archer)
		check(helper, !guard.hurtServer(level, shot, 1.0F), "an arrow from the front is stopped");
		check(helper, guard.hurtServer(level, blow(helper, Items.STONE_SWORD), 1.0F), "a blow isn't");
		guard.damageCooldownTime = 0;
		guard.setYBodyRot(180.0F);
		check(helper, guard.hurtServer(level, shot, 1.0F), "nor an arrow from behind");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest
	public void ragbonesRushesEmptyHandedAndTheStagboneShootsFar(final GameTestHelper helper) {
		final Skeleton skeleton = skeleton(helper, Body.NONE);
		check(helper, BoneBodies.name(skeleton) == null, "a plain skeleton keeps its name");
		check(helper, BoneBodies.shotRange(skeleton, 225.0F) == 225.0F, "and its range");
		final double plain = skeleton.getAttributeValue(Attributes.MOVEMENT_SPEED);
		skeleton.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		BoneBodies.give(skeleton, Body.RAGBONES);
		check(helper, skeleton.getAttributeValue(Attributes.MOVEMENT_SPEED) > plain * 1.2, "Ragbones is quicker with empty hands");
		check(helper, BoneBodies.name(skeleton) != null, "and has its own name");
		final Skeleton hunter = skeleton(helper, Body.STAGBONE);
		check(helper, BoneBodies.shotRange(hunter, 225.0F) > 225.0F, "a Stagbone shoots from further off");
		check(helper, hunter.getAttributeValue(Attributes.FOLLOW_RANGE) > skeleton.getAttributeValue(Attributes.FOLLOW_RANGE), "and sees further");
		skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
		// (the game tells of what it holds as it ticks)
		helper.succeedWhen(() -> {
			check(helper, Math.abs(skeleton.getAttributeValue(Attributes.MOVEMENT_SPEED) - plain) < 0.001, "with a weapon it slows to a walk");
			Leftovers.monsters(helper);
		});
	}
}
