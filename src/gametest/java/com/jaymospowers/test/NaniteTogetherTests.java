package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.ShareRules;
import com.jaymospowers.power.nanite.server.BoatRide;
import com.jaymospowers.power.nanite.server.ShareServer;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Game tests for nanites with friends: sharing energy, flying together, and who rides in the back of a boat form. */
public final class NaniteTogetherTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Someone in survival, whose powers cost energy (a joined mock player's never do). */
	private static ServerPlayer survivor(final GameTestHelper helper, final double x, final double z, final float energy) {
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Together"));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = helper.absoluteVec(new Vec3(x, 1.0, z));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL));
		NanoAttachments.setEnergy(player, energy);
		return player;
	}

	private static ServerPlayer host(final GameTestHelper helper, final double x, final double z, final NanoForm form, final float energy) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = helper.absoluteVec(new Vec3(x, 1.0, z));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(form));
		NanoAttachments.setEnergy(player, energy);
		return player;
	}

	@GameTest(maxTicks = 80)
	public void energyStreamsToAFriendAndSomeIsLost(final GameTestHelper helper) {
		final ServerPlayer giver = survivor(helper, 3.5, 2.5, 60.0F);
		final ServerPlayer friend = survivor(helper, 3.5, 6.5, 20.0F);
		giver.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, friend.getEyePosition());
		check(helper, ShareRules.target(giver, List.of(giver, friend)) == friend, "it's the friend you're looking at");
		check(helper, ShareServer.start(giver, friend), "it starts");
		check(helper, NanoAttachments.sharing(giver) == friend.getId(), "and everyone can see who to");
		final float[] before = {NanoAttachments.energy(giver), NanoAttachments.energy(friend)};
		helper.runAfterDelay(40, () -> {
			final float out = before[0] - NanoAttachments.energy(giver);
			final float in = NanoAttachments.energy(friend) - before[1];
			check(helper, out > 17.0F && out < 22.0F, "about 10 a second out: %s", out);
			check(helper, in > 13.0F && in < out, "about 8 a second in, the rest lost: %s of %s", in, out);
			ShareServer.toggle(giver);
			check(helper, !ShareServer.sharing(giver) && NanoAttachments.sharing(giver) == 0, "pressed again, it stops");
			NanoAttachments.setEnergy(giver, ShareRules.KEEP);
			check(helper, !ShareServer.start(giver, friend), "you keep your last ten");
			NanoAttachments.setEnergy(giver, 60.0F);
			NanoAttachments.setEnergy(friend, EnergyRules.max(friend));
			check(helper, !ShareServer.start(giver, friend), "a full friend takes none");
			NanoAttachments.set(friend, NanoAttachments.get(friend).withAbsorbed(false));
			check(helper, ShareRules.target(giver, List.of(friend)) == null, "nor does one with no nanites");
			giver.discard();
			friend.discard();
			helper.succeed();
		});
	}

	@GameTest
	public void flyingBesideAFriendWhoFlies(final GameTestHelper helper) {
		final ServerPlayer flier = host(helper, 2.5, 2.5, NanoForm.THRUST, 60.0F);
		final ServerPlayer friend = host(helper, 5.5, 2.5, NanoForm.SWARM, 60.0F);
		check(helper, ShareRules.flocking(flier, List.of(flier, friend)), "beside a friend who's flying");
		NanoAttachments.set(friend, NanoAttachments.get(friend).withForm(NanoForm.HUMAN));
		check(helper, !ShareRules.flocking(flier, List.of(flier, friend)), "not one on foot");
		NanoAttachments.set(friend, NanoAttachments.get(friend).withForm(NanoForm.GLIDER));
		check(helper, ShareRules.flocking(flier, List.of(flier, friend)), "a glider counts");
		friend.snapTo(flier.getX() + 6.5, flier.getY(), flier.getZ());
		check(helper, !ShareRules.flocking(flier, List.of(flier, friend)), "not past six blocks");
		flier.discard();
		friend.discard();
		helper.succeed();
	}

	@GameTest
	public void aFriendOrAPetRidesInTheBoat(final GameTestHelper helper) {
		final ServerPlayer boat = host(helper, 3.5, 3.5, NanoForm.BOAT, 60.0F);
		final ServerPlayer friend = host(helper, 5.5, 3.5, NanoForm.HUMAN, 60.0F);
		final TamableAnimal dog = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(3, 1, 5));
		check(helper, BoatRide.takeAboard(boat) == null, "a wild wolf doesn't climb in");
		dog.tame(boat);
		dog.setOrderedToSit(true);
		check(helper, BoatRide.takeAboard(boat) == null, "nor one told to sit");
		dog.setOrderedToSit(false);
		final Mob aboard = BoatRide.takeAboard(boat);
		check(helper, aboard == dog && dog.getVehicle() == boat, "your dog does");
		boat.positionRider(dog);
		check(helper, dog.position().distanceTo(boat.position()) < 1.0 && dog.getY() < boat.getY() + 0.9, "in the back, not on your head: %s", dog.position().subtract(boat.position()));
		check(helper, BoatRide.canBoard(friend, boat), "a friend may have the seat");
		dog.stopRiding();
		check(helper, friend.startRiding(boat, true, true), "and climbs in");
		check(helper, BoatRide.takeAboard(boat) == null && !BoatRide.canBoard(friend, boat), "one at a time");
		friend.stopRiding();
		NanoAttachments.set(boat, NanoAttachments.get(boat).withForm(NanoForm.HUMAN));
		check(helper, !BoatRide.canBoard(friend, boat), "and nobody climbs on you out of it");
		for (net.minecraft.world.entity.Entity gone : List.of(boat, friend, dog)) {
			gone.discard();
		}
		helper.succeed();
	}
}
