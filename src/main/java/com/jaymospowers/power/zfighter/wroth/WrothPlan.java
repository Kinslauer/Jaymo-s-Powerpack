package com.jaymospowers.power.zfighter.wroth;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** One thing the {@link Wroth}'s people put up ({@link WrothBuilds}), or a piece of the joined land's ({@code pangaea.PangaeaCamps}), drawn a block at a time about its own middle, then turned to stand anywhere. */
public final class WrothPlan {
	private static final Map<String, BlockState> STATES = new HashMap<>();

	/** The blocks, from the lowest up, by where they stand from its middle (y 0 stands on the ground). */
	final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

	/** "minecraft:oak_log[axis=x]", "stone": the block state, or null if there's no such block here. */
	public static BlockState state(String text) {
		return STATES.computeIfAbsent(text, key -> {
			int open = key.indexOf('[');
			String id = open < 0 ? key : key.substring(0, open);
			Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElse(null);
			if (block == null) {
				return Blocks.AIR.defaultBlockState();
			}
			BlockState state = block.defaultBlockState();
			if (open >= 0) {
				for (String pair : key.substring(open + 1, key.length() - 1).split(",")) {
					String[] one = pair.split("=");
					Property<?> property = block.getStateDefinition().getProperty(one[0]);
					if (property != null) {
						state = with(state, property, one[1]);
					}
				}
			}
			return state;
		});
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
	}

	public WrothPlan put(int x, int y, int z, String block) {
		BlockState state = state(block);
		// (a mod's own block may not be there)
		if (!state.isAir() || block.equals("air")) {
			this.blocks.put(new BlockPos(x, y, z), state);
		}
		return this;
	}

	/** {@code block} from (x0, y0, z0) to (x1, y1, z1). */
	public WrothPlan fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
		for (int y = y0; y <= y1; y++) {
			for (int z = z0; z <= z1; z++) {
				for (int x = x0; x <= x1; x++) {
					this.put(x, y, z, block);
				}
			}
		}
		return this;
	}

	/** Where each block goes with its middle at {@code at}, turned by {@code turn}, the lowest first. */
	public Map<BlockPos, BlockState> at(BlockPos at, Rotation turn) {
		Map<BlockPos, BlockState> out = new LinkedHashMap<>();
		this.blocks.entrySet().stream().sorted(java.util.Comparator.comparingInt(e -> e.getKey().getY()))
			.forEach(e -> out.put(at.offset(e.getKey().rotate(turn)), e.getValue().rotate(turn)));
		return out;
	}
}
