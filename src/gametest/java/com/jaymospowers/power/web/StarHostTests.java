package com.jaymospowers.power.web;

import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Powers;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import com.jaymospowers.mortal.gravitas.GravitasMove;
import com.jaymospowers.mortal.gravitas.WholeGold;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Reef's star in somebody ({@link StarHost}): what it lends them, what goes when it goes, and what their blows do. */
public final class StarHostTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer player(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "star" + id.toString().substring(0, 8)));
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		return player;
	}

	@GameTest
	public void itLendsTheGoldAndTakesItBack(final GameTestHelper helper) {
		final ServerPlayer player = player(helper);
		check(helper, !HeavyBlood.is(player) && !GravitasKit.has(player) && !StarHost.is(player), "somebody plain has none of it to begin with");
		StarHost.settles(player);
		check(helper, StarHost.is(player) && StarHost.lent(player) && StarHost.keys(player) && !StarHost.sun(player), "the star should be in them, and only lend");
		check(helper, GravitasKit.has(player) && GravitasKit.nextAny(player) == null, "every move should be theirs");
		check(helper, GravitasKit.of(player).strength(GravitasMove.SONIC_PUNCH) > 0.99F, "at its full strength");
		check(helper, GravitasKit.of(player).slots().stream().noneMatch(String::isEmpty), "and on a key (%s)", GravitasKit.of(player).slots());
		check(helper, WholeGold.has(player) && !WholeGold.waking(player), "All of It with them");
		check(helper, Powers.keyed(player) == null, "and their keys work the star's");
		check(helper, ReefKing.starred(player), "his plate should crack for them");
		StarHost.leaves(player);
		check(helper, !StarHost.is(player) && !GravitasKit.has(player) && !WholeGold.has(player), "it should all go with the star");
		check(helper, GravitasKit.of(player).learned() == 0, "and they know no more of it than they did");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void oneBlowBurnsTheBlackOutOfTheTaken(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		final ServerPlayer player = player(helper);
		final Mob one = helper.spawn(EntityTypes.VILLAGER, new BlockPos(3, 2, 3));
		Taken.take(level, one, Taken.HOME);
		check(helper, Taken.is(one), "he should have them to begin with");
		StarHost.settles(player);
		one.damageCooldownTime = 0;
		one.hurtServer(level, level.damageSources().playerAttack(player), 1.0F);
		check(helper, one.isAlive() && !Taken.is(one), "one blow should have them free, and alive");
		check(helper, one.getRemainingFireTicks() <= 0, "and not burning");
		StarHost.leaves(player);
		one.discard();
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theSunsWeightFallsOffWithDistance(final GameTestHelper helper) {
		check(helper, StarWeight.damage(0.0) > 120.0F && StarWeight.damage(100.0) == 0.0F, "the most at the middle and nothing far off");
		check(helper, StarWeight.damage(5.0) > StarWeight.damage(15.0) && StarWeight.damage(15.0) > StarWeight.damage(30.0), "less the farther out");
		helper.succeed();
	}
}
