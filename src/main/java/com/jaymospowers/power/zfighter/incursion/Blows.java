package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a falling world takes from outside (Andy, 2026-12-25: "you should be able to destroy the planet approaching planet.
 * either with all the energy attacks like meteors and sprit bombs, any destructive attack on that tier"; and "you choose: push
 * it away, or break it").
 * <ul>
 * <li><b>Pushing</b>: a beam held on it. Slower, and the people on it live. Every push also throws it back a little.</li>
 * <li><b>Breaking</b>: any blast on its face, whoever's and whatever's, by the square of its size, so what counts is the big
 * ones: a Spirit Bomb, a full Meteor.</li>
 * <li><b>From the ground</b> of the world it's falling on, once it's closing in, a wave or a Spirit Bomb thrown at it in the sky
 * reaches it, for less.</li>
 * </ul>
 * The more of you there are the more it takes. What each player did is kept ({@link #DEEDS}), for the sharing out after
 * ({@link Endings}).
 */
public final class Blows {
	// ---- tuning ----
	/** The blasts it takes to break it (the sum of their sizes squared), and the ticks of a plain fighter's beam to push it away. */
	static final float BREAK = 4000.0F, PUSH = 3000.0F;
	/** For each player on the server past the first, it takes this much more. */
	static final float EACH_MORE = 0.6F;
	/** From the ground, a blow is worth this share. */
	static final float FROM_GROUND = 0.35F;
	/** A full Meteor's blow (its blast is only the middle of it). */
	static final float METEOR = 420.0F;
	/** A blast this near its face is on it (blocks). */
	private static final double NEAR = 8.0;
	/** One blast never counts for more than this size, and one tick of a beam for no more than this ki. */
	private static final float MOST_BLAST = 16.0F, MOST_PUSH = 4.0F;
	/** Pushed all the way out, it was thrown back this much of its whole way along with it. */
	private static final double THROWN = 0.35;

	/** What each player has done to it: shares of the whole (kept with the world, on the Overworld). */
	public static final AttachmentType<Map<UUID, Float>> DEEDS = AttachmentRegistry.create(JaymosPowers.id("incursion_deeds"),
		b -> b.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.FLOAT)));

	/** While a beam's own burst goes off on it: that pushes, and doesn't break. */
	private static boolean gently;

	private Blows() {
	}

	// ---------------------------------------------------------------- where it's met

	/** Where something going from {@code from} to {@code to} in {@code level}, {@code reach} ahead of its middle, meets the falling world's face; or null. */
	public static @Nullable Vec3 meets(ServerLevel level, Vec3 from, Vec3 to, double reach) {
		if (level.dimension() != SpaceFlight.DEEP_SPACE) {
			return null;
		}
		Incursion.State state = Incursion.state(level.getServer());
		Vec3 centre = Incursion.centre(state);
		return centre == null ? null : meets(centre, state.radius() + reach, from, to);
	}

	/** Where the way from {@code from} to {@code to} first comes within {@code radius} of {@code centre}, or null. */
	static @Nullable Vec3 meets(Vec3 centre, double radius, Vec3 from, Vec3 to) {
		Vec3 off = from.subtract(centre), way = to.subtract(from);
		double c = off.lengthSqr() - radius * radius, a = way.lengthSqr(), b = off.dot(way);
		if (c <= 0.0) {
			return from;
		}
		double root = b * b - a * c;
		if (a < 1.0E-9 || b >= 0.0 || root < 0.0) {
			return null;
		}
		double t = (-b - Math.sqrt(root)) / a;
		return t <= 1.0 ? from.add(way.scale(t)) : null;
	}

	/** Whether something going {@code way} from {@code at} is on its way to the falling world in the sky of the world it's falling on. */
	public static boolean aimedAt(ServerLevel level, Vec3 at, Vec3 way) {
		Incursion.State state = Incursion.state(level.getServer());
		if (!state.closing() || Incursion.level(level.getServer(), state.target()) != level || way.lengthSqr() < 1.0E-9) {
			return false;
		}
		return way.normalize().dot(Incursion.sky(state)) >= Math.cos(Incursion.halfWidth(state));
	}

	// ---------------------------------------------------------------- what it takes

	/** (From every blast) one on its face cracks it. */
	public static void explosion(ServerExplosion explosion) {
		ServerLevel level = explosion.level();
		if (gently || level.dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		Incursion.State state = Incursion.state(level.getServer());
		if (on(state, explosion.center())) {
			float size = Math.min(MOST_BLAST, explosion.radius());
			Entity by = explosion.getIndirectSourceEntity();
			crack(level.getServer(), by instanceof ServerPlayer player ? player : null, size * size);
		}
	}

	/** (From a Meteor's landing, over what its blast does) on its face, a blow by the square of its {@code charge} (0-1). */
	public static void meteor(ServerLevel level, @Nullable ServerPlayer by, Vec3 at, float charge) {
		if (level.dimension() == SpaceFlight.DEEP_SPACE && on(Incursion.state(level.getServer()), at)) {
			crack(level.getServer(), by, METEOR * charge * charge);
		}
	}

	private static boolean on(Incursion.State state, Vec3 at) {
		Vec3 centre = Incursion.centre(state);
		return centre != null && at.distanceTo(centre) <= state.radius() + NEAR;
	}

	/** Runs {@code burst} without its blasts cracking the falling world. */
	public static void gently(Runnable burst) {
		boolean was = gently;
		gently = true;
		try {
			burst.run();
		} finally {
			gently = was;
		}
	}

	/** A blast thrown at it from the ground gets there, worth {@code weight} before the distance takes its share. */
	public static void fromGround(ServerPlayer by, float weight) {
		crack(by.level().getServer(), by, weight * FROM_GROUND);
	}

	/** A tick of {@code by}'s beam on its face, {@code power} behind it (1 a plain fighter's). */
	public static void push(ServerPlayer by, float power) {
		push(by.level().getServer(), by, Math.min(MOST_PUSH, power));
	}

	/** The same from the ground. */
	public static void pushFromGround(ServerPlayer by, float power) {
		push(by.level().getServer(), by, Math.min(MOST_PUSH, power) * FROM_GROUND);
	}

	/** How much more it takes with this many on the server. */
	static float among(MinecraftServer server) {
		return 1.0F + EACH_MORE * Math.max(0, server.getPlayerList().getPlayerCount() - 1);
	}

	static void push(MinecraftServer server, @Nullable ServerPlayer by, float weight) {
		Incursion.State state = Incursion.state(server);
		if (!state.on() || weight <= 0.0F) {
			return;
		}
		float share = weight / (PUSH * among(server));
		remember(server, by, share);
		if (by != null) {
			FarwatchJoining.struck(by, share, true);
		}
		Incursion.State now = state.at(Math.min(Incursion.FAR, state.gap() + share * THROWN * Incursion.FAR)).fought(Math.min(1.0F, state.pushed() + share), state.cracked());
		if (now.pushed() >= 1.0F) {
			Endings.pushedAway(server, now);
		} else {
			Incursion.fought(server, now);
		}
	}

	/** One of the Farwatch hits it (farwatch.FarwatchMeetings): a push. */
	public static void lend(MinecraftServer server, float weight) {
		push(server, null, weight);
	}

	static void crack(MinecraftServer server, @Nullable ServerPlayer by, float weight) {
		Incursion.State state = Incursion.state(server);
		if (!state.on() || weight <= 0.0F) {
			return;
		}
		float share = weight / (BREAK * among(server));
		remember(server, by, share);
		if (by != null) {
			Aftermath.breaks(server, by.getUUID(), share);
			FarwatchJoining.struck(by, share, false);
		}
		Incursion.State now = state.fought(state.pushed(), Math.min(1.0F, state.cracked() + share));
		if (now.cracked() >= 1.0F) {
			Endings.broken(server, now);
		} else {
			Incursion.fought(server, now);
		}
	}

	static void remember(MinecraftServer server, @Nullable ServerPlayer by, float share) {
		if (by == null) {
			return;
		}
		Map<UUID, Float> deeds = new HashMap<>(server.overworld().getAttachedOrElse(DEEDS, Map.of()));
		deeds.merge(by.getUUID(), share, Float::sum);
		server.overworld().setAttached(DEEDS, deeds);
	}
}
