package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.beasts.ActingMonster;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** The Pyre Keeper ({@link PyreKeeper}): where and when it gets up, its blows, its fire and its leap. */
public final class PyreKeeperTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(GameTestHelper helper, int size) {
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static LivingEntity dummy(GameTestHelper helper, Vec3 at) {
		LivingEntity body = helper.spawn(EntityTypes.IRON_GOLEM, at, EntitySpawnReason.MOB_SUMMONED);
		((net.minecraft.world.entity.Mob)body).setNoAi(true);
		return body;
	}

	/** Only in the dark of the moon, on open ground of the place, and one at a time. */
	@GameTest(skyAccess = true, environment = "jaymoskingdoms-test:castles")
	public void itRisesInTheDarkOfTheMoon(GameTestHelper helper) {
		for (int phase = 0; phase < 8; phase++) {
			check(helper, (NightThings.PYRE_CHANCE[phase] > 0.0F) == (phase >= 3 && phase <= 5), "phase %s", phase);
		}
		var structures = helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
		for (String place : NightThings.PYRES) {
			check(helper, structures.getValue(com.jaymoskingdoms.JaymosKingdoms.id(place)) != null, "%s is a place", place);
		}
		floor(helper, 8);
		BlockPos a = helper.absolutePos(new BlockPos(1, 0, 1)), b = helper.absolutePos(new BlockPos(6, 6, 6));
		BoundingBox box = BoundingBox.fromCorners(a, b);
		PyreKeeper keeper = NightThings.riseAt(helper.getLevel(), box, helper.getLevel().getRandom());
		check(helper, keeper != null, "it gets up");
		check(helper, NightThings.riseAt(helper.getLevel(), box, helper.getLevel().getRandom()) == null, "and no second one");
		keeper.discard();
		helper.succeed();
	}

	/** Each of its moves reaches someone before it at the ticks it says; the ones with fire burn. */
	@GameTest(maxTicks = 500, skyAccess = true)
	public void everyMoveLands(GameTestHelper helper) {
		floor(helper, 8);
		PyreKeeper keeper = helper.spawn(NightThings.PYRE_KEEPER, new Vec3(4.5, 1, 1.5), EntitySpawnReason.MOB_SUMMONED);
		LivingEntity body = dummy(helper, new Vec3(4.5, 1, 4.3));
		// (where they are meant to be: whoever comes in on what looks like a roof is put down beside it)
		Vec3 home = helper.absoluteVec(new Vec3(4.5, 1, 1.5)), there = helper.absoluteVec(new Vec3(4.5, 1, 4.3));
		keeper.removeFreeWill();
		var moves = PyreKeeper.Move.values();
		int[] at = {0, 0}, landed = {0};
		boolean[] burnt = {false};
		helper.onEachTick(() -> {
			if (at[0] >= moves.length) {
				return;
			}
			// (it is day here, and it looks for the morning every so many ticks: never one of those)
			keeper.tickCount = 1;
			PyreKeeper.Move move = moves[at[0]];
			if (at[1] == 0) {
				keeper.snapTo(home.x, home.y, home.z, 0.0F, 0.0F);
				keeper.act(move.clip, move.ticks);
				body.clearFire();
				landed[0] = 0;
				burnt[0] = false;
			}
			body.snapTo(there.x, there.y, there.z);
			body.setDeltaMovement(Vec3.ZERO);
			keeper.setTarget(body);
			if (body.getHealth() < body.getMaxHealth()) {
				landed[0]++;
				burnt[0] |= body.isOnFire();
				body.setHealth(body.getMaxHealth());
				body.damageCooldownTime = 0;
			}
			if (++at[1] > move.ticks + 3) {
				check(helper, landed[0] >= move.hits.length, "%s lands %s times, not %s", move, move.hits.length, landed[0]);
				check(helper, burnt[0] == move.fire, "%s burns: %s", move, burnt[0]);
				check(helper, !keeper.entityTags().contains(com.jaymoskingdoms.fight.tactics.MobCombat.UNPARRYABLE_TAG), "%s leaves no red mark", move);
				body.clearFire();
				at[0]++;
				at[1] = 0;
			}
		});
		helper.succeedWhen(() -> {
			check(helper, at[0] >= moves.length, "all its moves");
			keeper.discard();
			body.discard();
		});
	}

	/** It leaps at someone out of reach, comes down on them, and has its weight back after. */
	@GameTest(maxTicks = 300, skyAccess = true)
	public void itLeapsAtOneWhoKeepsAway(GameTestHelper helper) {
		floor(helper, 8);
		PyreKeeper keeper = helper.spawn(NightThings.PYRE_KEEPER, new Vec3(1.0, 1, 1.0), EntitySpawnReason.MOB_SUMMONED);
		LivingEntity body = dummy(helper, new Vec3(7.0, 1, 7.0));
		keeper.removeFreeWill();
		Vec3 there = helper.absoluteVec(new Vec3(7.0, 1, 7.0)), home = helper.absoluteVec(new Vec3(1.0, 1, 1.0));
		keeper.snapTo(home.x, home.y, home.z, 0.0F, 0.0F);
		body.snapTo(there.x, there.y, there.z);
		Set<String> did = new HashSet<>();
		double[] high = {0.0};
		boolean[] hit = {false};
		keeper.setTarget(body);
		helper.runAfterDelay(1, () -> keeper.act("leap", 60));
		helper.onEachTick(() -> {
			keeper.setTarget(body);
			String blow = ((ActingMonster)keeper).blow();
			if (blow != null) {
				did.add(blow.substring(0, blow.indexOf('@')));
			}
			high[0] = Math.max(high[0], keeper.getY() - home.y);
			if (!hit[0]) {
				body.snapTo(there.x, there.y, there.z);
				hit[0] = body.getHealth() < body.getMaxHealth();
			}
		});
		helper.succeedWhen(() -> {
			check(helper, hit[0], "it lands on them (%s, %s up, %s off)", did, high[0], keeper.position().distanceTo(there));
			check(helper, high[0] > 3.0, "over a height: %s", high[0]);
			check(helper, keeper.position().distanceTo(there) < 4.0, "where they stood: %s", keeper.position().distanceTo(there));
			check(helper, !keeper.isNoGravity(), "and it has its weight back");
			keeper.discard();
			body.discard();
		});
	}
}
