package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Solmeri's launch (Andy, 2026-12-29: "take off and landing should be easier ... maybe a super jump too that breaks blocks like
 * the dash", and his pick, one launch for both): in the charge jump's place for whoever flies by the gold. Standing still, Sneak
 * held, Jump held and let go whenever they like, they shoot where they look (never flatter than {@link #LOW}), farther the longer
 * it was held, up to {@link #TOP} blocks, and through what Dash would break and knock aside. Jump tapped on the way flies
 * ({@code GravitasClient} in Kingdoms); without it they come down, and that fall never hurts them.
 * <p>
 * It is as practised as Dash and practises it (one held to the full counts, whoever it hits): a new Solmeri gets {@link #NEW} of
 * the way, and the harder blocks give as they practise.
 * <p>
 * The client moves the body ({@code SuperJumpClient}): at an even pace for {@link #driven} blocks and coasting after. Here the
 * way is cleared ahead of it.
 */
public final class SuperJump {
	/** How far it goes straight up, held to the full and fully practised (blocks); the share of that a new Solmeri gets; and the least. */
	public static final float TOP = 40.0F, NEW = 1.0F / 3.0F, LEAST = 3.0F;
	/** The pace of one that goes {@link #TOP} (blocks a tick); a shorter one is slower. */
	static final double SPEED = 2.0;
	/** Looking flatter than this (degrees up from level) it goes this much up all the same: off the ground, not along it. */
	static final float LOW = 20.0F;
	/** The pull and the drag of the air (a tick), as the game has them. */
	private static final double PULL = 0.08, DRAG = 0.98;
	/** The way is cleared this much farther ahead than they go in a tick (blocks): what the client sees is a little behind. */
	private static final double AHEAD = 2.0;
	/** The way is cleared for this long at the most (ticks), and by then they are off the ground (ticks). */
	private static final int MOST_TICKS = 40, LEAVES = 5;

	private static final class Jump {
		final Vec3 way;
		final double pace;
		final float strength;
		final Set<LivingEntity> hit = new HashSet<>();
		double left;
		int ticks;
		Vec3 last;

		Jump(Vec3 way, double pace, double left, float strength, Vec3 last) {
			this.way = way;
			this.pace = pace;
			this.left = left;
			this.strength = strength;
			this.last = last;
		}
	}

	/** Who is up from one, until they come down or fly. */
	private static final Map<ServerPlayer, Jump> UP = new WeakHashMap<>();

	private SuperJump() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> UP.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) ->
			!(source.is(DamageTypeTags.IS_FALL) && victim instanceof ServerPlayer player && UP.containsKey(player)));
	}

	// ---- both sides ---------------------------------------------------------------------------------------------------

	/** How many blocks straight up one held {@code share} (0 to 1) of the way takes {@code player}. */
	public static double high(Player player, float share) {
		return high(GravitasKit.skill(player, GravitasMove.DASH), share);
	}

	static double high(float skill, float share) {
		return Math.max(LEAST, TOP * (NEW + (1.0F - NEW) * skill) * share);
	}

	/** The pace (blocks a tick) of one that goes {@code high}. */
	public static double pace(double high) {
		return SPEED * Math.sqrt(high / TOP);
	}

	/** How many blocks of {@code high} are driven at {@link #pace}, before it coasts the rest of the way up. */
	public static double driven(double high) {
		return Math.max(0.5, high - coasts(pace(high)));
	}

	/** How far up {@code speed} (blocks a tick) goes by itself. */
	static double coasts(double speed) {
		double far = 0.0;
		for (double v = speed; v > 0.0; v = (v - PULL) * DRAG) {
			far += v;
		}
		return far;
	}

	/** The way one goes for whoever looks along {@code pitch} and {@code yaw}: at least {@link #LOW} up. */
	public static Vec3 way(float pitch, float yaw) {
		return Vec3.directionFromRotation(Math.min(pitch, -LOW), yaw).normalize();
	}

	/** What the client tells the server: held {@code share} of the way, looking along {@code pitch} and {@code yaw}. */
	public static long pack(float share, float pitch, float yaw) {
		long held = Math.round(Mth.clamp(share, 0.0F, 1.0F) * 255.0F);
		long down = Math.round((Mth.clamp(pitch, -90.0F, 90.0F) + 90.0F) / 180.0F * 65535.0F);
		long round = Math.round((Mth.wrapDegrees(yaw) + 180.0F) / 360.0F * 65535.0F);
		return held << 32 | down << 16 | round;
	}

	static float share(long packed) {
		return (packed >>> 32 & 0xFF) / 255.0F;
	}

	static Vec3 way(long packed) {
		return way((packed >>> 16 & 0xFFFF) / 65535.0F * 180.0F - 90.0F, (packed & 0xFFFF) / 65535.0F * 360.0F - 180.0F);
	}

	// ---- the server ---------------------------------------------------------------------------------------------------

	/** {@code player} launched ({@link #pack}). */
	public static void launched(ServerPlayer player, long packed) {
		if (SolmereArms.reach(player) < 0 || !player.isAlive() || player.isSpectator() || player.isPassenger() || !player.onGround() || SolmereArms.failing(player)
			|| SolmereArms.flying(player)) {
			return;
		}
		float share = share(packed);
		double high = high(player, share);
		Jump jump = new Jump(way(packed), pace(high), driven(high), GravitasKit.strength(player, GravitasMove.DASH), player.position());
		UP.put(player, jump);
		if (share >= 0.99F) {
			GravitasActs.practised(player, GravitasMove.DASH, true);
		}
		clear(player.level(), player, jump.way, jump.pace, jump.strength, jump.hit);
	}

	private static void tick() {
		if (UP.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<ServerPlayer, Jump>> it = UP.entrySet().iterator(); it.hasNext();) {
			Map.Entry<ServerPlayer, Jump> entry = it.next();
			ServerPlayer player = entry.getKey();
			Jump jump = entry.getValue();
			if (player.isRemoved() || !player.isAlive() || player.isPassenger() || SolmereArms.flying(player)
				|| ++jump.ticks > LEAVES && (player.onGround() || player.isInWater())) {
				it.remove();
				continue;
			}
			player.resetFallDistance();
			if (jump.left > 0.0 && jump.ticks <= MOST_TICKS) {
				Vec3 now = player.position();
				jump.left -= Math.max(0.0, now.subtract(jump.last).dot(jump.way));
				jump.last = now;
				if (clear(player.level(), player, jump.way, jump.pace, jump.strength, jump.hit)) {
					GravitasActs.practised(player, GravitasMove.DASH, true);
				}
				Vec3 middle = now.add(0.0, player.getBbHeight() * 0.5, 0.0);
				AirFx.rush(player.level(), middle, middle.subtract(jump.way.scale(2.0)));
			}
		}
	}

	/** What {@code user} would meet going {@code pace} a tick along {@code way} breaks, as far as {@code strength} goes, and whoever is there is shoved aside; true if it hurt anyone. */
	static boolean clear(ServerLevel level, LivingEntity user, Vec3 way, double pace, float strength, Set<LivingEntity> hit) {
		AABB body = user.getBoundingBox().inflate(0.2);
		double far = pace + AHEAD;
		for (double d = 0.0; d < far; d += 1.0) {
			GravitasActs.breakBox(level, user, body.move(way.scale(d)).expandTowards(way.scale(Math.min(1.0, far - d))), strength);
		}
		return GravitasActs.through(level, user, body.expandTowards(way.scale(pace)), way, strength, hit);
	}
}
