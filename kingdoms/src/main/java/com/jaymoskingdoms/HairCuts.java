package com.jaymoskingdoms;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * How far down the body a hair texture reaches, and the names of hair cut shorter ({@link HairGrowth}). MCA draws hair
 * on the player skin layout, so hair that hangs down the back, or over the chest, is painted on the body's faces (twelve
 * rows from shoulder to hip). A texture cut to {@code n} rows keeps its head and the top {@code n} rows of its body and
 * loses the rest. The server only names the cut ({@code jaymoskingdoms:hair_cut/<rows>/<namespace>/<path>}); each client
 * makes it from whatever texture its resource packs give for the original ({@code client.HairCutTextures}), so a pack that
 * repaints MCA's hair is cut the same way. A beard is named the same way on the bangs
 * ({@code jaymoskingdoms:hair_beard/<stage>/<namespace>/<path>}, or {@code .../<stage>/-} with no bangs): the client paints
 * our beard texture for that stage over them, so it takes the hair's colour as MCA tints it.
 */
public final class HairCuts {
	/** The body's twelve rows, and the faces they're on (the body and its overlay: right side, front, left side, back). */
	public static final int BODY_ROWS = 12;
	/** Each body face's rectangle, x0, x1 and the y of its first row (base and overlay). */
	public static final int[][] BODY_FACES = {{16, 20, 20}, {20, 28, 20}, {28, 32, 20}, {32, 40, 20}, {16, 20, 36}, {20, 28, 36}, {28, 32, 36}, {32, 40, 36}};
	/** The tops of the body (the shoulders), base and overlay: x0, x1, y0, y1. */
	public static final int[][] BODY_TOPS = {{20, 28, 16, 20}, {20, 28, 32, 36}};
	static final String PREFIX = "hair_cut/", BEARD_PREFIX = "hair_beard/";
	/** A beard's stages: none, stubble, short, full; and the textures painted for each (on the head's outer layer). */
	public static final int NO_BEARD = 0, STUBBLE = 1, SHORT_BEARD = 2, FULL_BEARD = 3;
	public static final String[] BEARD_TEXTURES = {"", JaymosKingdoms.MOD_ID + ":skins/beard/stubble.png",
		JaymosKingdoms.MOD_ID + ":skins/beard/short.png", JaymosKingdoms.MOD_ID + ":skins/beard/full.png"};
	/** A beard with no bangs under it. */
	private static final String BARE = "-";
	/** A texture we can't read reaches all the way down (it's never cut). */
	private static final Map<String, Integer> NATURAL = new ConcurrentHashMap<>();

	private HairCuts() {
	}

	/** Whether {@code id} names hair we cut, or a beard we put on. */
	public static boolean isCut(@Nullable String id) {
		return id != null && (id.startsWith(JaymosKingdoms.MOD_ID + ":" + PREFIX) || id.startsWith(JaymosKingdoms.MOD_ID + ":" + BEARD_PREFIX));
	}

	private static boolean isBeard(String id) {
		return id.startsWith(JaymosKingdoms.MOD_ID + ":" + BEARD_PREFIX);
	}

	/** The texture {@code id} was cut from, or a beard was put on ({@code id} itself if it's neither; "" for a bare beard). */
	public static String original(@Nullable String id) {
		if (!isCut(id)) {
			return id == null ? "" : id;
		}
		String rest = id.substring((JaymosKingdoms.MOD_ID + ":" + (isBeard(id) ? BEARD_PREFIX : PREFIX)).length());
		int a = rest.indexOf('/'), b = a < 0 ? -1 : rest.indexOf('/', a + 1);
		return b < 0 ? "" : rest.substring(a + 1, b) + ":" + rest.substring(b + 1);
	}

	/** How many body rows {@code id} was cut to (-1 if it isn't a cut). */
	public static int rowsOf(@Nullable String id) {
		return isCut(id) && !isBeard(id) ? number(id, PREFIX) : -1;
	}

	/** The beard stage {@code id} carries (-1 if it isn't a beard). */
	public static int beardOf(@Nullable String id) {
		return isCut(id) && isBeard(id) ? number(id, BEARD_PREFIX) : -1;
	}

	private static int number(String id, String prefix) {
		String rest = id.substring((JaymosKingdoms.MOD_ID + ":" + prefix).length());
		try {
			return Integer.parseInt(rest.substring(0, rest.indexOf('/')));
		} catch (RuntimeException e) {
			return -1;
		}
	}

	/** A beard of {@code stage} on {@code bangs} (the bangs themselves for no beard). */
	public static String beard(@Nullable String bangs, int stage) {
		String tex = original(bangs);
		if (stage <= NO_BEARD || stage >= BEARD_TEXTURES.length) {
			return tex;
		}
		Identifier id = tex.isBlank() ? null : Identifier.tryParse(tex);
		if (!tex.isBlank() && id == null) {
			return tex;
		}
		return JaymosKingdoms.MOD_ID + ":" + BEARD_PREFIX + stage + "/" + (id == null ? BARE : id.getNamespace() + "/" + id.getPath());
	}

	/** {@code texture} cut to {@code rows} body rows: the texture itself when it doesn't reach that far (or can't be read). */
	public static String cut(@Nullable String texture, int rows) {
		String tex = original(texture);
		if (tex.isBlank()) {
			return "";
		}
		Identifier id = Identifier.tryParse(tex);
		if (id == null || rows >= natural(tex)) {
			return tex;
		}
		return JaymosKingdoms.MOD_ID + ":" + PREFIX + Math.max(0, rows) + "/" + id.getNamespace() + "/" + id.getPath();
	}

	/** How many rows of the body {@code texture} reaches (0: the head only; {@link #BODY_ROWS} if it can't be read). */
	public static int natural(@Nullable String texture) {
		String tex = original(texture);
		if (tex.isBlank()) {
			return 0;
		}
		return NATURAL.computeIfAbsent(tex, HairCuts::read);
	}

	private static int read(String tex) {
		Identifier id = Identifier.tryParse(tex);
		if (id == null) {
			return BODY_ROWS;
		}
		String path = "assets/" + id.getNamespace() + "/" + id.getPath();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			Optional<Path> found = mod.findPath(path);
			if (found.isEmpty() || !Files.isRegularFile(found.get())) {
				continue;
			}
			try (InputStream in = Files.newInputStream(found.get())) {
				BufferedImage image = ImageIO.read(in);
				return image == null ? BODY_ROWS : reach(image);
			} catch (Exception e) {
				return BODY_ROWS;
			}
		}
		return BODY_ROWS;
	}

	/** The lowest painted body row (+1) of a hair texture, read off any square size (MCA's are 64 wide). */
	private static int reach(BufferedImage image) {
		int scale = Math.max(1, image.getWidth() / 64);
		int most = 0;
		for (int[] face : BODY_FACES) {
			for (int row = 0; row < BODY_ROWS; row++) {
				for (int x = face[0]; x < face[1]; x++) {
					if (painted(image, x, face[2] + row, scale)) {
						most = Math.max(most, row + 1);
						break;
					}
				}
			}
		}
		return most;
	}

	private static boolean painted(BufferedImage image, int x, int y, int scale) {
		for (int dx = 0; dx < scale; dx++) {
			for (int dy = 0; dy < scale; dy++) {
				int px = x * scale + dx, py = y * scale + dy;
				if (px < image.getWidth() && py < image.getHeight() && (image.getRGB(px, py) >>> 24) > 0) {
					return true;
				}
			}
		}
		return false;
	}
}
