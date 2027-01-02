package com.jaymospowers.power.chrono;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Power parity 5 (Andy's picks, 2026-12-09), "Skipped second": Back + V while locked onto a foe ({@link LockOn#target})
 * and time stutters. You are behind it, facing its back, and a golden afterimage of you stands a moment where you were
 * (drawn by the clients, {@link Ghost}). The foe is caught in the stutter: held still for {@link #STUTTER_TICKS}, then it
 * turns to find you. Its own cooldown ({@link #COOLDOWN}); plain V is Overclock, its phase and its toggle as ever.
 */
public final class ChronoSkipBehind {
	/** How far the foe may be (blocks), the gap left behind it, how long it is held, the cooldown (ticks). */
	static final double RANGE = 16.0, GAP = 0.4;
	static final int STUTTER_TICKS = 10, COOLDOWN = 80;
	/** How long the afterimage stands (ticks). */
	static final int GHOST_TICKS = 30;

	/**
	 * To every client near: golden afterimages of {@code owner} standing at {@code spots}, facing {@code yaws}, for
	 * {@code life} ticks (the skip's one, or Overclock's dash flurry, {@link ChronoFlurry}).
	 */
	public record Ghost(int owner, List<Vec3> spots, List<Float> yaws, int life) implements CustomPacketPayload {
		public static final Type<Ghost> TYPE = new Type<>(JaymosPowers.id("chrono_skip_ghost"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ghost> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.owner);
				buf.writeVarInt(p.spots.size());
				for (int i = 0; i < p.spots.size(); i++) {
					Vec3 v = p.spots.get(i);
					buf.writeDouble(v.x);
					buf.writeDouble(v.y);
					buf.writeDouble(v.z);
					buf.writeFloat(p.yaws.get(i));
				}
				buf.writeVarInt(p.life);
			},
			buf -> {
				int owner = buf.readVarInt();
				int n = Math.min(buf.readVarInt(), 16);
				List<Vec3> spots = new ArrayList<>();
				List<Float> yaws = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					spots.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
					yaws.add(buf.readFloat());
				}
				return new Ghost(owner, spots, yaws, buf.readVarInt());
			});

		@Override
		public Type<Ghost> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Long> READY_AT = new HashMap<>();

	private ChronoSkipBehind() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Ghost.TYPE, Ghost.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ChronoRush.TYPE, ChronoRush.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> READY_AT.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> READY_AT.clear());
	}

	/** V pressed: true if this was the skip (Back held, locked on, a foe in reach with room behind it). */
	static boolean key(ServerPlayer player) {
		if (!player.getLastClientInput().backward() || player.isShiftKeyDown() || player.isPassenger()) {
			return false;
		}
		LivingEntity foe = LockOn.target(player);
		ServerLevel level = player.level();
		if (foe == null || !foe.isAlive() || foe == player || foe instanceof TamableAnimal pet && pet.isOwnedBy(player)
			|| foe instanceof Player other && !player.canHarmPlayer(other) || player.distanceTo(foe) > RANGE || !player.hasLineOfSight(foe)) {
			return false;
		}
		if (level.getGameTime() < READY_AT.getOrDefault(player.getUUID(), 0L)) {
			// locked on with Back held, but not ready: nothing (Overclock doesn't go off in its place)
			return true;
		}
		Vec3 spot = behind(player, level, foe);
		if (spot == null) {
			return false;
		}
		Vec3 from = player.position();
		float fromYaw = player.getYRot();
		Vec3 look = foe.position().subtract(spot);
		float yaw = (float)(Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0F;
		player.connection.teleport(spot.x, spot.y, spot.z, yaw, player.getXRot());
		player.resetFallDistance();
		READY_AT.put(player.getUUID(), level.getGameTime() + COOLDOWN);
		// the foe, caught in the stutter
		DarktideStatus.stun(foe, STUTTER_TICKS);
		foe.setDeltaMovement(Vec3.ZERO);
		foe.needsSync = true;
		if (foe instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		ghosts(player, List.of(from), List.of(fromYaw), GHOST_TICKS);
		ChronoFx.particles(level, player, MagicFx.GLYPH, from.x, from.y + 1.0, from.z, 16, 0.3, 0.5, 0.3, 0.3);
		ChronoFx.particles(level, player, MagicFx.GLYPH, spot.x, spot.y + 1.0, spot.z, 16, 0.3, 0.5, 0.3, 0.3);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.5F, 1.8F);
		level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.35F, 1.9F);
		return true;
	}

	/** Where behind {@code foe} (the way it looks) there's room to stand; the other side if not; null if neither. */
	private static @Nullable Vec3 behind(ServerPlayer player, ServerLevel level, LivingEntity foe) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, foe.getYHeadRot());
		double off = foe.getBbWidth() * 0.5 + player.getBbWidth() * 0.5 + GAP;
		for (int side = 0; side < 2; side++) {
			Vec3 spot = foe.position().add(facing.scale(side == 0 ? -off : off));
			if (level.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(spot))) {
				return spot;
			}
		}
		return null;
	}

	/** Sends {@code owner}'s golden afterimages to everyone who sees them. */
	static void ghosts(LivingEntity owner, List<Vec3> spots, List<Float> yaws, int life) {
		Ghost payload = new Ghost(owner.getId(), spots, yaws, life);
		if (owner instanceof ServerPlayer self && ServerPlayNetworking.canSend(self, Ghost.TYPE)) {
			ServerPlayNetworking.send(self, payload);
		}
		for (ServerPlayer other : PlayerLookup.tracking(owner)) {
			if (other != owner && ServerPlayNetworking.canSend(other, Ghost.TYPE)) {
				ServerPlayNetworking.send(other, payload);
			}
		}
	}

	static void forget(ServerPlayer player) {
		READY_AT.remove(player.getUUID());
	}
}
