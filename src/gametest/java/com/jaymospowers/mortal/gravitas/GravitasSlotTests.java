package com.jaymospowers.mortal.gravitas;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Gravitas page's keys: a move picked for a key, a key emptied, and the Defaults button's layout, which has to be the one
 * learning and {@code /unlockall} fill in by themselves.
 */
public final class GravitasSlotTests {
	private static final String PUNCH = GravitasMove.SONIC_PUNCH.id(), DASH = GravitasMove.DASH.id(), GRAB = GravitasMove.GRAB.id(),
		BARRAGE = GravitasMove.BARRAGE.id();

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		return FakePlayer.get(helper.getLevel(), new GameProfile(id, "gold" + id.toString().substring(0, 8)));
	}

	@GameTest
	public void theDefaultsAreWhereMovesStart(final GameTestHelper helper) {
		final ServerPlayer unlocked = someone(helper);
		GravitasKit.unlockAll(unlocked);
		final GravitasKit.Kit all = GravitasKit.of(unlocked);
		check(helper, all.slots().equals(GravitasKit.defaults(all, false)), "/unlockall fills %s, the defaults are %s", all.slots(), GravitasKit.defaults(all, false));

		final ServerPlayer learner = someone(helper);
		learner.setAttached(GravitasKit.KIT, new GravitasKit.Kit(GravitasKit.LEARN_AT[2], Map.of(), List.of(), false));
		GravitasKit.start(learner);
		GravitasKit.learn(learner);
		final GravitasKit.Kit some = GravitasKit.of(learner);
		check(helper, some.learned() == 3, "%s moves learned, not 3", some.learned());
		check(helper, some.slots().equals(GravitasKit.defaults(some, false)), "learning fills %s, the defaults are %s", some.slots(), GravitasKit.defaults(some, false));
		check(helper, some.slots().equals(List.of(PUNCH, DASH, GRAB, "", "", "", "", "")), "three moves sit at %s", some.slots());

		final List<String> lode = GravitasKit.defaults(all, true);
		check(helper, lode.equals(List.of(PUNCH, DASH, GRAB, BARRAGE, LodeMove.PULL.id(), LodeMove.REPEL.id(), LodeMove.LIFT.id(), LodeMove.FIELD.id())),
			"a lodestone's defaults are %s", lode);
		helper.succeed();
	}

	@GameTest
	public void aKeyIsPickedAndEmptied(final GameTestHelper helper) {
		final List<String> before = List.of(PUNCH, DASH, "", "", "", "", "", "");
		check(helper, GravitasKit.placed(before, 0, DASH).equals(List.of(DASH, PUNCH, "", "", "", "", "", "")), "a move on another key should change places");
		check(helper, GravitasKit.placed(before, 4, DASH).equals(List.of(PUNCH, "", "", "", DASH, "", "", "")), "a move should leave its old key");
		check(helper, GravitasKit.placed(before, 2, GRAB).equals(List.of(PUNCH, DASH, GRAB, "", "", "", "", "")), "a move on no key should go on the one picked");
		check(helper, GravitasKit.placed(before, 1, DASH).equals(before), "the move already there should stay");
		check(helper, GravitasKit.placed(before, 0, "").equals(List.of("", DASH, "", "", "", "", "", "")), "an emptied key should be the only one touched");
		helper.succeed();
	}
}
