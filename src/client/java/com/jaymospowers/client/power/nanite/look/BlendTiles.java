package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.power.nanite.NaniteBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * The chameleon's picture sheet: the sides of the blocks seen behind a blended-in body, 16 by 16 texels each (tinted
 * and layered as the game shows them), so the cubes in front can wear exactly the part of the block behind them.
 * Tile 0 is plain white (for cubes drawn in one flat color). When the sheet fills up it starts over.
 */
public final class BlendTiles {
	private BlendTiles() {
	}

	public static final Identifier ID = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "dynamic/chameleon_tiles");
	private static final int SHEET = 512;
	private static final int TILE = 16;
	private static final int PER_ROW = SHEET / TILE;
	private static final int COUNT = PER_ROW * PER_ROW;

	private static DynamicTexture texture;
	/** Each block's sides at each level of detail: their tile numbers (0 = not on the sheet yet), by block picture. */
	private static final Map<Object, int[]> TILES = new HashMap<>();
	private static int used = 1;
	private static int generation;
	private static boolean changed;

	/** Counts up each time the sheet starts over (tiles from before are gone). */
	public static int generation() {
		return generation;
	}

	/**
	 * The tile holding one side of a block at one level of detail ({@code key}: which block picture; {@code mips}: its
	 * sides at every level, see ChameleonLook.Mips), putting it on the sheet if it's new (a level of detail past the first
	 * is drawn with each texel blown up to cover what it stands for); 0 if that side has nothing on it.
	 */
	static int tile(final Object key, final int[] mips, final int side, final int level) {
		int[] tiles = TILES.computeIfAbsent(key, k -> new int[6 * ChameleonLook.Mips.LEVELS]);
		final int slot = side * ChameleonLook.Mips.LEVELS + level;
		if (tiles[slot] == 0) {
			final DynamicTexture sheet = sheet();
			if (used >= COUNT) {
				// full: start over (every blended cube looks again)
				TILES.clear();
				used = 1;
				generation++;
				tiles = new int[6 * ChameleonLook.Mips.LEVELS];
				TILES.put(key, tiles);
			}
			final int width = TILE >> level;
			boolean any = false;
			for (int k = 0; k < width * width && !any; k++) {
				any = ChameleonLook.Mips.at(mips, side, level, k) != 0;
			}
			if (!any) {
				tiles[slot] = -1;
				return 0;
			}
			final int tile = used++;
			final NativeImage pixels = sheet.getPixels();
			final int x0 = (tile % PER_ROW) * TILE;
			final int y0 = (tile / PER_ROW) * TILE;
			for (int row = 0; row < TILE; row++) {
				for (int column = 0; column < TILE; column++) {
					pixels.setPixel(x0 + column, y0 + row, ChameleonLook.Mips.at(mips, side, level, (row >> level) * width + (column >> level)));
				}
			}
			tiles[slot] = tile;
			changed = true;
		}
		return Math.max(0, tiles[slot]);
	}

	private static DynamicTexture sheet() {
		if (texture == null) {
			texture = new DynamicTexture(() -> "nanotech chameleon tiles", SHEET, SHEET, true);
			for (int row = 0; row < TILE; row++) {
				for (int column = 0; column < TILE; column++) {
					texture.getPixels().setPixel(column, row, 0xFFFFFFFF);
				}
			}
			Minecraft.getInstance().getTextureManager().register(ID, texture);
			changed = true;
		}
		return texture;
	}

	/** Sends the sheet to the graphics card if anything was added (call before drawing with it). */
	public static void upload() {
		sheet();
		if (changed) {
			texture.upload();
			changed = false;
		}
	}

	/** Across a tile: {@code a} from 0 to 1. */
	public static float u(final int tile, final float a) {
		return ((tile % PER_ROW) * TILE + a * TILE) / SHEET;
	}

	/** Down a tile: {@code b} from 0 to 1. */
	public static float v(final int tile, final float b) {
		return ((tile / PER_ROW) * TILE + b * TILE) / SHEET;
	}

	/** Forget everything (a resource reload can change the block pictures). */
	public static void clear() {
		TILES.clear();
		used = 1;
		generation++;
	}
}
