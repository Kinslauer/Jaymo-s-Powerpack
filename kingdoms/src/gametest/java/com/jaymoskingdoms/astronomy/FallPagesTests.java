package com.jaymoskingdoms.astronomy;

import com.jaymoskingdoms.SkyWord;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The journal's pages on falling worlds ({@link FallPages}), and putting an eye to a telescope ({@link Telescopes}). */
public final class FallPagesTests {
	private static final int DAY = SkyWord.DAY;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void eachHasAPageOfItsOwn(final GameTestHelper helper) {
		List<FallPages.Page> pages = FallPages.read(List.of(), SkyWord.HOME, 3 * DAY, 10L * DAY);
		pages = FallPages.seen(pages, 2, 1, 10L * DAY);
		pages = FallPages.seen(pages, SkyWord.HOME, 0, 10L * DAY + 50);
		check(helper, pages.size() == 2 && pages.get(0).kind() == 0 && pages.get(0).readings().size() == 1 && pages.get(1).kind() == 1, "two pages, the first counted then watched: %s", pages);
		check(helper, FallPages.read(pages, SkyWord.HOME, 3 * DAY + 100, 10L * DAY + 60).equals(pages), "the same hour isn't written twice");
		pages = FallPages.read(pages, SkyWord.HOME, 2 * DAY, 11L * DAY);
		check(helper, pages.get(0).readings().size() == 2 && pages.get(0).day() == 11, "the next day's is: %s", pages);
		for (int i = 0; i < 3 * FallPages.PAGES; i++) {
			pages = FallPages.settle(FallPages.seen(pages, 3, 0, 12L * DAY), List.of(), w -> false, 12L * DAY);
		}
		check(helper, pages.size() == FallPages.PAGES, "only so many are kept, not %s", pages.size());
		helper.succeed();
	}

	@GameTest
	public void aPageSaysHowItEnded(final GameTestHelper helper) {
		final List<FallPages.Page> pages = FallPages.seen(FallPages.seen(FallPages.seen(List.of(), SkyWord.HOME, 0, 1000L), 2, 1, 1000L), 4, 3, 1000L);
		// (the one over us was broken, after an older one that landed; the second still falls; nobody knows of the third)
		final List<SkyWord.Ended> ended = List.of(new SkyWord.Ended(SkyWord.HOME, 3, 500L), new SkyWord.Ended(SkyWord.HOME, 2, 3000L), new SkyWord.Ended(SkyWord.HOME, 1, 9000L));
		final List<FallPages.Page> after = FallPages.settle(pages, ended, w -> w == 2, 9999L);
		check(helper, after.get(0).how() == FallPages.BROKEN && after.get(0).ended() == 3000L, "the first was broken: %s", after.get(0));
		check(helper, after.get(1).open(), "the second still falls: %s", after.get(1));
		check(helper, after.get(2).how() == FallPages.GONE && after.get(2).ended() == 9999L, "the third is gone: %s", after.get(2));
		check(helper, FallPages.seen(after, SkyWord.HOME, 1, 10_000L).size() == 4, "the next over us has a page of its own");
		helper.succeed();
	}

	@GameTest
	public void everythingOnAPageIsWritten(final GameTestHelper helper) {
		for (int kind = FallPages.UNSEEN; kind <= 3; kind++) {
			check(helper, Language.getInstance().has("gui.jaymoskingdoms.astronomy_journal.worlds.who." + kind), "nobody has written who.%s", kind);
		}
		for (int how = FallPages.FALLING; how <= FallPages.GONE; how++) {
			check(helper, Language.getInstance().has("gui.jaymoskingdoms.astronomy_journal.worlds.how." + how), "nobody has written how.%s", how);
		}
		check(helper, FallPages.left(2 * DAY + 5000).getString().equals("2 days and 5 hours"), "said %s", FallPages.left(2 * DAY + 5000).getString());
		check(helper, FallPages.left(DAY).getString().equals("1 day") && FallPages.left(1500).getString().equals("1 hour") && FallPages.left(10).getString().equals("less than an hour"), "one of each");
		helper.succeed();
	}

	@GameTest
	public void onlyWithTheJournalOnYou(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		check(helper, !FallPages.watched(player, 1, 0) && FallPages.of(player).isEmpty(), "no journal, no page");
		player.getInventory().add(new ItemStack(AstronomersJournal.ITEM));
		check(helper, FallPages.watched(player, 1, 0) && FallPages.of(player).size() == 1, "a page, with it");
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	@GameTest
	public void anEyeToItTillYouStepAway(final GameTestHelper helper) {
		final BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
		helper.getLevel().setBlockAndUpdate(at, TelescopeBlock.BLOCK.defaultBlockState());
		final ServerPlayer player = com.jaymoskingdoms.SolmeriTests.visitor(helper, new net.minecraft.world.phys.Vec3(3.5, 1.0, 4.5));
		player.setYRot(90.0F);
		player.setXRot(-40.0F);
		check(helper, Telescopes.use(player, at) && Telescopes.at(player), "their eye is to it");
		helper.runAfterDelay(6, () -> {
			check(helper, Telescopes.at(player), "and stays there: at %s, telescope at %s, alive %s, spectating %s, hurt %s, sneaking %s, in %s", player.position(), at, player.isAlive(), player.isSpectator(),
				player.hurtTime, player.isShiftKeyDown(), player.level().dimension());
			check(helper, helper.getLevel().getBlockEntity(at) instanceof TelescopeBlockEntity t && Math.abs(t.yaw() - 90.0F) < 1.0F && Math.abs(t.pitch() + 40.0F) < 1.0F, "it's turned where they look");
			player.teleportTo(player.getX() + 2.0, player.getY(), player.getZ());
		});
		helper.runAfterDelay(10, () -> {
			check(helper, !Telescopes.at(player), "till they step away");
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}
}
