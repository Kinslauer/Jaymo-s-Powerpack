package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flying a pod in a world's own sky, both ways: up through the sky bands after the lift until the top is cleared and the world falls
 * away below (Patch 9, tr_cockpit), and down again from the top of any world the pod flies into, onto any spot the pilot picks
 * (Andy, 2026-12-26: "fly it down through the sky onto any spot you choose on any world"). The server moves the pod (collisions
 * and all: a floating isle is something to steer round); the pilot's look is the nose, forward the engine, sprint the boost, back
 * the brakes, jump and sneak lift and lower it. It flies as it does out in the dark ({@link ShipHandling}), but the air ends a slide
 * sooner, and with nothing held it slows to a hover, level.
 * <p>
 * Coming down on the ground is a landing: gently (sneak never lowers it faster than that), or hard and the pod pays for it. Water
 * won't take it; it floats off. The autopilot climbs steeply along its nose, sidestepping what is in the way, or on the way down finds flat
 * ground under it and hands over to the old straight descent ({@code ZFighterPodTrip}). Aerclouds and Cloudbank let a pod through
 * ({@code AercloudBlock}), so the Cloud Sea's overcast and the cloudbed under the Aether are no wall.
 */
public final class PodClimb {
	// ---- tuning ----
	/** How fast the climb gains speed, boosted, and how fast the air kills a slide (blocks a tick, a tick); what a tick of hovering keeps of its speed. */
	static final double PUSH = 0.05, BOOST_PUSH = 0.18, AIR_GRIP = 0.08, HOVER = 0.93;
	/** How fast jump and sneak lift and lower it, near the ground too, and how quickly they take hold (blocks a tick; a tick). */
	static final double LIFT = 0.55, LOWER_NEAR = 0.28, NEAR = 14.0, THRUSTERS = 0.07;
	/** A landing slower than this is gentle; the pod is level under this speed (blocks a tick). */
	static final double GENTLE = 0.6, LEVEL_UNDER = 0.6;
	/** On the autopilot's way down: how fast it goes over to its flat ground, and how near is over it (blocks). */
	static final double GLIDE = 1.0, OVER = 1.0;
	/** How far round it looks for flat ground (blocks), in rings this far apart. */
	static final int FLAT_RANGE = 48, FLAT_STEP = 8;
	/** The steepest the nose points, and how steeply the autopilot climbs along it (degrees). */
	static final double STEEPEST = 89.0, AUTO_NOSE = 68.0;
	/** How far ahead (ticks of travel) the autopilot looks for something in the way, how long a sidestep holds (ticks), how far round it tries (steps of 30 degrees). */
	static final double LOOK_AHEAD = 8.0;
	static final int SIDESTEP_TICKS = 30, SIDESTEP_TRIES = 12;

	/** What a tick in the sky came to: still flying, out over the top, down on the ground, or over the autopilot's landing. */
	public enum Result {
		FLYING, OUT, DOWN, OVER_LANDING
	}

	/** One flight through a world's sky in progress. */
	public static final class Flight {
		final double startY;
		final ShipHandling ship;
		final ShipHull hull;
		public boolean auto;
		boolean boosting;
		int sidestep;
		Vec3 side = Vec3.ZERO;
		int bumps;
		/** On the way down (from deep space) rather than up. */
		public final boolean landing;
		/** The autopilot's flat ground, once found; how hard the pod came down (blocks a tick). */
		public @Nullable BlockPos flat;
		/** A landing yard's pad lit for this ship, for the autopilot to take first. */
		public @Nullable BlockPos pad;
		public double impact;
		/** The fuel burned by boosting since it was last asked. */
		double burned;

		public Flight(ShipHull hull, double startY, boolean auto, boolean landing) {
			this.hull = hull;
			this.ship = new ShipHandling(hull.feel);
			this.startY = startY;
			this.auto = auto;
			this.landing = landing;
		}

		/** Coming in from deep space: already falling, nose down. */
		public Flight falling(float yaw) {
			this.ship.yaw = -yaw;
			this.ship.pitch = -35.0;
			this.ship.vx = this.ship.nose(0);
			this.ship.vy = this.ship.nose(1);
			this.ship.vz = this.ship.nose(2);
			return this;
		}

		/** Off the ground already, going straight up at {@code speed} with the nose {@code pitch} degrees up. */
		public Flight rising(double pitch, double speed) {
			this.ship.pitch = pitch;
			this.ship.vy = speed;
			return this;
		}

		/** The fuel boosting has burned since this was last asked. */
		public double takeBurned() {
			double was = this.burned;
			this.burned = 0.0;
			return was;
		}

		/** Whether the pod came down hard. */
		public boolean hard() {
			return this.impact > GENTLE;
		}
	}

	private PodClimb() {
	}

	/**
	 * One tick through the sky of {@code level}, whose way out is {@code top}. {@code fuel} is the share of the tank left, and
	 * {@code thrift} the share of a boost's fuel this pod burns.
	 */
	public static Result step(ServerPlayer player, ServerLevel level, PodEntity pod, Flight f, double top, float flightShare, @Nullable ServerPlayer guest,
		float fuel, double thrift) {
		if (PodFlight.toggled(player)) {
			f.auto = !f.auto;
			f.flat = null;
			if (f.auto && f.landing) {
				f.flat = f.pad != null ? f.pad : flat(level, pod.blockPosition());
				if (f.flat == null) {
					f.auto = false;
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.no_flat").withStyle(ChatFormatting.GRAY));
				}
			}
		}
		Input keys = player.getLastClientInput();
		if (f.auto && (keys.forward() || keys.sprint() || keys.backward()) && f.landing) {
			// the stick taken back
			f.auto = false;
			f.flat = null;
		}
		double scale = PodFlight.classSpeed(flightShare);
		double cruise = PodFlight.CLIMB_CRUISE * scale * f.hull.cruise, boost = PodFlight.CLIMB_BOOST * scale * f.hull.boost * ShipDamage.bell(pod);
		boolean boosting = !f.auto && keys.sprint() && !keys.backward() && (fuel > 0.0F || player.isCreative());
		double height = height(level, pod);
		// (the ship's yaw grows to the left, an entity's to the right)
		ShipHandling ship = f.ship;
		ship.yaw = -pod.getYRot();
		ShipDamage.maim(ship, pod);
		if (f.auto && f.flat != null) {
			// over to the flat ground, no lower than it is, then straight down on it
			Vec3 over = Vec3.atBottomCenterOf(f.flat).subtract(pod.position()).multiply(1.0, 0.0, 1.0);
			double off = over.length();
			if (off <= OVER) {
				return Result.OVER_LANDING;
			}
			Vec3 go = over.scale(Math.min(GLIDE, off) / off);
			boolean clear = free(level, pod, over.scale(1.0 / off));
			ship.steer(Math.toDegrees(Math.atan2(over.x, over.z)), 0.0, STEEPEST, cruise);
			ship.vx = clear ? go.x : 0.0;
			ship.vy = clear ? 0.0 : LIFT;
			ship.vz = clear ? go.z : 0.0;
		} else if (f.auto) {
			Vec3 dir = upward(level, pod, f);
			// (nose the way it goes)
			ship.steer(Math.toDegrees(Math.atan2(dir.x, dir.z)), Math.toDegrees(Math.asin(Mth.clamp(dir.y, -1.0, 1.0))), STEEPEST, cruise);
			double pace = Math.min(cruise, ship.speed() + PUSH);
			ship.vx = dir.x * pace;
			ship.vy = dir.y * pace;
			ship.vz = dir.z * pace;
		} else {
			boolean pushing = boosting || keys.forward();
			// (hovering, it sits level, so it can be set down looking at the ground)
			ship.steer(-player.getYRot(), -player.getXRot() * (pushing ? 1.0 : Math.min(1.0, ship.speed() / LEVEL_UNDER * 0.5)), STEEPEST, cruise);
			if (boosting && !f.boosting) {
				ship.kick(boost);
				PodFlight.roar(player, pod.position(), new Vec3(ship.nose(0), ship.nose(1), ship.nose(2)));
			}
			boolean slide = PodFlight.input(player).has(PodFlight.SLIDE_KEY);
			if (keys.backward()) {
				ship.brake(0.0);
			} else if (boosting || pushing && !slide) {
				ship.engine(boosting ? boost : cruise, boosting ? BOOST_PUSH : PUSH, slide ? 0.0 : AIR_GRIP);
			} else if (!slide) {
				ship.scale(HOVER);
			}
			if (boosting && !player.isCreative()) {
				f.burned += PodSpace.BOOST_BURN * thrift;
			}
			if (keys.jump() != keys.shift()) {
				double want = keys.jump() ? LIFT : height < NEAR ? -LOWER_NEAR : -LIFT;
				ship.vy += Mth.clamp(want - ship.vy, -THRUSTERS * 2.0, THRUSTERS * 2.0);
			}
		}
		f.boosting = boosting;
		if (pod.isInWater()) {
			// no landing on water: it floats up off it
			ship.vy = Math.max(ship.vy, 0.12);
		}
		double speed = ship.speed();
		if (speed > 0.01) {
			Vec3 before = pod.position();
			pod.move(MoverType.SELF, new Vec3(ship.vx, ship.vy, ship.vz));
			pod.setDeltaMovement(Vec3.ZERO);
			if (pod.verticalCollisionBelow && ship.vy < 0.0 && !f.auto) {
				f.impact = speed;
				pod.setBurn(PodEntity.PARKED);
				return Result.DOWN;
			}
			double moved = pod.position().subtract(before).length();
			if (moved < speed * 0.5) {
				// scraped against an isle or a wall: slows to a crawl and rattles
				ship.scale(0.3);
				if (f.bumps++ % 10 == 0) {
					Shakes.send(player, 0.4F, pod.position());
				}
			}
		}
		pod.setYRot((float) -ship.yaw);
		pod.tilt((float) -ship.pitch, (float) ship.bank);
		pod.setBurn(boosting ? PodEntity.BOOSTING : f.auto || keys.forward() || keys.jump() ? PodEntity.BURNING : PodEntity.COASTING);
		if (boosting && pod.tickCount % 3 == 0) {
			MagicFx.burst(level, pod.getX(), pod.getY() - 0.3, pod.getZ(), MagicFx.EMBER_COLOR, 0.5F, 4, 0.3, 0.1, 0.3);
		}
		if (pod.tickCount % 2 == 0) {
			double span = Math.max(1.0, top - f.startY);
			double left = Math.max(0.0, top - pod.getY());
			int eta = (int)Math.round(left / Math.max(0.3, cruise));
			int flags = (f.auto ? PodFlight.F_AUTO : 0) | (boosting ? PodFlight.F_BOOST : 0) | (f.landing ? PodFlight.F_LANDING : 0);
			PodFlight.State state = new PodFlight.State(PodFlight.PHASE_CLIMB, flags, (float)f.ship.speed(), (float)Mth.clamp((pod.getY() - f.startY) / span, 0.0, 1.0),
				eta, 1.0F, 0.0F, 1.0F, fuel, 0.0F, 0.0F, 0, (float)pod.getX(), (float)pod.getY(), (float)pod.getZ(), pod.getYRot(), pod.getXRot(), -1, -1, 0, 0, 0, 0, -1, -1,
				0.0F, (float)height, List.of());
			ServerPlayNetworking.send(player, state);
			if (guest != null) {
				ServerPlayNetworking.send(guest, state);
			}
		}
		return pod.getY() >= top && (!f.landing || ship.vy > 0.0) ? Result.OUT : Result.FLYING;
	}

	/** How high the pod is over the ground right under it (blocks), or -1 over ground that isn't loaded. */
	private static double height(ServerLevel level, PodEntity pod) {
		BlockPos at = pod.blockPosition();
		if (level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null) {
			return -1.0;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
		// (under a roof of isles the highest ground is over the pod: then what is under it isn't known)
		return pod.getY() < top - 1.0 ? -1.0 : pod.getY() - top;
	}

	/** Flat dry ground under {@code under} or as near it as there is, for the autopilot to land on; null when there is none about. */
	private static @Nullable BlockPos flat(ServerLevel level, BlockPos under) {
		for (int ring = 0; ring <= FLAT_RANGE; ring += FLAT_STEP) {
			for (int dx = -ring; dx <= ring; dx += FLAT_STEP) {
				for (int dz = -ring; dz <= ring; dz += FLAT_STEP) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
						continue;
					}
					BlockPos spot = ZFighterSpace.surface(level, under.getX() + dx, under.getZ() + dz);
					if (spot != null && spot.getY() < under.getY()) {
						return spot;
					}
				}
			}
		}
		return null;
	}

	/** Steeply up the way the nose is, unless something is in the way a few ticks on: then to the side a while, round until there is room. */
	private static Vec3 upward(ServerLevel level, PodEntity pod, Flight f) {
		if (f.sidestep > 0) {
			f.sidestep--;
			return f.side;
		}
		double yaw = Math.toRadians(f.ship.yaw), nose = Math.toRadians(AUTO_NOSE);
		Vec3 up = new Vec3(Math.sin(yaw) * Math.cos(nose), Math.sin(nose), Math.cos(yaw) * Math.cos(nose));
		if (free(level, pod, up)) {
			return up;
		}
		for (int k = 0; k < SIDESTEP_TRIES; k++) {
			double angle = Math.toRadians(30.0 * k);
			Vec3 round = new Vec3(Math.cos(angle) * 0.9, 0.45, Math.sin(angle) * 0.9).normalize();
			if (free(level, pod, round)) {
				f.side = round;
				f.sidestep = SIDESTEP_TICKS;
				return round;
			}
		}
		return up;
	}

	private static boolean free(ServerLevel level, PodEntity pod, Vec3 dir) {
		AABB ahead = pod.getBoundingBox().move(dir.scale(LOOK_AHEAD));
		return level.noCollision(pod, ahead);
	}
}
