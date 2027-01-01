package com.jaymospowers.fight;

import com.jaymospowers.gear.Greatsword;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The air game on the new fight core (cr-7, Andy 2026-12-25): Rising launch is open to everyone across all ten weapon
 * kinds, air follow-ups (rising lift, aerial slashes, enemy step, plunge slam) require flight or double jump, an air
 * stroke lowers the guard as any stroke does, and each module does nothing when switched off.
 */
public final class AirFightTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer fighter(final GameTestHelper helper, final Vec3 at, final float yaw, final ItemStack weapon, final boolean canFly) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "air" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 pos = helper.absoluteVec(at);
		player.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		player.setYHeadRot(yaw);
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
		if (canFly) {
			player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
		}
		player.setAttached(FightMode.MODE, true);
		// Keep single-hit damage below a zombie's 8-HP Wounds head pool so Rising tests don't 1-shot-kill on head hits.
		player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4.0);
		player.tickCount = 100;
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	private static void run(final GameTestHelper helper, final int ticks, final ServerPlayer... fighters) {
		for (int t = 0; t < ticks; t++) {
			for (final ServerPlayer fighter : fighters) {
				fighter.tickCount++;
			}
			Swing.tickAll(helper.getLevel().getServer());
		}
	}

	@GameTest
	public void risingLaunchesWithoutFlightButDoesNotFollow(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, new ItemStack(Greatsword.ITEM), false);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED);
		target.setBaby(false);
		target.setNoAi(true);
		check(helper, !AirFight.canFollow(player), "plain survival fighter cannot follow up in the air");
		player.setShiftKeyDown(true);
		Swing.press(player);
		final Swing swing = Swing.of(player);
		check(helper, swing != null && swing.move == Style.GREATSWORD.rising, "Shift + attack starts Rising: %s", swing == null ? null : swing.move);
		run(helper, Style.GREATSWORD.rising.liveTo() + 1, player);
		check(helper, target.getDeltaMovement().y > 0.4, "Rising launches the foe upward: %s", target.getDeltaMovement());
		check(helper, player.getDeltaMovement().y <= 0.1, "without flight or double jump the player stays grounded: %s", player.getDeltaMovement());
		swing.stop();
		// Mid-air press without flight or double jump does not start aerial or plunge.
		player.setOnGround(false);
		player.setShiftKeyDown(false);
		Swing.press(player);
		check(helper, Swing.of(player).move == Style.GREATSWORD.moves[0], "mid-air click without flight stays a basic stroke: %s", Swing.of(player).move);
		Swing.of(player).stop();
		Swing.tickAll(helper.getLevel().getServer());
		helper.succeed();
	}

	@GameTest
	public void risingFollowsAndChainsAerialAcrossStyles(final GameTestHelper helper) {
		floor(helper);
		// Test with a non-greatsword style (SWORD) to verify all weapon kinds work on the air core.
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.8), 0.0F, new ItemStack(Items.IRON_SWORD), true);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 3.8), EntitySpawnReason.MOB_SUMMONED);
		target.setBaby(false);
		target.setNoAi(true);
		check(helper, AirFight.canFollow(player), "fighter with elytra can follow up in the air");
		player.setShiftKeyDown(true);
		Swing.press(player);
		final Swing rising = Swing.of(player);
		check(helper, rising != null && rising.move == Style.SWORD.rising, "Sword Shift + attack starts Sword Rising: %s",
			rising == null ? null : rising.move);
		run(helper, Style.SWORD.rising.liveTo() + 1, player);
		check(helper, target.getDeltaMovement().y > 0.4, "Sword Rising launches the foe: %s", target.getDeltaMovement());
		check(helper, player.getDeltaMovement().y > 0.4, "with flight the player rises on contact: %s", player.getDeltaMovement());
		check(helper, Boolean.TRUE.equals(target.getAttached(AirFight.STEPPABLE)), "launched foe is marked steppable");
		rising.stop();
		// Mid-air click starts Aerial slash with light gravity and low incoming knockback.
		player.setOnGround(false);
		player.setShiftKeyDown(false);
		Swing.press(player);
		final Swing aerial = Swing.of(player);
		check(helper, aerial != null && aerial.move == Style.SWORD.aerial, "mid-air click starts Sword Aerial: %s", aerial == null ? null : aerial.move);
		check(helper, AirFight.gravityScale(player) <= 0.15, "Aerial cuts gravity: %s", AirFight.gravityScale(player));
		check(helper, AirFight.knockbackScale(player) <= 0.25, "Aerial cuts incoming knockback: %s", AirFight.knockbackScale(player));
		aerial.stop();
		// Enemy step off the launched foe succeeds once, dips the foe, and clears STEPPABLE until hit again.
		check(helper, AirFight.enemyStep(player, target.getId()), "enemy step off a steppable foe succeeds");
		check(helper, !Boolean.TRUE.equals(target.getAttached(AirFight.STEPPABLE)), "enemy step clears STEPPABLE");
		check(helper, !AirFight.enemyStep(player, target.getId()), "cannot enemy step the same foe twice without hitting again");
		Swing.tickAll(helper.getLevel().getServer());
		helper.succeed();
	}

	@GameTest
	public void plungeDivesAndShockwavesOnLanding(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 6.0, 4.0), 0.0F, new ItemStack(Greatsword.ITEM), true);
		player.setOnGround(false);
		final Zombie near = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 5.5), EntitySpawnReason.MOB_SUMMONED);
		near.setBaby(false);
		near.setNoAi(true);
		final float full = near.getHealth();
		player.setShiftKeyDown(true);
		Swing.press(player);
		final Swing swing = Swing.of(player);
		check(helper, swing != null && swing.move == Style.GREATSWORD.plunge, "Shift + attack in mid-air starts Plunge: %s",
			swing == null ? null : swing.move);
		check(helper, AirFight.gravityScale(player) == 0.0, "Plunge hangs during wind-up: %s", AirFight.gravityScale(player));
		final Vec3 floorPos = helper.absoluteVec(new Vec3(4.5, 1.0, 4.0));
		helper.runAfterDelay(AirFight.PLUNGE_HANG + 1, () -> {
			player.snapTo(floorPos.x, floorPos.y, floorPos.z, 0.0F, 0.0F);
			player.setOnGround(true);
			final boolean hit = AirFight.landed(player);
			check(helper, hit, "Plunge landing hits nearby foe and negates fall damage");
			check(helper, near.getHealth() < full || !near.isAlive(), "Plunge shockwave hurts foe: %s of %s", near.getHealth(), full);
			check(helper, swing.state == Swing.State.RECOVERY, "Plunge enters recovery on landing: %s", swing.state);
			swing.stop();
			Swing.tickAll(helper.getLevel().getServer());
			helper.succeed();
		});
	}

	@GameTest
	public void anAirStrokeLowersTheGuardAsAnyDoes(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 3.0), 0.0F, new ItemStack(Items.IRON_SWORD), true);
		player.setOnGround(false);
		Swing.press(player);
		check(helper, Swing.of(player).move == Style.SWORD.aerial, "a click in the air is the air slash: %s", Swing.of(player).move);
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, Style.SWORD.aerial.duration() - 1, player);
		check(helper, !Guard.guards(player), "the guard stays down through the air slash");
		run(helper, Style.SWORD.aerial.recovery() + 2, player);
		check(helper, Guard.guards(player), "and comes up after it, still in the air");
		Guard.hold(player, false, GuardStance.MIDDLE);
		run(helper, 2, player);
		helper.succeed();
	}

	@GameTest
	public void modulesSwitchedOffDoNothing(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, new ItemStack(Greatsword.ITEM), true);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED);
		target.setBaby(false);
		target.setNoAi(true);
		target.setAttached(AirFight.STEPPABLE, true);
		FightModules.testLaunch = false;
		FightModules.testAirSlash = false;
		FightModules.testPlunge = false;
		FightModules.testEnemyStep = false;
		try {
			// Launch off: Shift + attack on ground is a plain first stroke.
			player.setShiftKeyDown(true);
			Swing.press(player);
			check(helper, Swing.of(player).move == Style.GREATSWORD.moves[0], "launch off falls back to first stroke");
			Swing.of(player).stop();
			// Air slash off: mid-air click is a plain first stroke.
			player.setOnGround(false);
			player.setShiftKeyDown(false);
			Swing.press(player);
			check(helper, Swing.of(player).move == Style.GREATSWORD.moves[0], "air_slash off falls back to first stroke");
			Swing.of(player).stop();
			// Plunge off: mid-air Shift + attack is a plain first stroke.
			player.setShiftKeyDown(true);
			Swing.press(player);
			check(helper, Swing.of(player).move == Style.GREATSWORD.moves[0], "plunge off falls back to first stroke");
			Swing.of(player).stop();
			// Enemy step off: step returns false.
			check(helper, !AirFight.enemyStep(player, target.getId()), "enemy_step off refuses step");
		} finally {
			FightModules.testLaunch = null;
			FightModules.testAirSlash = null;
			FightModules.testPlunge = null;
			FightModules.testEnemyStep = null;
			Swing.tickAll(helper.getLevel().getServer());
		}
		helper.succeed();
	}

	@GameTest
	public void aLaunchBelongsToWhoeverThrewLast(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer first = fighter(helper, new Vec3(2.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY, true);
		final ServerPlayer second = fighter(helper, new Vec3(6.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY, true);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 3.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		target.setNoAi(true);
		target.setOnGround(false);
		AirFight.markLaunched(first, target);
		AirFight.markLaunched(second, target);
		AirFight.clear(first);
		check(helper, Boolean.TRUE.equals(target.getAttached(AirFight.STEPPABLE)), "the first thrower leaving doesn't end the second's combo");
		AirFight.clear(second);
		check(helper, !Boolean.TRUE.equals(target.getAttached(AirFight.STEPPABLE)), "the second thrower leaving ends it");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void aHauledFoeIsNotBrakedBeforeItArrives(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(2.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY, true);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 3.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		target.setNoAi(true);
		target.setOnGround(false);
		target.setDeltaMovement(0.3, 0.0, 0.0);
		AirFight.markLaunched(player, target, 12);
		helper.runAfterDelay(8, () -> check(helper, target.getDeltaMovement().x > 0.22, "still hauled at full speed: %s", target.getDeltaMovement()));
		helper.runAfterDelay(20, () -> {
			check(helper, target.getDeltaMovement().x < 0.15, "the hang brakes it once it has arrived: %s", target.getDeltaMovement());
			helper.succeed();
		});
	}
}
