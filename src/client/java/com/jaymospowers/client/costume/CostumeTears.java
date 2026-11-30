package com.jaymospowers.client.costume;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

/**
 * A torn costume as it looks (CostumeWear: Andy, "costumes being made primarily of fabric should rip with damage in
 * progressing stages"): each pass's sheet cut to the stage it's worn to, from the piece's tear sheet
 * ({@code <piece>_tears.png}, tools/costume_gen: each texel's red is {@link #STEP} times the stage it rips at). Frayed,
 * the first rips are drawn as frayed cloth, darkened; from {@link #OPEN} (torn) they're holes, a darker frayed rim round
 * each. A rip in a box over the skin (the tear sheet's green) opens onto the cloth's dark inside ({@link #INSIDE}), not
 * a gap, so the skin stays hidden under the part and never clips through it; a rip in a tail, skirt or cape is a gap you
 * see through. Made once per sheet and stage, as the grime on
 * dirty armour is (ArmourGrimeTextures), and freed once nothing has drawn it for a while.
 */
final class CostumeTears {
	/** The tear sheet's step per stage, and the stage from which a rip is a hole (tools/costume_gen/core.py's TEAR_STEP, OPEN). */
	static final int STEP = 60, OPEN = 2;
	/** How dark frayed cloth and a hole's rim are drawn (times the cloth's own). */
	static final float FRAY = 0.55F;
	/** How dark the inside of a rip over the skin is drawn (times the cloth's own). */
	static final float INSIDE = 0.18F;
	/** Unused this many client ticks: freed. Checked every {@link #SWEEP_TICKS}. */
	private static final int UNUSED_TICKS = 1200, SWEEP_TICKS = 200;

	private record Entry(@Nullable Identifier id, long[] lastUsed) {
	}

	private static final Map<String, Entry> MADE = new HashMap<>();
	private static long now;
	private static int counter;

	private CostumeTears() {
	}

	/** {@code pass} (a piece's sheet) as it looks torn to {@code stage}, or itself whole (or with no tear sheet). */
	static Identifier texture(Identifier pass, int stage) {
		if (stage <= 0) {
			return pass;
		}
		String key = pass + "#" + stage;
		Entry entry = MADE.get(key);
		if (entry == null) {
			entry = new Entry(make(pass, stage), new long[1]);
			MADE.put(key, entry);
		}
		entry.lastUsed()[0] = now;
		return entry.id() == null ? pass : entry.id();
	}

	/** The tear sheet beside a pass's sheet: {@code ..._primary.png} → {@code ..._tears.png}. */
	static Identifier tears(Identifier pass) {
		String path = pass.getPath();
		int cut = path.lastIndexOf('_');
		return Identifier.fromNamespaceAndPath(pass.getNamespace(), path.substring(0, cut) + "_tears.png");
	}

	private static @Nullable Identifier make(Identifier pass, int stage) {
		NativeImage cloth = read(pass), rips = read(tears(pass));
		try {
			if (cloth == null || rips == null || rips.getWidth() != cloth.getWidth() || rips.getHeight() != cloth.getHeight()) {
				return null;
			}
			int w = cloth.getWidth(), h = cloth.getHeight();
			NativeImage out = new NativeImage(w, h, false);
			boolean[] hole = new boolean[w * h], inside = new boolean[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int at = rips.getPixel(x, y);
					int rip = ARGB.alpha(at) == 0 ? 0 : ARGB.red(at) / STEP;
					hole[y * w + x] = rip > 0 && rip <= stage && stage >= OPEN;
					inside[y * w + x] = hole[y * w + x] && ARGB.green(at) > 0;
				}
			}
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int c = cloth.getPixel(x, y);
					if (inside[y * w + x] && ARGB.alpha(c) != 0) {
						// over the skin: the cloth's dark inside shows through the rip
						out.setPixel(x, y, ARGB.color(ARGB.alpha(c), (int)(ARGB.red(c) * INSIDE), (int)(ARGB.green(c) * INSIDE),
							(int)(ARGB.blue(c) * INSIDE)));
						continue;
					}
					if (hole[y * w + x] || ARGB.alpha(c) == 0) {
						out.setPixel(x, y, 0);
						continue;
					}
					int at = rips.getPixel(x, y);
					int rip = ARGB.alpha(at) == 0 ? 0 : ARGB.red(at) / STEP;
					boolean frayed = rip > 0 && rip <= stage
						|| x > 0 && hole[y * w + x - 1] || x < w - 1 && hole[y * w + x + 1] || y > 0 && hole[(y - 1) * w + x] || y < h - 1 && hole[(y + 1) * w + x];
					out.setPixel(x, y, frayed ? ARGB.color(ARGB.alpha(c), (int)(ARGB.red(c) * FRAY), (int)(ARGB.green(c) * FRAY), (int)(ARGB.blue(c) * FRAY)) : c);
				}
			}
			Identifier id = JaymosPowers.id("costume_torn/" + counter++);
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, out));
			return id;
		} finally {
			if (cloth != null) {
				cloth.close();
			}
			if (rips != null) {
				rips.close();
			}
		}
	}

	/** Every client tick: frees the torn sheets nothing has drawn for a while. */
	static void tick(Minecraft minecraft) {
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
			JaymosPowers.LOGGER.warn("Couldn't read costume texture {}", texture, e);
			return null;
		}
	}
}
