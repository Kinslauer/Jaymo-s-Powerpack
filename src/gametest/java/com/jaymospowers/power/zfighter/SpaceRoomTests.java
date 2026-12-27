package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.wet.Charred;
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

	@GameTest
	public void clothesCharAndWash(final GameTestHelper helper) {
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
		helper.assertTrue(Charred.of(body) == 0 && Charred.of(chest) == 0, "a good wash should");
		helper.succeed();
	}
}
