package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.GrappleHold;
import com.jaymospowers.power.nanite.form.GrappleRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.YankRules;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.server.YankServer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for the grapple arm that holds on: swinging, reeling in, hanging, and pulling a mob to you. */
public final class NaniteGrappleTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A player in survival with every nanite power, standing here facing south (they don't tick by themselves). */
	private static ServerPlayer host(final GameTestHelper helper, final Vec3 at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "hook" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static void letGoOfKeys() {
		GrappleRules.reelIn = false;
		GrappleRules.letOut = false;
	}

	/** A hold on a block's underside, up here. */
	private static GrappleHold up(final Vec3 at, final long start) {
		return new GrappleHold(at, BlockPos.containing(at.add(0.0, 0.5, 0.0)), Direction.DOWN, start);
	}

	@GameTest(skyAccess = true)
	public void theStrandSwingsYouAndReelsYouIn(final GameTestHelper helper) {
		// (all in one test: the strand's state is your own game's, one at a time)
		letGoOfKeys();
		final Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 40, 1)));
		final ServerPlayer player = host(helper, start);
		player.setOnGround(false);
		final Vec3 spot = start.add(0.0, 12.0, 9.0);
		helper.getLevel().setBlockAndUpdate(BlockPos.containing(spot.add(0.0, 0.5, 0.0)), Blocks.STONE.defaultBlockState());
		final GrappleHold hold = up(spot, 1001L);
		final double reach = start.add(0.0, GrappleRules.HANDS, 0.0).distanceTo(spot);
		final Vec3 forward = new Vec3(0.0, 0.0, 1.0);
		double fastest = 0.0;
		double lowest = start.y;
		double furthest = 0.0;
		double longest = 0.0;
		for (int tick = 0; tick < 60; tick++) {
			final Vec3 motion = GrappleRules.swing(player, hold, forward);
			check(helper, motion != null, "In the air the strand let you fall as usual (tick %s)", tick);
			player.setDeltaMovement(motion);
			player.setPos(player.position().add(motion));
			fastest = Math.max(fastest, motion.length());
			lowest = Math.min(lowest, player.getY());
			furthest = Math.max(furthest, player.getZ() - start.z);
			longest = Math.max(longest, player.position().add(0.0, GrappleRules.HANDS, 0.0).distanceTo(spot));
		}
		check(helper, fastest > 0.5, "It never got you swinging: %s blocks a tick at most", fastest);
		check(helper, lowest < start.y - 1.0, "It didn't swing down");
		check(helper, furthest > 12.0, "It didn't swing you past the spot: %s blocks along", furthest);
		check(helper, longest < reach * 2.0, "The strand stretched to %s from %s", longest, reach);

		// jump reels you in, right up under the spot, and there you hang
		GrappleRules.reelIn = true;
		for (int tick = 0; tick < 100; tick++) {
			final Vec3 motion = GrappleRules.swing(player, hold, Vec3.ZERO);
			player.setDeltaMovement(motion);
			player.setPos(player.position().add(motion));
		}
		letGoOfKeys();
		check(helper, GrappleRules.arrived(player, hold), "Reeled in, but still %s blocks off", GrappleRules.distance(player, hold));
		for (int tick = 0; tick < 40; tick++) {
			final Vec3 motion = GrappleRules.swing(player, hold, Vec3.ZERO);
			player.setDeltaMovement(motion);
			player.setPos(player.position().add(motion));
		}
		final double hang = player.position().add(0.0, GrappleRules.HANDS, 0.0).distanceTo(spot);
		check(helper, hang < 4.0, "It didn't keep hold of you up there: %s blocks of strand", hang);
		// crouch lets out strand
		GrappleRules.letOut = true;
		for (int tick = 0; tick < 40; tick++) {
			final Vec3 motion = GrappleRules.swing(player, hold, Vec3.ZERO);
			player.setDeltaMovement(motion);
			player.setPos(player.position().add(motion));
		}
		letGoOfKeys();
		final double after = player.position().add(0.0, GrappleRules.HANDS, 0.0).distanceTo(spot);
		check(helper, after > hang + 5.0, "Crouch let out only %s blocks", after - hang);
		helper.getLevel().setBlockAndUpdate(BlockPos.containing(spot.add(0.0, 0.5, 0.0)), Blocks.AIR.defaultBlockState());
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void itReachesSixtyFourBlocksAndNoFurther(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 1, 3))));
		final BlockPos near = BlockPos.containing(player.getEyePosition()).above(58);
		final BlockPos far = BlockPos.containing(player.getEyePosition()).above(75);
		helper.getLevel().setBlockAndUpdate(far, Blocks.STONE.defaultBlockState());
		NanoServer.grapple(player, Vec3.atBottomCenterOf(far));
		check(helper, NanoAttachments.get(player).form() == NanoForm.HUMAN, "It grabbed a block 75 blocks up");
		helper.getLevel().setBlockAndUpdate(near, Blocks.STONE.defaultBlockState());
		NanoServer.grapple(player, Vec3.atBottomCenterOf(near));
		check(helper, GrappleRules.grappling(player), "It didn't grab a block 58 blocks up");
		check(helper, NanoAttachments.energy(player) == EnergyRules.MAX - EnergyRules.GRAPPLE, "It cost %s", EnergyRules.MAX - NanoAttachments.energy(player));
		helper.getLevel().setBlockAndUpdate(far, Blocks.AIR.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(near, Blocks.AIR.defaultBlockState());
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void aDoubleClickPullsAMonsterToYou(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 0))));
		final LivingEntity husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(1, 1, 7));
		final float whole = husk.getHealth();
		final Entity aimed = YankRules.aim(player, player.getEyePosition(), husk.getBoundingBox().getCenter().add(0.35, 0.0, 0.0).subtract(player.getEyePosition()).normalize(),
			null, true, true);
		check(helper, aimed == husk, "The arm didn't lock on to the husk near the aim: %s", aimed);
		YankServer.start(player, husk.getId());
		check(helper, YankServer.pulls(player, husk), "The arm didn't take hold of it");
		YankServer.pull(player);
		YankServer.letGo(player); // (a quick double-click: let go of once it's here)
		helper.onEachTick(() -> YankServer.tick(player));
		helper.succeedWhen(() -> {
			check(helper, !YankServer.pulling(player), "Still pulling");
			check(helper, husk.distanceTo(player) < 3.0F, "It let go of the husk %s blocks away", husk.distanceTo(player));
			check(helper, husk.getHealth() < whole, "The hand didn't squeeze it");
			check(helper, husk.isAlive(), "It killed the husk");
		});
	}

	@GameTest(maxTicks = 100)
	public void oneClickHeldHangsYouFromAMob(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 0))));
		final LivingEntity golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(3, 1, 6));
		YankServer.start(player, golem.getId());
		YankServer.hold(player);
		final GrappleHold hold = GrappleRules.hold(player);
		check(helper, hold != null && hold.onMob() && hold.entity() == golem.getId(), "You're not on the golem's strand");
		check(helper, !YankServer.pulling(player), "It's still being pulled too");
		check(helper, GrappleRules.anchor(helper.getLevel(), hold).distanceTo(golem.getBoundingBox().getCenter()) < 0.01, "The strand hangs from somewhere else");
		check(helper, golem.getHealth() == golem.getMaxHealth(), "Holding on hurt it");
		// too heavy to pull, though: the hand lets go again by itself
		final ServerPlayer other = host(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 1, 0))));
		final Vec3 was = golem.position();
		YankServer.start(other, golem.getId());
		YankServer.pull(other);
		helper.onEachTick(() -> YankServer.tick(other));
		helper.succeedWhen(() -> {
			check(helper, !YankServer.pulling(other), "Still holding on to the golem");
			check(helper, golem.position().distanceTo(was) < 0.5, "The golem was moved");
		});
	}

	@GameTest
	public void someonesPetAndATiedMobStayPut(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 0))));
		final ServerPlayer owner = host(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 0))));
		final net.minecraft.world.entity.animal.wolf.Wolf wolf = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(2, 1, 6));
		check(helper, YankRules.grabbable(wolf, player), "A wild wolf can't be pulled");
		wolf.tame(owner);
		check(helper, !YankRules.grabbable(wolf, player), "Someone else's wolf can be pulled");
		check(helper, YankRules.grabbable(wolf, owner), "Your own wolf can't be pulled");
		check(helper, YankRules.holdable(wolf), "Someone's wolf can't hold you");
		helper.succeed();
	}
}
