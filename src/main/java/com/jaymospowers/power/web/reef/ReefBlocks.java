package com.jaymospowers.power.web.reef;

import com.jaymospowers.JaymosPowers;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** What the Black Reef's land is made of besides the hive's living stone and its bone: its hide, its veins, its pools, and the star. */
public final class ReefBlocks {
	/** How bright a vein is over the star, and one that's only waiting for the next beat. */
	private static final int VEIN_LIT = 11, VEIN_DULL = 1;

	public static Block HIDE, VEIN, LIVING_BLACK, STAR;

	private ReefBlocks() {
	}

	public static void register() {
		HIDE = block("reef_hide", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.8F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.SCULK));
		VEIN = block("reef_vein", Vein::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(1.8F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.SCULK)
			.lightLevel(state -> state.getValue(Vein.LIT) ? VEIN_LIT : VEIN_DULL));
		LIVING_BLACK = block("living_black", LivingBlack::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.0F, 1.0F).noCollision().noLootTable()
			.sound(SoundType.HONEY_BLOCK).pushReaction(PushReaction.POPPED));
		STAR = block("swallowed_star", SwallowedStar::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(12.0F, 1200.0F).requiresCorrectToolForDrops()
			.sound(SoundType.AMETHYST).lightLevel(state -> 15));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(HIDE);
			output.accept(VEIN);
			output.accept(LIVING_BLACK);
			output.accept(STAR);
		});
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("reef_land"), ReefGenerator.CODEC);
		ReefHunger.register();
	}

	private static Block block(String id, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(id));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}

	/** The hide with a vein in it: lit where the star is under it, and otherwise dark but for the beat. */
	public static final class Vein extends Block {
		public static final BooleanProperty LIT = BlockStateProperties.LIT;

		public Vein(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(LIT, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, net.minecraft.world.level.block.state.BlockState> builder) {
			builder.add(LIT);
		}
	}
}
