package com.jaymospowers.core.wounds;

import com.jaymospowers.fight.MonsterBlowTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** Health and golden hearts stay numbers, and a body saved with either as none is mended as it's read. */
public final class NumberedHealthTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** After hearts that were no number, a small blow is a small blow. */
	private static void struck(GameTestHelper helper, LivingEntity body) {
		body.setHealth(body.getMaxHealth());
		float full = body.getHealth();
		body.setAbsorptionAmount(Float.NaN);
		check(helper, body.getAbsorptionAmount() == 0.0F, "%s has %s golden hearts", body, body.getAbsorptionAmount());
		body.damageCooldownTime = 0;
		body.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 2.0F);
		check(helper, body.isAlive() && body.getHealth() > full - 4.0F && body.getHealth() <= full, "a small blow left %s at %s of %s", body, body.getHealth(), full);
		float now = body.getHealth();
		body.setHealth(Float.NaN);
		check(helper, body.getHealth() == now, "%s has health %s, not %s", body, body.getHealth(), now);
	}

	@GameTest
	public void aSmallBlowStaysSmall(GameTestHelper helper) {
		struck(helper, helper.spawn(EntityTypes.COW, new Vec3(2.5, 1.0, 2.5), EntitySpawnReason.MOB_SUMMONED));
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(5.5, 1.0, 5.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		try {
			struck(helper, player);
		} finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void aBrokenSaveIsMended(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityTypes.COW, new Vec3(2.5, 1.0, 2.5), EntitySpawnReason.MOB_SUMMONED);
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		cow.saveWithoutId(out);
		CompoundTag saved = out.buildResult();
		saved.putFloat("Health", Float.NaN);
		saved.putFloat("AbsorptionAmount", Float.NaN);
		cow.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved));
		check(helper, cow.getHealth() > 0.0F && cow.getHealth() <= cow.getMaxHealth(), "read back with health %s", cow.getHealth());
		check(helper, cow.getAbsorptionAmount() == 0.0F, "read back with %s golden hearts", cow.getAbsorptionAmount());
		helper.succeed();
	}
}
