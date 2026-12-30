package com.jaymospowers.tinkering;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.client.materials.MaterialTooltipCache;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialCastingLookup;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipe;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache;

/**
 * A material of the tinkers' tools, by the short name our code and Jaymo's Kingdoms' know it by ({@code "iron"},
 * {@code "rock_granite"}). What it's worth on a tool, what it melts into and what item it is all live in data: Tinkers'
 * own in Jaymo's Tinkering ({@code data/tconstruct/tinkering/materials}), ours in
 * {@code data/jaymospowers/tinkering/materials} (written by tools/tinkering_data.py). There is one of these for each
 * material and look, so they can be compared with {@code ==}.
 */
public final class TinkerMaterial {
	private static final Map<String, TinkerMaterial> BY_ID = new ConcurrentHashMap<>();
	/** The short names that aren't just the port's own path, and what they stand for there. */
	private static final Map<String, String> NAMED = Map.of("wood_crimson", "wood#crimson", "wood_warped", "wood#warped",
		"rock_stone", "rock#stone", "rock_granite", "rock#granite", "rock_diorite", "rock#diorite", "rock_blackstone", "rock#blackstone",
		"queen_slime", "queens_slime", "blaze_rod", "blaze");
	/** Metals and bones of our own: their data is Powers'. */
	private static final java.util.Set<String> OURS = java.util.Set.of("silver_steel", "pale_alloy", "rust_iron", "ice_iron", "cinder_bronze",
		"void_shard", "amber_bronze", "star_metal", "bog_iron", "glimmer", "null_iron", "ember_dragon_bone", "rime_dragon_bone",
		"venom_dragon_bone", "storm_dragon_bone", "deep_tooth", "duskiron", "tidesteel", "twinsilver", "stormglass", "marrowsteel", "gearbrass", "mendsteel");

	public static final TinkerMaterial WOOD = get("wood"), WOOD_CRIMSON = get("wood_crimson"), WOOD_WARPED = get("wood_warped");
	public static final TinkerMaterial ROCK_STONE = get("rock_stone"), ROCK_GRANITE = get("rock_granite"), ROCK_DIORITE = get("rock_diorite"),
		ROCK_BLACKSTONE = get("rock_blackstone"), FLINT = get("flint"), BONE = get("bone"), SEARED_STONE = get("seared_stone");
	public static final TinkerMaterial COPPER = get("copper"), BRONZE = get("bronze"), IRON = get("iron"), SILVER = get("silver"),
		GOLD = get("gold"), ROSE_GOLD = get("rose_gold"), AMETHYST_BRONZE = get("amethyst_bronze"), PIG_IRON = get("pig_iron"),
		SLIMESTEEL = get("slimesteel"), COBALT = get("cobalt"), MANYULLYN = get("manyullyn"), QUEEN_SLIME = get("queen_slime"),
		HEPATIZON = get("hepatizon"), STEEL = get("steel"), LEAD = get("lead");
	/** Steel and silver run together (Hunter's Road): it burns what silver burns ({@code combat/SilverSear}). */
	public static final TinkerMaterial SILVER_STEEL = get("silver_steel");
	/** The far worlds' first metals, one each (Moon, Rustfall, Glacia, Cinder, Maw, Verdant; {@code power/zfighter/farworld}). */
	public static final TinkerMaterial PALE_ALLOY = get("pale_alloy"), RUST_IRON = get("rust_iron"), ICE_IRON = get("ice_iron"),
		CINDER_BRONZE = get("cinder_bronze"), VOID_SHARD = get("void_shard"), AMBER_BRONZE = get("amber_bronze");
	/** The Far Shore's six ({@code power/zfighter/farshore}): Halfday's, Fathom's, Twain's, Cullet's, Longbone's and the Works'. */
	public static final TinkerMaterial DUSKIRON = get("duskiron"), TIDESTEEL = get("tidesteel"), TWINSILVER = get("twinsilver"),
		STORMGLASS = get("stormglass"), MARROWSTEEL = get("marrowsteel"), GEARBRASS = get("gearbrass");
	/** What the Parthenon's works hold together with ({@link SelfMending}, {@code power/zfighter/parthenon}). */
	public static final TinkerMaterial MENDSTEEL = get("mendsteel");
	/** From fallen stars, the ogres' swamps and the great crater ({@link StarMetals}). */
	public static final TinkerMaterial STAR_METAL = get("star_metal"), BOG_IRON = get("bog_iron"), GLIMMER = get("glimmer"),
		NULL_IRON = get("null_iron");
	/** The great ones' leavings ({@link GreatParts}): a dragon's bone, one a breath, and a tooth of the thing under the wreck. */
	public static final TinkerMaterial EMBER_DRAGON_BONE = get("ember_dragon_bone"), RIME_DRAGON_BONE = get("rime_dragon_bone"),
		VENOM_DRAGON_BONE = get("venom_dragon_bone"), STORM_DRAGON_BONE = get("storm_dragon_bone"), DEEP_TOOTH = get("deep_tooth");
	public static final TinkerMaterial LEATHER = get("leather"), STRING = get("string"), VINE = get("vine"), FEATHER = get("feather"),
		LEAVES = get("leaves"), BLAZE_ROD = get("blaze_rod"), BLAZING_BONE = get("blazing_bone"), QUARTZ = get("quartz");

	/** The short name, or the port's full one ({@code tconstruct:ardite}) for a material our code has no name for. */
	public final String id;
	/** The material in Jaymo's Tinkering. */
	public final MaterialVariantId variant;

	private TinkerMaterial(String id, MaterialVariantId variant) {
		this.id = id;
		this.variant = variant;
	}

	private static TinkerMaterial get(String id) {
		return BY_ID.computeIfAbsent(id, i -> new TinkerMaterial(i, MaterialVariantId.parse(full(i))));
	}

	private static String full(String id) {
		return id.indexOf(':') >= 0 ? id : (OURS.contains(id) ? "jaymospowers:" : "tconstruct:") + NAMED.getOrDefault(id, id);
	}

	/** The material called {@code id} (a short name, or a full one), or null if there's none. */
	public static @Nullable TinkerMaterial byId(@Nullable String id) {
		if (id == null) {
			return null;
		}
		TinkerMaterial known = BY_ID.get(id);
		if (known != null) {
			return known;
		}
		MaterialVariantId variant = MaterialVariantId.tryParse(full(id));
		return variant == null ? null : of(variant);
	}

	/** The one for a material of the port's; null for no material at all. */
	public static @Nullable TinkerMaterial of(@Nullable MaterialVariantId variant) {
		if (variant == null || variant.material().toString().equals("tconstruct:unknown")) {
			return null;
		}
		for (TinkerMaterial material : BY_ID.values()) {
			if (material.variant.sameVariant(variant)) {
				return material;
			}
		}
		return BY_ID.computeIfAbsent(variant.toString(), i -> new TinkerMaterial(i, variant));
	}

	public static @Nullable TinkerMaterial of(MaterialVariant variant) {
		return of(variant.id());
	}

	/** The material a plain item is (an iron ingot's iron), or null. */
	public static @Nullable TinkerMaterial of(ItemStack stack) {
		MaterialRecipe recipe = stack.isEmpty() ? MaterialRecipe.EMPTY : MaterialRecipeCache.findRecipe(stack);
		return recipe == MaterialRecipe.EMPTY ? null : of(recipe.getMaterial());
	}

	/** Every material in the game that can be come by, Tinkers' and ours (empty until its data is in). */
	public static List<TinkerMaterial> values() {
		List<TinkerMaterial> out = new ArrayList<>();
		MaterialRegistry.getMaterials().forEach(m -> {
			if (!m.isHidden()) {
				out.add(of(m.getId()));
			}
		});
		return out;
	}

	/** Whether {@code this} is {@code other}, whatever they look like (granite and diorite are both rock). */
	public boolean same(TinkerMaterial other) {
		return this == other || variant.sameId(other.variant);
	}

	/** What it's cast from in the smeltery, or null (wood, bone, flint). */
	public com.jaymospowers.tinkering.smeltery.@Nullable Molten molten() {
		return com.jaymospowers.tinkering.smeltery.Molten.of(this);
	}

	/** A metal: poured, and measured in ingots. */
	public boolean metal() {
		return MaterialCastingLookup.getCastingFluids(variant.material()).stream()
			.anyMatch(r -> r.getFluids().stream().anyMatch(f -> f.is(TinkerTags.Fluids.METAL_TOOLTIPS)));
	}

	/** Whether {@code part} can be made of it. */
	public boolean makes(PartType part) {
		return part.item().canUseMaterial(variant.material());
	}

	public Component displayName() {
		return MaterialTooltipCache.getDisplayName(variant);
	}

	@Override
	public String toString() {
		return id;
	}
}
