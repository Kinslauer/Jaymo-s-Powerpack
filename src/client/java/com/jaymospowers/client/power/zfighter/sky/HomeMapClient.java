package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.HomeMap;
import com.jaymospowers.power.zfighter.HomeMapSeen;
import com.jaymospowers.power.zfighter.HomeMapTowns;
import com.jaymospowers.power.zfighter.HomeMapWeather;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Home's real land on its ball in deep space ({@link HomeMap}): the server's heights and biomes painted into a texture the
 * size of the map, with the game's own grass and water colours and a little hill shading, then laid on the ball by
 * {@link HighSkyClient}. Till the map arrives (and in a world whose server has none) the painted ball shows instead.
 * <p>
 * The colours follow Cubism's planet map (MIT, Coolpick; see {@code licenses/cubism}): water by its biome's colour, darker
 * the deeper; snow on cold biomes and high ground; bare ground for the few biomes whose top isn't grass; grass elsewhere.
 * Explored land shows its real top blocks' map colours instead ({@link HomeMapSeen}), shaded the same.
 */
public final class HomeMapClient {
	private static final Identifier ID = JaymosPowers.id("dynamic/home_map");
	/** The open sea past the mapped top, and the ball's underside (Dege: "deep ocean"). */
	static final int DEEP_RGB = 0x1A3570;
	/** Ground higher than this over the sea is snow, as in Cubism. */
	static final int SNOW_ABOVE = 110;
	/** The temperature at and under which a biome is snow. */
	static final float COLD = 0.15F;
	static final int SNOW_RGB = 0xF2F6F8, ICE_RGB = 0xA8C8E8, GRASS_RGB = 0x79A85A, WATER_RGB = 0x3F76E4;
	/** The ground of the biomes whose top isn't grass (Cubism's). */
	static final Map<String, Integer> GROUND = Map.of(
		"minecraft:stony_shore", 0x8A8A8A, "minecraft:stony_peaks", 0x8A8A8A, "minecraft:windswept_gravelly_hills", 0x8A8A8A,
		"minecraft:desert", 0xD8C690, "minecraft:beach", 0xD8C690,
		"minecraft:badlands", 0xB0623A, "minecraft:eroded_badlands", 0xB0623A, "minecraft:wooded_badlands", 0xA07850,
		"minecraft:mushroom_fields", 0x8C7A8C);
	/** How much a slope (blocks up per block across, lit from the north-west) brightens or darkens the land, and the most. */
	static final float SHADE = 1.5F, MOST_SHADE = 0.3F;
	/** The share of the ball under cloud in fair weather, and how much rain and a storm add. */
	private static final float CLOUD_COVER = 0.35F, CLOUD_RAIN = 0.25F, CLOUD_STORM = 0.15F;

	private static boolean ready;
	/** The map as it came, its biomes, and the texture it's painted in (while {@link #ready}). */
	private static HomeMap.@Nullable Picture picture;
	private static @Nullable Biome[] biomes = new Biome[0];
	private static @Nullable DynamicTexture texture;
	/** Whether explored land has been painted into {@link #texture} that the graphics card hasn't been sent yet. */
	private static boolean unsent;
	/** The real colour of each explored texel (0xFF and rgb), 0 where unexplored ({@link HomeMapSeen}). */
	private static final int[] SEEN = new int[HomeMap.SIZE * HomeMap.SIZE];
	/** The real towns' lights ({@link HomeMapTowns}): each one's way out from home's middle (x, y, z) and its size (1 to 4). */
	private static float[][] towns = new float[0][];
	/** Home's rain and storm (0 to 1), as last sent ({@link HomeMapWeather}). */
	private static float rain, storm;

	private HomeMapClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(HomeMap.Picture.TYPE, (payload, ctx) -> paint(payload));
		ClientPlayNetworking.registerGlobalReceiver(HomeMapSeen.Seen.TYPE, (payload, ctx) -> seen(payload));
		ClientPlayNetworking.registerGlobalReceiver(HomeMapTowns.Towns.TYPE, (payload, ctx) -> towns(payload));
		ClientPlayNetworking.registerGlobalReceiver(HomeMapWeather.Weather.TYPE, (payload, ctx) -> {
			rain = Mth.clamp(payload.rain(), 0.0F, 1.0F);
			storm = Mth.clamp(payload.storm(), 0.0F, 1.0F);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(HomeMapClient::forget));
	}

	/** Whether home's real land is ready to draw. */
	static boolean ready() {
		return ready;
	}

	/**
	 * The map's texture, for drawing it (while {@link #ready}): what's been explored since it was last drawn goes to the
	 * graphics card now, so ask for it only when home's ball really is about to be drawn, before the frame's drawing starts.
	 */
	static Identifier sheet() {
		if (unsent && texture != null) {
			texture.upload();
			unsent = false;
		}
		return ID;
	}

	/**
	 * Home's real colour seen from straight above at ({@code x}, {@code z}) across its ball (each -1 to 1, north up), as opaque
	 * ARGB, for the flat pictures of home (the Pale Moon's sky, the star map); 0 till the map has come.
	 */
	public static int look(float x, float z) {
		DynamicTexture painted = texture;
		if (!ready || painted == null || painted.getPixels() == null) {
			return 0;
		}
		int i = Mth.clamp((int) ((x * 0.5F + 0.5F) * HomeMap.SIZE), 0, HomeMap.SIZE - 1);
		int j = Mth.clamp((int) ((z * 0.5F + 0.5F) * HomeMap.SIZE), 0, HomeMap.SIZE - 1);
		return 0xFF000000 | painted.getPixels().getPixel(i, j);
	}

	/** The real towns' lights, as last sent. */
	static float[][] towns() {
		return towns;
	}

	private static void towns(HomeMapTowns.Towns message) {
		java.util.List<float[]> lights = new java.util.ArrayList<>();
		for (int k = 0; k < message.x().length; k++) {
			Vec3 facing = HomeMap.facing(message.x()[k], message.z()[k]);
			if (facing != null) {
				lights.add(new float[] {(float) facing.x, (float) facing.y, (float) facing.z, Mth.clamp(message.size()[k], 1, 4)});
			}
		}
		towns = lights.toArray(new float[0][]);
	}

	/** How much of home's ball the clouds cover (0 to 1): more in rain, most in a storm. */
	static float cloudCover() {
		return CLOUD_COVER + CLOUD_RAIN * rain + CLOUD_STORM * storm;
	}

	private static void forget() {
		towns = new float[0][];
		rain = 0.0F;
		storm = 0.0F;
		java.util.Arrays.fill(SEEN, 0);
		picture = null;
		texture = null;
		unsent = false;
		if (ready) {
			ready = false;
			Minecraft.getInstance().getTextureManager().release(ID);
		}
	}

	/**
	 * Explored texels' real colours: kept, and painted in at once if the map is up. The painted map isn't sent to the graphics
	 * card here but when home is next drawn ({@link #sheet}): these come every few seconds as chunks load, on the ground too
	 * where the ball is never seen, and Andy's spark profile of 2026-12-28 had the game's thread wait 1.8 s of 95 on sending it.
	 */
	private static void seen(HomeMapSeen.Seen message) {
		HomeMap.Picture map = picture;
		DynamicTexture painted = texture;
		for (int k = 0; k < message.at().length; k++) {
			int at = message.at()[k];
			if (at < 0 || at >= SEEN.length) {
				continue;
			}
			SEEN[at] = message.rgb()[k];
			if (map != null && painted != null && painted.getPixels() != null) {
				int i = at % HomeMap.SIZE, j = at / HomeMap.SIZE;
				painted.getPixels().setPixel(i, j, 0xFF000000 | colour(map, biomes, i, j));
			}
		}
		if (painted != null) {
			unsent = true;
		}
	}

	private static void paint(HomeMap.Picture picture) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || picture.cells().length < HomeMap.SIZE * HomeMap.SIZE * HomeMap.CELL) {
			return;
		}
		var registry = level.registryAccess().lookupOrThrow(Registries.BIOME);
		Biome[] known = new Biome[picture.biomes().size()];
		for (int b = 0; b < known.length; b++) {
			Identifier id = Identifier.tryParse(picture.biomes().get(b));
			Holder<Biome> holder = id == null ? null : registry.get(ResourceKey.create(Registries.BIOME, id)).orElse(null);
			known[b] = holder == null ? null : holder.value();
		}
		biomes = known;
		int size = HomeMap.SIZE;
		NativeImage image = new NativeImage(size, size, true);
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				image.setPixel(i, j, 0xFF000000 | colour(picture, known, i, j));
			}
		}
		DynamicTexture made = new DynamicTexture(ID::toString, image);
		Minecraft.getInstance().getTextureManager().register(ID, made);
		HomeMapClient.picture = picture;
		texture = made;
		unsent = false; // a new texture is sent as it's made
		ready = true;
	}

	private static int colour(HomeMap.Picture picture, @Nullable Biome[] biomes, int i, int j) {
		int at = j * HomeMap.SIZE + i;
		int index = picture.biome(at);
		double[] spot = HomeMap.spot(i, j);
		if (index == HomeMap.DEEP || spot == null) {
			return DEEP_RGB;
		}
		Biome biome = biomes != null && index < biomes.length ? biomes[index] : null;
		String name = index < picture.biomes().size() ? picture.biomes().get(index) : "";
		float temperature = biome == null ? 0.8F : biome.getBaseTemperature();
		int depth = picture.depth(at);
		if (depth > 0) {
			float shade = Mth.clamp(1.0F - depth / 60.0F, 0.35F, 1.0F);
			return scale(temperature <= 0.0F && depth < 4 ? ICE_RGB : biome == null ? WATER_RGB : biome.getWaterColor() & 0xFFFFFF, shade);
		}
		int top = picture.top(at);
		int rgb;
		if (SEEN[at] != 0) {
			// explored: the land as it really is
			rgb = SEEN[at] & 0xFFFFFF;
		} else if (top - picture.sea() > SNOW_ABOVE || temperature <= COLD) {
			rgb = SNOW_RGB;
		} else {
			Integer ground = GROUND.get(name);
			rgb = ground != null ? ground : biome == null ? GRASS_RGB : biome.getGrassColor(spot[0], spot[1]) & 0xFFFFFF;
		}
		return scale(rgb, 1.0F + slope(picture, i, j, top, spot));
	}

	/** Hill shading: brighter where the land faces the north-west, darker where it faces away. */
	private static float slope(HomeMap.Picture picture, int i, int j, int top, double[] spot) {
		if (i == 0 || j == 0) {
			return 0.0F;
		}
		int behind = (j - 1) * HomeMap.SIZE + i - 1;
		double[] back = HomeMap.spot(i - 1, j - 1);
		if (back == null || picture.biome(behind) == HomeMap.DEEP) {
			return 0.0F;
		}
		double across = Math.max(1.0, Math.hypot(spot[0] - back[0], spot[1] - back[1]));
		return Mth.clamp((float) ((picture.top(behind) - top) / across) * -SHADE, -MOST_SHADE, MOST_SHADE);
	}

	static int scale(int rgb, float factor) {
		int r = Mth.clamp((int) ((rgb >> 16 & 0xFF) * factor), 0, 255);
		int g = Mth.clamp((int) ((rgb >> 8 & 0xFF) * factor), 0, 255);
		int b = Mth.clamp((int) ((rgb & 0xFF) * factor), 0, 255);
		return r << 16 | g << 8 | b;
	}

	/** A spot on the map past the ball's disc, so deep ocean: the whole of a piece of the ball's underside is laid on it. */
	static final float DEEP_U = 0.002F, DEEP_V = 0.002F;

	/**
	 * Where on the map the ball's surface facing {@code normal} (a unit vector from home's middle, its top half) lies, as
	 * texture (u, v): the top seen from straight above.
	 */
	static float[] uv(Vec3 normal) {
		return new float[] {(float) (0.5 + 0.5 * normal.x), (float) (0.5 + 0.5 * normal.z)};
	}
}
