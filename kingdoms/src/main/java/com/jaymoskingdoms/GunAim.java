package com.jaymoskingdoms;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * A gunner's gun at his shoulder (Andy's pick, 2026-12-17: "he picks a spot at his gun's range, stands still, raises the gun to his
 * shoulder for the red-glint aim, fires"). While a gunner stands to aim with his foe in sight ({@link WeaponSense}), everyone who
 * can see him is told every {@link #EVERY} ticks to hold the pose for {@link #HOLD} ticks more; the client's {@code GunAimPose}
 * lays both arms along the gun, as a crossbow is held, and eases them down once the word stops coming.
 */
public final class GunAim {
	/** How often the word is sent while he aims (ticks), and how long each holds the pose (ticks), a little longer than that. */
	static final int EVERY = 10, HOLD = 16;

	/** Server to client: {@code entity} holds a gun at its shoulder for {@code ticks} more ticks. */
	public record Aim(int entity, int ticks) implements CustomPacketPayload {
		public static final Type<Aim> TYPE = new Type<>(JaymosKingdoms.id("gun_aim"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Aim> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Aim(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Aim> type() {
			return TYPE;
		}
	}

	/** Each aiming gunner and when the word was last sent for him (game time). Weak: a gunner gone is forgotten. */
	private static final Map<Mob, Long> SENT = new WeakHashMap<>();

	private GunAim() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Aim.TYPE, Aim.CODEC);
	}

	/** {@code gunner} has his gun up this tick: the ones who see him are told, at most every {@link #EVERY} ticks. */
	public static void shoulder(Mob gunner) {
		long now = gunner.level().getGameTime();
		Long last = SENT.get(gunner);
		if (last != null && now - last < EVERY && now >= last) {
			return;
		}
		SENT.put(gunner, now);
		Aim packet = new Aim(gunner.getId(), HOLD);
		for (ServerPlayer p : PlayerLookup.tracking(gunner)) {
			if (ServerPlayNetworking.canSend(p, Aim.TYPE)) {
				ServerPlayNetworking.send(p, packet);
			}
		}
	}
}
