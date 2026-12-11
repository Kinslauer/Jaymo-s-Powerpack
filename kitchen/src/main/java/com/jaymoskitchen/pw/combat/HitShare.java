package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Andy's Visceral pick (2026-12-01): "the camera kick backs off on armour". How much of a blow the armour over where it
 * landed let through ({@link Blows#meetArmour}), told to the one who dealt it and the one who took it, so their camera
 * kick (Combo Clash's, client {@code HitFeelMixin}) is as heavy as the blow got: dull on plate that turned it, full on a
 * clean one. The blow's hurt comes before Combo Clash tells clients it landed, so this always arrives first.
 */
public final class HitShare {
	/** Server to client: the blow just landed on {@code target} got {@code share} (0 to 1) through its armour. */
	public record Share(int target, float share) implements CustomPacketPayload {
		public static final Type<Share> TYPE = new Type<>(JaymosPowers.id("hit_share"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Share> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Share::target,
			ByteBufCodecs.FLOAT, Share::share, Share::new);

		@Override
		public Type<Share> type() {
			return TYPE;
		}
	}

	private HitShare() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Share.TYPE, Share.CODEC);
	}

	/** {@code attacker}'s blow on {@code victim} got {@code share} of itself through the armour. */
	static void tell(LivingEntity victim, LivingEntity attacker, float share) {
		Share packet = new Share(victim.getId(), Math.max(0.0F, Math.min(1.0F, share)));
		if (attacker instanceof ServerPlayer player && Fights.ours(player)) {
			ServerPlayNetworking.send(player, packet);
		}
		if (victim instanceof ServerPlayer player && Fights.ours(player)) {
			ServerPlayNetworking.send(player, packet);
		}
	}
}
