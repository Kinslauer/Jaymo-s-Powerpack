package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The suns the {@link Others other Overworlds} go by (Andy's picks, 2026-12-29: "They also are within their own galaxies and multiverses so you
 * can see them if you get there"): each has one of its own with that one world by it, in the same deep space as ours but much too far out to fly
 * to, and a tear out past the last of our orbits that comes out by it ({@link #through}). The tears are seen from the start.
 * <p>
 * Each of these worlds is our own over again, so one is as big as home out there, and you come down on the same part of it that you
 * came in over, as you do at home ({@link #spot}).
 */
public enum OtherSun {
	/** Where nobody ever came: a quiet, pale old sun. */
	HUSH(ZFighterSpace.HUSH, new Vec3(0.0, 0.0, -120000.0), 330.0, 0xFFF3D6, new Vec3(-3300.0, 260.0, -3500.0)),
	/** The Wroth's: swollen and bruised, burning low. */
	WROTH(ZFighterSpace.WROTH, new Vec3(-120000.0, 0.0, 0.0), 520.0, 0xC25AE0, new Vec3(-4800.0, -240.0, 700.0)),
	/** The Spared's: as bright as ours. What's left of the world that fell on it still goes round it. */
	SPARED(ZFighterSpace.SPARED, new Vec3(-240000.0, 0.0, 0.0), 400.0, 0xFFD27A, new Vec3(-3500.0, 420.0, 3300.0));

	// ---- tuning ----
	/** How big its world is (as home: blocks), how far off its sun, and how high. */
	public static final double RADIUS = SpaceFlight.HOME_RADIUS;
	private static final Vec3 OFF = new Vec3(1500.0, 60.0, 0.0);
	/** Their galaxies are each this far across at the most. */
	private static final double WIDE = 50000.0;
	/** The other end of its tear, from its sun; how near an end's middle takes you through, how far past the other end you come out, and how slowly at the least. */
	private static final Vec3 END = new Vec3(3400.0, 140.0, 0.0);
	public static final double TEAR = 26.0;
	private static final double OUT = TEAR + 14.0, SLOWEST = 0.8;
	/** The other end is made ready with somebody this near one. */
	private static final double READY = 320.0;
	private static final int READY_EVERY = 20;
	private static final int OURS = 0x9FD0FF;

	private final int dest, rgb;
	private final double sunRadius;
	/** Its sun, its world, and the two ends of its tear: ours and its own. */
	public final Vec3 sun, centre, near, far;

	OtherSun(int dest, Vec3 sun, double sunRadius, int rgb, Vec3 near) {
		this.dest = dest;
		this.sun = sun;
		this.sunRadius = sunRadius;
		this.rgb = rgb;
		this.near = near;
		this.centre = sun.add(OFF);
		this.far = sun.add(END);
	}

	/** Its place in {@link ZFighterSpace#DESTS}. */
	public int dest() {
		return this.dest;
	}

	/** The colour of its light. */
	public int rgb() {
		return this.rgb;
	}

	public double sunRadius() {
		return this.sunRadius;
	}

	/** How near its sun's middle it burns. */
	public double sunHeat() {
		return this.sunRadius * 1.45;
	}

	public ResourceKey<Level> level() {
		return ZFighterSpace.DESTS[this.dest].level();
	}

	/** The one at place {@code dest} of {@link ZFighterSpace#DESTS}, or null. */
	public static @Nullable OtherSun of(int dest) {
		int at = dest - ZFighterSpace.HUSH;
		return at >= 0 && at < values().length ? values()[at] : null;
	}

	public static @Nullable OtherSun of(@Nullable Level level) {
		if (level != null) {
			for (OtherSun one : values()) {
				if (one.level() == level.dimension()) {
					return one;
				}
			}
		}
		return null;
	}

	public static boolean is(int dest) {
		return of(dest) != null;
	}

	/** The one whose galaxy {@code at} (in deep space) is in, or null: ours, the Far Shore's or the Black Reef's. */
	public static @Nullable OtherSun at(Vec3 at) {
		for (OtherSun one : values()) {
			if (Math.abs(at.x - one.sun.x) < WIDE && Math.abs(at.z - one.sun.z) < WIDE) {
				return one;
			}
		}
		return null;
	}

	/** Whether {@code player} has ever stood on it. */
	public boolean been(ServerPlayer player) {
		return WorldDoors.stood(player, this.level());
	}

	// ---------------------------------------------------------------- its tear

	/** Where the other end of whichever tear {@code gate} is an end of lies, or null when it's an end of none of these. */
	public static @Nullable Vec3 other(Vec3 gate) {
		for (OtherSun one : values()) {
			if (gate == one.near) {
				return one.far;
			}
			if (gate == one.far) {
				return one.near;
			}
		}
		return null;
	}

	/** The end {@code at} is in (or within {@code off} of), or null. */
	private static @Nullable Vec3 end(Vec3 at, double off) {
		OtherSun over = at(at);
		if (over != null) {
			return at.distanceToSqr(over.far) <= off * off ? over.far : null;
		}
		for (OtherSun one : values()) {
			if (at.distanceToSqr(one.near) <= off * off) {
				return one.near;
			}
		}
		return null;
	}

	/** Where something at {@code at}, going {@code motion}, comes out: past the other end, the same way on. Null when it isn't in one of these tears. */
	public static @Nullable Vec3 through(Vec3 at, Vec3 motion) {
		Vec3 end = end(at, TEAR), other = end == null ? null : other(end);
		if (other == null) {
			return null;
		}
		Vec3 on = motion.lengthSqr() < 1.0E-4 ? end.subtract(at) : motion;
		on = on.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : on.normalize();
		return other.add(on.scale(OUT));
	}

	/** How it goes on from there: as it went in, but never so slowly that it hangs in the way. */
	public static Vec3 onward(Vec3 motion) {
		double speed = motion.length();
		return speed < 1.0E-3 ? new Vec3(SLOWEST, 0.0, 0.0) : motion.scale(Math.max(speed, SLOWEST) / speed);
	}

	/** The far end's chunks made ready for somebody nearing this one, now and then. */
	public static void ready(ServerLevel space, Vec3 at, int now) {
		Vec3 end = now % READY_EVERY == 0 ? end(at, READY) : null, other = end == null ? null : other(end);
		if (other != null) {
			space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(other)), 3);
		}
	}

	/** {@code player} has gone through one and is at {@code at}: the sound of it, a ring of its light, and where they are now. */
	public static void came(ServerPlayer player, Vec3 at) {
		ServerLevel space = player.level();
		OtherSun over = at(at);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 1.2F, 0.5F);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 1.6F, 0.5F);
		Vec3 end = end(at, OUT * 2.0);
		MagicFx.ring(space, at, end == null ? new Vec3(1.0, 0.0, 0.0) : at.subtract(end).normalize(), 12.0F, over == null ? OURS : over.rgb, 20);
		player.sendOverlayMessage((over == null ? Component.translatable("message.jaymospowers.far_shore.back")
			: Component.translatable("message.jaymospowers.other_sun.there", Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[over.dest].key())))
			.withStyle(over == null ? ChatFormatting.AQUA : ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- up off its world, and down onto it

	/** The place of it (x, z) under the point {@code at} of deep space, as home has it. */
	public Vec3 spot(Vec3 at) {
		return SpaceFlight.homeSpot(at.subtract(this.centre).add(SpaceFlight.homeCentre()));
	}

	/** Where you come out in deep space leaving it from (x, z). */
	public Vec3 exit(double x, double z) {
		return this.centre.add(SpaceFlight.homeExit(x, z).subtract(SpaceFlight.homeCentre()));
	}

	/** Which way out that is. */
	public Vec3 facing(double x, double z) {
		return this.exit(x, z).subtract(this.centre).normalize();
	}

	/** Where somebody comes into the top of its sky from {@code at}. */
	public Vec3 arrival(ServerLevel level, Vec3 at) {
		Vec3 spot = this.spot(at);
		return new Vec3(spot.x, Math.min(SpaceFlight.exitY(level), level.getMaxY()) - SpaceFlight.HOME_BELOW_GATE, spot.z);
	}

	/** Where a pod set down by itself lands the first time: the Wroth's own middle (its sky is as deep as ours, so its ground can't be looked for from the top). Null to look for ground as anywhere else. */
	public @Nullable BlockPos landing(ServerLevel level) {
		return this == WROTH ? Wroth.middle(level.getServer()).atY(Wroth.ground(level.getServer())) : null;
	}
}
