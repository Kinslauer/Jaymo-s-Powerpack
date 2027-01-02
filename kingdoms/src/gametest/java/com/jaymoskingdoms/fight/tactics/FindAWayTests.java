package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.SolmeriTests;
import com.jaymoskingdoms.monsters.burrow.BurrowImps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for {@link FindAWay}: a digger that saw its foe shut a wall of cobblestone between them digs until it's through. */
public final class FindAWayTests {
	private static final int WALL = 4;
	/** When the wall is shut, and how long the digger has from then (ticks): twice what two blocks of cobblestone take it. */
	private static final int SHUT = 6, TIME = 360;

	private static boolean holed(final GameTestHelper helper) {
		for (int x = 1; x <= 6; x++) {
			if (helper.getBlockState(new BlockPos(x, 1, WALL)).isAir() && helper.getBlockState(new BlockPos(x, 2, WALL)).isAir()) {
				return true;
			}
		}
		return false;
	}

	@GameTest(maxTicks = SHUT + TIME + 20)
	public void aDiggerKeepsAtAWallUntilItIsThrough(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 6; y++) {
					final boolean shell = x == 0 || z == 0 || x == 7 || z == 7 || y == 0 || y == 5;
					helper.setBlock(new BlockPos(x, y, z), shell ? Blocks.OBSIDIAN : Blocks.AIR);
				}
			}
		}
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 1.5));
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0);
		player.setHealth(400.0F);
		// (the warrior of a pack of burrow imps: it digs, and neither dives nor runs as the small ones and a lone digger do)
		final Mob digger = helper.spawn(BurrowImps.BURROW_IMP_WARRIOR, new BlockPos(4, 1, 6));
		// (a warrior comes up on the open ground above, wherever it's put)
		final Vec3 inside = helper.absoluteVec(new Vec3(4.5, 1.0, 6.5));
		digger.snapTo(inside.x, inside.y, inside.z, 180.0F, 0.0F);
		digger.setPersistenceRequired();
		digger.setTarget(player);
		final long[] lost = {-1L};
		helper.onEachTick(() -> {
			if (lost[0] < 0L && digger.getTarget() == null) {
				lost[0] = helper.getTick();
			}
		});
		helper.runAfterDelay(SHUT, () -> {
			if (digger.getTarget() != player) {
				throw helper.assertionException("the digger should be after the player it can see, not %s", String.valueOf(digger.getTarget()));
			}
			for (int x = 1; x <= 6; x++) {
				for (int y = 1; y <= 4; y++) {
					helper.setBlock(new BlockPos(x, y, WALL), Blocks.COBBLESTONE);
				}
			}
		});
		helper.runAfterDelay(SHUT + 1, () -> helper.succeedWhen(() -> {
			if (!holed(helper)) {
				throw helper.assertionException("the digger should be through the wall; it stands at %s and gave up on tick %s",
					helper.relativePos(digger.blockPosition()).toShortString(), lost[0]);
			}
			helper.getLevel().getServer().getPlayerList().remove(player);
			digger.discard();
		}));
	}
}
