package com.jaymospowers.core.finisher;

import static com.jaymospowers.core.finisher.FinisherStand.body;
import static com.jaymospowers.core.finisher.FinisherStand.check;
import static com.jaymospowers.core.finisher.FinisherStand.floor;
import static com.jaymospowers.core.finisher.FinisherStand.leave;
import static com.jaymospowers.core.finisher.FinisherStand.player;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.power.web.WebMuzzle;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;

/** What a web slinger does to what isn't a person: fliers yanked down, wolves ridden and muzzled, the big ones climbed. */
public final class WildFinishersTests {
	private static void press(GameTestHelper helper, ServerPlayer player, Mob body, Kind kind, boolean kill) {
		check(helper, kill ? Finishers.lethalTakedown(player, body) : Finishers.outColdTakedown(player, body), "the click is offered on %s", body);
		WebFinishersTests.press(player, body, kill);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == kind, "%s, not %s", kind, Finishers.of(player));
	}

	@GameTest
	public void everySceneKeepsItsMovesTime(GameTestHelper helper) {
		int wild = 0, together = 0;
		for (Kind kind : Kind.values()) {
			if (!kind.wild() && !kind.together()) {
				continue;
			}
			wild += kind.wild() ? 1 : 0;
			together += kind.together() ? 1 : 0;
			Scene scene = Stage.scene(kind);
			check(helper, scene != null && scene.length == kind.length && scene.kill == kind.kill(), "%s and its scene are the same length and land together", kind);
			float[] end = scene.me.sample(scene.length, new float[Scene.CHANNELS]);
			check(helper, Math.abs(end[Scene.UP]) < 0.2F && Math.abs(end[Scene.FLIP] % 360.0F) < 1.0F, "%s ends with you on your feet", kind);
			check(helper, kind.together() == (scene.mate.size() > 0), "%s has somebody with you, or nobody", kind);
		}
		check(helper, wild == 6 && together == 12, "six and twelve, not %s and %s", wild, together);
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void yankedOutOfTheAir(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 1.5, true);
		Mob bat = body(helper, EntityTypes.BAT, 3.5, 4.5, 6.0);
		press(helper, player, bat, Kind.F_YANK, true);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !bat.isAlive(), "dead on the ground and it's over");
			check(helper, bat.getY() - player.getY() < 0.8, "on the ground: %s", bat.getY() - player.getY());
			leave(helper, player, bat);
		});
	}

	@GameTest
	public void aHealthyPhantomIsntThereForTheTaking(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 1.5, true), plain = player(helper, 5.5, 1.5, false);
		Mob phantom = body(helper, EntityTypes.PHANTOM, 3.5, 4.5, 6.0);
		check(helper, Wilds.plan(player, phantom, false) == null, "not at its full health");
		phantom.setHealth(phantom.getMaxHealth() * 0.4F);
		check(helper, Wilds.plan(player, phantom, false) != null && Wilds.plan(player, phantom, false).kind() == Kind.F_YANK, "but once it's hurt");
		check(helper, Wilds.plan(plain, phantom, false) == null, "and only by somebody with the lines for it");
		phantom.setHealth(phantom.getMaxHealth());
		for (int i = 0; i < HitStreak.READY; i++) {
			HitStreak.add(player);
		}
		press(helper, player, phantom, Kind.F_YANK, true);
		check(helper, HitStreak.count(player) < HitStreak.READY, "or for the streak, and it's spent");
		leave(helper, player, plain, phantom);
		helper.succeed();
	}

	@GameTest(maxTicks = 160)
	public void riddenDownAndMuzzled(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 1.5, true);
		Mob wolf = body(helper, EntityTypes.WOLF, 3.5, 1.0, 3.2);
		wolf.setTarget(player);
		wolf.setHealth(wolf.getMaxHealth() * 0.4F);
		press(helper, player, wolf, Kind.F_RIDE, false);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, wolf.isAlive() && Downed.passedOut(wolf) && WebMuzzle.on(wolf), "alive, out cold and muzzled");
			float had = player.getHealth();
			player.damageCooldownTime = 0;
			player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(wolf), 4.0F);
			check(helper, player.getHealth() == had, "and it can't bite");
			leave(helper, player, wolf);
		});
	}

	@GameTest
	public void nobodysPetAndNobodysHorse(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 1.5, true);
		Wolf wolf = (Wolf) body(helper, EntityTypes.WOLF, 3.5, 1.0, 3.2);
		wolf.tame(player);
		wolf.setHealth(2.0F);
		check(helper, Wilds.plan(player, wolf, false) == null && Wilds.plan(player, wolf, true) == null, "not a tame one");
		leave(helper, player, wolf);
		helper.succeed();
	}

	@GameTest(maxTicks = 180)
	public void climbedAndBroughtDown(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 1.5, true);
		Mob ravager = body(helper, EntityTypes.RAVAGER, 3.5, 1.0, 4.6);
		check(helper, Wilds.plan(player, ravager, false) == null, "not while it's fighting fit");
		Opening.offer(ravager, true);
		double floor = player.getY();
		press(helper, player, ravager, Kind.F_MOUNT, true);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !ravager.isAlive(), "dead, and it's over");
			check(helper, player.isAlive() && Math.abs(player.getY() - floor) < 0.6, "you're on your feet on the floor: %s", player.getY() - floor);
			leave(helper, player, ravager);
		});
	}

	@GameTest(maxTicks = 180)
	public void aBossOnlyReels(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 1.5, true);
		Mob warden = body(helper, EntityTypes.WARDEN, 3.5, 1.0, 3.6);
		warden.setHealth(warden.getMaxHealth());
		check(helper, com.jaymospowers.core.wounds.Mortality.boss(warden), "the warden's a boss");
		Opening.offer(warden, true);
		check(helper, Wilds.plan(player, warden, true) == null, "and can't be spared");
		float had = warden.getHealth();
		press(helper, player, warden, Kind.F_CLIMB_REEL, true);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, warden.isAlive() && warden.getHealth() < had * 0.95F, "hurt badly, and still up: %s of %s", warden.getHealth(), had);
			leave(helper, player, warden);
		});
	}
}
