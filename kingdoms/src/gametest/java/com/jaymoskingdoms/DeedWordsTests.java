package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

/** A few words when it counts, and the replies tinted for it ({@link DeedWords}, {@link Weighs}). */
public class DeedWordsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			helper.fail(Component.literal(what));
		}
	}

	@GameTest
	public void onlyWhatWeighsGetsAWord(final GameTestHelper helper) {
		check(helper, DeedWords.told(Karma.RESCUE, DeedWords.LIGHT, "deed_rescue"), "a captive freed gets a word");
		check(helper, DeedWords.told(Yielding.SPARED_LIGHT, DeedWords.LIGHT, "spared"), "a life spared gets one, small as it is");
		check(helper, !DeedWords.told(Karma.QUEST, DeedWords.LIGHT, "quest"), "an errand done doesn't");
		check(helper, !DeedWords.told(Karma.LIE, DeedWords.MALICE, "lie"), "a lie doesn't");
		check(helper, !DeedWords.told(Karma.ESCAPE, DeedWords.MALICE, "escape"), "nor does breaking out");
		helper.succeed();
	}

	@GameTest
	public void aTintedReplyKeepsItsWordsAndSaysWhichWay(final GameTestHelper helper) {
		final Component go = Component.literal("Go.");
		check(helper, Weighs.of(Weighs.kind(go)) == 1 && Weighs.of(Weighs.cruel(go)) == -1 && Weighs.of(go) == 0, "gold is kind, red cruel, plain neither");
		check(helper, "Go.".equals(Weighs.cruel(go).getString()), "the words are the same");
		check(helper, StoryScenes.exists("moment_raider"), "the raider's scene is read");
		helper.succeed();
	}
}
