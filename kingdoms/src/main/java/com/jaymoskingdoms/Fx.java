package com.jaymoskingdoms;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-11): every magic effect has a type (beam, blast, miasma and so on) and every effect of a type is drawn
 * by the same asset. The types and their drawing live in Jaymo's Powers ({@code core.fx.MagicFx}); this is Kingdoms'
 * door to them (Kingdoms never compiles against Powers). Mana and ki are one well, so a court wizard's bolt and a
 * Z Fighter's wave are the same beam.
 * <ul>
 * <li>{@link #wisp}: a mote of light, or a puff of miasma if the colour is dark. Where a redstone dust was.</li>
 * <li>{@link #beam}, {@link #blast}, {@link #ring}, {@link #orb}, {@link #sigil}, {@link #pool}, {@link #bolt},
 * {@link #scorch}: the shapes.</li>
 * <li>{@link #burst}: what a one-off cloud of dust was: a blast with motes thrown out of it.</li>
 * </ul>
 * Without Powers a wisp is the old dust, a beam a line of it, a blast and a ring a cloud of it, and the rest nothing.
 */
public final class Fx {
	// Shape IDs shared with Powers' MagicFx.
	private static final int NONE = -1;
	public static final int BLAST = 1, RING = 2, SIGIL = 4;

	private static boolean looked;
	private static @Nullable MethodHandle wisp, mote, miasma, spark, rune, beam, blast, ring, wave, orb, sigil, burst, pool, stroke, shape, spectacle;
	/** Looked up on their own: an older Powers without them keeps every other type. */
	private static @Nullable MethodHandle bolt, scorch, shard, shardBurst, boulder, tornado;

	private Fx() {
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> fx = Class.forName("com.jaymospowers.core.fx.MagicFx");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			MethodType particle = MethodType.methodType(ParticleOptions.class, int.class, float.class);
			wisp = lookup.findStatic(fx, "wisp", particle);
			mote = lookup.findStatic(fx, "mote", particle);
			miasma = lookup.findStatic(fx, "miasma", particle);
			spark = lookup.findStatic(fx, "spark", particle);
			rune = lookup.findStatic(fx, "rune", particle);
			beam = lookup.findStatic(fx, "beam", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, float.class, int.class, int.class));
			blast = lookup.findStatic(fx, "blast", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, float.class, int.class));
			ring = lookup.findStatic(fx, "ring", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, float.class, int.class));
			orb = lookup.findStatic(fx, "orb", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, float.class, int.class, int.class));
			sigil = lookup.findStatic(fx, "sigil", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, float.class, int.class, int.class));
			burst = lookup.findStatic(fx, "burst", MethodType.methodType(void.class, ServerLevel.class, double.class, double.class, double.class, int.class,
				float.class, int.class, double.class, double.class, double.class));
			pool = lookup.findStatic(fx, "pool", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, float.class, int.class, int.class));
			wave = lookup.findStatic(fx, "wave", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, double.class, float.class, int.class, int.class));
			stroke = lookup.findStatic(fx, "stroke", MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, float.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			wisp = mote = miasma = spark = rune = beam = blast = ring = wave = orb = sigil = burst = pool = stroke = null;
		}
		try {
			shape = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.fx.MagicFx"), "shape",
				MethodType.methodType(void.class, ServerLevel.class, int.class, Vec3.class, Vec3.class, float.class, int.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			shape = null;
		}
		try {
			Class<?> fx = Class.forName("com.jaymospowers.core.fx.MagicFx");
			bolt = MethodHandles.publicLookup().findStatic(fx, "bolt",
				MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, float.class, int.class, int.class));
			scorch = MethodHandles.publicLookup().findStatic(fx, "scorch",
				MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, float.class, int.class, int.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			bolt = scorch = null;
		}
		try {
			Class<?> fx = Class.forName("com.jaymospowers.core.fx.MagicFx");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			shard = lookup.findStatic(fx, "shard",
				MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, float.class, int.class, int.class));
			shardBurst = lookup.findStatic(fx, "shardBurst",
				MethodType.methodType(void.class, ServerLevel.class, Vec3.class, int.class, float.class, float.class, int.class, int.class));
			boulder = lookup.findStatic(fx, "boulder",
				MethodType.methodType(void.class, ServerLevel.class, Vec3.class, Vec3.class, float.class, int.class, int.class));
			tornado = lookup.findStatic(fx, "tornado",
				MethodType.methodType(void.class, ServerLevel.class, Vec3.class, float.class, float.class, int.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			shard = shardBurst = boulder = tornado = null;
		}
		try {
			spectacle = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.fx.MagicFx"), "spectacle",
				MethodType.methodType(void.class, String.class, ServerLevel.class, Vec3.class, String.class, float.class, int.class, int.class,
					int.class, Vec3.class, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			spectacle = null;
		}
	}

	/** Adds an HD accent to a visual that already plays. */
	public static void spectacle(String row, ServerLevel level, Vec3 at, String id, float scale, int ticks) {
		spectacle(row, level, at, id, scale, 0, ticks, NONE, Vec3.ZERO, 0.0F);
	}

	/** Plays a spectacle through Powers and uses the requested Kingdoms shape when that API is absent. */
	public static void spectacle(String row, ServerLevel level, Vec3 at, String id, float scale, int color, int ticks,
		int kind, Vec3 reach, float size) {
		look();
		if (spectacle != null) {
			try {
				spectacle.invoke(row, level, at, id, scale, color, ticks, kind, reach, size);
				return;
			} catch (Throwable e) {
				// Use the same shape as Kingdoms would without Powers.
			}
		}
		switch (kind) {
			case NONE -> { }
			case BLAST -> blast(level, at, size, color);
			case RING -> ring(level, at, size, color);
			case SIGIL -> sigil(level, at, size, color, ticks);
			default -> shape(level, kind, at, reach, size, color, ticks);
		}
	}

	private static ParticleOptions particle(@Nullable MethodHandle handle, int color, float size) {
		if (handle != null) {
			try {
				return (ParticleOptions)handle.invoke(color & 0xFFFFFF, size);
			} catch (Throwable e) {
				// fall through to the dust
			}
		}
		return new DustParticleOptions(color & 0xFFFFFF, size);
	}

	/** A mote of light, or miasma if {@code color} (0xRRGGBB) is dark; {@code size} on redstone dust's scale. */
	public static ParticleOptions wisp(int color, float size) {
		look();
		return particle(wisp, color, size);
	}

	/** A mote of light whatever the colour. */
	public static ParticleOptions mote(int color, float size) {
		look();
		return particle(mote, color, size);
	}

	/** A puff of miasma whatever the colour (gas, smoke, blight). */
	public static ParticleOptions miasma(int color, float size) {
		look();
		return particle(miasma, color, size);
	}

	/** A spark: power crackling (lightning, static, a charge). The electric spark without Powers. */
	public static ParticleOptions spark(int color, float size) {
		look();
		return stock(spark, color, size, ParticleTypes.ELECTRIC_SPARK);
	}

	/** A rune: a working being written, drawn in to its point. The enchanting table's letters without Powers. */
	public static ParticleOptions rune(int color, float size) {
		look();
		return stock(rune, color, size, ParticleTypes.ENCHANT);
	}

	private static ParticleOptions stock(@Nullable MethodHandle handle, int color, float size, ParticleOptions without) {
		if (handle != null) {
			try {
				return (ParticleOptions)handle.invoke(color & 0xFFFFFF, size);
			} catch (Throwable e) {
				// fall through
			}
		}
		return without;
	}

	/**
	 * The stock particles, for where a vanilla one stood (and what they are without Powers): {@link #LIGHT} a white
	 * mote (the end rod's glint), {@link #CRACKLE} a spark, {@link #VOID} a violet mote (the portal's specks),
	 * {@link #GLYPH} a rune, {@link #EMBER} and {@link #PALE} an orange and a white mote (the wax sparkles),
	 * {@link #GLOW} a sea-green mote, {@link #HEX} a witch's violet mote.
	 */
	public static final ParticleOptions LIGHT, CRACKLE, VOID, GLYPH, EMBER, PALE, GLOW, HEX;

	static {
		look();
		LIGHT = stock(mote, 0xFFF6E0, 1.0F, ParticleTypes.END_ROD);
		CRACKLE = stock(spark, 0xFFF7B0, 1.0F, ParticleTypes.ELECTRIC_SPARK);
		VOID = stock(mote, 0xB26BFF, 0.8F, ParticleTypes.REVERSE_PORTAL);
		GLYPH = stock(rune, 0xE4DCFF, 1.0F, ParticleTypes.ENCHANT);
		EMBER = stock(mote, 0xFFA040, 0.8F, ParticleTypes.WAX_ON);
		PALE = stock(mote, 0xFFFFFF, 0.8F, ParticleTypes.WAX_OFF);
		GLOW = stock(mote, 0x60F0D0, 0.9F, ParticleTypes.GLOW);
		HEX = stock(mote, 0x8A3FC8, 0.9F, ParticleTypes.WITCH);
	}

	/** A beam from {@code from} to {@code to}, {@code radius} thick, for {@code ticks}. */
	public static void beam(ServerLevel level, Vec3 from, Vec3 to, float radius, int color, int ticks) {
		look();
		if (beam != null) {
			try {
				beam.invoke(level, from, to, radius, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		Vec3 step = to.subtract(from);
		int n = Math.max(2, (int)(step.length() * 3.0));
		ParticleOptions dust = new DustParticleOptions(color & 0xFFFFFF, 1.2F);
		for (int i = 0; i <= n; i++) {
			Vec3 p = from.add(step.scale(i / (double)n));
			level.sendParticles(dust, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
	}

	/** A blast at {@code at}, swelling out to {@code radius}. */
	public static void blast(ServerLevel level, Vec3 at, float radius, int color) {
		look();
		if (blast != null) {
			try {
				blast.invoke(level, at, radius, color);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(new DustParticleOptions(color & 0xFFFFFF, 1.6F), at.x, at.y, at.z, 24, radius * 0.4, radius * 0.4, radius * 0.4, 0.0);
	}

	/** A shockwave over the ground at {@code at}, running out to {@code radius}. */
	public static void ring(ServerLevel level, Vec3 at, float radius, int color) {
		look();
		if (ring != null) {
			try {
				ring.invoke(level, at, radius, color);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
			level.sendParticles(new DustParticleOptions(color & 0xFFFFFF, 1.4F), at.x, at.y + 0.1, at.z, 24, radius * 0.5, 0.05, radius * 0.5, 0.0);
			}

	/** A wave rising at {@code from} and rolling {@code distance} blocks along {@code direction} over {@code ticks}, {@code width} across. */
	public static void wave(ServerLevel level, Vec3 from, Vec3 direction, double distance, float width, int color, int ticks) {
		look();
		if (wave != null) {
			try {
				wave.invoke(level, from, direction, distance, width, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(new DustParticleOptions(color & 0xFFFFFF, 1.0F), from.x, from.y, from.z, 16, direction.x * 0.1, 0.05, direction.z * 0.1, 0.0);
		}

		/** A straight cut from {@code from} to {@code to}, {@code width} across, {@code color} (0xRRGGBB). */
	public static void stroke(ServerLevel level, Vec3 from, Vec3 to, float width, int color) {
		look();
		if (stroke != null) {
			try {
				stroke.invoke(level, from, to, width, color);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(new DustParticleOptions(color & 0xFFFFFF, 1.0F), (from.x + to.x) * 0.5, (from.y + to.y) * 0.5, (from.z + to.z) * 0.5, 8, 0.0, 0.05, 0.0, 0.0);
	}

	/**
	 * A bolt: a jagged lightning channel from {@code from} to {@code to}, {@code width} across, that jumps to a new path as
	 * it flickers out over {@code ticks}. Without Powers, a line of crackling sparks.
	 */
	public static void bolt(ServerLevel level, Vec3 from, Vec3 to, float width, int color, int ticks) {
		look();
		if (bolt != null) {
			try {
				bolt.invoke(level, from, to, width, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		Vec3 step = to.subtract(from);
		int n = Math.max(2, (int)(step.length() * 2.0));
		for (int i = 0; i <= n; i++) {
			Vec3 p = from.add(step.scale(i / (double)n));
			level.sendParticles(CRACKLE, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
	}

	/**
	 * A scorch: a burn mark on the face {@code normal} points out of, glowing {@code color} and cooling to {@code cool} over
	 * {@code ticks}. Without Powers, a few sparks where it lies.
	 */
	public static void scorch(ServerLevel level, Vec3 at, @Nullable Vec3 normal, float radius, int color, int cool, int ticks) {
		look();
		if (scorch != null) {
			try {
				scorch.invoke(level, at, normal, radius, color, cool, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(CRACKLE, at.x, at.y + 0.05, at.z, 6, radius * 0.4, 0.02, radius * 0.4, 0.05);
	}

	/** A ball of power held at {@code at} for {@code ticks}. */
	public static void orb(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		look();
		if (orb != null) {
			try {
				orb.invoke(level, at, radius, color, ticks);
			} catch (Throwable e) {
				// nothing without Powers
			}
		}
	}

	/** A flat sheet lying on the ground at {@code at}, {@code radius} wide, for {@code ticks} (a slick, a web, a mirror of shadow). */
	public static void pool(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		look();
		if (pool != null) {
			try {
				pool.invoke(level, at, radius, color, ticks);
			} catch (Throwable e) {
				// nothing without Powers
			}
		}
	}

	/** A circle of marks on the ground at {@code at}, {@code radius} across, for {@code ticks}. */
	public static void sigil(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		look();
		if (sigil != null) {
			try {
				sigil.invoke(level, at, radius, color, ticks);
			} catch (Throwable e) {
				// nothing without Powers
			}
		}
	}

	/**
	 * Any shape by Powers' number for it (0 beam, 1 blast, 2 ring, 3 orb, 4 sigil, 5 wave, 6 stroke, 7 pool): {@code d} is
	 * a beam's reach, or the way a ring or a sigil faces (zero: flat on the ground).
	 */
	public static void shape(ServerLevel level, int kind, Vec3 at, Vec3 d, float size, int color, int ticks) {
		look();
		if (shape != null) {
			try {
				shape.invoke(level, kind, at, d, size, color, ticks);
			} catch (Throwable e) {
				// nothing without Powers
			}
		}
	}

	/** What a one-off cloud of {@code count} dusts spread over ({@code dx}, {@code dy}, {@code dz}) was. */
	public static void burst(ServerLevel level, double x, double y, double z, int color, float size, int count, double dx, double dy, double dz) {
		look();
		if (burst != null) {
			try {
				burst.invoke(level, x, y, z, color, size, count, dx, dy, dz);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(new DustParticleOptions(color & 0xFFFFFF, size), x, y, z, count, dx, dy, dz, 0.0);
	}

	/** A 3D tumbling shard flying from {@code from} to {@code to}. Falls back to a wisp burst without Powers. */
	public static void shard(ServerLevel level, Vec3 from, Vec3 to, float scale, int color, int ticks) {
		look();
		if (shard != null) {
			try {
				shard.invoke(level, from, to, scale, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(wisp(color, scale), from.x, from.y, from.z, 3, 0.15, 0.15, 0.15, 0.04);
	}

	/** Throws {@code count} 3D tumbling shards outward from {@code at}. */
	public static void shardBurst(ServerLevel level, Vec3 at, int count, float radius, float scale, int color, int ticks) {
		look();
		if (shardBurst != null) {
			try {
				shardBurst.invoke(level, at, count, radius, scale, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(wisp(color, scale), at.x, at.y, at.z, Math.max(2, count), radius * 0.3, radius * 0.3, radius * 0.3, 0.06);
	}

	/** A 3D tumbling boulder chunk flying from {@code from} to {@code to}. */
	public static void boulder(ServerLevel level, Vec3 from, Vec3 to, float scale, int color, int ticks) {
		look();
		if (boulder != null) {
			try {
				boulder.invoke(level, from, to, scale, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		level.sendParticles(wisp(color, scale * 1.4F), from.x, from.y, from.z, 6, 0.25, 0.25, 0.25, 0.05);
	}

	/** A 5-tier rotating 3D tornado funnel standing at {@code at} for {@code ticks}. */
	public static void tornado(ServerLevel level, Vec3 at, float radius, float height, int color, int ticks) {
		look();
		if (tornado != null) {
			try {
				tornado.invoke(level, at, radius, height, color, ticks);
				return;
			} catch (Throwable e) {
				// fall through
			}
		}
		ring(level, at.add(0.0, 0.2, 0.0), radius, color);
	}
}
