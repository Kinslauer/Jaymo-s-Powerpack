package com.jaymoskingdoms;

import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick d4 (after the hand-in talk of Mebahel's quests, ideas only): a tale's end is never just a line and the pay. The
 * one who asked has a short exchange with you about it when you're next near ({@link TalkThreads}): their word on how it
 * went, two or three answers of yours, their answer to that. What they say turns on how it ended: someone killed, someone
 * let go, neither, or the thing not done at all ({@link Outcome}). Answers move how they feel about you a little
 * ({@link Bearings}), as a talk does.
 */
public final class TaleDone {
	public static final String KIND = "tale_done";
	/** It matters more than small talk, less than a rescue's thanks. */
	static final int WEIGHT = 40;
	static final String KEY = "talk_thread.jaymoskingdoms.tale_done.";
	/** Opening lines for each outcome. */
	static final int OPENINGS = 3;

	/** How a tale ended, as the one who asked sees it. */
	enum Outcome {
		KILLED, SPARED, PLAIN, FAILED;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private TaleDone() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
	}

	/**
	 * ({@code Tales.end}) {@code player} ended {@code title}, asked of them by {@code giver}: {@code vars} are the run's, which
	 * say who was killed or let go. They'll have a word about it.
	 */
	static void ended(ServerPlayer player, LivingEntity giver, String title, boolean failed, Map<String, String> vars) {
		if (!giver.isAlive() || giver == player) {
			return;
		}
		boolean killed = vars.containsKey("~cut_down") || vars.keySet().stream().anyMatch(k -> k.startsWith(Tales.DEAD));
		Outcome how = failed ? Outcome.FAILED : vars.containsKey("~spared") ? Outcome.SPARED : killed ? Outcome.KILLED : Outcome.PLAIN;
		TalkThreads.Thread t = TalkThreads.start(KIND, giver, player, WEIGHT);
		if (t == null) {
			return;
		}
		t.data.put("how", how);
		t.data.put("title", title);
		t.data.put("line", giver.getRandom().nextInt(OPENINGS));
	}

	private static Component line(String key, TalkThreads.Thread t, ServerPlayer player) {
		return Component.translatable(KEY + key, Recollections.nameTo(player, t.who), t.<String>get("title"));
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			Outcome how = t.get("how");
			if (how == null) {
				return null;
			}
			String o = how.key();
			return switch (t.step) {
				case "start" -> {
					int n = t.<Integer>get("line") == null ? 0 : t.<Integer>get("line");
					if (how == Outcome.FAILED) {
						yield TalkThreads.Step.of(line(o + ".open." + n, t, player),
							TalkThreads.Answer.of(KEY + "a.sorry", x -> answer(x, player, "sorry", 0, 0, 1)),
							TalkThreads.Answer.of(KEY + "a.not_my_fault", x -> answer(x, player, "not_my_fault", -1, 0, -1)),
							TalkThreads.Answer.of(KEY + "a.try_again", x -> answer(x, player, "try_again", 1, 1, 0)));
					}
					yield TalkThreads.Step.of(line(o + ".open." + n, t, player),
						TalkThreads.Answer.of(KEY + "a.modest", x -> answer(x, player, "modest", 0, 1, 1)),
						TalkThreads.Answer.of(KEY + (how == Outcome.KILLED ? "a.had_to" : how == Outcome.SPARED ? "a.mercy" : "a.how_it_went"),
							x -> answer(x, player, how == Outcome.KILLED ? "had_to" : how == Outcome.SPARED ? "mercy" : "how_it_went", 1, 0, 0)),
						TalkThreads.Answer.of(KEY + "a.what_now", x -> answer(x, player, "what_now", 0, 0, 1)));
				}
				default -> null;
			};
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}
	}

	/** Their answer to {@code said}, and it's over; how they feel about you moves by trust, respect, warmth. */
	private static void answer(TalkThreads.Thread t, ServerPlayer player, String said, int trust, int respect, int warmth) {
		Outcome how = t.get("how");
		Bearings.move(t.who, player, trust, respect, warmth);
		t.end(line((how == null ? Outcome.PLAIN : how).key() + ".to." + said, t, player));
	}
}
