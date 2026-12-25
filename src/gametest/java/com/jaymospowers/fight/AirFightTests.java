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
 * Cleave's air combat on the new fight core (Andy 2026-12-25): Rising launch is open to everyone, but air follow-ups
 * (rising with the foe, aerial slashes, plunge slam) require any kind of flight or double jump.
 */
public final class AirFightTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer fighter(final GameTestHelper helper, final Vec3 at, final float yaw, final boolean canFly) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "air" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 pos = helper.absoluteVec(at);
		player.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		player.setYHeadRot(yaw);
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Greatsword.ITEM));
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
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, false);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED);
		target.setBaby(false);
		target.setNoAi(true);
		check(helper, !AirFight.canFollow(player), "plain survival fighter cannot follow up in the air");
		player.setShiftKeyDown(true);
		Swing.press(player);
		final Swing swing = Swing.of(player);
		check(helper, swing != null && swing.move == Move.GREATSWORD_RISING, "Shift + attack starts Rising: %s", swing == null ? null : swing.move);
		run(helper, Move.GREATSWORD_RISING.liveTo() + 1, player);
		check(helper, target.getDeltaMovement().y > 0.4, "Rising launches the foe upward: %s", target.getDeltaMovement());
		check(helper, player.getDeltaMovement().y <= 0.1, "without flight or double jump the player stays grounded: %s", player.getDeltaMovement());
		swing.stop();
		// Mid-air press without flight or double jump does not start aerial or plunge.
		player.setOnGround(false);
		player.setShiftKeyDown(false);
		Swing.press(player);
		check(helper, Swing.of(player).move == Move.GREATSWORD_FIRST, "mid-air click without flight stays a basic stroke: %s", Swing.of(player).move);
		Swing.of(player).stop();
		Swing.tickAll(helper.getLevel().getServer());
		helper.succeed();
	}

	@GameTest
	public void risingFollowsAndChainsAerialWithFlight(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, true);
		final Zombie target = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED);
		target.setBaby(false);
		target.setNoAi(true);
		check(helper, AirFight.canFollow(player), "fighter with elytra can follow up in the air");
		player.setShiftKeyDown(true);
		Swing.press(player);
		run(helper, Move.GREATSWORD_RISING.liveTo() + 1, player);
		check(helper, target.getDeltaMovement().y > 0.4, "Rising launches the foe: %s", target.getDeltaMovement());
		check(helper, player.getDeltaMovement().y > 0.4, "with flight the player rises on contact: %s", player.getDeltaMovement());
		Swing.of(player).stop();
		// Mid-air click starts Aerial slash with light gravity and low incoming knockback.
		player.setOnGround(false);
		player.setShiftKeyDown(false);
		Swing.press(player);
		final Swing aerial = Swing.of(player);
		check(helper, aerial != null && aerial.move == Move.GREATSWORD_AERIAL, "mid-air click starts Aerial: %s", aerial == null ? null : aerial.move);
		check(helper, AirFight.gravityScale(player) <= 0.15, "Aerial cuts gravity: %s", AirFight.gravityScale(player));
		check(helper, AirFight.knockbackScale(player) <= 0.25, "Aerial cuts incoming knockback: %s", AirFight.knockbackScale(player));
		aerial.stop();
		Swing.tickAll(helper.getLevel().getServer());
		helper.succeed();
	}

	@GameTest
	public void plungeDivesAndShockwavesOnLanding(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 6.0, 4.0), 0.0F, true);
		player.setOnGround(false);
		final Zombie near = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 5.5), EntitySpawnReason.MOB_SUMMONED);
		near.setBaby(false);
		near.setNoAi(true);
		final float full = near.getHealth();
		player.setShiftKeyDown(true);
		Swing.press(player);
		final Swing swing = Swing.of(player);
		check(helper, swing != null && swing.move == Move.GREATSWORD_PLUNGE, "Shift + attack in mid-air starts Plunge: %s",
			swing == null ? null : swing.move);
		check(helper, AirFight.gravityScale(player) == 0.0, "Plunge hangs during wind-up: %s", AirFight.gravityScale(player));
		// Hold in mid-air past the 11-tick hang, then land on the floor and verify the shockwave.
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
}
