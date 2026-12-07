package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.PowerInventoryTab;
import com.jaymospowers.client.hud.TipCard;
import com.jaymospowers.client.menu.MenuTabs;
import com.jaymospowers.client.tinkering.TableAreas;
import com.jaymospowers.tinkering.PartBuilderMenu;
import com.jaymospowers.tinkering.PartType;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.ToolPartItem;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import com.jaymospowers.tinkering.WeaponPartItem;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymospowers.tinkering.smeltery.CastItem;
import com.jaymospowers.tinkering.smeltery.Melting;
import com.jaymospowers.tinkering.smeltery.Molten;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * (0.11.31) JEI shows how Tinkering's things are made: parts at the Part Builder, tools at the Tool Station, metal parts,
 * ingots and casts poured at the casting table, blocks at the basin, what melts into what in the smeltery and its
 * alloys. Every recipe is read off the machines' own rules ({@link PartBuilderMenu}, {@link ToolStats}, {@link Melting}),
 * so what JEI shows is what they make. Only loaded by JEI (the {@code jei_mod_plugin} entrypoint).
 */
public final class TinkeringJei implements IModPlugin {
	static final IRecipeType<SimpleCategory.Recipe> PART_BUILDER = type("part_builder"), TOOL_STATION = type("tool_station"),
		CASTING = type("casting"), CASTING_BASIN = type("casting_basin"), MELTING = type("melting"), ALLOYING = type("alloying");

	private static IRecipeType<SimpleCategory.Recipe> type(String id) {
		return IRecipeType.create(JaymosPowers.MOD_ID, id, SimpleCategory.Recipe.class);
	}

	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("tinkering");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
		registration.addRecipeCategories(
			new SimpleCategory(gui, PART_BUILDER, title("part_builder"), Tinkering.PART_BUILDER, 1),
			new SimpleCategory(gui, TOOL_STATION, title("tool_station"), Tinkering.TOOL_STATION, 0),
			new SimpleCategory(gui, CASTING, title("casting"), Tinkering.CASTING_TABLE, 2),
			new SimpleCategory(gui, CASTING_BASIN, title("casting_basin"), Tinkering.CASTING_BASIN, 1),
			new SimpleCategory(gui, MELTING, title("melting"), Tinkering.SMELTERY, 1),
			new SimpleCategory(gui, ALLOYING, title("alloying"), Tinkering.SMELTERY, 3));
	}

	@Override
	public void registerGuiHandlers(IGuiHandlerRegistration registration) {
		// the tables' side panels, the character menu bar/side list, active top-right tip cards and inventory edge tabs:
		// JEI's item list and search bar go around them, not over them
		registration.addGenericGuiContainerHandler(AbstractContainerScreen.class, new IGuiContainerHandler<AbstractContainerScreen<?>>() {
			@Override
			public List<Rect2i> getGuiExtraAreas(AbstractContainerScreen<?> screen) {
				List<Rect2i> areas = new ArrayList<>();
				if (screen instanceof TableAreas table) {
					areas.addAll(table.extraAreas());
				}
				areas.addAll(MenuTabs.jeiExclusionAreas(screen));
				if (TipCard.busy()) {
					int w = Math.min(168, screen.width);
					areas.add(new Rect2i(screen.width - w, 0, w, 88));
				}
				if (screen instanceof InventoryScreen) {
					for (AbstractWidget widget : Screens.getWidgets(screen)) {
						if (widget instanceof PowerInventoryTab && widget.visible) {
							areas.add(new Rect2i(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
						}
					}
				}
				return areas;
			}
		});
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		registration.addCraftingStation(PART_BUILDER, Tinkering.PART_BUILDER);
		registration.addCraftingStation(TOOL_STATION, Tinkering.TOOL_STATION);
		registration.addCraftingStation(TOOL_STATION, com.jaymospowers.tinkering.table.Tables.TOOL_FORGE);
		registration.addCraftingStation(CASTING, Tinkering.CASTING_TABLE);
		registration.addCraftingStation(CASTING_BASIN, Tinkering.CASTING_BASIN);
		registration.addCraftingStation(MELTING, Tinkering.SMELTERY);
		registration.addCraftingStation(MELTING, com.jaymospowers.tinkering.smeltery.SmelteryExtras.MELTER);
		registration.addCraftingStation(ALLOYING, Tinkering.SMELTERY);
		registration.addCraftingStation(ALLOYING, com.jaymospowers.tinkering.smeltery.SmelteryExtras.ALLOYER);
		registration.addCraftingStation(MELTING, com.jaymospowers.tinkering.smeltery.SmelteryExtras.FOUNDRY);
		registration.addCraftingStation(mezz.jei.api.constants.RecipeTypes.CRAFTING, com.jaymospowers.tinkering.table.Tables.CRAFTING_STATION);
	}

	/** The Crafting Station takes a crafting recipe's "+" like a crafting table: its grid is filled from the player's inventory. */
	@Override
	public void registerRecipeTransferHandlers(mezz.jei.api.registration.IRecipeTransferRegistration registration) {
		registration.addRecipeTransferHandler(com.jaymospowers.tinkering.table.CraftingStationMenu.class,
			com.jaymospowers.tinkering.table.Tables.CRAFTING_STATION_MENU, mezz.jei.api.constants.RecipeTypes.CRAFTING,
			com.jaymospowers.tinkering.table.CraftingStationMenu.GRID_START, com.jaymospowers.tinkering.table.CraftingStationMenu.GRID,
			com.jaymospowers.tinkering.table.CraftingStationMenu.PLAYER_START,
			com.jaymospowers.tinkering.table.CraftingStationMenu.PLAYER_END - com.jaymospowers.tinkering.table.CraftingStationMenu.PLAYER_START);
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		// every item once: which material it is, what it melts into, which cast shape it has
		Map<TinkerMaterial, List<ItemStack>> materials = new EnumMap<>(TinkerMaterial.class);
		Map<Molten, List<ItemStack>> melts = new EnumMap<>(Molten.class);
		List<SimpleCategory.Recipe> melting = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			TinkerMaterial material = TinkerMaterial.of(stack);
			if (material != null) {
				materials.computeIfAbsent(material, m -> new ArrayList<>()).add(stack);
			}
			if (!(item instanceof ToolPartItem) && !(item instanceof WeaponPartItem)) {
				melted(stack, melting, melts);
			}
		}
		for (PartType part : PartType.values()) {
			for (TinkerMaterial material : TinkerMaterial.values()) {
				if (Molten.of(material) != null && material.makes(part.kind)) {
					melted(ToolPartItem.of(part, material, 1), melting, melts);
				}
			}
		}
		for (WeaponParts.Kind kind : WeaponParts.loaded()) {
			WeaponParts.castResults(kind).forEach(head -> melted(head, melting, melts));
		}

		List<SimpleCategory.Recipe> parts = partBuilder(materials);
		weaponHeads(parts, materials);
		SimpleCategory.addRecipes(registration, PART_BUILDER, parts);
		List<SimpleCategory.Recipe> tools = toolStation();
		weaponAssembly(tools);
		kitBuilds(tools);
		SimpleCategory.addRecipes(registration, TOOL_STATION, tools);
		SimpleCategory.addRecipes(registration, CASTING, casting());
		SimpleCategory.addRecipes(registration, CASTING_BASIN, basin());
		SimpleCategory.addRecipes(registration, MELTING, melting);
		SimpleCategory.addRecipes(registration, ALLOYING, alloying(melts));
		// (0.18.55) the far worlds' routes: the field anvil, and each world's first metal
		registration.addIngredientInfo(com.jaymospowers.power.zfighter.farworld.FarWorlds.FIELD_ANVIL, Component.translatable("jei.jaymospowers.field_anvil"));
		for (com.jaymospowers.power.zfighter.farworld.FarWorld world : com.jaymospowers.power.zfighter.farworld.FarWorld.values()) {
			registration.addIngredientInfo(world.ingot(), Component.translatable("jei.jaymospowers.first_metal." + world.molten.id));
		}
		// Andy's TFC Hardrock picks: the rock-and-ore tools (ground/Panning)
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.PROSPECTOR_PICK, Component.translatable("jei.jaymospowers.prospector_pick"));
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.PAN, Component.translatable("jei.jaymospowers.pan"));
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.SLUICE, Component.translatable("jei.jaymospowers.sluice"));
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.SUPPORT_BEAM, Component.translatable("jei.jaymospowers.support_beam"));
		// scrubbing in water (core/wet/Scrubbing)
		registration.addIngredientInfo(com.jaymospowers.core.wet.Scrubbing.STRAW_WISP, Component.translatable("jei.jaymospowers.straw_wisp"));
		// Hardrock parts left out of the first patch: rough travel, rumours, rivers
		registration.addIngredientInfo(com.jaymospowers.rough.SleepingBag.SLEEPING_BAG_ITEM, Component.translatable("jei.jaymospowers.sleeping_bag"));
		registration.addIngredientInfo(com.jaymospowers.rough.Hammock.HAMMOCK_ITEM, Component.translatable("jei.jaymospowers.hammock"));
		registration.addIngredientInfo(com.jaymospowers.rough.ParagliderItem.PARAGLIDER, Component.translatable("jei.jaymospowers.paraglider"));
		registration.addIngredientInfo(com.jaymospowers.rough.HotAirBalloon.ITEM, Component.translatable("jei.jaymospowers.hot_air_balloon"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.ICE, Component.translatable("jei.jaymospowers.river_ice"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.EMERALD, Component.translatable("jei.jaymospowers.vein_rumour"));
		// (Andy: "They all need jei info": the rest of Hardrock patches 6 and 7, dogs that learn and washing off the smell)
		registration.addIngredientInfo(net.minecraft.world.item.Items.BONE, Component.translatable("jei.jaymospowers.dogs_learn"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.WATER_BUCKET, Component.translatable("jei.jaymospowers.smell"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.CAULDRON, Component.translatable("jei.jaymospowers.smell"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.DIAMOND, Component.translatable("jei.jaymospowers.old_world_diamond"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.NETHERITE_SCRAP, Component.translatable("jei.jaymospowers.old_world_netherite"));
		// (Havens patch 5) the kings' weapon heads: where each is taken
		for (String part : WeaponParts.KINGS) {
			WeaponParts.Kind kind = WeaponParts.KINDS.get(part);
			if (kind != null && kind.loaded()) {
				registration.addItemStackInfo(WeaponParts.heads(kind).getFirst(), Component.translatable("jei.jaymospowers.king_head." + part));
			}
		}
		// (0.20.18) the patrons' weapon heads: which champion drops each
		for (String part : WeaponParts.PATRONS) {
			WeaponParts.Kind kind = WeaponParts.KINDS.get(part);
			if (kind != null && kind.loaded()) {
				registration.addItemStackInfo(WeaponParts.heads(kind).getFirst(), Component.translatable("jei.jaymospowers.patron_head." + part));
			}
		}
		// (0.21.19) the Banes' weapon heads: taken from a Bane ended with its marks
		for (String part : WeaponParts.BANES) {
			WeaponParts.Kind kind = WeaponParts.KINDS.get(part);
			if (kind != null && kind.loaded()) {
				registration.addItemStackInfo(WeaponParts.heads(kind).getFirst(), Component.translatable("jei.jaymospowers.bane_head." + part));
			}
		}
	}

	/** A pattern and enough of a material: each part of each material that's shaped here (metal parts are cast). */
	private static List<SimpleCategory.Recipe> partBuilder(Map<TinkerMaterial, List<ItemStack>> materials) {
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (PartType part : PartType.values()) {
			for (TinkerMaterial material : TinkerMaterial.values()) {
				List<ItemStack> items = materials.get(material);
				if (material.cast && !part.builderOnly || !material.makes(part.kind) || items == null) {
					continue;
				}
				List<ItemStack> needed = items.stream().map(s -> s.copyWithCount(PartBuilderMenu.itemsNeeded(part, s))).toList();
				recipes.add(new SimpleCategory.Recipe(List.of(List.of(new ItemStack(Tinkering.PATTERN)), needed),
					List.of(ToolPartItem.of(part, material, 1)), List.of(note("part_builder.cost", part.cost))));
			}
		}
		return recipes;
	}

	/** Each tool, shown in each head material with every part of that material (any mix of materials works). */
	private static List<SimpleCategory.Recipe> toolStation() {
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (ToolType type : ToolType.values()) {
			PartType.Kind first = type.parts.getFirst().part().kind;
			for (TinkerMaterial material : TinkerMaterial.values()) {
				// (armour: no stone platings, they're only moulds for casts)
				if (!material.makes(first) || type.style == ToolType.Style.ARMOR && material.plating() == null) {
					continue;
				}
				List<List<ItemStack>> inputs = new ArrayList<>();
				List<TinkerMaterial> used = new ArrayList<>();
				for (ToolType.Slot slot : type.parts) {
					// (0.15.x) a bow's limbs and grip, an arrow's shaft... each take what they can be made of
					TinkerMaterial made = material.makes(slot.part().kind) ? material : ToolStats.defaultFor(slot.part().kind);
					inputs.add(List.of(ToolPartItem.of(slot.part(), made, 1)));
					used.add(made);
				}
				ItemStack built = ToolStats.build(type, used);
				built.setCount(type.ranged.yield());
				recipes.add(new SimpleCategory.Recipe(inputs, List.of(built), List.of()));
				if (type.style == ToolType.Style.ARMOR) {
					// the travelers' piece: the plating on a leather maille
					recipes.add(new SimpleCategory.Recipe(List.of(inputs.getFirst(), List.of(ToolPartItem.of(PartType.MAILLE, TinkerMaterial.LEATHER, 1))),
						List.of(ToolStats.build(type, List.of(material, TinkerMaterial.LEATHER))), List.of()));
				}
			}
		}
		return recipes;
	}

	/** Liquid poured over a cast (a part, an ingot, a nugget), and gold over an item to make the cast of its shape. */
	private static List<SimpleCategory.Recipe> casting() {
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (Map.Entry<CastItem.Shape, Item> cast : Tinkering.CASTS.entrySet()) {
			if (cast.getKey() == CastItem.Shape.WEAPON) {
				weaponCasting(recipes);
				continue;
			}
			ItemStack castStack = new ItemStack(cast.getValue());
			for (Molten molten : Molten.values()) {
				ItemStack result = Melting.tableResult(castStack, molten);
				if (result != null && !result.isEmpty()) {
					recipes.add(new SimpleCategory.Recipe(List.of(List.of(castStack)), List.of(result),
						List.of(pour(Melting.tableAmount(castStack, molten), molten), note("casting.kept"))));
				}
			}
			List<ItemStack> shaped = new ArrayList<>();
			CastItem.Shape shape = cast.getKey();
			if (shape.part != null) {
				for (TinkerMaterial material : TinkerMaterial.values()) {
					if (material.makes(shape.part.kind)) {
						shaped.add(ToolPartItem.of(shape.part, material, 1));
					}
				}
			} else {
				for (Item item : BuiltInRegistries.ITEM) {
					ItemStack stack = new ItemStack(item);
					if (!(item instanceof CastItem) && CastItem.Shape.of(stack) == shape) {
						shaped.add(stack);
					}
				}
			}
			if (!shaped.isEmpty()) {
				recipes.add(new SimpleCategory.Recipe(List.of(shaped), List.of(castStack),
					List.of(pour(Melting.tableAmount(shaped.getFirst(), Molten.GOLD), Molten.GOLD), note("casting.used_up"))));
			}
		}
		return recipes;
	}

	/** (0.11.77) Each weapon head: gold over any of them makes its cast, and metal over the cast makes the head. */
	private static void weaponCasting(List<SimpleCategory.Recipe> recipes) {
		for (WeaponParts.Kind kind : WeaponParts.loaded()) {
			if (WeaponParts.king(kind)) {
				// (Havens patch 5) a king's head has no cast: it's taken from him (its info page says where)
				continue;
			}
			ItemStack castStack = WeaponParts.cast(kind);
			// (0.17.110) Sora's Dagger Blade: a rose gold cast that breaks after its one iron blade
			boolean soras = kind.part().equals(WeaponParts.SORAS_DAGGER_BLADE);
			for (Molten molten : Molten.values()) {
				ItemStack result = WeaponParts.castResult(kind, molten);
				if (result != null) {
					recipes.add(new SimpleCategory.Recipe(List.of(List.of(castStack)), List.of(result),
						List.of(pour(kind.mb(), molten), note(soras ? "casting.breaks" : "casting.kept"))));
				}
			}
			List<ItemStack> heads = WeaponParts.heads(kind);
			Molten castMetal = heads.isEmpty() ? Molten.GOLD : Melting.castMetal(heads.getFirst());
			recipes.add(new SimpleCategory.Recipe(List.of(heads), List.of(castStack),
				List.of(pour(Molten.INGOT, castMetal), note("casting.used_up"))));
		}
	}

	/** (0.11.77) Stone weapon heads at the Part Builder. */
	private static void weaponHeads(List<SimpleCategory.Recipe> recipes, Map<TinkerMaterial, List<ItemStack>> materials) {
		List<ItemStack> stone = new ArrayList<>();
		materials.forEach((material, items) -> {
			if (PartBuilderMenu.shapesWeapons(material)) {
				stone.addAll(items);
			}
		});
		if (stone.isEmpty()) {
			return;
		}
		for (WeaponParts.Kind kind : WeaponParts.shaped()) {
			List<ItemStack> needed = stone.stream().map(s -> s.copyWithCount(PartBuilderMenu.itemsNeeded(kind.stoneCost(), s))).toList();
			recipes.add(new SimpleCategory.Recipe(List.of(List.of(new ItemStack(Tinkering.PATTERN)), needed),
				List.of(WeaponPartItem.of(kind, WeaponParts.Metal.STONE, 1)), List.of(note("part_builder.cost", kind.stoneCost()))));
		}
	}

	/** Tools and kit from parts and a plain bit or two ({@link com.jaymospowers.tinkering.ToolBuilds}): each part in the materials it may be. */
	private static void kitBuilds(List<SimpleCategory.Recipe> recipes) {
		for (com.jaymospowers.tinkering.ToolBuilds.Build build : com.jaymospowers.tinkering.ToolBuilds.BUILDS) {
			if (!build.loaded()) {
				continue;
			}
			List<List<ItemStack>> inputs = new ArrayList<>();
			for (com.jaymospowers.tinkering.ToolBuilds.Part part : build.parts()) {
				List<ItemStack> any = new ArrayList<>();
				for (TinkerMaterial material : TinkerMaterial.values()) {
					if (material.makes(part.type().kind) && com.jaymospowers.tinkering.ToolBuilds.takes(part.family(), material)) {
						any.add(ToolPartItem.of(part.type(), material, 1));
					}
				}
				inputs.add(any);
			}
			for (com.jaymospowers.tinkering.ToolBuilds.Bit bit : build.bits()) {
				inputs.add(bit.examples());
			}
			List<ItemStack> out = new ArrayList<>();
			if (build.output().equals("jaymoskitchen:oak_plow")) {
				for (String wood : com.jaymospowers.tinkering.ToolBuilds.PLOUGH_WOODS) {
					net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", wood + "_plow"))
						.ifPresent(i -> out.add(new ItemStack(i)));
				}
			} else {
				out.add(new ItemStack(build.item()));
			}
			recipes.add(new SimpleCategory.Recipe(inputs, out, List.of()));
		}
	}

	/** (0.11.77) Each weapon from its head (every metal it comes in) and the parts its kind takes, any material. */
	private static void weaponAssembly(List<SimpleCategory.Recipe> recipes) {
		Map<PartType, List<ItemStack>> anyMaterial = new EnumMap<>(PartType.class);
		for (PartType part : PartType.values()) {
			for (TinkerMaterial material : TinkerMaterial.values()) {
				if (material.makes(part.kind)) {
					anyMaterial.computeIfAbsent(part, p -> new ArrayList<>()).add(ToolPartItem.of(part, material, 1));
				}
			}
		}
		for (WeaponParts.Kind kind : WeaponParts.loaded()) {
			for (ItemStack head : WeaponParts.heads(kind)) {
				ItemStack weapon = WeaponPartItem.weapon(head);
				if (weapon == null) {
					continue;
				}
				List<List<ItemStack>> inputs = new ArrayList<>();
				inputs.add(List.of(head));
				for (PartType part : kind.assembly().parts) {
					inputs.add(anyMaterial.get(part));
				}
				// (0.18.50) a plain item beside the head: the Sealed Helm's glass block
				if (kind.assembly().extra != null) {
					inputs.add(List.of(new ItemStack(kind.assembly().extra)));
				}
				recipes.add(new SimpleCategory.Recipe(inputs, List.of(weapon), List.of()));
			}
		}
	}

	private static List<SimpleCategory.Recipe> basin() {
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (Molten molten : Molten.values()) {
			Melting.BasinResult result = Melting.basinResult(molten);
			if (result != null) {
				recipes.add(new SimpleCategory.Recipe(List.of(), List.of(result.result()), List.of(pour(result.amount(), molten))));
			}
		}
		return recipes;
	}

	/** One item into the smeltery: what it melts into (and it's a source of that liquid for the alloys). */
	private static void melted(ItemStack stack, List<SimpleCategory.Recipe> recipes, Map<Molten, List<ItemStack>> melts) {
		Melting.Result result = Melting.of(stack);
		if (result == null) {
			return;
		}
		// (0.13) one line for each liquid it gives (gear of two metals melts into both)
		List<Component> notes = new ArrayList<>();
		for (Melting.Input part : result.parts()) {
			melts.computeIfAbsent(part.molten(), m -> new ArrayList<>()).add(stack);
			notes.add(note("melting.into", Molten.amount(part.amount(), part.molten().metal()), part.molten().displayName()));
		}
		recipes.add(new SimpleCategory.Recipe(List.of(List.of(stack)), List.of(), notes));
	}

	/** Liquids mixed in the smeltery: each input slot shows what melts into that liquid; the alloy's ingot comes out. */
	private static List<SimpleCategory.Recipe> alloying(Map<Molten, List<ItemStack>> melts) {
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (Melting.Alloy alloy : Melting.ALLOYS) {
			List<List<ItemStack>> inputs = new ArrayList<>();
			List<Component> notes = new ArrayList<>();
			for (Melting.Input input : alloy.inputs()) {
				inputs.add(melts.getOrDefault(input.molten(), List.of()));
				notes.add(note("alloying.in", Molten.amount(input.amount(), false), input.molten().displayName()));
			}
			notes.add(note("alloying.out", Molten.amount(alloy.amount(), false), alloy.output().displayName()));
			Item ingot = Tinkering.ALLOY_INGOTS.get(alloy.output());
			recipes.add(new SimpleCategory.Recipe(inputs, ingot == null ? List.of() : List.of(new ItemStack(ingot)), notes));
		}
		return recipes;
	}

	private static Component pour(int amount, Molten molten) {
		return note("casting.pour", Molten.amount(amount, molten.metal()), molten.displayName());
	}

	private static Component title(String id) {
		return Component.translatable("jei.jaymospowers." + id);
	}

	private static Component note(String key, Object... args) {
		return Component.translatable("jei.jaymospowers." + key, args);
	}
}
