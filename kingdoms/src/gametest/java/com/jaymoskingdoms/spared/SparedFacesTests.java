package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** The ones under the line: the reports come one after another, both leaders have to agree on the battle, and fewer are below while it's on. */
public final class SparedFacesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static long below(final ServerLevel level) {
		final List<Post> all = new ArrayList<>();
		SparedFaces.posts(level, all);
		return all.stream().filter(p -> p.role() == Role.FACE).count();
	}

	@GameTest
	public void theWayUnderTheLine(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final CompoundTag had = SparedBook.read(level).copy();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		try {
			SparedBook.write(level, book -> List.copyOf(book.keySet()).forEach(book::remove));
			final Standing now = SparedBook.of(player);
			check(helper, !SparedFaces.came(level, now, 0), "nothing's happened yet, so nothing's pinned up");
			now.east = 1;
			now.west = 1;
			check(helper, SparedFaces.came(level, now, 1) && !SparedFaces.came(level, now, 2), "two of them, and not the third till the shot");
			SparedFaces.read(level, 0);
			SparedFaces.read(level, 0);
			check(helper, SparedFaces.read(level) == 1, "one read twice is one");
			SparedFaces.read(level, 1);
			SparedFaces.read(level, 2);
			check(helper, !SparedFaces.guesses(level), "nobody knows about the letter yet");
			SparedBook.write(level, book -> book.putInt("parley", SparedParley.KNOWN));
			check(helper, SparedFaces.guesses(level), "now they can be asked");
			SparedFaces.guess(level);
			SparedFaces.look(level);
			check(helper, SparedFaces.stage(level) == SparedFaces.SURE, "the seer has looked");
			final long before = below(level);
			SparedFaces.agree(level, Spared.Side.EAST);
			check(helper, !SparedFaces.feinting(level), "one side can't have a battle by itself");
			SparedFaces.agree(level, Spared.Side.WEST);
			check(helper, SparedFaces.feinting(level) && below(level) < before, "with both at it, most of those below should be up watching");
			for (int i = 0; i < SparedFaces.REPORTS; i++) {
				check(helper, Language.getInstance().has("talk.jaymoskingdoms.spared.report." + i) && Language.getInstance().has("talk.jaymoskingdoms.spared.you.report." + i), "no words for report %s", i);
			}
			for (final String wears : SparedFaces.faces()) {
				check(helper, SparedFolk.POSTS.stream().anyMatch(p -> p.id().equals(wears)), "nobody there is called %s", wears);
			}
		} finally {
			SparedBook.write(level, book -> {
				List.copyOf(book.keySet()).forEach(book::remove);
				book.merge(had);
			});
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void howItEnds(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final CompoundTag had = SparedBook.read(level).copy();
		final ServerPlayer one = helper.makeMockServerPlayerInLevel(), two = helper.makeMockServerPlayerInLevel();
		one.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		try {
			SparedBook.write(level, book -> List.copyOf(book.keySet()).forEach(book::remove));
			check(helper, com.jaymoskingdoms.StoryScenes.exists(SparedEnd.SCENE), "there's no scene for it");
			SparedEnd.hand(one);
			SparedEnd.hand(two);
			check(helper, SparedEnd.missing(level, List.of(one)) != null, "it takes everybody who had a hand in it");
			check(helper, SparedEnd.missing(level, List.of(one, two)) == null, "and they're both here");
			SparedEnd.decide(level, "", List.of(one));
			check(helper, !SparedEnd.over(level), "nothing's been decided");
			final Standing now = SparedBook.of(one);
			now.wanted = true;
			now.save(one);
			SparedEnd.decide(level, SparedEnd.WESTS, List.of(one, two));
			check(helper, SparedEnd.end(level).equals(SparedEnd.WESTS) && SparedEnd.open(level) && !SparedBook.of(one).wanted, "with the west's law nobody's wanted for a list");
			SparedEnd.decide(level, SparedEnd.EASTS, List.of(one, two));
			check(helper, SparedEnd.end(level).equals(SparedEnd.WESTS), "and it's only decided once");
			for (final String end : List.of(SparedEnd.ONE, SparedEnd.EASTS, SparedEnd.WESTS, SparedEnd.SPLIT)) {
				for (final String who : List.of("lord", "head")) {
					check(helper, Language.getInstance().has("talk.jaymoskingdoms.spared." + who + ".end." + end), "%s has nothing to say about it: %s", who, end);
				}
			}
		} finally {
			SparedBook.write(level, book -> {
				List.copyOf(book.keySet()).forEach(book::remove);
				book.merge(had);
			});
			one.discard();
			two.discard();
		}
		helper.succeed();
	}
}
