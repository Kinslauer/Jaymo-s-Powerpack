package com.jaymospowers.core;

import com.jaymospowers.power.cryo.CryoPower;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Training pays off in your sleep ({@link Rested}): nothing till then, a day's worth at the most, half on the floor. */
public final class RestedTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer player(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "rest" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	@GameTest
	public void trainingWaitsForTheNight(final GameTestHelper helper) {
		final float[] got = new float[2];
		Rested.kind("test_whole", 10.0F, true, (player, due) -> got[0] += due.getKey().equals("this") ? due.getValue() : 0.0F);
		Rested.kind("test_part", 4.0F, false, (player, due) -> got[1] += due.getValue());
		final ServerPlayer player = player(helper);
		for (int i = 0; i < 15; i++) {
			Rested.bank(player, "test_whole/this", 1.0F);
		}
		Rested.bank(player, "test_part", 1.5F);
		Rested.bank(player, "test_unknown", 5.0F);
		check(helper, got[0] == 0.0F && got[1] == 0.0F, "nothing should come awake");
		check(helper, Rested.waiting(player, "test_whole/this") == 10.0F, "a day's worth should wait, not %s", Rested.waiting(player, "test_whole/this"));
		Rested.slept(player, 0.0F);
		check(helper, got[0] == 0.0F && Rested.waiting(player, "test_part") == 1.5F, "a night that rests nobody should bring nothing and lose nothing");
		Rested.slept(player, 0.5F);
		check(helper, got[0] == 5.0F && Rested.waiting(player, "test_whole/this") == 5.0F, "half a night brings half and keeps the rest: %s, %s", got[0], Rested.waiting(player, "test_whole/this"));
		Rested.slept(player, 1.0F);
		check(helper, got[0] == 10.0F && Math.abs(got[1] - 1.5F) < 1.0E-3F && !player.hasAttached(Rested.WAITING), "a night in bed brings it all: %s, %s", got[0], got[1]);
		Rested.slept(player, 1.0F);
		check(helper, got[0] == 10.0F, "and only once");
		helper.succeed();
	}

	@GameTest
	public void aPowersPracticeComesWithSleep(final GameTestHelper helper) {
		final ServerPlayer player = player(helper);
		OneHolder.bypassed(() -> HeavyBlood.bypassed(() -> Powers.set(player, CryoPower.INSTANCE)));
		Mastery.setLevel(player, 0);
		for (int i = 0; i < 5; i++) {
			Mastery.spotAllowance(player);
		}
		Mastery.practice(player, 3);
		check(helper, Mastery.points(player) == 0, "practice shouldn't count yet: %s", Mastery.points(player));
		Rested.slept(player, 1.0F);
		check(helper, Mastery.points(player) == 3, "slept on, it should: %s", Mastery.points(player));
		helper.succeed();
	}
}
