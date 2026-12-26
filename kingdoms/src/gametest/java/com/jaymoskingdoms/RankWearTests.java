package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

/** Who is dressed in Epic Knights' and theblackchimera's sets ({@link RankWear}, {@link BlossomClans}, {@link TownWear}), with the pack's Epic Knights loaded. */
public final class RankWearTests {
	private static final int[] RANKS = {GuardKit.MIL, GuardKit.SOL, GuardKit.KN, GuardKit.VET, GuardKit.LEAD};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static String path(final ItemStack stack) {
		return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static GuardKit.Ctx ctx(final ServerLevel level, final Faction f, final int who, final Climate land, final int kind, final GreatWars.Creed creed,
		final boolean rich, final int lean, final String people, final long hash, final long mob) {
		return new GuardKit.Ctx(level, f, who, land, kind, false, false, creed, rich, 0xB02E26, hash, 0, null, "", lean, false, mob, false, people, rich);
	}

	private static String first(final List<GuardKit.Option> options) {
		return options.isEmpty() ? "" : path(options.getFirst().stack());
	}

	/** Every rank in every land, creed and kind of realm finds its pieces by name, and what is worn together goes in different places. */
	@GameTest
	public void everyRankIsDressed(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		check(helper, KnightsCompat.loaded(), "Epic Knights isn't loaded");
		final Set<String> worn = new HashSet<>();
		for (final DyeColor colour : DyeColor.values()) {
			// (a realm's crest comes of its id: some of these bear a dragon or an eagle)
			final Faction f = Faction.create(90_000 + colour.ordinal(), FactionType.KINGDOM, "Harness", colour, helper.absolutePos(net.minecraft.core.BlockPos.ZERO), List.of());
			for (final Climate land : Climate.values()) {
				for (final GreatWars.Creed creed : GreatWars.Creed.values()) {
					for (final int kind : new int[] {GuardKit.KINGDOM, GuardKit.FIEF}) {
						for (final int who : RANKS) {
							for (int mob = 0; mob < 6; mob++) {
								final GuardKit.Ctx c = ctx(level, f, who, land, kind, creed, (mob & 1) == 0, mob % 3, "", (colour.ordinal() * 31L + mob) << 13, mob * 7919L);
								for (int i = 0; i < 4; i++) {
									GuardKit.armour(c, i, ItemStack.EMPTY).forEach(o -> worn.add(path(o.stack())));
								}
								for (final Harness.Slot slot : Harness.Slot.values()) {
									GuardKit.harness(c, slot).forEach(o -> worn.add(path(o.stack())));
								}
							}
						}
					}
				}
			}
		}
		check(helper, RankWear.MISSING.isEmpty(), "no item for %s", RankWear.MISSING);
		final List<String> want = new ArrayList<>(List.of("gambeson_chestplate", "brigandine_chestplate", "chainmail_chestplate", "platemail_chestplate",
			"xivcenturyknight_chestplate", "xiii_century_knight_armour", "greenwich_armour", "mountain_pattern_armour", "enclosed_helm", "closed_helm",
			"barrel_greathelm", "milanese_barbute", "surcoat_cross_crusader", "surcoat_cross_hospitaller", "scale_shirt", "mail_hauberk", "brigandine_coat",
			"splinted_greaves", "pauldrons", "schynbald", "bevor", "kettle_sallet", "spired_helm", "flat_top_helm", "muscle_cuirass"));
		want.addAll(RankWear.ROYAL_HELMS);
		RankWear.THEMES.values().forEach(theme -> List.of(theme).forEach(set -> want.add(set[1])));
		want.removeAll(worn);
		check(helper, want.isEmpty(), "nobody is ever issued %s", want);
		helper.succeed();
	}

	/** A captain's plate is his creed's in the cold, mild and hot lands alike, lighter in the heat; the harness his plate covers stays off. */
	@GameTest
	public void creedsKeepTheirThemeInEveryLand(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = Faction.create(90_100, FactionType.KINGDOM, "Theme", DyeColor.BLUE, helper.absolutePos(net.minecraft.core.BlockPos.ZERO), List.of());
		for (final GreatWars.Creed creed : GreatWars.Creed.values()) {
			for (final Climate land : List.of(Climate.SNOWY, Climate.PLAINS, Climate.DESERT)) {
				final GuardKit.Ctx c = ctx(level, f, GuardKit.LEAD, land, GuardKit.KINGDOM, creed, false, 0, "", 5L << 13, 77L);
				final int weather = land == Climate.SNOWY ? 0 : land == Climate.PLAINS ? 1 : 2;
				final String[] set = RankWear.THEMES.get(creed)[weather];
				check(helper, RankWear.ROYAL_HELMS.contains(first(GuardKit.armour(c, 0, ItemStack.EMPTY))), "a kingdom's captain should have a royal helm, not %s",
					first(GuardKit.armour(c, 0, ItemStack.EMPTY)));
				for (int i = 1; i < 4; i++) {
					final String is = first(GuardKit.armour(c, i, ItemStack.EMPTY));
					check(helper, is.equals(set[i]), "%s's captain in %s wears %s, not %s", creed, land, is, set[i]);
				}
				final ItemStack chest = KnightsCompat.stack(set[1]), legs = KnightsCompat.stack(set[2]), feet = KnightsCompat.stack(set[3]);
				check(helper, RankWear.covers(chest, legs, feet, Harness.Slot.SHOULDERS), "spaulders over %s", set[1]);
				check(helper, RankWear.covers(chest, legs, feet, Harness.Slot.SHINS) == !set[2].equals("chainmail_leggings"), "greaves with %s", set[2]);
			}
		}
		check(helper, !RankWear.covers(new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE), ItemStack.EMPTY, ItemStack.EMPTY, Harness.Slot.SHOULDERS),
			"iron plate still takes spaulders");
		helper.succeed();
	}

	/** The five peoples' towns each arm in their own, soldier and levy, and rulers have a whole new set to choose. */
	@GameTest
	public void peoplesAndRulers(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = Faction.create(90_200, FactionType.VILLAGE, "Peoples", DyeColor.GREEN, helper.absolutePos(net.minecraft.core.BlockPos.ZERO), List.of());
		final Set<String> chests = new HashSet<>();
		for (final String people : List.of("stoneborn", "sylvan", "warriorborn", "frostborn", "emberborn")) {
			boolean known = false;
			for (final Heritage.Kind kind : Heritage.Kind.values()) {
				known |= kind.key().equals(people);
			}
			check(helper, known, "no people called %s", people);
			for (final int who : new int[] {GuardKit.MIL, GuardKit.SOL, GuardKit.ARCH}) {
				final GuardKit.Ctx c = ctx(level, f, who, Climate.PLAINS, GuardKit.HAVEN, null, false, 0, people, 3L << 13, 5L);
				for (int i = 0; i < 4; i++) {
					check(helper, !first(GuardKit.armour(c, i, ItemStack.EMPTY)).isEmpty(), "%s has nothing for slot %s", people, i);
				}
				chests.add(people + " " + first(GuardKit.armour(c, 1, ItemStack.EMPTY)));
				for (final Harness.Slot slot : Harness.Slot.values()) {
					GuardKit.harness(c, slot);
				}
			}
		}
		check(helper, RankWear.MISSING.isEmpty(), "no item for %s", RankWear.MISSING);
		check(helper, chests.containsAll(Set.of("stoneborn kastenbrust", "sylvan hide_armor", "warriorborn laced_lamellar", "frostborn fur_lined_cuirass",
			"emberborn plate_cuirass")), "the peoples' chests: %s", chests);
		final Villager king = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
		final List<ItemStack> set = RankWear.ruler(level, king, f);
		check(helper, set.size() == 4 && path(set.getFirst()).equals("armet"), "a king's new set: %s", set);
		for (final String piece : List.of("grand_bascinet", "ceremonial_chestplate", "ceremonial_boots", "maximilian_chestplate", "maximilian_leggings", "maximilian_boots")) {
			check(helper, !KnightsCompat.stack(piece).isEmpty(), "no %s for a lord", piece);
		}
		king.discard();
		helper.succeed();
	}

	/** Every clan rank's pieces exist; a captain is in his clan's coat, and a sword master behind a mask. */
	@GameTest
	public void clanRanks(final GameTestHelper helper) {
		for (final BlossomClans.Clan clan : BlossomClans.Clan.values()) {
			for (final BlossomClans.Rank rank : BlossomClans.Rank.values()) {
				for (int h = 0; h < 4; h++) {
					final int hash = h << 9 | h << 6;
					for (int i = 0; i < 3; i++) {
						check(helper, !BlossomClans.wear(clan, rank, i, hash, true).isEmpty(), "%s %s has no piece %s", clan, rank, i);
					}
					check(helper, BlossomClans.wear(clan, rank, 3, hash, true).isEmpty() == (rank.ordinal() < BlossomClans.Rank.KENSEI.ordinal()), "%s %s's coat or mask", clan, rank);
				}
			}
			check(helper, path(BlossomClans.wear(clan, BlossomClans.Rank.SPEAR, 1, 0, true)).startsWith("heavy_ashigaru"), "an iron-rich clan's spearmen are in the heavy armour");
			check(helper, path(BlossomClans.wear(clan, BlossomClans.Rank.SPEAR, 1, 0, false)).startsWith("ashigaru"), "a poorer clan's are not");
		}
		for (final String piece : List.of("headband", "ninja_armour", "ninja_leggings", "noh_mask", "travellers_robe", "travellers_leggings", "ronin_mino", "tunic", "hooded_cowl")) {
			check(helper, !BlossomArmour.piece(piece).isEmpty(), "no %s", piece);
		}
		for (final List<String> names : List.of(TownWear.HATS, TownWear.ROBES, TownWear.CLOAKS)) {
			names.forEach(n -> check(helper, !BlossomArmour.piece(n).isEmpty(), "no %s", n));
		}
		check(helper, !EasternArms.stack("iron_sai").isEmpty() && !EasternArms.stack("iron_ninjato").isEmpty(), "no sai or ninjato");
		helper.succeed();
	}

	/** A cloak goes on for the rain and comes off after it; one that was taken isn't given again; what they wear of their own stays. */
	@GameTest
	public void cloaksComeAndGoWithTheRain(final GameTestHelper helper) {
		final TownWear.Day dry = new TownWear.Day(false, false, false, false, false, false), wet = new TownWear.Day(false, true, false, false, false, false),
			fields = new TownWear.Day(true, false, false, false, true, false);
		int cloaks = 0, hats = 0;
		for (int n = 0; n < 24; n++) {
			final Villager v = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
			v.setUUID(new UUID(0x1234L * n, 0x9876L + n));
			TownWear.dress(v, wet);
			final ItemStack on = v.getItemBySlot(EquipmentSlot.FEET).copy();
			if (!on.isEmpty()) {
				cloaks++;
				check(helper, path(on).startsWith("cloak_") && TownWear.ours(on), "a cloak in the rain, not %s", on);
				TownWear.dress(v, dry);
				check(helper, v.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "the cloak should come off when it's dry");
				TownWear.dress(v, wet);
				check(helper, !v.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "and go on again in the next rain");
				v.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
				TownWear.dress(v, wet);
				check(helper, v.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "a cloak that was taken isn't given again");
				final ItemStack own = new ItemStack(net.minecraft.world.item.Items.LEATHER_BOOTS);
				v.setItemSlot(EquipmentSlot.FEET, own);
				TownWear.dress(v, dry);
				check(helper, v.getItemBySlot(EquipmentSlot.FEET).is(net.minecraft.world.item.Items.LEATHER_BOOTS), "their own boots stay on");
			}
			TownWear.dress(v, dry);
			TownWear.dress(v, fields);
			if (TownWear.HATS.contains(path(v.getItemBySlot(EquipmentSlot.HEAD)))) {
				hats++;
			}
			v.discard();
		}
		check(helper, cloaks > 3 && cloaks < 21, "%s of 24 took a cloak", cloaks);
		check(helper, hats > 8, "%s of 24 took a straw hat to the fields", hats);
		helper.succeed();
	}

	private static Faction realm(final GameTestHelper helper, final FactionType type, final String name) {
		final var server = helper.getLevel().getServer();
		final Faction f = Faction.create(Factions.nextId(server), type, name, DyeColor.RED, helper.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2)), List.of()).withTreasury(500L);
		Factions.put(server, f);
		return f;
	}

	/** A ruler who arms again and again wears now the old plate and now the new, and has their gilt spaulders back out of it. */
	@GameTest
	public void rulersChooseTheirPlate(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = realm(helper, FactionType.KINGDOM, "Two Plates");
		final Villager king = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
		Harness.set(king, Harness.Slot.SHOULDERS, HeraldryArmour.stack("plate_spaulders", HeraldryArmour.GILDED));
		int old = 0, fresh = 0;
		for (int n = 0; n < 40; n++) {
			RoyalDress.change(level, f, king, RoyalDress.Outfit.ROBES, RoyalDress.Outfit.PLATE, false);
			check(helper, RoyalDress.worn(king) == RoyalDress.Outfit.PLATE, "armed, not in %s", RoyalDress.worn(king));
			for (final EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
				check(helper, Regalia.marked(king.getItemBySlot(slot)), "nothing on for %s", slot);
			}
			final boolean isNew = KnightsCompat.is(king.getItemBySlot(EquipmentSlot.CHEST));
			check(helper, isNew == KnightsCompat.is(king.getItemBySlot(EquipmentSlot.HEAD)), "half of each plate");
			check(helper, Harness.get(king, Harness.Slot.SHOULDERS).isEmpty() == isNew, "the gilt spaulders go under the old plate only");
			old += isNew ? 0 : 1;
			fresh += isNew ? 1 : 0;
			RoyalDress.change(level, f, king, RoyalDress.Outfit.PLATE, RoyalDress.Outfit.ROBES, false);
			check(helper, !Harness.get(king, Harness.Slot.SHOULDERS).isEmpty(), "the spaulders are lost");
		}
		check(helper, old > 5 && fresh > 5, "armed %s times in the old plate and %s in the new", old, fresh);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Camp raiders come in rusted sets with their furs, in dry country too, and their chief under the rusted greathelm. */
	@GameTest
	public void raidersAreRusted(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction camp = realm(helper, FactionType.BARBARIAN, "Rust");
		int rusted = 0, dry = 0, wrapped = 0;
		for (int n = 0; n < 24; n++) {
			final Folk raider = new Folk(JaymosKingdoms.FOLK, level);
			raider.setup(Folk.BARBARIAN, camp, camp.seat(), 8);
			rusted += rusty(raider);
			FrontierWear.raider(raider, camp, Climate.DESERT);
			dry += rusty(raider);
			wrapped += "primalist".equals(FrontierArmour.setOf(raider.getItemBySlot(EquipmentSlot.CHEST))) ? 1 : 0;
		}
		check(helper, rusted > 12, "only %s rusted pieces among 24 raiders", rusted);
		// (the test's own land may be dry already, and have wrapped them once)
		check(helper, dry > 12 && dry <= rusted && wrapped > 4, "in dry country %s rusted pieces of %s, %s in wrappings", dry, rusted, wrapped);
		final Folk chief = new Folk(JaymosKingdoms.FOLK, level);
		chief.setup(Folk.CHIEF, camp, camp.seat(), 8);
		check(helper, path(chief.getItemBySlot(EquipmentSlot.HEAD)).equals("rustedgreathelm"), "the chief's helm is %s", chief.getItemBySlot(EquipmentSlot.HEAD));
		Leftovers.clear(helper);
		helper.succeed();
	}

	private static int rusty(final Folk raider) {
		int n = 0;
		for (final EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			n += path(raider.getItemBySlot(slot)).startsWith("rusted") ? 1 : 0;
		}
		return n;
	}

	/** An assassin hired by a Blossom realm, or sent into one, shows the ninja's clothes; anyone else's his dark leathers. */
	@GameTest
	public void assassinsOfTheBlossomLands(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction blossom = realm(helper, FactionType.KINGDOM, "Petals"), plain = realm(helper, FactionType.KINGDOM, "Barley");
		BlossomVillages.CLIMATES.put(blossom.id(), Climate.CHERRY);
		final Set<String> arms = new HashSet<>();
		for (int n = 0; n < 16; n++) {
			final Folk a = new Folk(JaymosKingdoms.FOLK, level);
			a.setup(Assassins.ASSASSIN, plain, plain.seat(), 8);
			final boolean hired = (n & 1) == 0, east = n < 12;
			final Assassins.Contract contract = new Assassins.Contract("realm:" + (east && !hired ? blossom : plain).id(), east && hired ? blossom.id() : plain.id(), "guild", 0L, 0L, false, false, 0);
			Assassins.reveal(level, a, new Assassins.Plot(contract, a.getUUID(), UUID.randomUUID(), 0L));
			check(helper, path(a.getItemBySlot(EquipmentSlot.CHEST)).equals("ninja_armour") == east, "wears %s, contract %s", a.getItemBySlot(EquipmentSlot.CHEST), contract);
			if (east) {
				arms.add(path(a.getMainHandItem()));
				check(helper, !path(a.getMainHandItem()).equals("iron_sai") || path(a.getOffhandItem()).equals("iron_sai"), "one sai");
			}
		}
		check(helper, arms.equals(Set.of("iron_ninjato", "iron_sai")), "they carried %s", arms);
		Leftovers.clear(helper);
		helper.succeed();
	}
}
