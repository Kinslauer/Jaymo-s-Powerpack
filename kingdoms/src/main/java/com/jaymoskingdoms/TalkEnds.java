package com.jaymoskingdoms;

import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Where a talk ends of its own accord. Andy (2026-12-31): "some lines should end conversations, I shouldnt have to say, okay leaving you... etc
 * everytime. they should flow and end organically."
 * <ul>
 * <li>A goodbye of yours, on any of our talk screens ({@link #GOODBYES}), is the end of the whole talk. It used to shut that screen and put you
 * back on the first list, to take your leave a second time ({@link Conversations#leaves}).</li>
 * <li>A line of theirs that's a parting ({@link #PARTINGS}: "Right. Off with you.") is their last word: read it, and the talk's over
 * ({@link Conversations#heard}). Unless they've something to ask you after it.</li>
 * <li>Anything else goes back to the list as ever, and the talk closes by itself if you leave it be a moment ({@link DialogueCue.Speaker#SETTLED}).</li>
 * </ul>
 */
public final class TalkEnds {
	/** Your answers that are a goodbye, by their lang keys. */
	static final Set<String> GOODBYES = Set.of(
		"talk.jaymospowers.zfighter.farewell",
		"talk.jaymoskingdoms.work.close",
		"talk.jaymoskingdoms.ask.done",
		"talk.jaymoskingdoms.captive.leave",
		"talk.jaymoskingdoms.enchanted_tack.leave",
		"adventurer.jaymoskingdoms.ask.leave",
		"bank.jaymoskingdoms.leave",
		"recruit.jaymoskingdoms.menu.leave",
		"speech.jaymoskingdoms.fixer.leave",
		"speech.jaymoskingdoms.herbalist.leave",
		"speech.jaymoskingdoms.warchest.leave",
		"trade_city.jaymoskingdoms.card.leave");
	/** What starts the lang keys of their partings: every way of saying it, in every temper. */
	static final List<String> PARTINGS = List.of(
		"talk_thread.jaymoskingdoms.rescue.bye.",
		"talk_thread.jaymoskingdoms.rescue.robbed.bye.",
		"talk_thread.jaymoskingdoms.rescue.next.work.",
		"talk_thread.jaymoskingdoms.trouble.given.",
		"talk_thread.jaymoskingdoms.trouble.full.",
		"talk_thread.jaymoskingdoms.hit.report.doubted.",
		"talk_thread.jaymoskingdoms.hit.stiff.dropped.",
		"talk_thread.jaymoskingdoms.hit.target.nothing.",
		"talk_thread.jaymoskingdoms.on.leave.",
		"talk_reply.jaymoskingdoms.no.shrug.cold.0",
		"topic.jaymoskingdoms.trespass.going.",
		"topic.jaymoskingdoms.trespass.live.caught.",
		"topic.jaymoskingdoms.trespass.mind.cold.",
		"topic.jaymoskingdoms.trespass.seeking.nobody.",
		"dialogue.chat.jaymoskingdoms.confront.double.",
		"recall.jaymoskingdoms.just.threatened.1",
		"talk.jaymoskingdoms.word.gear_masked_hothead.b.said",
		"talk.jaymoskingdoms.word.gear_scouter_patrol.b.said",
		"talk.jaymoskingdoms.word.heavens_stars.b.said",
		"talk.jaymoskingdoms.word.librarian_pages.c.said");

	private TalkEnds() {
	}

	/** Whether {@code answer}, one of yours, says goodbye. */
	public static boolean goodbye(Component answer) {
		return answer.getContents() instanceof TranslatableContents t && GOODBYES.contains(t.getKey());
	}

	/** Whether {@code words}, theirs, are a parting. */
	public static boolean parting(Component words) {
		for (String key : PARTINGS) {
			if (LastWords.keyed(words, key)) {
				return true;
			}
		}
		return false;
	}
}
