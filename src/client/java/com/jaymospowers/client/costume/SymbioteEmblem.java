package com.jaymospowers.client.costume;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeDesign;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The costume's emblem across a symbiote's chest and back (Andy, 2026-11-29: "the insignia should take whatever the
 * player made for their costume and enlargen it across the chest, default web users or possessed mobs get nothing
 * still"). On a host whose black or white symbiote has made their costume its own suit ({@link CostumeDesign#organic}),
 * the symbiote's big body (and its plain suit, when that shows) stays its own black or white, with the player's 16x16
 * emblem drawn large over the front and back of the torso. A host with no costume, a costume with no emblem, the red
 * strain and possessed mobs get nothing.
 * <p>
 * Drawn as an overlay over the same model (one more pass, cutout): for the big body through
 * {@code web_symbiote_hulk_chest.png} (tools/gen_symbiote_emblem_map.py: each texel's place on the body), so it wraps the
 * pecs, abs and back; for the plain suit straight onto the skin layout's torso. Made once per emblem and freed once
 * nothing has drawn it for a while, as the emblem's own texture is ({@link CostumeEmblems}).
 */
public final class SymbioteEmblem {
	/** The design whose emblem this player's symbiote wears now, on their render state (or null). */
	static final RenderStateDataKey<CostumeDesign> KEY = RenderStateDataKey.create(() -> "jaymospowers:symbiote_emblem");
	/** The big body's map (tools/gen_symbiote_emblem_map.py): where its coordinates start, and how many of its steps a pixel is. */
	private static final Identifier HULK_MAP = JaymosPowers.id("textures/entity/web_symbiote_hulk_chest.png");
	private static final float HULK_X0 = -12.75F, HULK_Y0 = 0.0F, HULK_UNIT = 10.0F;
	private static final int FRONT = 255, BACK = 128;
	/** Where the emblem sits on the big body (pixels, the body's space): across the pecs and down over the abs; the back the same. */
	private static final float HULK_LEFT = -9.0F, HULK_RIGHT = 9.0F, HULK_TOP = 1.0F, HULK_BOTTOM = 19.0F;
	/** The plain suit's overlay: the skin layout at this many texels a pixel, and the emblem over the top of the torso. */
	private static final int SUIT_SCALE = 4;
	private static final float SUIT_TOP = 0.0F, SUIT_BOTTOM = 7.5F;
	/** Unused this many client ticks: freed. Checked every {@link #SWEEP_TICKS}. */
	private static final int UNUSED_TICKS = 1200, SWEEP_TICKS = 200;

	private record Entry(@Nullable Identifier id, long[] lastUsed) {
	}

	private static final Map<String, Entry> MADE = new HashMap<>();
	private static long now;
	private static int counter;

	private SymbioteEmblem() {
	}

	static void init() {
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(SymbioteEmblem::tick);
	}

	/** From the costume's extract: the design whose emblem the symbiote of {@code player} wears, or none. */
	static void extract(Player player, AvatarRenderState state) {
		CostumeDesign worn = Costume.worn(player);
		state.setData(KEY, worn != null && worn.organic() && worn.hasEmblem() && Costume.symbioteShape(player) ? worn : null);
	}

	/** The overlay for the big body on {@code state}, or null if its symbiote wears no emblem. */
	public static @Nullable Identifier hulk(AvatarRenderState state) {
		CostumeDesign design = state.getData(KEY);
		return design == null ? null : texture(design, true);
	}

	/** The overlay for the plain suit on {@code state}, or null. */
	public static @Nullable Identifier suit(AvatarRenderState state) {
		CostumeDesign design = state.getData(KEY);
		return design == null ? null : texture(design, false);
	}

	/** The raw 16x16 emblem texture in the host's costume colours (for ported Blockbench symbiote suits), or null. */
	public static @Nullable Identifier raw(AvatarRenderState state) {
		CostumeDesign design = state.getData(KEY);
		if (design == null) {
			return null;
		}
		String key = "raw|" + design.emblem() + "|" + design.primary().getId() + "|" + design.secondary().getId();
		Entry entry = MADE.get(key);
		if (entry == null) {
			entry = new Entry(makeRaw(design), new long[1]);
			MADE.put(key, entry);
		}
		entry.lastUsed()[0] = now;
		return entry.id();
	}

	private static Identifier makeRaw(CostumeDesign design) {
		byte[] pixels = design.pixels();
		int sz = CostumeDesign.EMBLEM_SIZE;
		NativeImage out = new NativeImage(sz, sz, true);
		for (int y = 0; y < sz; y++) {
			for (int x = 0; x < sz; x++) {
				int c = design.colour(pixels[y * sz + x]);
				if (ARGB.alpha(c) != 0) {
					out.setPixel(x, y, c);
				}
			}
		}
		return register(out, "raw");
	}

	private static @Nullable Identifier texture(CostumeDesign design, boolean big) {
		String key = (big ? "hulk|" : "suit|") + design.emblem() + "|" + design.primary().getId() + "|" + design.secondary().getId();
		Entry entry = MADE.get(key);
		if (entry == null) {
			entry = new Entry(big ? makeHulk(design) : makeSuit(design), new long[1]);
			MADE.put(key, entry);
		}
		entry.lastUsed()[0] = now;
		return entry.id();
	}

	/** The emblem's colour at (u, v), 0-1 across it, or 0 (clear). */
	private static int sample(CostumeDesign design, byte[] pixels, float u, float v) {
		if (u < 0.0F || u >= 1.0F || v < 0.0F || v >= 1.0F) {
			return 0;
		}
		int x = (int)(u * CostumeDesign.EMBLEM_SIZE), y = (int)(v * CostumeDesign.EMBLEM_SIZE);
		return design.colour(pixels[y * CostumeDesign.EMBLEM_SIZE + x]);
	}

	private static @Nullable Identifier makeHulk(CostumeDesign design) {
		NativeImage map = read(HULK_MAP);
		if (map == null) {
			return null;
		}
		try {
			byte[] pixels = design.pixels();
			int w = map.getWidth(), h = map.getHeight();
			NativeImage out = new NativeImage(w, h, true);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int at = map.getPixel(x, y);
					if (ARGB.alpha(at) == 0) {
						continue;
					}
					float bx = HULK_X0 + ARGB.red(at) / HULK_UNIT, by = HULK_Y0 + ARGB.green(at) / HULK_UNIT;
					float u = (bx - HULK_LEFT) / (HULK_RIGHT - HULK_LEFT);
					// (seen from behind, the wearer's left is on your left: the back's emblem reads the right way round)
					if (ARGB.blue(at) < (FRONT + BACK) / 2) {
						u = 1.0F - u;
					}
					int c = sample(design, pixels, u, (by - HULK_TOP) / (HULK_BOTTOM - HULK_TOP));
					if (ARGB.alpha(c) != 0) {
						out.setPixel(x, y, c);
					}
				}
			}
			return register(out, "hulk");
		} finally {
			map.close();
		}
	}

	/** The plain suit is the player's skin layout (64x64): the torso's front at 20,20 and its back at 32,20, each 8 x 12. */
	private static Identifier makeSuit(CostumeDesign design) {
		byte[] pixels = design.pixels();
		int s = SUIT_SCALE;
		NativeImage out = new NativeImage(64 * s, 64 * s, true);
		for (int face = 0; face < 2; face++) {
			int fx = (face == 0 ? 20 : 32) * s, fy = 20 * s;
			for (int y = 0; y < 12 * s; y++) {
				for (int x = 0; x < 8 * s; x++) {
					float u = (x + 0.5F) / (8 * s);
					float v = ((y + 0.5F) / s - SUIT_TOP) / (SUIT_BOTTOM - SUIT_TOP);
					int c = sample(design, pixels, u, v);
					if (ARGB.alpha(c) != 0) {
						out.setPixel(fx + x, fy + y, c);
					}
				}
			}
		}
		return register(out, "suit");
	}

	private static Identifier register(NativeImage image, String kind) {
		Identifier id = JaymosPowers.id("symbiote_emblem/" + kind + "_" + counter++);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
		return id;
	}

	private static void tick(Minecraft minecraft) {
		now++;
		if (now % SWEEP_TICKS != 0) {
			return;
		}
		for (Iterator<Entry> it = MADE.values().iterator(); it.hasNext(); ) {
			Entry entry = it.next();
			if (now - entry.lastUsed()[0] > UNUSED_TICKS) {
				if (entry.id() != null) {
					minecraft.getTextureManager().release(entry.id());
				}
				it.remove();
			}
		}
	}

	private static @Nullable NativeImage read(Identifier texture) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream in = resource.get().open()) {
			return NativeImage.read(in);
		} catch (Exception e) {
			JaymosPowers.LOGGER.warn("Couldn't read {}", texture, e);
			return null;
		}
	}
}
