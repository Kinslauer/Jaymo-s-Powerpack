package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;

/** What those you had down and let live do about it, by who they are ({@link SparedMemory}). */
public final class SparedMemoryTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Villager person(final GameTestHelper helper, final Temperament t) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		v.setNoAi(true);
		v.setAttached(Temperaments.TEMPERAMENT, t.key());
		return v;
	}

	@GameTest
	public void mostKeepThePeaceTillYouStrikeThem(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel(), other = helper.makeMockServerPlayerInLevel();
		final Villager v = person(helper, Temperament.CHEERFUL);
		check(helper, !SparedMemory.spares(v, player), "a stranger owes them nothing");
		SparedMemory.spared(player, v);
		check(helper, SparedMemory.spares(v, player), "let live, they won't start on whoever spared them");
		check(helper, !v.canAttack(player), "and the game's own fights hear of it");
		check(helper, !SparedMemory.spares(v, other), "which is nothing to anyone else");
		v.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0F);
		check(helper, !SparedMemory.spares(v, player), "struck again, that's over");
		leave(helper, v, player, other);
	}

	@GameTest(maxTicks = 100)
	public void theHotheadedTakeItAsAnInsult(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager hot = person(helper, Temperament.HOTHEADED), spiteful = person(helper, Temperament.SPITEFUL);
		for (final Villager v : new Villager[] {hot, spiteful}) {
			SparedMemory.spared(player, v);
			check(helper, !SparedMemory.spares(v, player), "no peace from the %s", Temperaments.of(v));
		}
		helper.runAfterDelay(50, () -> {
			for (final Villager v : new Villager[] {hot, spiteful}) {
				final PeopleLedger.Tie t = PeopleLedger.tie(v, player);
				check(helper, !v.hasAttached(SparedMemory.ASLEEP), "they've come round");
				check(helper, t != null && t.grudge() > 0, "the %s hold it against them", Temperaments.of(v));
			}
			spiteful.discard();
			leave(helper, hot, player);
		});
	}

	@GameTest
	public void everyTemperamentHasItsOwnWords(final GameTestHelper helper) {
		final Villager v = person(helper, Temperament.CHEERFUL);
		final Component name = Component.literal("Someone");
		for (final Temperament t : Temperament.values()) {
			v.setAttached(Temperaments.TEMPERAMENT, t.key());
			final Component said = SparedMemory.talk(v, name);
			check(helper, said != null && !said.getString().isBlank(), "the %s have something to say of it", t);
		}
		leave(helper, v);
	}

	/** One of the realms' guns goes off from the floor: the glint, then the ball ({@link DownedGuns}). Apart: people in other tests would hear it. */
	@GameTest(environment = "jaymoskingdoms-test:apart", maxTicks = 100)
	public void aDownedGunnerStillFires(final GameTestHelper helper) {
		final Villager v = person(helper, Temperament.CHEERFUL);
		v.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, EarlyGuns.Rung.ARQUEBUS.stack());
		final Villager foe = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 7));
		foe.setNoAi(true);
		check(helper, DownedGuns.holds(v), "an arquebus is a gun");
		check(helper, DownedGuns.fire(helper.getLevel(), v, foe) == 0, "it glints first");
		helper.runAfterDelay(MobCombat.GUN_WINDUP + 2, () -> {
			final int left = MobAmmo.left(v, MobAmmo.Kind.SHOT);
			final int wait = DownedGuns.fire(helper.getLevel(), v, foe);
			check(helper, wait > 0, "then fires, and has to load again: %s", wait);
			check(helper, MobAmmo.left(v, MobAmmo.Kind.SHOT) == left - 1, "a ball the fewer");
			foe.discard();
			leave(helper, v);
		});
	}

	private static void leave(final GameTestHelper helper, final Villager v, final ServerPlayer... players) {
		v.discard();
		for (final ServerPlayer player : players) {
			helper.getLevel().getServer().getPlayerList().remove(player);
		}
		helper.succeed();
	}
}
