package com.jaymospowers.power.zfighter.farshore.land;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What a {@link LandPiece} is made of: columns, each with how high its top is over the piece's own ground, and the blocks that show. */
public final class LandShape {
	/** A block, by its lowest corner, from the piece's first corner; its ground's top is at 0. */
	public record Cell(int x, int y, int z, BlockState state) {
	}

	/** How deep a piece goes under its ground (blocks). */
	static final int DEEP = 2;

	public final int wide, across;
	private final int[] tops;
	public final List<Cell> cells;

	private LandShape(int wide, int across) {
		this.wide = wide;
		this.across = across;
		this.tops = new int[wide * across];
		this.cells = new ArrayList<>();
	}

	/** How high the top of column {@code x}, {@code z} is. */
	public int top(int x, int z) {
		return this.tops[x * this.across + z];
	}

	/** Whether there's a column there at all. */
	public boolean has(int x, int z) {
		return x >= 0 && z >= 0 && x < this.wide && z < this.across;
	}

	/** Real ground, {@code tops} high; its blocks are the world's own, so none are kept. */
	static LandShape ground(int wide, int across, byte[] tops) {
		LandShape shape = new LandShape(wide, across);
		for (int i = 0; i < shape.tops.length && i < tops.length; i++) {
			shape.tops[i] = tops[i];
		}
		return shape;
	}

	/** Hide with a rib along one side: something flat to stand on, a step to jump, and a wall to walk into. */
	static LandShape trial(int wide, int across) {
		LandShape shape = new LandShape(wide, across);
		BlockState hide = Blocks.COARSE_DIRT.defaultBlockState(), fold = Blocks.PACKED_MUD.defaultBlockState(), bone = Blocks.BONE_BLOCK.defaultBlockState();
		for (int x = 0; x < wide; x++) {
			for (int z = 0; z < across; z++) {
				int top = z == 0 ? 3 : z == 1 ? 1 : 0;
				shape.tops[x * across + z] = top;
				boolean rim = x == 0 || z == 0 || x == wide - 1 || z == across - 1;
				for (int y = top - 1; y >= -DEEP; y--) {
					// (what's shut in all round isn't kept: nobody will see it. A swell bares the side of the column's top block and no more)
					if (rim || y == top - 1 || y == -DEEP || y >= 0) {
						shape.cells.add(new Cell(x, y, z, z == 0 ? bone : (x * 7 + z * 13) % 5 == 0 ? fold : hide));
					}
				}
			}
		}
		return shape;
	}
}
