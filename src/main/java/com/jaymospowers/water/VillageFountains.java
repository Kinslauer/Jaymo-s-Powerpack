package com.jaymospowers.water;

import com.jaymospowers.core.Loaded;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Epic Structures' plains streets/crossroad_01 has a waterlogged finial and sixty flowing cells.
 * Finite flow drains the column into the street. Keep just this pattern while the masonry is intact.
 * Positions are relative to the foot of the pillar, one block above the basin floor.
 */
public final class VillageFountains {
	private static final Set<BlockPos> PENDING = new HashSet<>();
	private static final Set<BlockPos> ACTIVE = new HashSet<>();
	private static final LongOpenHashSet HELD = new LongOpenHashSet();
	private static final List<Jet> WATER = water();

	private record Jet(BlockPos offset, int depth) {}

	private VillageFountains() {}

	public static void init() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (level.dimension() == Level.OVERWORLD) {
				// findBlocks skips sections without the wall in their palette. Only read this chunk here.
				chunk.findBlocks(s -> s.is(Blocks.ANDESITE_WALL), (pos, state) -> {
					if (chunk.getBlockState(pos.above()).is(Blocks.SPRUCE_TRAPDOOR) && chunk.getBlockState(pos.below()).is(Blocks.ANDESITE)) {
						PENDING.add(pos.below(5));
					}
				});
			}
		});
		ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
			if (level.dimension() == Level.OVERWORLD) {
				PENDING.removeIf(p -> ChunkPos.containing(p).equals(chunk.getPos()));
				ACTIVE.removeIf(p -> {
					if (!ChunkPos.containing(p).equals(chunk.getPos())) {
						return false;
					}
					release(level, p, false);
					return true;
				});
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(VillageFountains::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			ACTIVE.clear();
			HELD.clear();
		});
	}

	public static boolean held(LevelAccessor level, BlockPos pos) {
		return !HELD.isEmpty() && level instanceof ServerLevel server && server.dimension() == Level.OVERWORLD && HELD.contains(pos.asLong());
	}

	private static void tick(ServerLevel level) {
		if (level.dimension() != Level.OVERWORLD || (PENDING.isEmpty() && ACTIVE.isEmpty())) {
			return;
		}
		if (level.getGameTime() % 100 == 0) {
			ACTIVE.removeIf(p -> {
				if (!loaded(level, p)) {
					release(level, p, false);
					PENDING.add(p);
					return true;
				}
				if (intact(level, p)) {
					return false;
				}
				release(level, p, true);
				return true;
			});
		}
		if (!PENDING.isEmpty() && level.getGameTime() % 10 == 0) {
			PENDING.removeIf(p -> {
				if (!loaded(level, p)) {
					return false;
				}
				if (intact(level, p) && ACTIVE.add(p)) {
					fill(level, p);
				}
				return true;
			});
		}
	}

	private static boolean loaded(ServerLevel level, BlockPos p) {
		return Loaded.made(level, p.getX() - 4, p.getZ() - 4, p.getX() + 4, p.getZ() + 4);
	}

	private static boolean intact(ServerLevel level, BlockPos p) {
		if (!level.getBlockState(p.above(5)).is(Blocks.ANDESITE_WALL) || !level.getBlockState(p.above(6)).is(Blocks.SPRUCE_TRAPDOOR)) {
			return false;
		}
		for (int y = 0; y < 5; y++) {
			if (!level.getBlockState(p.above(y)).is(Blocks.ANDESITE)) {
				return false;
			}
		}
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				int edge = Math.max(Math.abs(x), Math.abs(z)), sum = Math.abs(x) + Math.abs(z);
				if (edge == 1 && !level.getBlockState(p.offset(x, 2, z))
					.is(sum == 1 ? Blocks.POLISHED_ANDESITE_STAIRS : Blocks.POLISHED_ANDESITE_SLAB)) {
					return false;
				}
				if (edge == 4 && sum <= 5 && !level.getBlockState(p.offset(x, 0, z)).is(Blocks.POLISHED_ANDESITE_STAIRS)) {
					return false;
				}
				if (edge == 3 && sum >= 5 && !level.getBlockState(p.offset(x, 0, z)).is(Blocks.POLISHED_ANDESITE)) {
					return false;
				}
				if (sum > 0 && sum <= 4 && edge <= 3 && !level.getBlockState(p.offset(x, -1, z))
					.is(edge == 3 || sum == 4 ? Blocks.POLISHED_ANDESITE : Blocks.ANDESITE)) {
					return false;
				}
			}
		}
		return true;
	}

	private static List<Jet> water() {
		List<Jet> jets = new ArrayList<>();
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				int sum = Math.abs(x) + Math.abs(z);
				if (sum == 0 || sum > 4) {
					continue;
				}
				boolean axis = x == 0 || z == 0;
				int depth = axis && sum == 2 ? 8 : sum % 2 == 0 ? 2 : 1;
				jets.add(new Jet(new BlockPos(x, 0, z), depth));
				if (axis && (sum == 1 || sum == 2)) {
					int top = sum == 1 ? 5 : 3;
					for (int y = top - 2; y <= top; y++) {
						jets.add(new Jet(new BlockPos(x, y, z), y == top ? 1 : 8));
					}
				}
			}
		}
		return jets;
	}

	private static void fill(ServerLevel level, BlockPos p) {
		BlockPos cap = p.above(5);
		HELD.add(cap.asLong());
		level.setBlock(cap, level.getBlockState(cap).setValue(BlockStateProperties.WATERLOGGED, true), Block.UPDATE_CLIENTS);
		for (Jet jet : WATER) {
			BlockPos at = p.offset(jet.offset());
			BlockState state = level.getBlockState(at);
			if (state.isAir() || state.is(Blocks.WATER)) {
				HELD.add(at.asLong());
				level.setBlock(at, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, jet.depth()), Block.UPDATE_CLIENTS);
			}
		}
	}

	private static void release(ServerLevel level, BlockPos p, boolean resume) {
		BlockPos cap = p.above(5);
		if (HELD.remove(cap.asLong()) && resume && level.getFluidState(cap).is(net.minecraft.tags.FluidTags.WATER)) {
			level.scheduleTick(cap, level.getFluidState(cap).getType(), 1);
		}
		for (Jet jet : WATER) {
			BlockPos at = p.offset(jet.offset());
			if (HELD.remove(at.asLong()) && resume && level.getBlockState(at).is(Blocks.WATER)) {
				level.scheduleTick(at, level.getFluidState(at).getType(), 1);
			}
		}
	}
}
