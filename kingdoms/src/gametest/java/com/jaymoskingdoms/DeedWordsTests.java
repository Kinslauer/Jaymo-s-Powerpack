package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Yielding;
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

	@GameTest
	public void everyCrossroadHasItsSceneAndBothWaysBack(final GameTestHelper helper) {
		for (final Crossroads.Road r : Crossroads.Road.values()) {
			for (final String way : new String[] {"", "_back_kind", "_back_cruel"}) {
				check(helper, StoryScenes.exists("cross_" + r.key() + way), "cross_" + r.key() + way + " is read");
			}
			check(helper, DeedWords.told(Crossroads.KIND, DeedWords.LIGHT, "") && DeedWords.told(r.cruel, DeedWords.MALICE, ""), r.key() + " gets its word either way");
		}
		final var body = new net.minecraft.nbt.CompoundTag();
		body.putString("id", "minecraft:villager");
		final var due = new Crossroads.Due("debt", true, 5L, body);
		final var past = new Crossroads.Past(java.util.List.of("debt"), java.util.List.of(due));
		final var kept = Crossroads.Past.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, past).getOrThrow();
		check(helper, past.equals(Crossroads.Past.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, kept).getOrThrow()), "who's to come back is kept as it was");
		helper.succeed();
	}
}
