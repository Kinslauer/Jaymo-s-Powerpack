package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;

/** What the {@link Parthenon} is built of: ships' plating, the welds between it still hot, rungs to climb it by, and the knots its roots hang on. */
public final class Hull {
	/** What has settled on a plate, by the world it stands in: nothing, rust, frost, soot, moss. */
	public static final int BARE = 0, RUST = 1, FROST = 2, SOOT = 3, MOSS = 4;

	public static Block PLATE, WELD, RUNGS, KNOT, CABLE, CLAMP;
	private static List<Block> all = List.of();

	private Hull() {
	}

	static void init() {
		PLATE = add("wreck_plating", Plate::new, metal(4.0F, 9.0F));
		WELD = add("hot_weld", Block::new, metal(4.0F, 9.0F).lightLevel(s -> 9));
		RUNGS = add("hull_rungs", Rungs::new, metal(1.5F, 6.0F).noOcclusion());
		KNOT = add("root_knot", Knot::new, metal(22.0F, 60.0F).noLootTable().lightLevel(s -> s.getValue(Knot.SHUT) ? 5 : 13));
		CABLE = add("heart_cable", Block::new, metal(9.0F, 40.0F));
		CLAMP = add("heart_clamp", Block::new, metal(16.0F, 60.0F).noLootTable().lightLevel(s -> 12));
		all = List.of(PLATE, WELD, RUNGS, KNOT, CABLE, CLAMP);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> {
			output.accept(PLATE);
			output.accept(WELD);
			output.accept(RUNGS);
			output.accept(CABLE);
		});
	}

	private static BlockBehaviour.Properties metal(float hard, float tough) {
		return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(hard, tough).sound(SoundType.COPPER);
	}

	private static Block add(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id(name));
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}

	/** Whether {@code state} is part of it. */
	public static boolean of(BlockState state) {
		return all.contains(state.getBlock());
	}

	/** Its plating as it looks on {@code world}. */
	static BlockState plate(int world) {
		int look = switch (world) {
			case ZFighterSpace.RUSTFALL -> RUST;
			case ZFighterSpace.GLACIA -> FROST;
			case ZFighterSpace.CINDER -> SOOT;
			case ZFighterSpace.VERDANT -> MOSS;
			default -> BARE;
		};
		return PLATE.defaultBlockState().setValue(Plate.LOOK, look);
	}

	static final class Plate extends Block {
		static final IntegerProperty LOOK = IntegerProperty.create("look", 0, 4);

		Plate(Properties properties) {
			super(properties);
			this.registerDefaultState(this.defaultBlockState().setValue(LOOK, BARE));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(LOOK);
		}
	}

	/** Welded on: they need nothing under or behind them. */
	static final class Rungs extends LadderBlock {
		Rungs(Properties properties) {
			super(properties);
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			return true;
		}
	}

	/** Where a root is fed and mended from: break it and the root comes down. The last one left standing is shut. */
	static final class Knot extends Block {
		static final BooleanProperty SHUT = BooleanProperty.create("shut");

		Knot(Properties properties) {
			super(properties);
			this.registerDefaultState(this.defaultBlockState().setValue(SHUT, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(SHUT);
		}

		@Override
		protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
			return state.getValue(SHUT) ? 0.0F : super.getDestroyProgress(state, player, level, pos);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (!state.getValue(SHUT)) {
				level.addParticle(random.nextBoolean() ? ParticleTypes.LAVA : ParticleTypes.SMOKE, pos.getX() + random.nextDouble() * 1.4 - 0.2,
					pos.getY() + random.nextDouble() * 1.4 - 0.2, pos.getZ() + random.nextDouble() * 1.4 - 0.2, 0.0, 0.02, 0.0);
			}
		}
	}
}
