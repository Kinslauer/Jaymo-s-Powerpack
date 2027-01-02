package com.jaymospowers.power.darktide;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Undertow held ({@link DarktideUnder}): under, the counter on the way down, the cut on the way up, and the bucket. */
public final class UnderTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A Darktide user with every ability and a full bar, on a floor, out of the rain. */
	private static ServerPlayer user(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = PowerFightTests.holder(helper, "darktide", ItemStack.EMPTY);
		DarktidePower.live(player).flow = DarktideFlow.MAX;
		return player;
	}

	private static Zombie man(GameTestHelper helper, double z) {
		Zombie man = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, z));
		man.setBaby(false);
		return man;
	}

	/** A tap never goes under; held, you do, flat on the ground and draining, and what was after you from afar isn't any more. */
	@GameTest(maxTicks = 100)
	public void heldYouGoUnderAndTheyLoseYou(GameTestHelper helper) {
		ServerPlayer player = user(helper);
		Zombie far = man(helper, 7.5);
		far.setNoAi(true);
		DarktideUnder.key(player, true);
		DarktideUnder.key(player, false);
		check(helper, DarktidePower.live(player).under == null, "a tap stays up");
		DarktidePower.clearCooldowns(player);
		DarktidePower.live(player).undertow = null;
		DarktidePower.live(player).flow = DarktideFlow.MAX;
		DarktideUnder.key(player, true);
		far.setTarget(player);
		helper.runAfterDelay(40, () -> {
			DarktideLive live = DarktidePower.live(player);
			check(helper, DarktideUnder.formed(player) && player.getBbHeight() < 0.5F, "held, they're a pool: %s high", player.getBbHeight());
			check(helper, live.flow < 85.0F && live.flow > 50.0F, "and it drains: %s left", live.flow);
			check(helper, far.getTargetUnchecked() == null, "and a zombie five blocks off has lost them");
			float health = player.getHealth();
			player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(far), 6.0F);
			check(helper, player.getHealth() == health, "a blow goes over them");
			DarktideUnder.key(player, false);
			helper.runAfterDelay(3, () -> {
				check(helper, !DarktideUnder.away(player) && player.getBbHeight() > 1.5F, "let go, they're up again: %s high", player.getBbHeight());
				PowerFightTests.gone(helper, player);
				helper.succeed();
			});
		});
	}

	/** Struck on the way down: unhurt, and the striker goes under too, and comes up hurt. */
	@GameTest(maxTicks = 100)
	public void aBlowOnTheWayDownDragsItsOwnerUnder(GameTestHelper helper) {
		ServerPlayer player = user(helper);
		Zombie man = man(helper, 4.0);
		man.setNoAi(true);
		DarktideUnder.key(player, true);
		helper.runAfterDelay(11, () -> {
			check(helper, DarktideUnder.away(player) && !DarktideUnder.formed(player), "they're going down");
			float health = player.getHealth(), his = man.getHealth();
			player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(man), 6.0F);
			check(helper, player.getHealth() == health, "the blow does nothing");
			helper.runAfterDelay(12, () -> {
				check(helper, DarktideUnder.held(man) && man.distanceTo(player) < 0.5F, "he's under with them: %s off", man.distanceTo(player));
				DarktideUnder.key(player, false);
				helper.runAfterDelay(3, () -> {
					check(helper, !DarktideUnder.held(man) && man.getHealth() < his, "and comes up hurt: %s of %s", man.getHealth(), his);
					PowerFightTests.gone(helper, player);
					helper.succeed();
				});
			});
		});
	}

	/** Scooped up, carried off, poured out; and a bucket put down lets them go. */
	@GameTest(maxTicks = 160)
	public void aFriendCarriesThemInABucket(GameTestHelper helper) {
		ServerPlayer player = user(helper), friend = PowerFightTests.holder(helper, "wind", ItemStack.EMPTY);
		friend.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
		DarktideUnder.key(player, true);
		helper.runAfterDelay(25, () -> {
			DarktideUnder.scoop(friend, player, InteractionHand.MAIN_HAND);
			ItemStack full = friend.getMainHandItem();
			check(helper, full.is(DarktideUnder.BUCKET) && player.getUUID().equals(full.get(DarktideUnder.WHO)), "the bucket has them: %s", full);
			DarktideUnder.key(player, false);
			helper.runAfterDelay(5, () -> {
				check(helper, DarktideUnder.bucketed(player), "letting go of the key leaves them in it");
				float health = player.getHealth();
				player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().lava(), 6.0F);
				check(helper, player.getHealth() == health, "nothing reaches them in there");
				Vec3 out = helper.absoluteVec(new Vec3(1.5, 1.0, 6.5));
				friend.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
				DarktideUnder.pour(friend, player.getUUID(), out);
				check(helper, !DarktideUnder.away(player) && player.position().distanceTo(out) < 0.6, "poured out where it was poured: %s off",
					player.position().distanceTo(out));
				DarktidePower.clearCooldowns(player);
				DarktideUnder.key(player, true);
				helper.runAfterDelay(25, () -> {
					DarktideUnder.scoop(friend, player, InteractionHand.MAIN_HAND);
					ItemStack again = friend.getMainHandItem().copy();
					friend.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					helper.runAfterDelay(3, () -> {
						check(helper, !DarktideUnder.away(player), "the bucket gone, they're out of it");
						friend.setItemInHand(InteractionHand.MAIN_HAND, again);
						// (a test's player has no connection to tick its pack)
						friend.getInventory().tick();
						check(helper, friend.getMainHandItem().is(Items.BUCKET), "and an old one is only a bucket: %s", friend.getMainHandItem());
						PowerFightTests.gone(helper, player);
						PowerFightTests.gone(helper, friend);
						helper.succeed();
					});
				});
			});
		});
	}
}
