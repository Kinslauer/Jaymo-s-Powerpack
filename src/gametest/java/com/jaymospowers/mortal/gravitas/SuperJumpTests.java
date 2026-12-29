package com.jaymospowers.mortal.gravitas;

import java.util.HashSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Solmeri's launch ({@link SuperJump}): how far it goes, the way it takes, and what gives in front of it. */
public final class SuperJumpTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** How far up one goes, driven and then coasting, as the game moves a body. */
	private static double goes(final double high) {
		final double pace = SuperJump.pace(high);
		double left = SuperJump.driven(high), up = 0.0;
		while (left > 0.0) {
			up += pace;
			left -= pace;
		}
		return up + SuperJump.coasts(pace);
	}

	@GameTest
	public void aLaunchGoesAsFarAsItSays(final GameTestHelper helper) {
		check(helper, Math.abs(SuperJump.high(1.0F, 1.0F) - SuperJump.TOP) < 0.01, "fully practised it goes %s", SuperJump.high(1.0F, 1.0F));
		check(helper, Math.abs(SuperJump.high(0.0F, 1.0F) - SuperJump.TOP / 3.0) < 0.01, "a new one goes %s", SuperJump.high(0.0F, 1.0F));
		for (final double high : new double[] {SuperJump.LEAST, 13.3, 25.0, SuperJump.TOP}) {
			final double goes = goes(high);
			check(helper, goes >= high - 0.5 && goes <= high + SuperJump.SPEED + 0.5, "one of %s goes %s", high, goes);
		}
		final Vec3 up = SuperJump.way(-90.0F, 0.0F), level = SuperJump.way(10.0F, 90.0F);
		check(helper, up.y > 0.999, "straight up is %s", up);
		check(helper, level.y > 0.3 && level.x < -0.9, "looking level it goes low and ahead, not %s", level);
		final long packed = SuperJump.pack(0.5F, -45.0F, 170.0F);
		check(helper, Math.abs(SuperJump.share(packed) - 0.5F) < 0.01F && SuperJump.way(packed).distanceTo(SuperJump.way(-45.0F, 170.0F)) < 0.01, "told the server wrong: %s, %s",
			SuperJump.share(packed), SuperJump.way(packed));
		helper.succeed();
	}

	/** A roof over them gives, a chest in it stays, and whoever stands up there is knocked aside. */
	@GameTest(padding = 8)
	public void whatIsInTheWayGives(final GameTestHelper helper) {
		for (int x = 2; x <= 6; x++) {
			for (int z = 2; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
			}
		}
		helper.setBlock(new BlockPos(4, 5, 4), Blocks.CHEST);
		final Mob user = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		user.setBaby(false);
		user.removeFreeWill();
		SuperJump.clear(helper.getLevel(), user, new Vec3(0.0, 1.0, 0.0), 2.0, 1.0F, new HashSet<>());
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 4, 4));
		helper.assertBlockPresent(Blocks.STONE, new BlockPos(6, 4, 6));
		helper.assertBlockPresent(Blocks.CHEST, new BlockPos(4, 5, 4));
		helper.assertBlockPresent(Blocks.BEDROCK, new BlockPos(4, 0, 4));
		user.discard();
		helper.succeed();
	}
}
