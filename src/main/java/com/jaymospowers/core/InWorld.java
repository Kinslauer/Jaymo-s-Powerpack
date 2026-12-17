package com.jaymospowers.core;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A happening shown in the world, not written in chat (Andy, 2026-12-17: "any other happening that shows in text like
 * this should only ever be visible in game"). With Jaymo's Kingdoms there: words are a speech bubble over whoever says
 * them (Kingdoms' Speech), a thing seen is only seen, and a thing far off comes as news (Kingdoms' Post, by pigeon or
 * townsman). Without Kingdoms there are no bubbles or news, so each falls back to the chat line it always was.
 */
public final class InWorld {
	private static boolean looked;
	private static @Nullable MethodHandle say, news;

	private InWorld() {
	}

	/** Kingdoms is there to show things in the world (its bubbles, its news). */
	public static boolean shown() {
		return FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!shown()) {
			return;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			say = lookup.findStatic(Class.forName("com.jaymoskingdoms.Speech"), "say",
				MethodType.methodType(void.class, ServerLevel.class, Entity.class, Component.class, int.class, double.class));
			news = lookup.findStatic(Class.forName("com.jaymoskingdoms.Post"), "news",
				MethodType.methodType(void.class, MinecraftServer.class, Component.class));
		} catch (ReflectiveOperationException | RuntimeException e) {
			say = null;
			news = null;
		}
	}

	/**
	 * {@code speaker} says {@code words} aloud: a bubble over them for players within {@code range}; without Kingdoms,
	 * {@code fallback} (the old "name: words" line) in the chat of players that near.
	 */
	public static void say(Entity speaker, Component words, int color, double range, Component fallback) {
		if (!(speaker.level() instanceof ServerLevel level)) {
			return;
		}
		look();
		if (say != null) {
			try {
				say.invoke(level, speaker, words, color, range);
				return;
			} catch (Throwable t) {
				say = null;
			}
		}
		chat(level, speaker.position(), range, fallback);
	}

	/**
	 * Something players within {@code range} of {@code at} see for themselves (a flash, a roar, a body changing): with
	 * Kingdoms nothing more is said; without it, {@code message} in their chat as before.
	 */
	public static void seen(ServerLevel level, Vec3 at, double range, Component message) {
		if (!shown()) {
			chat(level, at, range, message);
		}
	}

	/** Far-off news: by pigeon or townsman with Kingdoms; without it, to everyone's chat as before. */
	public static void news(MinecraftServer server, Component headline) {
		look();
		if (news != null) {
			try {
				news.invoke(server, headline);
				return;
			} catch (Throwable t) {
				news = null;
			}
		}
		server.getPlayerList().broadcastSystemMessage(headline, false);
	}

	private static void chat(ServerLevel level, Vec3 at, double range, Component message) {
		for (ServerPlayer p : level.players()) {
			if (p.position().distanceToSqr(at) <= range * range) {
				p.sendSystemMessage(message);
			}
		}
	}
}
