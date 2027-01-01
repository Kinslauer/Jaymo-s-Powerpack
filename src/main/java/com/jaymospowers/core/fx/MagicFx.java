package com.jaymospowers.core.fx;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-11): "Magic FX need an overhaul, i dont like the recolored firework or redstone particles. Every effect
 * should have a type, (beam, blast, miasma, etc) and go to the same asset for each one, like the beacon for beams, and
 * they can vary in size intensity etc but that keeps it consistent and more like a magical system".
 * <p>
 * Every magic or ki effect is one of these types, and each type is drawn by one asset, whoever casts it. Only its
 * colour, size and how long it lasts change. Ki and mana are the same well (the lore), so a Z Fighter's wave and a
 * court wizard's bolt are the same beam.
 * <ul>
 * <li>{@link #beam}: a line of power from one point to another. The beacon's beam: a bright core in a wider glow.</li>
 * <li>{@link #blast}: a burst from a point. A shell of light swelling out and thinning away round a white-hot heart.</li>
 * <li>{@link #ring}: a shockwave. A flat band of light running out over the ground (or across any plane).</li>
 * <li>{@link #orb}: power held in one place. A ball of light, see-through at the rim.</li>
 * <li>{@link #sigil}: a working laid on the ground. A turning circle of marks.</li>
 * <li>{@link #mote}: loose power in the air. A small bright glint that drifts, twinkles and goes out. Takes the place
 * of every recoloured redstone dust.</li>
 * <li>{@link #spark}: power crackling. A jagged fleck that flickers and is gone. Takes the place of the electric spark.</li>
 * <li>{@link #rune}: a working being written. One of our marks, drawn in to a point. Takes the place of the enchanting
 * table's letters.</li>
 * <li>{@link #miasma}: dark or heavy power. A soft rolling puff, lit by the world, that thins away. Takes the place of
 * every dark dust (ink, shadow, blight, gas).</li>
 * <li>{@link #wave}: power rolling over the ground. A wall that rises, runs, curls at its crest and breaks, leaving
 * the ground behind it marked.</li>
 * <li>{@link #stroke}: a cut made visible. One brush mark from a point to a point, straight or bent, heavy where it
 * starts and dry where it ends, painted in fast and then fading. Takes the place of the vanilla sweep.</li>
 * <li>{@link #pool}: power lying on the ground. A flat sheet with slow ripples running out over it.</li>
 * </ul>
 * The shapes (beam, blast, ring, orb, sigil, wave, stroke, pool, bolt, scorch) go out as one {@link Shape} packet each and are drawn by
 * {@code client/fx/MagicFxClient}; motes, miasma, sparks and runes are particles ({@link Wisp}), so they drop in wherever a dust did.
 * Kingdoms reaches all of this through its own {@code Fx} class (it never compiles against this mod).
 */
public final class MagicFx {
	/** The shapes a {@link Shape} packet can carry. */
	public static final int NONE = -1;
	public static final int BEAM = 0, BLAST = 1, RING = 2, ORB = 3, SIGIL = 4, WAVE = 5, STROKE = 6, POOL = 7, BOLT = 8, SCORCH = 9,
		SHARD = 10, BOULDER = 11, TORNADO = 12, COLLAPSE = 13;
	/** Players further than this (blocks) aren't sent a shape. */
	static final double RANGE = 96.0;
	/** How long a blast and a ring last (ticks) when the caller doesn't say. */
	public static final int BLAST_TICKS = 12, RING_TICKS = 14;
	/** How long a stroke lasts (ticks) when the caller doesn't say, and the ticks a pool opens over. */
	public static final int STROKE_TICKS = 9, POOL_OPEN_TICKS = 6;
	/** A colour darker than this (0-1, the brightest of its three channels) is miasma when the caller doesn't choose. */
	static final float DARK = 0.36F;
	/** The blast that stands where a bare flash of light was (blocks). */
	public static final float FLASH_RADIUS = 1.6F;
	/** The most motes a blast throws out with it. */
	public static final int BLAST_MOTES = 24;

	/** The particles a {@link Wisp} can be. */
	public static final int KIND_MOTE = 0, KIND_MIASMA = 1, KIND_SPARK = 2, KIND_RUNE = 3, KIND_DROP = 4;

	/**
	 * One of the particles (a mote, a puff of miasma, a spark, a rune): {@code color} 0xRRGGBB, {@code size} on redstone
	 * dust's scale (1 = a dust's size), so the old numbers carry over.
	 */
	public record Wisp(int color, float size, int kind) implements ParticleOptions {
		static MapCodec<Wisp> codec(int kind) {
			return RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.INT.optionalFieldOf("color", 0xFFFFFF).forGetter(Wisp::color),
				Codec.FLOAT.optionalFieldOf("size", 1.0F).forGetter(Wisp::size)).apply(i, (color, size) -> new Wisp(color, size, kind)));
		}

		static StreamCodec<RegistryFriendlyByteBuf, Wisp> stream(int kind) {
			return StreamCodec.composite(ByteBufCodecs.INT, Wisp::color, ByteBufCodecs.FLOAT, Wisp::size, (color, size) -> new Wisp(color, size, kind));
		}

		@Override
		public ParticleType<?> getType() {
			return switch (kind) {
				case KIND_MIASMA -> MIASMA;
				case KIND_SPARK -> SPARK;
				case KIND_RUNE -> RUNE;
				case KIND_DROP -> DROP;
				default -> MOTE;
			};
		}
	}

	public static final ParticleType<Wisp> DROP = register("magic_drop", KIND_DROP);
	public static final ParticleType<Wisp> MOTE = register("magic_mote", KIND_MOTE);
	public static final ParticleType<Wisp> MIASMA = register("magic_miasma", KIND_MIASMA);
	public static final ParticleType<Wisp> SPARK = register("magic_spark", KIND_SPARK);
	public static final ParticleType<Wisp> RUNE = register("magic_rune", KIND_RUNE);

	private static ParticleType<Wisp> register(String name, int kind) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id(name),
			FabricParticleTypes.complex(false, Wisp.codec(kind), Wisp.stream(kind)));
	}

	/** The colours of power whose caller gave none: plain light, a crackle, the void's violet, a rune, an ember, a glow. */
	public static final int LIGHT_COLOR = 0xFFF6E0, CRACKLE_COLOR = 0xFFF7B0, VOID_COLOR = 0xB26BFF, RUNE_COLOR = 0xE4DCFF, EMBER_COLOR = 0xFFA040,
		GLOW_COLOR = 0x60F0D0, HEX_COLOR = 0x8A3FC8;
	/**
	 * The stock particles, for where a vanilla one stood: {@link #LIGHT} a white mote (the end rod's glint),
	 * {@link #CRACKLE} a spark (the electric spark), {@link #VOID} a violet mote (the portal's specks), {@link #GLYPH}
	 * a rune (the enchanting table's letters), {@link #EMBER} an orange mote and {@link #PALE} a white one (the wax
	 * sparkles), {@link #GLOW} a sea-green mote (the glow squid's), {@link #HEX} a witch's violet mote, {@link #MURK}
	 * a violet miasma (dragon's breath).
	 */
	public static final ParticleOptions LIGHT = new Wisp(LIGHT_COLOR, 1.0F, KIND_MOTE), CRACKLE = new Wisp(CRACKLE_COLOR, 1.0F, KIND_SPARK),
		VOID = new Wisp(VOID_COLOR, 0.8F, KIND_MOTE), GLYPH = new Wisp(RUNE_COLOR, 1.0F, KIND_RUNE), EMBER = new Wisp(EMBER_COLOR, 0.8F, KIND_MOTE),
		PALE = new Wisp(0xFFFFFF, 0.8F, KIND_MOTE), GLOW = new Wisp(GLOW_COLOR, 0.9F, KIND_MOTE), HEX = new Wisp(HEX_COLOR, 0.9F, KIND_MOTE),
		MURK = new Wisp(0xC040E0, 1.6F, KIND_MIASMA);

	/**
	 * Server to client: one shape. {@code kind} is {@link #BEAM} and the rest; ({@code x}, {@code y}, {@code z}) where
	 * it starts or sits; ({@code dx}, {@code dy}, {@code dz}) a beam's reach to its far end, or the way a ring or a sigil
	 * faces (zero: up); {@code size} a beam's radius, or the radius the others reach; {@code color} 0xRRGGBB;
	 * {@code ticks} how long it lasts. A wave's ({@code dx}, {@code dy}, {@code dz}) is how far it rolls and its
	 * {@code size} its width; a stroke's is the way to its far end, its {@code size} its width, and ({@code bx},
	 * {@code by}, {@code bz}) how far its middle is bent off the straight line (zero: straight).
	 */
	public record Shape(int kind, double x, double y, double z, float dx, float dy, float dz, float size, int color, int ticks, float bx, float by,
		float bz) implements CustomPacketPayload {
		public Shape(int kind, double x, double y, double z, float dx, float dy, float dz, float size, int color, int ticks) {
			this(kind, x, y, z, dx, dy, dz, size, color, ticks, 0.0F, 0.0F, 0.0F);
		}

		public static final Type<Shape> TYPE = new Type<>(JaymosPowers.id("magic_fx_shape"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shape> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.kind);
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
				buf.writeFloat(p.dx);
				buf.writeFloat(p.dy);
				buf.writeFloat(p.dz);
				buf.writeFloat(p.size);
				buf.writeInt(p.color);
				buf.writeVarInt(p.ticks);
				buf.writeFloat(p.bx);
				buf.writeFloat(p.by);
				buf.writeFloat(p.bz);
			},
			buf -> new Shape(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readFloat(), buf.readInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Shape> type() {
			return TYPE;
		}
	}

	/** A client-side effect with a regular shape to draw when the native renderer is unavailable. */
	public record Spectacle(String id, float scale, Shape fallback) implements CustomPacketPayload {
		public static final Type<Spectacle> TYPE = new Type<>(JaymosPowers.id("magic_fx_spectacle"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Spectacle> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeUtf(p.id, 128);
				buf.writeFloat(p.scale);
				Shape.CODEC.encode(buf, p.fallback);
			},
			buf -> new Spectacle(buf.readUtf(128), buf.readFloat(), Shape.CODEC.decode(buf)));

		@Override
		public Type<Spectacle> type() {
			return TYPE;
		}
	}

	// Add a batch 2 row ID here to restore its original visuals everywhere it plays.
	private static final Set<String> DISABLED_SPECTACLES = Set.of();

	/** Adds an HD accent to a visual that already plays. */
	public static void spectacle(String row, ServerLevel level, Vec3 at, String id, float scale, int ticks) {
		spectacle(row, level, at, id, scale, ticks, Vec3.ZERO);
	}

	/** Adds an HD accent aimed along {@code direction}. */
	public static void spectacle(String row, ServerLevel level, Vec3 at, String id, float scale, int ticks, Vec3 direction) {
		spectacle(row, level, at, id, scale, 0, ticks, NONE, direction, 0.0F);
	}

	public static void spectacle(String row, ServerLevel level, Vec3 at, String id, float scale, int color, int ticks,
		int fallbackKind, Vec3 reach, float fallbackSize) {
		int originalTicks = switch (fallbackKind) {
			case BLAST -> BLAST_TICKS;
			case RING -> RING_TICKS;
			default -> ticks;
		};
		spectacle(row, level, at, id, scale, color, ticks, fallbackKind, reach, fallbackSize, originalTicks);
	}

	public static void spectacle(String row, ServerLevel level, Vec3 at, String id, float scale, int color, int ticks,
		int fallbackKind, Vec3 reach, float fallbackSize, int originalTicks) {
		if (DISABLED_SPECTACLES.contains(row)) {
			if (fallbackKind != NONE) {
				shape(level, fallbackKind, at, reach, fallbackSize, color, originalTicks);
			}
		} else {
			spectacle(level, at, id, scale, color, ticks, fallbackKind, reach, fallbackSize);
		}
	}

	/** Plays an Effekseer effect at a point, with a blast as its fallback. Reserved for ultimates and big moves. */
	public static void spectacle(ServerLevel level, Vec3 at, String id, float scale, int color, int ticks) {
		spectacle(level, at, id, scale, color, ticks, BLAST, Vec3.ZERO, scale);
	}

	/** Plays an effect with a particular MagicFx fallback. Reach and fallback size describe the fallback shape. */
	public static void spectacle(ServerLevel level, Vec3 at, String id, float scale, int color, int ticks,
		int fallbackKind, Vec3 reach, float fallbackSize) {
		Shape fallback = new Shape(fallbackKind, at.x, at.y, at.z, (float)reach.x, (float)reach.y, (float)reach.z,
			fallbackSize, color & 0xFFFFFF, Math.max(1, ticks),
			fallbackKind == BOLT ? level.getRandom().nextInt(1 << 20) : 0.0F, 0.0F, 0.0F);
		Spectacle effect = new Spectacle(id, scale, fallback);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(at) <= RANGE * RANGE) {
				if (ServerPlayNetworking.canSend(player, Spectacle.TYPE)) {
					ServerPlayNetworking.send(player, effect);
				} else if (fallbackKind != NONE) {
					ServerPlayNetworking.send(player, fallback);
				}
			}
		}
	}

	private MagicFx() {
	}

	/** Loads the class (the particle types) and registers the packet. */
	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Shape.TYPE, Shape.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Spectacle.TYPE, Spectacle.CODEC);
	}

	/** A mote: loose power in the air. Drops in wherever a redstone dust of this colour and size was. */
	public static ParticleOptions mote(int color, float size) {
		return new Wisp(color & 0xFFFFFF, size, KIND_MOTE);
	}

	/** A puff of miasma: dark or heavy power. Drops in wherever a dark dust of this colour and size was. */
	public static ParticleOptions miasma(int color, float size) {
		return new Wisp(color & 0xFFFFFF, size, KIND_MIASMA);
	}

	/** A spark: power crackling (lightning, static, a charge). A jagged fleck that flickers and is gone. */
	public static ParticleOptions spark(int color, float size) {
		return new Wisp(color & 0xFFFFFF, size, KIND_SPARK);
	}

	/**
	 * A rune: a working being written. One of our marks, drifting. Sent with no count and a direction, it starts that
	 * far from the point and is drawn in to it, as the enchanting table's letters are.
	 */
	public static ParticleOptions rune(int color, float size) {
		return new Wisp(color & 0xFFFFFF, size, KIND_RUNE);
	}

	/** A mote, or miasma if the colour is dark (light can't be black). For colours only known when the game runs. */
	public static ParticleOptions wisp(int color, float size) {
		return dark(color) ? miasma(color, size) : mote(color, size);
	}

	/** Whether {@code color} (0xRRGGBB) is too dark to be a light. */
	public static boolean dark(int color) {
		int max = Math.max(color >> 16 & 0xFF, Math.max(color >> 8 & 0xFF, color & 0xFF));
		return max / 255.0F < DARK;
	}

	/** A beam from {@code from} to {@code to}, {@code radius} thick, lasting {@code ticks}. */
	public static void beam(ServerLevel level, Vec3 from, Vec3 to, float radius, int color, int ticks) {
		Vec3 d = to.subtract(from);
		send(level, from, new Shape(BEAM, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** A blast at {@code at}, swelling out to {@code radius}. */
	public static void blast(ServerLevel level, Vec3 at, float radius, int color) {
		blast(level, at, radius, color, BLAST_TICKS);
	}

	public static void blast(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		send(level, at, new Shape(BLAST, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	public static void blast(ServerLevel level, double x, double y, double z, float radius, int color) {
		blast(level, new Vec3(x, y, z), radius, color, BLAST_TICKS);
	}

	/** A shockwave over the ground at {@code at}, running out to {@code radius}. */
	public static void ring(ServerLevel level, Vec3 at, float radius, int color) {
		ring(level, at, null, radius, color, RING_TICKS);
	}

	/** A shockwave across the plane that faces {@code normal} (null: flat on the ground). */
	public static void ring(ServerLevel level, Vec3 at, @Nullable Vec3 normal, float radius, int color, int ticks) {
		Vec3 n = normal == null || normal.lengthSqr() < 1.0E-6 ? Vec3.ZERO : normal.normalize();
		send(level, at, new Shape(RING, at.x, at.y, at.z, (float)n.x, (float)n.y, (float)n.z, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** A ball of power held at {@code at} for {@code ticks}. Send it again to keep it. */
	public static void orb(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		send(level, at, new Shape(ORB, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** A circle of marks on the ground at {@code at}, {@code radius} across, for {@code ticks}. */
	public static void sigil(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		send(level, at, new Shape(SIGIL, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** A circle of marks standing in the air at {@code at}, its face turned along {@code facing} (null: flat on the ground): a working drawn before the hand. */
	public static void sigil(ServerLevel level, Vec3 at, @Nullable Vec3 facing, float radius, int color, int ticks) {
		Vec3 n = facing == null || facing.lengthSqr() < 1.0E-6 ? Vec3.ZERO : facing.normalize();
		send(level, at, new Shape(SIGIL, at.x, at.y, at.z, (float)n.x, (float)n.y, (float)n.z, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/**
	 * Any shape by its number ({@link #BEAM} and the rest), for callers that keep shapes as data (Kingdoms' films and
	 * casters): {@code d} is a beam's or a stroke's reach, the way a ring or a sigil faces, or how far a wave rolls.
	 */
	public static void shape(ServerLevel level, int kind, Vec3 at, Vec3 d, float size, int color, int ticks) {
		send(level, at, new Shape(kind, at.x, at.y, at.z, (float)d.x, (float)d.y, (float)d.z, size, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/**
	 * A wave rising at {@code from} and rolling {@code distance} blocks along {@code direction} over {@code ticks},
	 * {@code width} across. It stands about half as high as it is wide (never under one block or over four).
	 */
	public static void wave(ServerLevel level, Vec3 from, Vec3 direction, double distance, float width, int color, int ticks) {
		Vec3 flat = new Vec3(direction.x, 0.0, direction.z);
		if (flat.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 d = flat.normalize().scale(distance);
		send(level, from, new Shape(WAVE, from.x, from.y, from.z, (float)d.x, 0.0F, (float)d.z, width, color & 0xFFFFFF, Math.max(2, ticks)));
	}

	/** A straight brush stroke from {@code from} to {@code to}, {@code width} at its heaviest. */
	public static void stroke(ServerLevel level, Vec3 from, Vec3 to, float width, int color) {
		stroke(level, from, to, null, width, color, STROKE_TICKS);
	}

	/**
	 * A brush stroke from {@code from} to {@code to}; its middle is bent {@code bend} off the straight line (null:
	 * straight).
	 */
	public static void stroke(ServerLevel level, Vec3 from, Vec3 to, @Nullable Vec3 bend, float width, int color, int ticks) {
		Vec3 d = to.subtract(from);
		Vec3 b = bend == null ? Vec3.ZERO : bend;
		send(level, from, new Shape(STROKE, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z, width, color & 0xFFFFFF, Math.max(2, ticks),
			(float)b.x, (float)b.y, (float)b.z));
	}

	/**
	 * A cut swung round {@code center}: a stroke along the arc from {@code from} to {@code to} (both about as far from
	 * the centre). Keep each stroke under a third of a turn; a wider swing is two or three of them.
	 */
	public static void slash(ServerLevel level, Vec3 center, Vec3 from, Vec3 to, float width, int color, int ticks) {
		Vec3 mid = from.add(to).scale(0.5);
		Vec3 out = mid.subtract(center);
		double radius = (from.distanceTo(center) + to.distanceTo(center)) * 0.5;
		Vec3 bend = out.lengthSqr() < 1.0E-6 ? Vec3.ZERO : out.normalize().scale(Math.max(0.0, radius - out.length()));
		stroke(level, from, to, bend, width, color, ticks);
	}

	/**
	 * A swing of {@code degrees} round {@code center} in the plane of {@code forward} and {@code side} (unit vectors),
	 * {@code radius} out, centred on {@code forward}: as many strokes as it takes, painted one after the other's end.
	 */
	public static void swing(ServerLevel level, Vec3 center, Vec3 forward, Vec3 side, double radius, double degrees, float width, int color, int ticks) {
		int parts = Math.max(1, (int)Math.ceil(degrees / 100.0));
		double half = Math.toRadians(degrees) * 0.5;
		for (int i = 0; i < parts; i++) {
			double a0 = -half + 2.0 * half * i / parts;
			double a1 = -half + 2.0 * half * (i + 1) / parts;
			Vec3 from = center.add(forward.scale(Math.cos(a0) * radius)).add(side.scale(Math.sin(a0) * radius));
			Vec3 to = center.add(forward.scale(Math.cos(a1) * radius)).add(side.scale(Math.sin(a1) * radius));
			slash(level, center, from, to, width, color, ticks);
		}
	}

	/** A pool on the ground at {@code at}, opening out to {@code radius} and lying there for {@code ticks}. */
	public static void pool(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		pool(level, at, radius, color, ticks, POOL_OPEN_TICKS);
	}

	/** A dome of water {@code radius} out from {@code at} coming down: it flattens into a sheet over the ground in {@code ticks} and spreads a little. */
	public static void collapse(ServerLevel level, Vec3 at, float radius, int color, int ticks) {
		send(level, at, new Shape(COLLAPSE, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(2, ticks)));
	}

	/** A pool that takes {@code open} ticks to reach its size. */
	public static void pool(ServerLevel level, Vec3 at, float radius, int color, int ticks, int open) {
		send(level, at, new Shape(POOL, at.x, at.y, at.z, Math.max(1, open), 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(2, ticks)));
	}

	/**
	 * A bolt of lightning from {@code from} to {@code to}: a jagged channel with forks running off it, a white-hot core
	 * in a glow {@code width} across, that finds a new path every few ticks for its {@code ticks}. Any crackle, arc or
	 * strike between two points (a straight beam is steady power; a bolt is power that jumps).
	 */
	public static void bolt(ServerLevel level, Vec3 from, Vec3 to, float width, int color, int ticks) {
		Vec3 d = to.subtract(from);
		send(level, from.lerp(to, 0.5), new Shape(BOLT, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z, width, color & 0xFFFFFF,
			Math.max(2, ticks), level.getRandom().nextInt(1 << 20), 0.0F, 0.0F));
	}

	/**
	 * A mark left on a surface at {@code at}, lying across the face whose outward side is {@code normal} (null: the
	 * ground): a ragged burn {@code radius} out, glowing {@code color} at first and cooling to {@code cool} as it lies
	 * there for {@code ticks}, then fading. A scorch (glow to char), a frost burn (white to rime), a seared shadow.
	 */
	public static void scorch(ServerLevel level, Vec3 at, @Nullable Vec3 normal, float radius, int color, int cool, int ticks) {
		Vec3 n = normal == null || normal.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : normal.normalize();
		send(level, at, new Shape(SCORCH, at.x, at.y, at.z, (float)n.x, (float)n.y, (float)n.z, radius, color & 0xFFFFFF, Math.max(2, ticks),
			cool & 0xFFFFFF, level.getRandom().nextFloat() * Mth.TWO_PI, 0.0F));
	}

	/**
	 * A 3D tumbling shard ({@code dirt_block_small.geo.json} proportions) flying from {@code from} to {@code to} over
	 * {@code ticks}, tinted {@code color} and scaled by {@code scale} (1.0 = 4/16 block cube).
	 */
	public static void shard(ServerLevel level, Vec3 from, Vec3 to, float scale, int color, int ticks) {
		Vec3 d = to.subtract(from);
		var rand = level.getRandom();
		float sx = (rand.nextFloat() - 0.5F) * 28.0F;
		float sy = (rand.nextFloat() - 0.5F) * 28.0F;
		float sz = (rand.nextFloat() - 0.5F) * 28.0F;
		send(level, from.lerp(to, 0.5), new Shape(SHARD, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z,
			Math.max(0.1F, scale), color & 0xFFFFFF, Math.max(2, ticks), sx, sy, sz));
	}

	/** Throws {@code count} 3D tumbling shards outward from {@code at} across {@code radius}. */
	public static void shardBurst(ServerLevel level, Vec3 at, int count, float radius, float scale, int color, int ticks) {
		var rand = level.getRandom();
		for (int i = 0; i < count; i++) {
			double a = rand.nextDouble() * Math.PI * 2.0;
			double dist = radius * (0.4 + rand.nextDouble() * 0.6);
			double up = (rand.nextDouble() - 0.25) * radius * 0.7;
			Vec3 to = at.add(Math.cos(a) * dist, up, Math.sin(a) * dist);
			shard(level, at, to, scale * (0.75F + rand.nextFloat() * 0.5F), color, ticks);
		}
	}

	/**
	 * A 3D tumbling boulder chunk ({@code dirt_block.geo.json} proportions) flying from {@code from} to {@code to} over
	 * {@code ticks}, tinted {@code color} and scaled by {@code scale} (1.0 = 1 block cube).
	 */
	public static void boulder(ServerLevel level, Vec3 from, Vec3 to, float scale, int color, int ticks) {
		Vec3 d = to.subtract(from);
		var rand = level.getRandom();
		float sx = (rand.nextFloat() - 0.5F) * 16.0F;
		float sy = (rand.nextFloat() - 0.5F) * 16.0F;
		float sz = (rand.nextFloat() - 0.5F) * 16.0F;
		send(level, from.lerp(to, 0.5), new Shape(BOULDER, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z,
			Math.max(0.2F, scale), color & 0xFFFFFF, Math.max(2, ticks), sx, sy, sz));
	}

	/**
	 * A 5-tier rotating 3D tornado funnel ({@code tornado.geo.json} + {@code tornado.json}) standing at {@code at} for
	 * {@code ticks}, scaled to {@code radius} wide and {@code height} tall, tinted {@code color}.
	 */
	public static void tornado(ServerLevel level, Vec3 at, float radius, float height, int color, int ticks) {
		send(level, at, new Shape(TORNADO, at.x, at.y, at.z, 0.0F, Math.max(1.0F, height), 0.0F,
			Math.max(0.4F, radius), color & 0xFFFFFF, Math.max(4, ticks)));
	}

	/**
	 * What a one-off cloud of {@code count} dusts spread over ({@code dx}, {@code dy}, {@code dz}) was: a blast that
	 * size, with motes thrown out of it.
	 */
	public static void burst(ServerLevel level, double x, double y, double z, int color, float size, int count, double dx, double dy, double dz) {
		float radius = (float)Math.max(0.4, Math.max(dx, Math.max(dy, dz)) * 2.0);
		blast(level, new Vec3(x, y, z), radius, color, BLAST_TICKS);
		level.sendParticles(wisp(color, size), x, y, z, Mth.clamp(count / 3, 2, BLAST_MOTES), dx, dy, dz, 0.02);
	}

	/** How thick (blocks) and how long (ticks) the beam is that stands where a row of particles drew a line. */
	public static final float LINE_RADIUS = 0.06F;
	public static final int LINE_TICKS = 7;

	/**
	 * What a row of {@code particle} from {@code from} to {@code to} was. If it is one of our lights (a mote, a spark,
	 * a rune) the line is a beam of its colour; anything else (miasma, flame, notes, another mod's) stays a row of
	 * {@code points} particles.
	 */
	public static void line(ServerLevel level, Vec3 from, Vec3 to, ParticleOptions particle, int points) {
		if (particle instanceof Wisp wisp && wisp.kind() != KIND_MIASMA) {
			beam(level, from, to, LINE_RADIUS * Math.max(0.6F, wisp.size()), wisp.color(), LINE_TICKS);
			return;
		}
		Vec3 step = to.subtract(from).scale(1.0 / Math.max(1, points));
		for (int i = 1; i <= points; i++) {
			Vec3 p = from.add(step.scale(i));
			level.sendParticles(particle, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
	}

	/**
	 * What a circle of {@code particle} on the ground round {@code at} was: a shockwave ring of its colour if it is one
	 * of ours (miasma too: murk rolls out as well as light does), else the circle of {@code points} particles.
	 */
	public static void circle(ServerLevel level, ParticleOptions particle, Vec3 at, double radius, int points) {
		if (particle instanceof Wisp wisp) {
			ring(level, at.add(0.0, 0.1, 0.0), (float)radius, wisp.color());
			return;
		}
		for (int i = 0; i < points; i++) {
			double a = i / (double)points * Math.PI * 2.0;
			level.sendParticles(particle, at.x + Math.cos(a) * radius, at.y + 0.2, at.z + Math.sin(a) * radius, 1, 0.1, 0.05, 0.1, 0.0);
		}
	}

	private static void send(ServerLevel level, Vec3 at, Shape shape) {
		// (Kingdoms: Andy's monster pick a6) witches near feel the magic and come to look
		com.jaymospowers.compat.KingdomsCompat.magic(level, at);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(at) <= RANGE * RANGE) {
				ServerPlayNetworking.send(player, shape);
			}
		}
	}
}
