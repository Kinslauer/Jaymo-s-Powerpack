package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy's dialogue review (2026-12-21): "Is that so?" gets one more thing out of them that suits what they opened with. The last
 * line each of them opened a talk on with you (or said to you in a bubble you then answered) is kept here till you answer it;
 * if the lang file has its {@code .go_on}, or one for its whole set ({@code recall.jaymoskingdoms.hugged.go_on} for
 * {@code recall.jaymoskingdoms.hugged.0}), {@link Replies} answers with that, given the line's own arguments.
 */
public final class GoOn {
	static final String GO_ON = ".go_on";
	/** A set's key is looked for this many parts up at most, and never above {@code <kind>.jaymoskingdoms.<set>}. */
	private static final int SETS_UP = 2, LEAST_DOTS = 2;

	/** Player → speaker → the line they opened with. */
	private static final Map<UUID, Map<UUID, Component>> OPENED = new HashMap<>();

	private GoOn() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OPENED.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPENED.remove(handler.player.getUUID()));
	}

	/** {@code who} opened with {@code line} to {@code player}; null forgets whatever it was (a new talk begins). */
	public static void opened(LivingEntity who, ServerPlayer player, @Nullable Component line) {
		if (line == null || keyOf(line) == null) {
			Map<UUID, Component> of = OPENED.get(player.getUUID());
			if (of != null) {
				of.remove(who.getUUID());
			}
			return;
		}
		OPENED.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(who.getUUID(), line);
	}

	/** The one thing more {@code who} has to say on what they opened with to {@code player}, said once; null if there's none. */
	static @Nullable Component more(LivingEntity who, ServerPlayer player) {
		Map<UUID, Component> of = OPENED.get(player.getUUID());
		Component line = of == null ? null : of.remove(who.getUUID());
		String key = line == null ? null : keyOf(line);
		return key == null || !(line.getContents() instanceof TranslatableContents t) ? null : Component.translatable(key, t.getArgs());
	}

	/** {@code line}'s {@code .go_on} key, its own or its set's; null if it has none. */
	private static @Nullable String keyOf(Component line) {
		if (!(line.getContents() instanceof TranslatableContents t)) {
			return null;
		}
		String key = t.getKey();
		for (int up = 0; up <= SETS_UP; up++) {
			if (Language.getInstance().has(key + GO_ON)) {
				return key + GO_ON;
			}
			int dot = key.lastIndexOf('.');
			if (dot < 0 || key.chars().filter(c -> c == '.').count() <= LEAST_DOTS) {
				return null;
			}
			key = key.substring(0, dot);
		}
		return null;
	}
}
