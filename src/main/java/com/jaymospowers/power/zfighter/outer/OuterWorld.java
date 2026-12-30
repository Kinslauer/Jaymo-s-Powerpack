package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The worlds nobody had charted (Andy's picks, 2026-12-29; {@code docs/Space-Joined-Plan.md}): out on the rim of our own galaxy, and in the
 * three new ones ({@link Galaxy#fresh}). They hang where they are, and go by a course of their own ({@link #course}) after everything else's.
 * <p>
 * They are all one level, {@link #LEVEL}, each a stretch of it of its own ({@link #APART} blocks along), so there can be as many as we like;
 * which of them somebody is on goes by where they stand ({@link #at}). Coming in, you come down on the part of it you came in over, as at home.
 * <p>
 * Never reorder: a world's stretch of the level, and what players have found, go by its number.
 */
public enum OuterWorld {
	// ours, out on the rim
	HOARFELL("hoarfell", Galaxy.OURS, OuterKind.ICE, 24.0, 5500.0, 640.0, 120.0, 0.9, 0),
	SALTMARROW("saltmarrow", Galaxy.OURS, OuterKind.DESERT, 66.0, 5350.0, -720.0, 110.0, 0.85, 0),
	REDSTAIR("redstair", Galaxy.OURS, OuterKind.MESA, 112.0, 5800.0, 980.0, 125.0, 1.0, 0),
	TANGLEWOLD("tanglewold", Galaxy.OURS, OuterKind.JUNGLE, 158.0, 5450.0, -430.0, 135.0, 1.0, 0),
	LONGLEA("longlea", Galaxy.OURS, OuterKind.PRAIRIE, 201.0, 5900.0, 560.0, 140.0, 0.95, 0),
	FENREACH("fenreach", Galaxy.OURS, OuterKind.MARSH, 247.0, 5400.0, -1050.0, 115.0, 1.1, 0),
	MORELIGHT("morelight", Galaxy.OURS, OuterKind.FUNGAL, 292.0, 5700.0, 870.0, 105.0, 0.7, 0),
	EMBERCLEFT("embercleft", Galaxy.OURS, OuterKind.VOLCANIC, 337.0, 5550.0, -620.0, 118.0, 1.2, 0),
	// the Corvid Spiral
	RIMEWING("rimewing", Galaxy.CORVID, OuterKind.ICE, 40.0, 4300.0, 420.0, 130.0, 0.8, 1),
	CINDERPERCH("cinderperch", Galaxy.CORVID, OuterKind.VOLCANIC, 175.0, 1900.0, -260.0, 110.0, 1.1, 1),
	DUSKMOOR("duskmoor", Galaxy.CORVID, OuterKind.MARSH, 285.0, 3200.0, 180.0, 125.0, 0.9, 1),
	// the Tessaly Drift
	AMBERLOW("amberlow", Galaxy.TESSALY, OuterKind.PRAIRIE, 15.0, 3100.0, -210.0, 145.0, 0.9, 1),
	VINEMOTHER("vinemother", Galaxy.TESSALY, OuterKind.JUNGLE, 140.0, 4000.0, 380.0, 140.0, 0.75, 1),
	SABLEWASTE("sablewaste", Galaxy.TESSALY, OuterKind.DESERT, 260.0, 2200.0, 120.0, 115.0, 1.0, 1),
	// the Hollow Crown
	CROWNSCAR("crownscar", Galaxy.CROWN, OuterKind.MESA, 80.0, 2700.0, 310.0, 130.0, 1.15, 1),
	MOULDERING("mouldering", Galaxy.CROWN, OuterKind.FUNGAL, 205.0, 3700.0, -340.0, 120.0, 0.8, 1),
	WHITEHOLLOW("whitehollow", Galaxy.CROWN, OuterKind.ICE, 325.0, 5000.0, 90.0, 125.0, 1.0, 2),
	// the giants, and the strange ones
	OLD_THUNDER("old_thunder", Galaxy.OURS, OuterKind.GIANT, 89.0, 6050.0, 1500.0, 290.0, 1.3, 0),
	PALE_BESS("pale_bess", Galaxy.OURS, OuterKind.GIANT, 270.0, 6000.0, -1700.0, 260.0, 0.8, 1),
	GELLYMERE("gellymere", Galaxy.OURS, OuterKind.SLIME, 314.0, 5600.0, 1750.0, 120.0, 0.6, 0),
	THE_ROOK("the_rook", Galaxy.CORVID, OuterKind.GIANT, 105.0, 5400.0, 300.0, 300.0, 1.2, 2),
	BLOSSOMDEEP("blossomdeep", Galaxy.CORVID, OuterKind.BLOSSOM, 230.0, 2500.0, 340.0, 130.0, 0.85, 0),
	SHARDHOLM("shardholm", Galaxy.CORVID, OuterKind.SHARD, 340.0, 5700.0, -380.0, 125.0, 1.0, 0),
	GREAT_TESS("great_tess", Galaxy.TESSALY, OuterKind.GIANT, 75.0, 5600.0, -300.0, 320.0, 1.1, 3),
	HIVEMERE("hivemere", Galaxy.TESSALY, OuterKind.HONEY, 200.0, 2900.0, 260.0, 120.0, 0.9, 0),
	CORALLION("corallion", Galaxy.TESSALY, OuterKind.CORAL, 320.0, 3600.0, -420.0, 135.0, 0.95, 0),
	THE_REGENT("the_regent", Galaxy.CROWN, OuterKind.GIANT, 145.0, 5600.0, 200.0, 310.0, 1.4, 4),
	ELDERBOUGH("elderbough", Galaxy.CROWN, OuterKind.GROVE, 20.0, 4100.0, -260.0, 145.0, 0.7, 0),
	UNDERGLASS("underglass", Galaxy.CROWN, OuterKind.GLASS, 265.0, 5200.0, 420.0, 130.0, 0.9, 0),
	/** The one that's alive ({@link OuterMind}). */
	OMMER("ommer", Galaxy.TESSALY, OuterKind.LIVING, 170.0, 5300.0, 520.0, 160.0, 0.85, 0);

	/** Where all of them are. */
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("outer_worlds"));
	/** The courses of a ship to them begin here, and go no further than {@link #LAST}. */
	public static final int COURSE = 1000;
	private static final int LAST = 1999;
	/** How far one's stretch of the level is from the next (blocks). */
	static final int APART = 100000;

	public final String key;
	public final Galaxy galaxy;
	public final OuterKind kind;
	/** Its middle, from its sun's: which way (degrees), how far out, how high; and how big it is in space. */
	private final double angle, off, y, radius;
	/** How it pulls: a share of home's. */
	public final double gravity;
	/** Which look of its kind it has: no two of a kind are quite alike. */
	public final int look;

	OuterWorld(String key, Galaxy galaxy, OuterKind kind, double angle, double off, double y, double radius, double gravity, int look) {
		this.key = key;
		this.galaxy = galaxy;
		this.kind = kind;
		this.angle = angle;
		this.off = off;
		this.y = y;
		this.radius = radius;
		this.gravity = gravity;
		this.look = look;
	}

	private static final OuterWorld[] ALL = values();
	/** The giants' own colours, by look, as {@link OuterKind#low} and the rest: dark bands, pale bands, the storm in them, and the haze. */
	private static final int[][] GIANTS = {{0xB87838, 0xE8C48A, 0x8A4420, 0xF4DCB0}, {0x8AB4D8, 0xDCECF8, 0x4A7CB8, 0xF4FAFF}, {0x2E2440, 0x5A4878, 0x9A5AD0, 0x7A68A0},
		{0x1E8A88, 0x7CD8C0, 0x0E5468, 0xC8F4E8}, {0x7A1E30, 0xC85A50, 0xF0B060, 0xF0B8A0}};

	/** Its colours from space: low ground, high ground, seas, clouds. */
	public int[] colours() {
		return this.kind == OuterKind.GIANT ? GIANTS[this.look % GIANTS.length] : new int[] {this.kind.low, this.kind.high, this.kind.sea, this.kind.cloud};
	}

	/** A ship's course to it. */
	public int course() {
		return COURSE + this.ordinal();
	}

	/** The one course {@code index} goes to, or null. */
	public static @Nullable OuterWorld of(int index) {
		return is(index) ? ALL[index - COURSE] : null;
	}

	/** Whether course {@code index} goes to one of them. */
	public static boolean is(int index) {
		return index >= COURSE && index <= LAST && index - COURSE < ALL.length;
	}

	/** Whether {@code level} is theirs. */
	public static boolean on(Level level) {
		return level.dimension() == LEVEL;
	}

	/** The one with {@code x} in its stretch of the level. */
	static OuterWorld at(double x) {
		return ALL[Math.clamp((long) Math.floor(x / APART + 0.5), 0, ALL.length - 1)];
	}

	/** The one {@code entity} is on, or null. */
	public static @Nullable OuterWorld of(Entity entity) {
		return on(entity.level()) ? at(entity.getX()) : null;
	}

	/** The middle of its stretch of the level (x; z is 0). */
	int middle() {
		return this.ordinal() * APART;
	}

	/** Its middle in deep space. */
	public Vec3 centre() {
		double a = Math.toRadians(this.angle);
		return this.galaxy.centre().add(Math.sin(a) * this.off, this.y, Math.cos(a) * this.off);
	}

	/** How big it is in deep space (radius, blocks). */
	public double radius() {
		return this.radius;
	}

	public Component title() {
		return Component.translatable("space.jaymospowers.outer." + this.key);
	}

	// ---------------------------------------------------------------- up off it, and down onto it

	/** The place of it (x, z in the level) under the point {@code at} of deep space, as home has it. */
	public Vec3 spot(Vec3 at) {
		return SpaceFlight.homeSpot(at.subtract(this.centre()).add(SpaceFlight.homeCentre())).add(middle(), 0.0, 0.0);
	}

	/** Which way out of its middle the place ({@code x}, {@code z}) of the level is. */
	public Vec3 facing(double x, double z) {
		return SpaceFlight.homeExit(x - middle(), z).subtract(SpaceFlight.homeCentre()).normalize();
	}

	/** Where you come out in deep space leaving it from there. */
	public Vec3 exit(double x, double z) {
		return this.centre().add(facing(x, z).scale(this.radius + 30.0));
	}

	/** Open ground to come down on near ({@code x}, {@code z}), found without making any land: the block to stand in. */
	public BlockPos landing(long seed, int x, int z) {
		return OuterLand.of(this, seed).landing(x, z);
	}
}
