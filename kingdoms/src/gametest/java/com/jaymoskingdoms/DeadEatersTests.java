package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.Suspicion;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for what folk make of a player who feeds on the dead ({@link DeadEaters}). */
public final class DeadEatersTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Shut in, so nobody from the test next door sees it. */
	private static ServerPlayer shutIn(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 5; y++) {
					helper.setBlock(new BlockPos(x, y, z), x == 0 || z == 0 || x == 7 || z == 7 || y == 0 || y == 4 ? Blocks.STONE : Blocks.AIR);
				}
			}
		}
		// (the helper's own mock player is always in creative, whom nobody minds)
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "eater" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		// (it's pitch dark shut in here, and folk need light to see by: NightLights)
		player.setGlowingTag(true);
		return player;
	}

	/** (walkers made under a test's lid are put out on top of it, out of sight: OffRoofs; so they're stood where they're wanted after) */
	private static Villager villager(final GameTestHelper helper, final BlockPos at) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, at);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		v.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		return v;
	}

	@GameTest
	public void whoeverSeesItThinksThemAMonsterButTheWrothDont(final GameTestHelper helper) {
		final ServerPlayer player = shutIn(helper);
		final Villager one = villager(helper, new BlockPos(5, 1, 5));
		final Villager wroth = villager(helper, new BlockPos(5, 1, 3));
		wroth.addTag(WrothFolk.TAG);
		check(helper, !player.isCreative() && DeadEaters.minds(one) && one.hasLineOfSight(player), "nobody's there to see it: creative %s, minds %s, in sight %s, stands at %s",
			player.isCreative(), DeadEaters.minds(one), one.hasLineOfSight(player), helper.relativeVec(one.position()));
		DeadEaters.fed(player, true, EntityTypes.VILLAGER, true);
		check(helper, Suspicion.strength(one, player) >= DeadEaters.SUSPECT, "they suspect something's in them: %s", Suspicion.strength(one, player));
		check(helper, Recollections.of(one, player).stream().anyMatch(r -> r.kind().equals(Recollections.Kind.ATE_DEAD.key())), "they remember it");
		check(helper, DeadEaters.shuns(one, player) || Temperaments.fearless(one), "and won't have anything to do with them");
		check(helper, Suspicion.strength(wroth, player) == 0 && !DeadEaters.shuns(wroth, player), "one of the Wroth's own thinks nothing of it");
		check(helper, PlayerStory.of(player).stream().anyMatch(c -> c.kind().equals(PlayerStory.Kind.ATE_DEAD.key())), "word of it goes out");
		one.discard();
		wroth.discard();
		helper.succeed();
	}

	@GameTest
	public void aBeastOnlySickensThem(final GameTestHelper helper) {
		final ServerPlayer player = shutIn(helper);
		final Villager one = villager(helper, new BlockPos(5, 1, 5));
		check(helper, !player.isCreative() && DeadEaters.minds(one) && one.hasLineOfSight(player), "nobody's there to see it: creative %s, minds %s, in sight %s, stands at %s",
			player.isCreative(), DeadEaters.minds(one), one.hasLineOfSight(player), helper.relativeVec(one.position()));
		DeadEaters.fed(player, true, EntityTypes.COW, false);
		check(helper, Suspicion.strength(one, player) == 0 && !DeadEaters.shuns(one, player), "a cow's no reason to run");
		check(helper, PlayerStory.of(player).isEmpty(), "nor a tale to tell");
		one.discard();
		helper.succeed();
	}
}
