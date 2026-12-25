package com.jaymoskingdoms;

import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/** Telling home you were taken (Andy's camp raid picks, 2026-12-25): how many men a realm sends, and what you saw being kept. */
public final class TakenHomeTests {
	private static void expect(final GameTestHelper helper, final String what, final int got, final int want) {
		if (got != want) {
			throw helper.assertionException("%s: %s men, wanted %s", what, got, want);
		}
	}

	@GameTest
	public void menFollowTheBandAndTheTemper(final GameTestHelper helper) {
		// (r2) one for every two of the band, four to ten; six with no count
		expect(helper, "a band of 3", TakenHome.men(3, false, null, false), 4);
		expect(helper, "a band of 12", TakenHome.men(12, false, null, false), 6);
		expect(helper, "a band of 30", TakenHome.men(30, false, null, false), 10);
		expect(helper, "no count", TakenHome.men(0, false, null, false), 6);
		// (r1) a warlord more, a paranoid ruler half, at war half; (t5) old news half
		expect(helper, "a warlord", TakenHome.men(12, false, Tempers.Temper.WARLORD, false), 9);
		expect(helper, "a paranoid ruler", TakenHome.men(12, false, Tempers.Temper.PARANOID, false), 3);
		expect(helper, "at war", TakenHome.men(12, false, Tempers.Temper.NOBLE, true), 3);
		expect(helper, "old news", TakenHome.men(12, true, null, false), 3);
		expect(helper, "everything against it", TakenHome.men(1, true, Tempers.Temper.PARANOID, true), 1);
		helper.succeed();
	}

	@GameTest
	public void aChiefsPriceFollowsHisTemper(final GameTestHelper helper) {
		// (l3, the parley) four a head; greedy twice; kindhearted or timid half; outnumbered half again; hotheads never sell
		expect(helper, "a brave chief, 3 held", (int)CampRaids.price(Temperaments.Temperament.BRAVE, 3, false), 12);
		expect(helper, "a greedy chief, 3 held", (int)CampRaids.price(Temperaments.Temperament.GREEDY, 3, false), 24);
		expect(helper, "a timid chief, outnumbered", (int)CampRaids.price(Temperaments.Temperament.TIMID, 3, true), 3);
		expect(helper, "a hothead", (int)CampRaids.price(Temperaments.Temperament.HOTHEADED, 3, true), -1);
		expect(helper, "a proud chief", (int)CampRaids.price(Temperaments.Temperament.PROUD, 3, false), -1);
		expect(helper, "a proud chief, outnumbered", (int)CampRaids.price(Temperaments.Temperament.PROUD, 3, true), 6);
		expect(helper, "never nothing", (int)CampRaids.price(Temperaments.Temperament.KINDHEARTED, 1, true), 1);
		helper.succeed();
	}

	@GameTest
	public void aCampThatLostACaptiveIsWary(final GameTestHelper helper) {
		// (c1) two days wary, that camp only
		final var server = helper.getLevel().getServer();
		CampWatch.lost(server, 9001);
		if (!CampWatch.wary(server, 9001) || CampWatch.wary(server, 9002) || CampWatch.wary(server, -1)) {
			throw helper.assertionException("camp 9001 lost a captive: wary %s, camp 9002 wary %s", CampWatch.wary(server, 9001), CampWatch.wary(server, 9002));
		}
		helper.succeed();
	}

	@GameTest
	public void aLostRaidSendsFewerAndIsHeldAgainstThem(final GameTestHelper helper) {
		// (a3) half the men for one lost, a quarter for two, never none; the camp holds a grudge against that realm
		expect(helper, "first try", TakenHome.fewer(8, 0), 8);
		expect(helper, "one lost", TakenHome.fewer(8, 1), 4);
		expect(helper, "two lost", TakenHome.fewer(8, 2), 2);
		expect(helper, "many lost", TakenHome.fewer(3, 5), 1);
		expect(helper, "a levy of none", TakenHome.fewer(0, 1), 0);
		final var server = helper.getLevel().getServer();
		CampWatch.grudge(server, 9101, 42);
		expect(helper, "the grudge", CampWatch.grudge(server, 9101), 42);
		expect(helper, "no grudge", CampWatch.grudge(server, 9102), -1);
		// (r4) a raid notice names its camp
		expect(helper, "the notice's camp", RaidNotices.camp("raid.9101"), 9101);
		expect(helper, "not a raid notice", RaidNotices.camp("raid.x"), -1);
		helper.succeed();
	}

	@GameTest
	public void aScoutsCountIsKeptAndShown(final GameTestHelper helper) {
		// (m5) the realm's scout's count goes on the leader's scout reports, in place of any earlier sighting of that camp
		final var server = helper.getLevel().getServer();
		final java.util.UUID owner = java.util.UUID.randomUUID();
		final long now = helper.getLevel().getGameTime();
		ScoutReports.counted(server, owner, "camp_barbarian", 9103, new BlockPos(40, 64, 40), 9, 2, "minecraft:overworld", now);
		ScoutReports.counted(server, owner, "camp_barbarian", 9103, new BlockPos(40, 64, 40), 7, 3, "minecraft:overworld", now);
		final List<ScoutReports.Sighting> seen = ScoutReports.of(server, owner.toString(), now);
		expect(helper, "sightings of the one camp", seen.size(), 1);
		if (!(ScoutReports.label(seen.getFirst()).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t)
			|| !t.getKey().equals("menu.jaymoskingdoms.scout_reports.counted") || !"7".equals(t.getArgs()[1]) || !"3".equals(t.getArgs()[2])) {
			throw helper.assertionException("the count shows as %s", ScoutReports.label(seen.getFirst()));
		}
		helper.succeed();
	}

	@GameTest
	public void whatYouSawIsKept(final GameTestHelper helper) {
		final TakenHome.Taken k = new TakenHome.Taken(7, "Yrskrot", "Tharn the Howler", new BlockPos(10, 64, -20), 1234L, 9,
			Map.of("a", "Ana"), Map.of("b", "Ana"), List.of(), List.of(), List.of(), -1, -1).withTold(3).withHailed(3).withReported(3);
		final var json = TakenHome.Taken.CODEC.encodeStart(JsonOps.INSTANCE, k).getOrThrow();
		final TakenHome.Taken back = TakenHome.Taken.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		if (!back.equals(k)) {
			throw helper.assertionException("kept %s, read back %s", k, back);
		}
		if (!back.withoutKin("b").kin().isEmpty() || back.withTold(3).told().size() != 1) {
			throw helper.assertionException("kin begged or a realm told twice didn't keep right: %s", back);
		}
		helper.succeed();
	}
}
