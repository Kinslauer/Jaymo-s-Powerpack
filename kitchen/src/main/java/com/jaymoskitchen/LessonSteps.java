package com.jaymoskitchen;

import com.jaymoskitchen.climate.BodyHeat;
import com.jaymoskitchen.climate.Thirst;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Kitchen's part of Jaymo's Powers' small lessons (Andy's picks, 2026-12-27: heat, cold, thirst and food among what's taught
 * first): the first time you're parched, chilled or too warm, what to do about it, ticked as you drink, eat and come right.
 * Told through Fabric Loader's object share, so without Powers it's nothing.
 */
public final class LessonSteps {
	private static final String SHARE = "jaymos:lesson";
	private static final int EVERY = 20, PARCHED = Thirst.MAX / 2;
	/** Come right again: body heat within this of neither. */
	private static final float RIGHT = BodyHeat.WARM * 0.5F;
	/** Whoever has been too hot or too cold, and hasn't come right yet. */
	private static final Set<UUID> OFF = new HashSet<>();

	private LessonSteps() {
	}

	static void init() {
		Thirst.DRANK.add(player -> did(player, "live.drink"));
		ServerTickEvents.END_SERVER_TICK.register(LessonSteps::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OFF.clear());
	}

	/** {@code player} did {@code step}, or ran into what a lesson is about (its name alone). */
	@SuppressWarnings("unchecked")
	public static void did(ServerPlayer player, String step) {
		if (FabricLoader.getInstance().getObjectShare().get(SHARE) instanceof BiConsumer<?, ?> lessons) {
			((BiConsumer<ServerPlayer, String>)lessons).accept(player, step);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			float body = BodyHeat.body(player);
			if (body <= BodyHeat.CHILLY || body >= BodyHeat.WARM) {
				if (OFF.add(player.getUUID())) {
					did(player, "live");
				}
			} else if (Math.abs(body) < RIGHT && OFF.remove(player.getUUID())) {
				did(player, "live.heat");
			}
			if (Thirst.water(player) == PARCHED) {
				did(player, "live");
			}
		}
	}
}
