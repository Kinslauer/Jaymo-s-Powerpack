package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.power.arsenal.ArsenalStanding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a {@link WorldDoors world's door} comes out (Andy, 2026-12-29: "Since land can be modified, have it spit the portal out
 * wherever is closest on ground level, but in open air and on solid ground like any teleport should"): the nearest column to the
 * spot whose top is solid ground with nothing over it, then the nearest under a tree. Where there's a roof on the world, the
 * nearest floor to the height asked for. It reads only land that's there already.
 */
public final class WayOut {
	/** How far round the spot it looks (blocks): inside the chunks a door has made ready. */
	public static final int NEAR = 16;
	/** Under a roof, how far up and down from the height asked for. */
	private static final int UP_DOWN = 32;

	private WayOut() {
	}

	/** Heights are {@code lo} up to, not with, {@code hi}: the realm's own, in a stacked world. Null when there's nowhere. */
	public static ArsenalStanding.@Nullable End find(ServerLevel level, int lo, int hi, boolean roofed, Vec3 want, float yaw) {
		int cx = Mth.floor(want.x), cz = Mth.floor(want.z);
		for (int pass = 0; pass < (roofed ? 1 : 2); pass++) {
			for (int n = 0, all = (NEAR * 2 + 1) * (NEAR * 2 + 1); n < all; n++) {
				int[] step = spiral(n);
				int x = cx + step[0], z = cz + step[1];
				BlockPos feet = roofed ? floor(level, x, z, Mth.floor(want.y), lo, hi) : top(level, x, z, lo, hi, pass == 0);
				ArsenalStanding.End end = feet == null ? null : ArsenalStanding.facing(level, feet, yaw);
				if (end != null) {
					return end;
				}
			}
		}
		return null;
	}

	/** The {@code n}th step of a square spiral out from the middle: nearest first, no step twice. */
	static int[] spiral(int n) {
		if (n == 0) {
			return new int[] {0, 0};
		}
		int r = (int) Math.ceil((Math.sqrt(n + 1.0) - 1.0) / 2.0);
		int along = n - (2 * r - 1) * (2 * r - 1), side = along / (2 * r), at = along % (2 * r);
		return switch (side) {
			case 0 -> new int[] {r, at - r + 1};
			case 1 -> new int[] {r - 1 - at, r};
			case 2 -> new int[] {-r, r - 1 - at};
			default -> new int[] {at - r + 1, -r};
		};
	}

	/** Where to stand on top of the column at (x, z): under open sky, or ({@code !open}) under its leaves. Null: water, or nothing to stand on. */
	private static @Nullable BlockPos top(ServerLevel level, int x, int z, int lo, int hi, boolean open) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			return null;
		}
		for (int i = chunk.getSectionIndex(hi - 1), least = chunk.getSectionIndex(lo); i >= least; i--) {
			LevelChunkSection section = chunk.getSection(i);
			if (section.hasOnlyAir()) {
				continue;
			}
			int base = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
			for (int y = 15; y >= 0; y--) {
				if (base + y >= hi || base + y < lo) {
					continue;
				}
				BlockState state = section.getBlockState(x & 15, y, z & 15);
				if (state.isAir()) {
					continue;
				}
				if (!state.getFluidState().isEmpty()) {
					return null;
				}
				BlockPos at = new BlockPos(x, base + y, z);
				boolean tree = state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS);
				if (tree && open) {
					return null;
				}
				if (tree || state.getCollisionShape(level, at).isEmpty()) {
					continue;
				}
				return stand(level, at.above(), hi) ? at.above() : null;
			}
		}
		return null;
	}

	/** The nearest floor over or under height {@code y} at (x, z). */
	private static @Nullable BlockPos floor(ServerLevel level, int x, int z, int y, int lo, int hi) {
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return null;
		}
		for (int d = 0; d <= UP_DOWN; d++) {
			for (int way = 1; way >= -1; way -= 2) {
				BlockPos feet = new BlockPos(x, y + d * way, z);
				if (feet.getY() > lo && feet.getY() < hi - 1 && stand(level, feet, hi)) {
					return feet;
				}
			}
		}
		return null;
	}

	/** Whether somebody can stand with their feet at {@code feet}: solid ground, and two blocks clear of everything but grass. */
	private static boolean stand(ServerLevel level, BlockPos feet, int hi) {
		BlockPos floor = feet.below();
		BlockState under = level.getBlockState(floor);
		return feet.getY() + 1 < hi && under.isFaceSturdy(level, floor, Direction.UP) && !under.is(BlockTags.LEAVES) && !under.is(Blocks.MAGMA_BLOCK)
			&& !under.is(BlockTags.CAMPFIRES) && clear(level, feet) && clear(level, feet.above());
	}

	private static boolean clear(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE) && !state.is(Blocks.POWDER_SNOW)
			&& !state.is(Blocks.SWEET_BERRY_BUSH) && !state.is(Blocks.WITHER_ROSE) && !state.is(Blocks.COBWEB);
	}
}
