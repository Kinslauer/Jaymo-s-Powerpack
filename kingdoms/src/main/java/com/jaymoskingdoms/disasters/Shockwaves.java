package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The shockwave of a great blast (Andy's Disasterpiece picks, x-wave; our own code). A meteor's strike, a volcano's
 * eruption, a cannon shell's or mortar's burst and the biggest explosions ({@link #BIG_BLAST}) send a ring out across the
 * land at {@link #SPEED} blocks a tick, which everyone near sees roll out over the ground ({@code ShockwavesClient}). It
 * goes over hills and round corners (it isn't a line of sight): when it reaches you, a white flash and a jolt, and your
 * ears ring ({@link com.jaymoskingdoms.fight.combat.Deafened}, the blasts' own hush), and you're shoved away from it. All of it the
 * stronger the nearer the blast and the bigger it was, and much weaker indoors ({@link #INDOORS}).
 */
public final class Shockwaves {
	/** How fast the ring rolls out (blocks a tick: slower than sound, so it can be watched). */
	public static final double SPEED = 5.0;
	/** Indoors (no sky over you), it's felt this much. */
	public static final float INDOORS = 0.35F;
	/** A vanilla explosion this big (radius; TNT is 4) or bigger sends one, this many times its radius out. */
	static final float BIG_BLAST = 7.0F;
	static final double BLAST_REACH = 10.0;
	/** A shell's or mortar's burst, how far, how strong. */
	static final double SHELL_REACH = 64.0;
	static final float SHELL_STRENGTH = 0.35F;
	/** A meteor's and an eruption's: reach, and more per magnitude; strength, and more per magnitude. */
	static final double METEOR_REACH = 120.0, METEOR_REACH_PER = 50.0, ERUPTION_REACH = 200.0, ERUPTION_REACH_PER = 60.0;
	static final float METEOR_STRENGTH = 0.45F, ERUPTION_STRENGTH = 0.55F, STRENGTH_PER = 0.1F;
	/** Ringing ears: this long (ticks) at its least, and this much more at full strength. Under this share it doesn't ring. */
	static final int RING_LEAST = 40, RING_MORE = 360;
	static final float RINGS_FROM = 0.15F;
	/** The shove away from it at full strength (blocks a tick). */
	static final double SHOVE = 0.45;

	/** A ring on its way out: where, how far it goes, how strong, when it started. */
	private record Wave(Vec3 at, double reach, float strength, long start) {
	}

	private static final List<Wave> SERVER = new ArrayList<>();

	/** A ring starting out, to draw (and to feel when it reaches you). */
	public record Ring(double x, double y, double z, float reach, float strength) implements CustomPacketPayload {
		public static final Type<Ring> TYPE = new Type<>(JaymosKingdoms.id("shockwave"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ring> CODEC = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, Ring::x, ByteBufCodecs.DOUBLE, Ring::y, ByteBufCodecs.DOUBLE, Ring::z,
			ByteBufCodecs.FLOAT, Ring::reach, ByteBufCodecs.FLOAT, Ring::strength, Ring::new);

		@Override
		public Type<Ring> type() {
			return TYPE;
		}
	}

	private Shockwaves() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Ring.TYPE, Ring.CODEC);
	}

	static void clear() {
		SERVER.clear();
	}

	/** A vanilla explosion went off: a ring if it's one of the biggest. */
	public static void explosion(ServerExplosion explosion) {
		if (explosion.radius() >= BIG_BLAST) {
			start(explosion.level(), explosion.center(), explosion.radius() * BLAST_REACH, Math.min(1.0F, explosion.radius() / 16.0F));
		}
	}

	/** A cannon shell or mortar burst at {@code at}. */
	public static void shell(ServerLevel level, Vec3 at) {
		start(level, at, SHELL_REACH, SHELL_STRENGTH);
	}

	/** A meteor of {@code magnitude} struck at {@code at}. */
	static void meteor(ServerLevel level, Vec3 at, int magnitude) {
		start(level, at, METEOR_REACH + METEOR_REACH_PER * magnitude, Math.min(1.0F, METEOR_STRENGTH + STRENGTH_PER * magnitude));
	}

	/** A volcano of {@code magnitude} erupted at {@code at}. */
	static void eruption(ServerLevel level, Vec3 at, int magnitude) {
		start(level, at, ERUPTION_REACH + ERUPTION_REACH_PER * magnitude, Math.min(1.0F, ERUPTION_STRENGTH + STRENGTH_PER * magnitude));
	}

	/** A ring {@code reach} blocks out from {@code at}, {@code strength} (0-1) at the blast. */
	public static void start(ServerLevel level, Vec3 at, double reach, float strength) {
		if (level != level.getServer().overworld()) {
			return;
		}
		SERVER.add(new Wave(at, reach, strength, level.getGameTime()));
		Ring ring = new Ring(at.x, at.y, at.z, (float)reach, strength);
		double seen = reach + 96.0;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(at) < seen * seen && ServerPlayNetworking.canSend(p, Ring.TYPE)) {
				ServerPlayNetworking.send(p, ring);
			}
		}
	}

	static void tick(MinecraftServer server) {
		if (SERVER.isEmpty()) {
			return;
		}
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		SERVER.removeIf(w -> !roll(level, w, now));
	}

	/** One tick of a ring: whoever its front passes over feels it. False once it's past its reach. */
	private static boolean roll(ServerLevel level, Wave w, long now) {
		double after = (now - w.start()) * SPEED, before = after - SPEED;
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) {
				continue;
			}
			double d = p.position().distanceTo(w.at());
			if (d < Math.max(0.0, before) || d >= after || d > w.reach()) {
				continue;
			}
			float share = (float)(w.strength() * (1.0 - d / w.reach()));
			if (!level.canSeeSky(BlockPos.containing(p.getEyePosition()))) {
				share *= INDOORS;
			}
			if (share >= RINGS_FROM) {
				com.jaymoskingdoms.fight.combat.Deafened.ring(p, Math.round(RING_LEAST + RING_MORE * share));
			}
			Vec3 away = p.position().subtract(w.at()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() > 1.0E-4 && !(p.isCreative() && p.getAbilities().flying)) {
				Vec3 push = away.normalize().scale(SHOVE * share);
				p.setDeltaMovement(p.getDeltaMovement().add(push.x, 0.15 * share, push.z));
				p.syncVelocity = true;
			}
		}
		return before <= w.reach();
	}
}
