package com.jaymospowers.core;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.phys.Vec3;

/** A body's right is its right wherever it's asked: the limb hitboxes and the places limbs come off agree. */
public final class LimbSidesTests {
	@GameTest
	public void aLimbComesOffItsOwnSide(final GameTestHelper helper) {
		final Husk body = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		body.setNoAi(true);
		body.setBaby(false);
		body.setYRot(0.0F);
		body.yBodyRot = 0.0F;
		int looked = 0;
		for (final LimbBoxes.Box box : LimbBoxes.of(body)) {
			if ((box.part() & (Dismember.ARMS | Dismember.LEGS)) != 0) {
				final double stump = Dismember.stump(body, box.part()).x - body.getX(), limb = box.center().x - body.getX();
				if (stump * limb <= 0.0) {
					throw helper.assertionException("part %s is at %s but comes off at %s", box.part(), limb, stump);
				}
				looked++;
			}
		}
		if (looked != 4) {
			throw helper.assertionException("both arms and both legs weren't looked at: %s", looked);
		}
		helper.succeed();
	}
}
