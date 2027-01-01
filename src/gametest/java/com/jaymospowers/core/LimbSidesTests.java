package com.jaymospowers.core;

import java.lang.reflect.Method;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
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

	/**
	 * Kitchen's own severing (what Vanilla+ plays with, without Powers) goes by the same sides: a look at an arm or leg takes
	 * that one, and it comes off where it was, whichever way the body faces and from in front or behind. (Asked by name: the
	 * Kitchen jar this is compiled against may be older than the one it runs with.)
	 */
	@GameTest
	public void kitchensBladesTakeTheLimbLookedAt(final GameTestHelper helper) throws ReflectiveOperationException {
		final Method aimed = Class.forName("com.jaymoskitchen.pw.core.Dismember").getMethod("aimedPart", LivingEntity.class, LivingEntity.class);
		final Method off = Class.forName("com.jaymoskitchen.pw.core.Severing").getDeclaredMethod("where", LivingEntity.class, int.class);
		off.setAccessible(true);
		final Husk body = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		body.setNoAi(true);
		body.setBaby(false);
		final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		for (int turn = 0; turn < 360; turn += 90) {
			body.setYRot(turn);
			body.yBodyRot = turn;
			final Vec3 right = Vec3.directionFromRotation(0.0F, turn + 90.0F), ahead = Vec3.directionFromRotation(0.0F, turn);
			for (final int part : new int[] {Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG}) {
				final double side = (part & (Dismember.RIGHT_ARM | Dismember.RIGHT_LEG)) != 0 ? 0.2 : -0.2;
				final double up = body.getBbHeight() * ((part & Dismember.ARMS) != 0 ? 0.6 : 0.2);
				final Vec3 at = body.position().add(right.scale(side)).add(0.0, up, 0.0);
				for (final double from : new double[] {2.0, -2.0}) {
					player.setPos(at.add(ahead.scale(from)).subtract(0.0, player.getEyeHeight(), 0.0));
					player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
					final int took = (int)aimed.invoke(null, player, body);
					if (took != part) {
						throw helper.assertionException("facing %s, from %s: a look at part %s took %s", turn, from, part, took);
					}
				}
				final Vec3 stump = (Vec3)off.invoke(null, body, part);
				if (stump.subtract(body.position()).dot(right) * side <= 0.0) {
					throw helper.assertionException("facing %s: part %s came off the other side", turn, part);
				}
			}
		}
		helper.succeed();
	}
}
