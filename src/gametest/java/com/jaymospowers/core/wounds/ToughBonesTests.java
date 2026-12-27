package com.jaymospowers.core.wounds;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Bones that break and mend take more to break again ({@link ToughBones}), up to five times over. */
public final class ToughBonesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static float pool(final Mob body, final BodyPart part) {
		final BodyPlan plan = BodyPlan.of(body);
		return Wounds.cap(body, plan, plan.index(part));
	}

	/** {@code part} broken, set and healed again. */
	private static void mend(final GameTestHelper helper, final Mob body, final BodyPart part) {
		check(helper, Wounds.breakPart(body, part, null), "%s should break", part);
		Breaks.setPart(body, part);
		body.setHealth(body.getMaxHealth());
		Wounds.healPart(body, part, 1000.0F);
		Breaks.refresh(body);
		check(helper, !Breaks.isBroken(body, part), "%s should have mended", part);
	}

	@GameTest
	public void aMendedBoneIsHarderToBreak(final GameTestHelper helper) {
		final Mob body = helper.spawn(EntityTypes.HUSK, new Vec3(1.5, 1.0, 1.5), EntitySpawnReason.MOB_SUMMONED);
		body.setBaby(false);
		body.setNoAi(true);
		final float arm = pool(body, BodyPart.LEFT_ARM), other = pool(body, BodyPart.RIGHT_ARM);
		mend(helper, body, BodyPart.LEFT_ARM);
		check(helper, ToughBones.mended(body, BodyPart.LEFT_ARM) == 1, "that's once");
		check(helper, Math.abs(pool(body, BodyPart.LEFT_ARM) - arm * 1.1F) < 0.01F, "a tenth more: %s of %s", pool(body, BodyPart.LEFT_ARM), arm);
		check(helper, pool(body, BodyPart.RIGHT_ARM) == other, "and only that arm");
		for (int i = 0; i < 6; i++) {
			mend(helper, body, BodyPart.LEFT_ARM);
		}
		check(helper, ToughBones.mended(body, BodyPart.LEFT_ARM) == ToughBones.MOST, "five times at the most, not %s", ToughBones.mended(body, BodyPart.LEFT_ARM));
		check(helper, Math.abs(pool(body, BodyPart.LEFT_ARM) - arm * 1.5F) < 0.01F, "half as much again");
		mend(helper, body, BodyPart.LEFT_FOOT);
		check(helper, ToughBones.mended(body, BodyPart.LEFT_FOOT) == 0, "a sprain teaches a foot nothing");
		Breaks.regrown(body, com.jaymospowers.core.Dismember.LEFT_ARM);
		check(helper, ToughBones.mended(body, BodyPart.LEFT_ARM) == 0, "an arm grown back never broke");
		body.discard();
		helper.succeed();
	}
}
