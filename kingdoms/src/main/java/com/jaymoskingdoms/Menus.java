package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * A short menu on the talk card ({@link TalkNet}) that does something on each pick, so a feature can offer a few choices
 * without a screen of its own. One menu is open per player; the next one replaces it, and a pick runs its action only if
 * the speaker is still alive and within {@link #REACH}.
 */
public final class Menus {
	/** How far the player may step off from the one they are talking to. */
	public static final double REACH = 8.0;

	private record Open(int speaker, List<Consumer<ServerPlayer>> actions) {
	}

	private static final Map<UUID, Open> OPEN = new HashMap<>();

	private Menus() {
	}

	/** A choice: its words, whether it can be picked, and what it does. */
	public record Choice(Component label, boolean enabled, Consumer<ServerPlayer> action) {
		public static Choice of(Component label, Consumer<ServerPlayer> action) {
			return new Choice(label, true, action);
		}

		public static Choice of(Component label, boolean enabled, Consumer<ServerPlayer> action) {
			return new Choice(label, enabled, action);
		}
	}

	/** {@code speaker} says {@code words} to {@code player} and offers {@code choices}. */
	public static void ask(ServerPlayer player, LivingEntity speaker, Component words, List<Choice> choices) {
		ask(player, speaker, Introductions.called(player, speaker), words, choices);
	}

	/** {@link #ask}, with the card headed {@code title} instead of the speaker's name (an illager's name and mood, IllagerTalk). */
	static void ask(ServerPlayer player, LivingEntity speaker, Component title, Component words, List<Choice> choices) {
		ask(player, speaker, title, words, List.of(), choices);
	}

	/**
	 * {@link #ask}, said over several lines: {@code words}, then each of {@code more}, clicked through in the talk box with no
	 * "Go on." between them; the choices come up after the last (Andy, 2026-12-08).
	 */
	public static void ask(ServerPlayer player, LivingEntity speaker, Component title, Component words, List<Component> more,
		List<Choice> choices) {
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			return;
		}
		List<Component> labels = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		for (Choice c : choices) {
			labels.add(c.label());
			enabled.add(c.enabled());
		}
		open(player, speaker, choices);
		// (a goblin says it in its broken English, Dialects.broken; and (Andy 2026-12-18, a captive who spoke only the Southern
		// tongue begged him in full English) one whose tongue the player doesn't speak says it in theirs, heard word by word
		// as the player learns it: Languages.heard)
		List<Component> rest = new ArrayList<>();
		for (Component line : more) {
			rest.add(Languages.heard(player, speaker, line));
		}
		// (empty words are nothing said, whoever speaks: TalkNet.Ask#silent)
		boolean silent = more.isEmpty() && words.getString().isEmpty();
		ServerPlayNetworking.send(player, new TalkNet.Ask(speaker.getId(), title, silent ? words : Languages.heard(player, speaker, words),
			labels, enabled, rest));
	}

	/**
	 * {@link #ask}, for a talk {@code player} started themselves (they clicked or greeted {@code speaker}): the talk box opens
	 * on it the moment it arrives ({@link TalkNet.Opens}), not as a hail waiting to be clicked.
	 */
	public static void askNow(ServerPlayer player, LivingEntity speaker, Component words, List<Component> more, List<Choice> choices) {
		if (ServerPlayNetworking.canSend(player, TalkNet.Opens.TYPE)) {
			ServerPlayNetworking.send(player, new TalkNet.Opens(speaker.getId()));
		}
		ask(player, speaker, Introductions.called(player, speaker), words, more, choices);
	}

	/** {@code choices} are now what {@code player}'s next answer to {@code speaker} picks from (a talk card, or IllagerCard). */
	static void open(ServerPlayer player, LivingEntity speaker, List<Choice> choices) {
		List<Consumer<ServerPlayer>> actions = new ArrayList<>();
		for (Choice c : choices) {
			Consumer<ServerPlayer> act = c.enabled() ? c.action() : p -> {
			};
			// (a goodbye is the end of the whole talk: TalkEnds)
			actions.add(TalkEnds.goodbye(c.label()) ? act.andThen(p -> Conversations.leaves(p, speaker)) : act);
		}
		OPEN.put(player.getUUID(), new Open(speaker.getId(), actions));
	}

	/** Whether {@code player} has a menu open, unanswered (so a new one isn't put over it unasked). */
	public static boolean asking(ServerPlayer player) {
		return OPEN.containsKey(player.getUUID());
	}

	/** Whether {@code who} has asked {@code player} something, and the menu for it waits unanswered (an offer, a question). */
	static boolean askedBy(ServerPlayer player, net.minecraft.world.entity.Entity who) {
		Open open = OPEN.get(player.getUUID());
		return open != null && open.speaker() == who.getId();
	}

	/** An answer to one of these menus; false when it was not. */
	static boolean answer(ServerPlayer player, TalkNet.Answer answer) {
		Open open = OPEN.get(player.getUUID());
		if (open == null || open.speaker() != answer.entityId()) {
			return false;
		}
		OPEN.remove(player.getUUID());
		if (answer.option() < 0 || answer.option() >= open.actions().size()
			|| !(player.level().getEntity(open.speaker()) instanceof LivingEntity who) || !who.isAlive() || who.distanceTo(player) > REACH) {
			return true;
		}
		open.actions().get(answer.option()).accept(player);
		return true;
	}
}
