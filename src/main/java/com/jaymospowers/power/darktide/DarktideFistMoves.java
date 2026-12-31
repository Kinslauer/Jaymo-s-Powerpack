package com.jaymospowers.power.darktide;

import com.jaymospowers.combat.Flourish;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.DashBlow;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Darktide's Tide Fists moves:
 * <ul>
 * <li><b>Starfall (diving kick)</b>: airborne with Tide Fists looking down (not sneaking) and attacking dives at an
 * angle into the foe and bounces you back up in the air.</li>
 * <li><b>Wheel Kick</b>: attacking out of a forward dash with Tide Fists spins in a wheel of kicks, carrying light foes
 * along and finishing with a rising kick that lifts you both higher.</li>
 * <li><b>Earth Shatter</b>: plunging down with Tide Fists at high Flow erupts pillars of black water all around you
 * (visual only, no blocks placed or broken).</li>
 * </ul>
 */
final class DarktideFistMoves {
	private static final float EARTH_FLOW_MIN = 75.0F, EARTH_FLOW_COST = 45.0F;
	private static final double EARTH_RADIUS = 6.0;
	private static final float EARTH_DAMAGE = 16.0F;

	private static final class WheelRun {
		final ServerLevel level;
		final Vec3 dir;
		int hitsLeft;
		long nextAt;

		WheelRun(ServerLevel level, Vec3 dir, int hitsLeft, long nextAt) {
			this.level = level;
			this.dir = dir;
			this.hitsLeft = hitsLeft;
			this.nextAt = nextAt;
		}
	}

	private static final Map<UUID, WheelRun> WHEELS = new HashMap<>();
	private static final Map<UUID, Long> STARFALL_CD = new HashMap<>();

	private DarktideFistMoves() {
	}

	static void init() {
		// Wheel Kick on DashBlow with Tide Fists
		DashBlow.register((player, way, dashed) -> {
			if (!dashed || !DarktidePower.has(player) || DarktidePower.live(player).arms != DarktideState.ARMS_FISTS) {
				return false;
			}
			if (WHEELS.containsKey(player.getUUID()) || !DarktidePower.spendFlowQuietly(player, 10.0F)) {
				return false;
			}
			WHEELS.put(player.getUUID(), new WheelRun(player.level(), way.normalize(), 4, player.level().getGameTime()));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_2, SoundSource.PLAYERS, 0.8F, 1.4F);
			Flourish.note(player, "darktide:wheel_kick", 10);
			return true;
		});

		// Starfall diving kick when attacking airborne while looking down with Tide Fists (non-sneak)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player
				|| !source.is(DamageTypes.PLAYER_ATTACK) || entity == player || !DarktidePower.has(player)
				|| DarktidePower.live(player).arms != DarktideState.ARMS_FISTS) {
				return;
			}
			if (!player.onGround() && !player.isShiftKeyDown() && player.getXRot() >= 35.0F) {
				long now = player.level().getGameTime();
				if (now >= STARFALL_CD.getOrDefault(player.getUUID(), 0L)) {
					STARFALL_CD.put(player.getUUID(), now + 12);
					// Bounce off the foe back into the air
					Vec3 away = player.position().subtract(entity.position()).multiply(1.0, 0.0, 1.0);
					away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle().scale(-0.3) : away.normalize().scale(0.35);
					player.setDeltaMovement(away.x, 0.62, away.z);
					player.resetFallDistance();
					player.syncVelocity = true;
					player.connection.send(new ClientboundSetEntityMotionPacket(player));
					ServerLevel level = player.level();
					Vec3 at = entity.getBoundingBox().getCenter();
					MagicFx.ring(level, at, player.getLookAngle(), 1.4F, DarktideLooks.PALE, 8);
					DarktideLooks.ink(level, at, 12, 0.4);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, 1.2F);
					Flourish.note(player, "darktide:starfall", 10);
				}
			}
		});

		// Earth Shatter on plunge landing with Tide Fists at high Flow
		AirFight.PLUNGE_LANDED.add(DarktideFistMoves::onPlungeLand);

		ServerTickEvents.END_SERVER_TICK.register(DarktideFistMoves::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			WHEELS.remove(handler.player.getUUID());
			STARFALL_CD.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WHEELS.clear();
			STARFALL_CD.clear();
		});
	}

	private static void onPlungeLand(ServerPlayer player) {
		if (!DarktidePower.has(player) || DarktidePower.live(player).arms != DarktideState.ARMS_FISTS) {
			return;
		}
		DarktideLive live = DarktidePower.live(player);
		if (live.flow < EARTH_FLOW_MIN || !DarktidePower.spendFlowQuietly(player, EARTH_FLOW_COST)) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 origin = player.position();
		// 8 pillars of black water erupting around the player (pure MagicFx, no blocks placed/broken)
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI * 0.25;
			Vec3 base = origin.add(Math.cos(a) * 3.5, 0.1, Math.sin(a) * 3.5);
			MagicFx.beam(level, base, base.add(0.0, 5.5, 0.0), 0.55F, DarktideLooks.INK, 14);
			DarktideLooks.ink(level, base.add(0.0, 1.5, 0.0), 10, 0.5);
		}
		MagicFx.blast(level, origin.add(0.0, 0.5, 0.0), (float) EARTH_RADIUS, DarktideLooks.DEEP);
		MagicFx.ring(level, origin.add(0.0, 0.2, 0.0), null, (float) EARTH_RADIUS, DarktideLooks.PALE, 14);
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2F, 0.55F);
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 1.2F, 0.5F);
		Shakes.send(player, 1.8F, origin);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(EARTH_RADIUS, 3.0, EARTH_RADIUS),
			e -> e.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(player, e) && !player.isAlliedTo(e))) {
			DarktideMoves.hit(player, foe, EARTH_DAMAGE);
			if (!Mortality.boss(foe) && foe.getBbHeight() <= 2.6) {
				Vec3 out = foe.position().subtract(origin).multiply(1.0, 0.0, 1.0);
				out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.85, 0.0) : out.normalize().scale(0.6).add(0.0, 0.85, 0.0);
				foe.setDeltaMovement(out);
				foe.needsSync = true;
				foe.syncVelocity = true;
			}
		}
		Flourish.note(player, "darktide:earth_shatter", 18);
	}

	private static void tick(MinecraftServer server) {
		if (WHEELS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, WheelRun>> it = WHEELS.entrySet().iterator(); it.hasNext(); ) {
			var entry = it.next();
			WheelRun run = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || player.level() != run.level
				|| DarktidePower.live(player).arms != DarktideState.ARMS_FISTS) {
				it.remove();
				continue;
			}
			long now = run.level.getGameTime();
			if (now < run.nextAt) {
				continue;
			}
			boolean last = run.hitsLeft <= 1;
			run.nextAt = now + 3;
			float dmg = DarktideMoves.weapon(player) * (last ? 0.9F : 0.45F);
			Vec3 vel = last ? new Vec3(run.dir.x * 0.35, 0.65, run.dir.z * 0.35) : new Vec3(run.dir.x * 0.55, 0.12, run.dir.z * 0.55);
			player.setDeltaMovement(vel);
			player.resetFallDistance();
			player.syncVelocity = true;
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
			Vec3 center = player.position().add(run.dir.scale(1.2)).add(0.0, 0.8, 0.0);
			MagicFx.ring(run.level, center, run.dir, 1.3F, DarktideLooks.PALE, 6);
			run.level.playSound(null, center.x, center.y, center.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.2F + (4 - run.hitsLeft) * 0.15F);
			for (LivingEntity foe : run.level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(2.4),
				e -> e.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(player, e) && !player.isAlliedTo(e))) {
				DarktideMoves.hit(player, foe, dmg);
				if (!Mortality.boss(foe) && foe.getBbHeight() <= 2.4) {
					if (last) {
						AirFight.launchFromHit(player, foe);
					} else {
						foe.setDeltaMovement(run.dir.x * 0.55, 0.25, run.dir.z * 0.55);
						foe.needsSync = true;
						foe.syncVelocity = true;
					}
				}
			}
			if (--run.hitsLeft <= 0) {
				it.remove();
			}
		}
	}
}
