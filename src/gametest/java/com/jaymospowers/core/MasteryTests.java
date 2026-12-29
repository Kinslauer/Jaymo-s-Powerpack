package com.jaymospowers.core;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.power.cryo.CryoPower;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.xenoform.XenoBandItem;
import com.jaymospowers.power.xenoform.XenoBands;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Choosing which ability opens next: what opens by itself, what waits for the pick, and that nothing earned is lost. */
public final class MasteryTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Someone freshly awakened to Cryokinesis, with the starter alone. */
	private static ServerPlayer fresh(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "learn" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		OneHolder.bypassed(() -> HeavyBlood.bypassed(() -> Powers.set(player, CryoPower.INSTANCE)));
		check(helper, Powers.of(player) == CryoPower.INSTANCE, "it should have the power");
		Mastery.setLevel(player, 0);
		return player;
	}

	@GameTest
	public void theNextOneIsChosen(final GameTestHelper helper) {
		final ServerPlayer player = fresh(helper);
		final PowerKey[] usual = CryoPower.INSTANCE.unlockOrder();
		Mastery.ready(player);
		check(helper, Mastery.unlocked(player) == 1 && Mastery.isUnlocked(player, usual[0]), "the first should come by itself");
		check(helper, !Mastery.choose(player, usual[3].id()), "there should be nothing to choose before the mastery is there");
		Mastery.ready(player);
		check(helper, Mastery.unlocked(player) == 1 && Mastery.choosing(player), "the second should wait to be chosen");
		check(helper, !Mastery.choose(player, usual[0].id()) && !Mastery.choose(player, "nothing"), "only one not known yet can be chosen");
		check(helper, Mastery.choose(player, usual[3].id()), "the last one should be there to choose");
		check(helper, Mastery.isUnlocked(player, usual[3]) && !Mastery.isUnlocked(player, usual[1]) && !Mastery.isUnlocked(player, usual[2]), "only the chosen one should open");
		check(helper, Mastery.unlocked(player) == 2 && !Mastery.choosing(player), "and the next should need its own mastery");
		Mastery.ready(player);
		check(helper, Mastery.choose(player, usual[2].id()) && Mastery.unlocked(player) == 3, "the third should be chosen too");
		Mastery.ready(player);
		check(helper, Mastery.unlocked(player) == Mastery.ALL && Mastery.isUnlocked(player, usual[1]), "the one left should come by itself");
		helper.succeed();
	}

	@GameTest
	public void nothingIsLostWaiting(final GameTestHelper helper) {
		final ServerPlayer player = fresh(helper);
		final PowerKey[] usual = CryoPower.INSTANCE.unlockOrder();
		Mastery.ready(player);
		Mastery.grant(player, Mastery.UNLOCK_AT[Mastery.ALL] - Mastery.UNLOCK_AT[1] + 25);
		check(helper, Mastery.unlocked(player) == 1, "however much there is, it should wait for the choice");
		check(helper, Mastery.choose(player, usual[2].id()) && Mastery.choosing(player), "the second choice should be there at once");
		check(helper, Mastery.choose(player, usual[1].id()) && Mastery.unlocked(player) == Mastery.ALL, "the last should follow by itself");
		check(helper, Mastery.rankPoints(player) == 25, "the rest should go to the ranks, not %s", Mastery.rankPoints(player));
		Mastery.setLevel(player, 2);
		check(helper, Mastery.isUnlocked(player, usual[0]) && Mastery.isUnlocked(player, usual[1]) && !Mastery.isUnlocked(player, usual[2]),
			"a set level should be the power's own order again");
		helper.succeed();
	}

	/** Bonding Earrings trade the powers two people have of their own: a Xeno-Band one of them wears stays on and learns nothing by it. */
	@GameTest
	public void aTradeLeavesAWornBandOn(final GameTestHelper helper) {
		final var world = helper.getLevel().getServer().overworld();
		final XenoBands.Count was = world.getAttached(XenoBands.COUNT);
		final ServerPlayer one = fresh(helper), two = fresh(helper);
		try {
			OneHolder.bypassed(() -> Powers.set(two, WindPower.INSTANCE));
			final List<ItemStack> worn = Baubles.worn(one);
			worn.set(Baubles.WRIST_SLOT, new ItemStack(XenoBandItem.BAND));
			Baubles.setWorn(one, worn);
			one.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			two.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			PowerTrade.trade(one, two, Items.STICK);
			check(helper, Powers.own(one) == WindPower.INSTANCE && Powers.own(two) == CryoPower.INSTANCE, "the powers should have changed hands");
			check(helper, Mastery.unlocked(one) == 0 && Mastery.unlocked(two) == 0, "each starts again from the first ability");
			check(helper, XenoBands.wearing(one) && XenoBands.stuck(one) && Baubles.at(one, Baubles.WRIST_SLOT).is(XenoBandItem.BAND), "the band should still be on, and stuck");
			check(helper, one.getMainHandItem().isEmpty() && two.getMainHandItem().isEmpty(), "both earrings crack");
		} finally {
			Powers.set(one, null);
			Powers.set(two, null);
			if (was == null) {
				world.removeAttached(XenoBands.COUNT);
			} else {
				world.setAttached(XenoBands.COUNT, was);
			}
		}
		helper.succeed();
	}
}
