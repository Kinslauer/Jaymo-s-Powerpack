package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.wet.Charred;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeDesign;
import com.jaymospowers.costume.CostumeWear;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerPlayer;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** The worlds of deep space never touch, whatever the day, and clothes burnt by speed. */
public final class SpaceRoomTests {
	/** Home's clock is run on by this much a step, for this many steps: many times round for the slowest world. */
	private static final long STEP = 1733L;
	private static final int STEPS = 60000;
	/** The least room (blocks) between any two worlds' faces. */
	private static final double ROOM = 40.0;

	@GameTest(maxTicks = 400)
	public void worldsNeverTouch(final GameTestHelper helper) {
		final int first = SpaceFlight.HOME, count = ZFighterSpace.DESTS.length - first;
		final Vec3[] at = new Vec3[count];
		for (int step = 0; step < STEPS; step++) {
			final long time = step * STEP;
			for (int i = 0; i < count; i++) {
				at[i] = SpaceFlight.centre(first + i, time);
			}
			for (int i = 0; i < count; i++) {
				if (at[i] == null) {
					continue;
				}
				final double size = SpaceFlight.size(first + i);
				if (at[i].distanceTo(SpaceFlight.SUN) - size < SpaceFlight.SUN_HEAT) {
					throw helper.assertionException("world %s is in the sun's heat at %s", first + i, time);
				}
				for (int j = i + 1; j < count; j++) {
					if (at[j] != null && at[i].distanceTo(at[j]) - size - SpaceFlight.size(first + j) < ROOM) {
						throw helper.assertionException("worlds %s and %s are too near each other at %s: %s and %s", first + i, first + j, time, at[i], at[j]);
					}
				}
			}
		}
		helper.succeed();
	}

	/** A world coming in on another passes clear of all the rest, whatever way it comes. */
	@GameTest
	public void aFallingWorldPassesTheRest(final GameTestHelper helper) {
		for (int target = SpaceFlight.HOME; target < ZFighterSpace.DESTS.length; target++) {
			if (SpaceFlight.centre(target) == null) {
				continue;
			}
			for (double turn = -0.7; turn <= 0.7; turn += 0.35) {
				for (double gap = 0.0; gap <= Incursion.FAR; gap += 100.0) {
					final Incursion.State state = new Incursion.State(target, 0, gap, turn, 0.0F, 0.0F);
					final Vec3 centre = Incursion.centre(state);
					for (int other = SpaceFlight.HOME; other < ZFighterSpace.DESTS.length; other++) {
						final Vec3 at = other == target ? null : SpaceFlight.centre(other);
						if (at != null && at.distanceTo(centre) < SpaceFlight.size(other) + state.radius()) {
							throw helper.assertionException("falling on %s, %s off, it cuts into world %s", target, gap, other);
						}
					}
				}
			}
		}
		helper.succeed();
	}

	private static double apart(final Vec3 a, final Vec3 b) {
		return Math.toDegrees(Math.acos(Math.clamp(a.normalize().dot(b.normalize()), -1.0, 1.0)));
	}

	/** Your view turns with you out of a world and back into it: whatever you look at, you still look at. */
	@GameTest
	public void yourViewTurnsAtACrossing(final GameTestHelper helper) {
		for (int x = -3000; x <= 3000; x += 750) {
			for (int z = -3000; z <= 3000; z += 750) {
				final Vec3[] axes = SpaceView.axes(SpaceFlight.homeFacing(x, z));
				for (int yaw = -180; yaw < 180; yaw += 30) {
					for (int pitch = -90; pitch <= 90; pitch += 15) {
						final Vec3 look = Vec3.directionFromRotation(pitch, yaw);
						final float[] out = SpaceView.lookOut(yaw, pitch, axes), back = SpaceView.lookIn(out[0], out[1], axes);
						final double left = apart(Vec3.directionFromRotation(out[1], out[0]), SpaceView.out(look, axes));
						final double came = apart(Vec3.directionFromRotation(back[1], back[0]), look);
						if (left > 0.2 || came > 0.2) {
							throw helper.assertionException("over %s, %s looking %s, %s the view should turn with you: %s degrees off going out, %s coming back", x, z, yaw, pitch, left, came);
						}
					}
				}
			}
		}
		helper.succeed();
	}

	/** Whatever you fly up at out of home's sky is ahead of you in deep space, and home isn't in the way of it. */
	@GameTest
	public void whatYouFlyAtStaysAhead(final GameTestHelper helper) {
		final java.util.Map<Vec3, Double> sky = new java.util.HashMap<>();
		sky.put(SpaceFlight.SUN, SpaceFlight.SUN_SEEN);
		for (final int world : new int[] {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA}) {
			sky.put(SpaceFlight.planet(world), SpaceFlight.radius(world));
		}
		for (double turn = -0.7; turn <= 0.7; turn += 0.35) {
			for (double gap = 0.0; gap <= Incursion.FAR; gap += 100.0) {
				final Incursion.State state = new Incursion.State(SpaceFlight.HOME, 0, gap, turn, 0.0F, 0.0F);
				sky.put(Incursion.centre(state), state.radius());
			}
		}
		for (final java.util.Map.Entry<Vec3, Double> each : sky.entrySet()) {
			final Vec3 centre = each.getKey();
			final double radius = each.getValue();
			for (int x = -9000; x <= 9000; x += 1500) {
				for (int z = -9000; z <= 9000; z += 1500) {
					final Vec3 facing = SpaceView.facing(x, z, centre, radius), from = SpaceView.off(facing);
					final float[] look = SpaceView.at(SpaceView.seen(x, z, centre, radius)), out = SpaceView.lookOut(look[0], look[1], SpaceView.axes(facing));
					final double off = apart(Vec3.directionFromRotation(out[1], out[0]), centre.subtract(from));
					if (off > 0.2) {
						throw helper.assertionException("from over %s, %s what's at %s should be dead ahead, is %s degrees off", x, z, centre, off);
					}
					// (home's edge, from just off it)
					final double edge = Math.toDegrees(Math.asin(SpaceFlight.HOME_RADIUS / from.distanceTo(SpaceFlight.homeCentre())));
					if (apart(centre.subtract(from), facing.scale(-1.0)) < edge) {
						throw helper.assertionException("from over %s, %s what's at %s is behind home", x, z, centre);
					}
				}
			}
		}
		helper.succeed();
	}

	/** Once the lands have joined home is a fifth wider out there, and there's still room between it and the moon. */
	@GameTest
	public void joinedHomeIsWiderAndClearOfTheMoon(final GameTestHelper helper) {
		final double old = SpaceFlight.homeRadius(false), wide = SpaceFlight.homeRadius(true);
		helper.assertTrue(old == SpaceFlight.HOME_RADIUS && Math.abs(wide / old - 1.2) < 1.0E-6, "it should be a fifth wider once they've joined, and only then");
		for (long time = 0L; time < 24000L * 60L; time += 3000L) {
			final double room = SpaceFlight.planet(ZFighterSpace.MOON, time).distanceTo(SpaceFlight.homeCentre(time)) - wide - SpaceFlight.radius(ZFighterSpace.MOON);
			if (room < 2.0 * SpaceFlight.EXIT_OFF) {
				throw helper.assertionException("at %s there's only %s between home and the moon", time, room);
			}
		}
		helper.succeed();
	}

	/** A world falling on home hangs in deep space where home's sky has shown it all along. */
	@GameTest
	public void aFallingWorldHangsWhereTheSkyHasIt(final GameTestHelper helper) {
		for (double turn = -0.7; turn <= 0.7; turn += 0.35) {
			for (double gap = 0.0; gap <= Incursion.FAR; gap += 50.0) {
				final Incursion.State state = new Incursion.State(SpaceFlight.HOME, 0, gap, turn, 0.0F, 0.0F);
				final double off = apart(SpaceView.seen(0.0, 0.0, Incursion.centre(state), state.radius()), Incursion.sky(state));
				if (off > 1.0) {
					throw helper.assertionException("%s off and turned %s it should be where the sky has it, is %s degrees away", gap, turn, off);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void clothesCharTillMended(final GameTestHelper helper) {
		final LivingEntity body = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, 1, 2, 1);
		body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
		body.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
		Charred.singe(body, 30);
		Charred.singe(body, 30);
		final ItemStack chest = body.getItemBySlot(EquipmentSlot.CHEST);
		helper.assertTrue(Charred.of(body) == 60 && Charred.of(chest) == 60, "clothes and leather should char the longer it lasts");
		helper.assertTrue(Charred.of(body.getItemBySlot(EquipmentSlot.HEAD)) == 0, "netherite shouldn't char");
		Charred.singe(body, 90);
		helper.assertTrue(Charred.of(body) == Charred.MAX, "burnt black should be the most");
		com.jaymospowers.core.wet.ArmourGrime.washAll(body, 3);
		helper.assertTrue(Charred.of(body) == Charred.MAX, "rain shouldn't take it off");
		com.jaymospowers.core.wet.ArmourGrime.washAll(body, Charred.MAX);
		helper.assertTrue(Charred.of(chest) == 0, "a good wash should take it off armour");
		helper.assertTrue(Charred.of(body) == Charred.MAX, "but burnt cloth should stay burnt");
		Charred.renew(body);
		helper.assertTrue(Charred.of(body) == 0, "till it's new");
		helper.succeed();
	}

	@GameTest
	public void aTailorMendsWhatBurnt(final GameTestHelper helper) {
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "burnt"));
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
		helper.assertTrue(Charred.mending(player) == 0 && !Charred.mend(player), "whole clothes should need nothing");
		int last = 0;
		for (int burn = 0; burn < Charred.MAX; burn += 4) {
			Charred.singe(player, 4);
			final int now = Charred.mending(player);
			helper.assertTrue(now >= last && now <= 3 && now > 0, "it should cost more the worse it is: " + now + " after " + last);
			last = now;
		}
		helper.assertTrue(last == 3, "burnt black should be the worst: " + last);
		helper.assertTrue(Charred.mend(player), "a tailor should mend it");
		helper.assertTrue(Charred.mending(player) == 0 && Charred.of(player) == 0 && Charred.of(player.getItemBySlot(EquipmentSlot.CHEST)) == 0, "all of it");

		// a costume over them burns in their place, carries it, and is mended the same
		player.setAttached(Costume.WORN, CostumeDesign.DEFAULT);
		Charred.singe(player, 50);
		final CostumeDesign worn = Costume.worn(player);
		helper.assertTrue(worn.burnt() == 50 && Charred.of(player) == 0, "the costume should take it, not what's under it");
		helper.assertTrue(CostumeWear.tears(player) == 2, "a charred costume should be two stages of mending: " + CostumeWear.tears(player));
		final var json = CostumeDesign.CODEC.encodeStart(JsonOps.INSTANCE, worn).getOrThrow();
		helper.assertTrue(CostumeDesign.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().equals(worn), "it should be saved with it");
		helper.assertTrue(worn.fresh().burnt() == 0, "one newly sewn to its design should be clean");
		helper.assertTrue(Charred.mend(player) && Costume.worn(player).burnt() == 0 && Charred.mending(player) == 0, "and a tailor should mend it");
		player.removeAttached(Costume.WORN);
		helper.succeed();
	}
}
