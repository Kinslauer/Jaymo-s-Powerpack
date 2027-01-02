package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

/**
 * Paper walls, sliding doors and tansu in every wood (Andy's pick fg-woods, from Feudal Chronicles' shoji and tansu), so a
 * house can match all the way through. In each of eleven woods: the paper wall in three patterns (plain, checkered, paly),
 * a sliding door ({@link BlossomFurnishings.SlidingDoor}) and a tansu. Five are vanilla's woods; six are Feudal's own, which
 * come with planks, stairs and slabs of their own, stained from any planks with a dye. The art is ported by
 * {@code tools/feudal_woods.py}. The pack's first shoji, sliding door and tansu stay as they were.
 */
public final class BlossomWoods {
	/** The woods: vanilla's (no map colour: their planks are vanilla's), then Feudal's own, with the colour their planks show on a map. */
	static final Map<String, @Nullable MapColor> WOODS = new LinkedHashMap<>();

	static {
		for (String vanilla : new String[] {"oak", "birch", "mangrove", "bamboo", "cherry"}) {
			WOODS.put(vanilla, null);
		}
		WOODS.put("black_pine", MapColor.COLOR_BROWN);
		WOODS.put("keyaki", MapColor.TERRACOTTA_ORANGE);
		WOODS.put("kiso", MapColor.TERRACOTTA_BROWN);
		WOODS.put("red_maple", MapColor.COLOR_RED);
		WOODS.put("dark_cedar", MapColor.TERRACOTTA_BLACK);
		WOODS.put("weeping_willow", MapColor.WARPED_HYPHAE);
	}

	/** The paper wall's patterns, by the part of its id before {@code shoji}. */
	static final String[] PATTERNS = {"", "checkered_", "paly_"};
	/** Every tansu, the first one too: each opens under its own name ({@code TansuNameMixin}). */
	public static final TagKey<Block> TANSU = TagKey.create(Registries.BLOCK, JaymosKingdoms.id("tansu"));
	static final List<Block> WALLS = new ArrayList<>(), DOORS = new ArrayList<>(), TANSUS = new ArrayList<>();

	private BlossomWoods() {
	}

	static void register() {
		WOODS.forEach((wood, color) -> {
			if (color != null) {
				Block planks = BlossomBlocks.block(wood + "_planks", new Block(BlossomBlocks.copy(wood + "_planks", Blocks.OAK_PLANKS).mapColor(color)),
					BlossomBlocks.PLANK_BURN, BlossomBlocks.PLANK_SPREAD);
				BlossomBlocks.block(wood + "_stairs", new BlossomBlocks.Stairs(planks.defaultBlockState(), BlossomBlocks.copy(wood + "_stairs", Blocks.OAK_STAIRS)
					.mapColor(color)), BlossomBlocks.PLANK_BURN, BlossomBlocks.PLANK_SPREAD);
				BlossomBlocks.block(wood + "_slab", new SlabBlock(BlossomBlocks.copy(wood + "_slab", Blocks.OAK_SLAB).mapColor(color)),
					BlossomBlocks.PLANK_BURN, BlossomBlocks.PLANK_SPREAD);
			}
			for (String pattern : PATTERNS) {
				String name = wood + "_" + pattern + "shoji";
				WALLS.add(BlossomBlocks.block(name, new IronBarsBlock(BlossomBlocks.props(name).mapColor(MapColor.SNOW).strength(0.5F).sound(SoundType.WOOD)
					.ignitedByLava().noOcclusion()), BlossomBlocks.PAPER_BURN, BlossomBlocks.PAPER_SPREAD));
			}
			String door = wood + "_sliding_door";
			DOORS.add(BlossomBlocks.block(door, new BlossomFurnishings.SlidingDoor(BlossomBlocks.props(door).mapColor(MapColor.SNOW).sound(SoundType.WOOD)
				.strength(1.0F).noOcclusion().ignitedByLava().pushReaction(PushReaction.POPPED)), BlossomBlocks.PAPER_BURN, BlossomBlocks.PAPER_SPREAD,
				DoubleHighBlockItem::new));
			String tansu = wood + "_tansu";
			Block chest = BlossomBlocks.block(tansu, new Tansu(BlossomBlocks.copy(tansu, Blocks.BARREL).mapColor(color != null ? color : MapColor.WOOD)),
				BlossomBlocks.PLANK_BURN, BlossomBlocks.PLANK_SPREAD);
			BlockEntityTypes.BARREL.addValidBlock(chest);
			TANSUS.add(chest);
		});
	}

	/** A tansu: a barrel underneath, standing level with its drawers to you. */
	static final class Tansu extends BarrelBlock {
		Tansu(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}
	}
}
