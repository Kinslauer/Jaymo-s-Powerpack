package com.jaymospowers.power.web;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** What comes of getting people away from him, and what falls out of his sky: the {@link HollowSapling} and the {@link WildSplinter}. */
public final class ReefGiftTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** (High over the test's own plot, and cleared away again.) */
	@GameTest
	public void theSaplingGrowsIntoAHouse(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(4, 60, 4));
		try {
			for (final BlockPos pos : BlockPos.betweenClosed(at.offset(-7, -1, -7), at.offset(7, -1, 7))) {
				level.setBlock(pos, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			check(helper, HollowSapling.room(level, at), "there should be room in open air");
			level.setBlock(at.offset(2, 3, 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			check(helper, !HollowSapling.room(level, at), "and none with something built in the way");
			level.setBlock(at.offset(2, 3, 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			HollowSapling.grow(level, at, Direction.SOUTH);
			check(helper, level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir(), "it should be hollow");
			int doors = 0, beds = 0, lamps = 0, rungs = 0;
			for (final BlockPos pos : BlockPos.betweenClosed(at.offset(-7, 0, -7), at.offset(7, 13, 7))) {
				doors += level.getBlockState(pos).is(Blocks.OAK_DOOR) ? 1 : 0;
				beds += level.getBlockState(pos).is(net.minecraft.tags.BlockTags.BEDS) ? 1 : 0;
				lamps += level.getBlockState(pos).is(Blocks.LANTERN) ? 1 : 0;
				rungs += level.getBlockState(pos).is(Blocks.LADDER) ? 1 : 0;
			}
			check(helper, doors == 2 && beds == 2 && lamps >= 2 && rungs == 6, "with a door, a bed, lamps and a ladder (%s, %s, %s, %s)", doors, beds, lamps, rungs);
			boolean walk = true;
			for (int i = 0; i <= 6; i++) {
				walk &= level.getBlockState(at.south(i)).isAir() || level.getBlockState(at.south(i)).is(Blocks.OAK_DOOR);
			}
			check(helper, walk, "and a way in through the door");
		} finally {
			for (final BlockPos pos : BlockPos.betweenClosed(at.offset(-10, -7, -10), at.offset(10, 21, 10))) {
				if (!level.getBlockState(pos).isAir()) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theThirdOneSavedGivesIt(final GameTestHelper helper) {
		check(helper, !HollowSapling.due(1) && !HollowSapling.due(2) && HollowSapling.due(3) && !HollowSapling.due(4) && HollowSapling.due(13), "for the third, and every tenth after");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void theSplinterGivesTillItIsLetGo(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(level, new GameProfile(id, "hand" + id.toString().substring(0, 8)));
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WildSplinter.SPLINTER));
		WildSplinter.squeeze(player, InteractionHand.MAIN_HAND);
		check(helper, WildSplinter.holding(player), "it should be going");
		check(helper, WildSplinter.step(0) == 0 && WildSplinter.step(WildSplinter.STEP) == 1 && WildSplinter.step(WildSplinter.TEARS - 1) == 4, "a step at a time");
		WildSplinter.letGo(player);
		check(helper, !WildSplinter.holding(player) && player.getMainHandItem().isEmpty(), "let go, it crumbles");
		check(helper, player.hasEffect(MobEffects.WEAKNESS) && !player.hasEffect(MobEffects.STRENGTH), "and leaves them the weaker");
		player.discard();
		helper.succeed();
	}
}
