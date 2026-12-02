package com.jaymospowers.compat;

import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Butterfingers (mod id {@code vectorbots}) belongs to the Los Perrito survivors of the Chrono future
 * (docs/Butterfingers-Faction-Plan.md). Andy, 2026-11-29: "make all this unnacessbile though creative like tacz guns":
 * its creative tab isn't shown and none of its items are in any other tab or the search, as with TaCZ
 * ({@code armory/TaczGuns#hideModern}); JEI is {@code client/jei/ButterfingersHiddenJei}. Its machines stay in the game.
 * <p>
 * Andy, same day: everything but the machines players may build is "faction only, players can acquire and ride them but
 * never build", so those recipes are dropped as the recipe map is built ({@link #FACTION_ONLY}, through
 * {@code tinkering/Uncraftable}). Sentry Turret, Missile Battery, Spider Quad, cameras and monitor, Servo Arm and Crop Bot
 * keep Butterfingers' own recipes.
 */
public final class ButterfingersFuture {
	/** Butterfingers' namespace: its items, its creative tab and its recipes. */
	public static final String NAMESPACE = "vectorbots";
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(NAMESPACE);

	/** Recipe ids (all {@code vectorbots:}) players never craft: the survivors field these, and players trade for them. */
	public static final Set<String> FACTION_ONLY = Set.of(
		// ridden mechs, their gun and blade, and the walking Nightjars and mortar quad
		"cradle", "cradle_vanguard", "cradle_fa", "cradle_h", "longhammer", "longhammer_drum", "longknife",
		"nightjar", "nightjar_mk2", "spider_quad_mortar",
		// rail and relays
		"locomotive", "cargo_car", "gun_car", "tail_car", "monorail", "station", "relay_tower", "orbiting_dish",
		// remote control and mines
		"control_pod", "terminal", "proximity_mine",
		// the UDF Combat Jacket set, its ammo and its upgrades
		"combat_jacket", "combat_jacket_rigged", "udf_helmet", "udf_visor_helmet", "udf_helmet_from_visor", "exo_frame",
		"shoulder_rig", "jacket_cell", "jacket_cell_recharge", "exo_rounds", "exo_clip", "exo_grenade",
		"armor_plate_1", "armor_plate_2", "armor_plate_3", "jump_jet_1", "jump_jet_2", "jump_jet_3",
		"targeting_core_1", "targeting_core_2", "autocannon_kit", "heavy_cannon_kit", "heavy_cannon_kit_3",
		"scatter_rifle_kit", "marksman_rifle_kit",
		// machine kits
		"mine_layer_kit", "forester_kit", "mortar_kit", "vanguard_kit");

	private ButterfingersFuture() {
	}

	public static void init() {
		if (!LOADED) {
			return;
		}
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			Identifier key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
			if (key != null && NAMESPACE.equals(key.getNamespace())) {
				// an empty tab isn't shown at all
				output.getDisplayStacks().clear();
				output.getSearchTabStacks().clear();
				return;
			}
			output.getDisplayStacks().removeIf(ButterfingersFuture::hidden);
			output.getSearchTabStacks().removeIf(ButterfingersFuture::hidden);
		});
	}

	/** Any Butterfingers item: kept out of the creative tabs, the search and JEI. */
	public static boolean hidden(ItemStack stack) {
		return NAMESPACE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
	}

	/**
	 * Whether {@code player} may craft {@code made} here: Butterfingers' machines only in the future (a machine brought
	 * back still places and works in the present). Anything else, yes.
	 */
	public static boolean mayCraft(net.minecraft.world.entity.player.@org.jspecify.annotations.Nullable Player player, ItemStack made) {
		if (!LOADED || made.isEmpty() || !hidden(made)) {
			return true;
		}
		return player != null && player.level().dimension() == com.jaymospowers.power.chrono.future.Future.FUTURE;
	}

	/** A Butterfingers recipe players never craft ({@link #FACTION_ONLY}). */
	public static boolean factionOnly(String recipeId) {
		return recipeId.startsWith(NAMESPACE + ":") && FACTION_ONLY.contains(recipeId.substring(NAMESPACE.length() + 1));
	}
}
