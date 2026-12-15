package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * (Dege's picks: "weather") Home's weather, for the clouds on its ball seen from deep space: how much it's raining and
 * storming in the Overworld. A player out in deep space has no Overworld of their own to read it from, so it's sent on
 * joining and whenever it changes.
 */
public final class HomeMapWeather {
	/** Ticks between looks, and the least change worth sending. */
	private static final int LOOK_EVERY = 40;
	private static final float LEAST_CHANGE = 0.05F;

	private static float rain = -1.0F, storm = -1.0F;
	private static int clock;

	private HomeMapWeather() {
	}

	/** Server → client: home's rain and storm, each 0 to 1. */
	public record Weather(float rain, float storm) implements CustomPacketPayload {
		public static final Type<Weather> TYPE = new Type<>(JaymosPowers.id("home_map_weather"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Weather> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeFloat(p.rain);
				buf.writeFloat(p.storm);
			},
			buf -> new Weather(buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Weather> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Weather.TYPE, Weather.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++clock % LOOK_EVERY != 0) {
				return;
			}
			ServerLevel home = server.overworld();
			float nowRain = home.getRainLevel(1.0F), nowStorm = home.getThunderLevel(1.0F);
			if (Math.abs(nowRain - rain) < LEAST_CHANGE && Math.abs(nowStorm - storm) < LEAST_CHANGE) {
				return;
			}
			rain = nowRain;
			storm = nowStorm;
			sendAll(server);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.getPlayer(),
			new Weather(server.overworld().getRainLevel(1.0F), server.overworld().getThunderLevel(1.0F))));
	}

	private static void sendAll(MinecraftServer server) {
		Weather weather = new Weather(rain, storm);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			send(player, weather);
		}
	}

	private static void send(ServerPlayer player, Weather weather) {
		if (ServerPlayNetworking.canSend(player, Weather.TYPE)) {
			ServerPlayNetworking.send(player, weather);
		}
	}
}
