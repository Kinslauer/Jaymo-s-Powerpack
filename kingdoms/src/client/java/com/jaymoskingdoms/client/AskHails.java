package com.jaymoskingdoms.client;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.TalkNet;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A question put to you ({@link TalkNet.Ask}) comes as a hail, not a talk box. Andy (2026-12-02): "I'd like any previous
 * use of the talk box to be converted to a hail, you can respond to either by right clicking them, or choosing a response in
 * the hail wheel but it shouldnt show up automatically. And the hail should retain the solid background and last longer
 * than standard chats above heads."
 * <ul>
 * <li>What they ask stands over their head in a solid chat bubble ({@link SpeechBubbles#asked}) while it waits on you.</li>
 * <li>Right click them (looking their way, near enough to talk): the talk box ({@link TalkScreen}) opens on it.</li>
 * <li>Or, with the lock-on's hail wheel on them ({@link HailsClient}), its answers are the first spokes.</li>
 * <li>Left alone past {@link #WAITS_MS}, or walked away from, it lapses as closing the talk box did.</li>
 * </ul>
 * One waits at a time, the newest, as the server keeps one open menu per player. Said over several lines
 * ({@link TalkNet.Ask#more}), each stands over their head in turn, long enough to read; in the talk box they're clicked
 * through, with no "Go on." between them (Andy, 2026-12-08).
 */
public final class AskHails {
	/** How long a question waits on you (ms); how near you must be to answer it (blocks), and how far off it lapses. */
	static final long WAITS_MS = 30_000;
	static final double REACH = 8.0, LAPSES_AT = 20.0;
	/** Right click finds them when they're this near the middle of your view (cosine of the angle off it). */
	static final double LOOKING = 0.94;

	private static TalkNet.@Nullable Ask waiting;
	private static long since;
	/** Bumped with each new question, so the wheel starts on its first answer. */
	private static int asked;
	/** Which of its lines stands over their head (0: its words, then each of {@code more}), and when the next one does. */
	private static int line;
	private static long nextLineAt;
	/** A line over their head stays this long, and this much more for each letter in it (ms). */
	static final long LINE_MS = 2_000, LETTER_MS = 45;
	/**
	 * (Andy 2026-12-10) A question whose talk was cut from outside ({@link com.jaymoskingdoms.CutTalks}) is held, not
	 * answered as left, this long at most (ms): the wait for the trouble to pass and their walk back.
	 */
	static final long HELD_MS = 8 * 60_000;
	/**
	 * A cut is the reason a talk box on them shuts if it came this recently (ms); a box on them still up this long after
	 * one (nothing broke the talk: {@link DialogueCinematic#broken}) is shut for it here.
	 */
	static final long CUT_MS = 2_000, CUT_SHUT_MS = 300;

	/** Cut questions, by who asked them, and when; when each one's talk was last cut. */
	private record Held(TalkNet.Ask ask, long at) {
	}

	private static final java.util.Map<Integer, Held> HELD = new java.util.HashMap<>();
	private static final java.util.Map<Integer, Long> CUT = new java.util.HashMap<>();

	private AskHails() {
	}

	static void register() {
		ChessScreen.register();
		ClientPlayNetworking.registerGlobalReceiver(TalkNet.Ask.TYPE, (payload, context) -> {
			// (a new question from them: anything of theirs held from a cut talk is over)
			HELD.remove(payload.entityId());
			put(payload);
		});
		// (a talk you started, by a click or a greeting: their answer opens in the talk box at once, as the next step of a talk
		// you're in does; Andy 2026-12-18)
		ClientPlayNetworking.registerGlobalReceiver(TalkNet.Opens.TYPE, (payload, context) -> answeredInBox(payload.entityId()));
		ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.CutTalks.Note.TYPE, (payload, context) -> {
			if (payload.back()) {
				back(payload.entityId());
			} else {
				cut(payload.entityId());
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(AskHails::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			waiting = null;
			HELD.clear();
			CUT.clear();
		});
	}

	/** {@code payload} waits on your answer, over their head and on the wheel. */
	private static void put(TalkNet.Ask payload) {
		Minecraft game = Minecraft.getInstance();
		if (payload.silent()) {
			// (you turned back to the rest of what you could ask: the new answers take the old ones' place in the same box, and
			// nobody says anything; the box shut meanwhile, the talk is over; on the wheel, they're its answers now)
			if (game.gui.screen() instanceof TalkScreen box && box.turning(payload.entityId())) {
				TalkScreen.open(payload);
			} else if (payload.entityId() == leftId && Util.getMillis() - leftAt <= GOES_ON_MS) {
				ClientPlayNetworking.send(new TalkNet.Answer(payload.entityId(), -1));
			} else {
				waiting = payload;
				since = Util.getMillis();
				asked++;
				line = 0;
			}
			return;
		}
		if (waiting != null) {
			// (the one before is gone by: the server keeps only the newest open)
			SpeechBubbles.settle(waiting.entityId());
		}
		waiting = payload;
		since = Util.getMillis();
		asked++;
		line = 0;
		nextLineAt = since + reading(payload.words());
		SpeechBubbles.asked(payload.entityId(), payload.words(), Speech.WHITE);
		// (a talk on with them already: all their lines go in its box, to be clicked through)
		DialogueCinematic.saidAll(payload.entityId(), payload.lines());
		Minecraft minecraft = game;
		if (payload.entityId() == boxedId && Util.getMillis() - boxedAt <= GOES_ON_MS
			&& (minecraft.gui.screen() == null || minecraft.gui.screen() instanceof TalkScreen box && box.turning(payload.entityId()))) {
			// (Andy 2026-12-15) the next step of a conversation you're answering in the talk box: it goes on there, as you're
			// in it (the box still never opens on a question by itself)
			boxedId = -1;
			TalkScreen.open(payload);
		}
	}

	/** Who you last answered in the talk box, and when (ms): their next question within {@link #GOES_ON_MS} carries on in it. */
	private static int boxedId = -1;
	private static long boxedAt;
	static final long GOES_ON_MS = 4_000;

	/** The talk box was shut while it waited on its next answers: they don't open it again. */
	static void leftBox(int entityId) {
		boxedId = -1;
		leftId = entityId;
		leftAt = Util.getMillis();
	}

	private static int leftId = -1;
	private static long leftAt;

	/** You answered {@code entityId}'s question in the talk box. */
	static void answeredInBox(int entityId) {
		boxedId = entityId;
		boxedAt = Util.getMillis();
	}

	/**
	 * (Andy 2026-12-10) {@code entityId}'s talk with you was cut from outside: a question of theirs waiting on you is held
	 * for when they come back to it, not lapsed; and a talk box on them about to shut for it keeps its question too
	 * ({@link #cutJustNow}).
	 */
	private static void cut(int entityId) {
		long now = Util.getMillis();
		CUT.put(entityId, now);
		TalkNet.Ask ask = waiting;
		if (ask != null && ask.entityId() == entityId) {
			waiting = null;
			SpeechBubbles.settle(entityId);
			HELD.put(entityId, new Held(ask, now));
		}
	}

	/** Whether {@code entityId}'s talk was cut a moment ago (so its box shutting now keeps its question). */
	static boolean cutJustNow(int entityId) {
		Long at = CUT.get(entityId);
		return at != null && Util.getMillis() - at <= CUT_MS;
	}

	/** A talk box on {@code ask}, shut by a cut: its question is held, not answered as left. */
	static void hold(TalkNet.Ask ask) {
		HELD.put(ask.entityId(), new Held(ask, Util.getMillis()));
	}

	/** {@code entityId} came back to a cut talk: their question held from it waits on you again, as a hail. */
	private static void back(int entityId) {
		Held held = HELD.remove(entityId);
		if (held != null && Util.getMillis() - held.at() <= HELD_MS) {
			put(held.ask());
		}
	}

	private static void tick(Minecraft minecraft) {
		if (!CUT.isEmpty()) {
			long now = Util.getMillis();
			if (minecraft.gui.screen() instanceof TalkScreen box && CUT.containsKey(box.entityId()) && now - CUT.get(box.entityId()) > CUT_SHUT_MS) {
				// (cut with no talk of theirs to break: a question someone came over with, pulled away while you read it; the box
				// shuts on it, held, and the talk's camera with it)
				CUT.remove(box.entityId());
				box.cutOff();
				DialogueCinematic.left();
			}
			CUT.values().removeIf(at -> now - at > CUT_MS);
		}
		TalkNet.Ask ask = waiting;
		if (ask == null) {
			return;
		}
		Entity who = minecraft.level == null ? null : minecraft.level.getEntity(ask.entityId());
		if (minecraft.player == null || who == null || !who.isAlive()) {
			waiting = null;
			return;
		}
		long now = Util.getMillis();
		if (line < ask.more().size() && DialogueCinematic.with(ask.entityId())) {
			// (a talk on with them: their lines are all in its box already)
			line = ask.more().size();
		}
		if (line < ask.more().size() && now >= nextLineAt) {
			// (the line over their head has been read: the next one, and the wait for an answer starts again from it)
			Component next = ask.more().get(line++);
			SpeechBubbles.settle(ask.entityId());
			SpeechBubbles.asked(ask.entityId(), next, Speech.WHITE);
			since = now;
			nextLineAt = now + reading(next);
		}
		if (now - since > WAITS_MS || who.distanceTo(minecraft.player) > LAPSES_AT) {
			// (as good as closing the talk box without an answer)
			lapse(ask);
		}
	}

	/** How long {@code words} stand over their head before the next line takes their place (ms). */
	private static long reading(Component words) {
		return LINE_MS + LETTER_MS * words.getString().length();
	}

	private static void lapse(TalkNet.Ask ask) {
		waiting = null;
		SpeechBubbles.settle(ask.entityId());
		if (ClientPlayNetworking.canSend(TalkNet.Answer.TYPE)) {
			ClientPlayNetworking.send(new TalkNet.Answer(ask.entityId(), -1));
		}
	}

	/** The question {@code entityId} is waiting on you to answer, or null. */
	static TalkNet.@Nullable Ask of(int entityId) {
		TalkNet.Ask ask = waiting;
		return ask != null && ask.entityId() == entityId ? ask : null;
	}

	/** Which question this is (a new one bumps it). */
	static int asked() {
		return asked;
	}

	/** {@code who} has a question waiting on you and you're near enough to answer it. */
	static boolean answerable(LivingEntity who) {
		Minecraft minecraft = Minecraft.getInstance();
		return of(who.getId()) != null && minecraft.player != null && who.distanceTo(minecraft.player) <= REACH;
	}

	/** The answers you can give on the wheel: their index in the question, enabled ones only. */
	static List<Integer> answers(int entityId) {
		TalkNet.Ask ask = of(entityId);
		List<Integer> out = new ArrayList<>();
		if (ask != null) {
			for (int i = 0; i < ask.options().size(); i++) {
				if (ask.enabled().get(i)) {
					out.add(i);
				}
			}
		}
		return out;
	}

	/** Answer {@code option} words. */
	static Component label(int entityId, int option) {
		TalkNet.Ask ask = of(entityId);
		return ask == null || option >= ask.options().size() ? Component.empty() : ask.options().get(option);
	}

	/** You answer {@code entityId}'s question from the wheel with {@code option}. */
	static void answer(int entityId, int option) {
		TalkNet.Ask ask = of(entityId);
		if (ask == null) {
			return;
		}
		waiting = null;
		SpeechBubbles.settle(entityId);
		ClientPlayNetworking.send(new TalkNet.Answer(entityId, option));
	}

	/** The talk box was opened on it (it's that box's question now: it answers or closes it). */
	static void taken(int entityId) {
		if (of(entityId) != null) {
			waiting = null;
			SpeechBubbles.settle(entityId);
		}
	}

	/**
	 * Right click (from {@code HailUseMixin}): on someone with a question waiting, near enough and in your view, the talk box
	 * opens on it. False when it isn't ours to take (no question, sneaking, a screen up, or the hail wheel holds them: there
	 * the answers are spokes).
	 */
	public static boolean use() {
		Minecraft minecraft = Minecraft.getInstance();
		TalkNet.Ask ask = waiting;
		if (ask == null || minecraft.player == null || minecraft.level == null || minecraft.gui.screen() != null
			|| minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		if (PowersCompat.softLockId() == ask.entityId() && HailsClient.holds(ask.entityId())) {
			return false;
		}
		Entity who = minecraft.level.getEntity(ask.entityId());
		if (!(who instanceof LivingEntity living) || !answerable(living) || !inView(minecraft, who)) {
			return false;
		}
		TalkScreen.open(ask);
		return true;
	}

	/** {@code who} is under the crosshair, or near the middle of your view. */
	private static boolean inView(Minecraft minecraft, Entity who) {
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() == who) {
			return true;
		}
		Vec3 eye = minecraft.player.getEyePosition();
		Vec3 to = who.getBoundingBox().getCenter().subtract(eye).normalize();
		return to.dot(minecraft.player.getLookAngle()) >= LOOKING;
	}
}
