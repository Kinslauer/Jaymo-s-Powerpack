package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.bosses.BossConstellations;
import com.jaymoskingdoms.bosses.BossStages;
import com.mojang.serialization.Codec;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/**
 * The Elemental Titans, ported from Celestial Ascent by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}):
 * the {@link StormTitan}, {@link FrostTitan}, {@link TideTitan} and {@link MagmaTitan}, one for each {@link Element}, and what
 * goes with them:
 * <ul>
 * <li><b>Sigils</b>, each made by its element in the world, never at a crafting grid:
 * <ul>
 * <li>the <b>storm sigil</b>: real lightning (a storm's, a trident's, a Stormborn's Thunderclap; not a bolt for show) that
 * strikes a lightning rod standing on a block of amethyst burns the amethyst to calcite and throws a storm sigil out beside
 * the rod ({@link #rodStruck}, {@code mixin.StormSigilBoltMixin});</li>
 * <li>the <b>frost sigil</b>: snow falling into an empty cauldron that stands on a block of amethyst freezes the amethyst
 * through; it cracks to calcite and the sigil is left in the cauldron's place of snow ({@link #cauldronFilled});</li>
 * <li>the <b>magma sigil</b>: lava dripping from pointed dripstone into an empty cauldron on a block of amethyst bakes the
 * amethyst to calcite, and the sigil comes up out of the lava ({@link #cauldronFilled});</li>
 * <li>the <b>tide sigil</b>: the sea gives one up, now and then ({@link #TIDE_CATCH}), to a line cast over the open ocean on
 * a full moon's night, when the tide runs highest ({@link #fished}).</li>
 * </ul></li>
 * <li><b>Altars</b> ({@link TitanAltarBlock}), one in each element's shrine: lay the sigil on it to wake the titan. The
 * shrines are the source's own ({@code worldgen/structure/<element>_shrine}): the storm's on the jagged and stony peaks, the
 * frost's on the frozen peaks, snowy slopes and ice spikes, the tide's a sea stack in the shallower oceans by the coasts, the
 * magma's out of the Nether's lava sea (nether wastes and basalt deltas) and on the ashlands' black sand. Smiths and the
 * Keeper sell maps to them ({@link ShrineMaps}).</li>
 * <li>Their drops (loot tables {@code entities/<element>_titan}, shared out by damage dealt, {@code StagedBoss}): its
 * {@link TitanCoreItem core}, which binds into a spell tome of its element ({@link #TOME_CORE}), and three to five
 * {@link #TITAN_SHARD}s. Each kill lights the titan's constellation in the slayers' night sky ({@link BossConstellations}).</li>
 * </ul>
 */
public final class Titans {
	public static EntityType<StormTitan> STORM_TITAN;
	public static EntityType<FrostTitan> FROST_TITAN;
	public static EntityType<TideTitan> TIDE_TITAN;
	public static EntityType<MagmaTitan> MAGMA_TITAN;
	public static Item STORM_SIGIL, FROST_SIGIL, TIDE_SIGIL, MAGMA_SIGIL;
	public static Item STORM_TITAN_CORE, FROST_TITAN_CORE, TIDE_TITAN_CORE, MAGMA_TITAN_CORE, TITAN_SHARD;
	public static Block STORM_ALTAR, FROST_ALTAR, TIDE_ALTAR, MAGMA_ALTAR;
	/** Every altar's memory (registered as the storm altar's first, so altars already placed keep theirs). */
	public static BlockEntityType<TitanAltarBlock.Altar> ALTAR_ENTITY;
	/** The element of the titan core bound into a spell tome ({@link TitanCoreItem}). */
	public static DataComponentType<String> TOME_CORE;

	/** The tide sigil: the share of catches from the open ocean on a full moon's night that are one. */
	static final float TIDE_CATCH = 0.04F;

	private Titans() {
	}

	public static void register() {
		BossStages.register();
		TitanFx.register();
		TOME_CORE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("tome_titan_core"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

		STORM_TITAN = Beasts.type("storm_titan", EntityType.Builder.of(StormTitan::new, MobCategory.MONSTER).sized(2.2F, 4.5F)
			.clientTrackingRange(10).fireImmune(), StormTitan.createAttributes());
		FROST_TITAN = Beasts.type("frost_titan", EntityType.Builder.of(FrostTitan::new, MobCategory.MONSTER).sized(2.0F, 4.0F)
			.clientTrackingRange(10), FrostTitan.createAttributes());
		TIDE_TITAN = Beasts.type("tide_titan", EntityType.Builder.of(TideTitan::new, MobCategory.MONSTER).sized(2.0F, 4.2F)
			.clientTrackingRange(10), TideTitan.createAttributes());
		MAGMA_TITAN = Beasts.type("magma_titan", EntityType.Builder.of(MagmaTitan::new, MobCategory.MONSTER).sized(2.4F, 4.6F)
			.clientTrackingRange(10).fireImmune(), MagmaTitan.createAttributes());

		STORM_SIGIL = sigil("storm_sigil");
		FROST_SIGIL = sigil("frost_sigil");
		TIDE_SIGIL = sigil("tide_sigil");
		MAGMA_SIGIL = sigil("magma_sigil");
		STORM_TITAN_CORE = core("storm_titan_core", Element.STORM);
		FROST_TITAN_CORE = core("frost_titan_core", Element.FROST);
		TIDE_TITAN_CORE = core("tide_titan_core", Element.TIDE);
		MAGMA_TITAN_CORE = core("magma_titan_core", Element.MAGMA);
		TITAN_SHARD = item("titan_shard", new Item.Properties().rarity(Rarity.UNCOMMON).fireResistant());

		STORM_ALTAR = altar(Element.STORM, MapColor.TERRACOTTA_WHITE, SoundType.AMETHYST);
		FROST_ALTAR = altar(Element.FROST, MapColor.ICE, SoundType.GLASS);
		TIDE_ALTAR = altar(Element.TIDE, MapColor.COLOR_CYAN, SoundType.STONE);
		MAGMA_ALTAR = altar(Element.MAGMA, MapColor.COLOR_BLACK, SoundType.BASALT);
		ALTAR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("storm_altar"),
			new BlockEntityType<>(TitanAltarBlock.Altar::new, Set.of(STORM_ALTAR, FROST_ALTAR, TIDE_ALTAR, MAGMA_ALTAR)));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			for (Element e : Element.values()) {
				output.accept(e.sigil());
				output.accept(e.core());
			}
			output.accept(TITAN_SHARD);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			for (Element e : Element.values()) {
				output.accept(e.altar());
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.unwrapKey().filter(BuiltInLootTables.FISHING::equals).isPresent()
				&& context.getOptional(LootContextParams.THIS_ENTITY) instanceof FishingHook hook && fished(hook)) {
				drops.clear();
				drops.add(new ItemStack(TIDE_SIGIL));
			}
		});
		TitanArmour.register();
		ShrineMaps.register();
		BossConstellations.register();
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	private static Item sigil(String name) {
		return item(name, new Item.Properties().rarity(Rarity.RARE).stacksTo(16).fireResistant().component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));
	}

	private static Item core(String name, Element element) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new TitanCoreItem(new Item.Properties().rarity(Rarity.RARE).fireResistant().setId(key),
			element));
	}

	private static Block altar(Element element, MapColor color, SoundType sound) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(element.key + "_altar"));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, new TitanAltarBlock(BlockBehaviour.Properties.of().mapColor(color)
			.strength(-1.0F, 3600000.0F).sound(sound).lightLevel(s -> 7).noOcclusion().setId(key), element));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, key.identifier());
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}

	/** How much harder the bolts of {@code tome} hit: {@link TitanCoreItem#BOUND_BOLTS} with a titan's core bound into it. */
	public static float tomeBoost(ItemStack tome) {
		return tome.has(TOME_CORE) ? TitanCoreItem.BOUND_BOLTS : 1.0F;
	}

	/** Throws {@code sigil} up out of {@code at}, with its element's burst and {@code sound}. */
	private static void throwSigil(ServerLevel level, Vec3 at, Item sigil, int color, SoundEvent sound) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(sigil), (level.getRandom().nextDouble() - 0.5) * 0.2, 0.3,
			(level.getRandom().nextDouble() - 0.5) * 0.2);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
		Fx.burst(level, at.x, at.y, at.z, color, 1.2F, 24, 0.4, 0.4, 0.4);
		level.playSound(null, BlockPos.containing(at), sound, SoundSource.BLOCKS, 2.0F, 0.6F);
	}

	/**
	 * Real lightning struck the rod at {@code rod} ({@code mixin.StormSigilBoltMixin}): standing on a block of amethyst, the
	 * amethyst burns to calcite and a storm sigil is thrown out beside the rod.
	 */
	public static void rodStruck(ServerLevel level, BlockPos rod) {
		if (!(level.getBlockState(rod).getBlock() instanceof LightningRodBlock)) {
			return;
		}
		BlockPos under = rod.below();
		if (!level.getBlockState(under).is(Blocks.AMETHYST_BLOCK)) {
			return;
		}
		level.setBlockAndUpdate(under, Blocks.CALCITE.defaultBlockState());
		throwSigil(level, Vec3.atCenterOf(rod).add(0, 0.6, 0), STORM_SIGIL, StormTitan.COLOR, SoundEvents.AMETHYST_BLOCK_RESONATE);
	}

	/**
	 * An empty cauldron at {@code pos} has just been filled by the world ({@code mixin.TitanSigilCauldronMixin}): falling snow
	 * (a powder snow cauldron now) or lava dripping from dripstone (a lava cauldron now). Standing on a block of amethyst, the
	 * amethyst turns to calcite, the cauldron is emptied and the frost or magma sigil comes up out of it.
	 */
	public static void cauldronFilled(ServerLevel level, BlockPos pos) {
		BlockPos under = pos.below();
		if (!level.getBlockState(under).is(Blocks.AMETHYST_BLOCK)) {
			return;
		}
		boolean snow = level.getBlockState(pos).is(Blocks.POWDER_SNOW_CAULDRON), lava = level.getBlockState(pos).is(Blocks.LAVA_CAULDRON);
		if (!snow && !lava) {
			return;
		}
		level.setBlockAndUpdate(under, Blocks.CALCITE.defaultBlockState());
		level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
		Vec3 at = Vec3.atCenterOf(pos).add(0, 0.6, 0);
		if (snow) {
			throwSigil(level, at, FROST_SIGIL, FrostTitan.COLOR, SoundEvents.GLASS_BREAK);
		} else {
			throwSigil(level, at, MAGMA_SIGIL, MagmaTitan.COLOR, SoundEvents.LAVA_EXTINGUISH);
		}
	}

	/** Whether this catch is a tide sigil: over open ocean, at night under a full moon, and the sea's odds. */
	static boolean fished(FishingHook hook) {
		Player angler = hook.getPlayerOwner();
		if (angler == null || !(hook.level() instanceof ServerLevel level) || !level.getBiome(hook.blockPosition()).is(BiomeTags.IS_OCEAN)
			|| !level.canSeeSky(hook.blockPosition().above())) {
			return false;
		}
		ServerLevel overworld = level.getServer().overworld();
		if (!Vampires.night(overworld.getOverworldClockTime())
			|| overworld.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, BlockPos.ZERO) != MoonPhase.FULL_MOON) {
			return false;
		}
		return level.getRandom().nextFloat() < TIDE_CATCH;
	}
}
