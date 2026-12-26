package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** What the people of the {@link Wroth} make to live on there: nets that catch the mist, and dried monster meat. */
public final class WrothThings {
	// ---- tuning ----
	/** Mist nets catch water in the first hours of the day (clock ticks), up to this full a cauldron. */
	private static final long DAWN = 3000L;
	private static final int CUP = 1;
	/** One not used to it keeps monster meat down for good after this many. */
	static final int USED_TO_IT = 6;
	private static final int NAUSEA = 200, HUNGER = 400;

	/** On a player: how much of it they've eaten. */
	public static final AttachmentType<Integer> EATEN = AttachmentRegistry.create(JaymosPowers.id("wroth_jerky_eaten"), b -> b.persistent(Codec.INT).copyOnDeath());

	public static Block MIST_NET;
	public static Item MONSTER_JERKY;

	private WrothThings() {
	}

	public static void register() {
		ResourceKey<Block> net = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("mist_net"));
		MIST_NET = Registry.register(BuiltInRegistries.BLOCK, net, new MistNet(BlockBehaviour.Properties.of().setId(net).mapColor(MapColor.WOOL).strength(0.3F)
			.sound(SoundType.WOOL).noOcclusion().noCollision().randomTicks().ignitedByLava().pushReaction(PushReaction.POPPED)));
		ResourceKey<Item> netItem = ResourceKey.create(Registries.ITEM, JaymosPowers.id("mist_net"));
		Registry.register(BuiltInRegistries.ITEM, netItem, new BlockItem(MIST_NET, new Item.Properties().setId(netItem).useBlockDescriptionPrefix()));
		ResourceKey<Item> jerky = ResourceKey.create(Registries.ITEM, JaymosPowers.id("monster_jerky"));
		MONSTER_JERKY = Registry.register(BuiltInRegistries.ITEM, jerky, new Jerky(new Item.Properties().setId(jerky)
			.food(new FoodProperties.Builder().nutrition(7).saturationModifier(0.7F).build(), Consumables.defaultFood().build())));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(new ItemStack(MIST_NET)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> output.accept(new ItemStack(MONSTER_JERKY)));
	}

	/** Loose cloth on poles: at dawn the mist runs down it into a cauldron under it, a cup a day. */
	private static final class MistNet extends IronBarsBlock {
		MistNet(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			if (Math.floorMod(level.getOverworldClockTime(), 24000L) > DAWN || !level.canSeeSky(pos.above())) {
				return;
			}
			for (int down = 1; down <= 3; down++) {
				BlockPos under = pos.below(down);
				BlockState there = level.getBlockState(under);
				if (there.is(Blocks.CAULDRON)) {
					level.setBlockAndUpdate(under, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, CUP));
					level.playSound(null, under, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON, SoundSource.BLOCKS, 1.0F, 1.0F);
					return;
				}
				if (!there.is(this) && !there.isAir()) {
					return;
				}
			}
		}
	}

	/** Spiders' legs and husks' meat, dried hard: filling, and it turns the stomach of anybody not used to it. */
	private static final class Jerky extends Item {
		Jerky(Item.Properties properties) {
			super(properties);
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
			if (entity instanceof ServerPlayer player && !player.getAttachedOrElse(Wroth.OF_IT, false)) {
				int before = player.getAttachedOrElse(EATEN, 0);
				if (before < USED_TO_IT) {
					player.setAttached(EATEN, before + 1);
					float left = 1.0F - before / (float) USED_TO_IT;
					player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, Math.round(NAUSEA * left), 0));
					player.addEffect(new MobEffectInstance(MobEffects.HUNGER, Math.round(HUNGER * left), 0));
				}
			}
			return super.finishUsingItem(stack, level, entity);
		}
	}
}
