package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.Snowfall;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.sailing.Winds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The grades of snowfall on screen ({@link Snowfall}; after Hoarfrost by Pocky, MIT, our own code and numbers). Each grade
 * has its own flakes, wind and haze, and they blend from one into the next:
 * <ul>
 * <li><b>Flakes on the wind</b>: our own flakes round the camera, few and small in light snow, thick in heavy snow, big and
 * slow in large flakes, driven sideways in a blizzard. They ride the world wind, harder in its gusts and calmer in the lee
 * ({@link Winds#shelter}). Fine grains of snow skate low over the ground in a blizzard, and now and then a clump tumbles
 * past. They fall under a clear sky too, when the cold north has flurries (which the game's own snow doesn't draw).</li>
 * <li><b>Haze</b>: a cold blue-grey haze closes the view in with the grade, from a far haze in snow to a few blocks in a
 * whiteout; never indoors or underground ({@code SkiesFogMixin}).</li>
 * <li><b>Clouds of snow</b>: from large flakes up, low clouds of blown snow roll over open ground with the wind.</li>
 * </ul>
 * Particle Rain still draws the game's own snow under it; these add to it.
 */
public final class SnowfallClient {
	/** The grade at the camera (eased) and how much of its haze reaches the camera (0..1). {@code SkiesFogMixin} reads both. */
	public static float grade, haze;
	/** The haze's colour by day: a cold blue-grey. */
	public static final float[] HAZE_COLOUR = {0.72F, 0.78F, 0.86F};
	/** How far you can see in each grade (blocks; none, light, snow, heavy, large flakes, light blizzard, blizzard, whiteout). */
	static final float[] SIGHT = {512.0F, 320.0F, 180.0F, 96.0F, 140.0F, 52.0F, 24.0F, 8.0F};
	/** Flakes a tick at each grade, their size (blocks), how fast they fall (blocks a tick) and how much of the wind drives them. */
	static final float[] FLAKES = {0.0F, 3.0F, 7.0F, 13.0F, 6.0F, 16.0F, 24.0F, 30.0F};
	static final float[] SIZE = {0.05F, 0.05F, 0.06F, 0.065F, 0.14F, 0.06F, 0.055F, 0.05F};
	static final float[] FALL = {0.06F, 0.06F, 0.075F, 0.09F, 0.045F, 0.08F, 0.07F, 0.06F};
	static final float[] DRIVE = {0.25F, 0.25F, 0.35F, 0.45F, 0.2F, 0.9F, 1.3F, 1.7F};
	/** How far round the camera flakes start. */
	static final double RANGE = 12.0;
	/** Blizzard grains: from this grade, this many a tick at a whiteout; clumps: the odds of one a tick from heavy snow up. */
	static final float GRAINS_FROM = 4.5F, GRAINS = 10.0F, CLUMP = 0.08F;
	/** Clouds of snow: from this grade, this many a tick at a whiteout, how near and far, their size and life. */
	static final float CLOUDS_FROM = 4.0F, CLOUDS = 0.9F, CLOUD_MIN = 6.0F, CLOUD_MAX = 11.0F;
	static final double CLOUD_NEAR = 6.0, CLOUD_FAR = 40.0;
	static final int CLOUD_LIFE = 120;
	/** How fast the grade and the haze ease (a tick), and the haze indoors. */
	static final float EASE = 0.02F, HAZE_EASE = 0.01F, INDOORS = 0.0F;

	private static float cloudCarry;

	private SnowfallClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Snowfall.Forced.TYPE, (payload, context) -> {
			Snowfall.clientForced = payload.grade();
			Snowfall.clientForcedUntil = payload.until();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			grade = haze = 0.0F;
			Snowfall.clientForced = Snowfall.NONE;
			Snowfall.clientForcedUntil = Long.MIN_VALUE;
		});
		ClientTickEvents.END_CLIENT_TICK.register(SnowfallClient::tick);
	}

	/** A grade table read between its whole grades. */
	static float at(float[] table, float g) {
		int lo = Mth.clamp(Mth.floor(g), 0, table.length - 1), hi = Math.min(lo + 1, table.length - 1);
		return Mth.lerp(g - lo, table[lo], table[hi]);
	}

	/** How far the haze lets you see now (blocks). */
	public static float sight() {
		return at(SIGHT, grade);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		float here = Snowfall.grade(level, eye.x, eye.y, eye.z);
		grade = grade < here ? Math.min(here, grade + EASE) : Math.max(here, grade - EASE);
		boolean open = level.canSeeSky(BlockPos.containing(eye));
		float hazeTo = grade > Snowfall.LIGHT ? Mth.clamp((grade - Snowfall.LIGHT) / 2.0F, 0.0F, 1.0F) * (open ? 1.0F : INDOORS) : 0.0F;
		haze = haze < hazeTo ? Math.min(hazeTo, haze + HAZE_EASE) : Math.max(hazeTo, haze - HAZE_EASE * 3.0F);
		if (grade < 0.05F || CalamitiesClient.sprites == null) {
			return;
		}
		RandomSource random = level.getRandom();
		float strength = Winds.clientStrength(level, eye.x, eye.z) * Math.min(1.0F, Winds.shelter(level, eye.x, eye.y, eye.z));
		double wind = (0.12 + Storms.clientWindSpeed * 5.0) * strength;
		double wx = Math.cos(Storms.clientWindAngle) * wind, wz = Math.sin(Storms.clientWindAngle) * wind;
		flakes(minecraft, level, eye, random, wx, wz);
		if (grade > GRAINS_FROM) {
			grains(minecraft, level, eye, random, wx, wz);
		}
		if (grade > CLOUDS_FROM && StormsClient.cloudSprites != null) {
			clouds(level, eye, random, wx, wz);
		}
	}

	/** Flakes round the camera, started upwind so they blow past it; only under open sky. */
	private static void flakes(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random, double wx, double wz) {
		float count = at(FLAKES, grade);
		int n = (int)count + (random.nextFloat() < count - (int)count ? 1 : 0);
		float size = at(SIZE, grade), fall = at(FALL, grade), drive = at(DRIVE, grade);
		for (int i = 0; i < n; i++) {
			double x = eye.x + (random.nextDouble() - 0.5) * 2.0 * RANGE - wx * drive * 30.0;
			double z = eye.z + (random.nextDouble() - 0.5) * 2.0 * RANGE - wz * drive * 30.0;
			double y = eye.y + 3.0 + random.nextDouble() * 8.0;
			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) > y) {
				continue;
			}
			float tone = random.nextFloat() * 0.05F;
			double sway = 0.6 + random.nextDouble() * 0.5;
			minecraft.particleEngine.add(new GustParticle(level, x, y, z, wx * drive * sway, -fall, wz * drive * sway, CalamitiesClient.sprites.get(random),
				GustParticle.SNOW, size * (0.75F + random.nextFloat() * 0.5F), 60 + random.nextInt(40), 0.95F + tone, 0.97F + tone * 0.5F, 1.0F, 0.9F));
		}
		// now and then a clump of snow tumbles past
		if (grade >= Snowfall.HEAVY && random.nextFloat() < CLUMP) {
			double x = eye.x + (random.nextDouble() - 0.5) * RANGE - wx * 20.0, z = eye.z + (random.nextDouble() - 0.5) * RANGE - wz * 20.0;
			double y = eye.y + 2.0 + random.nextDouble() * 5.0;
			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) <= y) {
				minecraft.particleEngine.add(new GustParticle(level, x, y, z, wx * 0.8, -0.12, wz * 0.8, CalamitiesClient.sprites.get(random), GustParticle.SNOW,
					0.16F + random.nextFloat() * 0.08F, 50, 0.97F, 0.98F, 1.0F, 0.95F));
			}
		}
	}

	/** Fine grains of snow skating low over open ground in a blizzard. */
	private static void grains(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random, double wx, double wz) {
		float count = GRAINS * Mth.clamp((grade - GRAINS_FROM) / (Snowfall.WHITEOUT - GRAINS_FROM), 0.0F, 1.0F);
		int n = (int)count + (random.nextFloat() < count - (int)count ? 1 : 0);
		for (int i = 0; i < n; i++) {
			int x = Mth.floor(eye.x + (random.nextDouble() - 0.5) * 2.0 * RANGE - wx * 25.0), z = Mth.floor(eye.z + (random.nextDouble() - 0.5) * 2.0 * RANGE - wz * 25.0);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			if (Math.abs(y - eye.y) > 8.0) {
				continue;
			}
			minecraft.particleEngine.add(new GustParticle(level, x + random.nextDouble(), y + 0.05 + random.nextDouble() * 0.6, z + random.nextDouble(),
				wx * 2.2, 0.0, wz * 2.2, CalamitiesClient.sprites.get(random), GustParticle.SNOW, 0.025F + random.nextFloat() * 0.02F, 25 + random.nextInt(15),
				0.97F, 0.98F, 1.0F, 0.8F));
		}
	}

	/** Low clouds of blown snow rolling over open ground with the wind. */
	private static void clouds(ClientLevel level, Vec3 eye, RandomSource random, double wx, double wz) {
		cloudCarry += CLOUDS * Mth.clamp((grade - CLOUDS_FROM) / (Snowfall.WHITEOUT - CLOUDS_FROM), 0.0F, 1.0F);
		int n = (int)cloudCarry;
		cloudCarry -= n;
		for (int i = 0; i < n; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = CLOUD_NEAR + random.nextDouble() * (CLOUD_FAR - CLOUD_NEAR);
			int x = Mth.floor(eye.x + Math.cos(a) * r), z = Mth.floor(eye.z + Math.sin(a) * r);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - eye.y) > 12.0 || !level.canSeeSky(new BlockPos(x, y, z))) {
				continue;
			}
			StormsClient.fog(level, x + 0.5, y + 0.6 + random.nextDouble() * 1.6, z + 0.5, wx * 1.2, wz * 1.2, Mth.lerp(random.nextFloat(), CLOUD_MIN, CLOUD_MAX),
				CLOUD_LIFE + random.nextInt(60), 0.95F, 0.28F + 0.12F * Mth.clamp(grade - CLOUDS_FROM, 0.0F, 3.0F) / 3.0F);
		}
	}
}
