package com.jaymoskingdoms;

import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Patrol's uniforms ({@link PatrolUniforms}): each rank its own, on a patrolman and on a player. */
public final class PatrolUniformsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A patrolman steps out a Rookie, is dressed for each rank he is given, and is still in it when he is dressed again. */
	@GameTest
	public void aPatrolmanWearsHisRank(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
		final LivingEntity man = ZFighterFolk.spawn(helper.getLevel(), at, 0.0F, ZFighterFolk.PATROL_TAG, Component.literal("Jaco"), false);
		check(helper, man != null, "nobody stepped out");
		check(helper, PatrolUniforms.worn(man) == 0, "he came out in %s", McaBridge.clothesOf(man));
		for (int rank = 0; rank < PatrolUniforms.RANKS.size(); rank++) {
			PatrolUniforms.dress(man, rank);
			McaBridge.fit(man);
			check(helper, PatrolUniforms.worn(man) == rank, "at rank %s he wears %s", rank, McaBridge.clothesOf(man));
		}
		man.discard();
		helper.succeed();
	}

	/** A player's uniform is their clothing: put on for a rank, changed for the next, the rest of their look left alone. */
	@GameTest
	public void aPlayerWearsTheirs(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		PatrolUniforms.dress(player, 1);
		check(helper, PatrolUniforms.worn(player) == -1, "dressed before they had a look of their own");
		PlayerSaveData.get(player).setEntityDataSet(true);
		PatrolUniforms.dress(player, 0);
		final String rookie = McaBridge.clothesOf(player);
		check(helper, PatrolUniforms.worn(player) == 0, "they wear %s", rookie);
		PatrolUniforms.dress(player, 0);
		check(helper, McaBridge.clothesOf(player).equals(rookie), "a second suit of the same rank changed its colour");
		PatrolUniforms.dress(player, 4);
		check(helper, PatrolUniforms.worn(player) == 4, "they wear %s", McaBridge.clothesOf(player));
		McaBridge.clothe(player, "mca:skins/clothing/normal/male/none/0.png");
		check(helper, PatrolUniforms.worn(player) == -1, "still in uniform after changing out of it");
		player.discard();
		helper.succeed();
	}
}
