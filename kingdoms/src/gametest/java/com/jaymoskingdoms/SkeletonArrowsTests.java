package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;

/** A skeleton's arrows ({@link MobAmmo}): endless out of a quiver, and without one only what it carries and what it finds. */
public final class SkeletonArrowsTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static Skeleton archer(GameTestHelper helper, boolean quiver) {
		final Skeleton archer = helper.spawn(EntityTypes.SKELETON, new BlockPos(1, 2, 1));
		archer.setNoAi(true);
		archer.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		archer.setAttached(MobAmmo.QUIVER, quiver);
		return archer;
	}

	@GameTest
	public void aQuiverNeverRunsOutUntilItsBroken(final GameTestHelper helper) {
		final Skeleton archer = archer(helper, true);
		for (int i = 0; i < 100; i++) {
			check(helper, MobAmmo.spend(archer, MobAmmo.Kind.ARROWS), "a skeleton with a quiver always has another arrow");
		}
		MobAmmo.damageQuiver(helper.getLevel(), archer, 1000.0F, archer.position());
		check(helper, !MobAmmo.wearsQuiver(archer), "a hard enough blow breaks the quiver");
		check(helper, !MobAmmo.spend(archer, MobAmmo.Kind.ARROWS), "and its arrows are gone with it");
		Leftovers.monsters(helper);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void withoutOneItHasWhatItCarriesAndFinds(final GameTestHelper helper) {
		final Skeleton archer = archer(helper, false);
		int shot = 0;
		while (MobAmmo.spend(archer, MobAmmo.Kind.ARROWS)) {
			shot++;
			check(helper, shot <= MobAmmo.SKELETON_ARROWS[1], "no more than it carries");
		}
		check(helper, shot >= MobAmmo.SKELETON_ARROWS[0], "it had arrows to begin with, and shot " + shot);
		final ItemEntity stack = new ItemEntity(helper.getLevel(), archer.getX(), archer.getY(), archer.getZ(), new ItemStack(Items.ARROW, 30));
		stack.setNoPickUpDelay();
		helper.getLevel().addFreshEntity(stack);
		helper.succeedWhen(() -> {
			check(helper, MobAmmo.left(archer, MobAmmo.Kind.ARROWS) == 30 && stack.isRemoved(), "it takes up all it finds");
			Leftovers.monsters(helper);
		});
	}
}
