package com.jaymoskingdoms.whaling;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A storm harpoon: it holds in a big beast, shocks it till it's spent, and comes away a plain one. */
public final class StormHarpoonTests {
	@GameTest(maxTicks = 260)
	public void itHoldsAndShocksAndIsSpent(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerLevel level = helper.getLevel();
		final Mob beast = helper.spawn(EntityTypes.RAVAGER, new Vec3(4, 1, 6), EntitySpawnReason.MOB_SUMMONED);
		beast.setNoAi(true);
		// (a monster may be moved as it spawns)
		final Vec3 stands = helper.absoluteVec(new Vec3(4, 1, 6));
		beast.snapTo(stands.x, stands.y, stands.z, 180.0F, 0.0F);
		beast.setPersistenceRequired();
		final var player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(4, 1, 1.5));
		final Vec3 to = beast.position().add(0.0, 1.0, 0.0).subtract(at.add(0.0, player.getEyeHeight(), 0.0));
		player.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
		final float full = beast.getHealth();
		Harpoon.thrown(level, player, true);
		helper.runAfterDelay(12, () -> {
			if (Harpoon.in(level, beast).isEmpty()) {
				throw helper.assertionException("it should be lodged in it; harpoons: " + level.getEntitiesOfClass(Harpoon.class, beast.getBoundingBox().inflate(40.0)).stream()
					.map(h -> h.position() + " in " + h.lodged()).toList() + ", the beast at " + beast.position() + (beast.isAlive() ? "" : " and gone") + ", thrown from " + at);
			}
		});
		helper.runAfterDelay(12 + Harpoon.PULSES * Harpoon.BETWEEN + 20, () -> {
			if (beast.getHealth() > full - Harpoon.SHOCK * Harpoon.PULSES * 0.6F) {
				throw helper.assertionException("its lightning should have hurt it: " + beast.getHealth() + " of " + full);
			}
			if (!Harpoon.in(level, beast).isEmpty()) {
				throw helper.assertionException("spent, it should have come away");
			}
			if (level.getEntitiesOfClass(ItemEntity.class, beast.getBoundingBox().inflate(6.0), item -> item.getItem().is(Whaling.HARPOON_ITEM)).isEmpty()) {
				throw helper.assertionException("and be a plain harpoon again");
			}
			beast.discard();
			player.discard();
			helper.succeed();
		});
	}
}
