package com.jaymospowers.power.wind;

import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.PickKit;
import com.jaymospowers.core.Powers;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Guided shots, from GlitchyTurtle's Avatar Addon's air guidance (GPL-3.0, see {@code licenses/avatar-addon}). Andy's pick
 * (2026-12-09): the wind bends what a shooter looses (arrows, thrown weapons and items) gently toward whatever they aim
 * near: at most {@link #TURN} degrees a tick toward a creature within {@link #RANGE} blocks and {@link #CONE} degrees of
 * its flight, keeping its speed. Whose shots bend:
 * <ul>
 * <li>a Wind user who has mastered every ability (a passive);</li>
 * <li>anyone Jaymo's Kingdoms says (shared as {@link #SHARE}): a Ranger with the guiding-winds perk, or an Air Sorcerer
 * holding Guiding Winds.</li>
 * </ul>
 */
public final class WindGuidance {
	/** Kingdoms puts a {@code Predicate<ServerPlayer>} here: whether its classes and spells guide this shooter's shots. */
	public static final String SHARE = "jaymos:guided_shooter";
	/** How hard a shot turns (degrees a tick), how far and in how wide a cone it looks, and for how long it's steered (ticks). */
	public static final double TURN = 3.0, RANGE = 16.0, CONE = 20.0;
	public static final int STEER_TICKS = 100;
	/** Slower than this (blocks a tick) a shot has landed or dropped: it's left alone. */
	private static final double STILL = 0.3;

	private record Flight(Projectile shot, ServerPlayer shooter, long until) {
	}

	private static final List<Flight> FLYING = new ArrayList<>();

	private WindGuidance() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Projectile shot && !(shot instanceof AbstractHurtingProjectile) && !(shot instanceof FishingHook)
				&& entity.tickCount == 0 && shot.getOwner() instanceof ServerPlayer shooter && guides(shooter)) {
				FLYING.add(new Flight(shot, shooter, level.getGameTime() + STEER_TICKS));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(WindGuidance::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FLYING.clear());
	}

	/** Whether {@code shooter}'s shots are bent by the wind. */
	public static boolean guides(ServerPlayer shooter) {
		if (Powers.has(shooter, WindPower.INSTANCE) && Mastery.unlocked(shooter) >= Mastery.ALL) {
			return true;
		}
		Object share = FabricLoader.getInstance().getObjectShare().get(SHARE);
		if (share instanceof Predicate<?> predicate) {
			@SuppressWarnings("unchecked")
			Predicate<ServerPlayer> kingdoms = (Predicate<ServerPlayer>) predicate;
			return kingdoms.test(shooter);
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Flight> it = FLYING.iterator(); it.hasNext();) {
			Flight flight = it.next();
			Projectile shot = flight.shot;
			if (shot.isRemoved() || !(shot.level() instanceof ServerLevel level) || level.getGameTime() > flight.until) {
				it.remove();
				continue;
			}
			Vec3 v = shot.getDeltaMovement();
			double speed = v.length();
			if (speed < STILL) {
				it.remove();
				continue;
			}
			LivingEntity mark = mark(flight.shooter, level, shot, v.scale(1.0 / speed));
			if (mark == null) {
				continue;
			}
			Vec3 dir = v.scale(1.0 / speed);
			Vec3 want = mark.getBoundingBox().getCenter().subtract(shot.position()).normalize();
			double angle = Math.acos(Mth.clamp(dir.dot(want), -1.0, 1.0));
			double turn = Math.toRadians(TURN);
			Vec3 next = angle <= turn ? want : dir.lerp(want, turn / angle).normalize();
			shot.setDeltaMovement(next.scale(speed));
			shot.needsSync = true;
		}
	}

	/** The creature nearest the shot's line within the cone and range, or null. */
	private static @Nullable LivingEntity mark(ServerPlayer shooter, ServerLevel level, Projectile shot, Vec3 dir) {
		double cos = Math.cos(Math.toRadians(CONE));
		LivingEntity best = null;
		double bestDot = cos;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, shot.getBoundingBox().inflate(RANGE), e -> PickKit.foe(shooter, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(shot.position());
			double d = to.length();
			if (d > RANGE || d < 1.0E-3) {
				continue;
			}
			double dot = to.scale(1.0 / d).dot(dir);
			if (dot > bestDot) {
				bestDot = dot;
				best = e;
			}
		}
		return best;
	}
}
