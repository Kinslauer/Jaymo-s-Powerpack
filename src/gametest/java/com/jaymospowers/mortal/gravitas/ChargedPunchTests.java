package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.fight.Unparryable;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Solmeri's charged punch ({@link ChargedPunch}), thrown by a husk: a tap, half drawn, full, each way of standing, and knocked loose. */
public final class ChargedPunchTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Mob husk(final GameTestHelper helper, final double z, final float yaw) {
		final Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		husk.setBaby(false);
		// (no mind, but a body: one with no AI at all wouldn't fly)
		husk.removeFreeWill();
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		husk.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
		husk.setHealth(1000.0F);
		husk.setYRot(yaw);
		husk.setYHeadRot(yaw);
		husk.setXRot(0.0F);
		husk.setOnGround(true);
		return husk;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
			}
		}
	}

	private static float lost(final Mob mob) {
		return mob.getMaxHealth() - mob.getHealth();
	}

	@GameTest(maxTicks = 80)
	public void aTapThrowsNothingAndAHoldDoes(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		check(helper, ChargedPunch.start(helper.getLevel(), user, 1.0F), "the arm should go back");
		check(helper, ChargedPunch.winding(user) && user.hasAttached(ChargedPunch.WIND), "and everyone should see it");
		helper.runAfterDelay(2, () -> {
			check(helper, !ChargedPunch.release(helper.getLevel(), user), "let go at once it's a tap");
			check(helper, !ChargedPunch.winding(user) && !user.hasAttached(ChargedPunch.WIND), "with the arm down again");
			check(helper, ChargedPunch.start(helper.getLevel(), user, 1.0F), "and back it goes");
		});
		helper.runAfterDelay(12, () -> check(helper, ChargedPunch.release(helper.getLevel(), user), "half drawn it goes"));
		// (as it lands: a few ticks on, whatever they fly into hurts them too)
		helper.runAfterDelay(12 + ChargedPunch.HIT + 1, () -> check(helper, Math.abs(lost(foe) - GravitasActs.BASE * ChargedPunch.HALF_HARM) < 1.0F, "half drawn it's as hard as Sonic Punch, not %s", lost(foe)));
		helper.runAfterDelay(20, () -> {
			check(helper, !user.entityTags().contains(Unparryable.VIOLET), "its mark is gone after");
		});
		helper.runAfterDelay(40, () -> {
			check(helper, !user.hasAttached(ChargedPunch.WIND), "and it's over");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 90)
	public void fullItIsTwiceAsHardAndHoldsForABeat(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		final Vec3[] at = new Vec3[1];
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> {
			at[0] = foe.position();
			check(helper, ChargedPunch.release(helper.getLevel(), user), "full it goes");
		});
		helper.runAfterDelay(ChargedPunch.FULL + 2 + ChargedPunch.THROUGH - 1, () -> {
			check(helper, Math.abs(lost(foe) - GravitasActs.BASE * ChargedPunch.FULL_HARM) < 1.0F, "a full one takes %s", lost(foe));
			check(helper, foe.position().distanceTo(at[0]) < 1.2, "the fist holds them for a beat: they are %s off", foe.position().distanceTo(at[0]));
		});
		helper.runAfterDelay(ChargedPunch.FULL + 24, () -> {
			check(helper, foe.getZ() - at[0].z > 2.0, "then they fly: only %s off", foe.getZ() - at[0].z);
			foe.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 90)
	public void crouchedItSendsThemUp(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 4.0, 180.0F);
		user.setShiftKeyDown(true);
		check(helper, ChargedPunch.take(user) == ChargedPunch.RISING, "crouched it's the rising one, not %s", ChargedPunch.take(user));
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		final double low = foe.getY();
		final double[] top = {low};
		helper.onEachTick(() -> top[0] = Math.max(top[0], foe.getY()));
		helper.runAfterDelay(ChargedPunch.FULL + 2, () -> ChargedPunch.release(helper.getLevel(), user));
		helper.runAfterDelay(ChargedPunch.FULL + 30, () -> {
			check(helper, top[0] - low > 2.0, "they only went up %s", top[0] - low);
			foe.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void aHardBlowKnocksItLoose(final GameTestHelper helper) {
		floor(helper);
		final Mob user = husk(helper, 2.0, 0.0F), foe = husk(helper, 6.0, 180.0F);
		ChargedPunch.start(helper.getLevel(), user, 1.0F);
		helper.runAfterDelay(8, () -> {
			user.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 2.0F);
			check(helper, ChargedPunch.winding(user), "a light blow doesn't");
			user.damageCooldownTime = 0;
			user.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 9.0F);
			check(helper, !ChargedPunch.winding(user) && !user.hasAttached(ChargedPunch.WIND), "a hard one does");
			check(helper, GravitasActs.waiting(user, GravitasMove.SONIC_PUNCH) > 0L, "and its wait is spent");
			helper.succeed();
		});
	}
}
