package com.jaymospowers.tinkering;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * A tool material, with Tinkers' Construct's stats for it (1.20.1 data). The id is also its texture suffix and the
 * string the item models select on. Variants (crimson wood, granite) share their family's stats and only look different.
 * <ul>
 * <li>Head: durability, mining speed, mining tier and attack, averaged over a tool's head parts.</li>
 * <li>Handle: fractions added to the tool's durability, mining speed, attack and attack speed (0.1 = +10%).</li>
 * <li>Binding-only materials (leather, string, vine) give just their trait.</li>
 * <li>Metals ({@link #cast}) are cast into parts in a smeltery; their ingots still repair tools.</li>
 * </ul>
 */
public enum TinkerMaterial {
	WOOD("wood", Stats.WOOD, Trait.CULTIVATED),
	WOOD_CRIMSON("wood_crimson", Stats.WOOD, Trait.CULTIVATED),
	WOOD_WARPED("wood_warped", Stats.WOOD, Trait.CULTIVATED),
	ROCK_STONE("rock_stone", Stats.ROCK, Trait.STONEBOUND),
	ROCK_GRANITE("rock_granite", Stats.ROCK, Trait.STONEBOUND),
	ROCK_DIORITE("rock_diorite", Stats.ROCK, Trait.STONEBOUND),
	ROCK_BLACKSTONE("rock_blackstone", Stats.ROCK, Trait.STONEBOUND),
	FLINT("flint", Stats.FLINT, Trait.JAGGED),
	BONE("bone", Stats.BONE, Trait.PIERCE),
	SEARED_STONE("seared_stone", Stats.SEARED_STONE, Trait.SEARING),
	COPPER("copper", Stats.COPPER, Trait.DWARVEN, true),
	/** (GTNH picks) Three of copper to one of tin, alloyed in the smeltery: between flint and iron, the first metal worth a tool. */
	BRONZE("bronze", Stats.BRONZE, Trait.DWARVEN, true),
	IRON("iron", Stats.IRON, Trait.MAGNETIC, true),
	SILVER("silver", Stats.SILVER, Trait.SMITE, true),
	ROSE_GOLD("rose_gold", Stats.ROSE_GOLD, Trait.ENHANCED, true),
	AMETHYST_BRONZE("amethyst_bronze", Stats.AMETHYST_BRONZE, Trait.CRUMBLING, true),
	PIG_IRON("pig_iron", Stats.PIG_IRON, Trait.TASTY, true),
	SLIMESTEEL("slimesteel", Stats.SLIMESTEEL, Trait.OVERSLIME, true),
	/** Dagger metals (a dagger's head marks what it hits): cobalt poisons, slimesteel slows, manyullyn weakens, queen's slime burns, hepatizon withers. */
	COBALT("cobalt", Stats.COBALT, Trait.POISONOUS, true),
	MANYULLYN("manyullyn", Stats.MANYULLYN, Trait.WEAKENING, true),
	QUEEN_SLIME("queen_slime", Stats.QUEEN_SLIME, Trait.BURNING, true),
	HEPATIZON("hepatizon", Stats.HEPATIZON, Trait.WITHERING, true),
	/** (Smithing) Iron and pig iron alloyed, or crucible steel fired in a kiln: netherite-tier, Tempered. */
	STEEL("steel", Stats.STEEL, Trait.TEMPERED, true),
	/**
	 * (Hunter's Road, patch 8) Steel and silver run together: diamond-tier, lasting, and Smite. Silver in its name, it burns what silver
	 * burns ({@code combat/SilverSear}) in a tool, a part or an armour plate, and keeps steel's edge on people and beasts.
	 */
	SILVER_STEEL("silver_steel", Stats.SILVER_STEEL, Trait.SMITE, true),
	/**
	 * (0.18.55) The far worlds' first metals, one each (Moon, Rustfall, Glacia, Cinder, Maw, Verdant): knapped from the world's own
	 * rocks at a field anvil, then cast and forged like any metal. Only a tool whose head is a world's first metal answers that
	 * world's ore ({@code power/zfighter/farworld}).
	 */
	PALE_ALLOY("pale_alloy", Stats.PALE_ALLOY, Trait.ENHANCED, true),
	RUST_IRON("rust_iron", Stats.RUST_IRON, Trait.MAGNETIC, true),
	ICE_IRON("ice_iron", Stats.ICE_IRON, Trait.STONEBOUND, true),
	CINDER_BRONZE("cinder_bronze", Stats.CINDER_BRONZE, Trait.SEARING, true),
	VOID_SHARD("void_shard", Stats.VOID_SHARD, Trait.PIERCE, true),
	AMBER_BRONZE("amber_bronze", Stats.AMBER_BRONZE, Trait.SOLAR_POWERED, true),
	LEATHER("leather", null, Trait.TANNED),
	STRING("string", null, Trait.STRINGY),
	VINE("vine", null, Trait.SOLAR_POWERED),
	// (0.15.x) arrow parts only: fletching (feather, leaves) and a blaze rod shaft; they have no head, handle or binding stats
	FEATHER("feather", null, Trait.AERODYNAMIC),
	LEAVES("leaves", null, Trait.SOLAR_POWERED),
	BLAZE_ROD("blaze_rod", null, Trait.SEARING),
	// ---- (0.18.56) back home: star metal, from fallen stars (its own block: keep it apart when merging far-world metals) ----
	/** Melted from star metal ore (1 ore = 1 ingot), cast and forged only: light, quick, Starlit. */
	STAR_METAL("star_metal", Stats.STAR_METAL, Trait.STARLIT, true),
	// ---- (0.18.102) bog iron (Jaymo's Kingdoms: swamp ore held by the Ogre Kings) ----
	/** Melted from Kingdoms' raw bog iron or its ore, cast and forged only: heavy, tough, iron-tier, Jagged. */
	BOG_IRON("bog_iron", Stats.BOG_IRON, Trait.JAGGED, true),
	// ---- the great crater's two metals ({@link StarMetals}) ----
	/** Melted from glimmer ore, which grows only in the crystal spires of a great crater: diamond-tier, quick, Enhanced. */
	GLIMMER("glimmer", Stats.GLIMMER, Trait.ENHANCED, true),
	/** Melted from the null iron heart in a great crater's meteor stone: netherite-tier, heavy, Nulling. */
	NULL_IRON("null_iron", Stats.NULL_IRON, Trait.NULLING, true),
	// ---- the great ones' leavings ({@link GreatParts}): shaped at the Part Builder like bone ----
	/** A dragon's bone, one material a breath (fire, frost, acid, storm): diamond-tier, and it keeps the breath as its trait. */
	EMBER_DRAGON_BONE("ember_dragon_bone", Stats.DRAGON_BONE, Trait.EMBER_MARROW),
	RIME_DRAGON_BONE("rime_dragon_bone", Stats.DRAGON_BONE, Trait.RIME_MARROW),
	VENOM_DRAGON_BONE("venom_dragon_bone", Stats.DRAGON_BONE, Trait.VENOM_MARROW),
	STORM_DRAGON_BONE("storm_dragon_bone", Stats.DRAGON_BONE, Trait.STORM_MARROW),
	/** A tooth of the thing under the wreck: iron-tier, quick in the hand, Hooked. */
	DEEP_TOOTH("deep_tooth", Stats.DEEP_TOOTH, Trait.HOOKED);

	/** Mining tiers, weakest first: what each can't harvest. */
	public enum Tier {
		WOOD("wood", BlockTags.INCORRECT_FOR_WOODEN_TOOL), STONE("stone", BlockTags.INCORRECT_FOR_STONE_TOOL),
		IRON("iron", BlockTags.INCORRECT_FOR_IRON_TOOL), DIAMOND("diamond", BlockTags.INCORRECT_FOR_DIAMOND_TOOL),
		NETHERITE("netherite", BlockTags.INCORRECT_FOR_NETHERITE_TOOL);

		public final String id;
		public final TagKey<Block> incorrect;

		Tier(String id, TagKey<Block> incorrect) {
			this.id = id;
			this.incorrect = incorrect;
		}

		public Component displayName() {
			return Component.translatable("tier.jaymospowers." + id);
		}
	}

	/** A family's stats: head (durability, speed, attack, tier) and handle bonuses. */
	public record Stats(int durability, float miningSpeed, float attack, Tier tier,
		float handleDurability, float handleSpeed, float handleAttack, float handleAttackSpeed) {
		static final Stats WOOD = new Stats(60, 2.0F, 0.0F, Tier.WOOD, 0.0F, 0.0F, 0.0F, 0.0F);
		static final Stats ROCK = new Stats(130, 4.0F, 1.0F, Tier.STONE, -0.1F, 0.05F, 0.0F, 0.0F);
		static final Stats FLINT = new Stats(85, 3.5F, 1.25F, Tier.STONE, -0.15F, 0.0F, 0.1F, 0.0F);
		static final Stats BONE = new Stats(100, 2.5F, 1.25F, Tier.STONE, -0.25F, 0.0F, 0.0F, 0.1F);
		static final Stats COPPER = new Stats(210, 5.0F, 0.5F, Tier.IRON, -0.2F, 0.1F, 0.05F, 0.0F);
		/** (GTNH picks) Bronze: harder than copper, short of iron in everything. */
		static final Stats BRONZE = new Stats(230, 5.5F, 1.5F, Tier.IRON, 0.0F, 0.05F, 0.05F, 0.0F);
		static final Stats IRON = new Stats(250, 6.0F, 2.0F, Tier.IRON, 0.1F, 0.0F, 0.0F, 0.0F);
		static final Stats SILVER = new Stats(300, 5.5F, 3.0F, Tier.IRON, -0.1F, 0.05F, 0.0F, 0.1F);
		static final Stats SEARED_STONE = new Stats(225, 6.5F, 1.5F, Tier.IRON, -0.15F, 0.1F, 0.05F, 0.0F);
		static final Stats ROSE_GOLD = new Stats(175, 9.0F, 1.0F, Tier.WOOD, -0.3F, 0.1F, 0.0F, 0.1F);
		static final Stats AMETHYST_BRONZE = new Stats(720, 7.0F, 3.0F, Tier.DIAMOND, 0.0F, 0.1F, 0.0F, 0.05F);
		static final Stats PIG_IRON = new Stats(580, 6.0F, 2.5F, Tier.DIAMOND, 0.1F, -0.15F, 0.15F, 0.0F);
		static final Stats SLIMESTEEL = new Stats(1040, 6.0F, 2.5F, Tier.DIAMOND, 0.2F, 0.0F, 0.0F, -0.05F);

		/** Knife metals: cobalt, manyullyn, queen's slime and hepatizon - their knives carry their own mark on a hit. */
		static final Stats COBALT = new Stats(450, 6.5F, 2.5F, Tier.IRON, 0.0F, 0.0F, 0.05F, 0.0F);
		static final Stats MANYULLYN = new Stats(750, 7.0F, 4.5F, Tier.DIAMOND, 0.0F, -0.05F, 0.10F, 0.0F);
		static final Stats QUEEN_SLIME = new Stats(520, 6.0F, 2.0F, Tier.IRON, 0.10F, 0.05F, 0.0F, 0.0F);
		static final Stats HEPATIZON = new Stats(600, 7.0F, 2.5F, Tier.DIAMOND, -0.10F, 0.10F, 0.05F, 0.05F);
		static final Stats STEEL = new Stats(1500, 7.0F, 4.0F, Tier.NETHERITE, 0.15F, 0.05F, 0.1F, 0.0F);
		/** Silver steel: diamond-tier, lasting, a little short of steel's weight in the blow, and lighter in the hand. */
		static final Stats SILVER_STEEL = new Stats(1100, 7.0F, 3.5F, Tier.DIAMOND, 0.1F, 0.05F, 0.05F, 0.05F);
		/** (0.18.56) Star metal: diamond-tier, middling durability, light in the hand (a faster handle, no weight in the blow). */
		static final Stats STAR_METAL = new Stats(640, 7.5F, 2.0F, Tier.DIAMOND, 0.0F, 0.1F, 0.0F, 0.1F);
		/** (0.18.102) Bog iron: iron-tier, more durable and harder hitting than iron, slower in the hand. */
		static final Stats BOG_IRON = new Stats(340, 5.5F, 2.5F, Tier.IRON, 0.15F, -0.05F, 0.05F, -0.05F);
		/** Glimmer: diamond-tier, past star metal in everything, short of steel's durability; quick in the hand. */
		static final Stats GLIMMER = new Stats(900, 8.5F, 3.0F, Tier.DIAMOND, 0.05F, 0.1F, 0.05F, 0.05F);
		/** Null iron: netherite-tier, the most durable and hardest hitting metal there is, and slow in the hand. */
		static final Stats NULL_IRON = new Stats(1900, 6.5F, 4.5F, Tier.NETHERITE, 0.2F, -0.1F, 0.15F, -0.1F);
		/** (0.18.55) The first metals: iron-tier (the Cinder and Maw ones diamond-tier, for ancient debris), none beyond steel. */
		static final Stats PALE_ALLOY = new Stats(300, 6.5F, 2.0F, Tier.IRON, 0.05F, 0.05F, 0.0F, 0.05F);
		static final Stats RUST_IRON = new Stats(420, 6.0F, 2.5F, Tier.IRON, 0.1F, 0.0F, 0.05F, 0.0F);
		static final Stats ICE_IRON = new Stats(380, 7.0F, 2.0F, Tier.IRON, 0.05F, 0.1F, 0.0F, 0.0F);
		static final Stats CINDER_BRONZE = new Stats(640, 7.0F, 2.5F, Tier.DIAMOND, 0.1F, 0.05F, 0.05F, 0.0F);
		static final Stats VOID_SHARD = new Stats(500, 8.0F, 3.0F, Tier.DIAMOND, -0.1F, 0.1F, 0.1F, 0.1F);
		static final Stats AMBER_BRONZE = new Stats(460, 6.5F, 2.0F, Tier.IRON, 0.15F, 0.0F, 0.0F, 0.05F);
		/** Dragon bone: diamond-tier, lighter and quicker than the diamond-tier metals, less lasting than steel. */
		static final Stats DRAGON_BONE = new Stats(560, 6.5F, 2.75F, Tier.DIAMOND, 0.05F, 0.0F, 0.05F, 0.1F);
		/** Deep tooth: iron-tier, sharp and quick, not lasting. */
		static final Stats DEEP_TOOTH = new Stats(280, 4.5F, 2.25F, Tier.IRON, -0.1F, 0.0F, 0.05F, 0.1F);
	}

	/** (0.15.x) A bow limb's stats (Tinkers'): durability, and draw speed, arrow velocity and accuracy it adds (0.1 = +10%). */
	public record Limb(int durability, float drawSpeed, float velocity, float accuracy) {
	}

	/** (0.15.x) A bow grip's stats: durability share, accuracy added, and melee damage added (a bonk with the bow). */
	public record Grip(float durability, float accuracy, float meleeDamage) {
	}

	private static final java.util.IdentityHashMap<Stats, Limb> LIMBS = new java.util.IdentityHashMap<>();
	private static final java.util.IdentityHashMap<Stats, Grip> GRIPS = new java.util.IdentityHashMap<>();

	static {
		limb(Stats.WOOD, new Limb(60, 0.0F, 0.0F, 0.0F), new Grip(0.0F, 0.0F, 0.0F));
		limb(Stats.BONE, new Limb(100, 0.05F, -0.05F, 0.05F), new Grip(-0.25F, 0.05F, 1.25F));
		limb(Stats.COPPER, new Limb(210, -0.1F, 0.05F, 0.0F), new Grip(-0.2F, 0.0F, 0.5F));
		limb(Stats.BRONZE, new Limb(230, -0.15F, 0.05F, 0.05F), new Grip(0.0F, 0.0F, 1.5F));
		limb(Stats.IRON, new Limb(250, -0.2F, 0.1F, 0.0F), new Grip(0.1F, 0.0F, 2.0F));
		limb(Stats.SILVER, new Limb(300, -0.05F, 0.0F, 0.1F), new Grip(-0.1F, -0.05F, 2.25F));
		limb(Stats.ROSE_GOLD, new Limb(175, 0.15F, -0.25F, 0.15F), new Grip(-0.3F, 0.25F, 1.0F));
		limb(Stats.AMETHYST_BRONZE, new Limb(720, -0.15F, 0.15F, -0.05F), new Grip(0.0F, 0.1F, 1.5F));
		limb(Stats.PIG_IRON, new Limb(580, 0.0F, 0.0F, 0.1F), new Grip(0.1F, -0.15F, 2.5F));
		limb(Stats.SLIMESTEEL, new Limb(1040, -0.05F, -0.05F, 0.15F), new Grip(0.2F, -0.1F, 2.5F));
		limb(Stats.STEEL, new Limb(775, -0.2F, 0.2F, -0.1F), new Grip(0.05F, -0.05F, 2.75F));
		limb(Stats.SILVER_STEEL, new Limb(560, -0.1F, 0.1F, 0.0F), new Grip(0.05F, 0.0F, 2.5F));
		limb(Stats.BOG_IRON, new Limb(340, -0.25F, 0.1F, -0.05F), new Grip(0.15F, -0.05F, 2.5F));
		limb(Stats.GLIMMER, new Limb(900, 0.1F, 0.1F, 0.1F), new Grip(0.05F, 0.1F, 2.5F));
		limb(Stats.NULL_IRON, new Limb(1900, -0.3F, 0.25F, -0.1F), new Grip(0.2F, -0.1F, 3.5F));
		limb(Stats.STAR_METAL, new Limb(640, 0.1F, 0.05F, 0.1F), new Grip(0.0F, 0.1F, 2.0F));
		limb(Stats.DRAGON_BONE, new Limb(560, 0.0F, 0.15F, 0.05F), new Grip(0.05F, 0.05F, 2.75F));
		limb(Stats.DEEP_TOOTH, new Limb(280, 0.1F, -0.05F, 0.05F), new Grip(-0.1F, 0.05F, 2.25F));
	}

	private static void limb(Stats family, Limb limb, Grip grip) {
		LIMBS.put(family, limb);
		GRIPS.put(family, grip);
	}

	/**
	 * A metal's armour plating (Tinkers' 1.20.1 plating stats): durability and armour for the helmet, chestplate, leggings
	 * and boots plating in that order, and the toughness and knockback resistance each plating adds.
	 */
	public record Plating(int[] durability, float[] armour, float toughness, float knockback) {
		public int durability(int piece) {
			return durability[piece];
		}

		public float armour(int piece) {
			return armour[piece];
		}
	}

	private static final java.util.IdentityHashMap<Stats, Plating> PLATINGS = new java.util.IdentityHashMap<>();

	static {
		plating(Stats.COPPER, 143, 208, 195, 169, 1, 3, 2, 1, 0.0F, 0.0F);
		plating(Stats.BRONZE, 154, 224, 210, 182, 2, 4, 3, 1, 0.0F, 0.0F);
		plating(Stats.IRON, 165, 240, 225, 195, 2, 5, 4, 2, 0.0F, 0.0F);
		plating(Stats.SILVER, 198, 288, 270, 234, 2, 5, 4, 1, 0.0F, 0.05F);
		plating(Stats.ROSE_GOLD, 99, 144, 135, 117, 2, 5, 3, 1, 0.0F, 0.0F);
		plating(Stats.AMETHYST_BRONZE, 308, 448, 420, 364, 2, 6, 5, 2, 2.0F, 0.0F);
		plating(Stats.PIG_IRON, 253, 368, 345, 299, 1, 4, 3, 1, 1.0F, 0.1F);
		plating(Stats.SLIMESTEEL, 440, 640, 600, 520, 2, 6, 5, 2, 0.0F, 0.0F);
		plating(Stats.COBALT, 330, 480, 450, 390, 2, 7, 5, 2, 1.0F, 0.05F);
		plating(Stats.MANYULLYN, 385, 560, 525, 455, 2, 7, 5, 2, 3.0F, 0.05F);
		plating(Stats.QUEEN_SLIME, 550, 800, 750, 650, 2, 7, 5, 2, 1.0F, 0.0F);
		plating(Stats.HEPATIZON, 352, 512, 480, 416, 2, 7, 5, 2, 2.0F, 0.1F);
		plating(Stats.STEEL, 319, 464, 435, 377, 2, 7, 5, 2, 2.0F, 0.0F);
		plating(Stats.SILVER_STEEL, 242, 352, 330, 286, 2, 6, 5, 2, 1.0F, 0.0F);
	}

	private static void plating(Stats family, int helmet, int chest, int legs, int boots, float helmetArmour, float chestArmour,
		float legsArmour, float bootsArmour, float toughness, float knockback) {
		PLATINGS.put(family, new Plating(new int[] {helmet, chest, legs, boots},
			new float[] {helmetArmour, chestArmour, legsArmour, bootsArmour}, toughness, knockback));
	}

	/** Material units per item: a plank or ingot is 1, a log 4, a block of metal 9. */
	private static final Map<Item, TinkerMaterial> ITEMS = new LinkedHashMap<>();
	private static final Map<Item, Integer> UNITS = new LinkedHashMap<>();

	static {
		units(WOOD_CRIMSON, 1, Items.CRIMSON_PLANKS);
		units(WOOD_CRIMSON, 4, Items.CRIMSON_STEM, Items.CRIMSON_HYPHAE, Items.STRIPPED_CRIMSON_STEM, Items.STRIPPED_CRIMSON_HYPHAE);
		units(WOOD_WARPED, 1, Items.WARPED_PLANKS);
		units(WOOD_WARPED, 4, Items.WARPED_STEM, Items.WARPED_HYPHAE, Items.STRIPPED_WARPED_STEM, Items.STRIPPED_WARPED_HYPHAE);
		units(ROCK_STONE, 1, Items.COBBLESTONE, Items.STONE, Items.COBBLED_DEEPSLATE, Items.ANDESITE, Items.TUFF);
		units(ROCK_GRANITE, 1, Items.GRANITE);
		units(ROCK_DIORITE, 1, Items.DIORITE);
		units(ROCK_BLACKSTONE, 1, Items.BLACKSTONE);
		units(FLINT, 1, Items.FLINT);
		units(BONE, 1, Items.BONE);
		units(BONE, 3, Items.BONE_BLOCK);
		units(COPPER, 1, Items.COPPER_INGOT);
		units(COPPER, 9, Items.COPPER_BLOCK.weathering().unaffected(), Items.COPPER_BLOCK.waxed().unaffected());
		units(IRON, 1, Items.IRON_INGOT);
		units(IRON, 9, Items.IRON_BLOCK);
		units(LEATHER, 1, Items.LEATHER);
		units(STRING, 1, Items.STRING);
		units(VINE, 1, Items.VINE);
		units(FEATHER, 1, Items.FEATHER);
		units(BLAZE_ROD, 1, Items.BLAZE_ROD);
	}

	public final String id;
	public final @Nullable Stats stats;
	public final Trait trait;
	/** A metal: its parts are cast in a smeltery, not shaped at the Part Builder. */
	public final boolean cast;

	TinkerMaterial(String id, @Nullable Stats stats, Trait trait) {
		this(id, stats, trait, false);
	}

	TinkerMaterial(String id, @Nullable Stats stats, Trait trait, boolean cast) {
		this.id = id;
		this.stats = stats;
		this.trait = trait;
		this.cast = cast;
	}

	/** Our own items (seared bricks, alloy ingots), added once they're registered. */
	public static void own(TinkerMaterial material, int units, Item item) {
		units(material, units, item);
	}

	private static void units(TinkerMaterial material, int units, Item... items) {
		for (Item item : items) {
			ITEMS.put(item, material);
			UNITS.put(item, units);
		}
	}

	/** (0.15.x) Its bow limb stats, or null when it makes no limb (stone, flint, seared stone and the like). */
	public @Nullable Limb limb() {
		return stats == null ? null : LIMBS.get(stats);
	}

	public @Nullable Grip grip() {
		return stats == null ? null : GRIPS.get(stats);
	}

	/** Its armour plating stats, or null when it makes no wearable plating (only the metals Tinkers plates with). */
	public @Nullable Plating plating() {
		return stats == null ? null : PLATINGS.get(stats);
	}

	/**
	 * What it brings to armour instead of its tool trait (Tinkers' armour traits), or null for nothing: the slimy metals
	 * mend themselves as their tools do, steel wears slowly, leather wears a point at a time.
	 */
	public @Nullable Trait armourTrait() {
		return switch (this) {
			case COPPER -> Trait.DEPTH_PROTECTION;
			case IRON -> Trait.PROJECTILE_PROTECTION;
			case SILVER, SILVER_STEEL -> Trait.CONSECRATED;
			case COBALT -> Trait.MELEE_PROTECTION;
			case MANYULLYN -> Trait.WARDED;
			case HEPATIZON -> Trait.RECURRENT_PROTECTION;
			case SLIMESTEEL, QUEEN_SLIME -> Trait.OVERSLIME;
			case STEEL, LEATHER -> trait;
			default -> null;
		};
	}

	/** (0.15.x) Arrow velocity a shaft of this adds (a share: 0.05 = +5%). */
	public float shaftVelocity() {
		return this == BONE ? 0.05F : this == BLAZE_ROD ? 0.1F : 0.0F;
	}

	/** (0.16.0) The chance (in %) an arrow with a shaft of this comes out of a corpse whole (Jaymo's Kitchen); plain arrows 60. */
	public int shaftStrength() {
		return switch (this) {
			case BONE -> 80;
			case BLAZE_ROD -> 90;
			case WOOD_CRIMSON, WOOD_WARPED -> 65;
			default -> 60;
		};
	}

	/** Whether this material can make a part of that kind. */
	public boolean makes(PartType.Kind kind) {
		return switch (kind) {
			case HEAD, HANDLE, ARROW_HEAD -> stats != null;
			case BINDING -> stats != null || this == LEATHER || this == STRING || this == VINE;
			case LIMB -> limb() != null;
			case GRIP -> grip() != null;
			case BOWSTRING -> this == STRING || this == VINE || this == LEATHER;
			case ARROW_SHAFT -> this == WOOD || this == WOOD_CRIMSON || this == WOOD_WARPED || this == BONE || this == BLAZE_ROD;
			case FLETCHING -> this == FEATHER || this == LEAVES;
			// (stone platings are shaped only to make their casts from, like Tinkers' dummy platings)
			case PLATING -> plating() != null || stats == Stats.ROCK;
			case MAILLE -> plating() != null || this == LEATHER;
		};
	}

	public Component displayName() {
		return Component.translatable("material.jaymospowers." + id);
	}

	/** The material an item counts as, or null: listed items first, then any planks and logs as wood. */
	public static @Nullable TinkerMaterial of(ItemStack stack) {
		TinkerMaterial listed = ITEMS.get(stack.getItem());
		if (listed != null) {
			return listed;
		}
		return stack.is(ItemTags.PLANKS) || stack.is(ItemTags.LOGS) ? WOOD : stack.is(ItemTags.LEAVES) ? LEAVES : null;
	}

	/** How many material units one of this item is worth (0: not a material). */
	public static int units(ItemStack stack) {
		Integer listed = UNITS.get(stack.getItem());
		if (listed != null) {
			return listed;
		}
		return stack.is(ItemTags.PLANKS) || stack.is(ItemTags.LEAVES) ? 1 : stack.is(ItemTags.LOGS) ? 4 : 0;
	}

	public static @Nullable TinkerMaterial byId(String id) {
		for (TinkerMaterial material : values()) {
			if (material.id.equals(id)) {
				return material;
			}
		}
		return null;
	}

	/** Head materials, in creative tab order. */
	public static List<TinkerMaterial> heads() {
		return java.util.Arrays.stream(values()).filter(m -> m.stats != null).toList();
	}
}
