package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorType;
import org.jspecify.annotations.Nullable;

/**
 * Epic Knights' sets, theblackchimera's medieval ones and the harness pieces nobody wore, given out among the guards
 * (Andy's armour picks, 2026-12-26). They join the list {@link GuardKit} buys from, next to what it had: the same man always
 * wears the same style ({@link Style}), and a realm that can't pay for a rank's set buys the next one down.
 * <ul>
 * <li><b>By rank:</b> the militia in quilted gambeson and kettle hat, soldiers in brigandine and mail, knights in platemail
 * and fourteenth century harness, veterans and captains in their creed's plate.</li>
 * <li><b>Each creed keeps a theme and the climate leans it</b> ("climate should lend to it, but they maintain a theme like
 * the suggested", {@link #THEMES}): closed and whole in the cold, open helms and mail legs in the hot lands.</li>
 * <li><b>A kingdom's captain</b> wears a royal helm, one shape to each kingdom; the richest Crown realms' the Greenwich
 * plate; a jungle realm's veterans and captains the mountain pattern.</li>
 * <li><b>The rest of the harness</b> ({@link Style#OWN}): mail and scale in fiefdoms and the cold, splint and brigandine for
 * a poorer realm's soldiers, one make of cuirass for each kingdom's veterans.</li>
 * <li><b>The other peoples' towns</b> in armour of their own ({@link #people}).</li>
 * </ul>
 * Names: plain is Epic Knights', {@code ~} theblackchimera's ({@link BlossomArmour}), {@code #} ours ({@link HeraldryArmour}).
 */
final class RankWear {
	/** How a guard goes: in what his land's guards wore before, in the new sets, or in the realm's own harness. */
	enum Style {
		NOW, NEW, OWN
	}

	/** Emeralds a piece (helm, chest, legs, boots): the militia's cloth, a soldier's brigandine, a knight's plate, a veteran's, a captain's. */
	static final int[] CLOTH_PRICE = {2, 3, 2, 1}, BRIGANDINE_PRICE = {3, 5, 4, 2}, KNIGHT_PRICE = {5, 8, 7, 4}, THEME_PRICE = {8, 14, 12, 7},
		CAPTAIN_PRICE = {14, 20, 14, 8}, PEOPLE_PRICE = {3, 5, 4, 2};
	/** A knight's surcoat with a beast or a cross on it. */
	static final int COAT_WOOL = 4, COAT_PRICE = 9;

	private static final int COLD = 0, MILD = 1, HOT = 2;
	private static final String[] PLATEMAIL = {"bascinet", "platemail_chestplate", "platemail_leggings", "platemail_boots"},
		XIV = {"bascinet", "xivcenturyknight_chestplate", "xivcenturyknight_leggings", "xivcenturyknight_boots"},
		MAIL = {"norman_helmet", "chainmail_chestplate", "chainmail_leggings", "chainmail_boots"},
		BRIGANDINE = {"kettlehat", "brigandine_chestplate", "chainmail_leggings", "chainmail_boots"},
		GAMBESON = {"kettlehat", "gambeson_chestplate", "pantyhose", "gambeson_boots"};
	/** A creed's plate in the cold, in mild lands and in hot ones: helm, chest, legs, boots. */
	static final Map<GreatWars.Creed, String[][]> THEMES = Map.of(
		GreatWars.Creed.CHIVALRY, new String[][] {
			{"grand_bascinet", "maximilian_chestplate", "maximilian_leggings", "maximilian_boots"},
			{"maximilian_helmet", "maximilian_chestplate", "maximilian_leggings", "maximilian_boots"},
			{"bascinet", "maximilian_chestplate", "chainmail_leggings", "maximilian_boots"}},
		GreatWars.Creed.FAITH, new String[][] {
			{"greathelm", "crusader_chestplate", "crusader_leggings", "crusader_boots"},
			{"~barrel_greathelm", "crusader_chestplate", "crusader_leggings", "crusader_boots"},
			{"norman_helmet", "crusader_chestplate", "chainmail_leggings", "crusader_boots"}},
		GreatWars.Creed.CONQUEST, new String[][] {
			{"grand_bascinet", "kastenbrust_chestplate", "kastenbrust_leggings", "kastenbrust_boots"},
			{"face_helmet", "kastenbrust_chestplate", "kastenbrust_leggings", "kastenbrust_boots"},
			{"bascinet", "kastenbrust_chestplate", "chainmail_leggings", "kastenbrust_boots"}},
		GreatWars.Creed.CROWN, new String[][] {
			{"armet", "gothic_chestplate", "gothic_leggings", "gothic_boots"},
			{"sallet", "gothic_chestplate", "gothic_leggings", "gothic_boots"},
			{"sallet", "gothic_chestplate", "chainmail_leggings", "gothic_boots"}},
		GreatWars.Creed.COIN, new String[][] {
			{"cuirassier_helmet", "cuirassier_chestplate", "cuirassier_leggings", "cuirassier_boots"},
			{"~milanese_barbute", "halfarmor_chestplate", "cuirassier_leggings", "cuirassier_boots"},
			{"barbute", "halfarmor_chestplate", "chainmail_leggings", "cuirassier_boots"}},
		GreatWars.Creed.BLOOD, new String[][] {
			{"norman_helmet", "lamellar_chestplate", "chainmail_leggings", "lamellar_boots"},
			{"norman_helmet", "lamellar_chestplate", "chainmail_leggings", "lamellar_boots"},
			{"shishak", "lamellar_chestplate", "chainmail_leggings", "lamellar_boots"}});
	/** A kingdom's royal helm, one to each (the jousting one is for the lists). */
	static final List<String> ROYAL_HELMS = List.of("royal_barrel_greathelm", "royal_bascinet_helm", "royal_closed_helm", "royal_grand_bascinet_helm",
		"royal_great_helm", "royal_maximilian_helm", "royal_sallet_helm");
	/** The make of cuirass a kingdom's veterans keep, and the helm over it. */
	private static final List<String> CUIRASSES = List.of("gothic_cuirass", "kastenbrust", "peascod_cuirass", "hussar_cuirass", "embossed_cuirass"),
		VETERAN_HELMS = List.of("long_sallet", "visored_barbute", "visored_great_helm");
	/** Chests with the realm's arms on a surcoat over them: a soldier's and a knight's. A veteran's plate is left bare to be seen. */
	private static final Set<String> SURCOATED = Set.of("chainmail_chestplate", "platemail_chestplate", "xivcenturyknight_chestplate");
	/** What is dyed in the realm's colour (the rest that takes a dye is left its own steel). */
	private static final Set<String> CLOTH = Set.of("gambeson_chestplate", "gambeson_boots", "pantyhose", "brigandine_chestplate", "crusader_chestplate",
		"crusader_boots", "cuirassier_chestplate", "cuirassier_leggings", "coif");
	private static final Set<String> DYED = Set.of("cloak", "sash");
	/** Epic Knights' chests that are not plate: gauntlets, a gorget and a fauld still go with them. */
	private static final Set<String> SOFT = Set.of("gambeson_chestplate", "brigandine_chestplate", "chainmail_chestplate", "lamellar_chestplate");
	/** theblackchimera's whole suits given out here, drawn arms, shoulders and all. */
	private static final Set<String> SUITS = Set.of("greenwich_armour", "mountain_pattern_armour", "xiii_century_knight_armour");
	/** The dyes his beast surcoats come in, for the realms whose own there is none of. */
	private static final Map<DyeColor, String> NEAREST = Map.of(DyeColor.BLACK, "light_gray", DyeColor.GRAY, "light_gray");

	/** Names asked for that have no item (said once each). */
	static final Set<String> MISSING = new HashSet<>();

	private RankWear() {
	}

	// ---- who goes how --------------------------------------------------------------------------------------------------

	private static int weather(Climate land) {
		return land == Climate.TAIGA || land == Climate.SNOWY ? COLD
			: land == Climate.SAVANNA || land == Climate.DESERT || land == Climate.BADLANDS || land == Climate.JUNGLE ? HOT : MILD;
	}

	private static int lot(GuardKit.Ctx c, int of) {
		long h = c.mobHash() * 0xD6E8FEB86659FD93L;
		return (int)Math.floorMod(h ^ h >>> 32, (long)of);
	}

	private static <T> T realms(GuardKit.Ctx c, List<T> from) {
		return from.get((int)Math.floorMod(c.hash() >>> 13, (long)from.size()));
	}

	/** Which style {@code c}'s guard goes in: always the same for the same man in the same rank. */
	static Style style(GuardKit.Ctx c) {
		if (!c.realm() || c.land() == Climate.CHERRY || c.templar() || c.is(GuardKit.ARCH | GuardKit.GUN)) {
			return Style.NOW;
		}
		if (c.is(GuardKit.LEAD)) {
			return Style.NEW;
		}
		boolean mailed = c.kind(GuardKit.FIEF) || weather(c.land()) == COLD;
		if (c.is(GuardKit.MIL)) {
			// (quilting is for lands that aren't hot: the others' militia keep their cotton and hide)
			return weather(c.land()) != HOT && lot(c, 2) == 0 ? Style.NEW : Style.NOW;
		}
		if (c.is(GuardKit.SOL)) {
			return switch (lot(c, 3)) {
				case 0 -> Style.NEW;
				case 1 -> mailed || !c.ironRich() ? Style.OWN : Style.NEW;
				default -> Style.NOW;
			};
		}
		if (c.is(GuardKit.KN)) {
			return lot(c, 3) != 2 ? Style.NEW : mailed ? Style.OWN : Style.NOW;
		}
		return switch (lot(c, 4)) {
			case 0, 1 -> Style.NEW;
			case 2 -> Style.OWN;
			default -> Style.NOW;
		};
	}

	/** His mail and scale (a fiefdom's, the cold's), rather than a poorer realm's splint or a kingdom's cuirass. */
	private static boolean scaled(GuardKit.Ctx c) {
		return c.is(GuardKit.SOL | GuardKit.KN | GuardKit.VET) && (c.kind(GuardKit.FIEF) || weather(c.land()) == COLD && !c.is(GuardKit.VET));
	}

	// ---- armour --------------------------------------------------------------------------------------------------------

	/** What goes before everything else in armour slot {@code i} (0 the helm to 3 the boots): a people's own, a captain's. */
	static void first(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		if (people(c, i, out) || !c.realm() || c.land() == Climate.CHERRY || !c.is(GuardKit.LEAD)) {
			return;
		}
		if (jungle(c, i, out)) {
			return;
		}
		if (i == 0 && c.kind(GuardKit.KINGDOM)) {
			plate(out, make(c, "~" + realms(c, ROYAL_HELMS)), i, CAPTAIN_PRICE);
		}
		if (c.templar()) {
			return;
		}
		if (i == 1 && c.creed() == GreatWars.Creed.CROWN && c.wealthy()) {
			plate(out, make(c, "~greenwich_armour"), i, CAPTAIN_PRICE);
		}
		themed(c, i, out);
	}

	/** The new sets for {@code c}'s rank in slot {@code i}, best first down to what the rank below wears. */
	static void rank(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		if (c.is(GuardKit.VET) && c.realm() && !c.templar() && jungle(c, i, out)) {
			return;
		}
		if (i == 3 && c.is(GuardKit.KN) && c.realm() && !c.templar() && c.land() != Climate.CHERRY) {
			String coat = coat(c);
			if (coat != null) {
				GuardKit.add(out, make(c, "~" + coat), GuardKit.WOOL, COAT_WOOL, COAT_PRICE);
			}
		}
		Style style = style(c);
		if (style == Style.OWN) {
			own(c, i, out);
		} else if (style == Style.NEW && !c.is(GuardKit.LEAD)) {
			if (c.is(GuardKit.VET)) {
				if (i == 0) {
					plate(out, make(c, veteranHelm(c)), i, THEME_PRICE);
				}
				themed(c, i, out);
			}
			if (c.is(GuardKit.VET | GuardKit.KN) && c.plate()) {
				knight(c, i, out);
			}
			if (c.is(GuardKit.SOL | GuardKit.KN | GuardKit.VET)) {
				soldier(c, i, out);
			} else {
				quilted(c, i, out);
			}
		}
	}

	/** The mountain pattern: a jungle realm's veterans and captains (its realms had no plate of their own). */
	private static boolean jungle(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		if (c.land() != Climate.JUNGLE) {
			return false;
		}
		String name = i == 0 ? "~mountain_pattern_helm" : i == 1 ? "~mountain_pattern_armour" : i == 2 ? "chainmail_leggings" : "chainmail_boots";
		plate(out, make(c, name), i, i < 2 ? CAPTAIN_PRICE : BRIGANDINE_PRICE);
		return true;
	}

	private static void themed(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		String[][] theme = c.creed() == null ? null : THEMES.get(c.creed());
		plate(out, make(c, (theme == null ? PLATEMAIL : theme[weather(c.land())])[i]), i, THEME_PRICE);
	}

	/** The Milanese barbute is Coin's, the barrel helm Faith's, the closed helm the other realms' veterans'; an open one in the heat. */
	private static String veteranHelm(GuardKit.Ctx c) {
		if (weather(c.land()) == HOT || c.creed() == null) {
			return "bascinet";
		}
		return c.creed() == GreatWars.Creed.COIN ? "~milanese_barbute" : c.creed() == GreatWars.Creed.FAITH ? "~barrel_greathelm" : "~closed_helm";
	}

	/** A knight's: his fiefdom's thirteenth century harness, else platemail in the cold and one of the two in milder realms, under his creed's helm. */
	private static void knight(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		if (c.kind(GuardKit.FIEF) && (i == 1 || i == 2)) {
			plate(out, make(c, i == 1 ? "~xiii_century_knight_armour" : "~xiii_century_knight_leggings"), i, KNIGHT_PRICE);
		}
		if (i == 0) {
			themed(c, i, out);
		}
		int weather = weather(c.land());
		String[] set = weather == COLD || weather == MILD && (c.hash() >>> 21 & 1) == 0 ? PLATEMAIL : XIV;
		plate(out, make(c, i == 2 && weather == HOT ? "chainmail_leggings" : set[i]), i, KNIGHT_PRICE);
	}

	/** A soldier's: mail in the cold and on the light lean, brigandine on the heavy one, and either elsewhere; a fiefdom's enclosed helm. */
	private static void soldier(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		boolean mail = weather(c.land()) == COLD || !c.heavy() && (c.light() || (c.mobHash() >>> 5 & 1) == 0);
		if (i == 0 && c.kind(GuardKit.FIEF)) {
			GuardKit.add(out, make(c, "~enclosed_helm"), GuardKit.IRON, GuardKit.MAIL_INGOTS[0], BRIGANDINE_PRICE[0]);
		}
		String name = (mail ? MAIL : BRIGANDINE)[i];
		GuardKit.add(out, make(c, name), GuardKit.IRON, GuardKit.MAIL_INGOTS[i], (mail ? GuardKit.MAIL_PRICE : BRIGANDINE_PRICE)[i]);
	}

	/** The militia's gambeson, hose and kettle hat. */
	private static void quilted(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		GuardKit.add(out, make(c, GAMBESON[i]), i == 0 ? GuardKit.IRON : GuardKit.WOOL, GuardKit.MAIL_INGOTS[i], CLOTH_PRICE[i]);
	}

	/** The harness nobody wore, in the armour slots; the rest of it is {@link #harness}'s. */
	private static void own(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		if (scaled(c)) {
			switch (i) {
				case 0 -> plate(out, make(c, weather(c.land()) == COLD ? "#spired_helm" : "#flat_top_helm"), i, BRIGANDINE_PRICE);
				case 1 -> plate(out, make(c, "chainmail_chestplate"), i, BRIGANDINE_PRICE);
				case 2 -> plate(out, make(c, "chainmail_leggings"), i, BRIGANDINE_PRICE);
				default -> plate(out, make(c, c.is(GuardKit.SOL) ? "#mail_shoes" : "#scale_sabatons"), i, BRIGANDINE_PRICE);
			}
		} else if (c.is(GuardKit.VET)) {
			switch (i) {
				case 0 -> plate(out, make(c, "#" + realms(c, VETERAN_HELMS)), i, KNIGHT_PRICE);
				case 1 -> plate(out, make(c, "#" + (weather(c.land()) == HOT && c.land() != Climate.JUNGLE ? "muscle_cuirass" : realms(c, CUIRASSES))), i, KNIGHT_PRICE);
				default -> {
				}
			}
		} else {
			switch (i) {
				case 0 -> plate(out, make(c, "#kettle_sallet"), i, BRIGANDINE_PRICE);
				case 1 -> plate(out, make(c, "#brigandine_coat"), i, BRIGANDINE_PRICE);
				default -> {
				}
			}
		}
	}

	/** The surcoat of a knight whose realm bears a dragon or an eagle, in the realm's colour, or a Faith realm's cross; null for the others. */
	static @Nullable String coat(GuardKit.Ctx c) {
		if (c.creed() == GreatWars.Creed.FAITH) {
			return (c.hash() >>> 17 & 1) == 0 ? "surcoat_cross_crusader" : "surcoat_cross_hospitaller";
		}
		String beast = switch (HeraldryWear.beast(c.f())) {
			case "crest_dragon" -> "dragon";
			case "crest_eagle" -> "eagle";
			default -> null;
		};
		if (beast == null) {
			return null;
		}
		DyeColor field = Outfits.heraldry(c.f(), c.level().getServer()).field();
		return "surcoat_black_" + beast + "_" + NEAREST.getOrDefault(field, field.getName());
	}

	/**
	 * The peoples who keep towns of their own, each in its own armour: the Stoneborn in heavy plate, the Sylvan in hide and
	 * ranger's gear, the Warrior-born in lamellar, the Frostborn in plate lined with fur, the Emberborn in dark steel. False
	 * for anybody else's town (the Tideborn have theirs already).
	 */
	private static boolean people(GuardKit.Ctx c, int i, List<GuardKit.Option> out) {
		if (c.is(GuardKit.GUN)) {
			return false;
		}
		boolean levy = c.is(GuardKit.MIL | GuardKit.ARCH);
		ItemStack piece = switch (c.people()) {
			case "stoneborn" -> switch (i) {
				case 0 -> make(c, levy ? "#kettle_sallet" : lot(c, 2) == 0 ? "#flat_top_helm" : "#visored_great_helm");
				case 1 -> make(c, levy ? "#brigandine_coat" : "#kastenbrust");
				case 2 -> levy ? new ItemStack(Items.CHAINMAIL_LEGGINGS) : new ItemStack(Items.IRON_LEGGINGS);
				default -> make(c, "#plate_sabatons");
			};
			case "sylvan" -> switch (i) {
				case 0 -> levy ? make(c, "coif") : FrontierArmour.stack("ranger", ArmorType.HELMET);
				case 1 -> make(c, "#hide_armor");
				case 2 -> FrontierArmour.stack("ranger", ArmorType.LEGGINGS);
				default -> FrontierArmour.stack("ranger", ArmorType.BOOTS);
			};
			case "warriorborn" -> switch (i) {
				case 0 -> make(c, "#spired_helm");
				case 1 -> make(c, "#laced_lamellar");
				case 2 -> new ItemStack(Items.CHAINMAIL_LEGGINGS);
				default -> make(c, "lamellar_boots");
			};
			case "frostborn" -> switch (i) {
				case 0 -> make(c, lot(c, 2) == 0 ? "#spectacle_helm" : "#gallowglass_helm");
				case 1 -> make(c, "#fur_lined_cuirass");
				case 2 -> new ItemStack(Items.IRON_LEGGINGS);
				default -> make(c, "#plate_sabatons");
			};
			case "emberborn" -> switch (i) {
				case 0 -> HeraldryArmour.stack("houndskull_bascinet", HeraldryArmour.BLACKENED);
				case 1 -> HeraldryArmour.stack("plate_cuirass", HeraldryArmour.BLACKENED);
				case 2 -> new ItemStack(Items.CHAINMAIL_LEGGINGS);
				default -> HeraldryArmour.stack("plate_sabatons", HeraldryArmour.BLACKENED);
			};
			default -> null;
		};
		if (piece == null) {
			return false;
		}
		GuardKit.add(out, piece, "sylvan".equals(c.people()) ? GuardKit.LEATHER : GuardKit.IRON, GuardKit.MAIL_INGOTS[i], PEOPLE_PRICE[i]);
		return true;
	}

	// ---- the harness ---------------------------------------------------------------------------------------------------

	/** What goes first in harness place {@code slot}. */
	static void harness(GuardKit.Ctx c, Harness.Slot slot, List<GuardKit.Option> out) {
		if (c.is(GuardKit.GUN)) {
			return;
		}
		String name = peoples(c, slot);
		String finish = "emberborn".equals(c.people()) ? HeraldryArmour.BLACKENED : c.finish();
		if (name == null) {
			Style style = style(c);
			name = style == Style.OWN ? own(c, slot) : style == Style.NEW && slot == Harness.Slot.OVER && c.is(GuardKit.VET | GuardKit.LEAD)
				? weather(c.land()) == HOT ? "sash" : "cloak" : null;
		}
		if (name == null) {
			return;
		}
		HeraldryArmour.Piece piece = HeraldryArmour.PIECES.get(name);
		if (piece == null || piece.slot() != slot) {
			found("#" + name, ItemStack.EMPTY);
			return;
		}
		ItemStack stack = piece.plate() ? HeraldryArmour.stack(name, finish) : HeraldryArmour.stack(name);
		if (DYED.contains(name)) {
			GuardKit.dyed(stack, c.field());
		}
		if (piece.armour() > 0) {
			GuardKit.add(out, stack, GuardKit.IRON, GuardKit.PLATE_INGOTS - 1, piece.plate() ? GuardKit.PLATE_PART : GuardKit.MAIL_PART);
		} else {
			GuardKit.add(out, stack, GuardKit.WOOL, GuardKit.CLOTH_WOOL, GuardKit.CLOTH_PART);
		}
	}

	private static @Nullable String own(GuardKit.Ctx c, Harness.Slot slot) {
		if (scaled(c)) {
			boolean soldier = c.is(GuardKit.SOL);
			return switch (slot) {
				case HOOD -> realms(c, HeraldryArmour.COIFS);
				case MAIL -> soldier ? "scale_shirt" : "mail_hauberk";
				case HANDS -> "mail_mitons";
				case THIGHS -> "mail_chausses";
				case WAIST -> soldier ? "scale_skirt" : "mail_skirt";
				case NECK -> "standard_of_mail";
				default -> null;
			};
		}
		if (c.is(GuardKit.VET)) {
			return switch (slot) {
				case SHOULDERS -> "pauldrons";
				case HANDS -> "mitten_gauntlets";
				case THIGHS -> "fluted_cuisses";
				case WAIST -> "long_tassets";
				case SHINS -> "schynbald";
				case NECK -> "bevor";
				case CREST -> "orle";
				default -> null;
			};
		}
		return switch (slot) {
			case ARMS -> "splinted_vambraces";
			case SHINS -> "splinted_greaves";
			case THIGHS -> "brigandine_cuisses";
			case WAIST -> c.light() ? "leather_lamellar_skirt" : "coat_of_plates_skirt";
			default -> null;
		};
	}

	private static @Nullable String peoples(GuardKit.Ctx c, Harness.Slot slot) {
		boolean levy = c.is(GuardKit.MIL | GuardKit.ARCH);
		return switch (c.people()) {
			case "stoneborn" -> levy ? null : switch (slot) {
				case SHOULDERS -> "pauldrons";
				case ARMS -> "plate_arm_harness";
				case HANDS -> "mitten_gauntlets";
				case THIGHS -> "plate_cuisses";
				case SHINS -> "schynbald";
				case WAIST -> "long_tassets";
				case NECK -> "standard_of_mail";
				default -> null;
			};
			case "sylvan" -> slot == Harness.Slot.OVER ? "cloak" : slot == Harness.Slot.THIGHS ? "leather_cuisses" : null;
			case "warriorborn" -> switch (slot) {
				case ARMS -> "splinted_vambraces";
				case SHINS -> "splinted_greaves";
				case WAIST -> levy ? "leather_lamellar_skirt" : "lamellar_skirt";
				default -> null;
			};
			case "frostborn" -> switch (slot) {
				case SHOULDERS -> "fur_lined_spaulders";
				case ARMS -> levy ? null : "fur_lined_arm_harness";
				case HANDS -> "fur_lined_gauntlets";
				case THIGHS -> levy ? null : "fur_lined_cuisses";
				case SHINS -> "fur_lined_greaves";
				case HOOD -> "fur_hood";
				case PADDING -> "fur_jerkin";
				default -> null;
			};
			case "emberborn" -> levy ? null : switch (slot) {
				case SHOULDERS -> "plate_spaulders";
				case ARMS -> "plate_arm_harness";
				case HANDS -> "plate_gauntlets";
				case THIGHS -> "plate_cuisses";
				case SHINS -> "plate_greaves";
				default -> null;
			};
			default -> null;
		};
	}

	/**
	 * Whether what is worn on the chest, the legs and the feet already covers harness place {@code slot}, so that nothing goes
	 * there: Epic Knights' plate and theblackchimera's suits are drawn shoulders, sleeves and all, and one surcoat is enough.
	 */
	static boolean covers(ItemStack chest, ItemStack legs, ItemStack feet, Harness.Slot slot) {
		String body = KnightsCompat.is(chest) ? path(chest) : BlossomArmour.LOOKS.containsKey(chest.getItem()) && SUITS.contains(path(chest)) ? path(chest) : null;
		boolean plate = body != null && !SOFT.contains(body);
		boolean legged = KnightsCompat.is(legs) && !path(legs).equals("chainmail_leggings") && !path(legs).equals("pantyhose") || path(legs).equals("xiii_century_knight_leggings");
		return switch (slot) {
			case SHOULDERS, ARMS -> body != null;
			case HANDS, NECK -> plate;
			case WAIST -> plate || legged;
			case THIGHS, SHINS -> legged;
			case OVER -> path(feet).startsWith("surcoat_") || body != null && (chest.has(DataComponents.BASE_COLOR) || body.startsWith("crusader") || body.startsWith("mountain"));
			default -> false;
		};
	}

	/**
	 * A ruler's own set of Epic Knights' (helm, chest, legs, boots): a king's or queen's the creed's plate under a crowned
	 * armet, a lord's or lady's Maximilian or ceremonial plate under the great bascinet (the realm's crest goes over either,
	 * {@link HeraldryWear#ruler}). Empty where Epic Knights isn't there.
	 */
	static List<ItemStack> ruler(ServerLevel level, LivingEntity ruler, Faction f) {
		int role = ruler instanceof Worker w ? w.role() : Folk.KING;
		int rgb = Outfits.rgb(Outfits.heraldry(f, level.getServer()).field());
		String[] names;
		if (role == Folk.KING) {
			GreatWars.Creed creed = GreatWars.creed(level.getServer(), f);
			String[] theme = THEMES.get(creed == null ? GreatWars.Creed.CROWN : creed)[weather(Climate.at(level, f.seat()))];
			names = new String[] {"armet", theme[1], theme[2], theme[3]};
		} else {
			boolean ceremonial = (ruler.getUUID().hashCode() & 1) == 0;
			names = new String[] {"grand_bascinet", ceremonial ? "ceremonial_chestplate" : "maximilian_chestplate", "maximilian_leggings",
				ceremonial ? "ceremonial_boots" : "maximilian_boots"};
		}
		List<ItemStack> set = new ArrayList<>();
		for (String name : names) {
			ItemStack stack = found(name, KnightsCompat.stack(name));
			if (stack.isEmpty()) {
				return List.of();
			}
			set.add(CLOTH.contains(name) ? GuardKit.dyed(stack, rgb) : stack);
		}
		if (role == Folk.KING) {
			KnightsCompat.decorated(set.getFirst(), rgb, "torse_and_mantle", "crown");
		}
		return set;
	}

	// ---- making one ----------------------------------------------------------------------------------------------------

	private static String path(ItemStack stack) {
		return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static void plate(List<GuardKit.Option> out, ItemStack stack, int i, int[] price) {
		GuardKit.add(out, stack, GuardKit.IRON, GuardKit.INGOTS[i], price[i]);
	}

	/** {@code stack}, or a word in the log, once, for a {@code name} there is no item by (Epic Knights renamed one). */
	private static ItemStack found(String name, ItemStack stack) {
		if (stack.isEmpty() && (KnightsCompat.loaded() || name.startsWith("#") || name.startsWith("~")) && MISSING.add(name)) {
			JaymosKingdoms.LOGGER.warn("RankWear: no armour called {}; guards go without it", name);
		}
		return stack;
	}

	/** The piece called {@code name} (see the class), in the realm's colour or arms where it takes them; empty where there is none. */
	static ItemStack make(GuardKit.Ctx c, String name) {
		return found(name, made(c, name));
	}

	private static ItemStack made(GuardKit.Ctx c, String name) {
		ItemStack stack;
		if (name.startsWith("#")) {
			HeraldryArmour.Piece piece = HeraldryArmour.PIECES.get(name.substring(1));
			if (piece == null) {
				return ItemStack.EMPTY;
			}
			stack = piece.plate() ? HeraldryArmour.stack(piece.name(), piece.face() == null ? c.finish() : HeraldryWear.helmFinish(c.finish())) : HeraldryArmour.stack(piece.name());
			return piece.name().equals("brigandine_coat") ? GuardKit.dyed(stack, c.field()) : stack;
		}
		if (name.startsWith("~")) {
			stack = BlossomArmour.piece(name.substring(1));
			return name.equals("~mountain_pattern_armour") && !stack.isEmpty() ? GuardKit.dyed(stack, c.field()) : stack;
		}
		stack = KnightsCompat.stack(name);
		if (stack.isEmpty()) {
			return stack;
		}
		if (SURCOATED.contains(name) && !(c.is(GuardKit.KN) && coat(c) != null)) {
			return KnightsCompat.surcoat(stack, c.level().registryAccess(), Outfits.heraldry(c.f(), c.level().getServer()));
		}
		return CLOTH.contains(name) ? GuardKit.dyed(stack, c.field()) : stack;
	}
}
