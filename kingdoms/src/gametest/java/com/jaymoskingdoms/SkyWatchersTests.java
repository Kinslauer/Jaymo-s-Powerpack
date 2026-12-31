package com.jaymoskingdoms;

import java.util.List;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.world.entity.npc.villager.Villager;

/** Those who watch the sky ({@link SkyWatchers}): each has a word for however it stands, and an answer to all they can be asked. */
public final class SkyWatchersTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static SkyWatchers.Night night(final int target, final int stage, final boolean signs, final boolean after) {
		return new SkyWatchers.Night(stage == 0 ? null : new SkyWord.Fall(target, 0, stage, 30_000), signs, after, true, new int[] {1, 3});
	}

	private static void said(final GameTestHelper helper, final String key, final int lines) {
		for (int n = 0; n < lines; n++) {
			check(helper, Language.getInstance().has("talk.jaymoskingdoms.watch." + key + "." + n), "nobody has written %s.%s", key, n);
		}
	}

	@GameTest
	public void eachHasAWordForHoweverItStands(final GameTestHelper helper) {
		final List<SkyWatchers.Night> skies = List.of(night(0, 0, false, false), night(0, 0, true, false), night(0, 0, false, true),
			night(SkyWord.HOME, 1, false, false), night(SkyWord.HOME, 2, false, false), night(SkyWord.HOME, 3, false, false),
			night(2, 1, false, false), night(2, 2, false, false), night(2, 3, false, false));
		check(helper, skies.stream().map(SkyWatchers.Night::up).distinct().count() == 8, "eight different skies, not %s", skies.stream().map(SkyWatchers.Night::up).toList());
		for (final SkyWatchers.Who who : SkyWatchers.Who.values()) {
			for (final SkyWatchers.Night sky : skies) {
				said(helper, who.key() + "." + sky.up(), SkyWatchers.UP_LINES);
			}
			for (final String q : who.questions) {
				check(helper, Language.getInstance().has("talk.jaymoskingdoms.watch.q." + q), "there's no way to ask %s", q);
				for (final String story : List.of("scholar", "sea_scholar", "oak_scholar")) {
					said(helper, SkyWatchers.key(who, q, story), SkyWatchers.LINES);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theSumsSayHowLongIsLeft(final GameTestHelper helper) {
		check(helper, SkyWatchers.left(96_000).equals(net.minecraft.network.chat.Component.translatable("talk.jaymoskingdoms.watch.left.4")), "it takes four days");
		check(helper, SkyWatchers.left(50_000).equals(net.minecraft.network.chat.Component.translatable("talk.jaymoskingdoms.watch.left.2")), "two and a bit");
		check(helper, SkyWatchers.left(300).equals(net.minecraft.network.chat.Component.translatable("talk.jaymoskingdoms.watch.left.0")), "less than one");
		helper.succeed();
	}

	@GameTest
	public void onlyThoseWhoWatchAreAsked(final GameTestHelper helper) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		check(helper, SkyWatchers.who(v) == null, "a villager with no glass has nothing to say of it");
		v.addTag(SkyWatchers.SUMS_TAG);
		check(helper, SkyWatchers.who(v) == null, "an observatory is no use to anyone but a cartographer");
		v.addTag(StarFolk.STARGAZER);
		check(helper, SkyWatchers.who(v) == SkyWatchers.Who.GAZER, "a stargazer does");
		check(helper, SkyWord.falls(helper.getLevel().getServer()).isEmpty() && SkyWord.star(helper.getLevel().getServer()) == null, "nothing should be falling here");
		v.discard();
		helper.succeed();
	}
}
