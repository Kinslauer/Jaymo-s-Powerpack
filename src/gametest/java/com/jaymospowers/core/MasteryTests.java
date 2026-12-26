package com.jaymospowers.core;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.power.cryo.CryoPower;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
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
}
