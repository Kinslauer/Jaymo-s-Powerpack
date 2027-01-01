package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The element staves and wands (RPG classes patch 7, E21: "a staff and a wand for each element, each holding one spell, up to
 * netherite ... a focus for bladeless Sorcerers"). One staff and one wand for each of the Sorcerer's nine elements (water, fire,
 * earth, air, lightning, ice, restoration, death, blood), in four makes: wooden, iron, steel and netherite. That is 72 items.
 * A wild Sorcerer's blood changes with every cast, so they have none of their own and may take up any of them.
 * <ul>
 * <li><b>Each holds one spell</b> ({@link #SPELLS}), on Spell Engine's skill bar while it is in hand (its spell container, as
 * the storm's staves have, {@code storm/StormWeapons}): water's staff the Tidal Wave and its wand the Water Orbs; earth's Impale
 * and Shatter Stone; air's the Twister and the Air Blades. The six other elements' staves and wands hold two of their element's
 * own arts ({@link SevenArts#STAVES}, rpg-classes-8). A Sorcerer of its element casts it as their own
 * ({@link ElementArts#castKey}); a Mage or another staff caster casts it as a staff spell; no one else can.</li>
 * <li><b>A focus</b>: in a Sorcerer's hand, one of their own element makes their arts hit harder and come back sooner by its make
 * ({@link #focusPower}, {@link #focusWait}), and it takes their Imbue as a blade would ({@link #focus}), so a Sorcerer with no
 * blade fights with the element in the staff.</li>
 * <li><b>Made</b>: wooden ones in the crafting grid (data recipes: amethyst and the element's own token, on a stick or two). Iron
 * and steel ones only on Jaymo's Tinkering's Smithing Anvil (Andy's rule: iron is never a grid recipe), one more of its forging
 * lists ({@code Forging.PROVIDERS}, by reflection as {@link Knuckles} reaches it). Netherite ones are steel ones upgraded at a
 * smithing table. No gold or diamond: the pack has no diamond gear and steel stands in for it.</li>
 * </ul>
 * They are Spell Engine's magic weapons (made as the storm's are), so without Spell Engine there are none. Their models and
 * pictures are {@code tools/rpg_art/staves.py}'s: each element has its own head, and the shaft tells the make.
 */
public final class ElementStaves {
	/** The elements with a staff and a wand. */
	static final List<String> ELEMENTS = List.of("water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood");
	/** The makes, worst to best. */
	static final List<String> TIERS = List.of("wooden", "iron", "steel", "netherite");
	/** What each make gives: {how hard its spells hit, how long they wait}, as multiples. */
	static final Map<String, float[]> MAKES = Map.of(
		"wooden", new float[] {1.0F, 1.0F},
		"iron", new float[] {1.1F, 0.95F},
		"steel", new float[] {1.2F, 0.9F},
		"netherite", new float[] {1.35F, 0.85F});
	/** The anvil: the ingots a wand and a staff take. */
	static final int WAND_INGOTS = 2, STAFF_INGOTS = 3;
	/** The glint at the tip as one casts: its size, and how far in front of the eyes. */
	static final float GLINT = 0.35F;
	static final double TIP = 0.8;

	/** Each element's {staff's spell, wand's spell}. */
	static final Map<String, String[]> SPELLS = new LinkedHashMap<>();

	static {
		SPELLS.put("water", new String[] {ElementArts.TIDAL_WAVE, ElementArts.WATER_ORBS});
		SPELLS.put("earth", new String[] {ElementArts.IMPALE, ElementArts.SHATTER_STONE});
		SPELLS.put("air", new String[] {ElementArts.TWISTER, ElementArts.AIR_BLADES});
		// rpg-classes-8: the six other elements' staves and wands hold two of their own arts (SevenArts)
		SPELLS.putAll(SevenArts.STAVES);
	}

	/** One staff or wand: its element, whether it is a staff, its make, and the spell it holds. */
	record Kind(String element, boolean staff, String tier, String spell) {
		float power() {
			return MAKES.get(this.tier)[0];
		}

		float waits() {
			return MAKES.get(this.tier)[1];
		}
	}

	/** Every staff and wand made, by item. */
	private static final Map<Item, Kind> ITEMS = new HashMap<>();

	private ElementStaves() {
	}

	/** {@code <make>_<element>_<staff|wand>}. */
	static String name(String tier, String element, boolean staff) {
		return tier + "_" + element + (staff ? "_staff" : "_wand");
	}

	static void register() {
		if (!FabricLoader.getInstance().isModLoaded("spell_engine")) {
			return;
		}
		Hooks.register();
		forging();
	}

	/** The staff or wand {@code stack} is, or null. */
	static @Nullable Kind kind(ItemStack stack) {
		return stack.isEmpty() ? null : ITEMS.get(stack.getItem());
	}

	/** Whether {@code stack} is a staff or wand {@code player} can take as a Sorcerer's focus: their own element's (a wild one's: any). */
	static boolean focus(Player player, ItemStack stack) {
		Kind kind = kind(stack);
		if (kind == null || !Classes.is(player, PlayerClass.SORCERER)) {
			return false;
		}
		String mine = Classes.optionOf(player, PlayerClass.SORCERER);
		return mine.equals(kind.element()) || mine.equals(WildMagic.WILD);
	}

	/** How much harder {@code player}'s {@code element} arts hit with their focus in hand (1 without one). */
	static float focusPower(Player player, String element) {
		Kind kind = kind(player.getMainHandItem());
		return kind != null && focus(player, player.getMainHandItem()) && (kind.element().equals(element) || element.isEmpty() || element.equals(WildMagic.WILD)) ? kind.power() : 1.0F;
	}

	/** How much sooner they come back with it (1 without one). */
	static float focusWait(Player player, String element) {
		Kind kind = kind(player.getMainHandItem());
		return kind != null && focus(player, player.getMainHandItem()) && (kind.element().equals(element) || element.isEmpty() || element.equals(WildMagic.WILD)) ? kind.waits() : 1.0F;
	}

	/** The glint at the tip of a staff or wand in {@code player}'s hand as it casts. */
	static void glint(ServerLevel level, ServerPlayer player) {
		Kind kind = kind(player.getMainHandItem());
		if (kind != null) {
			Vec3 tip = player.getEyePosition().add(player.getViewVector(1.0F).scale(TIP)).add(0.0, -0.25, 0.0);
			Fx.blast(level, tip, GLINT * kind.power(), Absorption.colour(kind.element()));
		}
	}

	// ---- the Smithing Anvil (Jaymo's Tinkering, by reflection) -------------------------------------------------------------

	/** The iron and steel staves and wands onto the anvil's forging lists. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void forging() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers") || ITEMS.isEmpty()) {
			return;
		}
		try {
			Class<?> forging = Class.forName("com.jaymospowers.tinkering.smithing.Forging");
			Class<?> option = Class.forName("com.jaymospowers.tinkering.smithing.Forging$Option");
			Class<? extends Enum> molten = (Class<? extends Enum>) Class.forName("com.jaymospowers.tinkering.smeltery.Molten");
			var make = option.getConstructor(String.class, ItemStack.class, molten, int.class, int.class);
			int wandHits = (int) forging.getMethod("hitsFor", int.class).invoke(null, WAND_INGOTS);
			int staffHits = (int) forging.getMethod("hitsFor", int.class).invoke(null, STAFF_INGOTS);
			Object iron = Enum.valueOf(molten, "IRON"), steel = Enum.valueOf(molten, "STEEL");
			Map<String, Item> byName = new HashMap<>();
			for (Map.Entry<Item, Kind> e : ITEMS.entrySet()) {
				byName.put(name(e.getValue().tier(), e.getValue().element(), e.getValue().staff()), e.getKey());
			}
			Supplier<List<Object>> provider = () -> {
				List<Object> out = new ArrayList<>();
				try {
					for (String element : ELEMENTS) {
						for (boolean staff : new boolean[] {true, false}) {
							String shape = (staff ? "staff/" : "wand/") + element + (staff ? "_staff" : "_wand");
							int ingots = staff ? STAFF_INGOTS : WAND_INGOTS, hits = staff ? staffHits : wandHits;
							// (the metal is the id's last part, so the blueprint's shape is e.g. "staff/water_staff": Blueprints.shape)
							Item ironOne = byName.get(name("iron", element, staff)), steelOne = byName.get(name("steel", element, staff));
							if (ironOne != null) {
								out.add(make.newInstance(shape + "/iron", new ItemStack(ironOne), iron, ingots, hits));
							}
							if (steelOne != null) {
								out.add(make.newInstance(shape + "/steel", new ItemStack(steelOne), steel, ingots, hits));
							}
						}
					}
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("ElementStaves: couldn't make the anvil's staves and wands", e);
				}
				return out;
			};
			((List<Object>) forging.getField("PROVIDERS").get(null)).add(provider);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("ElementStaves: couldn't reach Jaymo's Tinkering's forging lists; the iron and steel staves can't be forged", e);
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void register() {
			Map<String, net.spell_engine.rpg_series.item.Equipment.Tier> tiers = Map.of("wooden", net.spell_engine.rpg_series.item.Equipment.Tier.WOODEN,
				"iron", net.spell_engine.rpg_series.item.Equipment.Tier.TIER_1, "steel", net.spell_engine.rpg_series.item.Equipment.Tier.TIER_2,
				"netherite", net.spell_engine.rpg_series.item.Equipment.Tier.TIER_3);
			TagKey<Item> steel = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel"));
			Map<String, TagKey<Item>> repairs = Map.of("wooden", ItemTags.WOODEN_TOOL_MATERIALS, "iron", ItemTags.IRON_TOOL_MATERIALS, "steel", steel,
				"netherite", ItemTags.NETHERITE_TOOL_MATERIALS);
			List<net.spell_engine.rpg_series.item.Weapon.Entry> entries = new ArrayList<>();
			Map<net.spell_engine.rpg_series.item.Weapon.Entry, Kind> kinds = new HashMap<>();
			for (String element : ELEMENTS) {
				List<Identifier> schools = List.of(school(element));
				String[] spells = SPELLS.get(element);
				for (boolean staff : new boolean[] {true, false}) {
					for (String tier : TIERS) {
						String name = name(tier, element, staff);
						String spell = spells[staff ? 0 : 1];
						net.spell_engine.rpg_series.item.Weapon.Entry entry = (staff
							? net.spell_engine.rpg_series.item.Weapons.damageStaff(JaymosKingdoms.MOD_ID, name, tiers.get(tier), repairs.get(tier), schools)
							: net.spell_engine.rpg_series.item.Weapons.damageWand(JaymosKingdoms.MOD_ID, name, tiers.get(tier), repairs.get(tier), schools))
							.spellContainer(net.spell_engine.api.spell.container.SpellContainers.forMagicWeapon().withSpellId(JaymosKingdoms.id("sorc_" + spell)));
						entries.add(entry);
						kinds.put(entry, new Kind(element, staff, tier, spell));
					}
				}
			}
			// no config file: each one's own defaults
			net.spell_engine.rpg_series.item.Weapon.register(new HashMap<>(), entries, net.minecraft.world.item.CreativeModeTabs.COMBAT);
			for (Map.Entry<net.spell_engine.rpg_series.item.Weapon.Entry, Kind> e : kinds.entrySet()) {
				if (e.getKey().item() != null) {
					ITEMS.put(e.getKey().item(), e.getValue());
				}
			}
		}

		/** The Spell Power school a staff of {@code element} raises (water, earth and air have none of their own: arcane). */
		private static Identifier school(String element) {
			return switch (element) {
				case "fire" -> net.spell_power.api.SpellSchools.FIRE.id;
				case "ice" -> net.spell_power.api.SpellSchools.FROST.id;
				case "lightning" -> net.spell_power.api.SpellSchools.LIGHTNING.id;
				case "restoration" -> net.spell_power.api.SpellSchools.HEALING.id;
				case "death", "blood" -> net.spell_power.api.SpellSchools.SOUL.id;
				default -> net.spell_power.api.SpellSchools.ARCANE.id;
			};
		}
	}
}
