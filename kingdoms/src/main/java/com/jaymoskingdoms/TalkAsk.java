package com.jaymoskingdoms;

import java.util.function.Consumer;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy's dialogue review (2026-12-21): a line that asks you something, or dares you, never just ends the talk. Any line, key
 * {@code K}, with {@code K.ask} in the lang file is put to you as a question instead of only being said: {@code K.ask} is your
 * answer's button, {@code K.ask.i_say} what you say ({@link SaidLines}), {@code K.ask.said} what they say to that, all given
 * the line's own arguments; or you let it go. A line without one is said as ever.
 *
 * <p>Said through here: talk replies ({@link Talks}), the ends of conversations ({@link TalkThreads.Thread#end}), answers to
 * your replies ({@link Replies}), the lines a talk opens on ({@link McaBridge}), approaches and typed chat.
 */
public final class TalkAsk {
	public static final String KIND = "talk_ask";
	/** Just over a talk going on ({@link TalkOn#WEIGHT}); anything on their mind that matters goes ahead of it. */
	static final int WEIGHT = TalkOn.WEIGHT + 1;
	/** After a line's lang key: your answer to it; and after that, theirs. */
	static final String ASK = ".ask", SAID = ".said";
	/** Ways of letting it go ({@code talk_thread.jaymoskingdoms.ask.leave.<n>}). */
	static final int LEAVE_WAYS = 3;
	private static final String LEAVE = "talk_thread.jaymoskingdoms.ask.leave.";

	private TalkAsk() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
	}

	/** Whether {@code line} waits on an answer of yours. */
	static boolean asks(@Nullable Component line) {
		return line != null && line.getContents() instanceof TranslatableContents t && Language.getInstance().has(t.getKey() + ASK + SAID);
	}

	/** What they say once you've answered {@code line}; null if it doesn't ask. */
	static @Nullable Component answer(@Nullable Component line) {
		return asks(line) && line.getContents() instanceof TranslatableContents t ? Component.translatable(t.getKey() + ASK + SAID, t.getArgs()) : null;
	}

	/** {@link #put(LivingEntity, ServerPlayer, Component, Consumer, Runnable)}, out of MCA's talk box, with nothing after it. */
	public static boolean put(LivingEntity who, ServerPlayer player, @Nullable Component line) {
		return put(who, player, line, null, null);
	}

	/**
	 * {@code who} says {@code line} to {@code player} and waits on their answer, if it's one that asks for one; false (nothing
	 * said) if it isn't, or something that matters more is on their mind. {@code first} is told the line before it's put (MCA's
	 * talk box opens on it); {@code after} runs once it's over.
	 */
	static boolean put(LivingEntity who, ServerPlayer player, @Nullable Component line, @Nullable Consumer<Component> first, @Nullable Runnable after) {
		if (!asks(line) || !Languages.understands(player, who)) {
			return false;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, who, player, WEIGHT);
		if (t == null) {
			return false;
		}
		t.data.put("line", line);
		if (after != null) {
			t.after(after);
		}
		TalkThreads.put(t, player, first);
		return true;
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			Component line = t.get("line");
			if (line == null || !(line.getContents() instanceof TranslatableContents words)) {
				return null;
			}
			String ask = words.getKey() + ASK;
			Object[] args = words.getArgs();
			return TalkThreads.Step.of(line,
				TalkThreads.Answer.of(ask, x -> x.end(Component.translatable(ask + SAID, args)), args),
				TalkThreads.Answer.of(LEAVE + t.who.getRandom().nextInt(LEAVE_WAYS), x -> x.end(null)));
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public void walked(TalkThreads.Thread t, ServerPlayer player) {
			// (a word in passing isn't kept, as a story half told isn't: TalkOn)
			t.end(null);
		}
	}
}
