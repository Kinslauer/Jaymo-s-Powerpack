package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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

	private static Faction kingdomWithTemper(final MinecraftServer server, final String name, final BlockPos seat, final Tempers.Temper wanted) {
		final Faction base = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, net.minecraft.world.item.DyeColor.RED, seat, java.util.List.of());
		for (long i = 1; i < 5000; i++) {
			final java.util.UUID leader = new java.util.UUID(i * 31L, i * 97L + name.hashCode());
			final Faction f = base.withLeader(java.util.Optional.of(leader));
			if (Tempers.of(f) == wanted) {
				Factions.put(server, f);
				return f;
			}
		}
		throw new IllegalStateException("No UUID found for temper " + wanted);
	}

	/** Emergency sitting & vote: does not touch the 30-day Council schedule, and a player can lose the vote. */
	@GameTest
	public void rulersVoteWithoutTouchingTheUsualCouncil(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerLevel over = server.overworld();
		final java.util.List<Faction> hadFactions = over.getAttached(Factions.ALL);
		final Council.State hadCouncil = over.getAttached(Council.STATE);
		final SkyCouncil.State hadSky = over.getAttached(SkyCouncil.STATE);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		try {
			final BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
			final Faction tyrant1 = kingdomWithTemper(server, "Ironhold", at, Tempers.Temper.TYRANT);
			final Faction tyrant2 = kingdomWithTemper(server, "Dreadwall", at.offset(8, 0, 0), Tempers.Temper.PARANOID);
			final Faction noble = kingdomWithTemper(server, "Fairvale", at.offset(16, 0, 0), Tempers.Temper.NOBLE);
			check(helper, SkyCouncil.leansBreak(tyrant1, true) && SkyCouncil.leansBreak(tyrant2, true) && !SkyCouncil.leansBreak(noble, true),
				"hard rulers should lean break and noble rulers should lean push on a living world");
			check(helper, SkyCouncil.leansBreak(noble, false), "every ruler should lean break on a dead world");

			final boolean regularBefore = Council.regularSitting(server);
			final Council.State councilBefore = Council.state(server);
			SkyCouncil.set(server, new SkyCouncil.State(true, SkyCouncil.NONE, 0, 0, java.util.List.of(), -1, 0L, false, false, -1, -1L));
			check(helper, SkyCouncil.sitting(server) && Council.sitting(server), "emergency sitting should open the hall");
			check(helper, Council.regularSitting(server) == regularBefore && Council.state(server).equals(councilBefore),
				"emergency sitting must not alter the 30-day Council state");

			// player speaks for pushing, with poor reputation against two staunch tyrants -> loses the vote
			Reputation.change(player, tyrant1, -200);
			Reputation.change(player, tyrant2, -200);
			final SkyCouncil.Tally tally = SkyCouncil.tally(server, java.util.List.of(tyrant1, tyrant2, noble), player, false, true, net.minecraft.util.RandomSource.create(9L));
			check(helper, tally.verdict() == SkyCouncil.BREAK && tally.forBreak() > tally.forPush(),
				"player should be able to lose the vote against hard rulers, got %s", tally);
		} finally {
			player.discard();
			if (hadFactions == null) over.removeAttached(Factions.ALL); else over.setAttached(Factions.ALL, hadFactions);
			if (hadCouncil == null) over.removeAttached(Council.STATE); else over.setAttached(Council.STATE, hadCouncil);
			if (hadSky == null) over.removeAttached(SkyCouncil.STATE); else over.setAttached(SkyCouncil.STATE, hadSky);
		}
		helper.succeed();
	}

	/** Hard ruler warns before breaking a living world, can be talked down, and other realms turn on them if they go through with it. */
	@GameTest
	public void aHardRulerWarnsBeforeBreakingAndRealmsTurnOnThem(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerLevel over = server.overworld();
		final java.util.List<Faction> hadFactions = over.getAttached(Factions.ALL);
		final SkyCouncil.State hadSky = over.getAttached(SkyCouncil.STATE);
		final Treaties.Book hadTreaties = over.getAttached(Treaties.TREATIES);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager rulerMob = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		try {
			final BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
			final Faction tyrant = kingdomWithTemper(server, "Redspire", at, Tempers.Temper.TYRANT);
			final Faction ally = kingdomWithTemper(server, "Sunreach", at.offset(12, 0, 0), Tempers.Temper.NOBLE);
			final Faction neutral = kingdomWithTemper(server, "Oakhaven", at.offset(24, 0, 0), Tempers.Temper.REVELER);
			Relations.set(server, tyrant.id(), ally.id(), Relation.ALLIED);
			Treaties.sign(server, tyrant, ally, Treaties.Kind.AID, tyrant.id());
			check(helper, Treaties.any(server, tyrant, ally), "treaty should be signed first");

			final Faction picked = SkyCouncil.hardRuler(server);
			check(helper, picked != null && picked.id() == tyrant.id(), "hardRuler should pick the tyrant, picked %s", picked);

			final SkyCouncil.State armed = SkyCouncil.armButton(server, level, SkyCouncil.State.QUIET, tyrant);
			check(helper, SkyCouncil.arming(server, tyrant) && armed.buttonAt() == level.getGameTime() + SkyCouncil.BUTTON_DELAY,
				"button should arm with a warning delay, got %s", armed);

			// confronting with good standing makes them stand down
			Reputation.change(player, tyrant, 50);
			SkyCouncil.confront(player, rulerMob, tyrant);
			check(helper, !SkyCouncil.arming(server, tyrant) && SkyCouncil.state(server).buttonStopped(),
				"confronting the ruler should make them stand down");

			// if they go through with it, other realms tear up treaties, turn rival, and raise tension
			SkyCouncil.turnOn(server, tyrant);
			check(helper, !Treaties.any(server, tyrant, ally), "treaties with the culprit should be torn up");
			check(helper, Relations.between(server, ally.id(), tyrant.id()) == Relation.RIVAL && Relations.between(server, neutral.id(), tyrant.id()) == Relation.RIVAL,
				"other realms should turn rival against the culprit");
			check(helper, GreatWars.tension(server, ally.id(), tyrant.id()) >= SkyCouncil.BUTTON_TENSION,
				"tension toward the culprit should jump, is %s", GreatWars.tension(server, ally.id(), tyrant.id()));
		} finally {
			player.discard();
			rulerMob.discard();
			if (hadFactions == null) over.removeAttached(Factions.ALL); else over.setAttached(Factions.ALL, hadFactions);
			if (hadSky == null) over.removeAttached(SkyCouncil.STATE); else over.setAttached(SkyCouncil.STATE, hadSky);
			if (hadTreaties == null) over.removeAttached(Treaties.TREATIES); else over.setAttached(Treaties.TREATIES, hadTreaties);
		}
		helper.succeed();
	}

	/** After a vote, an adviser forgets the sitting; finding the caster and bringing a Soul Lantern restores their memory. */
	@GameTest
	public void theAdviserWhoSaidNoIsMadeToForgetAndRestored(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerLevel over = server.overworld();
		final java.util.List<Faction> hadFactions = over.getAttached(Factions.ALL);
		final ForgottenAdviser.Case hadCase = over.getAttached(ForgottenAdviser.STATE);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager ruler = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(2, 1, 2));
		final Villager wizard = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 2));
		final Villager adviser = (Villager)helper.spawn(EntitiesMCA.FEMALE_VILLAGER, new BlockPos(3, 1, 4));
		try {
			wizard.setVillagerData(wizard.getVillagerData().withProfession(wizard.registryAccess(),
				net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.WIZARD).orElseThrow()));
			// (a court is looked for as far as the tests standing next to this one, whose jobless villagers might be picked: a librarian goes first)
			adviser.setVillagerData(adviser.getVillagerData().withProfession(adviser.registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.LIBRARIAN));
			final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
			final Faction realm = Faction.create(Factions.nextId(server), FactionType.KINGDOM, "Greystone", net.minecraft.world.item.DyeColor.BLUE, seat, java.util.List.of())
				.withLeader(java.util.Optional.of(ruler.getUUID()));
			Factions.put(server, realm);
			ForgottenAdviser.set(server, ForgottenAdviser.Case.EMPTY);

			check(helper, ForgottenAdviser.afterVote(server, java.util.List.of(realm), true, true), "a case should open after a living-world vote");
			final ForgottenAdviser.Case opened = ForgottenAdviser.state(server);
			check(helper, opened.stage().equals(ForgottenAdviser.OPEN) && opened.adviser().equals(adviser.getStringUUID()) && opened.caster().equals(wizard.getStringUUID()),
				"adviser and court wizard should be bound, got %s", opened);

			ForgottenAdviser.speakAdviser(player, adviser);
			check(helper, ForgottenAdviser.state(server).stage().equals(ForgottenAdviser.SPOKEN), "talking to the adviser should advance to spoken");

			ForgottenAdviser.confrontCaster(player, wizard, realm);
			check(helper, ForgottenAdviser.state(server).stage().equals(ForgottenAdviser.FOUND) && !ForgottenAdviser.state(server).hasWord(),
				"confronting the caster should reveal who did it");
			check(helper, !ForgottenAdviser.restore(player, adviser, realm), "cannot restore without the counter-word or a Soul Lantern");

			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SOUL_LANTERN));
			final int trustBefore = Recollections.bearingOf(adviser, player).trust();
			check(helper, ForgottenAdviser.restore(player, adviser, realm), "a Soul Lantern should restore the adviser's memory");
			check(helper, ForgottenAdviser.state(server).stage().equals(ForgottenAdviser.RESTORED), "case should be marked restored");
			check(helper, Recollections.bearingOf(adviser, player).trust() > trustBefore, "adviser should trust the player more after restoration");
		} finally {
			player.discard();
			ruler.discard();
			wizard.discard();
			adviser.discard();
			if (hadFactions == null) over.removeAttached(Factions.ALL); else over.setAttached(Factions.ALL, hadFactions);
			if (hadCase == null) over.removeAttached(ForgottenAdviser.STATE); else over.setAttached(ForgottenAdviser.STATE, hadCase);
		}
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
