package com.jaymospowers.power.wind;

import com.jaymospowers.core.LockOn;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Power parity 6 (Andy's picks, 2026-12-09), the gust step: Back + V. Locked onto a foe ({@link LockOn#target}) within
 * {@link #RANGE} blocks and in sight, a gust carries you to its side, facing it. Not locked on and off the ground, it
 * carries you {@link #RISE} blocks up. No cooldown, but only {@link #STEPS} before your feet touch the ground again.
 * Plain V (and Back + V on the ground with no foe) stays Gale Barrier.
 */
public final class WindGustStep {
	/** How far the foe may be, the gap left beside it (blocks). */
	static final double RANGE = 12.0, GAP = 0.5;
	/** How high the air step lifts you (blocks); the upward speed that gets there. */
	static final double RISE = 4.0, RISE_SPEED = 0.86;
	/** Steps allowed between touches of the ground. */
	static final int STEPS = 3;

	private static final Map<UUID, Integer> USED = new HashMap<>();

	private WindGustStep() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(WindGustStep::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> USED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> USED.clear());
	}

	/** Feet on the ground (or in water, or riding) give the steps back. */
	private static void tick(MinecraftServer server) {
		if (USED.isEmpty()) {
			return;
		}
		USED.keySet().removeIf(id -> {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			return p == null || p.onGround() || p.isInWater() || p.isPassenger();
		});
	}

	/** V pressed: true if this was the gust step (Back held and either a foe to step beside or air under you). */
	static boolean key(ServerPlayer player, boolean flying) {
		if (!player.getLastClientInput().backward() || player.isShiftKeyDown() || player.isPassenger() || player.isSpectator()) {
			return false;
		}
		ServerLevel level = player.level();
		LivingEntity foe = LockOn.target(player);
		boolean canStepTo = foe != null && foe.isAlive() && foe != player && !(foe instanceof TamableAnimal pet && pet.isOwnedBy(player))
			&& !(foe instanceof Player other && !player.canHarmPlayer(other)) && player.distanceTo(foe) <= RANGE && player.hasLineOfSight(foe);
		boolean airborne = !player.onGround() && !player.isInWater() && !flying;
		if (!canStepTo && !airborne) {
			return false;
		}
		int used = USED.getOrDefault(player.getUUID(), 0);
		if (used >= STEPS) {
			// out of steps until you land: a puff, and V doesn't fall through to the barrier mid-combo
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 0.25F, 0.6F);
			return true;
		}
		Vec3 from = player.position();
		if (canStepTo) {
			Vec3 spot = beside(player, level, foe);
			if (spot == null) {
				return false;
			}
			Vec3 look = foe.position().subtract(spot);
			float yaw = (float)(Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0F;
			player.connection.teleport(spot.x, spot.y, spot.z, yaw, player.getXRot());
			trail(level, from, spot);
		} else {
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x, RISE_SPEED, v.z);
			player.syncVelocity = true;
			level.sendParticles(ParticleTypes.GUST, from.x, from.y, from.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		player.resetFallDistance();
		USED.put(player.getUUID(), used + 1);
		com.jaymospowers.compat.ComboClashCompat.giveWay(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.6F, 1.3F);
		return true;
	}

	/** A spot beside {@code foe} (left or right of the line from you to it) with room to stand; null if neither side. */
	private static @Nullable Vec3 beside(ServerPlayer player, ServerLevel level, LivingEntity foe) {
		Vec3 line = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (line.lengthSqr() < 1.0E-4) {
			line = Vec3.directionFromRotation(0.0F, player.getYRot());
		}
		Vec3 side = new Vec3(-line.z, 0.0, line.x).normalize();
		double off = foe.getBbWidth() * 0.5 + player.getBbWidth() * 0.5 + GAP;
		int first = player.getRandom().nextBoolean() ? 1 : -1;
		for (int i = 0; i < 2; i++) {
			Vec3 spot = foe.position().add(side.scale(off * (i == 0 ? first : -first)));
			if (level.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(spot))) {
				return spot;
			}
		}
		return null;
	}

	/** A line of wind from where you stood to where the gust set you down. */
	private static void trail(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		int n = Math.max(4, (int)(d.length() * 2.0));
		for (int i = 0; i <= n; i++) {
			Vec3 at = from.add(d.scale(i / (double)n));
			level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 1.0, at.z, 1, 0.1, 0.2, 0.1, 0.0);
		}
		level.sendParticles(ParticleTypes.GUST, to.x, to.y + 1.0, to.z, 1, 0.0, 0.0, 0.0, 0.0);
	}
}
