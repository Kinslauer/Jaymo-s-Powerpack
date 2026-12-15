package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.FarMap;
import com.jaymospowers.power.zfighter.HomeMap;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.blaze3d.platform.NativeImage;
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
 * The far worlds' real land on their balls in deep space ({@link FarMap}): each mapped world's heights and biomes painted into
 * a texture of its own, coloured the way home's are ({@link HomeMapClient}), and laid on its ball by {@link HighSkyClient}.
 * Till a world's map arrives its painted ball shows instead.
 */
public final class FarMapClient {
	/** The Pale Moon's dust: its one biome has no colour of its own worth showing. */
	static final int MOON_RGB = 0xB4B2A8;
	/** The worlds' textures, by destination index (null till its map comes). */
	private static final Identifier[] IDS = new Identifier[ZFighterSpace.DESTS.length];
	private static final boolean[] READY = new boolean[ZFighterSpace.DESTS.length];

	private FarMapClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(FarMap.Picture.TYPE, (payload, ctx) -> paint(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(FarMapClient::forget));
	}

	/** Whether far world {@code world}'s real land is ready to draw. */
	static boolean ready(int world) {
		return world >= 0 && world < READY.length && READY[world];
	}

	/** Far world {@code world}'s texture (only once {@link #ready}). */
	static Identifier id(int world) {
		Identifier id = IDS[world];
		if (id == null) {
			id = JaymosPowers.id("dynamic/far_map_" + world);
			IDS[world] = id;
		}
		return id;
	}

	private static void forget() {
		for (int world = 0; world < READY.length; world++) {
			if (READY[world]) {
				READY[world] = false;
				Minecraft.getInstance().getTextureManager().release(id(world));
			}
		}
	}

	private static void paint(FarMap.Picture message) {
		int world = message.world();
		HomeMap.Picture picture = message.map();
		ClientLevel level = Minecraft.getInstance().level;
		int size = FarMap.SIZE;
		if (level == null || !FarMap.mapped(world) || world >= READY.length || picture.cells().length < size * size * HomeMap.CELL) {
			return;
		}
		var registry = level.registryAccess().lookupOrThrow(Registries.BIOME);
		Biome[] known = new Biome[picture.biomes().size()];
		for (int b = 0; b < known.length; b++) {
			Identifier name = Identifier.tryParse(picture.biomes().get(b));
			Holder<Biome> holder = name == null ? null : registry.get(ResourceKey.create(Registries.BIOME, name)).orElse(null);
			known[b] = holder == null ? null : holder.value();
		}
		// past the disc (the ball's bottom, where the map's rim meets) the rim's own colour, so the pole doesn't show a gap
		int rim = 0;
		NativeImage image = new NativeImage(size, size, true);
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int colour = colour(world, picture, known, i, j);
				if (colour != -1) {
					rim = colour;
				}
				image.setPixel(i, j, 0xFF000000 | (colour == -1 ? rim : colour));
			}
		}
		if (READY[world]) {
			Minecraft.getInstance().getTextureManager().release(id(world));
		}
		Minecraft.getInstance().getTextureManager().register(id(world), new DynamicTexture(id(world)::toString, image));
		READY[world] = true;
	}

	/** Texel ({@code i}, {@code j})'s colour (RGB), or -1 past the map's disc. */
	private static int colour(int world, HomeMap.Picture picture, @Nullable Biome[] biomes, int i, int j) {
		int at = j * FarMap.SIZE + i;
		int index = picture.biome(at);
		double[] spot = FarMap.spot(i, j);
		if (index == HomeMap.DEEP || spot == null) {
			return -1;
		}
		Biome biome = biomes != null && index < biomes.length ? biomes[index] : null;
		String name = index < picture.biomes().size() ? picture.biomes().get(index) : "";
		float temperature = biome == null ? 0.8F : biome.getBaseTemperature();
		int depth = picture.depth(at);
		if (depth > 0) {
			float shade = Mth.clamp(1.0F - depth / 60.0F, 0.35F, 1.0F);
			return HomeMapClient.scale(temperature <= 0.0F && depth < 4 ? HomeMapClient.ICE_RGB
				: biome == null ? HomeMapClient.WATER_RGB : biome.getWaterColor() & 0xFFFFFF, shade);
		}
		int top = picture.top(at);
		int rgb;
		if (world == ZFighterSpace.MOON) {
			rgb = MOON_RGB;
		} else if (top - picture.sea() > HomeMapClient.SNOW_ABOVE || temperature <= HomeMapClient.COLD) {
			rgb = HomeMapClient.SNOW_RGB;
		} else {
			Integer ground = HomeMapClient.GROUND.get(name);
			rgb = ground != null ? ground : biome == null ? HomeMapClient.GRASS_RGB : biome.getGrassColor(spot[0], spot[1]) & 0xFFFFFF;
		}
		return HomeMapClient.scale(rgb, 1.0F + slope(picture, i, j, top));
	}

	/** Hill shading, as home's: brighter where the land faces the north-west, darker where it faces away. */
	private static float slope(HomeMap.Picture picture, int i, int j, int top) {
		if (i == 0 || j == 0) {
			return 0.0F;
		}
		int behind = (j - 1) * FarMap.SIZE + i - 1;
		if (picture.biome(behind) == HomeMap.DEEP || FarMap.spot(i - 1, j - 1) == null) {
			return 0.0F;
		}
		double across = FarMap.SPREAD * 2.0 / FarMap.SIZE * Math.sqrt(2.0);
		return Mth.clamp((float) ((picture.top(behind) - top) / across) * -HomeMapClient.SHADE, -HomeMapClient.MOST_SHADE, HomeMapClient.MOST_SHADE);
	}

	/**
	 * Where on far world's map the ball's surface facing {@code normal} (a unit vector from its middle, in the ball's own turn)
	 * lies, as texture (u, v): its north pole the map's middle, its south pole the map's rim, east across.
	 */
	static float[] uv(Vec3 normal) {
		double out = Math.acos(Mth.clamp(normal.y, -1.0, 1.0)) / Math.PI;
		double flat = Math.sqrt(normal.x * normal.x + normal.z * normal.z);
		double c = flat < 1.0E-6 ? 1.0 : normal.x / flat, s = flat < 1.0E-6 ? 0.0 : normal.z / flat;
		return new float[] {(float) (0.5 + 0.5 * out * c), (float) (0.5 + 0.5 * out * s)};
	}
}
