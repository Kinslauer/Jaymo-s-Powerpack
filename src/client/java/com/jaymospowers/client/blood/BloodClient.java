package com.jaymospowers.client.blood;

import com.jaymospowers.client.wet.BloodPools;
import com.jaymospowers.core.blood.BloodParticles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.particle.v1.ParticleGroupRegistry;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.15.93) The blood's client side (Iron's Simple Blood's {@code ClientEvents}, ported): each drop kind's sprites, the
 * {@link BloodParticles.Spray} that picks one of them at random, the {@link BloodPuddle}s' own group, and (0.15.109) the
 * flecks (since 0.20.51 small spatters, see {@link #FLECK_KEEP}).
 */
public final class BloodClient {
	/** The red of a drop sent without a colour (a bare {@code /particle jaymospowers:blood_drop}). */
	static final int RED = 0x80000D;
	/**
	 * (0.20.51) Andy (2026-11-05): "the redstone like particle effect needs to go ... it does not ever resemble blood". The
	 * plain drop's sprites (and the still fleck's, the same ones) are a scatter of single pixels, redstone dust by any other
	 * name: a spray no longer picks the plain drop, and a fleck comes as a spatter, spurt or swipe instead (only this share
	 * of them, as flecks were sent by the dozen), this much smaller.
	 */
	static final float FLECK_KEEP = 0.3F, FLECK_SCALE = 0.6F;

	/** One drop kind, made in a spray's colour and size. */
	@FunctionalInterface
	interface Kind {
		Particle create(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, int color, float scale, boolean stains);
	}

	/** The drop kinds a spray picks from, by type (filled as the particle sprites load). */
	private static final Map<SimpleParticleType, Kind> KINDS = new LinkedHashMap<>();
	/** (0.17.182) The server's lasting stains lying in {@link #stainsIn}, by their mark id. */
	private static final Map<Long, BloodPuddle> STAINS = new java.util.LinkedHashMap<>();
	private static @Nullable ClientLevel stainsIn;
	/** The splash pools lying in {@link #poolsIn}, by chunk, for more blood landing on them to pool into ({@link #splash}). */
	private static final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<List<BloodPuddle>> POOLS =
		new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
	private static @Nullable ClientLevel poolsIn;
	/**
	 * A splash pools into a pool whose edge it reaches: centres closer than this share of the two radii added (or than
	 * this, blocks, for the smallest), and no more than this apart up or down.
	 */
	static final double POOL_TOUCH = 0.6, POOL_LEAST = 0.2, POOL_UP = 0.3;
	/** (0.20.41) Sprites kept to draw with: the pools', a plain drop's, the footprints' and the runs down walls'. */
	private static @Nullable SpriteSet puddles, drops, prints, runs;

	private BloodClient() {
	}

	/** (0.20.86) A cut's drip is drawn this many times its spray's size. */
	static final float DRIP_DROP = 0.5F;
	/** A stain younger than this (ticks) was spilt just now; one drawn up takes the standing blood this near (blocks) with it. */
	static final int JUST_SPILT = 40;
	static final double DRAWN_UP = 0.4;

	public static void init() {
		// our blood painted into Kitchen's block-pixel stains, where Kitchen has them
		KitchenStains.init();
		// Limb by Limb's tear, drawn by Kitchen: told which stumps still bleed by our own bleeding
		KitchenTear.init();
		ParticleGroupRegistry.register(BloodDecals.TYPE, BloodDecals.Group::new);
		ParticleProviderRegistry registry = ParticleProviderRegistry.getInstance();
		kind(registry, BloodParticles.DROP, 1, 16, false);
		kind(registry, BloodParticles.SPAT_1, 4, 32, false);
		kind(registry, BloodParticles.SPAT_2, 4, 32, false);
		kind(registry, BloodParticles.SPURT, 3, 32, true);
		kind(registry, BloodParticles.SWIPE_1, 7, 32, true);
		kind(registry, BloodParticles.SWIPE_2, 8, 32, true);
		registry.register(BloodParticles.SPRAY, sprites -> (options, level, x, y, z, xd, yd, zd, random) -> {
			if (BloodSettings.off()) {
				return null;
			}
			if (!options.stains() && drops != null) {
				// (0.20.86) a cut's drip (the server lays its stain) is one small drop falling, not a splatter: drawn as a
				// spatter's star, at a spray's size, it burst out of the body like blood clipping through it (Jung's clip)
				return new BloodDrop(level, x, y, z, 0.0, 0.0, 0.0, drops, 4, 32, false, options.color(), options.scale() * DRIP_DROP, false).drip();
			}
			// the player's blood setting: Light throws fewer drops, Heavy more
			float share = BloodSettings.share();
			if (share < 1.0F && random.nextFloat() >= share) {
				return null;
			}
			Kind kind = shaped(random);
			if (kind == null) {
				return null;
			}
			if (share > 1.0F && random.nextFloat() < share - 1.0F) {
				Kind more = shaped(random);
				if (more != null) {
					net.minecraft.client.Minecraft.getInstance().particleEngine.add(more.create(level, x, y, z,
						xd + (random.nextDouble() - 0.5) * 0.1, yd, zd + (random.nextDouble() - 0.5) * 0.1, options.color(), options.scale() * 0.8F,
						options.stains()));
				}
			}
			Particle made = kind.create(level, x, y, z, xd, yd, zd, options.color(), options.scale(), options.stains());
			if (options.jet() && made instanceof BloodDrop drop) {
				drop.jet();
			}
			return made;
		});
		registry.register(BloodParticles.FLECK, sprites -> (options, level, x, y, z, xd, yd, zd, random) -> fleck(level, x, y, z, xd, yd, zd,
			random, options.color(), options.scale()));
		registry.register(BloodParticles.RED_FLECK, sprites -> (options, level, x, y, z, xd, yd, zd, random) -> fleck(level, x, y, z, xd, yd, zd,
			random, RED, 1.0F));
		registry.register(BloodParticles.PUDDLE, sprites -> {
			puddles = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> puddle(level, x, y, z, sprites, options);
		});
		// a big hit close by: this client's own screen is spattered if it's in view
		registry.register(BloodParticles.SCREEN, sprites -> (options, level, x, y, z, xd, yd, zd, random) -> {
			BloodScreen.hit(new Vec3(x, y, z), options.color(), options.size());
			return null;
		});
		// blood scrubbed off here (BloodTrail.scrub): what only this client draws goes too
		registry.register(BloodParticles.WIPE, sprites -> (options, level, x, y, z, xd, yd, zd, random) -> {
			wipe(level, new Vec3(x, y, z), options.radius());
			return null;
		});
		com.jaymospowers.core.wet.Scrubbing.seen = new com.jaymospowers.core.wet.Scrubbing.SeenBlood() {
			@Override
			public boolean near(net.minecraft.world.level.Level level, Vec3 at, double range) {
				return level instanceof ClientLevel client && bloodNear(client, at, range);
			}

			@Override
			public boolean stain(net.minecraft.world.level.Level level, Vec3 at, double range) {
				return level instanceof ClientLevel client && stainNear(client, at, range);
			}

			@Override
			public void wipe(net.minecraft.world.level.Level level, Vec3 at, double range) {
				if (level instanceof ClientLevel client) {
					BloodClient.wipe(client, at, range);
				}
			}
		};
		// (0.20.41) sprites only: a bare /particle of either lays nothing
		registry.register(BloodParticles.PRINT_SPRITES, sprites -> {
			prints = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> null;
		});
		registry.register(BloodParticles.RUN_SPRITES, sprites -> {
			runs = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> null;
		});
	}

	/** (0.20.51) A drop kind with a shape (a spatter, spurt or swipe: not the plain drop's pixel scatter); null before any load. */
	private static @Nullable Kind shaped(net.minecraft.util.RandomSource random) {
		List<Kind> kinds = new ArrayList<>();
		KINDS.forEach((type, kind) -> {
			if (type != BloodParticles.DROP) {
				kinds.add(kind);
			}
		});
		return kinds.isEmpty() ? null : kinds.get(random.nextInt(kinds.size()));
	}

	/** (0.20.51) A fleck: now and then a small spatter, spurt or swipe, leaving no splash of its own. */
	private static @Nullable Particle fleck(ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
		net.minecraft.util.RandomSource random, int color, float scale) {
		if (BloodSettings.off() || random.nextFloat() >= FLECK_KEEP) {
			return null;
		}
		Kind kind = shaped(random);
		return kind == null ? null : kind.create(level, x, y, z, xd * 0.5, yd * 0.5, zd * 0.5, color, scale * FLECK_SCALE, false);
	}

	/**
	 * (0.17.182) A pool, or one of the server's lasting stains ({@code BloodTrail}): a stain already lying here is grown
	 * and kept instead of laid twice.
	 */
	private static @Nullable Particle puddle(ClientLevel level, double x, double y, double z, SpriteSet sprites, BloodParticles.Puddle options) {
		if (BloodSettings.off()) {
			return null;
		}
		options = new BloodParticles.Puddle(BloodSettings.tint(options.color()), options.scale(), options.mark(), options.age(), options.life(),
			options.shape());
		if (options.mark() == 0L) {
			return splash(level, x, y, z, sprites, options);
		}
		if (level != stainsIn) {
			STAINS.clear();
			stainsIn = level;
		}
		STAINS.values().removeIf(stain -> !stain.isAlive());
		BloodPuddle known = STAINS.get(options.mark());
		if (known != null) {
			float was = known.grownSize();
			known.restain(options.scale(), options.age(), options.life());
			float now = known.grownSize();
			if (now > was) {
				BloodPools.pour(level, x, y, z, options.color(), (float) Math.sqrt(now * now - was * was));
			} else if (now < was * 0.5F) {
				// (scrubbed, washed or drawn up by blood magic: what stood on it goes too)
				BloodPools.wipe(level, new Vec3(x, y, z), DRAWN_UP);
			}
			return null;
		}
		// the blood setting's most stains drawn at once: the oldest laid goes first
		java.util.Iterator<BloodPuddle> oldest = STAINS.values().iterator();
		for (int over = STAINS.size() - BloodSettings.stainCap() + 1; over > 0 && oldest.hasNext(); over--) {
			oldest.next().remove();
			oldest.remove();
		}
		BloodPuddle stain = new BloodPuddle(level, x, y, z, sprites, options.color(), options.scale(), options.age(), options.life(),
			options.shape());
		STAINS.put(options.mark(), stain);
		if (options.age() < JUST_SPILT && options.shape() == BloodParticles.Puddle.ROUND) {
			// (one spilt now, not an old one sent to somebody who has just come near)
			BloodPools.pour(level, x, y, z, options.color(), BloodPuddle.SIZE * options.scale());
		}
		return stain;
	}

	/**
	 * Andy: puddles from blood rain or a body bleeding on one spot should "increase in size the more it accumulates". A
	 * splash pool landing on (or at the edge of) one of the same blood pools into it ({@link BloodPuddle#pool}) instead of
	 * lying as one more small puddle; the grown pool then runs together with any other it now touches. So a spot rained
	 * on grows one thick pool, and the decal count stays down.
	 */
	private static @Nullable Particle splash(ClientLevel level, double x, double y, double z, SpriteSet sprites, BloodParticles.Puddle options) {
		if (level != poolsIn) {
			POOLS.clear();
			poolsIn = level;
		}
		float size = BloodPuddle.SIZE * options.scale();
		BloodPools.pour(level, x, y, z, options.color(), size);
		BloodPuddle pool = nearestPool(x, y, z, size, options.color(), null);
		if (pool != null) {
			pool.pool(size);
			// grown into its neighbours: they run together into it
			for (BloodPuddle other = nearestPool(pool.position().x, pool.position().y, pool.position().z, pool.grownSize(), options.color(), pool);
				other != null && pool.absorb(other);
				other = nearestPool(pool.position().x, pool.position().y, pool.position().z, pool.grownSize(), options.color(), pool)) {
				// (absorb makes it unpoolable, so each is taken once)
			}
			return null;
		}
		BloodPuddle made = new BloodPuddle(level, x, y, z, sprites, options.color(), options.scale(), 0, 0);
		List<BloodPuddle> chunk = POOLS.computeIfAbsent(net.minecraft.world.level.ChunkPos.pack(Mth.floor(x) >> 4, Mth.floor(z) >> 4),
			c -> new ArrayList<>());
		chunk.removeIf(p -> !p.isAlive());
		chunk.add(made);
		return made;
	}

	/** The nearest splash pool of {@code color} (not {@code except}) that a splash {@code size} across at (x, y, z) reaches, or null. */
	private static @Nullable BloodPuddle nearestPool(double x, double y, double z, float size, int color, @Nullable BloodPuddle except) {
		BloodPuddle best = null;
		double bestD = Double.MAX_VALUE;
		int cx = Mth.floor(x) >> 4, cz = Mth.floor(z) >> 4;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				List<BloodPuddle> chunk = POOLS.get(net.minecraft.world.level.ChunkPos.pack(cx + dx, cz + dz));
				if (chunk == null) {
					continue;
				}
				for (BloodPuddle pool : chunk) {
					if (pool == except || !pool.poolable(color) || Math.abs(pool.position().y - y) > POOL_UP) {
						continue;
					}
					double d = Math.hypot(pool.position().x - x, pool.position().z - z);
					if (d < Math.max(POOL_LEAST, POOL_TOUCH * 0.5 * (pool.grownSize() + size)) && d < bestD) {
						best = pool;
						bestD = d;
					}
				}
			}
		}
		return best;
	}

	/** Whether one of the server's lasting stains lies within {@code range} of {@code at}, as this client was sent them. */
	static boolean stainNear(ClientLevel level, Vec3 at, double range) {
		double rangeSqr = range * range;
		if (level == stainsIn) {
			for (BloodPuddle stain : STAINS.values()) {
				if (stain.bloody() && stain.position().distanceToSqr(at) <= rangeSqr) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether any blood this client draws (a stain, a splash, a mark on a wall) lies within {@code range} of {@code at}. */
	static boolean bloodNear(ClientLevel level, Vec3 at, double range) {
		double rangeSqr = range * range;
		if (stainNear(level, at, range)) {
			return true;
		}
		if (level == poolsIn) {
			for (List<BloodPuddle> chunk : POOLS.values()) {
				for (BloodPuddle pool : chunk) {
					if (pool.bloody() && pool.position().distanceToSqr(at) <= rangeSqr) {
						return true;
					}
				}
			}
		}
		return BloodPools.near(at, range) || BloodWallMark.any(level, at, range) || KitchenStains.on() && KitchenStains.near(level, at, range);
	}

	/**
	 * Scrubbed: the splashes and wall marks within {@code range} of {@code at} fade away (the server's lasting stains are
	 * scrubbed there and sent again smaller).
	 */
	static void wipe(ClientLevel level, Vec3 at, double range) {
		double rangeSqr = range * range;
		if (level == poolsIn) {
			for (List<BloodPuddle> chunk : POOLS.values()) {
				for (BloodPuddle pool : chunk) {
					if (pool.position().distanceToSqr(at) <= rangeSqr) {
						pool.wipe(BloodWallMark.WIPED);
					}
				}
			}
		}
		BloodWallMark.wipe(level, at, range);
		BloodPools.wipe(level, at, range);
		if (KitchenStains.on()) {
			KitchenStains.fade(level, at.x, at.y, at.z, range, BloodWallMark.WIPED);
		}
	}

	/** The F3 line: the blood setting, the server's stains and the splash pools lying near, and the drops in the air. */
	public static String debugLine() {
		ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		long stains = level == stainsIn ? STAINS.values().stream().filter(BloodPuddle::isAlive).count() : 0;
		long pools = 0;
		if (level == poolsIn) {
			for (List<BloodPuddle> chunk : POOLS.values()) {
				pools += chunk.stream().filter(BloodPuddle::isAlive).count();
			}
		}
		return "Blood (" + BloodSettings.percent() + "%): " + stains + " stains, " + pools
			+ " pools, " + BloodDrop.flying() + " drops";
	}

	/** The drop sprites (a spatter's), for the cloud blood makes in water. */
	static @Nullable SpriteSet dropSprites() {
		return drops;
	}

	static @Nullable SpriteSet puddleSprites() {
		return puddles;
	}

	static @Nullable SpriteSet printSprites() {
		return prints;
	}

	static @Nullable SpriteSet runSprites() {
		return runs;
	}

	/** (0.20.41) A drop of {@code color} this big falling straight down from here (off the end of a run on a wall). */
	static void drip(ClientLevel level, double x, double y, double z, int color, float scale) {
		if (drops != null && !BloodSettings.off()) {
			net.minecraft.client.Minecraft.getInstance().particleEngine.add(new BloodDrop(level, x, y, z, 0.0, 0.0, 0.0, drops, 4, 32, false, color, scale * 0.5F,
				true).drip());
		}
	}

	/** A drop kind: a sheet of {@code frames} frames, each {@code size} pixels, that turns to its flight if {@code directional}. */
	private static void kind(ParticleProviderRegistry registry, SimpleParticleType type, int frames, int size, boolean directional) {
		registry.register(type, sprites -> {
			if (type == BloodParticles.SPAT_1) {
				// ((0.20.51) a wall's drip falls as a spatter's first frame, not the plain drop's pixel scatter)
				drops = sprites;
			}
			Kind kind = (level, x, y, z, xd, yd, zd, color, scale, stains) -> make(level, x, y, z, xd, yd, zd, sprites, frames, size,
				directional, color, scale, stains);
			KINDS.put(type, kind);
			return (options, level, x, y, z, xd, yd, zd, random) -> BloodSettings.off() ? null : kind.create(level, x, y, z, xd, yd, zd, RED, 1.0F, true);
		});
	}

	private static Particle make(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites,
		int frames, int size, boolean directional, int color, float scale, boolean stains) {
		return new BloodDrop(level, x, y, z, xd, yd, zd, sprites, frames, size, directional, color, scale, stains);
	}
}
