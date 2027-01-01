package com.jaymoskingdoms.client.fieldguide;

import com.evandev.fieldguide.api.attribute.AttributeRegistry;
import com.evandev.fieldguide.api.attribute.GuideAttribute;
import com.evandev.fieldguide.api.seasons.Season;
import com.evandev.fieldguide.api.seasons.SeasonsAPI;
import com.evandev.fieldguide.client.ClientFieldGuideManager;
import com.evandev.fieldguide.client.gui.screens.FieldGuideCategoryScreen;
import com.evandev.fieldguide.client.gui.screens.FieldGuideEntryScreen;
import com.evandev.fieldguide.entry.EntryResolver;
import com.jaymoskingdoms.BeastForms;
import com.jaymoskingdoms.world.hunters.Bestiary;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.tactics.FoeStudy;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fieldguide.FieldGuideTies;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import org.jspecify.annotations.Nullable;

/**
 * Field Guide's pages, client side (only loaded when the mod is): what a page shows beyond the mod's own.
 * <ul>
 * <li>Badges ({@link AttributeRegistry}): for a Druid, a beast's shape known (and what it lends) or too great to wear yet;
 * for anyone, their foe stars for the kind and any fear they have learned of it.</li>
 * <li>Seasons ({@link SeasonsAPI}), from our own (Kitchen's) seasons: a crop's growing seasons, a beast's roaming ones (the
 * summer birds and the bears that sleep are gone in winter).</li>
 * <li>Words ({@link #words}): a ranger's or the old druid's word on a beast ({@link FieldGuideTies#HINTS}), the bestiary's
 * lines ({@link Bestiary#lines}), and what a remedy plant is good for.</li>
 * <li>A ranger's eye ({@link #rangerEye}).</li>
 * </ul>
 * The badges' icons are vanilla's own item pictures, drawn small.
 */
public final class FieldGuideClientTies {
	private static final Identifier SHAPE_ICON = Identifier.withDefaultNamespace("textures/item/rabbit_foot.png");
	private static final Identifier STAR_ICON = Identifier.withDefaultNamespace("textures/item/nether_star.png");
	private static final Identifier FEAR_ICON = Identifier.withDefaultNamespace("textures/item/blaze_powder.png");
	private static final TagKey<EntityType<?>> PREDATORS = type("predators"), BEARS = type("nature/bears"), SUMMER = type("nature/summer_birds"),
		NIGHT = type("nature/night_callers"), HERDS = type("herds_together"), GRAZERS = type("nature/grazers"), SMALL = type("nature/small_prey");
	private static final String[] SEASON_KEYS = {"spring", "summer", "autumn", "winter"};
	private static final boolean KITCHEN = FabricLoader.getInstance().isModLoaded("jaymoskitchen");

	private FieldGuideClientTies() {
	}

	private static TagKey<EntityType<?>> type(String path) {
		return TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(path));
	}

	public static void init() {
		AttributeRegistry.register(FieldGuideClientTies::badges);
		if (KITCHEN) {
			SeasonsAPI.registerProvider(FieldGuideClientTies::seasons);
		}
	}

	/** Whether the local player scans with the naked eye: a Ranger. */
	public static boolean rangerEye(Minecraft minecraft) {
		return minecraft.player != null && Classes.is(minecraft.player, PlayerClass.RANGER);
	}

	/** Opens the guide at {@code type}'s page (as Field Guide opens the one you just earned); nothing if it has none you know. */
	public static void open(EntityType<?> type) {
		ClientFieldGuideManager guide = ClientFieldGuideManager.getInstance();
		Object entry = guide.getEntryForTarget(type);
		if (entry == null || !ClientFieldGuideManager.isUnlocked(entry)) {
			return;
		}
		com.evandev.fieldguide.api.Category category = guide.getCategoryForEntry(entry);
		if (category != null) {
			Minecraft.getInstance().gui.setScreen(new FieldGuideEntryScreen(
				new FieldGuideCategoryScreen(category, FieldGuideCategoryScreen.getPageForEntry(category, entry)), entry));
		}
	}

	// ---- what a page's entry is ---------------------------------------------------------------------------------------------

	private static @Nullable Object core(@Nullable Object entry) {
		if (entry == null) {
			return null;
		}
		Object core = EntryResolver.resolveCoreEntry(entry);
		if (core instanceof Identifier id) {
			core = EntryResolver.resolveRegistryObject(id);
		}
		return core;
	}

	// ---- badges -----------------------------------------------------------------------------------------------------------

	private static List<GuideAttribute> badges(Object entry, @Nullable Entity rendered) {
		List<GuideAttribute> out = new ArrayList<>();
		LocalPlayer player = Minecraft.getInstance().player;
		EntityType<?> type = rendered != null ? rendered.getType() : core(entry) instanceof EntityType<?> t ? t : null;
		if (player == null || type == null || !ClientFieldGuideManager.isUnlocked(entry)) {
			return out;
		}
		if (Classes.is(player, PlayerClass.DRUID) && BeastForms.shapeable(type)) {
			MutableComponent tip;
			if (BeastForms.wearable(player, type)) {
				tip = Component.translatable("fieldguide.jaymoskingdoms.shape_known");
				List<String> traits = BeastForms.traitNames(type);
				for (int i = 0; i < traits.size(); i++) {
					tip.append(i == 0 ? "\n" : ", ").append(Component.translatable("fieldguide.jaymoskingdoms.trait." + traits.get(i)));
				}
			} else {
				tip = Component.translatable("fieldguide.jaymoskingdoms.shape_too_great");
			}
			out.add(GuideAttribute.of(SHAPE_ICON, 0, 0, 9, 9, 9, 9, null, tip));
		}
		String kind = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
		int stars = FoeStudy.stars(player, kind);
		if (stars > 0) {
			out.add(GuideAttribute.of(STAR_ICON, 0, 0, 9, 9, 9, 9, String.valueOf(stars),
				Component.translatable("fieldguide.jaymoskingdoms.stars", stars, FoeStudy.MAX_STARS)));
		}
		FoeStudy.Fears fears = FoeStudy.fears(kind);
		if (fears != null && FoeStudy.learned(player, kind)) {
			out.add(GuideAttribute.of(FEAR_ICON, 0, 0, 9, 9, 9, 9, null,
				Component.translatable("fieldguide.jaymoskingdoms.fears", Component.translatable("foe.fear." + fears.key()))));
		}
		return out;
	}

	// ---- seasons ----------------------------------------------------------------------------------------------------------

	private static @Nullable List<Season> seasons(Object entry) {
		Object core = entry instanceof BlockItem item ? item.getBlock() : entry;
		if (core instanceof Block block) {
			List<Season> out = new ArrayList<>();
			for (int i = 0; i < SEASON_KEYS.length; i++) {
				TagKey<Block> tag = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("jaymoskitchen", "seasons/" + SEASON_KEYS[i]));
				if (block.builtInRegistryHolder().is(tag)) {
					out.add(Season.values()[i]);
				}
			}
			// (Kitchen's SeasonalCrops: a crop in no season tag grows in all but winter; wild plants keep no season)
			if (out.isEmpty() && (block instanceof CropBlock || block instanceof StemBlock || block instanceof SweetBerryBushBlock
				|| block instanceof CocoaBlock || block instanceof PitcherCropBlock)) {
				out.addAll(List.of(Season.SPRING, Season.SUMMER, Season.AUTUMN));
			}
			return out;
		}
		if (core instanceof EntityType<?> type && type.getCategory() != MobCategory.MONSTER && type.getCategory() != MobCategory.MISC) {
			var holder = type.builtInRegistryHolder();
			// (Kingdoms' wild year: summer birds mostly leave in winter, bears sleep it through)
			return holder.is(SUMMER) || holder.is(BEARS) ? List.of(Season.SPRING, Season.SUMMER, Season.AUTUMN) : List.of(Season.values());
		}
		return null;
	}

	// ---- words ------------------------------------------------------------------------------------------------------------

	/** {@code text} (the page's own, as Field Guide has it), with the words others put on the page after it. */
	public static String words(Object entry, @Nullable String text) {
		String own = text == null ? "" : text;
		LocalPlayer player = Minecraft.getInstance().player;
		Object core = core(entry);
		if (player == null || core == null) {
			return own;
		}
		Set<String> lines = new LinkedHashSet<>();
		if (core instanceof EntityType<?> type) {
			String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
			int word = player.getAttachedOrElse(FieldGuideTies.HINTS, Map.<String, Integer>of()).getOrDefault(id, 0);
			if ((word & FieldGuideTies.RANGER_WORD) != 0) {
				lines.add(Component.translatable("fieldguide.jaymoskingdoms.word.ranger", where(id), Component.translatable(
					"fieldguide.jaymoskingdoms.habit.ranger." + habit(type))).getString());
			}
			if ((word & FieldGuideTies.DRUID_WORD) != 0) {
				lines.add(Component.translatable("fieldguide.jaymoskingdoms.word.druid", Component.translatable(
					"fieldguide.jaymoskingdoms.habit.druid." + habit(type))).getString());
			}
			for (String key : Bestiary.lines(player, type)) {
				lines.add(Component.translatable(key).getString());
			}
		} else {
			Identifier id = core instanceof Block block ? BuiltInRegistries.BLOCK.getKey(block)
				: core instanceof net.minecraft.world.item.Item item ? BuiltInRegistries.ITEM.getKey(item) : null;
			if (id != null) {
				for (String plant : FieldGuideTies.REMEDY_PLANTS) {
					if (id.getPath().contains(plant)) {
						lines.add(Component.translatable("fieldguide.jaymoskingdoms.plant." + plant).getString());
						break;
					}
				}
			}
		}
		StringBuilder out = new StringBuilder(own);
		for (String line : lines) {
			if (!own.contains(line)) {
				out.append(out.isEmpty() ? "" : "\n\n").append(line);
			}
		}
		return out.toString();
	}

	/** Up to two biomes the creature {@code id} is born in, by name (Field Guide's own list of where things spawn). */
	private static Component where(String id) {
		List<Component> names = new ArrayList<>();
		String prefix = id + "|";
		for (String line : ClientFieldGuideManager.getInstance().getBiomeAdditions()) {
			if (!line.startsWith(prefix)) {
				continue;
			}
			Identifier biome = Identifier.tryParse(line.substring(prefix.length()));
			if (biome == null || biome.getPath().startsWith("#")) {
				continue;
			}
			Component name = Component.translatableWithFallback("biome." + biome.getNamespace() + "." + biome.getPath(), biome.getPath().replace('_', ' '));
			if (names.stream().noneMatch(n -> n.getString().equals(name.getString()))) {
				names.add(name);
			}
			if (names.size() == 2) {
				break;
			}
		}
		return switch (names.size()) {
			case 0 -> Component.translatable("fieldguide.jaymoskingdoms.where.unknown");
			case 1 -> names.get(0);
			default -> Component.translatable("fieldguide.jaymoskingdoms.where.two", names.get(0), names.get(1));
		};
	}

	/** The habit a word on a page tells of, by the beast's tags. */
	private static String habit(EntityType<?> type) {
		var holder = type.builtInRegistryHolder();
		if (holder.is(BEARS)) {
			return "bear";
		}
		if (holder.is(PREDATORS)) {
			return "predator";
		}
		if (holder.is(SUMMER)) {
			return "summer";
		}
		if (holder.is(NIGHT)) {
			return "night";
		}
		if (holder.is(HERDS)) {
			return "herd";
		}
		if (holder.is(GRAZERS)) {
			return "grazer";
		}
		if (holder.is(SMALL)) {
			return "small";
		}
		return "any";
	}
}
