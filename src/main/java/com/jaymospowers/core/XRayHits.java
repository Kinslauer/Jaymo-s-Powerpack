package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-01, with a Dying Light clip): "I'd like an xray hit effect ... with blunt weapons, either when they dent,
 * break or critical hit". A blunt blow ({@link Fractures}) that caves in the armour over where it lands, breaks a bone or
 * lands as a critical hit is shown through the body for a moment: everyone who can see the struck one is told, and draws
 * the bone under the skin of the part it struck, lit white, cracked through for a break (the client's
 * {@code XRayLayer}).
 */
public final class XRayHits {
	/** What the blow did: dented the armour over the part, broke its bone, or landed a critical hit. */
	public static final int DENT = 0, BREAK = 1, CRIT = 2;

	/** Server to client: {@code entity}'s {@code part} ({@link Dismember} bit; 0 the trunk) was struck so; {@code seed} shapes the crack. */
	public record Hit(int entity, int part, int kind, int seed) implements CustomPacketPayload {
		public static final Type<Hit> TYPE = new Type<>(JaymosPowers.id("xray_hit"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hit::entity,
			ByteBufCodecs.VAR_INT, Hit::part, ByteBufCodecs.VAR_INT, Hit::kind, ByteBufCodecs.VAR_INT, Hit::seed, Hit::new);

		@Override
		public Type<Hit> type() {
			return TYPE;
		}
	}

	private XRayHits() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Hit.TYPE, Hit.CODEC);
	}

	/** Whether {@code attacker}'s blow lands as a critical hit (falling, off the ground, not climbing, swimming or riding). */
	static boolean critical(LivingEntity attacker) {
		return attacker instanceof Player player && player.fallDistance > 0.0F && !player.onGround() && !player.onClimbable()
			&& !player.isInWater() && !player.isPassenger() && !player.isSprinting();
	}

	/** Shows {@code target}'s {@code part} struck so ({@link #DENT}, {@link #BREAK}, {@link #CRIT}) to everyone who sees it. */
	static void show(LivingEntity target, int part, int kind) {
		Hit hit = new Hit(target.getId(), part, kind, target.getRandom().nextInt(65536));
		for (ServerPlayer player : PlayerLookup.tracking(target)) {
			ServerPlayNetworking.send(player, hit);
		}
		if (target instanceof ServerPlayer self) {
			ServerPlayNetworking.send(self, hit);
		}
	}
}
