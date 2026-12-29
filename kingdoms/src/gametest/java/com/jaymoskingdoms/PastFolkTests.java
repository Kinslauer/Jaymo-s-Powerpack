package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

/** A townsperson's figure in a past day looks as they did, and is nobody. */
public final class PastFolkTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void aFigureHasTheirFaceAndNothingElse(final GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final ServerLevel level = helper.getLevel();
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		final PathfinderMob one = McaBridge.tagged(level, at, 0.0F, true, "jaymoskingdoms_past_folk_test");
		check(helper, one != null, "somebody should come");
		McaBridge.rename(one, "Wenna");
		final CompoundTag face = PastFolk.face(one);
		check(helper, face != null, "they should have a face to keep");
		check(helper, face.equals(PastFolk.face(one)), "a second look should be the same: %s", face);
		final LivingEntity figure = PastFolk.figure(level, at, 0.0F, face);
		try {
			check(helper, figure != null && figure.getName().getString().equals("Wenna"), "their figure should have their name");
			check(helper, McaBridge.look(figure).equals(face.getCompoundOrEmpty("look")), "and their look: %s, not %s", face, McaBridge.look(figure));
			check(helper, PastFolk.face(figure) == null, "nobody keeps a figure's face");
			check(helper, figure.isInvulnerable() && figure instanceof PathfinderMob mob && mob.isNoAi(), "it should be only a figure");
		} finally {
			one.discard();
			if (figure != null) {
				figure.discard();
			}
		}
		helper.succeed();
	}
}
