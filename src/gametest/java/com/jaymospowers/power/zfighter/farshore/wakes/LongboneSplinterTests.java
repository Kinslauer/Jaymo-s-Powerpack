package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Getting Wendle's bit out ({@link LongboneSplinter}), at the camp as it's really built, from taking hold of the cable to the sore closing. */
public final class LongboneSplinterTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static StructureTemplate camp(final GameTestHelper helper) {
		return helper.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/longbone_dig")).orElseThrow();
	}

	/** Nothing of the camp's is in the way of the cable, or of anybody's place by it. */
	@GameTest
	public void thereIsRoomForTheCable(final GameTestHelper helper) {
		final Set<BlockPos> built = new HashSet<>();
		camp(helper).save(new CompoundTag()).getListOrEmpty("blocks").compoundStream().forEach(block -> {
			final var pos = block.getListOrEmpty("pos");
			// (from the hole: the drill is at 40, 14 in the camp, and its ground is 4 up)
			built.add(new BlockPos(pos.getIntOr(0, 0) - 40, pos.getIntOr(1, 0) - 5, pos.getIntOr(2, 0) - 14));
		});
		LongboneSplinter.PLACES.forEach((who, at) -> {
			for (int y = 0; y < 2; y++) {
				check(helper, !built.contains(new BlockPos(at[0], y, at[1])), "something stands where %s would", who);
			}
		});
		for (int z = (int) LongboneBit.HELD_FROM.z; z <= (int) LongboneBit.HELD_TO.z; z++) {
			for (int x = -2; x <= 2; x++) {
				for (int y = 0; y < 2; y++) {
					check(helper, !built.contains(new BlockPos(x, y, z)), "something stands by the cable, at %s, %s, %s", x, y, z);
				}
			}
		}
		helper.succeed();
	}

	/** Hauled at the wrong time it slips back; at the right time it comes; and the last of it comes only once they've let go. */
	@GameTest(maxTicks = 2600)
	public void itComesTheWayItWants(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos hole = helper.absolutePos(new BlockPos(4, 60, 4)), corner = hole.offset(-40, -5, -14);
		for (int x = -8; x <= 8; x++) {
			for (int z = -8; z <= 27; z++) {
				level.setBlock(hole.offset(x, -1, z), Blocks.PACKED_MUD.defaultBlockState(), 2);
			}
		}
		// (only the drill's own part of the camp)
		camp(helper).placeInWorld(level, corner, corner, new StructurePlaceSettings().setKnownShape(true)
			.setBoundingBox(net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(hole.offset(-4, -5, -4), hole.offset(4, 14, 4))), level.getRandom(), 2);
		check(helper, level.getBlockState(hole.above(3)).is(Blocks.DEEPSLATE_TILE_WALL), "the drill's shaft should be there to begin with, not %s", level.getBlockState(hole.above(3)));
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.CREATIVE);
		player.teleportTo(hole.getX() + 0.5, hole.getY(), hole.getZ() + 13.0);
		LongboneSplinter.begins(level, List.of(player), hole);
		// 0: hauls all the time, till it has slipped; 1: as Lathe calls it; 2: won't let go; 3: does
		final int[] step = {0, 0};
		final float[] was = {0.0F};
		helper.onEachTick(() -> {
			if (!LongboneSplinter.on()) {
				return;
			}
			player.setShiftKeyDown(switch (step[0]) {
				case 0, 2 -> true;
				case 1 -> LongboneSplinter.outward();
				default -> false;
			});
			LongboneSplinter.tick();
			final float now = LongboneSplinter.far();
			if (step[0] == 0 && now < was[0]) {
				step[0] = 1;
			} else if (step[0] == 1) {
				check(helper, now >= was[0], "it slipped back though nobody hauled at the wrong time, from %s to %s", was[0], now);
				if (now >= LongboneSplinter.HAULED) {
					step[0] = 2;
				}
			} else if (step[0] == 2) {
				check(helper, now == LongboneSplinter.HAULED, "it moved with somebody still hauling on it, to %s", now);
				if (++step[1] > 200) {
					step[0] = 3;
				}
			}
			was[0] = now;
		});
		helper.succeedWhen(() -> {
			check(helper, !LongboneSplinter.on(), "it isn't over");
			check(helper, step[0] == 3, "it was over at step %s", step[0]);
			check(helper, LongboneSplinter.out(level.getServer()) && LongboneSplinter.far() == 1.0F, "the bit should be out, and hang there");
			for (int y = 0; y <= 11; y++) {
				check(helper, level.getBlockState(hole.above(y)).isAir(), "%s is where the bit hangs, %s up", level.getBlockState(hole.above(y)), y);
			}
			check(helper, level.getBlockState(hole.below()).is(Blocks.PACKED_MUD) && !level.getBlockState(hole.offset(1, -2, 0)).isAir(), "the sore should have closed");
			check(helper, level.getEntitiesOfClass(LongboneBit.class, player.getBoundingBox().inflate(40.0)).size() == 1, "there should be the one bit");
			check(helper, LongboneBook.knows(player), "whoever hauled it out should be in the book");
			LongboneSplinter.forget(level.getServer());
			check(helper, level.getEntitiesOfClass(LongboneBit.class, player.getBoundingBox().inflate(40.0)).isEmpty(), "and none once it's forgotten");
			for (int x = -8; x <= 8; x++) {
				for (int z = -8; z <= 27; z++) {
					for (int y = -5; y <= 14; y++) {
						level.setBlock(hole.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
			level.getServer().getPlayerList().remove(player);
		});
	}
}
