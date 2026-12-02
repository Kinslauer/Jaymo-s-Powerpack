package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.bosses.BossRites;
import com.jaymoskingdoms.bosses.BoundCoreItem;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The great foes above and beyond (Celestial Ascent's third and fourth steps, ported from it by lonitys, GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}), placed in our own worlds, no new dimension:
 * <ul>
 * <li><b>The sanctums</b> in the Aether's open sky ({@code worldgen/structure/<boss>_sanctum}, the source's own templates,
 * kept where nothing of the Aether's land is near them, {@link OpenSkyStructure}): the {@link AstralSeraph}'s high over the
 * islands, the {@link NebulaLeviathan}'s in the open sky under them, the {@link SunHerald}'s between. Each altar
 * ({@link SanctumAltarBlock}) takes sixteen stardust, mined from the sanctums' stardust ore; the Herald's asks a world
 * played at Dread or harder, and the Seraph and the Leviathan slain first. The Herald drops
 * {@link DormantStarCoreItem dormant star cores} that wake under the night sky.</li>
 * <li><b>The Void Sovereign</b> ({@link VoidSovereign}, 3,000 health, Legend only) on its island of crumbling
 * {@link AbyssalStoneBlock abyssal stone} hanging over the End's void ({@code worldgen/structure/void_island}): mine the void
 * essence in it while the ground cracks away, make an {@link AbyssalBeaconItem Abyssal Beacon} and light it there. The
 * worthy reach it by falling through the bottom of the Aether ({@link VoidFall}), anyone through the End.</li>
 * </ul>
 */
public final class Stars {
	public static EntityType<AstralSeraph> SERAPH;
	public static EntityType<NebulaLeviathan> LEVIATHAN;
	public static EntityType<SunHerald> HERALD;
	public static EntityType<VoidSovereign> VOID_SOVEREIGN;
	public static EntityType<VoidWraith> VOID_WRAITH;
	public static Block STARSTONE, STARLIT_STARSTONE, STARSTONE_BRICKS, STARDUST_ORE, STAR_CRYSTAL, ABYSSAL_STONE, CRUMBLED_ABYSSAL_STONE,
		VOID_ESSENCE_ORE, SERAPH_ALTAR, LEVIATHAN_ALTAR, HERALD_ALTAR;
	public static Item STARDUST, DORMANT_STAR_CORE, STAR_CORE, VOID_ESSENCE, VOID_HEART, ABYSSAL_BEACON;
	public static BlockEntityType<SanctumAltarBlock.Altar> SANCTUM_ALTAR_ENTITY;
	/** A dormant star core's gathered starlight (seconds of open night sky). */
	public static DataComponentType<Integer> STAR_CHARGE;

	private Stars() {
	}

	private static BlockBehaviour.Properties starstone() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE);
	}

	private static BlockBehaviour.Properties altar() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(-1.0F, 3600000.0F).sound(SoundType.AMETHYST).noOcclusion()
			.lightLevel(s -> 12).pushReaction(PushReaction.IMMOVEABLE);
	}

	public static void register() {
		BossRites.register();
		OpenSkyStructure.register();
		VoidFall.register();
		SERAPH = Beasts.type("astral_seraph", EntityType.Builder.of(AstralSeraph::new, MobCategory.MONSTER).sized(2.0F, 3.2F).fireImmune()
			.clientTrackingRange(12), AstralSeraph.createAttributes());
		LEVIATHAN = Beasts.type("nebula_leviathan", EntityType.Builder.of(NebulaLeviathan::new, MobCategory.MONSTER).sized(2.6F, 2.0F).fireImmune()
			.clientTrackingRange(12), NebulaLeviathan.createAttributes());
		HERALD = Beasts.type("sun_herald", EntityType.Builder.of(SunHerald::new, MobCategory.MONSTER).sized(1.8F, 4.0F).fireImmune()
			.clientTrackingRange(12), SunHerald.createAttributes());
		VOID_SOVEREIGN = Beasts.type("void_sovereign", EntityType.Builder.of(VoidSovereign::new, MobCategory.MONSTER).sized(2.6F, 5.4F).fireImmune()
			.clientTrackingRange(12), VoidSovereign.createAttributes());
		VOID_WRAITH = Beasts.type("void_wraith", EntityType.Builder.of(VoidWraith::new, MobCategory.MONSTER).sized(0.5F, 0.9F).fireImmune()
			.clientTrackingRange(8), VoidWraith.createAttributes());

		STAR_CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("star_charge"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		STARDUST = item("stardust", Item::new, new Item.Properties().rarity(Rarity.RARE));
		DORMANT_STAR_CORE = item("dormant_star_core", DormantStarCoreItem::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant().stacksTo(16));
		STAR_CORE = item("star_core", Item::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant().stacksTo(16)
			.component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));
		VOID_ESSENCE = item("void_essence", Item::new, new Item.Properties().rarity(Rarity.EPIC));
		VOID_HEART = item("void_heart", p -> new BoundCoreItem(p, "void_sovereign", VoidSovereign.COLOR), new Item.Properties().rarity(Rarity.EPIC)
			.fireResistant().stacksTo(1).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));
		ABYSSAL_BEACON = item("abyssal_beacon", AbyssalBeaconItem::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant().stacksTo(1));

		STARSTONE = block("starstone", Block::new, starstone());
		STARLIT_STARSTONE = block("starlit_starstone", Block::new, starstone().lightLevel(s -> 4));
		STARSTONE_BRICKS = block("starstone_bricks", Block::new, starstone());
		STARDUST_ORE = block("stardust_ore", p -> new DropExperienceBlock(UniformInt.of(4, 8), p), starstone().strength(4.5F, 9.0F).lightLevel(s -> 7));
		STAR_CRYSTAL = block("star_crystal", p -> new AmethystClusterBlock(7.0F, 3.0F, p), BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_LIGHT_BLUE).strength(1.5F).sound(SoundType.AMETHYST_CLUSTER).lightLevel(s -> 10).noOcclusion()
			.pushReaction(PushReaction.POPPED));
		ABYSSAL_STONE = block("abyssal_stone", AbyssalStoneBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(3.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE));
		CRUMBLED_ABYSSAL_STONE = blockOnly("crumbled_abyssal_stone", CrumbledStoneBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.NONE).noCollision().noOcclusion().noLootTable().replaceable().pushReaction(PushReaction.POPPED));
		VOID_ESSENCE_ORE = block("void_essence_ore", p -> new DropExperienceBlock(UniformInt.of(6, 12), p), BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_PURPLE).strength(5.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE).lightLevel(s -> 9));
		SERAPH_ALTAR = block("seraph_altar", p -> new SanctumAltarBlock(p, () -> SERAPH, List.of(), null, AstralSeraph.COLOR), altar());
		LEVIATHAN_ALTAR = block("leviathan_altar", p -> new SanctumAltarBlock(p, () -> LEVIATHAN, List.of(), null, NebulaLeviathan.COLOR), altar());
		HERALD_ALTAR = block("herald_altar", p -> new SanctumAltarBlock(p, () -> HERALD,
			List.of("jaymoskingdoms:astral_seraph", "jaymoskingdoms:nebula_leviathan"), WorldTiers.Tier.DREAD, SunHerald.COLOR), altar());
		SANCTUM_ALTAR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("sanctum_altar"),
			new BlockEntityType<>(SanctumAltarBlock.Altar::new, Set.of(SERAPH_ALTAR, LEVIATHAN_ALTAR, HERALD_ALTAR)));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(STARDUST);
			output.accept(DORMANT_STAR_CORE);
			output.accept(STAR_CORE);
			output.accept(VOID_ESSENCE);
			output.accept(VOID_HEART);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ABYSSAL_BEACON));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> {
			output.accept(STARSTONE);
			output.accept(STARLIT_STARSTONE);
			output.accept(STARSTONE_BRICKS);
			output.accept(ABYSSAL_STONE);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(STARDUST_ORE);
			output.accept(STAR_CRYSTAL);
			output.accept(VOID_ESSENCE_ORE);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(SERAPH_ALTAR);
			output.accept(LEVIATHAN_ALTAR);
			output.accept(HERALD_ALTAR);
		});
	}

	private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	private static Block blockOnly(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		Block block = blockOnly(name, make, properties);
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}
}
