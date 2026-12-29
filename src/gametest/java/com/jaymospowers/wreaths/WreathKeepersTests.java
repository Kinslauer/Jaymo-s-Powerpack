package com.jaymospowers.wreaths;

import com.jaymospowers.power.zfighter.farwatch.Farwatch;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;

/**
 * Whose Verdant Resolve and Azure Hope are to begin with ({@link WreathKeepers}). Every test is over in the tick it begins and puts the world's
 * count back, as the other wreath tests share it.
 */
public final class WreathKeepersTests {
	private static final String DAY = "jaymospowers-test:wreath_calls";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Runs {@code test} in a world no wreath has been out in yet, and puts everything back. */
	private static void fresh(final GameTestHelper helper, final Runnable test) {
		final ServerLevel home = helper.getLevel().getServer().overworld();
		final Map<String, UUID> out = home.getAttached(SigilWreaths.OUT);
		final List<String> parted = home.getAttached(WreathKeepers.PARTED);
		home.removeAttached(SigilWreaths.OUT);
		home.removeAttached(WreathKeepers.PARTED);
		try {
			test.run();
		} finally {
			home.setAttached(SigilWreaths.OUT, out);
			home.setAttached(WreathKeepers.PARTED, parted);
			WreathKeepers.clear();
		}
		helper.succeed();
	}

	@GameTest(environment = DAY)
	public void theirsTillItsOutInTheWorld(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		fresh(helper, () -> {
			final List<SigilWreath> theirs = List.of(SigilWreath.RESOLVE, SigilWreath.HOPE, SigilWreath.WRATH, SigilWreath.DREAD, SigilWreath.AVARICE);
			for (final SigilWreath wreath : SigilWreath.values()) {
				check(helper, WreathKeepers.keeps(server, wreath) == theirs.contains(wreath), "%s: only the Farwatch's two and the villains' three are anybody's", wreath);
			}
			SigilWreaths.remember(server, SigilWreath.RESOLVE, UUID.randomUUID());
			check(helper, !WreathKeepers.keeps(server, SigilWreath.RESOLVE) && WreathKeepers.keeps(server, SigilWreath.HOPE), "somebody has Resolve, so Bryony hasn't");
			SigilWreaths.remember(server, SigilWreath.RESOLVE, null);
			check(helper, !WreathKeepers.keeps(server, SigilWreath.RESOLVE), "destroyed, it goes back to the stars and not to Bryony");
			// (a world where a player had it before the two of them came: the count knows it, and nothing says it has parted from anyone)
			server.overworld().setAttached(SigilWreaths.OUT, Map.of(SigilWreath.HOPE.id, UUID.randomUUID()));
			check(helper, !WreathKeepers.keeps(server, SigilWreath.HOPE), "a player's Hope isn't Cael's");
			SigilWreaths.remember(server, SigilWreath.HOPE, null);
			check(helper, !WreathKeepers.keeps(server, SigilWreath.HOPE), "nor once they've lost it");
		});
	}

	@GameTest(environment = DAY)
	public void theDeadLetGo(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		fresh(helper, () -> {
			try {
				Farwatch.died(server, Farwatch.Who.BRYONY);
				check(helper, !WreathKeepers.keeps(server, SigilWreath.RESOLVE), "Bryony is dead: Resolve is free");
				check(helper, SigilWreaths.available(server, SigilWreath.RESOLVE), "and may call somebody, or lie in a star");
				check(helper, WreathKeepers.keeps(server, SigilWreath.HOPE), "Cael still has his");
			} finally {
				server.overworld().removeAttached(Farwatch.ROLL);
			}
		});
	}

	@GameTest(environment = DAY)
	public void handedOn(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final PathfinderMob cael = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(2, 1, 2));
		final ServerPlayer player = WreathCallsTests.visitor(helper, new Vec3(4.0, 1.0, 4.0));
		fresh(helper, () -> {
			try {
				WreathKeepers.wear(cael, SigilWreath.HOPE);
				check(helper, cael.hasAttached(WreathKeepers.WEARS), "Cael should have it on");
				WreathKeepers.fights(cael);
				check(helper, WreathKeepers.hand(cael, player, SigilWreath.HOPE), "it should be handed on");
				check(helper, player.getMainHandItem().is(SigilWreaths.item(SigilWreath.HOPE)), "into the player's hand");
				check(helper, SigilWreaths.idOf(player.getMainHandItem()).equals(SigilWreaths.one(server, SigilWreath.HOPE)), "and it's the one, no copy");
				check(helper, !cael.hasAttached(WreathKeepers.WEARS) && !cael.getAttached(WreathSuit.STATE).on(), "Cael should have it off, and the suit going back");
				check(helper, WreathKeepers.hands(player, SigilWreath.RESOLVE) == WreathKeepers.Hands.FULL, "one who carries a wreath isn't handed another");
				check(helper, !WreathKeepers.hand(cael, player, SigilWreath.HOPE) && !WreathKeepers.hand(cael, player, SigilWreath.RESOLVE), "nor the same one twice");
			} finally {
				WreathCallsTests.leave(player);
			}
		});
	}

	@GameTest(environment = DAY)
	public void theyFightWithThem(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = WreathCallsTests.visitor(helper, new Vec3(4.0, 1.0, 4.0));
		final PathfinderMob bryony = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(2, 1, 2)), cael = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(2, 1, 4));
		final Zombie foe = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(5, 1, 2));
		fresh(helper, () -> {
			try {
				WreathKeepers.wear(bryony, SigilWreath.RESOLVE);
				WreathKeepers.wear(cael, SigilWreath.HOPE);
				player.setHealth(6.0F);
				WreathKeepers.beside(level, player, bryony, foe);
				check(helper, foe.getHealth() < foe.getMaxHealth(), "the ground should break up under the zombie");
				check(helper, player.getHealth() == 6.0F && cael.getHealth() == cael.getMaxHealth() && bryony.getHealth() == bryony.getMaxHealth(), "and hurt nobody else");
				final Zombie next = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(5, 1, 3));
				WreathKeepers.beside(level, player, bryony, next);
				check(helper, next.getHealth() == next.getMaxHealth(), "and not again at once");
				check(helper, bryony.getAttached(WreathSuit.STATE).on() && !cael.hasAttached(WreathSuit.STATE), "Bryony's suit should be coming, and not Cael's, who isn't fighting");
				WreathKeepers.beside(level, player, cael, null);
				check(helper, player.getHealth() == 6.0F + HopeWreath.MEND_HEAL, "Cael should mend the player, who has %s", player.getHealth());
				final int bare = bryony.getArmorValue();
				bryony.setAttached(WreathSuit.STATE, new WreathSuit.State(SigilWreath.RESOLVE.ordinal(), level.getGameTime() - WreathSuit.UP_TICKS, true));
				WreathSuit.follow(bryony);
				check(helper, bryony.getArmorValue() == bare + (int) WreathSuit.ARMOR, "the closed suit should protect them");
				WreathSuit.putAway(bryony);
				check(helper, bryony.getArmorValue() == bare, "and stop once it goes back");
			} finally {
				WreathCallsTests.leave(player);
			}
		});
	}
}
