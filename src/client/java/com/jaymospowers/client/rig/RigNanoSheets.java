package com.jaymospowers.client.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.nanite.look.Pixels;
import com.jaymospowers.power.nanite.form.Looks;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The layered plates' pictures with the chest light, eyes and pattern a nanite host picked for their suit (Andy's nanite pick
 * l1): the Rig's own paint and lights sheets, repainted where those sit. Made once for each choice, the first time someone
 * wears it, and dropped on leaving the world. The boxes are {@code tools/gen_rig.py}'s, as {@link RigSuitMesh} lays them out
 * (two pixels of the sheet to one of the model).
 */
final class RigNanoSheets {
	private RigNanoSheets() {
	}

	/** The plates (paintable greys) and the lights. */
	record Sheets(Identifier plates, Identifier lights) {
	}

	/** The parts of a look painted here (the rest are drawn, or built, elsewhere). */
	private static final Looks.Part[] PAINTED = {Looks.Part.CHEST, Looks.Part.EYES, Looks.Part.PATTERN};

	/** The reactor's front (3 by 3 on the model) and the whole of its box; the faceplate's front (8 by 8). */
	private static final int CORE_X = 2, CORE_Y = 98, CORE_SIZE = 6;
	private static final int CORE_BOX_X = 0, CORE_BOX_Y = 96, CORE_BOX_W = 16, CORE_BOX_H = 8;
	private static final int FACE_X = 8, FACE_Y = 40, FACE_SIZE = 16;
	/** The picked eyes sit where the visor's slit is, this much higher (model pixels) than on the suit's flat mask. */
	private static final float EYES_UP = 1.5F;

	/** The big plates the pattern runs over: their boxes on the sheet (u, v, width, height, depth), and how far down the limb they start. */
	private static final int[][] BOXES = {
		{108, 28, 4, 6, 1, 0}, {118, 28, 4, 6, 1, 0}, // the chest's halves
		{36, 48, 7, 2, 1, 6}, {52, 48, 6, 2, 1, 9}, // the abdomen
		{48, 36, 4, 2, 4, 11}, {64, 36, 4, 2, 4, 11}, // the belt
		{32, 28, 2, 7, 1, 0}, {38, 28, 2, 7, 1, 0}, // the back's wings
		{44, 28, 4, 3, 4, 0}, {60, 28, 4, 3, 4, 0}, // the pauldrons
		{76, 28, 4, 3, 4, 4}, {92, 28, 4, 3, 4, 4}, // the upper arms
		{68, 16, 4, 5, 4, 7}, {84, 16, 4, 5, 4, 7}, // the gauntlets
		{36, 16, 4, 5, 4, 0}, {52, 16, 4, 5, 4, 0}, // the thighs
		{108, 16, 4, 4, 4, 6}, {0, 28, 4, 4, 4, 6}, // the shins
		{80, 36, 4, 2, 4, 10}, {96, 36, 4, 2, 4, 10}, // the boots
	};
	/** The gap between the pattern's lines (sheet pixels), and how bright they are beside the suit's own lights. */
	private static final int PATTERN_GAP = 4;
	private static final int FAINT = 0xFF6E6E6E, LIT = 0xFFFFFFFF, DARK = 0xFF565656, BARE = 0xFFFFFFFF;

	private static final Map<Integer, Sheets> MADE = new HashMap<>();

	/** The sheets for this look, or null for the usual ones (nothing here picked, or the pictures can't be read). */
	static @Nullable Sheets of(final int looks) {
		int key = 0;
		for (final Looks.Part part : PAINTED) {
			key = part.with(key, part.in(looks));
		}
		return key == 0 ? null : MADE.computeIfAbsent(key, RigNanoSheets::make);
	}

	/** Drops them all (leaving a world: a resource pack may repaint the Rig before the next one). */
	static void clear() {
		if (MADE.isEmpty()) {
			return;
		}
		for (final Sheets made : MADE.values()) {
			if (made.plates() != RigSuit.PAINT_TEXTURES[0]) {
				Minecraft.getInstance().getTextureManager().release(made.plates());
				Minecraft.getInstance().getTextureManager().release(made.lights());
			}
		}
		MADE.clear();
	}

	private static Sheets make(final int looks) {
		final Pixels.Image plates = Pixels.read(RigSuit.PAINT_TEXTURES[0]);
		final Pixels.Image lights = Pixels.read(RigSuit.LIGHTS_TEXTURE);
		if (plates == null || lights == null || plates.width() != 256 || plates.height() != 128 || lights.width() != 256 || lights.height() != 128) {
			// (a resource pack's of another size: the usual sheets, whatever was picked)
			return new Sheets(RigSuit.PAINT_TEXTURES[0], RigSuit.LIGHTS_TEXTURE);
		}
		paint(looks, plates.argb(), lights.argb(), plates.width());
		return new Sheets(register("plates_" + looks, plates), register("lights_" + looks, lights));
	}

	/** Paints the look's chest light, eyes and pattern onto the two sheets ({@code wide} pixels across). */
	static void paint(final int looks, final int[] plates, final int[] lights, final int wide) {
		final int pattern = Looks.Part.PATTERN.in(looks);
		if (pattern != Looks.PATTERN_NONE) {
			for (final int[] box : BOXES) {
				pattern(pattern, box, lights, wide);
			}
		}
		final int chest = Looks.Part.CHEST.in(looks);
		if (chest != Looks.CHEST_CORE) {
			for (int y = CORE_BOX_Y; y < CORE_BOX_Y + CORE_BOX_H; y++) {
				for (int x = CORE_BOX_X; x < CORE_BOX_X + CORE_BOX_W; x++) {
					lights[y * wide + x] = 0;
				}
			}
			for (int y = 0; y < CORE_SIZE; y++) {
				for (int x = 0; x < CORE_SIZE; x++) {
					final int at = (CORE_Y + y) * wide + CORE_X + x;
					final boolean lit = Looks.chestShape(chest, x + 0.5F - CORE_SIZE / 2.0F, y + 0.5F - CORE_SIZE / 2.0F);
					plates[at] = DARK;
					lights[at] = lit ? LIT : 0;
				}
			}
		}
		final int eyes = Looks.Part.EYES.in(looks);
		if (eyes != Looks.EYES_SLITS) {
			for (int y = 0; y < FACE_SIZE; y++) {
				for (int x = 0; x < FACE_SIZE; x++) {
					final int at = (FACE_Y + y) * wide + FACE_X + x;
					final boolean lit = Looks.eyeShape(eyes, (x + 0.5F - FACE_SIZE / 2.0F) / 2.0F, (y + 0.5F) / 2.0F - FACE_SIZE / 2.0F + EYES_UP);
					if (lit) {
						plates[at] = DARK;
						lights[at] = LIT;
					} else if (lights[at] >>> 24 != 0) {
						// the usual slit, closed over with plate
						plates[at] = BARE;
						lights[at] = 0;
					}
				}
			}
		}
	}

	/** The pattern round one box's four sides (its top and bottom are left plain), where the sheet has no light of its own. */
	private static void pattern(final int pattern, final int[] box, final int[] lights, final int wide) {
		final int w = box[2], h = box[3], d = box[4];
		final int[] faces = {d, w, d, w};
		int u = box[0];
		for (final int face : faces) {
			if (face >= 2) {
				for (int y = 0; y < h * 2; y++) {
					for (int x = 0; x < face * 2; x++) {
						final int at = ((box[1] + d) * 2 + y) * wide + u * 2 + x;
						if (lights[at] >>> 24 == 0 && Looks.onPattern(pattern, x, y + box[5] * 2, face * 2, PATTERN_GAP)) {
							lights[at] = FAINT;
						}
					}
				}
			}
			u += face;
		}
	}

	private static Identifier register(final String name, final Pixels.Image image) {
		final Identifier id = JaymosPowers.id("rig/nano/" + name);
		final NativeImage picture = new NativeImage(image.width(), image.height(), true);
		for (int y = 0; y < image.height(); y++) {
			for (int x = 0; x < image.width(); x++) {
				picture.setPixel(x, y, image.at(x, y));
			}
		}
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, picture));
		return id;
	}
}
