package com.jaymospowers.power.web;

import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Light brings his drakes (Andy's pick, 2026-12-30): under the {@link BlackShell} they go for the brightest place about, lamps in the
 * open or a big fire, and whoever keeps in the dark is hard for them to see. So put the lamps out and hide, or light a fire somewhere
 * and wait for them.
 */
final class ShellLight {
	// ---- tuning ----
	/** Looked at this far apart (blocks), a chunk at a time. Light less than this doesn't count. */
	private static final int STEP = 4, DIM = 7;
	/** What a burning block adds, and the most fire can. */
	private static final int FIRE = 10, BLAZE = 220;
	/** Less than this and it isn't worth coming down for; and it takes this much more to draw them off somewhere they are. */
	static final int WORTH = 40;
	private static final double MORE = 1.25;
	/** Somebody in the dark (light under this) with none in their hand is seen from this share of the distance. */
	private static final int DARK = 5;
	private static final double HIDDEN = 0.35;

	private ShellLight() {
	}

	/** The brightest chunk's middle, on the ground, and how bright it is. */
	record Bright(Vec3 at, int light) {
	}

	private static boolean burns(BlockState state) {
		return state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state) || state.is(Blocks.LAVA_CAULDRON);
	}

	/** How bright {@code chunk} is seen from above. */
	static int light(ServerLevel level, LevelChunk chunk) {
		int light = 0, fires = 0;
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = STEP / 2; x < 16; x += STEP) {
			for (int z = STEP / 2; z < 16; z += STEP) {
				int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
				low = Math.min(low, y);
				high = Math.max(high, y);
				light += Math.max(0, level.getBrightness(LightLayer.BLOCK, at.set(x0 + x, y, z0 + z)) - DIM);
			}
		}
		// (a big fire outshines a street of lamps)
		int from = Math.max(chunk.getMinY(), low - 4), to = Math.min(chunk.getMaxY(), high + 4);
		for (int index = chunk.getSectionIndex(from); index <= chunk.getSectionIndex(to) && fires * FIRE < BLAZE; index++) {
			LevelChunkSection section = chunk.getSection(index);
			if (section.hasOnlyAir() || !section.maybeHas(ShellLight::burns)) {
				continue;
			}
			for (int i = 0; i < 4096 && fires * FIRE < BLAZE; i++) {
				if (burns(section.getBlockState(i & 15, i >> 8, i >> 4 & 15))) {
					fires++;
				}
			}
		}
		return light + Math.min(BLAZE, fires * FIRE);
	}

	/** The brightest place within {@code reach} blocks of {@code middle} that's worth coming down for, or null. */
	static @Nullable Bright brightest(ServerLevel level, Vec3 middle, int reach) {
		Bright best = null;
		int cx = Mth.floor(middle.x) >> 4, cz = Mth.floor(middle.z) >> 4, r = Math.max(0, reach >> 4);
		for (int x = cx - r; x <= cx + r; x++) {
			for (int z = cz - r; z <= cz + r; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
				if (chunk == null) {
					continue;
				}
				int light = light(level, chunk);
				if (light >= WORTH && (best == null || light > best.light)) {
					int bx = (x << 4) + 8, bz = (z << 4) + 8;
					best = new Bright(new Vec3(bx + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz + 0.5), light);
				}
			}
		}
		return best;
	}

	/** Somewhere bright enough to draw them off {@code at}, or null. */
	static @Nullable Vec3 draws(ServerLevel level, Vec3 at, int reach) {
		Bright best = brightest(level, at, reach);
		if (best == null || best.at.distanceToSqr(at.x, best.at.y, at.z) < 20.0 * 20.0) {
			return null;
		}
		LevelChunk here = level.getChunkSource().getChunkNow(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4);
		return here != null && best.light < light(level, here) * MORE ? null : best.at;
	}

	/** How much of the distance {@code player} is seen from, under the shell: less in the dark. */
	static double seen(ServerLevel level, Player player) {
		return level.getBrightness(LightLayer.BLOCK, player.blockPosition()) >= DARK || Dimmet.carries(player) || player.isCurrentlyGlowing() ? 1.0 : HIDDEN;
	}
}
