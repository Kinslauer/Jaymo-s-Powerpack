package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.pickup.Belongings;
import com.jaymospowers.power.nanite.pickup.PickupFilter;
import com.jaymospowers.power.nanite.server.JunkServer;
import com.jaymospowers.power.nanite.server.PullServer;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Game tests for nanites gathering: drops drawn in, whose a thing is, the picking screen's rules, eating junk, and the long reach. */
public final class NaniteGatherTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static <T extends ServerPlayer> T host(final GameTestHelper helper, final T player, final long features) {
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 1, 3)));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(features).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	private static ServerPlayer fake(final GameTestHelper helper, final long features) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "gather" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		return host(helper, player, features);
	}

	private static ItemEntity lying(final GameTestHelper helper, final Item item, final int count, final double x, final double z) {
		final Vec3 at = helper.absoluteVec(new Vec3(x, 1.1, z));
		final ItemEntity drop = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, new ItemStack(item, count), 0.0, 0.0, 0.0);
		drop.setNoPickUpDelay();
		helper.getLevel().addFreshEntity(drop);
		return drop;
	}

	@GameTest(maxTicks = 100)
	public void aDropComesToYouAndIsPickedUp(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, helper.makeMockServerPlayerInLevel(), NanoFeatures.ALL);
		player.setGameMode(GameType.SURVIVAL);
		final ItemEntity near = lying(helper, Items.DIAMOND, 2, 5.7, 3.5);
		final ItemEntity thrown = lying(helper, Items.EMERALD, 1, 3.5, 5.7);
		thrown.setThrower(player);
		helper.succeedWhen(() -> {
			check(helper, player.getBoundingBox().inflate(0.3).contains(near.position()), "the diamonds come right up to you: %s", near.position());
			near.playerTouch(player); // (a test's player doesn't tick, so nothing it stands in is picked up by itself)
			check(helper, player.getInventory().countItem(Items.DIAMOND) == 2, "and are picked up");
			check(helper, !near.isAlive(), "and are gone from the ground");
			check(helper, thrown.isAlive() && !PullServer.pulling(thrown), "what a hand threw down stays");
			player.getInventory().clearContent();
			player.discard();
			thrown.discard();
		});
	}

	@GameTest
	public void theyLeaveWhatAPersonDroppedOrOwns(final GameTestHelper helper) {
		final ServerPlayer player = fake(helper, NanoFeatures.ALL);
		final ServerPlayer friend = host(helper, helper.makeMockServerPlayerInLevel(), 0L); // (in the world, so what falls from them knows it)
		friend.setGameMode(GameType.SURVIVAL);
		final Vec3 by = helper.absoluteVec(new Vec3(5.3, 1.0, 5.6));
		friend.snapTo(by.x, by.y, by.z, 0.0F, 0.0F);
		final ItemEntity loose = lying(helper, Items.IRON_INGOT, 1, 4.5, 3.5);
		check(helper, PullServer.mayPull(player, loose), "a drop that's nobody's comes");

		// out of a friend's body (dying, or their bag overflowing), not thrown by hand: still theirs
		final ItemEntity spilled = friend.drop(new ItemStack(Items.GOLD_INGOT), false, Prediction.SERVER_ONLY);
		spilled.setNoPickUpDelay();
		check(helper, friend.getUUID().equals(spilled.getAttached(Belongings.FELL_FROM)), "it knows who it fell from");
		check(helper, !PullServer.mayPull(player, spilled), "a friend's own things stay");
		check(helper, PullServer.mayPull(friend, spilled), "but come back to them");

		// knocked out of a living villager's hand; and a dead one's leavings
		final LivingEntity villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(1, 1, 5));
		final ItemEntity knocked = villager.spawnAtLocation(helper.getLevel(), new ItemStack(Items.IRON_SWORD));
		knocked.setNoPickUpDelay();
		check(helper, !PullServer.mayPull(player, knocked), "a living villager's sword stays");
		final LivingEntity sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new BlockPos(1, 1, 1));
		final ItemEntity wool = sheep.spawnAtLocation(helper.getLevel(), new ItemStack(Items.MUTTON));
		wool.setNoPickUpDelay();
		check(helper, PullServer.mayPull(player, wool), "what a sheep leaves comes");

		final ItemEntity keepsake = lying(helper, Items.PAPER, 1, 2.5, 3.5);
		keepsake.setUnlimitedLifetime();
		check(helper, !PullServer.mayPull(player, keepsake), "something set down for good stays");
		final ItemEntity only = lying(helper, Items.BOOK, 1, 2.5, 4.5);
		only.setTarget(friend.getUUID());
		check(helper, !PullServer.mayPull(player, only) && PullServer.mayPull(friend, only), "what only a friend may pick up is theirs");

		// a friend's pile and a loose one of the same kind become one: a friend's
		final ItemEntity pile = lying(helper, Items.IRON_INGOT, 1, 4.5, 4.5);
		Belongings.merged(pile, spilled);
		check(helper, !PullServer.mayPull(player, pile), "and a pile it went into is theirs too");

		player.setAttached(NanoAttachments.PICKUP, PickupFilter.DEFAULT.with(Items.IRON_INGOT, PickupFilter.LEAVE));
		check(helper, !PullServer.mayPull(player, loose), "told to leave iron: it's left");
		for (net.minecraft.world.entity.Entity gone : List.of(player, friend, villager, sheep, loose, spilled, knocked, wool, keepsake, only, pile)) {
			gone.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void theyEatOnlyJunkPastAStack(final GameTestHelper helper) {
		final ServerPlayer player = fake(helper, NanoFeatures.ALL);
		check(helper, NanoOpening.open(player, NanoFeatures.JUNK) && !NanoAttachments.get(player).switchedOn(NanoFeatures.JUNK), "open to all, but off at first");
		player.getInventory().add(new ItemStack(Items.COBBLESTONE, 60));
		final ItemEntity off = lying(helper, Items.COBBLESTONE, 10, 3.5, 3.5);
		check(helper, !JunkServer.eat(off, player), "off: nothing's eaten");
		NanoAttachments.set(player, NanoAttachments.get(player).withFeatures(NanoFeatures.ALL | NanoFeatures.JUNK));
		off.playerTouch(player);
		check(helper, player.getInventory().countItem(Items.COBBLESTONE) == 64, "you keep a stack: %s", player.getInventory().countItem(Items.COBBLESTONE));
		check(helper, JunkServer.eatenToday(player, Items.COBBLESTONE) == 6, "and six are eaten: %s", JunkServer.eatenToday(player, Items.COBBLESTONE));
		final ItemEntity more = lying(helper, Items.COBBLESTONE, 5, 3.5, 3.5);
		more.playerTouch(player);
		check(helper, !more.isAlive() && player.getInventory().countItem(Items.COBBLESTONE) == 64, "past that all of it goes");
		final ItemEntity thrown = lying(helper, Items.COBBLESTONE, 5, 3.5, 3.5);
		thrown.setThrower(player);
		check(helper, !JunkServer.eat(thrown, player), "never what a person dropped");
		final ItemEntity iron = lying(helper, Items.IRON_INGOT, 64, 3.5, 3.5);
		player.getInventory().add(new ItemStack(Items.IRON_INGOT, 64));
		check(helper, !JunkServer.eat(iron, player), "never what isn't junk");

		// told to leave it even underfoot
		player.setAttached(NanoAttachments.PICKUP, PickupFilter.DEFAULT.with(Items.IRON_INGOT, PickupFilter.LEAVE).withWalkLeaves(true));
		iron.playerTouch(player);
		check(helper, iron.isAlive() && iron.getItem().getCount() == 64, "and what's to be left stays underfoot");
		for (net.minecraft.world.entity.Entity gone : List.of(player, off, more, thrown, iron)) {
			gone.discard();
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void theLongReachIsForBlocksOnly(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, helper.makeMockServerPlayerInLevel(), NanoFeatures.ALL & ~NanoFeatures.REACH);
		player.setGameMode(GameType.SURVIVAL);
		final double[] usual = new double[2];
		helper.runAfterDelay(10, () -> {
			usual[0] = player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
			usual[1] = player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
			NanoAttachments.set(player, NanoAttachments.get(player).withFeatures(NanoFeatures.ALL));
		});
		helper.runAfterDelay(20, () -> {
			check(helper, Math.abs(player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) - usual[0] - 2.0) < 1.0E-6, "blocks two farther: %s from %s",
				player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE), usual[0]);
			check(helper, player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) == usual[1], "hitting as before");
			NanoAttachments.set(player, NanoAttachments.get(player).withFeatures(NanoFeatures.ALL & ~NanoFeatures.REACH));
		});
		helper.runAfterDelay(30, () -> {
			check(helper, player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) == usual[0], "and back once it's off");
			player.discard();
			helper.succeed();
		});
	}
}
