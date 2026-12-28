package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Fathom's weed holds air (Andy's pick: "The weed helps. Bladders of it hold air, and you can chew one for half a minute"). They grow under
 * the mats and on the drowned peaks ({@link ShoreLand}); break a cluster for the bladders, and chew one under the water.
 */
public final class ShoreBladder {
	/** How long one lasts (ticks), and how quickly it's chewed (seconds). */
	private static final int LASTS = 600;
	private static final float CHEWS = 0.6F;

	public static Block CLUSTER;
	public static Item BLADDER;

	private ShoreBladder() {
	}

	static void init() {
		ResourceKey<Block> cluster = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("weed_bladders"));
		CLUSTER = Registry.register(BuiltInRegistries.BLOCK, cluster, new Cluster(BlockBehaviour.Properties.of().setId(cluster).mapColor(MapColor.WATER).noCollision().instabreak()
			.sound(SoundType.WET_GRASS)));
		ResourceKey<Item> bladder = ResourceKey.create(Registries.ITEM, JaymosPowers.id("air_bladder"));
		BLADDER = Registry.register(BuiltInRegistries.ITEM, bladder, new Bladder(new Item.Properties().setId(bladder)
			.food(new FoodProperties.Builder().nutrition(0).saturationModifier(0.0F).alwaysEdible().build(), Consumables.defaultFood().consumeSeconds(CHEWS).build())));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> output.accept(BLADDER));
	}

	private static final class Bladder extends Item {
		Bladder(Properties properties) {
			super(properties);
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
			ItemStack left = super.finishUsingItem(stack, level, entity);
			if (level instanceof ServerLevel server) {
				entity.setAirSupply(entity.getMaxAirSupply());
				entity.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, LASTS));
				server.sendParticles(ParticleTypes.BUBBLE, entity.getX(), entity.getEyeY(), entity.getZ(), 12, 0.2, 0.2, 0.2, 0.05);
				server.playSound(null, entity.blockPosition(), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.PLAYERS, 0.8F, 1.4F);
			}
			return left;
		}
	}

	/** A few of them on a stalk, in the water. */
	static final class Cluster extends Block implements SimpleWaterloggedBlock {
		static final BooleanProperty WET = BlockStateProperties.WATERLOGGED;
		private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 15.0, 13.0);

		Cluster(Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(WET, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(WET);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return this.defaultBlockState().setValue(WET, context.getLevel().getFluidState(context.getClickedPos()).is(Fluids.WATER));
		}

		@Override
		protected FluidState getFluidState(BlockState state) {
			return state.getValue(WET) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction way, BlockPos by, BlockState beside, RandomSource random) {
			if (state.getValue(WET)) {
				ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
			}
			return super.updateShape(state, level, ticks, pos, way, by, beside, random);
		}
	}
}
