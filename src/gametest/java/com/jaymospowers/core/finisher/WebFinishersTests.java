package com.jaymospowers.core.finisher;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.finisher.scene.WebScenes;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.within.WithinExecutions;
import com.jaymospowers.fight.MonsterBlowTests;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.fight.Style;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.Webbed;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The web slinger's own finishers: who has which, what the spot offers, and the kill, the spare and the streak that set them off. */
public final class WebFinishersTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer slinger(GameTestHelper helper) {
		for (int i = 0; i < 64; i++) {
			helper.setBlock(i & 7, 0, i >> 3, Blocks.STONE);
		}
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 1.7));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setOnGround(true);
		Powers.set(player, WebPower.INSTANCE);
		check(helper, WebFinishers.applies(player), "bare hands and the web");
		return player;
	}

	private static Mob husk(GameTestHelper helper, double x, double z) {
		Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(x, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		husk.setBaby(false);
		husk.setNoAi(true);
		husk.setPersistenceRequired();
		husk.setYRot(180.0F);
		husk.setYBodyRot(180.0F);
		husk.setYHeadRot(180.0F);
		return husk;
	}

	/** The held click on {@code body}, for tests outside this package: to kill, or to spare. */
	public static void press(ServerPlayer player, LivingEntity body, boolean kill) {
		Finishers.takedown(player, body.getId(), kill, false);
	}

	private static void leave(GameTestHelper helper, ServerPlayer player, LivingEntity... bodies) {
		for (LivingEntity body : bodies) {
			body.discard();
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static void streak(ServerPlayer player, int n) {
		for (int i = 0; i < n; i++) {
			HitStreak.add(player);
		}
	}

	private static void leaveOn(ServerPlayer player, Kind... kinds) {
		WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(), ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB),
			ExecutionPicks.THESE, List.of(kinds).stream().map(Kind::ordinal).toList()));
	}

	@GameTest
	public void everySceneKeepsItsMovesTime(GameTestHelper helper) {
		int scenes = 0;
		for (Kind kind : Kind.values()) {
			// (the takedowns a spot makes, the tendrils' and the arms', the beasts' and the two-man ones have tests of their own: AmbushesTests, SuitFinishersTests, WildFinishersTests)
			if (!kind.scene() || kind.ambush() || kind.wild() || kind.together() || kind.suit() || kind.arms() || kind == Kind.D_POUNCE) {
				continue;
			}
			scenes++;
			Scene scene = Stage.scene(kind);
			check(helper, scene != null && scene.length == kind.length && scene.kill == kind.kill(), "%s and its scene are the same length and land together", kind);
			check(helper, WebFinishers.all().contains(kind), "%s comes to a web slinger some time", kind);
			float[] down = scene.foe.sample(scene.kill, new float[Scene.CHANNELS]);
			check(helper, Math.abs(down[Scene.UP] - Scene.LYING) < 0.25F && down[Scene.AIR] == 0.0F, "%s ends with them flat on the floor, not %s off it", kind, down[Scene.UP]);
			float[] end = scene.me.sample(scene.length, new float[Scene.CHANNELS]);
			check(helper, Math.abs(end[Scene.UP]) < 0.2F && Math.abs(end[Scene.FLIP] % 360.0F) < 1.0F, "%s ends with you on your feet", kind);
		}
		check(helper, scenes == 14 && WebFinishers.all().size() == 14, "fourteen of them, not %s", scenes);
		helper.succeed();
	}

	@GameTest
	public void aFewAtFirstAndTheRestAsThePowerGrows(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		int before = -1;
		for (int level = 0; level <= Mastery.ALL; level++) {
			Mastery.setLevel(player, level);
			int have = (int) WebFinishers.all().stream().filter(k -> WebFinishers.has(player, k)).count();
			check(helper, have > before, "more at %s abilities than the last: %s after %s", level, have, before);
			before = have;
		}
		check(helper, before == 12, "two wait for Mastery's ranks, not %s", 14 - before);
		player.setAttached(Mastery.UNLOCKED, 0);
		check(helper, WebFinishers.has(player, Kind.W_DOUBLE_KICK) && !WebFinishers.has(player, Kind.W_UPPERCUT), "both feet from the start, the uppercut later");
		var page = WithinExecutions.page(player, Style.FIST, ItemStack.EMPTY);
		int web = ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB);
		check(helper, page.rows().stream().filter(r -> r.what() == web).count() == 14, "all of them on the page");
		check(helper, page.rows().stream().filter(r -> r.what() == web).allMatch(r -> r.lock().isEmpty() == r.picked()), "on if they've come, shut if not");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void theOnesSwitchedOffNeverPlayAndNoneTwiceRunning(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		Mastery.unlockAll(player);
		Mob husk = husk(helper, 4.5, 3.2);
		leaveOn(player, Kind.W_DOUBLE_KICK, Kind.W_FLASH_KICK);
		Set<Kind> seen = new HashSet<>();
		for (int i = 0; i < 40; i++) {
			WebFinishers.Choice choice = WebFinishers.pick(player, husk, false);
			check(helper, choice != null, "there's room for one of them");
			seen.add(choice.kind());
		}
		check(helper, seen.equals(Set.of(Kind.W_DOUBLE_KICK, Kind.W_FLASH_KICK)), "only the two left on: %s", seen);
		leaveOn(player);
		check(helper, WebFinishers.pick(player, husk, false) == null, "none left on, none plays");
		check(helper, !WebFinishers.begin(helper.getLevel(), player, husk, false), "and nothing begins");
		leave(helper, player, husk);
		helper.succeed();
	}

	@GameTest
	public void theSpotOffersItsOwn(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		Mob husk = husk(helper, 4.5, 3.6);
		// (nothing of "no wall" or "nothing overhead" here: the test's own cell is closed in with barriers)
		check(helper, Stage.lay(player, husk, WebScenes.of("W_AIR_CATCH"), false) == null, "and nobody's in the air");
		for (int x = 0; x < 8; x++) {
			for (int y = 1; y < 6; y++) {
				helper.setBlock(x, y, 0, Blocks.STONE);
			}
		}
		Stage wall = Stage.lay(player, husk, WebScenes.of("W_WALL_FLIP"), false);
		check(helper, wall != null && wall.back() > 0.7F && wall.back() < 3.0F, "a wall behind you, run up: %s", wall);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 6, z, Blocks.STONE);
			}
		}
		Stage beam = Stage.lay(player, husk, WebScenes.of("W_SWING_KICK"), false);
		check(helper, beam != null && Math.abs(beam.lift() - 5.0F) < 0.1F, "a ceiling five up, swung from: %s", beam);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 3, z, Blocks.STONE);
			}
		}
		for (Kind kind : WebFinishers.all()) {
			Scene scene = Stage.scene(kind);
			boolean high = false;
			for (float t = 4.0F; t < scene.length; t++) {
				high |= scene.me.sample(t, new float[Scene.CHANNELS])[Scene.UP] > 1.4F;
			}
			check(helper, !high || Stage.lay(player, husk, scene, false) == null, "%s goes through a low ceiling", kind);
		}
		leave(helper, player, husk);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void aBrokenGuardIsFinishedAndTheyLieWhereTheyWerePut(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		leaveOn(player, Kind.W_DOUBLE_KICK);
		Mob husk = husk(helper, 4.5, 3.2);
		Opening.offer(husk, true);
		Finishers.takedown(player, husk.getId(), true, false);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == Kind.W_DOUBLE_KICK, "it begins on the press: %s", Finishers.of(player));
		Stage stage = Stage.of(player);
		Scene scene = Stage.scene(Kind.W_DOUBLE_KICK);
		Vec3 down = stage.spot(scene.foe.sample(scene.kill, new float[Scene.CHANNELS]));
		boolean[] out = {false};
		helper.onEachTick(() -> out[0] |= player.hasAttached(WebPower.LINE));
		helper.succeedWhen(() -> {
			check(helper, !husk.isAlive(), "they're dead");
			check(helper, husk.position().distanceTo(new Vec3(down.x, stage.y(), down.z)) < 1.0, "where the kick put them, not at %s", husk.position());
			check(helper, Finishers.of(player) == null && Stage.of(player) == null, "and it's over");
			check(helper, out[0], "with the lines out on the way");
			check(helper, !player.hasAttached(WebPower.LINE), "and in again");
			leave(helper, player, husk);
		});
	}

	@GameTest(maxTicks = 120)
	public void sparedTheyAreLeftWebbedUpAndOutCold(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		leaveOn(player, Kind.W_FLASH_KICK);
		// (a husk has no wits to knock out of it: a person's shape that can be)
		Mob body = helper.spawn(EntityTypes.VINDICATOR, new Vec3(4.5, 1.0, 3.2), EntitySpawnReason.MOB_SUMMONED);
		// (empty-handed: an axe in it is now and then torn away instead, Ambushes)
		body.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		body.setNoAi(true);
		body.setYRot(180.0F);
		body.setYBodyRot(180.0F);
		Opening.offer(body, true);
		Finishers.takedown(player, body.getId(), false, false);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == Kind.W_FLASH_KICK && Stage.of(player).spare(), "the same move, to spare: %s",
			Finishers.of(player));
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, body.isAlive() && Downed.isDowned(body) && Downed.passedOut(body), "alive, and out cold");
			check(helper, body.getAttachedOrElse(Webbed.LAYERS, 0) > 0, "and webbed");
			leave(helper, player, body);
		});
	}

	@GameTest(maxTicks = 100)
	public void eightBlowsBuyOneOnTheirFeet(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		leaveOn(player, Kind.W_DOUBLE_KICK);
		Mob husk = husk(helper, 4.5, 3.2);
		husk.setTarget(player);
		streak(player, HitStreak.READY - 1);
		check(helper, !Finishers.lethalTakedown(player, husk), "seven isn't enough");
		Finishers.takedown(player, husk.getId(), true, false);
		check(helper, Finishers.of(player) == null, "and nothing plays");
		streak(player, 3);
		check(helper, Finishers.lethalTakedown(player, husk), "ten is");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		check(helper, !WebFinishers.streak(player, husk), "but only with bare hands");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		Mob wither = helper.spawn(EntityTypes.WARDEN, new Vec3(6.5, 1.0, 6.5), EntitySpawnReason.MOB_SUMMONED);
		wither.setNoAi(true);
		check(helper, !WebFinishers.streak(player, wither), "and never on a great one");
		wither.discard();
		Finishers.takedown(player, husk.getId(), true, false);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == Kind.W_DOUBLE_KICK, "it plays: %s", Finishers.of(player));
		check(helper, HitStreak.count(player) == 2, "eight of the ten spent, %s left", HitStreak.count(player));
		helper.succeedWhen(() -> {
			check(helper, !husk.isAlive() && Finishers.of(player) == null, "and it kills");
			leave(helper, player, husk);
		});
	}
}
