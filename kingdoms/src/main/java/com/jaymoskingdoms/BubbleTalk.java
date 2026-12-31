package com.jaymoskingdoms;

import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.world.animals.AnimalHails;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy's hail and talk picks (2026-12-09), the talk and the bubbles over heads agreeing:
 * <ul>
 * <li>(b1) Anything said to you in a bubble, out of a talk, can be answered from the hail wheel's Reply for
 * {@link #REPLY_TICKS} ({@link ReplyLine}): you say a line worded for what they said, and they answer it as the talk's
 * reply would ({@link Replies#reply}).</li>
 * <li>(b3) A talk opened soon after they said something to you starts on that line ({@link #opening}); (b4) one opened
 * with a matter open between you (a faint or a revive not thanked for, an offer waiting, a quest of theirs) starts on a
 * plain word ({@link #matterOpening}), never MCA's remark on the weather or the hour.</li>
 * <li>(l3) Cutting in on a long speech, or leaving before it's done ({@link CutIn}): most don't mind; a proud or hotheaded
 * one loses a heart with you and says so. A story or quest offer cut short stays (leaving a question unanswered never
 * declined it: {@link Menus}).</li>
 * <li>(b2, f4) Downed, the hail wheel still works on anyone in earshot ({@link #hearsDowned}), with its own Reply answers:
 * Help me (a rescuer's offer taken, or someone called over: {@link Downed#summon}), I can manage (declined: they leave you
 * be, {@link Downed#decline}), Watch out (the foe you've seen: they fight it or run and shout for help, {@link Rescue}) and
 * Leave me; and once you're up, Thank them for it ({@link SharedHistory#thank}).</li>
 * </ul>
 */
public final class BubbleTalk {
	/** (b1) How long after they said it a line to you can be answered from the hail wheel (ticks): 30 seconds. */
	public static final long REPLY_TICKS = 20L * 30;
	/** (b3) A talk opened this soon after their last line to you starts on it (ticks): 30 seconds. */
	public static final long OPEN_TICKS = 20L * 30;
	/** How long they leave you be after "I can manage", and after "Leave me" (ticks). */
	static final long MANAGE_TICKS = 20L * 60 * 2, LEAVE_ME_TICKS = 20L * 60 * 5;
	/** (l3) Hearts a proud or hotheaded one takes off for being cut off, and at most once in this long (ticks). */
	static final int CUT_HEARTS = 1;
	static final long CUT_GAP = 20L * 60;
	/** Their answer comes this long after your words (ticks). */
	static final long ANSWER_TICKS = 20L;
	/** Lines per kind of their answer; your lines per act ({@link Hails#YOU_LINES}); plain openings. */
	static final int LINES = 3, MATTER_LINES = 4;

	/** Player → server: the paragraphs of {@code entityId}'s speech were cut short: cut in on ({@code left} false), or left. */
	public record CutIn(int entityId, boolean left) implements CustomPacketPayload {
		public static final Type<CutIn> TYPE = new Type<>(JaymosKingdoms.id("talk_cut_in"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CutIn> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, CutIn::entityId, ByteBufCodecs.BOOL, CutIn::left, CutIn::new);

		@Override
		public Type<CutIn> type() {
			return TYPE;
		}
	}

	/**
	 * Player → server: Reply on the hail wheel, to the last thing {@code entityId} said to them; {@code topic} what the client
	 * took it for ({@link Replies#topicOf}).
	 */
	public record ReplyLine(int entityId, String topic) implements CustomPacketPayload {
		public static final Type<ReplyLine> TYPE = new Type<>(JaymosKingdoms.id("bubble_reply"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ReplyLine> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ReplyLine::entityId, ByteBufCodecs.stringUtf8(64), ReplyLine::topic, ReplyLine::new);

		@Override
		public Type<ReplyLine> type() {
			return TYPE;
		}
	}

	/** An answer due: {@code who}'s to {@code player}, for the reply topic or the act. */
	private record Due(UUID player, UUID who, @Nullable String topic, @Nullable Act act, long at) {
	}

	private static final List<Due> DUE = new ArrayList<>();
	/** "who/player" → when they last minded being cut off. */
	private static final Map<String, Long> CUT = new HashMap<>();
	/** Player → when they last replied from the wheel (one a second at most). */
	private static final Map<UUID, Long> REPLIED = new HashMap<>();

	private BubbleTalk() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(CutIn.TYPE, CutIn.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ReplyLine.TYPE, ReplyLine.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(CutIn.TYPE, (payload, context) -> cutIn(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(ReplyLine.TYPE, (payload, context) -> replyLine(context.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(BubbleTalk::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			REPLIED.remove(handler.player.getUUID());
			DUE.removeIf(d -> d.player.equals(handler.player.getUUID()));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DUE.clear();
			CUT.clear();
			REPLIED.clear();
		});
	}

	// ---- (b3, b4) how a talk opens -----------------------------------------------------------------------------------

	/** (b3) The line a talk with {@code who} opens on: their last to you, if it was within {@link #OPEN_TICKS}; else null. */
	static @Nullable Component opening(ServerPlayer player, LivingEntity who) {
		Component line = LastWords.toYou(who, player, OPEN_TICKS);
		if (line != null) {
			LastWords.answeredToYou(who, player);
		}
		return line;
	}

	/**
	 * (b4) A plain word a talk with {@code who} opens on when a matter is open between you: a favour not yet thanked for (a
	 * faint, a revive), something they've asked you that waits on your answer (an offer), or a quest of theirs. Null with
	 * none.
	 */
	static @Nullable Component matterOpening(ServerPlayer player, LivingEntity who) {
		if (!SharedHistory.canThank(player, who) && !Menus.askedBy(player, who) && !Quests.matter(player, who)) {
			return null;
		}
		return Component.translatable("talk_open.jaymoskingdoms.matter." + who.getRandom().nextInt(MATTER_LINES), Recollections.nameTo(player, who));
	}

	// ---- (l3) cut off ------------------------------------------------------------------------------------------------

	private static void cutIn(ServerPlayer player, CutIn cut) {
		if (!(player.level().getEntity(cut.entityId()) instanceof LivingEntity who) || !who.isAlive() || who.distanceTo(player) > Hails.SPEECH_RANGE) {
			return;
		}
		Temperaments.Temperament t = Temperaments.of(who);
		if (t != Temperaments.Temperament.PROUD && t != Temperaments.Temperament.HOTHEADED) {
			// (most don't mind)
			return;
		}
		long now = player.level().getGameTime();
		String pair = who.getUUID() + "/" + player.getUUID();
		Long last = CUT.get(pair);
		if (last != null && now - last < CUT_GAP && now >= last) {
			return;
		}
		if (CUT.size() > 4096) {
			CUT.values().removeIf(at -> now - at > CUT_GAP || now < at);
		}
		CUT.put(pair, now);
		McaCompat.hearts(who, player, -CUT_HEARTS);
		String temper = t.name().toLowerCase(java.util.Locale.ROOT);
		Component line = Component.translatable("cut_in.jaymoskingdoms." + (cut.left() ? "left" : "cut") + "." + temper + "."
			+ who.getRandom().nextInt(LINES), Recollections.nameTo(player, who));
		Speech.sayTo(player.level(), who, player, line, Speech.WHITE);
	}

	// ---- (b1) answering a bubble -------------------------------------------------------------------------------------

	private static void replyLine(ServerPlayer player, ReplyLine reply) {
		ServerLevel level = player.level();
		if (!(level.getEntity(reply.entityId()) instanceof Mob who) || !who.isAlive() || player.isSpectator()
			|| CaptorTalk.holds(player, who) || who.distanceTo(player) > Hails.RANGE + Hails.SLACK
			|| PowersCompat.hailSight(player, who) == PowersCompat.SIGHT_NONE) {
			return;
		}
		long now = level.getGameTime();
		Long last = REPLIED.get(player.getUUID());
		if (last != null && now - last < 20L && now >= last) {
			return;
		}
		// (a little past the client's 30 seconds, for the time it took to pick)
		Component line = LastWords.toYou(who, player, REPLY_TICKS + 100L);
		if (line == null) {
			return;
		}
		// (what "Is that so?" gets more of: GoOn)
		GoOn.opened(who, player, line);
		REPLIED.put(player.getUUID(), now);
		LastWords.answeredToYou(who, player);
		String topic = Replies.known(reply.topic()) ? reply.topic() : Replies.GENERAL;
		// (your words, worded for what they said: not the spoke's)
		Speech.say(level, player, Component.translatable("talkwheel.jaymoskingdoms." + Replies.answer(topic)), Speech.WHITE, Hails.SPEECH_RANGE);
		DUE.add(new Due(player.getUUID(), who.getUUID(), topic, null, now + ANSWER_TICKS));
	}

	// ---- (b2, f4) downed, and thanks once up ---------------------------------------------------------------------------

	/** The acts this class answers (they ride in {@link Hails.Offer#more}). */
	static boolean handles(Act act) {
		return act == Act.THANK_HELP || act.topic == Hails.Topic.DOWNED;
	}

	/**
	 * (b2) {@code player} is downed, awake, and {@code who} can hear them: one on their feet in earshot (a person, or one
	 * of the humanoid folk), as {@link Hails#hears} has it for anyone up.
	 */
	static boolean hearsDowned(ServerPlayer player, LivingEntity who) {
		return Downed.isDowned(player) && PowersCompat.downedState(player) == 1 && !(who instanceof Mob beast && AnimalHails.animal(beast))
			&& Hails.within(player, who);
	}

	/** (b2) What a downed {@code player} can say to {@code who} ({@link Act#hiBit}s): the downed answers, Watch out with a foe near. */
	static long downedMore(ServerPlayer player, LivingEntity who) {
		long more = Act.HELP_ME.hiBit() | Act.MANAGE.hiBit() | Act.LEAVE_ME.hiBit();
		if (!Rescue.foes(player.level(), player, who).isEmpty()) {
			more |= Act.WATCH_OUT.hiBit();
		}
		return more;
	}

	/** What {@code player}, up, can say to {@code who} besides ({@link Act#hiBit}s): Thank them for a favour not yet thanked for. */
	static long more(ServerPlayer player, LivingEntity who) {
		return who instanceof Mob && SharedHistory.canThank(player, who) ? Act.THANK_HELP.hiBit() : 0L;
	}

	/** {@code player} said {@code act} to {@code who} from the wheel: their words now, the answer a moment after. */
	static void hailed(ServerLevel level, ServerPlayer player, LivingEntity who, Act act) {
		RandomSource random = level.getRandom();
		String key = act.key();
		Component said;
		if (act == Act.WATCH_OUT) {
			List<LivingEntity> foes = Rescue.foes(level, player, who);
			Component foe = foes.isEmpty() ? Component.translatable("downed.jaymoskingdoms.watch_out.something") : foes.getFirst().getDisplayName();
			said = Component.translatable("hail.jaymoskingdoms.you." + key + "." + random.nextInt(Hails.YOU_LINES), foe);
		} else {
			said = Component.translatable("hail.jaymoskingdoms.you." + key + "." + random.nextInt(Hails.YOU_LINES));
		}
		// (downed, a call for help carries; the rest is said as ever)
		Speech.say(level, player, said, act == Act.HELP_ME || act == Act.WATCH_OUT ? Speech.RED : Speech.WHITE, Hails.SPEECH_RANGE);
		if (who instanceof Mob) {
			DUE.add(new Due(player.getUUID(), who.getUUID(), null, act, level.getGameTime() + ANSWER_TICKS));
		}
	}

	private static void tick(MinecraftServer server) {
		if (DUE.isEmpty()) {
			return;
		}
		long now = server.overworld().getGameTime();
		List<Due> due = new ArrayList<>();
		for (Iterator<Due> it = DUE.iterator(); it.hasNext();) {
			Due d = it.next();
			if (d.at <= now || d.at - now > ANSWER_TICKS * 4) {
				it.remove();
				due.add(d);
			}
		}
		for (Due d : due) {
			ServerPlayer player = server.getPlayerList().getPlayer(d.player);
			if (player == null || !(player.level().getEntity(d.who) instanceof Mob who) || !who.isAlive()) {
				continue;
			}
			if (d.topic != null) {
				Component back = Replies.reply(player, who, Replies.answer(d.topic));
				if (back == null) {
					// (their answer is an offer: put to you now, there's no talk to wait out)
					Replies.offer(player, who);
				} else if (!TalkAsk.put(who, player, back)) {
					Speech.sayTo(player.level(), who, player, back, Speech.WHITE);
				}
			} else if (d.act != null) {
				answer(player.level(), player, who, d.act);
			}
		}
	}

	/** {@code who}'s answer to {@code act} from {@code player}, and what they do about it. */
	private static void answer(ServerLevel level, ServerPlayer player, Mob who, Act act) {
		if (act == Act.THANK_HELP) {
			if (SharedHistory.canThank(player, who)) {
				Speech.sayTo(level, who, player, SharedHistory.thank(player, who), Speech.WHITE);
			}
			return;
		}
		if (!Downed.isDowned(player)) {
			// (up already: nothing more to it)
			return;
		}
		String kind;
		switch (act) {
			case HELP_ME -> {
				// (a rescuer's offer taken, or someone called over: they come if they would)
				boolean tending = Downed.tender(player) == who;
				if (tending) {
					kind = "help_me.tending";
				} else if (who instanceof Villager v && Downed.summon(level, player, v)) {
					// (they say they're coming as ever: Temperaments#comes)
					return;
				} else {
					kind = "help_me.no";
				}
			}
			case MANAGE -> {
				Downed.decline(player, who, MANAGE_TICKS);
				kind = "manage";
			}
			case LEAVE_ME -> {
				List<LivingEntity> foes = Rescue.foes(level, player, who);
				Downed.decline(player, who, LEAVE_ME_TICKS);
				if (!foes.isEmpty() && who instanceof PathfinderMob runner) {
					// (danger near: they go, and shout for someone who can help)
					kind = "leave_me.go";
					Speech.sayTo(level, who, player, line(player, who, kind), Speech.WHITE);
					Rescue.run(level, runner, player, foes);
					Rescue.call(level, runner, player);
					return;
				}
				kind = "leave_me.ok";
			}
			case WATCH_OUT -> {
				List<LivingEntity> foes = Rescue.foes(level, player, who);
				if (foes.isEmpty()) {
					kind = "watch_out.none";
				} else if (who instanceof PathfinderMob helper && Rescue.fights(helper, foes)) {
					kind = "watch_out.fight";
					helper.setTarget(foes.getFirst());
					Downed.lookRound(player);
				} else if (who instanceof PathfinderMob runner) {
					kind = "watch_out.run";
					Speech.sayTo(level, who, player, line(player, who, kind), Speech.WHITE);
					Rescue.run(level, runner, player, foes);
					Rescue.call(level, runner, player);
					return;
				} else {
					kind = "watch_out.none";
				}
			}
			default -> {
				return;
			}
		}
		Speech.sayTo(level, who, player, line(player, who, kind), Speech.WHITE);
	}

	private static Component line(ServerPlayer player, LivingEntity who, String kind) {
		return Component.translatable("downed.jaymoskingdoms." + kind + "." + who.getRandom().nextInt(LINES), Recollections.nameTo(player, who));
	}
}
