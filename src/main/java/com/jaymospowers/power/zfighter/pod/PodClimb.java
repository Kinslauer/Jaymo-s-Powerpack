package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The climb (Patch 9, tr_cockpit): after the lift the pilot flies the pod up through the sky bands of the world they leave, in
 * the real world, until it clears the top and the world falls away below. The server moves the pod (collisions and all: a floating
 * isle is something to steer round); the pilot's look is the nose, forward is the engine, sprint is boost, back is brake. It
 * flies as it does out in the dark ({@link ShipHandling}: the nose swings, the pod leans and slides), but in the air a slide
 * dies away sooner, and with nothing held the pod drifts on slowly the way it points. The autopilot climbs straight up and sidesteps what is in the way. Aerclouds and
 * Cloudbank let a pod through ({@code AercloudBlock}), so the Cloud Sea's overcast and the cloudbed under the Aether are no wall.
 */
public final class PodClimb {
	// ---- tuning ----
	/** How fast the climb gains speed, boosted, and how fast the air kills a slide (blocks a tick, a tick); the share of cruise it drifts at with no key held. */
	static final double PUSH = 0.05, BOOST_PUSH = 0.18, AIR_GRIP = 0.08, IDLE_SHARE = 0.35;
	/** The steepest the nose points, and how far up it points on the autopilot (degrees; the pilot sees out level then). */
	static final double STEEPEST = 89.0, AUTO_NOSE = 25.0;
	/** How far ahead (ticks of travel) the autopilot looks for something in the way, how long a sidestep holds (ticks), how far round it tries (steps of 30 degrees). */
	static final double LOOK_AHEAD = 8.0;
	static final int SIDESTEP_TICKS = 30, SIDESTEP_TRIES = 12;

	/** One climb in progress. */
	public static final class Flight {
		final double startY;
		final ShipHandling ship = new ShipHandling(ShipHandling.POD);
		public boolean auto;
		boolean boosting;
		int sidestep;
		Vec3 side = Vec3.ZERO;
		int bumps;

		public Flight(double startY, boolean auto) {
			this.startY = startY;
			this.auto = auto;
		}
	}

	private PodClimb() {
	}

	/** One tick of the climb; true once the pod is above {@code top}. */
	public static boolean step(ServerPlayer player, ServerLevel level, PodEntity pod, Flight f, double top, float flightShare, @Nullable ServerPlayer guest) {
		if (PodFlight.toggled(player)) {
			f.auto = !f.auto;
		}
		Input keys = player.getLastClientInput();
		double scale = PodFlight.classSpeed(flightShare);
		double cruise = PodFlight.CLIMB_CRUISE * scale, boost = PodFlight.CLIMB_BOOST * scale;
		boolean boosting = !f.auto && keys.sprint() && !keys.backward();
		double target;
		if (boosting) {
			target = boost;
		} else if (keys.forward()) {
			target = cruise;
		} else {
			target = cruise * IDLE_SHARE;
		}
		// (the ship's yaw grows to the left, an entity's to the right)
		ShipHandling ship = f.ship;
		ship.yaw = -pod.getYRot();
		if (f.auto) {
			Vec3 dir = upward(level, pod, f);
			ship.steer(ship.yaw, AUTO_NOSE, STEEPEST, cruise);
			double pace = Math.min(cruise, ship.speed() + PUSH);
			ship.vx = dir.x * pace;
			ship.vy = dir.y * pace;
			ship.vz = dir.z * pace;
		} else {
			ship.steer(-player.getYRot(), -player.getXRot(), STEEPEST, cruise);
			if (boosting && !f.boosting) {
				ship.kick(boost);
				PodFlight.roar(player, pod.position(), new Vec3(ship.nose(0), ship.nose(1), ship.nose(2)));
			}
			if (keys.backward()) {
				ship.brake(0.0);
			} else {
				ship.engine(target, boosting ? BOOST_PUSH : PUSH, PodFlight.input(player).has(PodFlight.SLIDE_KEY) ? 0.0 : AIR_GRIP);
			}
		}
		f.boosting = boosting;
		double speed = ship.speed();
		if (speed > 0.01) {
			Vec3 before = pod.position();
			pod.move(MoverType.SELF, new Vec3(ship.vx, ship.vy, ship.vz));
			pod.setDeltaMovement(Vec3.ZERO);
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
		pod.setBurn(boosting ? PodEntity.BOOSTING : f.auto || keys.forward() ? PodEntity.BURNING : PodEntity.COASTING);
		if (boosting && pod.tickCount % 3 == 0) {
			MagicFx.burst(level, pod.getX(), pod.getY() - 0.3, pod.getZ(), MagicFx.EMBER_COLOR, 0.5F, 4, 0.3, 0.1, 0.3);
		}
		if (pod.tickCount % 2 == 0) {
			double span = Math.max(1.0, top - f.startY);
			double left = Math.max(0.0, top - pod.getY());
			int eta = (int)Math.round(left / Math.max(0.3, cruise));
			int flags = (f.auto ? PodFlight.F_AUTO : 0) | (boosting ? PodFlight.F_BOOST : 0);
			PodFlight.State state = new PodFlight.State(PodFlight.PHASE_CLIMB, flags, (float)f.ship.speed(), (float)Mth.clamp((pod.getY() - f.startY) / span, 0.0, 1.0),
				eta, 1.0F, 0.0F, 1.0F, (float)pod.getX(), (float)pod.getY(), (float)pod.getZ(), pod.getYRot(), pod.getXRot(), -1, -1, 0, 0, 0, 0, -1, -1, 0.0F,
				0.0F, List.of());
			ServerPlayNetworking.send(player, state);
			if (guest != null) {
				ServerPlayNetworking.send(guest, state);
			}
		}
		return pod.getY() >= top;
	}

	/** Straight up, unless something is in the way a few ticks on: then to the side a while, round until there is room. */
	private static Vec3 upward(ServerLevel level, PodEntity pod, Flight f) {
		if (f.sidestep > 0) {
			f.sidestep--;
			return f.side;
		}
		Vec3 up = new Vec3(0.0, 1.0, 0.0);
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
