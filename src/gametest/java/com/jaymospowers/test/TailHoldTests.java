package com.jaymospowers.test;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.TailHold;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-13): "You should be able to grab foxes racoons or any animal carrying something by the tail or hang them
 * upside down, and a left mouse click shakes them to drop it. you can also hold left mouse to kill it". F + a tap at a fox
 * hangs it by the tail from the right hand; a shake drops what's in its mouth; the held kill kills it; a cow is too big.
 */
public final class TailHoldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void lookAt(final GameTestHelper helper, final ServerPlayer player, final Vec3 from, final Vec3 at) {
		final Vec3 feet = helper.absoluteVec(from);
		player.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
	}

	@GameTest
	public void aFoxHungByTheTailIsShakenAndKilled(final GameTestHelper helper) {
		final Mob fox = (Mob) helper.spawn(EntityTypes.FOX, new BlockPos(1, 1, 1));
		fox.setNoAi(true);
		fox.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SWEET_BERRIES));
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		lookAt(helper, player, new Vec3(2.7, 1.0, 1.5), fox.getBoundingBox().getCenter());
		check(helper, TailHold.takes(fox), "a wild fox can be taken by the tail");
		check(helper, Carry.grabByTail(player), "F + a tap takes it by the tail");
		check(helper, Carry.inArms(player) == fox, "it's in hand");
		final Carry.Carrying carrying = player.getAttached(Carry.CARRYING);
		check(helper, carrying != null && carrying.hold() == Carry.PART, "hung from the right hand");
		check(helper, TailHold.hung(fox), "hung by the tail");
		check(helper, TailHold.hanging(player) == fox, "attack is the tail hold's");
		TailHold.shake(player, fox);
		check(helper, fox.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty(), "the shake empties its mouth");
		check(helper, !helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0),
			item -> item.getItem().is(Items.SWEET_BERRIES)).isEmpty(), "and the berries fall out");
		TailHold.kill(player, fox);
		check(helper, !fox.isAlive() || fox.isRemoved(), "the held kill kills it");
		check(helper, Carry.inArms(player) == null, "and it's out of hand");
		helper.succeed();
	}

	@GameTest
	public void aCowIsNoTailGrab(final GameTestHelper helper) {
		final LivingEntity cow = (LivingEntity) helper.spawn(EntityTypes.COW, new BlockPos(1, 1, 1));
		check(helper, !TailHold.takes(cow), "a cow is too big to hang by the tail");
		helper.succeed();
	}
}
