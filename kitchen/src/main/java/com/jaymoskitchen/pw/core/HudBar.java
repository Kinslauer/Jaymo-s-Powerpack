package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.JaymosPowers;
import java.util.Optional;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Kitchen's own drawn progress bars, for when Jaymo's Powers isn't there to draw them (Vanilla+). Andy (2026-12-10): "the
 * heaving and lifting load bars should be solid loading bars across the board". {@code com.jaymoskitchen.HudBars} sends
 * every bar through {@link #SHARE} in Fabric Loader's object share, which Powers fills when it's installed; without it the
 * bars used to fall back to a line of squares on the action bar. This takes the share instead and sends the bar to the
 * client ({@code pw.client.hud.HudBars}), which draws it as one solid bar. Only started without Powers.
 */
public final class HudBar {
	/** Where Kitchen's sender ({@code com.jaymoskitchen.HudBars}) looks. */
	public static final String SHARE = "jaymos:hud_bar";

	/** Server to client: show (or refresh) bar {@code id}; {@code style} packs its kind, tint, count and whether it has the hands. */
	public record Show(String id, int style, float fill, Optional<Component> caption, Optional<Component> number) implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(JaymosPowers.id("hud_bar"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Show::id,
			ByteBufCodecs.VAR_INT, Show::style,
			ByteBufCodecs.FLOAT, Show::fill,
			ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), Show::caption,
			ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), Show::number,
			Show::new);

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	private HudBar() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
		FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE, (Consumer<Object[]>) HudBar::shared);
	}

	/** From {@code com.jaymoskitchen.HudBars}: {player, id, style, fill, caption or null, number or null}. */
	private static void shared(Object[] bar) {
		ServerPlayer player = (ServerPlayer) bar[0];
		if (ServerPlayNetworking.canSend(player, Show.TYPE)) {
			ServerPlayNetworking.send(player, new Show((String) bar[1], (Integer) bar[2], Math.max(0.0F, Math.min(1.0F, (Float) bar[3])),
				Optional.ofNullable((Component) bar[4]), Optional.ofNullable((Component) bar[5])));
		}
	}
}
