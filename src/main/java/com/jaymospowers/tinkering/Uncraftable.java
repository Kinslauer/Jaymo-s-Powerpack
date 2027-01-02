package com.jaymospowers.tinkering;

import com.jaymospowers.armory.RetiredGear;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

/**
 * (0.8.124) Andy: no craftable diamond weapons. Vanilla's and Armory's recipes are switched off in data
 * (data/minecraft/recipe, tools/armory_assets.py); another mod's data pack may load after ours and win, so its
 * recipes are dropped by id as the recipe map is built ({@code mixin/UncraftableRecipeMixin}). Ids of mods that aren't
 * loaded simply never match.
 */
public final class Uncraftable {
	/** Balkon's WeaponMod: every diamond weapon (its netherite ones smith from these, so they're loot-only too). */
	static final Set<String> RECIPES = Set.of(
		"weaponmod:knife.diamond", "weaponmod:knife.diamond.a", "weaponmod:spear.diamond", "weaponmod:spear.diamond.a",
		"weaponmod:halberd.diamond", "weaponmod:battleaxe.diamond", "weaponmod:warhammer.diamond",
		"weaponmod:katana.diamond", "weaponmod:flail.diamond", "weaponmod:boomerang.diamond",
		"weaponmod:musketbayonet.diamond");

	/**
	 * (0.11.77) Andy: "all weapons should be forged". Balkon's stone and metal weapons are put together at the Tool
	 * Station from their heads instead ({@link WeaponParts}); the musket bayonet stays a musket and a knife put together.
	 */
	static final Set<String> FORGED = forged();
	/** (0.15.36) Andy: "All tools need crafting routes through jaymos": other mods' tools forged from heads instead. */
	static final Set<String> FORGED_TOOLS = Set.of("pantryforblockheads:knife");
	/**
	 * (0.16.24) Andy: "Leather needs tanning" (Kitchen's Hides): no leather from rabbit hides in the grid (Naturalist's
	 * data pack puts vanilla's recipe back over Kitchen's switch-off).
	 */
	static final Set<String> TANNED = Set.of("minecraft:leather");
	/**
	 * Horseman's Copper Horn calls a bound horse from anywhere and can teleport it there. Kingdoms' whistle already calls
	 * a horse that trusts you, from close by, on its own legs ({@code Bonding}), so the horn has no recipe.
	 */
	static final Set<String> HORSEMAN = Set.of("horseman:copper_horn");
	/**
	 * Icy's Better Horses' gear, upgraded saddle and handbook are replaced by Kingdoms' Equestrian system (only its cart
	 * and wheel stay craftable). Dropped here rather than via {@code fabric:false} recipe JSONs so the recipe registry
	 * never freezes with unbound holders referenced by advancements.
	 */
	static final Set<String> ICYS_HORSES = Set.of(
		"icys-better-horses:canister", "icys-better-horses:horse_hooves_gear", "icys-better-horses:horse_medkit_gear",
		"icys-better-horses:horse_stabilizer_gear", "icys-better-horses:stable_handbook",
		"icys-better-horses:upgraded_saddle");
	/**
	 * Andy (2026-11-15): Illuminated's flashlight "should only be found and available in the Future like all the guns"
	 * ({@code power/chrono/future/FutureFlashlights}).
	 */
	static final Set<String> FUTURE_ONLY = Set.of("illuminated:flashlight");
	/**
	 * Andy (Immersive Aircraft picks, 2026-12-23): the biplane is cut, "too modern for the pack". Its bamboo hopper recipe
	 * took two biplanes; Jaymo's Kingdoms gives the hopper one of its own (jaymoskingdoms:aircraft/bamboo_hopper).
	 */
	static final Set<String> AIRCRAFT_CUT = Set.of("immersive_aircraft:biplane", "immersive_aircraft:bamboo_hopper");

	/**
	 * (RPG Series) Rogues &amp; Warriors' and Archers' stone, iron and golden weapons are forged from heads
	 * ({@link WeaponParts}), and their diamond ones are loot only, like every diamond weapon (their netherite ones smith
	 * from those). Flint daggers and spears stay in the grid, as the flint hatchet does.
	 */
	static final Set<String> RPG_SERIES = rpgSeries();

	private static Set<String> rpgSeries() {
		Set<String> ids = new java.util.HashSet<>();
		// Bag of Holding: only a Mage's Enchanted Storage makes them (Kingdoms' StorageEnchanting)
		for (String bag : List.of("leather", "iron", "golden")) {
			ids.add("bagofholding:" + bag + "_bag_of_holding");
		}
		for (String weapon : List.of("dagger", "sickle", "double_axe", "glaive")) {
			for (String metal : List.of("iron", "golden", "diamond")) {
				ids.add("rogues:" + metal + "_" + weapon);
			}
		}
		ids.add("rogues:stone_double_axe");
		// (RPG Series patch 2) Andy: spells are learned on the skill web or from a trainer, so no Spell Binding Table
		ids.add("spell_engine:spell_binding_table");
		for (String metal : List.of("iron", "golden", "diamond")) {
			ids.add("archers:" + metal + "_spear");
		}
		return Set.copyOf(ids);
	}

	/** (0.16.18) Andy: "the wooden weapons should not be craftable". Balkon's wooden ones (Armory's and vanilla's are off in data). */
	static final Set<String> WOODEN = wooden();

	private static Set<String> wooden() {
		Set<String> ids = new java.util.HashSet<>();
		for (String weapon : List.of("knife", "spear", "halberd", "battleaxe", "warhammer", "katana", "flail", "boomerang", "musketbayonet")) {
			ids.add("weaponmod:" + weapon + ".wood");
			ids.add("weaponmod:" + weapon + ".wood.a");
		}
		return Set.copyOf(ids);
	}

	private static Set<String> forged() {
		Set<String> ids = new java.util.HashSet<>();
		for (String weapon : List.of("knife", "spear", "halberd", "battleaxe", "warhammer", "katana", "flail", "boomerang")) {
			for (String metal : List.of("stone", "iron", "gold", "copper")) {
				ids.add("weaponmod:" + weapon + "." + metal);
				ids.add("weaponmod:" + weapon + "." + metal + ".a");
			}
		}
		return Set.copyOf(ids);
	}

	private Uncraftable() {
	}

	/**
	 * (0.10.43) TaCZ's own modern guns, their ammo and attachments (its default gunpack's recipes) and the attachment
	 * bench: the pack only uses TaCZ for our flintlocks (armory/TaczGuns), whose recipes are jaymospowers:gun/... .
	 * (0.10.85) Andy: nothing modern at all, so every other TaCZ block and item too (ammo boxes, the ammo bench,
	 * targets, the statue, the poster); only the gun smith table (our Gunsmith's Bench) and its gunpowder recipe stay.
	 * (0.15.118) Andy didn't like our flintlocks, so they're gone and the gun smith table with them.
	 */
	static final List<String> PREFIXES = List.of("tacz:gun/", "tacz:ammo/", "tacz:attachments/", "tacz:misc/",
		// (0.20.85) Andy: "chemical X should not be acquirable": Mutant Monsters' four brewing recipes for it (the
		// only way to get it; it's in no loot table), so no mob can be turned into a mutant
		"mutantmonsters:brewing/",
		// Andy (Tinkers' picks): every metal melts except netherite. Ancient debris and its scrap still do, into the molten
		// debris manyullyn is alloyed with
		"tconstruct:smeltery/melting/metal/netherite/", "tconstruct:smeltery/alloys/molten_netherite");
	static final Set<String> TACZ = Set.of("tacz:attachment_workbench", "tacz:ammo_workbench", "tacz:iron_ammo_box",
		"tacz:gold_ammo_box", "tacz:diamond_ammo_box", "tacz:statue", "tacz:target", "tacz:target_minecart",
		"tacz:gun_smith_table");

	/**
	 * (0.16.3) Andy: no craftable planks (RLCraft's start, ground/FirstTools): a log is set down and split with an axe.
	 * Every crafting recipe named for planks goes, vanilla's, the Aether's and other mods' alike, but for {@link #STAINED}.
	 */
	static boolean planks(Holder.Reference<Recipe<?>> recipe) {
		String path = recipe.key().identifier().getPath();
		return recipe.value().getType() == RecipeType.CRAFTING && (path.endsWith("_planks") || path.contains("_planks_from_"))
			&& !STAINED.contains(recipe.key().identifier().toString());
	}

	/**
	 * Planks made from planks already split, stained or lacquered (Kingdoms' lacquered planks, and its woods of Feudal
	 * Chronicles' stained with a dye): no log is cut in the grid, so they stay. By id, as tags aren't in yet here.
	 */
	static final Set<String> STAINED = Set.of("jaymoskingdoms:red_lacquered_planks", "jaymoskingdoms:black_lacquered_planks",
		"jaymoskingdoms:woods/black_pine_planks", "jaymoskingdoms:woods/keyaki_planks", "jaymoskingdoms:woods/kiso_planks",
		"jaymoskingdoms:woods/red_maple_planks", "jaymoskingdoms:woods/dark_cedar_planks", "jaymoskingdoms:woods/weeping_willow_planks");

	/** What a grid recipe makes, or null for any other recipe (Tinker Station builds drop the grid recipes of what they make). */
	static @Nullable String result(Recipe<?> recipe) {
		net.minecraft.world.item.ItemStackTemplate result = recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped
			? ((com.jaymospowers.tinkering.mixin.GridShapedResultAccessor)shaped).jaymospowers$result()
			: recipe instanceof net.minecraft.world.item.crafting.ShapelessRecipe shapeless
				? ((com.jaymospowers.tinkering.mixin.GridShapelessResultAccessor)shapeless).jaymospowers$result() : null;
		return result == null ? null : result.typeHolder().unwrapKey().map(k -> k.identifier().toString()).orElse(null);
	}

	/**
	 * Andy (captive escapes, 2026-12-03): flint struck on iron replaces flint and steel ({@code ground/FlintAndIron}), so
	 * nothing makes it in the grid, vanilla's recipe or another mod's.
	 */
	static final Set<String> STRUCK_NOT_MADE = Set.of("minecraft:flint_and_steel");

	/**
	 * No diamond blades anywhere ({@link RetiredGear}): nothing makes one, and the netherite blades other mods smithed from
	 * them start from the iron one instead (ours: data/jaymospowers/recipe/blades). The last three were built from a diamond sword.
	 * By id, as tags aren't in yet here.
	 */
	static final Set<String> FROM_DIAMOND_BLADES = Set.of("weaponmod:katana.netherite", "weaponmod:knife.netherite",
		"rogues:netherite_dagger_smithing", "rogues:netherite_glaive_smithing", "paladins:netherite_claymore_smithing",
		"vanillaconstructs:netherite_dagger_smithing", "magistuarmory:netherite_bastardsword_smithing",
		"magistuarmory:netherite_claymore_smithing", "magistuarmory:netherite_estoc_smithing",
		"magistuarmory:netherite_flamebladedsword_smithing", "magistuarmory:netherite_katzbalger_smithing",
		"magistuarmory:netherite_shortsword_smithing", "magistuarmory:netherite_stylet_smithing",
		"magistuarmory:netherite_zweihander_smithing",
		"magistuarmory:diamond_guisarme", "magistuarmory:diamond_ranseur", "vanillaconstructs:diamond_multitool");

	/** Asked of what a recipe makes, and of its id: {@link #result} reads only grid recipes, and Epic Knights smiths its diamond flame-bladed sword. */
	private static boolean retired(@Nullable String made) {
		return made != null && BuiltInRegistries.ITEM.getOptional(Identifier.parse(made)).filter(RetiredGear::retired).isPresent();
	}

	public static boolean keeps(Holder.Reference<Recipe<?>> recipe) {
		String id = recipe.key().identifier().toString();
		String made = result(recipe.value());
		if (made != null && (ToolBuilds.MADE.contains(made) || STRUCK_NOT_MADE.contains(made))
			|| retired(made) || retired(id)) {
			return false;
		}
		return !planks(recipe) && !FROM_DIAMOND_BLADES.contains(id) && !RECIPES.contains(id) && !FORGED.contains(id) && !WOODEN.contains(id) && !FORGED_TOOLS.contains(id) && !TANNED.contains(id) && !HORSEMAN.contains(id) && !ICYS_HORSES.contains(id) && !FUTURE_ONLY.contains(id) && !AIRCRAFT_CUT.contains(id) && !TACZ.contains(id) && !RPG_SERIES.contains(id) && PREFIXES.stream().noneMatch(id::startsWith)
			&& !com.jaymospowers.compat.ButterfingersFuture.factionOnly(id);
	}
}
