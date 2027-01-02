package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.HeadlessRider;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.night.undead.ReaperGifts;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** The moves a Reaper takes from what its keeper kills ({@link ReaperGifts}). */
public final class ReaperGiftsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	/** Somebody with a Reaper of this much toll, or none below zero. */
	private static ServerPlayer keeper(final GameTestHelper helper, final int toll) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "rg" + id.toString().substring(0, 8)));
		player.setPos(helper.absoluteVec(new Vec3(4.5, 2.0, 4.5)));
		if (toll >= 0) {
			player.setAttached(Reaper.REAPER, new Reaper.State(toll, 0L, -1L, 0, 0L, 0, 0L));
		}
		return player;
	}

	@GameTest
	public void theRightKillWinsTheMove(final GameTestHelper helper) {
		final ServerPlayer player = keeper(helper, 50);
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 2, 2, 2);
		zombie.die(player.damageSources().playerAttack(player));
		for (final String gift : ReaperGifts.all()) {
			check(helper, !ReaperGifts.taken(player, gift), "a plain zombie gives nothing, but gave " + gift);
		}
		final Mob skeleton = helper.spawnWithNoFreeWill(EntityTypes.WITHER_SKELETON, 3, 2, 2);
		skeleton.die(player.damageSources().indirectMagic(player, player));
		check(helper, ReaperGifts.has(player, ReaperGifts.WITHER), "a wither skeleton killed by the Reaper's own blow gives the withering sweep");
		final Mob rider = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 2, 2, 3);
		rider.addTag(HeadlessRider.TAG);
		rider.die(player.damageSources().playerAttack(player));
		check(helper, ReaperGifts.has(player, ReaperGifts.MARK), "the Headless Rider gives the mark");
		check(helper, !ReaperGifts.taken(player, ReaperGifts.GIANT), "and nothing else came with them");
		helper.succeed();
	}

	@GameTest
	public void itTakesAReaperAndOneThatHasGrown(final GameTestHelper helper) {
		final ServerPlayer nobody = keeper(helper, -1);
		helper.spawnWithNoFreeWill(EntityTypes.WITHER_SKELETON, 2, 2, 2).die(nobody.damageSources().playerAttack(nobody));
		check(helper, !ReaperGifts.taken(nobody, ReaperGifts.WITHER), "a kill without a Reaper counts for nothing");
		final ServerPlayer young = keeper(helper, 5);
		helper.spawnWithNoFreeWill(EntityTypes.WITHER_SKELETON, 3, 2, 2).die(young.damageSources().playerAttack(young));
		check(helper, ReaperGifts.taken(young, ReaperGifts.WITHER) && !ReaperGifts.has(young, ReaperGifts.WITHER), "a young Reaper keeps the move till it has hands");
		check(helper, !ReaperGifts.has(young, ReaperGifts.TERROR) && ReaperGifts.has(keeper(helper, 50), ReaperGifts.TERROR), "villagers run from a grown one, with no kill");
		helper.succeed();
	}

	@GameTest
	public void soulsGoInYourPlace(final GameTestHelper helper) {
		final ServerPlayer player = keeper(helper, 50);
		player.setAttached(SoulArts.SOULS, 150);
		check(helper, !ReaperGifts.spared(player, player.damageSources().generic()), "not before the move is won");
		ReaperGifts.set(player, ReaperGifts.SOUL);
		player.setHealth(1.0F);
		check(helper, ReaperGifts.spared(player, player.damageSources().generic()) && SoulArts.souls(player) == 50 && player.getHealth() > 1.0F,
			"a hundred souls go instead: " + SoulArts.souls(player));
		player.setAttached(SoulArts.SOULS, 500);
		check(helper, !ReaperGifts.spared(player, player.damageSources().generic()), "and not again at once");
		helper.succeed();
	}
}
