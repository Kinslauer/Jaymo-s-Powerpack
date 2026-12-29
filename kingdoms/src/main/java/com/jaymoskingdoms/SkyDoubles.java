package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Telling somebody at home of the other one of them, met on a world that was falling (Andy's pick, 2026-12-28: "Tell the one at
 * home about it afterwards"). It's offered while you ask them things ({@link AskTopics}), once, and only by a player who met
 * them. What became of the other one is Powers' to say ({@link PowersCompat#skyDouble}).
 */
final class SkyDoubles {
	static final int LINES = 3;
	/** How many lives the other one may have led; Powers' {@code incursion.Parley} has the same, and reckons it the same way. */
	static final int LIVES = 6;
	private static final String K = "talk.jaymoskingdoms.sky.double.";

	private SkyDoubles() {
	}

	/** {@code player} has met the other {@code v}, and hasn't told them. */
	static boolean met(ServerPlayer player, Villager v) {
		return !PowersCompat.skyDouble(player.level().getServer(), v.getUUID(), player.getUUID()).isEmpty();
	}

	static int life(java.util.UUID id) {
		return Math.floorMod(id.hashCode(), LIVES);
	}

	/** They ask who it was, and hear what life the other one had and what came of them. */
	static void open(ServerPlayer player, Villager v) {
		Menus.ask(player, v, Component.translatable(K + "asks." + v.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable(K + "life." + life(v.getUUID())), p -> tell(p, v)),
			Menus.Choice.of(Component.translatable(K + "never_mind"), p -> {
			})));
	}

	private static void tell(ServerPlayer player, Villager v) {
		String fate = PowersCompat.skyDouble(player.level().getServer(), v.getUUID(), player.getUUID());
		if (fate.isEmpty() || !v.isAlive()) {
			return;
		}
		PowersCompat.skyDoubleTold(player.level().getServer(), v.getUUID(), player.getUUID());
		McaCompat.hearts(v, player, hearts(fate));
		Menus.ask(player, v, Component.translatable(K + fate + "." + v.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
	}

	/** What it does to how {@code v} thinks of the one who tells them. */
	static int hearts(String fate) {
		return switch (fate) {
			case "together" -> 5;
			case "left" -> 4;
			case "met" -> 2;
			case "gone" -> -2;
			case "killed" -> -8;
			default -> 0;
		};
	}
}
