package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.stealth.SoundRay;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.lang.reflect.Method;

import com.jaymoskingdoms.Hails.Act;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

import static com.jaymoskingdoms.SnowPlayTests.check;
import static com.jaymoskingdoms.SnowPlayTests.floor;

/**
 * Andy (2026-12-31): "Too often will i try to interact and it gets stuck or there arent applicable selections on the list":
 * a hail's choices are ones that come to something with whoever is held, and what's picked is always said. Whoever is hailed
 * stops and faces you, and right click gets their attention ({@link HailAttention}).
 */
public final class HailTests {
	private static Villager person(final GameTestHelper helper, final double x, final double z) {
		final Villager v = (Villager) helper.spawn(EntitiesMCA.MALE_VILLAGER, BlockPos.containing(x, 1.0, z));
		v.setAttached(Temperaments.TEMPERAMENT, Temperaments.Temperament.BRAVE.key());
		final Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		v.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		StreetFolk.hold(v, 2000);
		return v;
	}

	private static boolean offered(final ServerPlayer player, final LivingEntity who, final Act act) {
		final long[] can = Hails.fitting(player, who, Hails.sayable(player, who));
		return act.in(can[0], can[1], Hails.last(can));
	}

	@GameTest(maxTicks = 40)
	public void someoneBusyIsOnlyGreeted(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager v = person(helper, 4.5, 4.5);
		check(helper, Hails.sayable(player, v) != null, "they hear you");
		check(helper, offered(player, v, Act.GREET) && offered(player, v, Act.COMPLIMENT) && offered(player, v, Act.WAVE), "there's plenty to say to them");
		final Mob foe = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		v.setTarget(foe);
		check(helper, TalkBusy.turnsAway(v, player), "with a husk to fight they've no time");
		check(helper, offered(player, v, Act.GREET), "a greeting is left, to be told so");
		check(helper, !offered(player, v, Act.COMPLIMENT) && !offered(player, v, Act.JOKE) && !offered(player, v, Act.MOCK), "and nothing they won't hear");
		v.setTarget(null);
		check(helper, offered(player, v, Act.COMPLIMENT), "the fight over, it's as it was");
		foe.discard();
		v.discard();
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void whatNeedsATongueIsntOfferedWithoutOne(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Mob raider = helper.spawn(EntityTypes.PILLAGER, new BlockPos(5, 1, 5));
		check(helper, !Languages.sharesTongue(player, raider), "a newcomer doesn't have the illager tongue");
		check(helper, Hails.sayable(player, raider) != null, "they hear you all the same");
		check(helper, offered(player, raider, Act.GREET) && offered(player, raider, Act.RUDE_GESTURE), "a greeting and a gesture need no words");
		check(helper, !offered(player, raider, Act.COMPLIMENT) && !offered(player, raider, Act.DEFUSE), "words lost on them aren't offered");
		raider.discard();
		player.discard();
		helper.succeed();
	}

	/** Picked while your last words still hang, the next thing is said a moment later, not lost. */
	@GameTest(maxTicks = 120)
	public void whatsPickedTooSoonIsStillSaid(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager v = person(helper, 4.5, 4.5);
		lock(player, v.getId());
		check(helper, PowersCompat.lockFocus(player) == v, "they're hailed");
		Hails.hail(player, v.getId(), Act.WAVE.ordinal(), null);
		check(helper, Hails.hailed(v, player), "the wave is seen");
		Hails.hail(player, v.getId(), Act.MOCK.ordinal(), null);
		check(helper, Hails.tension(v, player) < 1.0F, "the mock waits its turn");
		helper.succeedWhen(() -> {
			check(helper, Hails.tension(v, player) >= 1.0F, "the mock lands: tension %s", Hails.tension(v, player));
			v.discard();
			player.discard();
		});
	}

	/** {@code player}'s social lock on entity {@code id} (-1: let go), as their client asks for it. */
	private static void lock(final ServerPlayer player, final int id) throws ReflectiveOperationException {
		final Method lock = Class.forName("com.jaymospowers.core.LockOn").getDeclaredMethod("set", ServerPlayer.class, int.class, int.class);
		lock.setAccessible(true);
		lock.invoke(null, player, id, 0);
	}

	/** Andy (2026-12-31): "They stop and face you". With their back to you they turn round and stand there; let go, they're free again. */
	@GameTest(maxTicks = 200)
	public void theyStopAndFaceYou(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager v = person(helper, 4.5, 4.5);
		// (one following you stops for you with trouble about too: the next test's monsters)
		McaCompat.follow(v, player);
		check(helper, !HailAttention.sees(v, player), "their back is to you");
		lock(player, v.getId());
		final boolean[] stood = {false};
		helper.succeedWhen(() -> {
			if (!stood[0]) {
				// (called to as well: whatever else had them a moment, they stop for it)
				HailAttention.call(player, v.getId());
				check(helper, HailAttention.waiting(v, player), "they stop for you");
				check(helper, v.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0, "and stay where they are");
				check(helper, Senses.inCone(v, player), "turned to you");
				stood[0] = true;
				try {
					lock(player, -1);
				} catch (final ReflectiveOperationException e) {
					throw new IllegalStateException(e);
				}
			}
			check(helper, !HailAttention.waiting(v, player) && v.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.0, "let go of, they go on with their day");
			v.discard();
			player.discard();
		});
	}

	/** What a call from {@code player} has to cross to {@code mob}, for a failure's message. */
	private static String between(final GameTestHelper helper, final ServerPlayer player, final Mob mob) {
		final Vec3 origin = helper.absoluteVec(Vec3.ZERO);
		final Vec3 from = player.getEyePosition(), to = mob.getEyePosition();
		return String.format(java.util.Locale.ROOT, "you at %s, it at %s, %.1f blocks, %.2f of a sound through, weather %.2f, heard %s, a foe %s, fighting lock %s, truce %s, after %s, heeding %s",
			player.position().subtract(origin), mob.position().subtract(origin), from.distanceTo(to), SoundRay.through(helper.getLevel(), from, to),
			Hearing.weather(helper.getLevel(), from), Sightlines.hears(helper.getLevel(), mob, from, HailAttention.HEY), Hails.foe(mob, player),
			PowersCompat.lockTarget(player) != null, Hails.truce(mob, player), Comrades.target(mob), Senses.heeding(mob, player));
	}

	/** Someone with a fight on their hands doesn't stop, called to or not. */
	@GameTest(maxTicks = 40)
	public void someoneFightingDoesntStop(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager v = person(helper, 4.5, 4.5);
		final Mob foe = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		v.setTarget(foe);
		lock(player, v.getId());
		HailAttention.call(player, v.getId());
		check(helper, !HailAttention.waiting(v, player), "they've a husk to see to");
		foe.discard();
		v.discard();
		player.discard();
		helper.succeed();
	}

	/** Andy (2026-12-31): "saying hey to attract a guard or enemy": one with its back to you comes to look. */
	// (a time of its own, so run apart: beside the others it was carried off 25 blocks by something of another test's before it called)
	@GameTest(maxTicks = 40, environment = "jaymoskingdoms-test:hail_foe")
	public void aHeyBringsAFoeToLook(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Mob raider = helper.spawn(EntityTypes.PILLAGER, new BlockPos(4, 1, 4));
		// (put where it's meant to be: a fresh one is set down some blocks up and off, behind a wall)
		final Vec3 spot = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
		raider.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		final String fresh = between(helper, player, raider);
		// (a moment in the world first, as anyone you'd come across has had)
		helper.runAfterDelay(2, () -> {
			raider.setTarget(null);
			raider.getNavigation().stop();
			raider.setYRot(0.0F);
			raider.setYHeadRot(0.0F);
			raider.setYBodyRot(0.0F);
			check(helper, !HailAttention.sees(raider, player), "it hasn't seen you");
			check(helper, Senses.track(raider) != null, "it has its wits about it");
			try {
				lock(player, raider.getId());
			} catch (final ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			check(helper, PowersCompat.lockFocus(player) == raider, "it's hailed");
			check(helper, !HailAttention.waiting(raider, player) && !Senses.searchingFor(raider, player), "the dot alone gives nothing away");
			HailAttention.call(player, raider.getId());
			check(helper, Senses.searchingFor(raider, player), "a Hey! brings it to look; at first %s; now %s", fresh, between(helper, player, raider));
			check(helper, !HailAttention.waiting(raider, player), "a foe doesn't stand waiting on you");
			raider.discard();
			player.discard();
			helper.succeed();
		});
	}
}
