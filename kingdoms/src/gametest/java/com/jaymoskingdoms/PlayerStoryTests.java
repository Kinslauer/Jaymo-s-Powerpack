package com.jaymoskingdoms;

import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Game tests for the player's story ({@link PlayerStory}) and the one limit on remarks ({@link Mentions}): who knows what,
 * when word gets there, one chapter for the same thing done twice, and nobody remarking again straight away.
 */
public final class PlayerStoryTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static PlayerStory.Chapter raid(final ServerLevel level, final String town, final BlockPos at, final long ago) {
		return new PlayerStory.Chapter("raid", "", town, at, level.dimension().identifier().toString(), level.getGameTime() - ago, -1L);
	}

	@GameTest
	public void wordTakesTimeAndLosesYourName(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		final BlockPos here = v.blockPosition();
		check(helper, PlayerStory.travel(100.0, true) == PlayerStory.SOONEST, "word takes a day at the least");
		check(helper, PlayerStory.travel(3000.0, true) == 5L * PlayerStory.DAY, "3000 blocks is five days off");
		check(helper, PlayerStory.travel(3000.0, false) == 10L * PlayerStory.DAY, "and twice that off a realm's land");
		check(helper, PlayerStory.knows(level, player, v, raid(level, "A", here, 0L)) == PlayerStory.Step.THERE, "who was there knows at once");
		check(helper, PlayerStory.knows(level, player, v, raid(level, "A", here.offset(600, 0, 0), 0L)) == null, "a town off, nobody knows yet");
		final long month = 30L * PlayerStory.DAY;
		check(helper, PlayerStory.knows(level, player, v, raid(level, "A", here.offset(600, 0, 0), month)) == PlayerStory.Step.HEARD,
			"in time they know, with a name");
		check(helper, PlayerStory.knows(level, player, v, raid(level, "A", here.offset(3000, 0, 0), month)) == PlayerStory.Step.FAR,
			"far off, without one");
		final PlayerStory.Chapter old = new PlayerStory.Chapter("pit", "", "", here, level.dimension().identifier().toString(),
			level.getGameTime() - month, -1L);
		check(helper, PlayerStory.knows(level, player, v, old) == null, "a pit fight is forgotten in a month");
		player.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void theSameThingTwiceIsOneChapter(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final BlockPos at = player.blockPosition();
		PlayerStory.write(player, raid(level, "A", at, 100L));
		PlayerStory.said(player, PlayerStory.of(player).get(0), level.getGameTime());
		PlayerStory.write(player, raid(level, "A", at, 0L));
		check(helper, PlayerStory.of(player).size() == 1, "two raids on one town are one chapter, not %s", PlayerStory.of(player).size());
		check(helper, PlayerStory.of(player).get(0).said() >= 0L, "and it isn't news a second time the same week");
		for (int n = 0; n < PlayerStory.MOST + 10; n++) {
			PlayerStory.write(player, new PlayerStory.Chapter("rescue", "", "T" + n, at, "minecraft:overworld", level.getGameTime(), -1L));
		}
		check(helper, PlayerStory.of(player).size() == PlayerStory.MOST, "a story holds %s chapters at most", PlayerStory.MOST);
		check(helper, PlayerStory.of(player).stream().anyMatch(c -> c.kind().equals("raid")), "a town saved outlasts the rest");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void oneRemarkThenQuiet(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		final Component words = Component.translatable("speech.jaymoskingdoms.stench.0");
		final long now = level.getGameTime();
		check(helper, Mentions.due(player, now), "nobody has remarked yet");
		check(helper, !Mentions.again(player, words), "nor said this");
		Mentions.made(level, v, player, words);
		check(helper, !Mentions.due(player, now) && !Mentions.may(level, v, player), "one remark, and it's quiet");
		check(helper, Mentions.due(player, now + Mentions.CALM), "until five minutes are up");
		check(helper, Mentions.again(player, words), "and the same words wait a day");
		player.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void twoStoriesToTwoPeople(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager a = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(2, 1, 2));
		final Villager b = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 2));
		check(helper, !OwnWord.canTell(player, a), "no start, nothing to tell");
		// (it started a long way off, just now: nobody here knows)
		PlayerStory.write(player, new PlayerStory.Chapter("start", "captive", "", a.blockPosition().offset(5000, 0, 0),
			level.dimension().identifier().toString(), level.getGameTime(), -1L));
		check(helper, OwnWord.canTell(player, a), "now there is");
		check(helper, OwnWord.answers(player, a).size() == 4 && OwnWord.answers(player, a).equals(OwnWord.answers(player, a)), "four answers, the same each time");
		OwnWord.told(player, a, "fisherfolk");
		check(helper, !OwnWord.canTell(player, a) && !OwnWord.hasWord(a, player), "told once, and nothing's wrong yet");
		OwnWord.told(player, b, "merchants");
		check(helper, OwnWord.hasWord(a, player), "two stories, and they're stood together");
		check(helper, OwnWord.speak(level, player, a), "so one of them says so");
		check(helper, !OwnWord.hasWord(a, player) && !OwnWord.hasWord(b, player), "once");
		player.discard();
		a.discard();
		b.discard();
		helper.succeed();
	}

	@GameTest
	public void aStartIsHeardThenFades(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		final BlockPos here = v.blockPosition();
		final String world = level.dimension().identifier().toString();
		final long now = level.getGameTime();
		final PlayerStory.Chapter tenDays = new PlayerStory.Chapter("start", "banished", "", here.offset(800, 0, 0), world, now - 10L * PlayerStory.DAY, -1L);
		check(helper, PlayerStory.knows(level, player, v, tenDays) == PlayerStory.Step.HEARD, "ten days on, a town over has heard");
		check(helper, PlayerStory.wordings(level, player, v, tenDays, PlayerStory.Step.HEARD).size() == 2, "two ways to say it");
		check(helper, PlayerStory.wordings(level, player, v, tenDays.withOne("Marta"), PlayerStory.Step.HEARD).size() == 5, "three more if there were two of you");
		final PlayerStory.Chapter month = new PlayerStory.Chapter("start", "banished", "", here.offset(800, 0, 0), world, now - 30L * PlayerStory.DAY, -1L);
		check(helper, PlayerStory.knows(level, player, v, month) == null, "a month on, a stranger has forgotten");
		player.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void goldHandsGetWordsOnce(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		player.snapTo(v.getX() + 2.0, v.getY(), v.getZ(), 0.0F, 0.0F);
		player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(0, 0));
		check(helper, SolmeriKin.remark(player, v).isEmpty(), "he has seen nothing yet");
		SolmeriKin.seen(player);
		check(helper, SolmeriKin.minds(v, player) > 0, "he saw it");
		check(helper, SolmeriKin.remark(player, v).size() == SolmeriKin.GOLD_LINES, "and has something to say");
		SolmeriKin.spoke(player, v);
		check(helper, SolmeriKin.remark(player, v).isEmpty(), "once");
		player.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void onlyLinesThatAreSo(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		check(helper, "hold_stranger".equals(PassingLines.wording(player, v, "hold_stranger")), "a stranger is a stranger");
		check(helper, "nobody_saw".equals(PassingLines.wording(player, v, "still_hero")), "no hero yet");
		check(helper, PassingLines.wording(player, v, "horse_wit") == null, "nothing foolish done");
		check(helper, PassingLines.wording(player, v, "mirror") == null, "nobody else's face");
		PlayerStory.write(player, raid(level, "A", v.blockPosition(), 0L));
		check(helper, "hold_known".equals(PassingLines.wording(player, v, "hold_stranger")), "they've heard of you now");
		check(helper, "still_hero".equals(PassingLines.wording(player, v, "still_hero")), "and what you did");
		check(helper, PassingLines.sawFight(player, v), "they were there");
		PassingLines.said(player, v, "stranger_day");
		check(helper, "fly_again".equals(PassingLines.wording(player, v, "stranger_day")), "a second flight is no surprise");
		check(helper, PassingLines.stock(level, v, player, null, null).stream().noneMatch(t -> t.line().getString().contains("caravan")),
			"no caravan talk from someone with no town");
		player.discard();
		v.discard();
		helper.succeed();
	}

	/** A falling world's champion has the name and face of somebody at home, and is nobody's townsfolk. */
	@GameTest
	public void somebodyUpThereHasTheirFace(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		player.snapTo(v.getX(), v.getY(), v.getZ());
		final net.minecraft.nbt.CompoundTag one = FallingFolk.townsfolk(player).stream().filter(t -> t.getStringOr("id", "").equals(v.getStringUUID())).findFirst().orElse(null);
		check(helper, one != null && one.getStringOr("name", "").equals(v.getName().getString()), "somebody standing by you should be seen");
		final net.minecraft.world.entity.LivingEntity other = FallingFolk.champion(helper.getLevel(), v.position().add(1.0, 0.0, 0.0), 0.0F, false, one.getStringOr("name", ""), one.getCompoundOrEmpty("look"));
		check(helper, other != null && other.getName().getString().equals(v.getName().getString()), "the other one should have their name");
		final net.minecraft.nbt.CompoundTag theirs = ZFighterFolk.look(v), face = ZFighterFolk.look(other);
		check(helper, theirs.get("genes").equals(face.get("genes")) && theirs.getStringOr("hair", "").equals(face.getStringOr("hair", "-")), "and their face");
		check(helper, ZFighterFolk.is(other) && FallingFolk.townsfolk(player).stream().noneMatch(t -> t.getStringOr("id", "").equals(other.getStringUUID())), "and be nobody's townsfolk");
		check(helper, !SkyDoubles.met(player, v) && SkyDoubles.hearts("killed") < SkyDoubles.hearts("gone") && SkyDoubles.hearts("together") > 0, "there's nothing to tell them till you've met");
		player.discard();
		v.discard();
		other.discard();
		helper.succeed();
	}

	@GameTest
	public void whatYouSaidOfTheSkyIsRemembered(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		check(helper, SkyTalk.stand(v) == SkyTalk.stand(v), "they're of one mind about it");
		check(helper, !SkyTalk.about(v) && !SkyTalk.hasWord(v, player), "nothing's falling, so there's nothing to say");
		SkyTalk.meant(player, v, "unsure");
		check(helper, !Recollections.bearingOf(v, player).talks().containsKey(SkyTalk.MEANT_BREAK), "not knowing isn't a promise");
		SkyTalk.meant(player, v, "break");
		SkyTalk.meant(player, v, "spare");
		check(helper, Recollections.bearingOf(v, player).talks().containsKey(SkyTalk.MEANT_SPARE)
			&& !Recollections.bearingOf(v, player).talks().containsKey(SkyTalk.MEANT_BREAK), "the last thing said is what counts");
		check(helper, SkyTalk.verdict("broken", false, true, SkyTalk.Stand.WORK).equals("betrayed"), "you said you'd spare them");
		check(helper, SkyTalk.verdict("pushed", false, true, SkyTalk.Stand.WORK).equals("kept"), "and if you do, you kept your word");
		check(helper, SkyTalk.verdict("pushed", true, false, SkyTalk.Stand.BREAK).equals("better"), "better than you said");
		check(helper, SkyTalk.verdict("broken", false, false, SkyTalk.Stand.SPARE).equals("horror"), "a kind soul is horrified");
		check(helper, SkyTalk.verdict("dead", false, true, SkyTalk.Stand.SPARE).equals("dead"), "nobody mourns a dead world");
		v.setAttached(Faiths.FAITH, Patron.DEEP_MOTHER.key);
		check(helper, SkyTalk.patrons(Faiths.of(v)).equals("patrons.deep_mother") && SkyTalk.patrons(null).equals("patrons.none"),
			"the man in the hood is told of by the teller's own faith");
		player.discard();
		v.discard();
		helper.succeed();
	}

	/** The last day's bells: twelve strokes as it begins, one fewer every two hours, and one at the last. */
	@GameTest
	public void bellsCountTheLastDayDown(final GameTestHelper helper) {
		check(helper, SkyBells.strokes(24000) == SkyBells.MOST, "the last day should begin with twelve, not " + SkyBells.strokes(24000));
		int was = SkyBells.MOST + 1;
		for (int left = 24000; left > 0; left -= SkyBells.APART) {
			check(helper, SkyBells.strokes(left) == was - 1, "with " + left + " to go it should be one fewer than " + was);
			was = SkyBells.strokes(left);
		}
		check(helper, was == 1 && SkyBells.strokes(1) == 1, "the last should be one stroke");
		helper.succeed();
	}

	/** All five portal ruins are tagged for the shard trail, and {@code GatekeeperGate#nearest} finds a live Gatekeeper or scouts without throwing. */
	@GameTest
	public void aGatekeeperGateCanBeFoundForTheShard(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final var tagged = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
			.get(com.jaymoskingdoms.starlight.boss.GatekeeperGate.PORTAL_RUINS).orElse(null);
		check(helper, tagged != null && tagged.size() == 5, "all five portal ruins should be in the portal_ruins tag, found %s", tagged == null ? 0 : tagged.size());
		final var gk = helper.spawn(com.jaymoskingdoms.starlight.boss.StarlightBosses.THE_GATEKEEPER, new BlockPos(3, 1, 3));
		try {
			final BlockPos found = com.jaymoskingdoms.starlight.boss.GatekeeperGate.nearest(level, gk.blockPosition().offset(12, 0, -8));
			check(helper, found != null && found.equals(gk.blockPosition()), "nearest should return the live Gatekeeper's position, got %s vs %s", found, gk.blockPosition());
		} finally {
			gk.discard();
		}
		// With no live Gatekeeper nearby, Scout lookup must run cleanly on the server thread without throwing
		com.jaymoskingdoms.starlight.boss.GatekeeperGate.nearest(level, helper.absolutePos(new BlockPos(3, 1, 3)));
		helper.succeed();
	}
}
