package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * What Powers takes from Marium's Soulslike Weaponry by MariumBacchus (CC0; see {@code licenses/soulslike-weaponry/NOTICE}),
 * rewritten on 26.3: its weapons, armour, effects and enchantments, and the metals and spoils they're made from. Its
 * places, bosses, monsters and blocks are Kingdoms' ({@code com.jaymoskingdoms.soulslike}), which drop these (Powers fills
 * Kingdoms' {@code boss_drops/*}, {@code mob_drops/*} and {@code summons/*} item tags). Names as Andy renamed them (Dec 15):
 * the Lord Souls are Sovereign Souls, the Arkenstone the Heartstone, Twinkling Titanite the Starforge Shard. So far:
 * <ul>
 * <li>The eight Sovereign Souls the bosses leave (the purple the Ender Dragon), with their lore.</li>
 * <li>The metals: moonstone and verglas (from Kingdoms' ores), the Verglas Block, the Soul Infused Ingot (a Lost Soul round
 * an iron ingot), demon hearts (eaten, they strengthen and sicken), molten into Demonite Chunks and smelted into Crimson
 * Ingots; the Withered Demon Heart (smelted, netherite; on the Blackstone Pedestal, the Decaying King), the Heartstone,
 * the Starforge Shard, the Iron Skull, the Essences of Eventide (at the Old Moon Altar, the Fallen Icon) and
 * Luminescence.</li>
 * <li>Infused Quicksilver Bullets, the hunters' guns' ammunition.</li>
 * <li>Moonstone tools, and the Moonstone Compass ({@link MoonstoneCompass}).</li>
 * <li>Glass Vials, Blood Vials ({@link BloodVial}) and the Recipe Page that tells how to fill them.</li>
 * </ul>
 */
public final class Soulslike {
	/** Moonstone tools: as the old mod's (1721 uses, mining speed 8.5, +3 damage, enchantability 12), mining what diamond does. */
	public static final TagKey<Item> MOONSTONE_TOOL_MATERIALS = TagKey.create(Registries.ITEM, JaymosPowers.id("moonstone_tool_materials"));
	static final ToolMaterial MOONSTONE_TOOL = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1721, 8.5F, 3.0F, 12, MOONSTONE_TOOL_MATERIALS);
	/** A demon heart eaten: its food, and its strength and sickness (ticks), as the old mod's. */
	static final int DEMON_HEART_FOOD = 4, DEMON_HEART_STRENGTH = 150, DEMON_HEART_NAUSEA = 400;
	static final float DEMON_HEART_SATURATION = 6.0F;
	/** How many quicksilver bullets and blood vials go in a stack. */
	static final int BULLET_STACK = 20, VIAL_STACK = 20;

	/** Everything in the Soulslike Arms tab, in order. */
	static final List<Item> TAB = new ArrayList<>();

	public static Item SOVEREIGN_SOUL_RED, SOVEREIGN_SOUL_DARK, SOVEREIGN_SOUL_VOID, SOVEREIGN_SOUL_ROSE, SOVEREIGN_SOUL_PURPLE,
		SOVEREIGN_SOUL_WHITE, SOVEREIGN_SOUL_DAY_STALKER, SOVEREIGN_SOUL_NIGHT_PROWLER;
	public static Item MOONSTONE, VERGLAS, DEMON_HEART, MOLTEN_DEMON_HEART, DEMONITE_CHUNK, CRIMSON_INGOT, SOUL_INGOT, WITHERED_DEMON_HEART,
		HEARTSTONE, ESSENCE_OF_EVENTIDE, ESSENCE_OF_LUMINESCENCE, STARFORGE_SHARD, IRON_SKULL, INFUSED_QUICKSILVER_BULLET, RECIPE_PAGE,
		GLASS_VIAL, BLOOD_VIAL, MOONSTONE_COMPASS, MOONSTONE_SHOVEL, MOONSTONE_PICKAXE, MOONSTONE_AXE, MOONSTONE_HOE;
	public static Block VERGLAS_BLOCK;

	private Soulslike() {
	}

	public static void init() {
		Function<Item.Properties, Item.Properties> soul = p -> p.rarity(Rarity.EPIC).fireResistant();
		SOVEREIGN_SOUL_RED = item("sovereign_soul_red", SoulsLore::new, soul);
		SOVEREIGN_SOUL_DARK = item("sovereign_soul_dark", SoulsLore::new, soul);
		SOVEREIGN_SOUL_VOID = item("sovereign_soul_void", SoulsLore::new, soul);
		SOVEREIGN_SOUL_ROSE = item("sovereign_soul_rose", SoulsLore::new, soul);
		SOVEREIGN_SOUL_PURPLE = item("sovereign_soul_purple", SoulsLore::new, soul);
		SOVEREIGN_SOUL_WHITE = item("sovereign_soul_white", SoulsLore::new, soul);
		SOVEREIGN_SOUL_DAY_STALKER = item("sovereign_soul_day_stalker", SoulsLore::new, soul);
		SOVEREIGN_SOUL_NIGHT_PROWLER = item("sovereign_soul_night_prowler", SoulsLore::new, soul);

		MOONSTONE = item("moonstone", Item::new, Function.identity());
		VERGLAS = item("verglas", Item::new, Function.identity());
		VERGLAS_BLOCK = block("verglas_block", TransparentBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
			.strength(5.0F, 6.0F).sound(SoundType.AMETHYST).noOcclusion().requiresCorrectToolForDrops()
			.isValidSpawn(Blocks::never).isRedstoneConductor(Blocks::never).isSuffocating(Blocks::never).isViewBlocking((state, level, pos, box) -> false));
		SOUL_INGOT = item("soul_ingot", Item::new, Function.identity());
		DEMON_HEART = item("demon_heart", SoulsLore::new, p -> p.food(
			new FoodProperties.Builder().nutrition(DEMON_HEART_FOOD).saturationModifier(DEMON_HEART_SATURATION).alwaysEdible().build(),
			Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(List.of(
				new MobEffectInstance(MobEffects.STRENGTH, DEMON_HEART_STRENGTH, 0),
				new MobEffectInstance(MobEffects.NAUSEA, DEMON_HEART_NAUSEA, 0)))).build()));
		MOLTEN_DEMON_HEART = item("molten_demon_heart", Item::new, Function.identity());
		DEMONITE_CHUNK = item("demonite_chunk", SoulsLore::new, Function.identity());
		CRIMSON_INGOT = item("crimson_ingot", Item::new, Function.identity());
		WITHERED_DEMON_HEART = item("withered_demon_heart", SoulsLore::new, p -> p.rarity(Rarity.RARE).fireResistant());
		HEARTSTONE = item("heartstone", SoulsLore::new, p -> p.rarity(Rarity.RARE).fireResistant());
		ESSENCE_OF_EVENTIDE = item("essence_of_eventide", SoulsLore::new, p -> p.rarity(Rarity.RARE).fireResistant());
		ESSENCE_OF_LUMINESCENCE = item("essence_of_luminescence", SoulsLore::new, p -> p.rarity(Rarity.RARE).fireResistant());
		STARFORGE_SHARD = item("starforge_shard", Item::new, p -> p.rarity(Rarity.RARE));
		IRON_SKULL = item("iron_skull", Item::new, Function.identity());
		INFUSED_QUICKSILVER_BULLET = item("infused_quicksilver_bullet", Item::new, p -> p.stacksTo(BULLET_STACK));
		MOONSTONE_COMPASS = item("moonstone_compass", MoonstoneCompass::new, p -> p.rarity(Rarity.RARE));
		MOONSTONE_SHOVEL = item("moonstone_shovel", Item::new, p -> p.shovel(MOONSTONE_TOOL, 1.5F, -3.0F));
		MOONSTONE_PICKAXE = item("moonstone_pickaxe", Item::new, p -> p.pickaxe(MOONSTONE_TOOL, 1.0F, -2.8F));
		MOONSTONE_AXE = item("moonstone_axe", Item::new, p -> p.axe(MOONSTONE_TOOL, 5.0F, -3.0F));
		MOONSTONE_HOE = item("moonstone_hoe", Item::new, p -> p.hoe(MOONSTONE_TOOL, -3.0F, 0.0F));
		GLASS_VIAL = item("glass_vial", Item::new, Function.identity());
		BLOOD_VIAL = item("blood_vial", BloodVial::new, p -> p.stacksTo(VIAL_STACK));
		RECIPE_PAGE = item("recipe_page", SoulsLore::new, p -> p.rarity(Rarity.UNCOMMON).fireResistant());
		SoulsArms.init();

		ResourceKey<CreativeModeTab> tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, JaymosPowers.id("soulslike"));
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tab, FabricCreativeModeTab.builder()
			.title(Component.translatable("itemGroup.jaymospowers.soulslike"))
			.icon(() -> new ItemStack(SOVEREIGN_SOUL_WHITE))
			.build());
		CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> TAB.forEach(output::accept));

		// the Ender Dragon leaves the purple Sovereign Soul (as the old mod had it), on the exit portal's pillar where it falls
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.getType() == EntityTypes.ENDER_DRAGON && entity.level() instanceof ServerLevel level) {
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
				ItemEntity drop = new ItemEntity(level, 0.5, Math.max(y, level.getMinY() + 1) + 0.5, 0.5, new ItemStack(SOVEREIGN_SOUL_PURPLE));
				drop.setUnlimitedLifetime();
				level.addFreshEntity(drop);
			}
		});
	}

	static Item item(String id, Function<Item.Properties, Item> factory, Function<Item.Properties, Item.Properties> props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		Item item = Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.apply(new Item.Properties().setId(key))));
		TAB.add(item);
		return item;
	}

	static Block block(String id, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(id));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		item(id, p -> new BlockItem(block, p), Item.Properties::useBlockDescriptionPrefix);
		return block;
	}
}
