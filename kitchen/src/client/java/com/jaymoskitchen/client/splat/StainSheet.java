package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * The pictures of the stains: up to {@link #PAGES} sheets of 256 by 256, each cut into 16 by 16 slots, one slot for each
 * stained side of a block (one pixel for each sixteenth of the block, as the blocks' own pictures are). A slot holds only
 * how thickly each pixel is covered (white, more or less see-through); the colour, and how it darkens as it dries, comes
 * with the drawing, so drying never has to send a sheet again. Slot 0 of the first sheet is a round drop, for the drops
 * in flight, and slot 1 is solid white, for blood-tinted water. Only a sheet that was painted on goes back to the graphics card, at most {@link #UPLOADS_PER_FRAME} a frame.
 */
final class StainSheet {
	static final int SIZE = 256, TILE = 16, PER_ROW = SIZE / TILE, PER_PAGE = PER_ROW * PER_ROW, PAGES = 8;
	/** Every slot there is (slot 0 is the drop, slot 1 solid). */
	static final int SLOTS = PER_PAGE * PAGES;
	/** The first slot a stain may take. */
	static final int FIRST_STAIN = 2;
	/** Sheets sent to the graphics card in one frame, at most (the rest wait for the next). */
	static final int UPLOADS_PER_FRAME = 2;

	private static final DynamicTexture[] TEXTURES = new DynamicTexture[PAGES];
	private static final Identifier[] IDS = new Identifier[PAGES];
	private static final boolean[] DIRTY = new boolean[PAGES];
	private static int uploads;

	private StainSheet() {
	}

	static Identifier id(int page) {
		if (IDS[page] == null) {
			IDS[page] = JaymosKitchen.id("dynamic/blood_stains_" + page);
		}
		return IDS[page];
	}

	static int page(int slot) {
		return slot / PER_PAGE;
	}

	private static DynamicTexture texture(int page) {
		if (TEXTURES[page] == null) {
			int number = page;
			DynamicTexture texture = new DynamicTexture(() -> "kitchen blood stains " + number, SIZE, SIZE, true);
			for (int y = 0; y < SIZE; y++) {
				for (int x = 0; x < SIZE; x++) {
					texture.getPixels().setPixel(x, y, 0x00FFFFFF);
				}
			}
			if (page == 0) {
				drawDrop(texture);
				for (int y = 0; y < TILE; y++) {
					for (int x = 0; x < TILE; x++) {
						texture.getPixels().setPixel(TILE + x, y, 0xFFFFFFFF);
					}
				}
			}
			Minecraft.getInstance().getTextureManager().register(id(page), texture);
			TEXTURES[page] = texture;
			DIRTY[page] = true;
		}
		return TEXTURES[page];
	}

	/**
	 * The first sheet, made and sent to the graphics card if it isn't yet, for drawing with its solid slot (1) from outside
	 * the stains' own pass (the bits of flesh and the runs of {@code client.gore.blood}).
	 */
	static Identifier ready() {
		DynamicTexture texture = texture(0);
		if (DIRTY[0]) {
			texture.upload();
			DIRTY[0] = false;
			uploads++;
		}
		return id(0);
	}

	/** Slot 0: a soft round drop. */
	private static void drawDrop(DynamicTexture texture) {
		for (int y = 0; y < TILE; y++) {
			for (int x = 0; x < TILE; x++) {
				float dx = (x + 0.5F - TILE / 2.0F) / (TILE / 2.0F), dy = (y + 0.5F - TILE / 2.0F) / (TILE / 2.0F);
				float a = Math.clamp((1.0F - (dx * dx + dy * dy)) * 2.5F, 0.0F, 1.0F);
				texture.getPixels().setPixel(x, y, (Math.round(a * 255) << 24) | 0xFFFFFF);
			}
		}
	}

	/** How thickly pixel {@code x, y} (0 to 15) of {@code slot} is covered, 0 to 255. */
	static int cover(int slot, int x, int y) {
		DynamicTexture texture = TEXTURES[page(slot)];
		if (texture == null) {
			return 0;
		}
		return texture.getPixels().getPixel(x0(slot) + x, y0(slot) + y) >>> 24;
	}

	/** Covers pixel {@code x, y} of {@code slot} a little more: {@code amount} (0 to 1) of what's still bare. */
	static void paint(int slot, int x, int y, float amount) {
		if (x < 0 || y < 0 || x >= TILE || y >= TILE || amount <= 0.0F) {
			return;
		}
		int page = page(slot);
		DynamicTexture texture = texture(page);
		int px = x0(slot) + x, py = y0(slot) + y;
		float old = (texture.getPixels().getPixel(px, py) >>> 24) / 255.0F;
		float now = 1.0F - (1.0F - old) * (1.0F - Math.min(1.0F, amount));
		texture.getPixels().setPixel(px, py, (Math.round(now * 255) << 24) | 0xFFFFFF);
		DIRTY[page] = true;
	}

	/** Takes pixel {@code x, y} of {@code slot} down to {@code cover} (0 to 255) if it's more. */
	static void scrape(int slot, int x, int y, int cover) {
		if (x < 0 || y < 0 || x >= TILE || y >= TILE) {
			return;
		}
		int page = page(slot);
		DynamicTexture texture = TEXTURES[page];
		if (texture == null) {
			return;
		}
		int px = x0(slot) + x, py = y0(slot) + y;
		if ((texture.getPixels().getPixel(px, py) >>> 24) > cover) {
			texture.getPixels().setPixel(px, py, (Math.max(0, cover) << 24) | 0xFFFFFF);
			DIRTY[page] = true;
		}
	}

	/** Wipes {@code slot} bare, for its next stain. */
	static void clear(int slot) {
		int page = page(slot);
		if (TEXTURES[page] == null) {
			return;
		}
		for (int y = 0; y < TILE; y++) {
			for (int x = 0; x < TILE; x++) {
				TEXTURES[page].getPixels().setPixel(x0(slot) + x, y0(slot) + y, 0x00FFFFFF);
			}
		}
		DIRTY[page] = true;
	}

	/** Sends the sheets painted on since the last frame, a few a frame (call before drawing). */
	static void upload() {
		texture(0);
		int sent = 0;
		for (int page = 0; page < PAGES && sent < UPLOADS_PER_FRAME; page++) {
			if (DIRTY[page] && TEXTURES[page] != null) {
				TEXTURES[page].upload();
				DIRTY[page] = false;
				sent++;
				uploads++;
			}
		}
	}

	/** Sheets sent to the graphics card so far (for {@code /kitchenblood stats}). */
	static int uploads() {
		return uploads;
	}

	/** Sheets made so far. */
	static int pages() {
		int made = 0;
		for (DynamicTexture texture : TEXTURES) {
			if (texture != null) {
				made++;
			}
		}
		return made;
	}

	static int x0(int slot) {
		return (slot % PER_PAGE % PER_ROW) * TILE;
	}

	static int y0(int slot) {
		return (slot % PER_PAGE / PER_ROW) * TILE;
	}

	/** Across {@code slot}: {@code a} from 0 to 1. */
	static float u(int slot, float a) {
		return (x0(slot) + a * TILE) / SIZE;
	}

	/** Down {@code slot}: {@code b} from 0 to 1. */
	static float v(int slot, float b) {
		return (y0(slot) + b * TILE) / SIZE;
	}
}
