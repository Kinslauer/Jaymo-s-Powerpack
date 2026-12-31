package com.jaymoskingdoms;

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
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

import static com.jaymoskingdoms.SnowPlayTests.check;
import static com.jaymoskingdoms.SnowPlayTests.floor;

/**
 * Andy (2026-12-31): "Too often will i try to interact and it gets stuck or there arent applicable selections on the list":
 * a hail's choices are ones that come to something with whoever is held, and what's picked is always said.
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
		final Method lock = Class.forName("com.jaymospowers.core.LockOn").getDeclaredMethod("set", ServerPlayer.class, int.class, int.class);
		lock.setAccessible(true);
		lock.invoke(null, player, v.getId(), 0);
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
}
