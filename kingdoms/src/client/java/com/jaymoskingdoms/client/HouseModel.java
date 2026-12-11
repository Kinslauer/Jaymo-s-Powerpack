package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HouseView;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A building sent for {@link HouseViewScreen}: its blocks in a grid, and where it can be cut open. A cut is the highest
 * layer shown: one under each floor above the ground floor (a floor is a layer laid nearly all over the house's
 * footprint), so each floor shows with its rooms open from above, then the whole house. A building with no floors found
 * (a tower, a mill) is cut layer by layer instead.
 */
final class HouseModel {
	/** A layer counts as a floor when this share of the footprint's columns has a block in it. */
	static final float FLOOR_SHARE = 0.6F;

	final Component title;
	final int w, h, d;
	final BlockState[] palette;
	/** Cells, x fastest, then z, then y: 0 for nothing, else a palette index + 1. */
	final int[] cells;
	/** The cuts (highest layer shown), lowest first; the last is the whole building. */
	final int[] cuts;
	/** The cuts are floors (else layers). */
	final boolean floors;
	/** It was too big to be sent: only its name and size are known. */
	final boolean tooBig;
	/** Palette entries that hide what's behind them (blocks all walled in by these aren't drawn). */
	private final boolean[] solid;
	private @Nullable BlockModelRenderState[] renders;

	private HouseModel(HouseView.Model m) {
		this.title = m.title();
		this.w = m.w();
		this.h = m.h();
		this.d = m.d();
		this.palette = new BlockState[m.palette().length];
		this.solid = new boolean[this.palette.length];
		for (int i = 0; i < this.palette.length; i++) {
			this.palette[i] = Block.stateById(m.palette()[i]);
			this.solid[i] = this.palette[i].canOcclude();
		}
		this.tooBig = this.palette.length == 0 && (long)this.w * this.h * this.d > 0;
		this.cells = m.cells().length == this.w * this.h * this.d ? m.cells() : new int[0];
		int[] floorCuts = this.cells.length == 0 ? new int[0] : floorCuts();
		this.floors = floorCuts.length > 1;
		if (this.floors) {
			this.cuts = floorCuts;
		} else {
			this.cuts = new int[Math.max(1, this.h)];
			for (int y = 0; y < this.cuts.length; y++) {
				this.cuts[y] = y;
			}
		}
	}

	static HouseModel of(HouseView.Model m) {
		return new HouseModel(m);
	}

	boolean empty() {
		return this.cells.length == 0;
	}

	int at(int x, int y, int z) {
		return this.cells[(y * this.d + z) * this.w + x];
	}

	/** Whether the block at x, y, z is walled in on all six sides by solid blocks shown under cut {@code top}. */
	boolean hidden(int x, int y, int z, int top) {
		if (x == 0 || y == 0 || z == 0 || x == this.w - 1 || y >= top || z == this.d - 1) {
			return false;
		}
		return solidAt(x - 1, y, z) && solidAt(x + 1, y, z) && solidAt(x, y - 1, z) && solidAt(x, y + 1, z) && solidAt(x, y, z - 1) && solidAt(x, y, z + 1);
	}

	private boolean solidAt(int x, int y, int z) {
		int v = at(x, y, z);
		return v > 0 && this.solid[v - 1];
	}

	/** The block model of palette entry {@code i}, resolved the first time it's drawn (on the render thread). */
	@Nullable BlockModelRenderState render(int i) {
		if (this.renders == null) {
			this.renders = new BlockModelRenderState[this.palette.length];
		}
		BlockModelRenderState r = this.renders[i];
		if (r == null) {
			r = new BlockModelRenderState();
			new BlockModelResolver(Minecraft.getInstance().getModelManager()).update(r, this.palette[i], BlockDisplayContext.create());
			this.renders[i] = r;
		}
		return r;
	}

	/** One cut under each floor above the lowest, then the whole building; fewer than two means no floors were found. */
	private int[] floorCuts() {
		boolean[] column = new boolean[this.w * this.d];
		int[] count = new int[this.h];
		for (int y = 0; y < this.h; y++) {
			for (int z = 0; z < this.d; z++) {
				for (int x = 0; x < this.w; x++) {
					if (at(x, y, z) > 0) {
						count[y]++;
						column[z * this.w + x] = true;
					}
				}
			}
		}
		int footprint = 0;
		for (boolean c : column) {
			footprint += c ? 1 : 0;
		}
		int need = Math.max(4, (int)Math.ceil(footprint * FLOOR_SHARE));
		// a floor's surface: the top layer of a run of full layers
		List<Integer> surfaces = new ArrayList<>();
		for (int y = 0; y < this.h; y++) {
			if (count[y] >= need && (y + 1 >= this.h || count[y + 1] < need)) {
				surfaces.add(y);
			}
		}
		List<Integer> cuts = new ArrayList<>();
		for (int k = 1; k < surfaces.size(); k++) {
			int cut = surfaces.get(k) - 1;
			// (a cut needs a storey under it: a full layer just over the last one is a thick floor or a roof's base)
			if (cut > surfaces.get(k - 1) + 1 && (cuts.isEmpty() || cut > cuts.getLast())) {
				cuts.add(cut);
			}
		}
		if (cuts.isEmpty() || cuts.getLast() < this.h - 1) {
			cuts.add(this.h - 1);
		}
		return cuts.stream().mapToInt(Integer::intValue).toArray();
	}
}
