package com.jaymospowers.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** (Evenfall patch 4) What Halcyon's fight tells the client beyond the entities themselves: where Malgrin is about to strike. */
public final class HalcyonNet {
	private HalcyonNet() {
	}

	/**
	 * Server → client: a ring on Halcyon's back (her own frame: {@code lx} along her, {@code ly} up, {@code lz} across) that
	 * fills over {@code ticks}, where Malgrin's blow or a crystal will land.
	 */
	public record Telegraph(int whale, float lx, float ly, float lz, float radius, int ticks) implements CustomPacketPayload {
		public static final Type<Telegraph> TYPE = new Type<>(JaymosPowers.id("halcyon_telegraph"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Telegraph> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.whale);
				buf.writeFloat(p.lx);
				buf.writeFloat(p.ly);
				buf.writeFloat(p.lz);
				buf.writeFloat(p.radius);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Telegraph(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt()));

		@Override
		public Type<Telegraph> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Telegraph.TYPE, Telegraph.CODEC);
	}

	/** Send to every player within {@code range} of {@code at}. */
	static void near(ServerLevel level, Vec3 at, double range, CustomPacketPayload payload) {
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(at) < range * range) {
				ServerPlayNetworking.send(p, payload);
			}
		}
	}
}
