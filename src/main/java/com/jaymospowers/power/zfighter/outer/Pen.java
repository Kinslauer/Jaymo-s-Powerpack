package com.jaymospowers.power.zfighter.outer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** One chunk's blocks, written straight in; anything outside it is left alone. */
final class Pen {
	static final BlockState AIR = Blocks.AIR.defaultBlockState();

	final int x0, z0;
	private final int first, last;
	private final LevelChunkSection[] sections;

	Pen(ChunkAccess chunk) {
		this.x0 = chunk.getPos().getMinBlockX();
		this.z0 = chunk.getPos().getMinBlockZ();
		this.first = chunk.getMinY();
		this.last = chunk.getMaxY();
		this.sections = chunk.getSections();
	}

	/** Vanilla's block {@code id}, as it stands by itself (leaves never fall). */
	static BlockState block(String id) {
		Block block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
		if (block == Blocks.AIR && !id.equals("air")) {
			throw new IllegalStateException("no such block: " + id);
		}
		BlockState state = block.defaultBlockState();
		return state.hasProperty(LeavesBlock.PERSISTENT) ? state.setValue(LeavesBlock.PERSISTENT, true) : state;
	}

	private boolean in(int x, int y, int z) {
		return x >= this.x0 && x < this.x0 + 16 && z >= this.z0 && z < this.z0 + 16 && y >= this.first && y <= this.last;
	}

	/** Whether any of a square {@code reach} round ({@code x}, {@code z}) is in it. */
	boolean near(int x, int z, int reach) {
		return x + reach >= this.x0 && x - reach < this.x0 + 16 && z + reach >= this.z0 && z - reach < this.z0 + 16;
	}

	BlockState get(int x, int y, int z) {
		return this.in(x, y, z) ? this.sections[y - this.first >> 4].getBlockState(x & 15, y & 15, z & 15) : AIR;
	}

	void set(int x, int y, int z, BlockState state) {
		if (this.in(x, y, z)) {
			this.sections[y - this.first >> 4].setBlockState(x & 15, y & 15, z & 15, state, false);
		}
	}

	/** Only where there's nothing yet. */
	void grow(int x, int y, int z, BlockState state) {
		if (this.in(x, y, z) && this.get(x, y, z).isAir()) {
			this.set(x, y, z, state);
		}
	}
}
