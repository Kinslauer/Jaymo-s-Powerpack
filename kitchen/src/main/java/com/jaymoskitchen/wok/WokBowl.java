package com.jaymoskitchen.wok;

import com.jaymoskitchen.JaymosKitchen;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

/**
 * Wok & Bowl (Mohknee's kitchen; ideas from Let's Do: Wok & Bowl, our own code, see docs/WokBowl-Plan.md): the iron wok
 * and the bamboo steamer, the sticky rice crop, pulled noodles, bean sauce, fish bones, the burnt wok dish, and the
 * floor cushions. The dishes are {@link com.jaymoskitchen.cooking.Dish}es (Method WOK and STEAM).
 */
public final class WokBowl {
	public static WokBlock WOK;
	public static SteamerBlock STEAMER;
	public static StickyRiceBlock STICKY_RICE_CROP;
	public static Item WOK_ITEM, STEAMER_ITEM, NOODLES, STICKY_RICE, BEAN_SAUCE, FISH_BONES, BURNT_WOK_DISH;
	public static final Map<DyeColor, CushionBlock> CUSHIONS = new EnumMap<>(DyeColor.class);

	/**
	 * The player tag a Mohknee cook's lesson sets (Jaymo's Kingdoms' wok lessons): it lets the Tool Forge make a wok
	 * (Jaymo's Powers) and the grid make a steamer. Kept across death.
	 */
	public static final String KNOWN_TAG = "jaymoskitchen.wok_known";

	/** The burnt wok dish: a little food, and a chance it turns the stomach. */
	static final int BURNT_NUTRITION = 2;
	static final float BURNT_SATURATION = 0.1F, BURNT_NAUSEA_CHANCE = 0.4F;
	static final int BURNT_NAUSEA_TICKS = 8 * 20;

	private WokBowl() {
	}

	public static void register() {
		BlockBehaviour.Properties metal = BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(0.5F, 6.0F)
			.sound(BlockSoundSets.LANTERN).noOcclusion().pushReaction(PushReaction.POPPED);
		WOK = block("wok", WokBlock::new, metal);
		STEAMER = block("bamboo_steamer", SteamerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(0.5F)
			.sound(BlockSoundSets.BAMBOO_WOOD).noOcclusion().pushReaction(PushReaction.POPPED));
		STICKY_RICE_CROP = block("sticky_rice_crop", StickyRiceBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).noCollision()
			.randomTicks().instabreak().sound(BlockSoundSets.CROP).pushReaction(PushReaction.POPPED));
		WOK_ITEM = blockItem("wok", WOK, new Item.Properties().useBlockDescriptionPrefix().stacksTo(1));
		STEAMER_ITEM = blockItem("bamboo_steamer", STEAMER, new Item.Properties().useBlockDescriptionPrefix());
		STICKY_RICE = blockItem("sticky_rice", STICKY_RICE_CROP, new Item.Properties().useItemDescriptionPrefix()
			.compostable(ContextIntProviders.COMPOSTABLE_LOW));
		NOODLES = item("noodles", new Item.Properties());
		BEAN_SAUCE = item("bean_sauce", new Item.Properties().stacksTo(16).craftRemainder(Items.GLASS_BOTTLE));
		FISH_BONES = item("fish_bones", new Item.Properties());
		BURNT_WOK_DISH = item("burnt_wok_dish", new Item.Properties().stacksTo(16).food(
			new FoodProperties.Builder().nutrition(BURNT_NUTRITION).saturationModifier(BURNT_SATURATION).build(),
			Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(
				new MobEffectInstance(MobEffects.NAUSEA, BURNT_NAUSEA_TICKS, 0), BURNT_NAUSEA_CHANCE)).build()));
		for (DyeColor color : DyeColor.values()) {
			CushionBlock cushion = block(color.getName() + "_floor_cushion", p -> new CushionBlock(color, p), BlockBehaviour.Properties.of()
				.mapColor(net.minecraft.world.level.material.MapColor.DYE_TO_DEFAULT_COLOR.pick(color)).strength(0.8F).sound(BlockSoundSets.WOOL).noOcclusion().ignitedByLava());
			CUSHIONS.put(color, cushion);
			blockItem(color.getName() + "_floor_cushion", cushion, new Item.Properties().useBlockDescriptionPrefix());
		}
		// what a Mohknee cook taught isn't forgotten in death
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
			if (knows(oldPlayer)) {
				newPlayer.addTag(KNOWN_TAG);
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(new ItemStack(WOK_ITEM));
			output.accept(new ItemStack(STEAMER_ITEM));
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COLORED_BLOCKS).register(output -> {
			for (CushionBlock cushion : CUSHIONS.values()) {
				output.accept(new ItemStack(cushion));
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.accept(new ItemStack(STICKY_RICE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(new ItemStack(NOODLES));
			output.accept(new ItemStack(BEAN_SAUCE));
			output.accept(new ItemStack(FISH_BONES));
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> output.accept(new ItemStack(BURNT_WOK_DISH)));
	}

	/** Whether a Mohknee cook has taught this player the wok and the steamer. */
	public static boolean knows(net.minecraft.world.entity.player.Player player) {
		return player.entityTags().contains(KNOWN_TAG);
	}

	private static Item item(String id, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	private static Item blockItem(String id, Block block, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, properties.setId(key)));
	}

	private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}
}
