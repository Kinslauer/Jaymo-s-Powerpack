package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.voxel.VoxelCube;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/**
 * The colours the swarm would give your legs: every pixel of your legs' skin as you were last drawn (the trousers layer
 * over the leg where it shows), sorted from the hips down, with leggings and boots worn over them in their own colours. The
 * legs form's cloud and the six legs take their cubes' colours from here (Andy's pick: "the same colours your swarm uses
 * now, with worn leggings and boots still mixed in"), so they are made of what your legs were made of.
 */
public final class LegPalette {
	private LegPalette() {
	}

	/** Bands from the hips (0) down to the feet. */
	private static final int BANDS = 12;
	/** Read afresh this often (nanoseconds): a change of trousers shows within a second. */
	private static final long REFRESH = 1_000_000_000L;

	private record Entry(int[][] bands, long madeAt) {
	}

	private static final Map<Integer, Entry> CACHE = new HashMap<>();
	private static final Map<Identifier, Pixels.@Nullable Image> IMAGES = new HashMap<>();
	private static long imagesAt;

	/**
	 * A colour for a cube at {@code f} down the legs (0 hips, 1 feet), picked among that band's by {@code hash}; or
	 * {@code fallback} if this player's legs couldn't be read.
	 */
	public static int at(final int entityId, final float f, final int hash, final int fallback) {
		final int[][] bands = bands(entityId);
		if (bands == null) {
			return fallback;
		}
		final int band = Math.max(0, Math.min(BANDS - 1, (int) (f * BANDS)));
		final int[] colors = bands[band];
		return colors.length == 0 ? fallback : colors[(hash & 0x7FFFFFFF) % colors.length];
	}

	public static void clear() {
		CACHE.clear();
		SKINS.clear();
		GEAR.clear();
		IMAGES.clear();
	}

	private static int @Nullable [][] bands(final int entityId) {
		final long now = System.nanoTime();
		final Entry entry = CACHE.get(entityId);
		if (entry != null && now - entry.madeAt() < REFRESH) {
			return entry.bands();
		}
		if (now - imagesAt > REFRESH * 5) {
			IMAGES.clear(); // (a skin can be swapped for another under the same name)
			imagesAt = now;
		}
		final int[][] made = read(entityId);
		if (made == null && entry != null) {
			// (not drawn this moment: keep what was read last)
			CACHE.put(entityId, new Entry(entry.bands(), now));
			return entry.bands();
		}
		if (made != null) {
			CACHE.put(entityId, new Entry(made, now));
		} else {
			CACHE.remove(entityId);
		}
		if (CACHE.size() > 64) {
			CACHE.entrySet().removeIf(e -> now - e.getValue().madeAt() > REFRESH * 30);
			SKINS.keySet().removeIf(id -> !CACHE.containsKey(id));
		}
		return made;
	}

	/** One pixel of a leg: how far down (model pixels), its colour, and how far out it sits (higher covers lower). */
	private record Sample(float y, int color, int cover) {
	}

	/** One picture a player's body is drawn in (the skin; with MCA also its clothes), with its model and tint. */
	private record Skin(HumanoidModel<?> model, Identifier texture, int color) {
	}

	/** Per player, the pictures their body was drawn in, in the order drawn (later ones lie over earlier ones). */
	private static final Map<Integer, List<Skin>> SKINS = new HashMap<>();

	/** Notes a picture a player's body is drawn in (only for players whose legs are nanites now: see NaniteTail). */
	public static void note(final int entityId, final HumanoidModel<?> model, final @Nullable Identifier texture, final int color) {
		if (texture == null || !NaniteTail.active(entityId)) {
			return;
		}
		final List<Skin> skins = SKINS.computeIfAbsent(entityId, id -> new ArrayList<>());
		for (int i = 0; i < skins.size(); i++) {
			final Skin was = skins.get(i);
			if (was.texture().equals(texture)) {
				if (was.model() != model || was.color() != color) {
					skins.set(i, new Skin(model, texture, color));
					CACHE.remove(entityId);
				}
				return;
			}
		}
		if (skins.size() < 6) {
			skins.add(new Skin(model, texture, color));
			CACHE.remove(entityId);
		}
	}

	private static int @Nullable [][] read(final int entityId) {
		final List<Skin> skins = SKINS.get(entityId);
		if (skins == null) {
			return null;
		}
		final List<Sample> samples = new ArrayList<>();
		for (int index = 0; index < skins.size(); index++) {
			final Skin skin = skins.get(index);
			final Pixels.Image image = IMAGES.computeIfAbsent(skin.texture(), Pixels::read);
			if (image == null || image.width() == 0) {
				continue;
			}
			collect(skin.model().leftLeg, image, skin.color(), index * 4, 0, samples);
			collect(skin.model().rightLeg, image, skin.color(), index * 4, 0, samples);
		}
		if (samples.isEmpty()) {
			return null;
		}
		float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
		for (Sample s : samples) {
			top = Math.min(top, s.y());
			bottom = Math.max(bottom, s.y());
		}
		final float span = Math.max(1.0F, bottom - top);
		// per band, the outermost thing that shows there (boots over trousers over skin), if enough of it shows
		final int[] best = new int[BANDS];
		final int[] bestCount = new int[BANDS];
		final Map<Long, Integer> counts = new HashMap<>();
		for (Sample s : samples) {
			final int band = band(s.y(), top, span);
			counts.merge((long) band << 32 | s.cover(), 1, Integer::sum);
		}
		for (Map.Entry<Long, Integer> e : counts.entrySet()) {
			final int band = (int) (e.getKey() >> 32);
			final int cover = (int) (long) e.getKey();
			if (e.getValue() >= 3 && (bestCount[band] == 0 || cover > best[band])) {
				best[band] = cover;
				bestCount[band] = e.getValue();
			}
		}
		final List<List<Integer>> lists = new ArrayList<>();
		for (int b = 0; b < BANDS; b++) {
			lists.add(new ArrayList<>());
		}
		for (Sample s : samples) {
			final int band = band(s.y(), top, span);
			if (bestCount[band] > 0 && s.cover() == best[band]) {
				lists.get(band).add(s.color());
			}
		}
		final int[][] bands = new int[BANDS][];
		for (int b = 0; b < BANDS; b++) {
			// an empty band (a gap in odd models) borrows the nearest one's colours
			List<Integer> list = lists.get(b);
			for (int d = 1; list.isEmpty() && d < BANDS; d++) {
				if (b - d >= 0 && !lists.get(b - d).isEmpty()) {
					list = lists.get(b - d);
				} else if (b + d < BANDS && !lists.get(b + d).isEmpty()) {
					list = lists.get(b + d);
				}
			}
			bands[b] = list.stream().mapToInt(Integer::intValue).toArray();
		}
		return bands;
	}

	private static int band(final float y, final float top, final float span) {
		return Math.max(0, Math.min(BANDS - 1, (int) ((y - top) / span * BANDS)));
	}

	/** Every solid pixel of {@code part} and the parts under it (trousers layers count as further out than the leg). */
	private static void collect(final ModelPart part, final Pixels.Image image, final int tint, final int cover, final int depth, final List<Sample> out) {
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		for (ModelPart.Cube cube : access.nanotech$getCubes()) {
			final VoxelCube voxels = VoxelCube.of(cube);
			final float[] d = voxels.data;
			for (int v = 0; v < voxels.count; v++) {
				final int o = v * VoxelCube.STRIDE;
				final int color = sample(image, d, o);
				if (color != 0) {
					// (the part's own offset is left out: legs hang from their hip, so y runs hips to feet the same in every model)
					out.add(new Sample(d[o + 1], tinted(color, tint), cover + depth));
				}
			}
		}
		for (ModelPart child : access.nanotech$getChildren().values()) {
			collect(child, image, tint, cover, Math.min(3, depth + 1), out);
		}
	}

	/** The pixel's colour on its first face that shows, or 0 if none does. */
	private static int sample(final Pixels.Image image, final float[] d, final int o) {
		for (int face = 0; face < VoxelCube.FACE_COUNT; face++) {
			final float u = d[o + VoxelCube.UV + face * 2], v = d[o + VoxelCube.UV + face * 2 + 1];
			final int x = Math.max(0, Math.min(image.width() - 1, (int) (u * image.width())));
			final int y = Math.max(0, Math.min(image.height() - 1, (int) (v * image.height())));
			final int argb = image.at(x, y);
			if ((argb >>> 24) >= 26) {
				return argb | 0xFF000000;
			}
		}
		return 0;
	}

	private static int tinted(final int color, final int tint) {
		if ((tint & 0xFFFFFF) == 0xFFFFFF) {
			return color;
		}
		final int r = ((color >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255;
		final int g = ((color >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255;
		final int b = (color & 0xFF) * (tint & 0xFF) / 255;
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/**
	 * Colours for the cubes of a stream at {@code f} down the legs: what's worn there (now and then a nanite showing through),
	 * else your legs' own, each a shade lighter or darker than the next; {@code fallback} where nothing can be read.
	 */
	public static CubeStream.Paint paint(final @Nullable Player player, final int entityId, final int fallback) {
		final Integer legs = player == null ? null : gear(player, EquipmentSlot.LEGS), feet = player == null ? null : gear(player, EquipmentSlot.FEET);
		return (f, hash) -> {
			final Integer worn = f < 0.62F ? legs : feet;
			final int base = worn != null && (hash >> 5) % 6 != 0 ? worn : at(entityId, f, hash >>> 3, fallback) & 0xFFFFFF;
			return NanoCubes.shade(base, hash);
		};
	}

	// ---- leggings and boots, as cubes of their own colour in the tail and the six legs (Andy's pick a5) ---------------------------------------

	private static final Map<Identifier, Integer> GEAR = new HashMap<>();

	/** The colour of what's worn in {@code slot} (its dye, else its worn picture's own average colour), or null for nothing shown. */
	private static @Nullable Integer gear(final Player player, final EquipmentSlot slot) {
		final ItemStack stack = player.getItemBySlot(slot);
		if (stack.isEmpty() || com.jaymospowers.core.HiddenArmor.hidden(player, slot)) {
			return null;
		}
		if (stack.has(DataComponents.DYED_COLOR)) {
			return DyedItemColor.getOrDefault(stack, 0xA06540) & 0xFFFFFF;
		}
		final Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable == null || equippable.assetId().isEmpty()) {
			return null;
		}
		final Identifier asset = equippable.assetId().get().identifier();
		final String layer = slot == EquipmentSlot.LEGS ? "humanoid_leggings" : "humanoid";
		final Identifier texture = asset.withPath(path -> "textures/entity/equipment/" + layer + "/" + path + ".png");
		final Integer color = GEAR.computeIfAbsent(texture, LegPalette::average);
		return color < 0 ? null : color;
	}

	/** The average colour of a texture's solid pixels (-1 if it can't be read). */
	private static Integer average(final Identifier texture) {
		final var resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isEmpty()) {
			return -1;
		}
		try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
			long r = 0, g = 0, b = 0, n = 0;
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					final int argb = image.getPixel(x, y);
					if ((argb >>> 24) < 128) {
						continue;
					}
					r += argb >> 16 & 0xFF;
					g += argb >> 8 & 0xFF;
					b += argb & 0xFF;
					n++;
				}
			}
			return n == 0 ? -1 : (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
		} catch (Exception e) {
			return -1;
		}
	}
}
