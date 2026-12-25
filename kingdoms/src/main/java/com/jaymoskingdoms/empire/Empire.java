package com.jaymoskingdoms.empire;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.bosses.BossConstellations;
import com.jaymoskingdoms.bosses.BossRites;
import com.jaymoskingdoms.bosses.BoundCoreItem;
import com.jaymoskingdoms.bosses.StagedBoss;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The Lost Ender Empire, the End's bosses (Celestial Ascent's second step, ported from it by lonitys, GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}):
 * <ul>
 * <li><b>The Ruined Capital</b> ({@code worldgen/structure/ruined_capital}, the source's own template) on the outer End
 * islands' high ground: three dark {@link PylonBlock Imperial Pylons}, each guarded by {@link SentinelConstruct}s, and the
 * throne hall sealed by an {@link #IMPERIAL_BARRIER} until all three are lit.</li>
 * <li><b>The Throne Colossus</b> ({@link ThroneColossus}), woken by a {@link #DRAGON_HEART} offered at the
 * {@link ThroneBlock Empty Throne}. It drops its {@link #COLOSSUS_CORE}, which binds into a spell tome
 * ({@link BoundCoreItem}).</li>
 * <li><b>The Ender Dragon's heart</b>: when the dragon dies, every player near it gets a Dragon Heart of their own (dropped at
 * their feet for them alone), so two players both get the key to the throne, and its constellation, Draco, is lit for them
 * ({@link BossConstellations}).</li>
 * </ul>
 */
public final class Empire {
	/** How near the dying Ender Dragon a player must be to get a heart (the same reach as the world tiers' credit for it). */
	public static final double HEART_RANGE = 160.0;

	public static EntityType<SentinelConstruct> SENTINEL;
	public static EntityType<ThroneColossus> THRONE_COLOSSUS;
	public static Item DRAGON_HEART, IMPERIAL_PLATING, COLOSSUS_CORE;
	public static Block IMPERIAL_PYLON, IMPERIAL_BARRIER, EMPTY_THRONE;
	public static BlockEntityType<PylonBlock.Pylon> PYLON_ENTITY;

	private Empire() {
	}

	public static void register() {
		BossRites.register();
		SENTINEL = Beasts.type("sentinel_construct", EntityType.Builder.of(SentinelConstruct::new, MobCategory.MONSTER).sized(1.6F, 3.2F)
			.clientTrackingRange(10), SentinelConstruct.createAttributes());
		THRONE_COLOSSUS = Beasts.type("throne_colossus", EntityType.Builder.of(ThroneColossus::new, MobCategory.MONSTER).sized(3.0F, 6.0F)
			.clientTrackingRange(12).fireImmune(), ThroneColossus.createAttributes());

		DRAGON_HEART = item("dragon_heart", Item::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant().stacksTo(16));
		IMPERIAL_PLATING = item("imperial_plating", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());
		COLOSSUS_CORE = item("colossus_core", p -> new BoundCoreItem(p, "throne_colossus", ThroneColossus.COLOR),
			new Item.Properties().rarity(Rarity.EPIC).fireResistant().component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));

		IMPERIAL_PYLON = block("imperial_pylon", PylonBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
			.strength(-1.0F, 3600000.0F).sound(SoundType.AMETHYST).lightLevel(s -> s.getValue(PylonBlock.LIT) ? 15 : 6).noOcclusion()
			.pushReaction(PushReaction.IMMOVEABLE));
		IMPERIAL_BARRIER = block("imperial_barrier", TransparentBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_MAGENTA)
			.strength(-1.0F, 3600000.0F).sound(SoundType.GLASS).lightLevel(s -> 8).noOcclusion().noLootTable()
			.isSuffocating((s, l, p) -> false).pushReaction(PushReaction.IMMOVEABLE));
		EMPTY_THRONE = block("empty_throne", ThroneBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
			.strength(-1.0F, 3600000.0F).sound(SoundType.STONE).lightLevel(s -> 7).noOcclusion());
		PYLON_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("imperial_pylon"),
			new BlockEntityType<>(PylonBlock.Pylon::new, java.util.Set.of(IMPERIAL_PYLON)));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(DRAGON_HEART);
			output.accept(IMPERIAL_PLATING);
			output.accept(COLOSSUS_CORE);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(IMPERIAL_PYLON);
			output.accept(IMPERIAL_BARRIER);
			output.accept(EMPTY_THRONE);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof EnderDragon dragon && dragon.level() instanceof ServerLevel level) {
				dragonFell(level, dragon);
			}
		});
	}

	/** The Ender Dragon has died: a Dragon Heart for every player near it, and Draco lit for them. */
	static void dragonFell(ServerLevel level, EnderDragon dragon) {
		com.jaymoskingdoms.PassingLines.dragonFell(level.getServer());
		List<ServerPlayer> near = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (p.isAlive() && !p.isSpectator() && p.distanceToSqr(dragon) < HEART_RANGE * HEART_RANGE) {
				near.add(p);
			}
		}
		for (ServerPlayer p : near) {
			StagedBoss.giveOwned(level, p, new ItemStack(DRAGON_HEART));
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		BossConstellations.lit(level, "minecraft:ender_dragon", near);
	}

	private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, key.identifier());
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}
}
