package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;

/** The people of the Spared: there's somewhere for each, something to wear and something to say; and the two laws count as they should. */
public final class SparedFolkTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void everybodyHasAPlace(final GameTestHelper helper) {
		final Set<String> ids = new HashSet<>();
		for (final Place place : Place.values()) {
			check(helper, SparedFolk.POSTS.stream().filter(p -> p.place() == place).count() <= SparedFolk.MOST, "too many at %s", place);
		}
		for (final Post post : SparedFolk.POSTS) {
			check(helper, ids.add(post.id()), "two are called %s", post.id());
			check(helper, Math.hypot(post.x(), post.z()) < post.place().clear, "%s is out of their place", post.id());
			for (int i = 0; i < Math.max(1, post.role().looks); i++) {
				final String worn = "/assets/jaymoskingdoms/skins/clothing/spared/" + post.role().clothes + (post.role().looks == 0 ? "" : "_" + i) + ".png";
				check(helper, SparedFolk.class.getResource(worn) != null, "nothing to wear: %s", worn);
			}
			if (post.role().looks == 2 && !post.role().outlaw() || post.role().looks == 4 && post.id().contains("_")) {
				for (int i = 0; i < 4; i++) {
					final String says = "talk.jaymoskingdoms.spared." + post.role().name().toLowerCase(Locale.ROOT) + "." + i;
					check(helper, Language.getInstance().has(says), "nothing to say: %s", says);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theTwoLawsCount(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		SparedLaw.sign(player);
		check(helper, SparedBook.of(player).signed && SparedBook.of(player).side == Spared.Side.EAST, "signed, they should be the east's");
		SparedLaw.strike(player);
		check(helper, SparedLaw.wants(Spared.Side.EAST, player), "struck off, they should be wanted");
		SparedLaw.join(player);
		check(helper, SparedBook.of(player).side == Spared.Side.WEST && !SparedLaw.wants(Spared.Side.WEST, player), "joined, they should be the west's");
		SparedLaw.take(player, "road");
		check(helper, SparedLaw.left(SparedBook.of(player)) > 1, "a road takes more than one");
		check(helper, !SparedLaw.work(helper.getLevel(), player), "one job at a time");
		final Standing blood = SparedBook.of(player);
		blood.hunted = true;
		blood.save(player);
		for (int i = 0; i < 3; i++) {
			check(helper, SparedLaw.wants(Spared.Side.WEST, player), "still hunted after %s", i);
			SparedLaw.done(player, Spared.Side.WEST);
		}
		check(helper, !SparedLaw.wants(Spared.Side.WEST, player), "three good turns should call them off");
		player.discard();
		helper.succeed();
	}
}
