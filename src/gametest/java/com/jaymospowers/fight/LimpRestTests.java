package com.jaymospowers.fight;

import com.jaymoskitchen.ragdoll.MobRagdolls;
import com.jaymospowers.power.web.KitchenCompat;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A mob knocked limp comes to rest and lies still, and a blow still moves it from there. */
public final class LimpRestTests {
	/** Thrown down, it has long come to rest by then, and is watched for this long after. */
	private static final int RESTS_BY = 140, WATCHED = 120;

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/**
	 * The game drops a mob's speed once it is too small to keep, every tick; taken for a shove, that kept four in five limp
	 * bodies awake and creeping for as long as they lay. Three husks, each thrown its own way: one alone may lie still by luck.
	 */
	@GameTest(maxTicks = RESTS_BY + WATCHED + 40)
	public void aLimpMobLiesStillTillItIsStruck(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
			helper.setBlock(pos, Blocks.STONE);
		}
		double[][] thrown = {{0.08, 0.2, 0.03}, {-0.05, 0.25, 0.06}, {0.02, 0.15, -0.09}};
		Mob[] husks = new Mob[thrown.length];
		Vec3[] lay = new Vec3[thrown.length];
		for (int i = 0; i < husks.length; i++) {
			Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(1.5 + 2.5 * i, 1.0, 1.5 + 2.5 * i), EntitySpawnReason.MOB_SUMMONED);
			husk.setBaby(false);
			husk.setPersistenceRequired();
			husks[i] = husk;
			check(helper, MobRagdolls.thrown(husk, thrown[i][0], thrown[i][1], thrown[i][2]), "thrown limp");
			// (or it would get up)
			check(helper, KitchenCompat.keepLimp(husk, true), "kept down");
		}
		helper.runAfterDelay(RESTS_BY, () -> {
			for (int i = 0; i < husks.length; i++) {
				lay[i] = husks[i].position();
			}
		});
		helper.runAfterDelay(RESTS_BY + WATCHED, () -> {
			for (int i = 0; i < husks.length; i++) {
				check(helper, MobRagdolls.isLimp(husks[i]), "still limp");
				double crept = husks[i].position().distanceTo(lay[i]);
				check(helper, crept < 0.01, "lay still, but crept %s blocks", crept);
				// a blow straight along one axis, the others left at nothing
				husks[i].setDeltaMovement(0.0, 0.0, i == 0 ? 0.4 : -0.4);
			}
		});
		helper.runAfterDelay(RESTS_BY + WATCHED + 15, () -> {
			for (int i = 0; i < husks.length; i++) {
				double went = husks[i].position().distanceTo(lay[i]);
				check(helper, went > 0.1, "struck where it lay, went only %s blocks", went);
			}
			for (Mob husk : husks) {
				husk.discard();
			}
			helper.succeed();
		});
	}
}
