package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The rulers' answer to a world falling on ours (Andy's picks, 2026-12-28: "the rulers vote on it" and "somebody else
 * pushes the button").
 * <ul>
 * <li><b>Emergency sitting.</b> When another world shows over the Overworld, the rulers gather out of turn at the island
 * cathedral without touching the usual thirty-day {@link Council} cycle. Anyone may take the floor to argue for pushing it
 * away or breaking it, and you can lose the vote. If nobody speaks before it closes in, the hall counts its own votes. The
 * vote only decides what their people help with, never what a player may do.</li>
 * <li><b>The button.</b> If a living world draws near the very end ({@link #BUTTON_WARN_LEFT}) and no player has acted on
 * it, a hard NPC ruler prepares to shatter it. Everyone gets a warning ({@link #BUTTON_DELAY}) so players can stop them by
 * acting on the world, confronting the ruler at court, or stopping the ruler by force. If they go through with it, the world
 * is saved with no karma on any player, and other realms turn on the culprit.</li>
 * </ul>
 * Kept in the Overworld attachment {@code sky_council}.
 */
final class SkyCouncil {
	// ---- tuning ----
	/** No vote yet; voted to push it away; voted to break it. */
	static final int NONE = 0, PUSH = 1, BREAK = 2;
	/** How often the emergency sitting and button are checked (ticks), and how often the realms' people lend weight. */
	private static final int EVERY = 40, HELP_EVERY = 200;
	/** Weight lent per realm backing the verdict every {@link #HELP_EVERY} ticks. */
	static final float HELP_WEIGHT = 1.5F;
	/** A hard ruler steps up when a living world has at most this many ticks of play left, and waits this long after warning. */
	static final int BUTTON_WARN_LEFT = 12000;
	static final long BUTTON_DELAY = 3600L, BUTTON_HALF_WARN = 1200L;
	/** Tension added with every other free realm when a ruler shatters a living world. */
	static final float BUTTON_TENSION = 50.0F;
	/** Sway factor for a staunch ruler asked against their temper, and for an uncrowned speaker. */
	private static final float STAUNCH = 0.5F, UNCROWNED = 0.7F;
	private static final int LINES = 3, LIVING = 0;
	private static final String K = "talk.jaymoskingdoms.sky_council.";

	/**
	 * How the emergency sitting stands: whether a fall is being tracked, the verdict ({@link #NONE}, {@link #PUSH},
	 * {@link #BREAK}), the tally, who has spoken, which ruler is arming the button (-1: none), when it goes off, whether the
	 * final warning went out, whether it was already stopped this fall, and which realm broke the last living world (-1: none)
	 * and on what day.
	 */
	record State(boolean active, int verdict, int forPush, int forBreak, List<String> spoken, int buttonRealm, long buttonAt,
		boolean buttonWarnedHalf, boolean buttonStopped, int culprit, long culpritDay) {
		static final State QUIET = new State(false, NONE, 0, 0, List.of(), -1, 0L, false, false, -1, -1L);
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("active", false).forGetter(State::active),
			Codec.INT.optionalFieldOf("verdict", NONE).forGetter(State::verdict),
			Codec.INT.optionalFieldOf("for_push", 0).forGetter(State::forPush),
			Codec.INT.optionalFieldOf("for_break", 0).forGetter(State::forBreak),
			Codec.STRING.listOf().optionalFieldOf("spoken", List.of()).forGetter(State::spoken),
			Codec.INT.optionalFieldOf("button_realm", -1).forGetter(State::buttonRealm),
			Codec.LONG.optionalFieldOf("button_at", 0L).forGetter(State::buttonAt),
			Codec.BOOL.optionalFieldOf("button_warned_half", false).forGetter(State::buttonWarnedHalf),
			Codec.BOOL.optionalFieldOf("button_stopped", false).forGetter(State::buttonStopped),
			Codec.INT.optionalFieldOf("culprit", -1).forGetter(State::culprit),
			Codec.LONG.optionalFieldOf("culprit_day", -1L).forGetter(State::culpritDay)).apply(i, State::new));

		State withVerdict(int verdict, int forPush, int forBreak, List<String> spoken) {
			return new State(this.active, verdict, forPush, forBreak, List.copyOf(spoken), this.buttonRealm, this.buttonAt,
				this.buttonWarnedHalf, this.buttonStopped, this.culprit, this.culpritDay);
		}

		State withButton(int realm, long at, boolean warnedHalf, boolean stopped) {
			return new State(this.active, this.verdict, this.forPush, this.forBreak, this.spoken, realm, at, warnedHalf, stopped,
				this.culprit, this.culpritDay);
		}

		State cleared(int culprit, long culpritDay) {
			return new State(false, NONE, 0, 0, List.of(), -1, 0L, false, false, culprit, culpritDay);
		}
	}

	/** The result of one vote. */
	record Tally(int verdict, int forPush, int forBreak) {
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("sky_council"), b -> b.persistent(State.CODEC));

	private SkyCouncil() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SkyCouncil::tick);
	}

	static State state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.QUIET);
	}

	static void set(MinecraftServer server, State s) {
		server.overworld().setAttached(STATE, s);
	}

	/** Whether an emergency sitting is open at the island cathedral right now. */
	static boolean sitting(MinecraftServer server) {
		State s = state(server);
		return s.active() && s.verdict() == NONE;
	}

	/** Whether {@code f} is currently warning that it will shatter the falling world. */
	static boolean arming(MinecraftServer server, @Nullable Faction f) {
		return f != null && state(server).buttonRealm() == f.id();
	}

	/** The realm that shattered the last living world, while it's still fresh news; else null. */
	static @Nullable Faction culprit(MinecraftServer server) {
		State s = state(server);
		if (s.culprit() < 0 || Production.day(server) - s.culpritDay() > SkyTalk.DAYS) {
			return null;
		}
		Faction f = Factions.get(server, s.culprit());
		return f != null && !f.fallen() ? f : null;
	}

	// ---- tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		SkyTalk.Sky sky = SkyTalk.sky(level);
		State s = state(server);
		if (sky == null || !sky.falling()) {
			if (s.active() || s.buttonRealm() >= 0) {
				set(server, s.cleared(s.culprit(), s.culpritDay()));
			}
			return;
		}
		if (!s.active()) {
			if (voters(server).isEmpty()) {
				return;
			}
			s = new State(true, NONE, 0, 0, List.of(), -1, 0L, false, false, s.culprit(), s.culpritDay());
			set(server, s);
			KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.sky_council.called." + level.getRandom().nextInt(LINES))
				.withStyle(ChatFormatting.GOLD));
		}
		if (s.verdict() == NONE && sky.stage() >= 2) {
			// nobody spoke before it closed in: the hall counts its own votes
			s = conclude(server, level, s, null, false, sky.kind() == LIVING);
		}
		if (s.verdict() != NONE && sky.stage() >= 2 && now % HELP_EVERY == 0) {
			int backed = Math.max(1, s.verdict() == BREAK ? s.forBreak() : s.forPush());
			PowersCompat.rulerHelp(server, s.verdict() == BREAK, backed * HELP_WEIGHT);
		}
		button(server, level, s, sky);
	}

	// ---- the vote ------------------------------------------------------------------------------------------------------

	/** The free realms with a seat in the emergency sitting (excluding the sacred cathedral). */
	static List<Faction> voters(MinecraftServer server) {
		return Wars.heads(server).stream()
			.filter(f -> !f.fallen() && !FarRealms.sacred(server, f))
			.sorted(Comparator.comparingInt((Faction f) -> -Wars.army(server, f.id())).thenComparingInt(Faction::id))
			.limit(Council.GUESTS)
			.toList();
	}

	/** Whether an NPC ruler of {@code f} naturally leans toward breaking a falling world ({@code living} or not). */
	static boolean leansBreak(Faction f, boolean living) {
		if (!living) {
			return true;
		}
		Tempers.Temper t = Tempers.of(f);
		if (t == null) {
			return (f.id() & 1) != 0;
		}
		return switch (t) {
			case TYRANT, WARLORD, PARANOID, PURIST -> true;
			case NOBLE, REVELER, NOBLE_TYRANT -> false;
		};
	}

	/** Whether {@code f}'s temper is staunchly fixed against being talked onto {@code wantBreak}. */
	private static boolean staunch(Faction f, boolean wantBreak) {
		Tempers.Temper t = Tempers.of(f);
		return wantBreak ? t == Tempers.Temper.NOBLE || t == Tempers.Temper.NOBLE_TYRANT : t == Tempers.Temper.TYRANT || t == Tempers.Temper.PARANOID;
	}

	/**
	 * Counts the hall's votes. A crowned speaker's own realm votes with them; NPC rulers follow their temper unless swayed by
	 * {@code speaker}'s word ({@link Council#word}). Other player-ruled realms abstain. You can lose the vote.
	 */
	static Tally tally(MinecraftServer server, List<Faction> voters, @Nullable ServerPlayer speaker, boolean wantBreak, boolean living, RandomSource random) {
		int forPush = 0, forBreak = 0;
		boolean crowned = speaker != null && Crowns.crownOf(server, speaker.getUUID()) != null;
		for (Faction f : voters) {
			if (speaker != null && Crowns.rules(server, f, speaker.getUUID())) {
				if (wantBreak) {
					forBreak++;
				} else {
					forPush++;
				}
				continue;
			}
			if (Crowns.sovereign(server, f) != null) {
				continue;
			}
			boolean voteBreak = leansBreak(f, living);
			if (speaker != null && voteBreak != wantBreak) {
				float chance = Council.word(speaker, f.id()) * (staunch(f, wantBreak) ? STAUNCH : 1.0F) * (crowned ? 1.0F : UNCROWNED);
				if (random.nextFloat() < chance) {
					voteBreak = wantBreak;
				}
			}
			if (voteBreak) {
				forBreak++;
			} else {
				forPush++;
			}
		}
		if (forPush == 0 && forBreak == 0 && speaker != null) {
			if (wantBreak) {
				forBreak = 1;
			} else {
				forPush = 1;
			}
		}
		return new Tally(forBreak > forPush ? BREAK : PUSH, forPush, forBreak);
	}

	/** Offers the sky-vote floor in {@link Council#talk} while an emergency sitting is open. */
	static void offer(ServerLevel level, ServerPlayer p, Villager who, List<Menus.Choice> choices) {
		MinecraftServer server = level.getServer();
		State s = state(server);
		if (!s.active() || s.verdict() != NONE || s.spoken().contains(p.getStringUUID())) {
			return;
		}
		choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.sky_council.push"), q -> speak(level, q, who, false)));
		choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.sky_council.break"), q -> speak(level, q, who, true)));
	}

	/** {@code p} takes the floor at the emergency sitting and speaks for pushing or breaking the falling world. */
	static void speak(ServerLevel level, ServerPlayer p, LivingEntity who, boolean wantBreak) {
		MinecraftServer server = level.getServer();
		State s = state(server);
		if (!s.active() || s.verdict() != NONE || s.spoken().contains(p.getStringUUID())) {
			return;
		}
		SkyTalk.Sky sky = SkyTalk.sky(level);
		boolean living = sky == null || sky.kind() == LIVING;
		State next = conclude(server, level, s, p, wantBreak, living);
		boolean won = (next.verdict() == BREAK) == wantBreak;
		String key = K + (won ? "won." : "lost.") + (next.verdict() == BREAK ? "break" : "push");
		Speech.sayTo(level, who, p, Component.translatable(key, next.forPush(), next.forBreak()), won ? Speech.GOLD : Speech.WHITE);
	}

	private static State conclude(MinecraftServer server, ServerLevel level, State s, @Nullable ServerPlayer speaker, boolean wantBreak, boolean living) {
		List<Faction> realms = voters(server);
		Tally t = tally(server, realms, speaker, wantBreak, living, level.getRandom());
		List<String> spoken = new ArrayList<>(s.spoken());
		if (speaker != null) {
			spoken.add(speaker.getStringUUID());
		}
		State next = s.withVerdict(t.verdict(), t.forPush(), t.forBreak(), spoken);
		set(server, next);
		String key = t.verdict() == BREAK ? "message.jaymoskingdoms.sky_council.voted.break" : "message.jaymoskingdoms.sky_council.voted.push";
		KingdomEvents.announce(server, Component.translatable(key, t.forPush(), t.forBreak()).withStyle(ChatFormatting.GOLD));
		ForgottenAdviser.afterVote(server, realms, living, t.verdict() == BREAK);
		return next;
	}

	// ---- the button ----------------------------------------------------------------------------------------------------

	/** A hard NPC ruler willing to shatter a living world when nobody else has acted; null if none stands. */
	static @Nullable Faction hardRuler(MinecraftServer server) {
		Faction best = null;
		int bestRank = Integer.MAX_VALUE;
		for (Faction f : voters(server)) {
			if (Crowns.sovereign(server, f) != null) {
				continue;
			}
			Tempers.Temper t = Tempers.of(f);
			int rank = t == Tempers.Temper.TYRANT ? 0 : t == Tempers.Temper.PARANOID ? 1 : t == Tempers.Temper.WARLORD ? 2 : t == Tempers.Temper.PURIST ? 3 : -1;
			if (rank >= 0 && rank < bestRank) {
				best = f;
				bestRank = rank;
			}
		}
		return best;
	}

	private static void button(MinecraftServer server, ServerLevel level, State s, SkyTalk.Sky sky) {
		if (sky.kind() != LIVING) {
			if (s.buttonRealm() >= 0) {
				set(server, s.withButton(-1, 0L, false, s.buttonStopped()));
			}
			return;
		}
		long now = level.getGameTime();
		if (s.buttonRealm() >= 0) {
			Faction f = Factions.get(server, s.buttonRealm());
			if (PowersCompat.skyActed(server)) {
				set(server, s.withButton(-1, 0L, false, true));
				warnAll(server, Component.translatable("message.jaymoskingdoms.sky_council.stood_down", f == null ? "" : f.name()).withStyle(ChatFormatting.GREEN), false);
				return;
			}
			if (f == null || f.fallen() || Crowns.sovereign(server, f) != null || rulerStopped(level, f)) {
				set(server, s.withButton(-1, 0L, false, true));
				if (f != null) {
					KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.sky_council.stayed", f.name()).withStyle(ChatFormatting.GOLD));
				}
				return;
			}
			long left = s.buttonAt() - now;
			if (left <= 0L) {
				fireButton(server, level, f);
				return;
			}
			if (!s.buttonWarnedHalf() && left <= BUTTON_HALF_WARN) {
				set(server, s.withButton(s.buttonRealm(), s.buttonAt(), true, false));
				warnAll(server, Component.translatable("message.jaymoskingdoms.sky_council.button_soon", f.name()).withStyle(ChatFormatting.RED), true);
			}
			return;
		}
		if (s.buttonStopped() || sky.left() <= 0 || sky.left() > BUTTON_WARN_LEFT || PowersCompat.skyActed(server)) {
			return;
		}
		Faction hard = hardRuler(server);
		if (hard != null) {
			armButton(server, level, s, hard);
		}
	}

	/** Starts the warning countdown for {@code hard} to shatter the living world falling on the Overworld. */
	static State armButton(MinecraftServer server, ServerLevel level, State s, Faction hard) {
		State next = s.withButton(hard.id(), level.getGameTime() + BUTTON_DELAY, false, false);
		set(server, next);
		Component warning = Component.translatable("message.jaymoskingdoms.sky_council.button_warn", hard.name()).withStyle(ChatFormatting.RED);
		warnAll(server, warning, true);
		KingdomEvents.announce(server, warning);
		return next;
	}

	private static boolean rulerStopped(ServerLevel level, Faction f) {
		if (!level.isLoaded(f.seat())) {
			return false;
		}
		PathfinderMob ruler = Rulers.of(level, f);
		return ruler != null && (!ruler.isAlive() || Downed.isDowned(ruler));
	}

	private static void warnAll(MinecraftServer server, Component line, boolean horn) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.sendOverlayMessage(line);
			if (horn) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 3.0F, 0.7F);
			}
		}
	}

	/** {@code culprit} goes through with it: breaks the living world with zero karma on any player, and other realms turn on them. */
	static boolean fireButton(MinecraftServer server, ServerLevel level, Faction culprit) {
		if (!PowersCompat.rulerBreaks(server)) {
			set(server, state(server).withButton(-1, 0L, false, true));
			return false;
		}
		set(server, state(server).cleared(culprit.id(), Production.day(server)));
		turnOn(server, culprit);
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.sky_council.button_done", culprit.name()).withStyle(ChatFormatting.DARK_RED));
		return true;
	}

	/** Other standing free realms tear up their treaties with {@code culprit}, turn rival and grow tense toward them. */
	static void turnOn(MinecraftServer server, Faction culprit) {
		for (Faction other : Wars.heads(server)) {
			if (other.id() == culprit.id() || other.fallen() || FarRealms.sacred(server, other) || other.overlord() == culprit.id()) {
				continue;
			}
			Treaties.broken(server, culprit, other, null);
			if (Relations.between(other, culprit) != Relation.WAR) {
				Relations.set(server, other.id(), culprit.id(), Relation.RIVAL);
			}
			float now = GreatWars.tension(server, other.id(), culprit.id());
			GreatWars.setTension(server, other.id(), culprit.id(), Math.min(GreatWars.TENSION_MAX, now + BUTTON_TENSION));
		}
	}

	/** {@code player} confronts the ruler of {@code f} at court while they are preparing to break the falling world. */
	static void confront(ServerPlayer player, Villager ruler, Faction f) {
		MinecraftServer server = player.level().getServer();
		if (!arming(server, f)) {
			return;
		}
		boolean swayed = Crowns.crownOf(server, player.getUUID()) != null || Reputation.get(player, f.id()) >= 0;
		if (swayed) {
			set(server, state(server).withButton(-1, 0L, false, true));
			warnAll(server, Component.translatable("message.jaymoskingdoms.sky_council.stood_down", f.name()).withStyle(ChatFormatting.GREEN), false);
			Menus.ask(player, ruler, Component.translatable(K + "confront.yields." + ruler.getRandom().nextInt(LINES)), List.of(
				Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
				})));
			return;
		}
		Menus.ask(player, ruler, Component.translatable(K + "confront.refuses." + ruler.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
	}

	/** Line for {@link SkyTalk} when a villager is asked how the emergency sitting went. */
	static @Nullable Component voteLine(MinecraftServer server, RandomSource random) {
		State s = state(server);
		if (!s.active()) {
			return null;
		}
		if (s.verdict() == NONE) {
			return Component.translatable(K + "heard.sitting." + random.nextInt(LINES));
		}
		String side = s.verdict() == BREAK ? "break" : "push";
		return Component.translatable(K + "heard." + side + "." + random.nextInt(LINES), s.forPush(), s.forBreak());
	}
}
