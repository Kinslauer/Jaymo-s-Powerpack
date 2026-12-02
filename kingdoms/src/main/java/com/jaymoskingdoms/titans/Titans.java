package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.bosses.BossStages;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

/**
 * The Elemental Titans, ported from Celestial Ascent by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 * So far the {@link StormTitan}, and what goes with it:
 * <ul>
 * <li>{@link #STORM_SIGIL}, the <b>storm sigil</b>: made by the storm itself. Real lightning (a storm's, a trident's, a
 * Stormborn's Thunderclap; not a bolt for show) that strikes a lightning rod standing on a block of amethyst burns the
 * amethyst to calcite and throws a storm sigil out beside the rod ({@link #rodStruck}). No crafting recipe.</li>
 * <li>{@link #STORM_ALTAR}, the storm shrine's altar ({@link StormAltarBlock}): lay the sigil on it to wake the titan. The
 * shrines stand on the high peaks ({@code worldgen/structure/storm_shrine}, the source's own shrine).</li>
 * <li>Its drops (loot table {@code entities/storm_titan}, shared out by damage dealt, {@code StagedBoss}): one
 * {@link #STORM_TITAN_CORE} and three to five {@link #TITAN_SHARD}s. The Titan armour that uses them comes later.</li>
 * </ul>
 */
public final class Titans {
	public static EntityType<StormTitan> STORM_TITAN;
	public static Item STORM_SIGIL, STORM_TITAN_CORE, TITAN_SHARD;
	public static Block STORM_ALTAR;
	public static BlockEntityType<StormAltarBlock.Altar> ALTAR_ENTITY;

	private Titans() {
	}

	public static void register() {
		BossStages.register();
		STORM_TITAN = Beasts.type("storm_titan", EntityType.Builder.of(StormTitan::new, MobCategory.MONSTER).sized(2.2F, 4.5F)
			.clientTrackingRange(10).fireImmune(), StormTitan.createAttributes());
		STORM_SIGIL = item("storm_sigil", new Item.Properties().rarity(Rarity.RARE).stacksTo(16).fireResistant()
			.component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));
		STORM_TITAN_CORE = item("storm_titan_core", new Item.Properties().rarity(Rarity.RARE).fireResistant());
		TITAN_SHARD = item("titan_shard", new Item.Properties().rarity(Rarity.UNCOMMON).fireResistant());

		ResourceKey<Block> altarKey = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("storm_altar"));
		STORM_ALTAR = Registry.register(BuiltInRegistries.BLOCK, altarKey, new StormAltarBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.TERRACOTTA_WHITE).strength(-1.0F, 3600000.0F).sound(SoundType.AMETHYST).lightLevel(s -> 7).noOcclusion()
			.setId(altarKey)));
		ResourceKey<Item> altarItem = ResourceKey.create(Registries.ITEM, altarKey.identifier());
		Registry.register(BuiltInRegistries.ITEM, altarItem, new BlockItem(STORM_ALTAR, new Item.Properties().setId(altarItem).useBlockDescriptionPrefix()));
		ALTAR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("storm_altar"),
			new BlockEntityType<>(StormAltarBlock.Altar::new, Set.of(STORM_ALTAR)));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(STORM_SIGIL);
			output.accept(STORM_TITAN_CORE);
			output.accept(TITAN_SHARD);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(STORM_ALTAR));
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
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
		Vec3 at = Vec3.atCenterOf(rod).add(0, 0.6, 0);
		ItemEntity sigil = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(STORM_SIGIL), (level.getRandom().nextDouble() - 0.5) * 0.2, 0.3,
			(level.getRandom().nextDouble() - 0.5) * 0.2);
		sigil.setDefaultPickUpDelay();
		level.addFreshEntity(sigil);
		Fx.burst(level, at.x, at.y, at.z, StormTitan.COLOR, 1.2F, 24, 0.4, 0.4, 0.4);
		level.playSound(null, under, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 2.0F, 0.6F);
	}
}
