package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.MobAmmo;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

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

	/** An arrow of {@code archer}'s in the air over {@code at}, on its way straight down. */
	private static Arrow shot(GameTestHelper helper, Skeleton archer, Vec3 at) {
		final Arrow arrow = new Arrow(helper.getLevel(), archer, new ItemStack(Items.ARROW), null);
		final Vec3 from = helper.absoluteVec(at);
		arrow.setPos(from.x, from.y, from.z);
		arrow.setDeltaMovement(0.0, -0.8, 0.0);
		helper.getLevel().addFreshEntity(arrow);
		return arrow;
	}

	@GameTest(maxTicks = 100)
	public void aQuiversArrowBreaksWhenItsPulledUp(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(5, 1, 5), Blocks.STONE);
		final Arrow endless = shot(helper, archer(helper, true), new Vec3(3.5, 4.0, 3.5));
		final Arrow counted = shot(helper, archer(helper, false), new Vec3(5.5, 4.0, 5.5));
		check(helper, MobAmmo.snaps(endless) && !MobAmmo.snaps(counted), "only an arrow out of a quiver is marked to break");
		check(helper, counted.pickup == AbstractArrow.Pickup.ALLOWED, "any other can be picked up");
		helper.runAfterDelay(40, () -> {
			check(helper, !endless.isRemoved() && !counted.isRemoved(), "both stick where they land");
			final ServerPlayer player = helper.makeMockServerPlayerInLevel();
			player.setGameMode(GameType.SURVIVAL);
			endless.playerTouch(player);
			check(helper, endless.isRemoved(), "the one out of a quiver breaks when a player goes to pick it up");
			check(helper, player.getInventory().countItem(Items.ARROW) == 0, "and gives them nothing");
			counted.playerTouch(player);
			check(helper, counted.isRemoved() && player.getInventory().countItem(Items.ARROW) == 1, "the other is picked up whole");
			player.discard();
			Leftovers.monsters(helper);
			helper.succeed();
		});
	}
}
