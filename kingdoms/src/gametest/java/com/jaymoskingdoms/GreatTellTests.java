package com.jaymoskingdoms;

import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.wild.Wild;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.phys.Vec3;

/** Game tests for a great creature's red star: before its foe's eyes and clear of its body, which would hide it. */
public final class GreatTellTests {
	private static void stands(GameTestHelper helper, EntityType<? extends Mob> type, Vec3 from) {
		IronGolem foe = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(4, 1, 4));
		Mob beast = type.create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		try {
			foe.setNoAi(true);
			// (placed by hand, and the beast never added to the world: only where the two stand matters)
			Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
			foe.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			beast.snapTo(at.x + from.x, at.y + from.y, at.z + from.z, 0.0F, 0.0F);
			Vec3 star = PowersCompat.greatTellAt(beast, foe);
			String what = type.toShortString() + " at " + from + ": its star " + star.subtract(foe.getEyePosition()) + " from its foe's eyes";
			helper.assertTrue(star.distanceTo(foe.getEyePosition()) <= 2.01, what + " is too far off");
			helper.assertTrue(star.distanceTo(foe.getEyePosition()) >= 0.59, what + " is in its foe's face");
			helper.assertFalse(beast.getBoundingBox().contains(star), what + " is inside its body");
		} finally {
			foe.discard();
			beast.discard();
		}
	}

	@GameTest
	public void theWormsStarIsClearOfIt(GameTestHelper helper) {
		stands(helper, Beasts.SAND_WORM, new Vec3(7.0, 0.0, 0.0));
		stands(helper, Beasts.SAND_WORM, new Vec3(0.0, 0.0, -3.0));
		helper.succeed();
	}

	@GameTest
	public void theWreckThingsStarIsOverTheWater(GameTestHelper helper) {
		stands(helper, Beasts.WRECK_THING, new Vec3(0.0, -5.0, 0.0));
		stands(helper, Beasts.WRECK_THING, new Vec3(2.0, -8.0, 2.0));
		helper.succeed();
	}

	@GameTest
	public void theSnowGiantsStarIsClearOfIt(GameTestHelper helper) {
		stands(helper, Wild.SNOW_GIANT, new Vec3(6.0, 0.0, 6.0));
		stands(helper, Wild.SNOW_GIANT, new Vec3(-12.0, 2.0, 0.0));
		helper.succeed();
	}
}
