package com.jaymospowers.power.web;

import com.jaymospowers.power.web.reef.ReefLand;
import com.jaymospowers.power.zfighter.SpaceFlight;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The King on his knees, and what whoever takes his place has. */
public final class ReefCrownTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}

	@GameTest
	public void onTheThroneTheFirstTimeHeOnlySinksAway(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		check(helper, !KingSeized.can(server.overworld()), "with no shell over it nobody can take hold of him out here");
		final ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space != null) {
			check(helper, KingSeized.burning(space, SpaceFlight.SUN.add(180.0, 0.0, 0.0)) != null, "he should burn at our sun");
			check(helper, KingSeized.burning(space, SpaceFlight.SUN.add(900.0, 0.0, 0.0)) == null, "and not from far off");
		}
		check(helper, KingSeized.burning(server.overworld(), ReefLand.STAR) == null, "nor where there's no star at all");
		helper.succeed();
	}

	@GameTest
	public void onHisKneesNothingHurtsHim(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob king = ReefKing.body(level, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3))), 0.0F);
		check(helper, king != null && level.addFreshEntity(king), "he should have a body");
		ReefKing.dress(level, king);
		KingSeized.kneel(level, king);
		helper.runAfterDelay(20, () -> {
			king.hurtServer(level, level.damageSources().generic(), 5000.0F);
			check(helper, king.isAlive() && KingSeized.kneeling(king) && WebInhabit.isHost(king), "he should still be there on his knees, in the black");
			king.discard();
			helper.succeed();
		});
	}

	@GameTest
	@SuppressWarnings("removal")
	public void hisPlaceGoesWithItsThings(final GameTestHelper helper) {
		final Player one = helper.makeMockServerPlayer(GameType.SURVIVAL);
		check(helper, !ReefCrown.has(one) && !WebSymbioteWings.available(one), "nobody has it to begin with");
		one.setAttached(ReefCrown.CROWN, true);
		check(helper, ReefCrown.has(one) && WebSymbioteWings.available(one) && ReefHosts.spares(one), "with it they have the wings, and the black leaves them be");
		check(helper, !ReefCrown.ours(one), "though they aren't of it");
		helper.succeed();
	}
}
