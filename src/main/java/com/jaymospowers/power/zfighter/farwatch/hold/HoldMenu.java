package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** A short list to choose from in the Farwatch's hold: a lift's floors, or where to at the front desk ({@code client …others.HoldScreen}). */
public final class HoldMenu {
	/** What it is: a choice of floors, or of somewhere to be shown the way to, or a file to read. */
	public static final int LIFT = 0, DESK = 1, FILE = 2;

	/** Server → client: choose one of {@code rows}; {@code here} (-1: none) is where you are already. */
	public record Open(int kind, Component title, List<Component> rows, int here) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosPowers.id("hold_menu"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Open::kind,
			ComponentSerialization.STREAM_CODEC, Open::title,
			ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(64)), Open::rows,
			ByteBufCodecs.INT, Open::here,
			Open::new);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Client → server: this one. */
	public record Pick(int kind, int row) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("hold_pick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::kind, ByteBufCodecs.VAR_INT, Pick::row, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private HoldMenu() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (!player.isAlive() || player.isSpectator() || !FarwatchHold.inside(player)) {
				return;
			}
			switch (payload.kind()) {
				case LIFT -> HoldLift.go(player, payload.row());
				case DESK -> HoldGuide.pick(player, payload.row());
				// (a file is only read)
				default -> {
				}
			}
		});
	}

	static void send(ServerPlayer player, int kind, Component title, List<Component> rows, int here) {
		if (ServerPlayNetworking.canSend(player, Open.TYPE)) {
			ServerPlayNetworking.send(player, new Open(kind, title, rows, here));
		}
	}
}
