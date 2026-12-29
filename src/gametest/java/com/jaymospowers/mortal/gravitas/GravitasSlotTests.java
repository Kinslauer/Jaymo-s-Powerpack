package com.jaymospowers.mortal.gravitas;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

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

		check(helper, unlocked.getAttachedOrElse(WholeGold.WOKE, false), "/unlockall leaves the ultimate asleep");

		final ServerPlayer newborn = someone(helper);
		final GravitasKit.Kit born = GravitasKit.start(newborn);
		check(helper, born.slots().equals(List.of(PUNCH, GRAB, "", "", "", "", "", "")) && born.learned() == 2, "a Solmeri starts with %s", born.slots());
		// (one from before Grab and Carry was theirs from the start keeps what they had, where they had it)
		final ServerPlayer older = someone(helper);
		older.setAttached(GravitasKit.KIT, new GravitasKit.Kit(100, Map.of(PUNCH, 12, DASH, 3), List.of(DASH, PUNCH, "", "", "", "", "", ""), false));
		final GravitasKit.Kit kept = GravitasKit.start(older);
		check(helper, kept.slots().equals(List.of(DASH, PUNCH, GRAB, "", "", "", "", "")) && kept.skill().get(PUNCH) == 12, "an older kit became %s", kept);
		check(helper, GravitasKit.waking(older) == null, "and shouldn't have earned another move by it");

		final ServerPlayer learner = someone(helper);
		learner.setAttached(GravitasKit.KIT, new GravitasKit.Kit(GravitasKit.LEARN_AT[2], Map.of(), List.of(), false));
		GravitasKit.start(learner);
		for (GravitasMove next = GravitasKit.waking(learner); next != null; next = GravitasKit.waking(learner)) {
			GravitasKit.learn(learner, next);
		}
		final GravitasKit.Kit some = GravitasKit.of(learner);
		check(helper, some.learned() == 3, "%s moves learned, not 3", some.learned());
		check(helper, some.slots().equals(GravitasKit.defaults(some, false)), "learning fills %s, the defaults are %s", some.slots(), GravitasKit.defaults(some, false));
		check(helper, some.slots().equals(List.of(PUNCH, GRAB, DASH, "", "", "", "", "")), "three moves sit at %s", some.slots());

		final List<String> lode = GravitasKit.defaults(all, true);
		check(helper, lode.equals(List.of(PUNCH, GRAB, DASH, BARRAGE, LodeMove.PULL.id(), LodeMove.REPEL.id(), LodeMove.LIFT.id(), LodeMove.FIELD.id())),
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

	private static Mob husk(final GameTestHelper helper, final double x, final double z) {
		final Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(x, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		husk.setBaby(false);
		husk.removeFreeWill();
		return husk;
	}

	@GameTest
	public void aMoveWaitsForItsMoment(final GameTestHelper helper) {
		final ServerPlayer learner = someone(helper);
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
		learner.setPos(at.x, at.y, at.z);
		learner.setYRot(0.0F);
		final List<LivingEntity> foes = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			final Mob foe = husk(helper, 3.5 + i, 6.5);
			foes.add(foe);
		}
		check(helper, Waking.asks(learner, GravitasMove.THUNDERCLAP, foes), "three round you should ask for a Thunderclap");
		check(helper, !Waking.asks(learner, GravitasMove.THUNDERCLAP, foes.subList(0, 1)), "and one shouldn't");
		check(helper, Waking.asks(learner, GravitasMove.LETHAL_CHOP, foes) && !Waking.asks(learner, GravitasMove.BARRAGE, foes), "it takes two for the chop, and one for the barrage");
		check(helper, !Waking.asks(learner, GravitasMove.DASH, foes), "nobody has got away yet");
		foes.get(0).setPos(at.x, at.y, at.z + 9.0);
		check(helper, Waking.asks(learner, GravitasMove.DASH, foes.subList(0, 1)), "one out of reach should ask for a Dash");
		foes.forEach(LivingEntity::discard);
		helper.succeed();
	}

	@GameTest
	public void fullPracticeCutsAllRound(final GameTestHelper helper) {
		final ServerPlayer user = someone(helper);
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
		user.setPos(at.x, at.y, at.z);
		user.setYRot(0.0F);
		final Mob behind = husk(helper, 4.5, 2.5);
		GravitasActs.use(helper.getLevel(), user, GravitasMove.LETHAL_CHOP, 0.2F);
		check(helper, behind.getHealth() == behind.getMaxHealth(), "a new chop shouldn't reach behind");
		GravitasActs.stop(user);
		GravitasKit.unlockAll(user);
		GravitasActs.use(helper.getLevel(), user, GravitasMove.LETHAL_CHOP, 0.2F);
		check(helper, behind.getHealth() < behind.getMaxHealth(), "a fully practised one should");
		GravitasActs.stop(user);
		behind.discard();
		helper.succeed();
	}
}
