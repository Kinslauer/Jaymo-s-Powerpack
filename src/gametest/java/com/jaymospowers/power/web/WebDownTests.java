package com.jaymospowers.power.web;

import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Foes lying on the ground are webbed to it ({@link WebDown}) and stay there till they're out of the web. */
public final class WebDownTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Mob husk(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		Mob husk = helper.spawn(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		husk.setBaby(false);
		if (husk.getVehicle() != null) {
			husk.getVehicle().discard();
			husk.stopRiding();
		}
		return husk;
	}

	private static void cutFree(ServerLevel level, Mob body) {
		while (Webbed.peel(level, body)) {
			// every layer
		}
	}

	@GameTest
	public void oneOnItsFeetIsOnlyWebbed(GameTestHelper helper) {
		Mob foe = husk(helper);
		check(helper, !WebDown.stick(helper.getLevel(), foe, null, false) && !WebDown.held(foe), "it has to be lying down first");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void aTrippedFoeStaysDownTillItsCutFree(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Mob foe = husk(helper);
		check(helper, Tripped.lay(foe, Tripped.MIN_TICKS), "it goes down");
		check(helper, WebDown.stick(level, foe, null, false), "and is webbed there");
		check(helper, Webbed.layers(foe) == Webbed.MOST && WebDown.held(foe), "in every layer");
		helper.runAfterDelay(110, () -> {
			check(helper, WebDown.held(foe) && Tripped.tripped(foe), "long after the trip alone would have ended it's still down");
			cutFree(level, foe);
		});
		helper.runAfterDelay(150, () -> {
			check(helper, !WebDown.held(foe) && !Tripped.tripped(foe), "cut free, it gets up");
			helper.succeed();
		});
	}

	@GameTest(environment = "jaymospowers-test:web_limp", maxTicks = 420)
	public void aLimpFoeStaysDownTillItsCutFree(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Mob foe = husk(helper);
		check(helper, KitchenCompat.throwLimp(foe, 0.0, 0.1, 0.0), "it goes limp");
		// (as soon as it has landed: how long it tumbles is chance)
		for (int t = 5; t <= 60; t++) {
			helper.runAfterDelay(t, () -> {
				if (!WebDown.held(foe)) {
					WebDown.stick(level, foe, null, false);
				}
			});
		}
		helper.runAfterDelay(61, () -> check(helper, WebDown.held(foe), "landed, it's webbed there"));
		// (should it ever come loose by itself, how it was in the last ticks before says why: dragged off its spot, alight or cut)
		Vec3[] strapped = {null};
		String[] last = {"", "", "never"};
		helper.onEachTick(() -> {
			if (!last[2].equals("never")) {
				return;
			}
			boolean held = WebDown.held(foe);
			if (held && strapped[0] == null) {
				strapped[0] = foe.position();
			}
			if (strapped[0] != null) {
				last[0] = last[1];
				last[1] = String.format(java.util.Locale.ROOT, "%.2f blocks from %s, speed %s, layers %d, health %.1f, alight %s, limp %s, in hand %s, hurt by %s, land round it loaded %s",
					foe.position().distanceTo(strapped[0]), strapped[0], foe.getDeltaMovement(), Webbed.layers(foe), foe.getHealth(), foe.isOnFire(),
					KitchenCompat.limpMob(foe), KitchenCompat.heldLimp(foe), foe.getLastDamageSource(),
					level.hasChunksAt(foe.blockPosition().offset(-2, 0, -2), foe.blockPosition().offset(2, 0, 2)));
				if (!held) {
					last[2] = "tick " + helper.getTick();
				}
			}
		});
		helper.runAfterDelay(230, () -> {
			// (a body gets up within 140 ticks by itself)
			check(helper, WebDown.held(foe), "web released early at " + foe.position() + ", alive=" + foe.isAlive() + ", layers=" + Webbed.layers(foe)
				+ "; loose at " + last[2] + ": " + last[1] + "; the tick before: " + last[0]);
			check(helper, KitchenCompat.limpMob(foe), "stood up while still webbed");
			cutFree(level, foe);
		});
		// (soon if it lies still, and one still rocking a little by the longest a body ever lies)
		helper.runAfterDelay(380, () -> {
			check(helper, !WebDown.held(foe) && !KitchenCompat.limpMob(foe), "cut free, it gets up");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void aDownedFoeCantCrawlAndThrownOffItTearsLoose(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Mob foe = husk(helper);
		foe.setAttached(Downed.DOWNED, level.getGameTime() << 1);
		check(helper, WebDown.stick(level, foe, null, false), "a downed one is webbed there");
		Vec3 at = foe.position();
		helper.runAfterDelay(60, () -> {
			check(helper, WebDown.held(foe) && foe.position().distanceTo(at) < 0.3, "and hasn't crawled off: %s", foe.position().distanceTo(at));
			foe.teleportTo(at.x + 2.0, at.y, at.z);
		});
		helper.runAfterDelay(64, () -> {
			check(helper, !WebDown.held(foe), "dragged off its spot, it's loose");
			helper.succeed();
		});
	}

	@GameTest
	public void aTappedShotStrapsTheDownedWithoutAWound(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Mob foe = husk(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		foe.setAttached(Downed.DOWNED, level.getGameTime() << 1);
		WebBall shot = new WebBall(level, player, new ItemStack(WebPower.WEB_BALL_ITEM)).pellet();
		shot.setPos(foe.position().add(0.0, 0.5, 0.0));
		shot.onHitEntity(new EntityHitResult(foe));
		check(helper, WebDown.held(foe), "the shot straps it down");
		check(helper, foe.isAlive() && foe.getAttached(Downed.WOUNDS) == null, "and is no wound");
		foe.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void aYankTearsItLoose(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Mob foe = husk(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		Tripped.lay(foe, 100);
		WebStrength.cocoon(level, foe, 80, player, false);
		check(helper, WebDown.held(foe), "a cocoon straps it down");
		WebPower.pullIn(foe, player);
		check(helper, !WebDown.held(foe) && Webbed.layers(foe) <= 1, "yanked, it's loose but for a shred: %s", Webbed.layers(foe));
		check(helper, foe.getAttached(Tripped.TRIP).ticks() == 100, "and down no shorter than it would have been: %s", foe.getAttached(Tripped.TRIP).ticks());
		Vec3 at = foe.position();
		foe.setDeltaMovement(0.5, 0.3, 0.0);
		helper.runAfterDelay(6, () -> {
			check(helper, foe.getX() - at.x > 0.8, "and the shred doesn't hold it back: %s blocks", foe.getX() - at.x);
			foe.discard();
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void theDarkRoadsCocoonStillEndsTheDowned(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Mob foe = husk(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		player.setAttached(Roads.ROADS, java.util.Map.of("web", true));
		check(helper, Roads.dark(player, WebPower.INSTANCE), "the dark road is taken");
		Tripped.lay(foe, 100);
		for (int i = 0; i < WebStrength.FISTS_COCOON_HIT; i++) {
			WebStrength.stickyHit(player, foe);
		}
		check(helper, WebDown.held(foe), "the third blow straps it down");
		helper.runAfterDelay(8, () -> {
			check(helper, WebDown.held(foe), "its uppercut doesn't throw it loose");
			foe.setAttached(Downed.DOWNED, level.getGameTime() << 1);
		});
		helper.runAfterDelay(45, () -> {
			check(helper, !foe.isAlive(), "and the silk has tightened on it");
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}
}
