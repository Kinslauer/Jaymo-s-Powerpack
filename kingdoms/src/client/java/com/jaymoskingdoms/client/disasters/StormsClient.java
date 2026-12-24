package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import com.jaymoskingdoms.disasters.Disasters;
import com.jaymoskingdoms.disasters.Storm;
import com.jaymoskingdoms.disasters.StormNet;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.disasters.Tornado;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * (0.6.12) The client's side of the storms: keeps its copy of the cells and tornadoes ({@link StormNet.Sync}) moving
 * between updates, eases the rain and thunder where the camera is (which {@code LevelWeatherMixin} hands the sky and
 * the rain), and draws the storms as particles: dark clouds over each cell, seen from far off, and each tornado's
 * whirling funnel and the debris at its foot.
 */
public final class StormsClient {
	/** Clouds are drawn for cells this near; funnels for tornadoes this near. */
	static final double CLOUD_VIEW = 640.0, FUNNEL_VIEW = 420.0;
	/** The cloud deck's height and depth; cloud puffs' size range; how long they last; how many a tick per cell. */
	static final float CLOUD_Y = 165.0F, CLOUD_DEPTH = 18.0F, CLOUD_MIN = 26.0F, CLOUD_MAX = 46.0F;
	static final int CLOUD_LIFE = 420;
	static final float CLOUDS_PER_TICK = 1.2F;
	/**
	 * (0.7.16) The deck in layers, from the same puffs (no more of them): of each cell's puffs, this share goes to the
	 * flat dark base, then the tower over its middle (a thunderstorm's and a supercell's), and the rest to a supercell's
	 * anvil. The tower climbs this high above the base (by kind) as the cell gathers, over this share of its radius;
	 * the anvil spreads this far (share of the radius) and leans downwind.
	 */
	static final float BASE_SHARE = 0.55F, TOWER_SHARE = 0.3F;
	static final float[] TOWER = {0.0F, 45.0F, 85.0F};
	static final float TOWER_SPREAD = 0.45F, ANVIL_SPREAD = 1.15F, ANVIL_LEAN = 0.3F;
	/** (0.7.16) A tornado's wall cloud, the lowered, turning cloud its funnel hangs from: puffs a tick and size, by size. */
	static final int[] WALL = {0, 3, 5};
	static final float[] WALL_SIZE = {0.0F, 12.0F, 18.0F};
	/** Funnel wisps per tick (by tornado size: a few round the solid funnel's edge, {@link TornadoFunnels}) and their size;
	 * dust per tick; and chunks of the ground it's tearing at, flung out of its foot. */
	static final int[] WISPS = {5, 7, 11}, DEBRIS = {3, 6, 10}, CHUNKS = {0, 2, 4};
	static final float[] WISP_SIZE = {1.6F, 5.0F, 8.5F};
	/** How fast the rain and thunder ease toward what's overhead (per tick), and how fast the rain dies in a hush. */
	static final float EASE = 0.008F, HUSH_EASE = 0.05F;

	static SpriteSet cloudSprites;
	private static SpriteSet funnelSprites;
	private static float cloudCarry;
	/**
	 * What the world last told of. The client's own lists ({@link Storms#CLIENT}) are these, or empty while a lore film
	 * has the screen: a film's sky is its own (Andy's pick for the films: clear "on my screen, whatever the world's time
	 * and weather"), so a storm passing over the place neither rains on it, darkens it, nor hangs its cloud or funnel in
	 * it. The storms go on moving here meanwhile, and are back the tick the film ends.
	 */
	private static volatile List<Storm> told = List.of();
	private static volatile List<Tornado> toldTornadoes = List.of();

	private StormsClient() {
	}

	public static void register() {
		ParticleProviderRegistry.getInstance().register(Disasters.STORM_CLOUD, sprites -> {
			cloudSprites = sprites;
			return (options, level, x, y, z, xa, ya, za, random) -> null;
		});
		ParticleProviderRegistry.getInstance().register(Disasters.FUNNEL, sprites -> {
			funnelSprites = sprites;
			return (options, level, x, y, z, xa, ya, za, random) -> null;
		});
		ClientPlayNetworking.registerGlobalReceiver(StormNet.Sync.TYPE, (payload, context) -> {
			told = new ArrayList<>(payload.storms());
			toldTornadoes = new ArrayList<>(payload.tornadoes());
			show();
			Storms.clientWindAngle = payload.windAngle();
			Storms.clientWindSpeed = payload.windSpeed();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			told = List.of();
			toldTornadoes = List.of();
			Storms.CLIENT = List.of();
			Storms.CLIENT_TORNADOES = List.of();
			Storms.clientRain = 0.0F;
			Storms.clientThunder = 0.0F;
		});
		ClientTickEvents.END_CLIENT_TICK.register(StormsClient::tick);
	}

	/** The client's lists: what the world told of, or nothing while a lore film has the screen. */
	private static void show() {
		boolean film = LoreFilmClient.locked();
		Storms.CLIENT = film ? List.of() : told;
		Storms.CLIENT_TORNADOES = film ? List.of() : toldTornadoes;
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		show();
		if (level.dimension() != Level.OVERWORLD) {
			Storms.clientRain = Math.max(0.0F, Storms.clientRain - EASE * 4.0F);
			Storms.clientThunder = Math.max(0.0F, Storms.clientThunder - EASE * 4.0F);
			return;
		}
		for (Storm s : told) {
			s.move();
		}
		for (Tornado t : toldTornadoes) {
			t.x += t.vx;
			t.z += t.vz;
			t.age++;
			t.follow();
		}
		if (LoreFilmClient.locked()) {
			// (at once, not eased: the film's first frame is already under its own sky)
			Storms.clientRain = 0.0F;
			Storms.clientThunder = 0.0F;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		// (Disasterpiece picks, w-signs) the sudden hush before a tornado comes down: the rain stops short
		float hush = TornadoFunnels.hush;
		if (hush > 0.01F) {
			float rainTo = Storms.cover(level, eye.x, eye.z) * (1.0F - hush);
			Storms.clientRain = Storms.clientRain > rainTo ? Math.max(rainTo, Storms.clientRain - HUSH_EASE) : ease(Storms.clientRain, rainTo);
			Storms.clientThunder = ease(Storms.clientThunder, Storms.thunder(level, eye.x, eye.z) * (1.0F - hush));
		} else {
			Storms.clientRain = ease(Storms.clientRain, Storms.cover(level, eye.x, eye.z));
			Storms.clientThunder = ease(Storms.clientThunder, Storms.thunder(level, eye.x, eye.z));
		}
		RandomSource random = level.getRandom();
		if (cloudSprites != null) {
			clouds(minecraft, level, eye, random);
		}
		if (funnelSprites != null) {
			funnels(minecraft, level, eye, random);
		}
	}

	private static float ease(float now, float target) {
		return now < target ? Math.min(target, now + EASE) : Math.max(target, now - EASE);
	}

	/** A puff or two of dark cloud over each cell in view, wherever under it. */
	private static void clouds(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		cloudCarry += CLOUDS_PER_TICK;
		int n = (int)cloudCarry;
		cloudCarry -= n;
		for (Storm s : Storms.CLIENT) {
			double dx = s.x - eye.x, dz = s.z - eye.z;
			if (dx * dx + dz * dz > (CLOUD_VIEW + s.radius) * (CLOUD_VIEW + s.radius)) {
				continue;
			}
			// bigger cells, more puffs
			int puffs = n * Math.max(1, Math.round(s.radius / 90.0F));
			for (int i = 0; i < puffs; i++) {
				if (random.nextFloat() > s.strength() + 0.1F) {
					continue;
				}
				float layer = random.nextFloat(), gathered = s.strength();
				double spread = 1.0, leanX = 0.0, leanZ = 0.0;
				int part = 0;
				if (s.kind != Storm.RAIN && layer >= BASE_SHARE) {
					part = s.kind == Storm.SUPERCELL && layer >= BASE_SHARE + TOWER_SHARE ? 2 : 1;
				}
				if (part == 1) {
					spread = TOWER_SPREAD;
				} else if (part == 2) {
					spread = ANVIL_SPREAD;
					double speed = Math.max(1.0E-4, Math.sqrt(s.vx * s.vx + s.vz * s.vz));
					leanX = s.vx / speed * s.radius * ANVIL_LEAN;
					leanZ = s.vz / speed * s.radius * ANVIL_LEAN;
				}
				double a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * s.radius * spread;
				if (s.eye > 0.0F && r < s.eye) {
					// (nd-hurricane) the eye is clear sky
					continue;
				}
				double ox = Math.cos(a) * r + leanX, oz = Math.sin(a) * r + leanZ;
				float middle = 1.0F - (float)Math.min(1.0, r / s.radius);
				// darker toward the middle; a supercell's core has a sickly green cast, and hangs lower
				float grey = 0.36F - 0.14F * middle - (s.kind == Storm.RAIN ? -0.12F : 0.0F);
				float green = s.kind == Storm.SUPERCELL ? 0.05F * middle : 0.0F;
				float y = CLOUD_Y + random.nextFloat() * CLOUD_DEPTH * 0.6F - (s.kind == Storm.SUPERCELL ? 25.0F * middle : 0.0F);
				float size = Mth.lerp(random.nextFloat(), CLOUD_MIN, CLOUD_MAX);
				float top = TOWER[s.kind] * gathered;
				if (part == 1) {
					// the tower builds up as the cell gathers, lit paler toward its top
					float up = random.nextFloat();
					y = CLOUD_Y + up * top;
					grey = 0.3F + 0.3F * up;
					green = 0.0F;
					size *= 1.15F;
				} else if (part == 2) {
					// the anvil: a flat, pale sheet spread over the top, leaning downwind
					y = CLOUD_Y + top + random.nextFloat() * 10.0F;
					grey = 0.55F + random.nextFloat() * 0.08F;
					green = 0.0F;
					size *= 1.3F;
				}
				StormParticle p = new StormParticle(level, s.x + ox, y, s.z + oz, cloudSprites.get(random), StormParticle.CLOUD, s.id, size,
					CLOUD_LIFE + random.nextInt(120), grey, grey + green, grey, 0.75F).cloud(ox, oz);
				minecraft.particleEngine.add(p);
			}
		}
	}

	/**
	 * One soft bank of ground fog (a storm cloud's puff, low and pale), drifting ({@code xd}, {@code zd}) a tick for
	 * {@code life} ticks; for whoever wants fog that isn't a storm's (a lore film's).
	 */
	public static void fog(ClientLevel level, double x, double y, double z, double xd, double zd, float size, int life, float grey, float alpha) {
		if (cloudSprites == null) {
			return;
		}
		StormParticle p = new StormParticle(level, x, y, z, cloudSprites.get(level.getRandom()), StormParticle.FOG, 0, size, life, grey, grey,
			grey * 1.04F, alpha);
		p.setParticleSpeed(xd, 0.0, zd);
		Minecraft.getInstance().particleEngine.add(p);
	}

	/** Each tornado in view: wisps whirling up its funnel, and dust and debris round its foot. */
	private static void funnels(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		for (Tornado t : Storms.CLIENT_TORNADOES) {
			double dx = t.x - eye.x, dz = t.z - eye.z;
			if (dx * dx + dz * dz > FUNNEL_VIEW * FUNNEL_VIEW || t.gathering()) {
				continue;
			}
			float formed = t.formed();
			boolean devil = t.size == Tornado.DUST_DEVIL;
			int wisps = Math.max(1, Math.round(WISPS[t.size] * formed));
			for (int i = 0; i < wisps; i++) {
				float h = random.nextFloat() * t.height() * 0.85F;
				float angle = random.nextFloat() * Mth.TWO_PI;
				float tone = random.nextFloat() * 0.1F;
				// the funnel's dark grey (a dust devil's sandy), browner near the ground where it picks up dirt; a
				// waterspout's is pale, whitest at its foot where the sea is drawn up in spray
				float low = 1.0F - Math.min(1.0F, h / 20.0F);
				float r = t.water ? 0.68F + tone + 0.2F * low : devil ? 0.72F + tone : 0.5F + tone + 0.08F * low;
				float g = t.water ? 0.72F + tone + 0.18F * low : devil ? 0.62F + tone : 0.5F + tone + 0.02F * low;
				float b = t.water ? 0.78F + tone + 0.16F * low : devil ? 0.46F + tone : 0.52F + tone - 0.08F * low;
				if (t.fire) {
					// a fire whirl's wisps: black smoke
					r = 0.16F + tone;
					g = 0.15F + tone;
					b = 0.14F + tone;
				}
				float size = WISP_SIZE[t.size] * (0.7F + 0.6F * random.nextFloat()) * (0.6F + 0.8F * h / t.height());
				StormParticle p = new StormParticle(level, t.centreX(h), t.y + h, t.centreZ(h), funnelSprites.get(random), StormParticle.FUNNEL, t.id, size,
					50 + random.nextInt(40), r, g, b, devil ? 0.55F : 0.9F).funnel(h, angle, 0.75F + random.nextFloat() * 0.35F,
					0.25F + random.nextFloat() * 0.35F + t.size * 0.15F);
				minecraft.particleEngine.add(p);
			}
			// (0.7.16) the wall cloud it hangs from, turning slowly round its top
			int wall = Math.round(WALL[t.size] * formed);
			for (int i = 0; i < wall; i++) {
				float h = t.height() * 0.92F - random.nextFloat() * 6.0F;
				float grey = 0.27F + random.nextFloat() * 0.08F;
				StormParticle p = new StormParticle(level, t.topX, t.y + h, t.topZ, funnelSprites.get(random), StormParticle.FUNNEL, t.id,
					WALL_SIZE[t.size] * (0.8F + 0.4F * random.nextFloat()), 90 + random.nextInt(40), grey, grey + 0.02F, grey, 0.85F)
					.funnel(h, random.nextFloat() * Mth.TWO_PI, 1.3F + random.nextFloat() * 1.4F, 0.0F);
				minecraft.particleEngine.add(p);
			}
			int debris = Math.round(DEBRIS[t.size] * formed);
			for (int i = 0; i < debris; i++) {
				float angle = random.nextFloat() * Mth.TWO_PI;
				float tone = random.nextFloat() * 0.12F;
				StormParticle p = new StormParticle(level, t.x, t.y, t.z, funnelSprites.get(random), StormParticle.DEBRIS, t.id,
					WISP_SIZE[t.size] * (0.5F + random.nextFloat() * 0.5F), 30 + random.nextInt(30),
					t.water ? 0.82F + tone : 0.42F + tone, t.water ? 0.88F + tone : 0.35F + tone, t.water ? 0.94F : 0.26F + tone,
					devil ? 0.5F : 0.75F).funnel(random.nextFloat() * 2.0F, angle,
					1.6F + random.nextFloat() * 0.8F, 0.05F + random.nextFloat() * 0.1F);
				minecraft.particleEngine.add(p);
			}
			if (t.fire) {
				// flames whirling up a fire whirl, and its smoke pouring off the top
				for (int i = 0; i < 6; i++) {
					float h = random.nextFloat() * TornadoFunnels.FIRE_HIGH, angle = random.nextFloat() * Mth.TWO_PI, r = t.radiusAt(h) * (0.5F + random.nextFloat() * 0.6F);
					double ox = Mth.cos(angle), oz = Mth.sin(angle);
					level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME, t.centreX(h) + ox * r, t.y + h, t.centreZ(h) + oz * r, -oz * 0.25, 0.15 + random.nextFloat() * 0.2,
						ox * 0.25);
				}
				float top = t.height() * 0.9F;
				level.addParticle(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, t.centreX(top), t.y + top, t.centreZ(top), 0.0, 0.12, 0.0);
			}
			// chunks of whatever ground it's tearing at, whirled up and out of its foot
			int chunks = t.water ? 0 : Math.round(CHUNKS[t.size] * formed);
			net.minecraft.core.BlockPos under = net.minecraft.core.BlockPos.containing(t.x, t.y - 1.0, t.z);
			net.minecraft.world.level.block.state.BlockState ground = level.getBlockState(under);
			if (chunks > 0 && !ground.isAir() && ground.getRenderShape() != net.minecraft.world.level.block.RenderShape.INVISIBLE) {
				net.minecraft.core.particles.BlockParticleOption look = new net.minecraft.core.particles.BlockParticleOption(
					net.minecraft.core.particles.ParticleTypes.BLOCK, ground);
				float foot = t.radiusAt(0.0F);
				for (int i = 0; i < chunks; i++) {
					float angle = random.nextFloat() * Mth.TWO_PI, r = foot * (0.6F + random.nextFloat() * 0.8F);
					double ox = Mth.cos(angle), oz = Mth.sin(angle);
					// out and round (the way it turns) and up
					level.addParticle(look, t.x + ox * r, t.y + 0.3, t.z + oz * r, (ox * 0.3 - oz * 0.6) * (0.5 + t.size * 0.3), 0.4 + random.nextFloat() * 0.5,
						(oz * 0.3 + ox * 0.6) * (0.5 + t.size * 0.3));
				}
			}
		}
	}
}
