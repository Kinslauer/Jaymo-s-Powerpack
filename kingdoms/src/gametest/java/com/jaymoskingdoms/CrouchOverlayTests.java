package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Senses;
import io.netty.buffer.Unpooled;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's crouch overlay picks (2026-12-22): who counts as someone who could spot you ({@link Senses#couldSpot}, c3), what
 * the server tells the client about it (the noticers' list and the stealth meter), and the chance a lift is felt (x2).
 */
public final class CrouchOverlayTests {
	private static final int SIZE = 8;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	/** Someone crouched near the +z edge. */
	private static ServerPlayer crouched(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		PlayerSaveData.get(player).setEntityDataSet(true);
		final Vec3 feet = helper.absoluteVec(new Vec3(3.5, 1.0, 6.5));
		player.snapTo(feet.x, feet.y, feet.z, 180.0F, 0.0F);
		player.setShiftKeyDown(true);
		return player;
	}

	/** A mob near the -z edge, stock still, looking {@code yaw} (0: at the player). */
	private static <T extends Mob> T mob(final GameTestHelper helper, final EntityType<T> type, final float yaw) {
		final T mob = helper.spawn(type, new BlockPos(3, 1, 1));
		final Vec3 feet = helper.absoluteVec(new Vec3(3.5, 1.0, 1.5));
		mob.snapTo(feet.x, feet.y, feet.z, yaw, 0.0F);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		return mob;
	}

	@GameTest
	public void onlyThoseWhoCanSeeYouCouldSpotYou(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = crouched(helper);
		check(helper, Senses.crouchedLow(player), "down low with Sneak held");
		final Mob zombie = mob(helper, EntityTypes.ZOMBIE, 0.0F);
		check(helper, Senses.couldSpot(zombie, player), "a zombie looking your way could spot you");
		for (int y = 1; y < 4; y++) {
			for (int x = 0; x < SIZE; x++) {
				helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
			}
		}
		check(helper, !Senses.couldSpot(zombie, player), "not through a wall");
		for (int y = 1; y < 4; y++) {
			for (int x = 0; x < SIZE; x++) {
				helper.setBlock(new BlockPos(x, y, 4), Blocks.AIR);
			}
		}
		check(helper, Senses.couldSpot(zombie, player), "again once the wall's gone");
		zombie.setYHeadRot(180.0F);
		zombie.setYRot(180.0F);
		check(helper, !Senses.couldSpot(zombie, player), "not with its back to you");
		zombie.discard();
		check(helper, !Senses.couldSpot(mob(helper, EntityTypes.COW, 0.0F), player), "a cow is no watcher");
		helper.succeed();
	}

	@GameTest
	public void whatTheClientIsToldComesThroughWhole(final GameTestHelper helper) {
		final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		final int all = Senses.Meter.CROUCHED | Senses.Meter.DARK | Senses.Meter.KNOWN_FACE | Senses.Meter.LIT_UP;
		final Senses.Meter meter = new Senses.Meter(12, 15, true, 2, all);
		Senses.Meter.CODEC.encode(buf, meter);
		check(helper, Senses.Meter.CODEC.decode(buf).equals(meter), "the stealth meter");
		for (final Pickpocket.Odds odds : new Pickpocket.Odds[] {new Pickpocket.Odds(-1, 0), new Pickpocket.Odds(40000, 90)}) {
			Pickpocket.Odds.CODEC.encode(buf, odds);
			check(helper, Pickpocket.Odds.CODEC.decode(buf).equals(odds), "a lift's odds (%s)", odds);
		}
		check(helper, buf.readableBytes() == 0, "nothing left over");
		helper.succeed();
	}

	@GameTest
	public void aLiftsOddsAreTheOnesRolled(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = crouched(helper);
		final Villager mark = mob(helper, EntityTypes.VILLAGER, 0.0F);
		final long now = helper.getLevel().getGameTime();
		final int first = Pickpocket.feelPercent(player, mark, now);
		check(helper, first == Math.round(100.0F * Pickpocket.feelChance(player, mark, now)), "the chance rolled (%s)", first);
		check(helper, first > 0 && first <= Math.round(100.0F * Pickpocket.FEEL_FIRST), "small on a first lift (%s)", first);
		helper.succeed();
	}
}
