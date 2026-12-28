package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.ZFighterPodTrip;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Twain's two lands and the air between them. You weigh less the nearer the middle you come, and at the middle it turns over: what
 * was the ground overhead is under your feet, and you fall the other way. (The two lands are laid far apart in the one level, each
 * with a picture of the other hanging over it, so what turns over is where you are, to the mirrored place on the other.)
 * <p>
 * Rings of pale stone in the ground are wells: jump in one and it lifts you all the way over. The Eye, a round hole in the land
 * overhead right over the middle of each, is the way out: nothing turns over in it, and a flyer goes up through it into the dark.
 */
public final class TwainWeight {
	// ---- tuning ----
	/** The least you weigh, at the middle, and how far from it you weigh all you ever do (blocks). */
	private static final double LEAST = 0.22, FULL = 52.0;
	/** How wide a well lifts (blocks), how strongly, and how high off the ground it takes hold. */
	private static final double WELL = 4.2, HOLD = 0.35;
	private static final int LIFT = 13;
	/** How far under the middle you come out on the other side (blocks), and how fast you must be falling there at the least. */
	private static final double PAST = 1.5, FALLS = 0.25;
	/** Past the middle this soon (ticks), you're not turned over again. */
	private static final int RESTS = 20;
	/** From this high up, the other side is made ready. */
	private static final int READY = 84, READY_EVERY = 10, READY_CHUNKS = 5;

	/** When each was last turned over, and how high each was a tick ago. */
	private static final Map<UUID, Integer> TURNED = new HashMap<>();
	private static final Map<UUID, Double> WAS = new HashMap<>();

	private TwainWeight() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel twain = server.getLevel(ShoreWorld.TWAIN.level());
			if (twain == null || twain.players().isEmpty()) {
				return;
			}
			for (ServerPlayer player : List.copyOf(twain.players())) {
				if (player.isAlive() && !player.isSpectator() && !ZFighterPodTrip.flying(player)) {
					tick(twain, player, server.getTickCount());
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TURNED.clear();
			WAS.clear();
		});
	}

	/** How much of their weight anyone has {@code y} high there. */
	public static double pull(double y) {
		return Math.clamp(LEAST + (1.0 - LEAST) * Math.abs(y - ShoreWorld.MIDDLE) / FULL, LEAST, 1.0);
	}

	/** Whether that place (level x and z) is under the Eye, or out past the edge of the land: nothing turns over there. */
	static boolean open(double x, double z) {
		double lz = z > ShoreWorld.OTHER / 2.0 ? z - ShoreWorld.OTHER : z, off = Math.hypot(x, lz);
		return off < ShoreLand.EYE || off > ShoreLand.LAND + 24.0;
	}

	/** The same place on the other land, {@code y} turned over the middle. */
	static Vec3 mirrored(Vec3 at) {
		boolean other = at.z > ShoreWorld.OTHER / 2.0;
		return new Vec3(at.x, ShoreWorld.MIDDLE * 2.0 - at.y, other ? at.z - ShoreWorld.OTHER : at.z + ShoreWorld.OTHER);
	}

	private static void tick(ServerLevel level, ServerPlayer player, int now) {
		UUID id = player.getUUID();
		double y = player.getY(), was = WAS.getOrDefault(id, y), up = y - was;
		WAS.put(id, y);
		if (y < level.getMinY() - 8) {
			// (off the edge: it doesn't let go of you, it brings you back between the two)
			BlockPos ground = ShoreWorld.TWAIN.landing(level);
			WAS.remove(id);
			player.getRootVehicle().teleport(new TeleportTransition(level, new Vec3(ground.getX() + 0.5, ShoreWorld.MIDDLE - 8.0, ground.getZ() + 0.5), Vec3.ZERO, player.getYRot(), player.getXRot(),
				TeleportTransition.DO_NOTHING));
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 240, 0, false, false, true));
			player.resetFallDistance();
			return;
		}
		if (y > READY && y < ShoreWorld.MIDDLE + 40 && now % READY_EVERY == 0) {
			level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(BlockPos.containing(mirrored(player.position()))), READY_CHUNKS);
		}
		if (y > ShoreWorld.MIDDLE && !open(player.getX(), player.getZ()) && now - TURNED.getOrDefault(id, -RESTS) >= RESTS) {
			over(level, player, up);
			TURNED.put(id, now);
			WAS.remove(id);
			return;
		}
		well(level, player, up, now);
	}

	/** Turned over the middle: the same way on, falling to the other land. */
	private static void over(ServerLevel level, ServerPlayer player, double up) {
		Entity body = player.getRootVehicle();
		Vec3 at = mirrored(body.position()), go = body.getDeltaMovement();
		// (their feet are where their head was)
		at = new Vec3(at.x, Math.min(at.y, ShoreWorld.MIDDLE - PAST) - body.getBbHeight(), at.z);
		Vec3 falls = new Vec3(go.x, -Math.max(FALLS, Math.min(1.5, up)), go.z);
		level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 0.6F);
		body.teleport(new TeleportTransition(level, at, falls, body.getYRot(), -body.getXRot(), TeleportTransition.DO_NOTHING));
		player.resetFallDistance();
		player.syncVelocity = true;
		level.playSound(null, BlockPos.containing(at), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 0.8F);
	}

	/** In a well: lifted when they jump, let down softly when they come in from over it. */
	private static void well(ServerLevel level, ServerPlayer player, double up, int now) {
		if (player.isPassenger() || player.getAbilities().flying || player.isFallFlying()) {
			return;
		}
		boolean other = player.getZ() > ShoreWorld.OTHER / 2.0;
		double lz = other ? player.getZ() - ShoreWorld.OTHER : player.getZ();
		double[] well = ShoreLand.of(ShoreWorld.TWAIN, level.getSeed()).well(other ? 1 : 0, (int) Math.floor(player.getX()), (int) Math.floor(lz));
		if (well == null || Math.hypot(player.getX() - well[0], lz - well[1]) > WELL) {
			return;
		}
		if (now % 4 == 0) {
			level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.4, player.getZ(), 3, 1.4, 0.6, 1.4, 0.02);
		}
		player.resetFallDistance();
		if (!player.onGround() && up > HOLD * 0.25 && now - TURNED.getOrDefault(player.getUUID(), -200) > 60) {
			if (!player.hasEffect(MobEffects.LEVITATION)) {
				level.playSound(null, player.blockPosition(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.8F, 1.3F);
			}
			player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 8, LIFT, false, false, false));
		} else if (up < -0.2) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false, false));
		}
	}
}
