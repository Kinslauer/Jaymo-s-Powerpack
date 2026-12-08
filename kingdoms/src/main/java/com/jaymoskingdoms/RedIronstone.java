package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Mohknee;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Red ironstone, the Mohknee tribes' iron (structures-4-mohknee; Andy, 2026-11-29: take the proposal, "players can mine
 * red ironstone too", and it and everything built from it carries a low-noise, damascus-like streak of redstone's
 * texture, differing from iron only in looks).
 * <ul>
 * <li>It lies scarce in Mohknee's dry foothills ({@link #foothill}): now and then a new chunk there has a seam cut into
 * the hillside, bare at the surface, and sometimes a lump buried deeper ({@link #seed}). The blossom smiths leave it to
 * the tribes; they wash their own iron out of the rivers ({@link BlossomSteel}).</li>
 * <li>A barbarian camp on Mohknee pitches beside a cut of it ({@link #cut}) and keeps a little of it smelted
 * ({@link #stock}); its raiders carry its axes and swords and its chief wears its plate ({@link #arm}).</li>
 * <li>Mined (a stone pick), it gives raw red iron, which smelts to a red iron ingot: iron in every way that counts (it
 * is in the common iron ingot tag and crafts back to a plain iron ingot), and the makings of a red iron set (sword, axe,
 * pickaxe, shovel, hoe and the four pieces), each the iron one's equal, mended with either ingot.</li>
 * </ul>
 * The art is {@code tools/gen_red_ironstone.py}'s.
 */
public final class RedIronstone {
	// ================================================================================================================
	// Tuning
	/** A new foothill chunk on Mohknee has a seam this often; a seamed chunk has a buried lump too this often. */
	static final float SEAM_CHANCE = 0.08F, LUMP_CHANCE = 0.5F;
	/** A seam: how many steps along the hillside (at least, and up to this many more), and how deep each step runs. */
	static final int SEAM_MIN = 4, SEAM_SPREAD = 5, SEAM_DEPTH = 3;
	/** A buried lump: how far under the surface (at least, up to this many more), and how many blocks at most. */
	static final int LUMP_FROM = 8, LUMP_SPREAD = 20, LUMP = 6;
	/** Foothills: the ground this far above the sea at least, and at most (higher is the mountains'). */
	static final int FOOTHILL_FROM = 24, FOOTHILL_TO = 90;
	/** The cut by a camp: this far out from the fire (at least, up to this many more), and its blocks. */
	static final int CUT_FROM = 11, CUT_SPREAD = 4, CUT_BLOCKS = 7;
	/** What a camp on Mohknee keeps of it when it rises: raw lumps and ingots. */
	static final int STOCK_RAW = 6, STOCK_INGOTS = 3;
	/** One raider in this many carries red iron instead of stone; one in this many wears its helm. (Shields and hide: {@link MohkneeGear}.) */
	static final int ARMED_ONE_IN = 2, HELM_ONE_IN = 3;
	// ================================================================================================================

	/** What mends red iron gear: a red iron ingot or a plain iron one ({@code tags/item/red_iron_materials.json}). */
	static final TagKey<Item> MENDS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("red_iron_materials"));
	/**
	 * The iron tools' numbers, mended by {@link #MENDS}. (Red iron is kept out of vanilla's iron tag: its sword would then
	 * match both the iron sword's recipe and its own.)
	 */
	static final ToolMaterial TOOLS = new ToolMaterial(ToolMaterial.IRON.incorrectBlocksForDrops(), ToolMaterial.IRON.durability(),
		ToolMaterial.IRON.speed(), ToolMaterial.IRON.attackDamageBonus(), ToolMaterial.IRON.enchantmentValue(), MENDS);
	/** The iron armour's numbers, its own look ({@code equipment/red_iron.json}), mended by {@link #MENDS}. */
	static final ArmorMaterial ARMOUR = new ArmorMaterial(ArmorMaterials.IRON.durability(), ArmorMaterials.IRON.defense(),
		ArmorMaterials.IRON.enchantmentValue(), ArmorMaterials.IRON.equipSound(), ArmorMaterials.IRON.toughness(),
		ArmorMaterials.IRON.knockbackResistance(), MENDS, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("red_iron")));

	public static Block ORE;
	public static Item ORE_ITEM, RAW, INGOT, SWORD, AXE, PICKAXE, SHOVEL, HOE;
	/** The four pieces by {@link ArmorType}. */
	public static final Map<ArmorType, Item> PIECES = new java.util.LinkedHashMap<>();

	private RedIronstone() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("red_ironstone"));
		ORE = Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.TERRACOTTA_RED)
			.strength(3.0F, 3.0F).requiresCorrectToolForDrops().sound(SoundType.STONE)));
		ResourceKey<Item> oreKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("red_ironstone"));
		ORE_ITEM = Registry.register(BuiltInRegistries.ITEM, oreKey, new BlockItem(ORE, new Item.Properties().setId(oreKey).useBlockDescriptionPrefix()));
		RAW = item("raw_red_iron", new Item.Properties());
		INGOT = item("red_iron_ingot", new Item.Properties());
		// (the iron tools' own numbers, vanilla's Items)
		SWORD = item("red_iron_sword", new Item.Properties().sword(TOOLS, 3.0F, -2.4F));
		AXE = item("red_iron_axe", new Item.Properties().axe(TOOLS, 6.0F, -3.1F));
		PICKAXE = item("red_iron_pickaxe", new Item.Properties().pickaxe(TOOLS, 1.0F, -2.8F));
		SHOVEL = item("red_iron_shovel", new Item.Properties().shovel(TOOLS, 1.5F, -3.0F));
		HOE = item("red_iron_hoe", new Item.Properties().hoe(TOOLS, -2.0F, -1.0F));
		for (ArmorType type : new ArmorType[] {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
			PIECES.put(type, item("red_iron_" + type.getName(), new Item.Properties().humanoidArmor(ARMOUR, type)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.insertAfter(Blocks.DEEPSLATE_IRON_ORE, ORE_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.insertAfter(net.minecraft.world.item.Items.RAW_IRON, RAW);
			output.insertAfter(net.minecraft.world.item.Items.IRON_INGOT, INGOT);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			Item after = net.minecraft.world.item.Items.IRON_HOE;
			for (Item tool : List.of(SHOVEL, PICKAXE, AXE, HOE)) {
				output.insertAfter(after, tool);
				after = tool;
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.insertAfter(net.minecraft.world.item.Items.IRON_SWORD, SWORD);
			output.insertAfter(net.minecraft.world.item.Items.IRON_AXE, AXE);
			Item after = net.minecraft.world.item.Items.IRON_BOOTS;
			for (Item piece : PIECES.values()) {
				output.insertAfter(after, piece);
				after = piece;
			}
		});
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (generated && level.dimension() == Level.OVERWORLD) {
				seed(level, chunk);
			}
		});
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	// ---- where it lies -------------------------------------------------------------------------------------------

	/** Mohknee's dry foothills: its open hill country (meadow, windswept hills), above the lowland and below the peaks. */
	static boolean foothill(Holder<Biome> biome, int surface, int sea) {
		return (biome.is(Biomes.MEADOW) || biome.is(BiomeTags.IS_HILL)) && !biome.is(BiomeTags.IS_FOREST)
			&& surface >= sea + FOOTHILL_FROM && surface <= sea + FOOTHILL_TO;
	}

	/** Now and then a new foothill chunk on Mohknee gets a seam bared in the hillside, and maybe a lump buried under it. */
	private static void seed(ServerLevel level, LevelChunk chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		if (!Mohknee.on(x0 + 8, z0 + 8)) {
			return;
		}
		RandomSource random = RandomSource.create(level.getSeed() ^ chunk.getPos().pack() * 0x2545F4914F6CDD1DL);
		if (random.nextFloat() >= SEAM_CHANCE) {
			return;
		}
		int x = x0 + 2 + random.nextInt(12), z = z0 + 2 + random.nextInt(12);
		int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
		if (!foothill(level.getBiome(new BlockPos(x, surface, z)), surface, level.getSeaLevel())) {
			return;
		}
		// the seam runs across the slope, a few blocks deep, its top bare
		int dx = random.nextInt(3) - 1, dz = dx == 0 ? (random.nextBoolean() ? 1 : -1) : random.nextInt(3) - 1;
		int steps = SEAM_MIN + random.nextInt(SEAM_SPREAD + 1);
		for (int i = 0; i < steps; i++) {
			int sx = x + dx * i, sz = z + dz * i;
			if (sx >> 4 != chunk.getPos().x() || sz >> 4 != chunk.getPos().z()) {
				break;
			}
			int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, sx & 15, sz & 15) - 1;
			for (int d = 0; d < 1 + random.nextInt(SEAM_DEPTH); d++) {
				BlockPos p = new BlockPos(sx, top - d, sz);
				if (host(chunk.getBlockState(p))) {
					chunk.setBlockState(p, ORE.defaultBlockState(), 0);
				}
			}
		}
		if (random.nextFloat() < LUMP_CHANCE) {
			BlockPos at = new BlockPos(x, surface - LUMP_FROM - random.nextInt(LUMP_SPREAD), z);
			for (int n = 0; n < LUMP; n++) {
				BlockPos p = at.offset(random.nextInt(3) - 1, random.nextInt(3) - 1, random.nextInt(3) - 1);
				if (p.getX() >> 4 == chunk.getPos().x() && p.getZ() >> 4 == chunk.getPos().z() && host(chunk.getBlockState(p))) {
					chunk.setBlockState(p, ORE.defaultBlockState(), 0);
				}
			}
		}
	}

	/** What it may lie in: the hills' stone, and the earth and gravel over it (a seam's top shows through the turf). */
	private static boolean host(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.GRASS_BLOCK)
			|| state.is(Blocks.GRAVEL);
	}

	// ---- the tribes' -----------------------------------------------------------------------------------------------

	/**
	 * A cut of red ironstone a little way out from a new camp's {@code fire} (the side away from its {@code gate}): the
	 * reason the camp stands where it does on Mohknee. Bared ground, a few blocks of it, on loaded land.
	 */
	static void cut(ServerLevel level, BlockPos fire, net.minecraft.core.Direction gate, RandomSource random) {
		net.minecraft.core.Direction back = gate.getOpposite();
		int r = CUT_FROM + random.nextInt(CUT_SPREAD + 1);
		BlockPos centre = fire.relative(back, r).relative(back.getClockWise(), random.nextInt(5) - 2);
		List<BlockPos> laid = new ArrayList<>();
		for (int tries = 0; tries < CUT_BLOCKS * 3 && laid.size() < CUT_BLOCKS; tries++) {
			BlockPos column = centre.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			BlockPos p = laid.contains(top) ? top.below() : top;
			if (host(level.getBlockState(p))) {
				level.setBlock(p, ORE.defaultBlockState(), Block.UPDATE_ALL);
				laid.add(p);
			}
		}
	}

	/** A new camp on Mohknee keeps a little red iron, raw and smelted. */
	static void stock(ServerLevel level, Faction camp) {
		Storage.put(level, camp, RAW, STOCK_RAW);
		Storage.put(level, camp, INGOT, STOCK_INGOTS);
	}

	/** A Mohknee barbarian's gear: red iron in hand now and then, its helm on some, a red iron shield on one in three; a chief's axe, plate and shield. */
	static void arm(Folk folk, boolean chief) {
		RandomSource random = folk.getRandom();
		if (chief) {
			folk.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(AXE));
			folk.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(PIECES.get(ArmorType.CHESTPLATE)));
			MohkneeGear.shield(folk);
			return;
		}
		if (random.nextInt(ARMED_ONE_IN) == 0) {
			folk.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(random.nextBoolean() ? AXE : SWORD));
		}
		if (random.nextInt(MohkneeGear.SHIELD_ONE_IN) == 0) {
			MohkneeGear.shieldIfBearing(folk);
		}
		if (random.nextInt(HELM_ONE_IN) == 0) {
			folk.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(PIECES.get(ArmorType.HELMET)));
		}
	}
}
