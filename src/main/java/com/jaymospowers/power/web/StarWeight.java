package com.jaymospowers.power.web;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Weight of the Sun: what the Reef's star gives one of the Solmeri while it's in them (Andy's note, 2026-12-30: "give a solmeri a new
 * ultimate like Ea or the event horizon"; {@link StarHost#sun}). One of the {@link GodTier} ones: Sneak + C held, aimed, once a day.
 * <ol>
 * <li>A small sun stands up over the place, and for {@link #RISE} ticks nothing under it weighs anything: every foe within
 * {@link #REACH} blocks lifts off the ground, up and in towards it, alight.</li>
 * <li>It holds them round it for {@link #HOLD} ticks, burning.</li>
 * <li>Then all its weight comes back at once: they and it go into the ground together. {@link #DAMAGE} at the middle, a crater, and
 * whoever he'd taken is let go. Under a shut sky by day it tears a hole in the black over the spot, as a warded bell does
 * ({@link ShellHoles}).</li>
 * </ol>
 * Cost: no entity of its own; foes looked for every other tick for the six seconds it runs.
 */
final class StarWeight {
	static final String ID = "star_weight";
	// ---- tuning ----
	static final int RISE = 60, HOLD = 50, FALL = 8;
	private static final int END = RISE + HOLD + FALL;
	static final double REACH = 30.0;
	private static final double RANGE = 64.0, HEIGHT = 18.0, LEAST_HEIGHT = 4.0, ROUND = 5.0, BLOW = 34.0;
	static final float DAMAGE = 130.0F;
	private static final float BURNS = 3.0F, SIZE = 5.0F;
	private static final double CRATER = 12.0;
	private static final int FIRES = 20;

	private record Sun(ServerLevel level, long since, Vec3 at, Vec3 ground, Map<UUID, Float> taken) {
	}

	private static final Map<UUID, Sun> SUNS = new HashMap<>();

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move(ID, "power.jaymospowers.web.star_weight.name", StarHost::sun,
		player -> SUNS.containsKey(player.getUUID()), StarHost.GOLD, RANGE, 10.0, StarWeight::open));

	private StarWeight() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SUNS.clear());
	}

	private static void open(ServerPlayer player, Vec3 ground, boolean first) {
		ServerLevel level = player.level();
		var roof = level.clip(new ClipContext(ground.add(0.0, 0.5, 0.0), ground.add(0.0, HEIGHT + SIZE, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double high = roof.getType() == HitResult.Type.MISS ? HEIGHT : Math.max(LEAST_HEIGHT, roof.getLocation().y - ground.y - 2.0);
		Vec3 at = ground.add(0.0, high, 0.0);
		SUNS.put(player.getUUID(), new Sun(level, level.getGameTime(), at, ground, new HashMap<>()));
		UltimateFilm.play(player, UltimateFilm.SKYWARD, 50, at, null, REACH * 2.0);
		MagicFx.beam(level, player.getEyePosition(), at, 0.8F, StarHost.GOLD, 24);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 6.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 4.0F, 1.2F);
	}

	/** Every tick for one who has it. */
	static void tick(ServerPlayer player) {
		GodTier.tick(player, MOVE);
		Sun sun = SUNS.get(player.getUUID());
		if (sun == null) {
			return;
		}
		int t = (int) (sun.level.getGameTime() - sun.since);
		if (t < 0 || t > END + 20 || !player.isAlive() || player.level() != sun.level || player.position().distanceToSqr(sun.at) > 200.0 * 200.0) {
			lost(player);
			return;
		}
		if (t < RISE + HOLD) {
			burnsOver(player, sun, t);
		} else if (t == RISE + HOLD) {
			drops(player, sun);
		} else if (t >= END) {
			lands(player, sun);
			SUNS.remove(player.getUUID());
		}
	}

	private static void burnsOver(ServerPlayer player, Sun sun, int t) {
		ServerLevel level = sun.level;
		float grown = Mth.clamp(t / (float) RISE, 0.0F, 1.0F);
		if (t % 5 == 0) {
			MagicFx.orb(level, sun.at, 1.0F + (SIZE - 1.0F) * grown, StarHost.GOLD, 7);
			MagicFx.orb(level, sun.at, 0.6F + (SIZE - 1.4F) * grown, StarHost.WHITE, 7);
		}
		if (t % 20 == 0) {
			MagicFx.ring(level, sun.ground.add(0.0, 0.3, 0.0), null, (float) (REACH * (0.4 + 0.6 * grown)), StarHost.GOLD, 18);
			level.playSound(null, sun.at.x, sun.at.y, sun.at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 5.0F, 0.6F + 0.5F * grown);
			Shakes.around(level, sun.ground, 48.0, 0.4F + 0.8F * grown);
		}
		if (t % 2 != 0) {
			return;
		}
		double reach = REACH * (0.35 + 0.65 * grown);
		for (LivingEntity foe : foes(player, sun, reach)) {
			Vec3 middle = foe.getBoundingBox().getCenter();
			Vec3 toward = sun.at.subtract(middle);
			double far = toward.length(), give = 1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) * 0.6;
			Vec3 way = far < 1.0E-3 ? new Vec3(0.0, 1.0, 0.0) : toward.scale(1.0 / far);
			// up and in to it, then round it
			Vec3 wanted = far > ROUND + SIZE ? way.scale(Math.min(1.0, 0.25 + 0.05 * far)).add(0.0, 0.12, 0.0) : new Vec3(-way.z, 0.12 * Math.signum(toward.y), way.x).scale(0.55);
			foe.setDeltaMovement(foe.getDeltaMovement().lerp(wanted, 0.35 * give));
			foe.resetFallDistance();
			foe.syncVelocity = true;
			if (t % 10 == 0) {
				foe.igniteForSeconds(3.0F);
				if (far < ROUND * 2.5) {
					GodTier.harm(player, level, foe, BURNS, 4.0F, sun.taken, null);
				}
			}
		}
	}

	/** Its weight comes back: everything goes down. */
	private static void drops(ServerPlayer player, Sun sun) {
		ServerLevel level = sun.level;
		for (LivingEntity foe : foes(player, sun, REACH)) {
			Vec3 in = sun.ground.subtract(foe.position()).multiply(0.12, 0.0, 0.12);
			foe.setDeltaMovement(in.x, -3.2, in.z);
			foe.syncVelocity = true;
		}
		MagicFx.beam(level, sun.at, sun.ground, SIZE * 0.7F, StarHost.WHITE, FALL + 10);
		level.playSound(null, sun.at.x, sun.at.y, sun.at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 8.0F, 0.5F);
	}

	private static void lands(ServerPlayer player, Sun sun) {
		ServerLevel level = sun.level;
		Vec3 at = sun.ground;
		for (LivingEntity foe : foes(player, sun, BLOW)) {
			double far = foe.position().distanceTo(at);
			GodTier.harm(player, level, foe, damage(far), GodTier.PLAYER_MOST, sun.taken, null);
			if (foe instanceof Mob mob && mob.isAlive() && Taken.is(mob)) {
				Taken.free(level, mob, player);
			}
			foe.resetFallDistance();
		}
		GravityMeteorCrater.dig(level, player, at, CRATER, FIRES, true);
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 12.0F, StarHost.WHITE, 20);
		MagicFx.ring(level, at.add(0.0, 0.5, 0.0), null, (float) BLOW, StarHost.GOLD, 24);
		MagicFx.scorch(level, at.add(0.0, 0.05, 0.0), null, 14.0F, StarHost.GOLD, 0x201008, 400);
		Shakes.around(level, at, 160.0, 6.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 10.0F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 8.0F, 0.6F);
		ShellHoles.opens(level, BlockPos.containing(at));
	}

	/** What it does {@code far} blocks from the middle. */
	static float damage(double far) {
		float share = (float) Math.max(0.0, 1.0 - far / BLOW);
		return DAMAGE * share * share + 4.0F * share;
	}

	private static Iterable<LivingEntity> foes(ServerPlayer player, Sun sun, double reach) {
		// (a cylinder: whoever's under it as much as whoever's beside it)
		AABB box = new AABB(sun.ground, sun.at).inflate(reach, 6.0, reach);
		return sun.level.getEntitiesOfClass(LivingEntity.class, box, e -> (!GodTier.spared(player, e) || e instanceof Mob mob && Taken.is(mob))
			&& e.position().subtract(sun.ground).multiply(1.0, 0.0, 1.0).lengthSqr() < reach * reach);
	}

	/** It's gone out of them, or they're down. */
	static void lost(ServerPlayer player) {
		if (SUNS.remove(player.getUUID()) != null || GodTier.charging(player, MOVE)) {
			GodTier.forget(player);
		}
	}
}
