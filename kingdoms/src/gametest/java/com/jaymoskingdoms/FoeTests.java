package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.money.MoneyItems;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

/**
 * Game tests for foes, rivals, truces, letters to foes, the sides' books and their standings ({@link Foes},
 * {@link Truces}, {@link FoeLetters}, {@link Sides}, {@link SideWars}, {@link Missed}, {@link Questioning}): a grudge
 * turns into a foe at the breaking point of who holds it, survivors become rivals, coin and a letter buy peace, a
 * struck truce is broken, a side without coin hires slowly, and the standings start where the lore puts them.
 */
public final class FoeTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static PeopleLedger.Tie fresh() {
		return PeopleLedger.Tie.fresh(1L, BlockPos.ZERO, "minecraft:overworld");
	}

	@GameTest
	public void aGrudgeTurnsAtTheirBreakingPoint(final GameTestHelper helper) {
		final int spiteful = Foes.breaking(Temperament.SPITEFUL), kind = Foes.breaking(Temperament.KINDHEARTED);
		check(helper, spiteful < kind, "the spiteful turn on you sooner (%s) than the kindhearted (%s)", spiteful, kind);
		PeopleLedger.Tie t = Foes.weighed(fresh(), spiteful - 1, spiteful);
		check(helper, t.step() == 0, "a grudge under the breaking point makes no foe (step %s)", t.step());
		t = Foes.weighed(t, 1, spiteful);
		check(helper, t.step() == Foes.RESENTFUL, "at the breaking point they resent you (step %s)", t.step());
		t = Foes.weighed(t, spiteful, spiteful);
		check(helper, t.step() == Foes.VENGEFUL, "at twice it they want revenge (step %s)", t.step());
		t = Foes.weighed(t, spiteful * 5, spiteful);
		check(helper, t.step() == Foes.MURDEROUS, "it never goes past murderous (step %s)", t.step());
		t = Foes.weighed(t, -1000, spiteful);
		check(helper, t.step() == 0 && t.grudge() == 0, "a grudge paid off is gone (step %s, grudge %s)", t.step(), t.grudge());
		check(helper, Foes.forgiving(Temperament.SPITEFUL) < Foes.forgiving(Temperament.KINDHEARTED), "the spiteful forgive more slowly");
		helper.succeed();
	}

	@GameTest
	public void survivorsBecomeRivals(final GameTestHelper helper) {
		final PeopleLedger.Tie none = fresh();
		check(helper, !Foes.rivalry(none), "someone you've only met is no rival");
		check(helper, Foes.rivalry(none.withCounts(0, 1, 0, 1, 0)), "one who beat you is a rival");
		check(helper, Foes.rivalry(none.withCounts(0, 2, 0, 0, 2)), "one who got away twice is a rival");
		final PeopleLedger.Tie once = none.withCounts(0, 1, 0, 0, 1);
		check(helper, !Foes.rivalry(once), "one escape alone doesn't make a rival");
		check(helper, Foes.rivalry(once.marked(Foes.QUESTIONED)), "one escape after being questioned does");
		check(helper, Foes.rivalry(once.marked(Foes.BROKE_TRUCE)), "one escape after a broken truce does");
		final PeopleLedger.Person p = new PeopleLedger.Person("Test", "", BlockPos.ZERO, "minecraft:overworld", 0, 1L, -1L, java.util.Map.of(), "PROUD", List.of());
		check(helper, Foes.byname(p, none.withCounts(0, 3, 0, 0, 3)).equals("thrice_fled"), "three escapes give the byname for it");
		check(helper, Foes.byname(p, once.marked(Foes.LIMPS)).equals("lame"), "a limp gives its byname");
		check(helper, Foes.byname(p, none).equals("temper.proud"), "with nothing else, their temper names them");
		helper.succeed();
	}

	@GameTest
	public void wrongsMakeAFoeAndCoinAndALetterMakePeace(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		v.setCustomName(Component.literal("Foe Test " + UUID.randomUUID()));
		final PeopleLedger ledger = PeopleLedger.get(server);
		final UUID life = Recollections.life(player);
		check(helper, !Foes.is(v, player), "a stranger is no foe");
		for (final String wrong : List.of(Foes.HOGTIED, Foes.JAILED, Foes.PET_KILLED, Foes.FRIEND_KILLED)) {
			Foes.wronged(v, player, wrong);
		}
		Foes.wronged(v, player, Foes.HOGTIED);
		final int owed = Foes.WEIGH.get(Foes.HOGTIED) + Foes.WEIGH.get(Foes.JAILED) + Foes.WEIGH.get(Foes.PET_KILLED) + Foes.WEIGH.get(Foes.FRIEND_KILLED);
		PeopleLedger.Tie t = PeopleLedger.tie(v, player);
		check(helper, t != null && t.grudge() == owed, "four wrongs weigh %s (the same wrong twice in a day counts once), not %s", owed, t == null ? -1 : t.grudge());
		check(helper, Foes.is(v, player) && Foes.step(v, player) == Foes.step(owed, Foes.breaking(Temperaments.of(v))), "that much makes a foe of anyone");
		// (the letters go by the temper the ledger has for them: a cheerful one, who can be bought and talked round)
		PeopleLedger.Person p = ledger.person(v.getUUID());
		final String name = p.name();
		final int breaking = Foes.breaking(Temperament.CHEERFUL);
		ledger.put(v.getUUID(), new PeopleLedger.Person(name, p.side(), p.home(), p.dim(), p.flags(), p.seen(), p.died(),
			java.util.Map.of(life, Foes.weighed(t.withGrudge(0), owed, breaking)), "CHEERFUL", p.habits()));
		check(helper, FoeLetters.addressed(player, name) != null, "a letter to their name finds them");
		check(helper, !FoeLetters.out(player, "Nobody Of That Name", "peace"), "a letter to a stranger isn't ours to answer");
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(MoneyItems.COPPER_BIT, 40));
		check(helper, FoeLetters.out(player, name, "For your trouble."), "a letter with coin is taken");
		t = ledger.person(v.getUUID()).ties().get(life);
		check(helper, t.grudge() == owed - 40 / FoeLetters.COIN_EACH, "forty bits buy off %s of the grudge (now %s)", 40 / FoeLetters.COIN_EACH, t.grudge());
		check(helper, player.getOffhandItem().isEmpty(), "the coin went with the letter");
		check(helper, FoeLetters.out(player, name, "Let us put this behind us."), "a letter asking peace is taken");
		t = ledger.person(v.getUUID()).ties().get(life);
		check(helper, t.truce() > Deeds.today(server) && Truces.in(v, player), "it's answered with a truce of a few days");
		Truces.struck(helper.getLevel(), v, player);
		t = ledger.person(v.getUUID()).ties().get(life);
		check(helper, t.truce() <= 0L && t.has(Foes.BROKE_TRUCE), "a blow breaks the truce, and they remember that it was you");
		ledger.remove(v.getUUID());
		player.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void theSidesStartWhereTheLorePutsThem(final GameTestHelper helper) {
		final String realm = SideWars.REALM + "1", orcs = Tribes.ORC + "@0,0", goblins = Tribes.GOBLIN + "@0,0", illagers = "illager@0,0",
			barbarians = "barbarian@0,0", pirates = "pirate@0,0";
		final List<String> all = List.of(realm, goblins, orcs, barbarians, illagers, pirates, SideWars.HOLLOW, SideWars.UNLIT);
		for (final String a : all) {
			for (final String b : all) {
				check(helper, SideWars.start(a, b) == SideWars.start(b, a), "%s and %s stand the same either way round", a, b);
				if (!a.equals(b) && (a.equals(SideWars.HOLLOW) || b.equals(SideWars.HOLLOW)) && !a.equals(SideWars.UNLIT) && !b.equals(SideWars.UNLIT)) {
					check(helper, SideWars.word(SideWars.start(a, b)).equals("feud"), "the Hollow is at blood feud with the living (%s, %s)", a, b);
				}
			}
		}
		check(helper, SideWars.word(SideWars.start(goblins, barbarians)).equals("easy"), "goblins and barbarians start easy with each other");
		check(helper, SideWars.word(SideWars.start(orcs, illagers)).equals("bitter"), "orcs and illagers start bitter");
		check(helper, SideWars.word(SideWars.start(SideWars.HOLLOW, SideWars.UNLIT)).equals("easy"), "the Unlit are easy with the Hollow");
		final Sides s = Sides.blank();
		final int start = SideWars.start(orcs, goblins);
		SideWars.shift(s, orcs, goblins, SideWars.FOUGHT);
		check(helper, SideWars.standing(null, s, goblins, orcs) == start + SideWars.FOUGHT, "a clash sours them by %s", -SideWars.FOUGHT);
		SideWars.shift(s, goblins, orcs, -SideWars.FOUGHT);
		check(helper, s.standings.isEmpty(), "back where they started, nothing is kept");
		SideWars.shift(s, orcs, goblins, -500);
		check(helper, SideWars.standing(null, s, orcs, goblins) == -100, "a standing never goes past a blood feud");
		SideWars.shift(s, realm, SideWars.REALM + "2", -30);
		check(helper, s.standings.size() == 1, "two realms' standing is their own affair (Relations), never kept here");
		helper.succeed();
	}

	@GameTest
	public void aSidesBookSavesAndAnEmptyStrongboxHiresSlowly(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final String orcs = Tribes.ORC + "@900,900";
		final Sides s = Sides.blank();
		final Sides.Book b = s.book(orcs);
		b.coin = 123;
		b.stores = 7;
		b.coinCamp = 4;
		b.storeAt = new BlockPos(10, 64, -20);
		b.grudge.put(UUID.randomUUID(), 9);
		SideWars.shift(s, orcs, SideWars.HOLLOW, 12);
		final Codec<Sides> codec = Sides.codec();
		final Sides back = codec.parse(NbtOps.INSTANCE, codec.encodeStart(NbtOps.INSTANCE, s).getOrThrow()).getOrThrow();
		final Sides.Book again = back.books.get(orcs);
		check(helper, again != null && again.coin == 123 && again.stores == 7 && again.coinCamp == 4 && new BlockPos(10, 64, -20).equals(again.storeAt)
			&& again.coinAt == null && again.grudge.size() == 1, "a side's book loads back as it was saved");
		check(helper, back.standings.equals(s.standings), "and so do the standings");
		// (the world's own book: a strongbox that can pay takes on a captain at once; an empty one, one day in three)
		final Sides live = Sides.get(server);
		final Sides.Book book = live.book(orcs);
		book.coin = Sides.HIRE;
		check(helper, Sides.hires(server, orcs) && book.coin == 0, "hiring a captain costs %s coin (left %s)", Sides.HIRE, book.coin);
		check(helper, Sides.hires(server, orcs) == (Deeds.today(server) % 3L == 0L), "with an empty strongbox they hire one day in three");
		book.stores = Sides.SHORT - 1;
		check(helper, Sides.shortOf(server, orcs), "a side low on stores is short");
		book.stores = Sides.STORES_MOST;
		book.beaten = Deeds.today(server) + 1L;
		check(helper, Sides.shortOf(server, orcs), "and so is one beaten in the field these last days");
		book.beaten = -1L;
		check(helper, !Sides.shortOf(server, orcs), "a fed, unbeaten side is not");
		live.books.remove(orcs);
		helper.succeed();
	}

	@GameTest
	public void fearFoldsACowardFirstAndTheNewsSheetHasWhatYouMissed(final GameTestHelper helper) {
		final int timid = Questioning.FOLDS.get(Temperament.TIMID);
		for (final Temperament t : Temperament.values()) {
			check(helper, Questioning.FOLDS.containsKey(t), "%s has a fear they fold at", t);
			check(helper, Questioning.FOLDS.get(t) >= timid, "nobody folds sooner than the timid (%s)", t);
		}
		check(helper, Questioning.FEAR_TIMID >= timid, "a coward held down is already afraid enough to talk");
		check(helper, Questioning.FEAR_HELD + Questioning.FEAR_THREAT < Questioning.FOLDS.get(Temperament.PROUD), "one threat doesn't fold the proud");
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final PeopleLedger ledger = PeopleLedger.get(server);
		final long today = Deeds.today(server);
		final String lost = "Test Side " + UUID.randomUUID();
		ledger.news(today, null, lost, "sacked", "Another Side");
		ledger.news(today, UUID.randomUUID(), "A Stranger", "died", "");
		final List<Component> lines = Missed.lines(server, player, today);
		check(helper, lines.stream().anyMatch(c -> c.getString().contains(lost)), "the sheet has the war that ended while you were away");
		check(helper, lines.stream().noneMatch(c -> c.getString().contains("A Stranger")), "and nothing about people you never dealt with");
		check(helper, Missed.lines(server, player, today + 1L).isEmpty(), "nothing older than when you left is on it");
		player.discard();
		helper.succeed();
	}
}
