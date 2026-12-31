package com.jaymospowers.power.zfighter.farshore.wakes;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/** Who was there ({@link LongboneBook}): that it's written down, that a copy says so, and that the ground knows them. */
public final class LongboneBookTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static List<String> pages(final MinecraftServer server) {
		return LongboneBook.copy(server).get(DataComponents.WRITTEN_BOOK_CONTENT).getPages(false).stream().map(page -> page.getString()).toList();
	}

	@GameTest
	public void whoWasThereIsWrittenDown(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer there = helper.makeMockServerPlayerInLevel(), late = helper.makeMockServerPlayerInLevel();
		check(helper, !LongboneBook.knows(there) && !LongboneBook.catches(there, Blocks.PACKED_MUD.defaultBlockState()), "nobody's in it before they've done anything");
		LongboneBook.marks(server, List.of(there), LongboneBook.Deed.WOKE);
		LongboneBook.marks(server, List.of(there), LongboneBook.Deed.RAN);
		final String name = there.getName().getString();
		check(helper, LongboneBook.names(server, LongboneBook.Deed.WOKE).contains(name) && LongboneBook.names(server, LongboneBook.Deed.RAN).contains(name), "they should be down for both");
		check(helper, LongboneBook.knows(there) && !LongboneBook.knows(late), "it should know the one and not the other");
		check(helper, LongboneBook.catches(there, Blocks.PACKED_MUD.defaultBlockState()), "its hide should give for them");
		check(helper, !LongboneBook.catches(there, Blocks.BONE_BLOCK.defaultBlockState()), "bone gives for nobody");
		check(helper, !LongboneBook.catches(late, Blocks.PACKED_MUD.defaultBlockState()), "nor hide for somebody it doesn't know");
		final List<String> pages = pages(server);
		check(helper, pages.size() >= 9 && pages.stream().filter(page -> page.contains(name)).count() >= 2, "a copy should name them on two pages of %s", pages);
		check(helper, LongboneBook.gives(late).equals("book.not") && LongboneBook.gives(there).equals("book") && LongboneBook.gives(there).equals("book.have"), "each gets a copy, once");
		server.getPlayerList().remove(there);
		server.getPlayerList().remove(late);
		helper.succeed();
	}

	/** Wendle and Lathe can go, and come back; the other two never do. */
	@GameTest
	public void twoOfThemMayGoHome(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		check(helper, !LongboneCrew.left(server), "nobody has said they're to go");
		LongboneCrew.leaves(server, true);
		check(helper, LongboneCrew.left(server), "they've been told to go");
		LongboneCrew.leaves(server, false);
		check(helper, !LongboneCrew.left(server), "and to come back");
		for (final LongboneCrew.Who who : LongboneCrew.Who.values()) {
			check(helper, who.goes == (who == LongboneCrew.Who.WENDLE || who == LongboneCrew.Who.LATHE), "%s has it the wrong way round", who);
		}
		LongboneCrew.forget(server);
		helper.succeed();
	}
}
