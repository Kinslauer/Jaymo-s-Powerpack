package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.fight.Unparryable;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Solmeri's charged punch ({@link ChargedPunch}), thrown by a husk: a tap, half drawn, full, each way of standing, and knocked loose. */
public final class ChargedPunchTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Mob husk(final GameTestHelper helper, final double z, final float yaw) {
		final Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		husk.setBaby(false);
		// (no mind, but a body: one with no AI at all wouldn't fly)
		husk.removeFreeWill();
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		husk.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
		husk.setHealth(1000.0F);
		husk.setYRot(yaw);
		husk.setYHeadRot(yaw);
		husk.setXRot(0.0F);
		husk.setOnGround(true);
		return husk;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
			}
		}
	}

	private static float lost(final Mob mob) {
		return mob.getMaxHealth() - mob.getHealth();
	}

	@GameTest(maxTicks = 80)
	public void aTapThrowsNothingAndAHoldDoes(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		check(helper, ChargedPunch.start(helper.getLevel(), user, 1.0F), "the arm should go back");
		check(helper, ChargedPunch.winding(user) && user.hasAttached(ChargedPunch.WIND), "and everyone should see it");
		helper.runAfterDelay(2, () -> {
			check(helper, !ChargedPunch.release(helper.getLevel(), user), "let go at once it's a tap");
			check(helper, !ChargedPunch.winding(user) && !user.hasAttached(ChargedPunch.WIND), "with the arm down again");
			check(helper, ChargedPunch.start(helper.getLevel(), user, 1.0F), "and back it goes");
		});
		helper.runAfterDelay(12, () -> check(helper, ChargedPunch.release(helper.getLevel(), user), "half drawn it goes"));
		// (as it lands: a few ticks on, whatever they fly into hurts them too)
		helper.runAfterDelay(12 + ChargedPunch.HIT + 1, () -> check(helper, Math.abs(lost(foe) - GravitasActs.BASE * ChargedPunch.HALF_HARM) < 1.0F, "half drawn it's as hard as Sonic Punch, not %s", lost(foe)));
		helper.runAfterDelay(20, () -> {
			check(helper, !user.entityTags().contains(Unparryable.VIOLET), "its mark is gone after");
		});
		helper.runAfterDelay(40, () -> {
			check(helper, !user.hasAttached(ChargedPunch.WIND), "and it's over");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 90)
	public void fullItIsTwiceAsHardAndHoldsForABeat(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		final Vec3[] at = new Vec3[1];
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> {
			at[0] = foe.position();
			check(helper, ChargedPunch.release(helper.getLevel(), user), "full it goes");
		});
		// (the farthest they got: what they crash into throws them back)
		final double[] far = {0.0};
		helper.onEachTick(() -> far[0] = at[0] == null ? 0.0 : Math.max(far[0], foe.getZ() - at[0].z));
		// (as it lands: a husk's fist can open a cut, and that bleeds on after; now and then one of them takes a point less)
		helper.runAfterDelay(ChargedPunch.FULL + 2 + ChargedPunch.HIT + 1, () -> check(helper,
			Math.abs(lost(foe) - GravitasActs.BASE * ChargedPunch.FULL_HARM) < 1.5F, "a full one takes %s", lost(foe)));
		helper.runAfterDelay(ChargedPunch.FULL + 2 + ChargedPunch.THROUGH - 1, () -> {
			check(helper, foe.position().distanceTo(at[0]) < 1.2, "the fist holds them for a beat: they are %s off", foe.position().distanceTo(at[0]));
		});
		helper.runAfterDelay(ChargedPunch.FULL + 24, () -> {
			check(helper, far[0] > 2.0, "then they fly: only %s off", far[0]);
			foe.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 90)
	public void crouchedItSendsThemUp(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		user.setShiftKeyDown(true);
		check(helper, ChargedPunch.take(user) == ChargedPunch.RISING, "crouched it's the rising one, not %s", ChargedPunch.take(user));
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		final double low = foe.getY();
		final double[] top = {low};
		helper.onEachTick(() -> top[0] = Math.max(top[0], foe.getY()));
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> ChargedPunch.release(helper.getLevel(), user));
		helper.runAfterDelay(ChargedPunch.FULL + 30, () -> {
			check(helper, top[0] - low > 2.0, "they only went up %s", top[0] - low);
			foe.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void aHardBlowKnocksItLoose(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 6.0, 180.0F);
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		helper.runAfterDelay(8, () -> {
			user.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 2.0F);
			check(helper, ChargedPunch.winding(user), "a light blow doesn't");
			user.damageCooldownTime = 0;
			user.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 9.0F);
			check(helper, !ChargedPunch.winding(user) && !user.hasAttached(ChargedPunch.WIND), "a hard one does");
			check(helper, GravitasActs.waiting(user, GravitasMove.SONIC_PUNCH) > 0L, "and its wait is spent");
			helper.succeed();
		});
	}

	/** Held on with the whole arm gold: the trench, everyone in it struck, a chest in its way left standing. */
	@GameTest(maxTicks = 140, padding = 16)
	public void theSeacarverTearsATrench(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
				helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
			}
		}
		helper.setBlock(new BlockPos(4, 1, 6), Blocks.CHEST);
		final Mob user = husk(helper, 1.0, 0.0F), foe = husk(helper, 5.0, 180.0F);
		user.snapTo(user.getX(), user.getY() + 1.0, user.getZ(), 0.0F, 0.0F);
		foe.snapTo(foe.getX(), foe.getY() + 1.0, foe.getZ(), 180.0F, 0.0F);
		ChargedPunch.TEST_CARVERS.add(user);
		ChargedPunch.start(helper.getLevel(), user, 1.0F, ChargedPunch.CARVES);
		final double off = foe.getZ() - user.getZ();
		helper.runAfterDelay(ChargedPunch.CARVES + 3, () -> {
			check(helper, foe.getZ() - user.getZ() < off - 0.5, "the air should have dragged them in: %s off, %s before", foe.getZ() - user.getZ(), off);
			check(helper, ChargedPunch.release(helper.getLevel(), user), "it goes");
			check(helper, user.getAttached(ChargedPunch.WIND).stage() == 2, "as the Seacarver");
			ChargedPunch.TEST_CARVERS.remove(user);
		});
		helper.runAfterDelay(ChargedPunch.CARVES + 25, () -> {
			check(helper, lost(foe) > 55.0F, "it takes %s", lost(foe));
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 1, 4));
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 1, 4));
			helper.assertBlockPresent(Blocks.DIRT, new BlockPos(1, 1, 4));
			helper.assertBlockPresent(Blocks.CHEST, new BlockPos(4, 1, 6));
			check(helper, GravitasActs.waiting(user, GravitasMove.SONIC_PUNCH) > 100L, "and it waits longer after");
			foe.discard();
			helper.succeed();
		});
	}

	/** In the air, looking {@code pitch} down (up is less than 0): over the test's floor, where it won't fall. */
	private static Mob flier(final GameTestHelper helper, final double y, final double z, final float pitch) {
		final Mob flier = husk(helper, z, 0.0F);
		flier.setNoGravity(true);
		flier.snapTo(flier.getX(), flier.getY() + y - 1.0, flier.getZ(), 0.0F, pitch);
		flier.setYHeadRot(0.0F);
		flier.setOnGround(false);
		// (with nothing to look at a mob levels its head every tick)
		helper.onEachTick(() -> flier.setXRot(pitch));
		return flier;
	}

	private static void dirt(final GameTestHelper helper) {
		floor(helper);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
			}
		}
	}

	/** From the air, aimed at the ground well past the fist, by one still new to it: the ground breaks there, not in front of them. */
	@GameTest(maxTicks = 80, padding = 16)
	public void fromTheAirItLandsWhereItIsAimed(final GameTestHelper helper) {
		dirt(helper);
		final Mob user = flier(helper, 5.0, 1.5, 45.0F), near = husk(helper, 6.2, 180.0F);
		near.snapTo(near.getX() + 1.5, near.getY() + 1.0, near.getZ(), 180.0F, 0.0F);
		check(helper, ChargedPunch.take(user) == ChargedPunch.OVERHAND, "aimed down from the air it goes over the top, not %s", ChargedPunch.take(user));
		ChargedPunch.start(helper.getLevel(), user, 0.3F);
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> {
			user.setXRot(45.0F);
			check(helper, ChargedPunch.release(helper.getLevel(), user), "it goes");
		});
		helper.runAfterDelay(ChargedPunch.FULL + 2 + ChargedPunch.HIT + 2, () -> {
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 1, 6));
			helper.assertBlockPresent(Blocks.DIRT, new BlockPos(4, 1, 2));
			check(helper, lost(near) > 3.0F, "whoever stands by it is hurt, by %s", lost(near));
			near.discard();
			helper.succeed();
		});
	}

	/** From the air, aimed up at somebody overhead: thrown straight, and they go up. */
	@GameTest(maxTicks = 90, padding = 16)
	public void aimedUpItSendsThemUp(final GameTestHelper helper) {
		floor(helper);
		final Mob user = flier(helper, 2.0, 1.5, -60.0F), foe = flier(helper, 5.4, 3.0, 0.0F);
		check(helper, ChargedPunch.take(user) == ChargedPunch.COIL, "aimed up from the air it's the straight one, not %s", ChargedPunch.take(user));
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		final double low = foe.getY();
		final double[] top = {low};
		helper.onEachTick(() -> top[0] = Math.max(top[0], foe.getY()));
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> {
			user.setXRot(-60.0F);
			ChargedPunch.release(helper.getLevel(), user);
		});
		helper.runAfterDelay(ChargedPunch.FULL + 2 + ChargedPunch.HIT + 1, () -> check(helper,
			Math.abs(lost(foe) - GravitasActs.BASE * ChargedPunch.FULL_HARM) < 1.5F, "it lands in full: %s", lost(foe)));
		helper.runAfterDelay(ChargedPunch.FULL + 24, () -> {
			check(helper, top[0] - low > 1.5, "they only went up %s", top[0] - low);
			foe.discard();
			helper.succeed();
		});
	}

	/** The Seacarver from the air: the trench starts where it is aimed at the ground, not under whoever throws it. */
	@GameTest(maxTicks = 140, padding = 16)
	public void theSeacarverStartsWhereItIsAimed(final GameTestHelper helper) {
		dirt(helper);
		final Mob user = flier(helper, 4.0, 1.5, 45.0F);
		ChargedPunch.TEST_CARVERS.add(user);
		ChargedPunch.start(helper.getLevel(), user, 1.0F, ChargedPunch.CARVES);
		helper.runAfterDelay(ChargedPunch.CARVES + 3, () -> {
			user.setXRot(45.0F);
			check(helper, ChargedPunch.release(helper.getLevel(), user), "it goes");
			check(helper, user.getAttached(ChargedPunch.WIND).stage() == 2, "as the Seacarver");
			ChargedPunch.TEST_CARVERS.remove(user);
		});
		helper.runAfterDelay(ChargedPunch.CARVES + 25, () -> {
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 1, 6));
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 1, 7));
			helper.assertBlockPresent(Blocks.DIRT, new BlockPos(4, 1, 2));
			helper.assertBlockPresent(Blocks.DIRT, new BlockPos(4, 1, 3));
			helper.succeed();
		});
	}

	/** Straight up at somebody 30 blocks off: a player's full one gets there, weaker than the shockwave; a Solmeri warrior's doesn't. */
	@GameTest(maxTicks = 90, padding = 16, skyAccess = true)
	public void aPlayersFullOneReachesFar(final GameTestHelper helper) {
		floor(helper);
		final Mob user = flier(helper, 2.0, 2.5, -90.0F), foe = flier(helper, 32.0, 2.5, 0.0F);
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> {
			user.setXRot(-90.0F);
			ChargedPunch.release(helper.getLevel(), user);
		});
		helper.runAfterDelay(ChargedPunch.FULL + 8, () -> {
			check(helper, lost(foe) == 0.0F, "a warrior's stops short: it took %s", lost(foe));
			ChargedPunch.stop(user);
			ChargedPunch.TEST_CARVERS.add(user);
			check(helper, ChargedPunch.start(helper.getLevel(), user, 1.0F), "the arm goes back again");
		});
		helper.runAfterDelay(2 * ChargedPunch.FULL + 10, () -> {
			user.setXRot(-90.0F);
			check(helper, ChargedPunch.release(helper.getLevel(), user), "it goes again");
		});
		helper.runAfterDelay(2 * ChargedPunch.FULL + 10 + ChargedPunch.HIT + 1, () -> {
			ChargedPunch.TEST_CARVERS.remove(user);
			final float full = GravitasActs.BASE * ChargedPunch.FULL_HARM;
			check(helper, lost(foe) > full * ChargedPunch.FAR && lost(foe) < full * ChargedPunch.WAVE, "30 blocks off it takes %s of %s: they are %s from the fist, seen %s, alive %s, the land made %s; it went %s, stage %s",
				lost(foe), full, foe.position().subtract(user.position()), user.hasLineOfSight(foe), foe.isAlive() && !foe.isRemoved(),
				com.jaymospowers.core.Loaded.made(helper.getLevel(), user.blockPosition()), user.getLookAngle(), user.hasAttached(ChargedPunch.WIND) ? user.getAttached(ChargedPunch.WIND).stage() : -1);
			check(helper, ChargedPunch.share(ChargedPunch.FAR_REACH) == ChargedPunch.FAR && ChargedPunch.share(5.0) == ChargedPunch.WAVE, "a quarter at the far end, half close by");
			foe.discard();
			helper.succeed();
		});
	}

	/** The whole gold's last punch: it draws itself, goes by itself, and hits as hard as it was given; /unlockall gives the ultimate. */
	@GameTest(maxTicks = 60)
	public void theLastPunchGoesByItself(final GameTestHelper helper) {
		floor(helper);
		check(helper, WholeGold.harm(1.0F) == 90.0F && WholeGold.harm(0.0F) == GravitasActs.BASE * ChargedPunch.FULL_HARM, "with all of it left it's %s, with none %s", WholeGold.harm(1.0F),
			WholeGold.harm(0.0F));
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		ChargedPunch.start(helper.getLevel(), user, 0.1F);
		check(helper, ChargedPunch.last(helper.getLevel(), user, 90.0F), "it can't go");
		check(helper, !ChargedPunch.last(helper.getLevel(), user, 90.0F), "it goes twice");
		helper.runAfterDelay(3, () -> check(helper, ChargedPunch.release(helper.getLevel(), user) && lost(foe) == 0.0F, "let go early it went"));
		helper.runAfterDelay(ChargedPunch.NPC_LAST_DRAWS + ChargedPunch.HIT + 3, () -> {
			check(helper, Math.abs(lost(foe) - 90.0F) < 2.5F, "it takes %s", lost(foe));
			foe.discard();
			user.discard();
			helper.succeed();
		});
	}

	/** The ruler, below half: their arms glow first, then the gold covers them, and it comes once in a fight. */
	@GameTest(maxTicks = 500)
	public void theRulerCallsOnAllOfItOnce(final GameTestHelper helper) {
		floor(helper);
		final int ruler = com.jaymospowers.power.zfighter.solmere.Solmeri.RULER;
		final Mob user = husk(helper, 1.5, 0.0F), foe = husk(helper, 6.5, 180.0F);
		check(helper, !WholeGold.npc(helper.getLevel(), user, foe, ruler), "unhurt they call on it");
		user.setHealth(user.getMaxHealth() * 0.4F);
		check(helper, !WholeGold.npc(helper.getLevel(), user, foe, ruler - 1), "a warrior calls on it");
		// (as the fight's steps go: a few ticks apart)
		helper.onEachTick(() -> {
			if (foe.isAlive()) {
				WholeGold.npc(helper.getLevel(), user, foe, ruler);
			}
		});
		helper.runAfterDelay(WholeGold.NPC_GLOWS / 2, () -> check(helper, !WholeGold.npcOn(user), "it came without a warning"));
		helper.runAfterDelay(WholeGold.NPC_GLOWS + 5, () -> {
			check(helper, WholeGold.npcOn(user), "it never came");
			check(helper, user.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 1.0, "and they can be thrown");
		});
		helper.runAfterDelay(WholeGold.NPC_GLOWS + WholeGold.TICKS + 40, () -> {
			check(helper, !WholeGold.npcOn(user), "it never ends");
			check(helper, lost(foe) > 30.0F, "their last punch took only %s", lost(foe));
			check(helper, user.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1.0, "nothing throws them after either");
			foe.discard();
			user.discard();
			helper.succeed();
		});
	}
}
