package com.jaymoskingdoms;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick b9 (2026-12-15): the one-step talks of {@link Talks} fold into conversations. A talk is the first step as before;
 * where a reply of yours leaves the door open (asking about home, their craft, a story "for another day"), they go on from their
 * answer into a second step ({@link TalkThreads}): {@code talk.jaymoskingdoms.word.<talk>.<reply>.on} is what they go on with,
 * and you can ask them to go on ({@code .on.more}) or leave it there ({@code .on.leave}, else their own way of ending). Replies
 * with no {@code .on} line stay one step, as before.
 */
public final class TalkOn {
	public static final String KIND = "talk_on";
	static final int WEIGHT = 45;
	static final String KEY = "talk.jaymoskingdoms.word.";
	static final String ANSWERS = "talk_thread.jaymoskingdoms.on.a.";
	/** Ways of asking them to go on, and of leaving it there (one picked each time). */
	static final int MORE_WAYS = 3, LEAVE_WAYS = 3;

	private TalkOn() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
	}

	/** (From {@link Talks}, a reply's own line said) The talk goes on, if this reply leads anywhere; whether it did. */
	static boolean after(ServerPlayer player, Villager v, String talk, String reply, Object[] args) {
		String base = KEY + talk + "." + reply + ".on";
		if (!Language.getInstance().has(base)) {
			return false;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, v, player, WEIGHT);
		if (t == null) {
			return false;
		}
		t.data.put("base", base);
		t.data.put("args", args);
		TalkThreads.put(t, player);
		return true;
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			String base = t.get("base");
			Object[] args = t.get("args");
			if (base == null || args == null || !t.step.equals("start")) {
				return null;
			}
			int more = t.who.getRandom().nextInt(MORE_WAYS), leave = t.who.getRandom().nextInt(LEAVE_WAYS);
			return TalkThreads.Step.of(Component.translatable(base, args),
				TalkThreads.Answer.of(ANSWERS + "more." + more, x -> {
					Bearings.move(x.who, player, 0, 0, 1);
					x.end(Component.translatable(base + ".more", args));
				}),
				TalkThreads.Answer.of(ANSWERS + "leave." + leave, x -> {
					String own = base + ".leave";
					x.end(Language.getInstance().has(own) ? Component.translatable(own, args)
						: Component.translatable("talk_thread.jaymoskingdoms.on.leave." + SharedHistory.toneNoGreed(x.who).key() + "."
							+ x.who.getRandom().nextInt(3), Recollections.nameTo(player, x.who)));
				}));
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public void walked(TalkThreads.Thread t, ServerPlayer player) {
			// (a story half told isn't kept: they'll tell it another time, if it comes up)
			t.end(null);
		}
	}
}
