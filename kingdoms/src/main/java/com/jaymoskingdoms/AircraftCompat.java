package com.jaymoskingdoms;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Aircraft (mod id {@value #MOD}, by Conczin / Luke100000, GPL-3.0-only; the pack ships its 26.3 port from
 * {@code ports/immersive-aircraft} under its own name) fitted to the pack, by registry id and reflection with no compile
 * dependency, from Andy's picks (2026-12-23):
 * <ul>
 * <li>No biplane ("too modern for the pack"): it has no recipe (Powers' {@code Uncraftable}), isn't in the creative tab
 * ({@link #register}) or its icon ({@code mixin/aircraft}), and nobody sells it. The bamboo hopper, which was built from two
 * biplanes, is built from two propellers instead ({@code data/jaymoskingdoms/recipe/aircraft/bamboo_hopper.json}).</li>
 * <li>Its iron parts are forged at the Tinker Station (Powers' {@code ToolBuilds}) or bought from a steam town's tinkers
 * ({@link #steamTinker}); its wood, copper and cloth parts stay on the grid.</li>
 * <li>Steam town aeronauts sell the gyrodyne, the quadrocopter (a builder's hover), the airship and the bamboo hopper
 * ({@link #steamAeronaut}); fishermen in towns by the water sell the hopper, which lands on it ({@link #fisherman}).</li>
 * <li>Coke from the steam towns' coke yards is its best fuel ({@link #FUEL}).</li>
 * <li>Its bombs break blocks, as the ships' bomb hatches do ({@code weaponsAreDestructive}).</li>
 * <li>It flies in our wind ({@link AircraftWinds}), and a wreck hurts everyone aboard and scatters its parts
 * ({@link AircraftWrecks}).</li>
 * <li>It flies only in the Overworld, the Nether, the Cloud Sea and the Aether ({@link #SKIES}): never into deep space or
 * on the Moon, where there's no air to fly on.</li>
 * </ul>
 * Its keys and its electronic gyroscope's HUD are fitted on the client ({@code client/KeyLive}, {@code client/mixin/aircraft}).
 * Inert while the mod is absent.
 */
public final class AircraftCompat {
	public static final String MOD = "immersive_aircraft";
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);
	/** Its settings ({@code immersive_aircraft.config.Config}). */
	static final String CONFIG = "immersive_aircraft.config.Config";
	/** Its creative tab. */
	static final Identifier TAB = Identifier.fromNamespaceAndPath(MOD, "group");
	/** The cut aircraft. */
	static final Identifier BIPLANE = Identifier.fromNamespaceAndPath(MOD, "biplane");
	/** Where it flies (dimension ids); every other dimension refuses it. */
	static final Set<String> SKIES = Set.of("minecraft:overworld", "minecraft:the_nether", "jaymospowers:cloud_sea", "jaymospowers:aether");
	/** Fuel ticks for an engine: coke burns twice as long as coal, a block of it nine times that (the furnace's own measures). */
	static final Map<String, Integer> FUEL = Map.of("jaymospowers:coal_coke", 3200, "jaymospowers:coal_coke_block", 32000);

	// ---- prices (emeralds' worth; the town's coin when the trade opens) ----
	/** A steam tinker's iron parts: hull, propeller, sturdy pipes, industrial gears, landing gear, bomb bay, steel boiler, hull plating. */
	static final List<Ware> TINKER_PARTS = List.of(new Ware("hull", 8), new Ware("propeller", 6), new Ware("sturdy_pipes", 5),
		new Ware("industrial_gears", 6), new Ware("improved_landing_gear", 7), new Ware("bomb_bay", 10), new Ware("steel_boiler", 16),
		new Ware("hull_reinforcement", 14));
	/** An aeronaut's aircraft. */
	static final List<Ware> AERONAUT_CRAFT = List.of(new Ware("gyrodyne", 18), new Ware("quadrocopter", 24), new Ware("bamboo_hopper", 28),
		new Ware("airship", 32));
	/** A fisherman's bamboo hopper, by the water. */
	static final int FISHER_HOPPER = 32;
	/** A part sells this many times a day, an aircraft once; the trader's experience and price rise. */
	static final int PART_USES = 4, CRAFT_USES = 1, XP = 5;
	static final float PRICE_MULT = 0.05F;

	/** One of its items on a stall, by path, at a price. */
	record Ware(String path, int price) {
	}

	private AircraftCompat() {
	}

	static void register() {
		if (!LOADED) {
			return;
		}
		tune();
		AircraftFlights.register();
		ServerLifecycleEvents.SERVER_STARTED.register(AircraftCompat::skies);
		CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, TAB)).register(output -> {
			output.getDisplayStacks().removeIf(AircraftCompat::biplane);
			output.getSearchTabStacks().removeIf(AircraftCompat::biplane);
		});
	}

	static boolean biplane(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(BIPLANE);
	}

	/** Whether {@code entity} is one of its aircraft (or anything else it adds). */
	public static boolean aircraft(@Nullable Entity entity) {
		return entity != null && MOD.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace());
	}

	// ---- its settings ----------------------------------------------------------------------------------------------------

	/** Its settings object, or null if it couldn't be reached. */
	private static @Nullable Object config() {
		try {
			return Class.forName(CONFIG).getMethod("getInstance").invoke(null);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Immersive Aircraft's settings couldn't be reached: {}", e.toString());
			return null;
		}
	}

	/** Bombs that break blocks, coke as fuel, and no pilot-only crash hurt: set on both sides at start (they aren't written back to its file). */
	@SuppressWarnings("unchecked")
	static void tune() {
		Object config = config();
		if (config == null) {
			return;
		}
		try {
			Class<?> type = config.getClass();
			type.getField("weaponsAreDestructive").setBoolean(config, true);
			// a crash hurts everyone aboard our way (AircraftWrecks), so its own pilot-only crash hurt is off
			type.getField("crashDamage").setFloat(config, 0.0F);
			Field fuel = type.getField("fuelList");
			Map<String, Integer> fuels = new HashMap<>((Map<String, Integer>)fuel.get(config));
			fuels.putAll(FUEL);
			fuel.set(config, fuels);
		} catch (ReflectiveOperationException | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Immersive Aircraft's settings couldn't be changed: {}", e.toString());
		}
	}

	/**
	 * Where it flies: every dimension the server has, allowed only if it's one of {@link #SKIES} (it allows any dimension
	 * its list doesn't name, so each is named).
	 */
	private static void skies(MinecraftServer server) {
		Object config = config();
		if (config == null) {
			return;
		}
		Map<String, Boolean> valid = new HashMap<>();
		for (ResourceKey<Level> key : server.levelKeys()) {
			String id = key.identifier().toString();
			valid.put(id, SKIES.contains(id));
		}
		try {
			config.getClass().getField("validDimensions").set(config, valid);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Immersive Aircraft's dimensions couldn't be set: {}", e.toString());
		}
	}

	// ---- who sells it ----------------------------------------------------------------------------------------------------

	private static @Nullable Item item(String path) {
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(MOD, path));
		return item == Items.AIR ? null : item;
	}

	private static void sell(List<MerchantOffer> out, List<Ware> wares, int uses) {
		for (Ware ware : wares) {
			Item item = item(ware.path());
			if (item != null) {
				out.add(new MerchantOffer(new ItemCost(Items.EMERALD, ware.price()), new ItemStack(item), uses, XP, PRICE_MULT));
			}
		}
	}

	/** A steam town tinker's stall ({@link SteamTrades}): the iron parts. */
	static void steamTinker(List<MerchantOffer> out) {
		if (LOADED) {
			sell(out, TINKER_PARTS, PART_USES);
		}
	}

	/** A steam town aeronaut's stall ({@link SteamTrades}): the aircraft. */
	static void steamAeronaut(List<MerchantOffer> out) {
		if (LOADED) {
			sell(out, AERONAUT_CRAFT, CRAFT_USES);
		}
	}

	/** A settlement fisherman's stall ({@link FrontierWear#offers}): the bamboo hopper, in a town by the water or an island haven. */
	static void fisherman(ServerLevel level, Faction f, MerchantOffers offers) {
		if (!LOADED) {
			return;
		}
		Item hopper = item("bamboo_hopper");
		if (hopper == null || offers.stream().anyMatch(o -> o.getResult().is(hopper))) {
			return;
		}
		boolean island = Heritage.Kind.TIDEBORN.key().equals(Havens.of(level.getServer(), f));
		if (island || Havens.shore(level, f.seat())) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, FISHER_HOPPER), new ItemStack(hopper), CRAFT_USES, XP, PRICE_MULT));
		}
	}
}
