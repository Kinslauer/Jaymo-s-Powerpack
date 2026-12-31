package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.zfighter.incursion.SealedLand;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

/** The lands join in the Overworld's place, and come apart again: for the ordinary test server and the stacked one alike. */
public final class PangaeaJoining {
	/** Far from every test, and from anything that holds chunks. */
	private static final int LIVED_X = 1300, WILD_X = 1700, Z = 1200;

	private PangaeaJoining() {
	}

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(java.util.Locale.ROOT, what, args));
		}
	}

	/** A lived-in chunk and a wild one, each marked; the lands join, and only the wild one has changed; undone, both are as they were. */
	public static void cycle(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel().getServer().overworld();
		MinecraftServer server = level.getServer();
		int y = Stacked.own(level)[0] + 150;
		BlockPos lived = new BlockPos(LIVED_X, y, Z), wild = new BlockPos(WILD_X, y, Z), here = helper.absolutePos(BlockPos.ZERO);
		LevelChunk home = level.getChunk(lived.getX() >> 4, lived.getZ() >> 4);
		home.setInhabitedTime(PangaeaLived.LIVED + 1);
		home.markUnsaved();
		level.setBlockAndUpdate(lived, Blocks.GOLD_BLOCK.defaultBlockState());
		level.getChunk(wild.getX() >> 4, wild.getZ() >> 4);
		level.setBlockAndUpdate(wild, Blocks.GOLD_BLOCK.defaultBlockState());
		level.setBlockAndUpdate(here, Blocks.GOLD_BLOCK.defaultBlockState());
		int[] step = {0};
		helper.onEachTick(() -> {
			switch (step[0]) {
				case 0 -> {
					// (once they've been put away, so the count is read off the disk)
					if (level.getChunkSource().getChunkNow(lived.getX() >> 4, lived.getZ() >> 4) == null) {
						PangaeaSwitch.join(server, List.of(World.values()), false);
						step[0]++;
					}
				}
				case 1 -> {
					if (!PangaeaSwitch.busy()) {
						PangaeaJoined joined = PangaeaJoined.now();
						check(helper, joined != null, "the lands should have joined");
						check(helper, level.getBlockState(here).is(Blocks.GOLD_BLOCK), "what's held loaded should be kept");
						check(helper, !joined.remade(net.minecraft.world.level.ChunkPos.pack(lived.getX() >> 4, lived.getZ() >> 4)), "a chunk somebody's lived in should be kept");
						check(helper, joined.remade(net.minecraft.world.level.ChunkPos.pack(wild.getX() >> 4, wild.getZ() >> 4)), "a wild one shouldn't");
						level.getChunk(lived.getX() >> 4, lived.getZ() >> 4);
						check(helper, level.getBlockState(lived).is(Blocks.GOLD_BLOCK), "it should be just as it was left");
						LevelChunk made = level.getChunk(wild.getX() >> 4, wild.getZ() >> 4);
						check(helper, !level.getBlockState(wild).is(Blocks.GOLD_BLOCK), "the wild chunk should be joined land now");
						Arrow arrow = new Arrow(EntityTypes.ARROW, level);
						arrow.setPos(here.getX(), here.getY(), here.getZ());
						check(helper, Math.abs(arrow.getGravity() - 0.05 * PangaeaRules.HEAVIER) < 1.0E-6, "an arrow should come down sooner over the joined land, falls by %s", arrow.getGravity());
						PangaeaLand land = Pangaea.land(level);
						int bottom = Stacked.own(level)[0];
						check(helper, level.getBlockState(new BlockPos(wild.getX(), bottom, wild.getZ())).is(Blocks.BEDROCK), "it should stand on bedrock");
						boolean ground = false;
						for (int up = land.sea() - 40; up < land.sea() + 90; up++) {
							ground |= !level.getBlockState(new BlockPos(wild.getX(), up, wild.getZ())).isAir();
						}
						check(helper, ground, "it should have ground, or sea");
						if (bottom > level.getMinY()) {
							check(helper, level.getBlockState(new BlockPos(wild.getX(), bottom - 20, wild.getZ())).is(Blocks.DEEPSLATE), "nothing should lie under it but rock");
							int over = Stacked.own(level)[1] + 40;
							for (int up = over; up < level.getMaxY(); up += 3) {
								check(helper, level.getBlockState(new BlockPos(wild.getX(), up, wild.getZ())).isAir(), "nothing should hang in the realms over it: %s", up);
							}
						}
						List<String> lords = PangaeaWay.askable(server);
						check(helper, lords.contains("NETHER") && !lords.contains("WROTH") && !lords.contains("OVERWORLD"), "the lords whose word Oskar wants: %s", lords);
						for (String world : lords) {
							check(helper, PangaeaWay.nearest(level, wild, world) != null, "he should know where %s's nearest piece is", world);
						}
						SealedLand.check(helper);
						level.setBlockAndUpdate(wild.above(9), Blocks.EMERALD_BLOCK.defaultBlockState());
						made.markUnsaved();
						step[0]++;
					}
				}
				case 2 -> {
					if (level.getChunkSource().getChunkNow(wild.getX() >> 4, wild.getZ() >> 4) == null) {
						// (the joined land is kept on the disk too)
						level.getChunk(wild.getX() >> 4, wild.getZ() >> 4);
						check(helper, level.getBlockState(wild.above(9)).is(Blocks.EMERALD_BLOCK), "what's built on the joined land should last");
						step[0]++;
					}
				}
				case 3 -> {
					if (level.getChunkSource().getChunkNow(wild.getX() >> 4, wild.getZ() >> 4) == null) {
						PangaeaSwitch.undo(false);
						step[0]++;
					}
				}
				case 4 -> {
					if (!PangaeaSwitch.busy()) {
						check(helper, PangaeaJoined.now() == null, "the old land should be back");
						Arrow arrow = new Arrow(EntityTypes.ARROW, level);
						arrow.setPos(here.getX(), here.getY(), here.getZ());
						check(helper, Math.abs(arrow.getGravity() - 0.05) < 1.0E-6, "and an arrow should fall as it did, falls by %s", arrow.getGravity());
						level.getChunk(wild.getX() >> 4, wild.getZ() >> 4);
						check(helper, level.getBlockState(wild).is(Blocks.GOLD_BLOCK) && !level.getBlockState(wild.above(9)).is(Blocks.EMERALD_BLOCK), "the wild chunk should be as it was before");
						level.getChunk(lived.getX() >> 4, lived.getZ() >> 4);
						check(helper, level.getBlockState(lived).is(Blocks.GOLD_BLOCK), "and so should the one somebody lived in");
						helper.succeed();
						step[0]++;
					}
				}
				default -> {
				}
			}
		});
	}
}
