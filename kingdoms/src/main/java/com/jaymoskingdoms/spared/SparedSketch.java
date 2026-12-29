package com.jaymoskingdoms.spared;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Something put up in the {@link Spared}, drawn a block at a time about its own middle: y 0 is the ground's top block, x goes east, z south. */
final class SparedSketch {
	private static final Map<String, BlockState> STATES = new ConcurrentHashMap<>();

	private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
	/** The same by the chunk they fall in, counted from the one the middle's in (the middle is always a chunk's), once it's drawn. */
	private Map<Long, List<Map.Entry<BlockPos, BlockState>>> chunks = Map.of();

	/** "oak_log[axis=x]", "stone": the block state; air if there's no such block here. */
	static BlockState state(String text) {
		return STATES.computeIfAbsent(text, key -> {
			int open = key.indexOf('[');
			Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(open < 0 ? key : key.substring(0, open))).orElse(Blocks.AIR);
			BlockState state = block.defaultBlockState();
			if (open >= 0) {
				for (String pair : key.substring(open + 1, key.length() - 1).split(",")) {
					String[] one = pair.split("=");
					Property<?> property = block.getStateDefinition().getProperty(one[0]);
					state = property == null ? state : with(state, property, one[1]);
				}
			}
			return state;
		});
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
	}

	SparedSketch put(int x, int y, int z, String block) {
		this.blocks.put(new BlockPos(x, y, z), state(block));
		return this;
	}

	/** {@code block} from one corner to the other. */
	SparedSketch fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
		for (int y = y0; y <= y1; y++) {
			for (int z = z0; z <= z1; z++) {
				for (int x = x0; x <= x1; x++) {
					this.put(x, y, z, block);
				}
			}
		}
		return this;
	}

	/** The four sides of a box, without its floor or its roof. */
	SparedSketch walls(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
		return this.fill(x0, y0, z0, x1, y1, z0, block).fill(x0, y0, z1, x1, y1, z1, block).fill(x0, y0, z0, x0, y1, z1, block).fill(x1, y0, z0, x1, y1, z1, block);
	}

	/** A flat round of {@code block}. */
	SparedSketch disc(int cx, int y, int cz, double r, String block) {
		int n = (int) Math.ceil(r);
		for (int x = -n; x <= n; x++) {
			for (int z = -n; z <= n; z++) {
				if (x * x + z * z <= r * r) {
					this.put(cx + x, y, cz + z, block);
				}
			}
		}
		return this;
	}

	/** It's all drawn. */
	SparedSketch done() {
		Map<Long, List<Map.Entry<BlockPos, BlockState>>> by = new HashMap<>();
		for (Map.Entry<BlockPos, BlockState> e : this.blocks.entrySet()) {
			// (the lamps, doors and plants after what holds them up: the order they were drawn in)
			by.computeIfAbsent(ChunkPos.pack(e.getKey().getX() + 8 >> 4, e.getKey().getZ() + 8 >> 4), k -> new ArrayList<>()).add(Map.entry(e.getKey(), e.getValue()));
		}
		this.chunks = by;
		return this;
	}

	/** What of it falls in the chunk {@code cx}, {@code cz} chunks from its middle's. */
	List<Map.Entry<BlockPos, BlockState>> in(int cx, int cz) {
		return this.chunks.getOrDefault(ChunkPos.pack(cx, cz), List.of());
	}

	/** Every block that's been asked for by a name nothing has (for the tests: it'd be left out). */
	static List<String> unknown() {
		return STATES.entrySet().stream().filter(e -> e.getValue().isAir() && !e.getKey().equals("air")).map(Map.Entry::getKey).toList();
	}

	/** Every block of it, by where it is from its middle. */
	Map<BlockPos, BlockState> all() {
		return this.blocks;
	}
}
