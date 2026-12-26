package com.jaymoskingdoms.sailing;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

/**
 * (0.7.7) Sailing, stage 1: ships built from blocks. The {@link HelmBlock} and {@link SailBlock}, the {@link Ship} they
 * make, and its packet. Our own take on the idea (block ships that sail), no one's code. (0.7.18) Stage 2: the wind in
 * her sails ({@link Winds}), {@link OarBlock oars}, {@link ShipCannonBlock guns} and their {@link ShipShot shot}, and
 * {@link ShipKits build kits}, after AlekiShips' ideas (MIT; no code or art of it is used).
 */
public final class Sailing {
	public static Block HELM, SAIL, OAR, CANNON, FRAME, BOMB_HATCH;
	public static Item HELM_ITEM, SAIL_ITEM, OAR_ITEM, CANNON_ITEM, ROUND_SHOT, HEAVY_SHOT, SHELL, CHAIN_SHOT, GRAPE_SHOT, STONE_SHOT, FIRE_SHOT, ROWBOAT_KIT, SLOOP_KIT, BRIG_KIT, SHIP_PLANS;
	/** More blueprints: the cog, frigate, fishing smack and galley kits. */
	public static Item COG_KIT, FRIGATE_KIT, SMACK_KIT, GALLEY_KIT;
	/** The Tinkerer's star engine and its bells ({@link StarShips}). */
	public static Block STAR_ENGINE, STAR_BELL, STAR_GUN, ESCAPE_HATCH;
	public static Item STAR_ENGINE_ITEM, STAR_BELL_ITEM, STAR_GUN_ITEM, ESCAPE_HATCH_ITEM, WAYFARER_PLANS, CAPTAINS_KEY;
	/** (medieval picks) A bomb hatch for a balloon's deck. */
	public static Item BOMB_HATCH_ITEM;

	private Sailing() {
	}

	public static void register() {
		Ship.register();
		ShipSounds.register();
		Flooding.register();
		Berths.register();
		MeldedGuns.register();
		SeaEvents.register();
		com.jaymoskingdoms.seas.IslandStructure.register();
		com.jaymoskingdoms.seas.HighSea.register();
		com.jaymoskingdoms.seas.Schools.register();
		com.jaymoskingdoms.seas.OpenSea.register();
		com.jaymoskingdoms.seas.SeaFloor.register();
		HELM = block("ship_helm", HelmBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS)
			.strength(2.0F).sound(SoundType.WOOD).noOcclusion().ignitedByLava());
		SAIL = block("sail", SailBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).instrument(NoteBlockInstrument.GUITAR)
			.strength(0.8F).sound(SoundType.WOOL).noOcclusion().ignitedByLava());
		// (0.7.18) oars, guns and the frames of build kits
		OAR = block("oar", OarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS)
			.strength(1.0F).sound(SoundType.WOOD).noOcclusion().ignitedByLava());
		CANNON = block("ship_cannon", ShipCannonBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
			.strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
		FRAME = block("ship_frame", ShipFrameBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.strength(0.3F).sound(SoundType.SCAFFOLDING).noOcclusion().noLootTable().ignitedByLava());
		// (medieval picks) a balloon's bomb hatch
		BOMB_HATCH = block("bomb_hatch", BombHatchBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).instrument(NoteBlockInstrument.BASS)
			.strength(3.0F).sound(SoundType.WOOD).noOcclusion().ignitedByLava());
		BOMB_HATCH_ITEM = blockItem("bomb_hatch", BOMB_HATCH);
		// a star engine, for ships that fly out into deep space
		STAR_ENGINE = block("star_engine", StarEngineBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
			.strength(4.0F, 1200.0F).sound(SoundType.COPPER).lightLevel(state -> 10).noOcclusion());
		STAR_BELL = block("star_bell", StarBellBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
			.strength(3.0F, 6.0F).sound(SoundType.COPPER).lightLevel(state -> 7).noOcclusion());
		STAR_ENGINE_ITEM = blockItem("star_engine", STAR_ENGINE);
		STAR_BELL_ITEM = blockItem("star_bell", STAR_BELL);
		STAR_GUN = block("star_gun", StarGunBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
			.strength(3.0F, 6.0F).sound(SoundType.COPPER).lightLevel(state -> 5).noOcclusion());
		STAR_GUN_ITEM = blockItem("star_gun", STAR_GUN);
		ESCAPE_HATCH = block("escape_hatch", EscapeHatchBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
			.strength(3.0F, 6.0F).sound(SoundType.METAL).lightLevel(state -> state.getValue(EscapeHatchBlock.SPENT) ? 0 : 6));
		ESCAPE_HATCH_ITEM = blockItem("escape_hatch", ESCAPE_HATCH);
		StarShips.register();
		StarGuns.register();
		WAYFARER_PLANS = item("wayfarer_plans", StarDesigns.PlansItem::new, new Item.Properties().stacksTo(1));
		StarDesigns.register();
		CAPTAINS_KEY = item("captains_key", Item::new, new Item.Properties().stacksTo(8));
		StarCrews.register();
		HELM_ITEM = blockItem("ship_helm", HELM);
		SAIL_ITEM = blockItem("sail", SAIL);
		OAR_ITEM = blockItem("oar", OAR);
		CANNON_ITEM = blockItem("ship_cannon", CANNON);
		ROUND_SHOT = item("round_shot", Item::new, new Item.Properties().stacksTo(16));
		// (0.7.490) heavy shot, explosive shells, chain and grape
		HEAVY_SHOT = item("heavy_shot", Item::new, new Item.Properties().stacksTo(16));
		SHELL = item("explosive_shell", Item::new, new Item.Properties().stacksTo(16));
		CHAIN_SHOT = item("chain_shot", Item::new, new Item.Properties().stacksTo(16));
		GRAPE_SHOT = item("grape_shot", Item::new, new Item.Properties().stacksTo(16));
		STONE_SHOT = item("stone_shot", Item::new, new Item.Properties().stacksTo(16));
		FIRE_SHOT = item("fire_shot", Item::new, new Item.Properties().stacksTo(16));
		ROWBOAT_KIT = item(ShipKits.Kind.ROWBOAT.id(), p -> new ShipKits.KitItem(ShipKits.Kind.ROWBOAT, p), new Item.Properties().stacksTo(1));
		SLOOP_KIT = item(ShipKits.Kind.SLOOP.id(), p -> new ShipKits.KitItem(ShipKits.Kind.SLOOP, p), new Item.Properties().stacksTo(1));
		BRIG_KIT = item(ShipKits.Kind.BRIG.id(), p -> new ShipKits.KitItem(ShipKits.Kind.BRIG, p), new Item.Properties().stacksTo(1));
		COG_KIT = item(ShipKits.Kind.COG.id(), p -> new ShipKits.KitItem(ShipKits.Kind.COG, p), new Item.Properties().stacksTo(1));
		FRIGATE_KIT = item(ShipKits.Kind.FRIGATE.id(), p -> new ShipKits.KitItem(ShipKits.Kind.FRIGATE, p), new Item.Properties().stacksTo(1));
		SMACK_KIT = item(ShipKits.Kind.FISHING_SMACK.id(), p -> new ShipKits.KitItem(ShipKits.Kind.FISHING_SMACK, p), new Item.Properties().stacksTo(1));
		GALLEY_KIT = item(ShipKits.Kind.GALLEY.id(), p -> new ShipKits.KitItem(ShipKits.Kind.GALLEY, p), new Item.Properties().stacksTo(1));
		// (0.7.28) kits of your own: plans drawn from a ship you've built
		SHIP_PLANS = item("ship_plans", ShipPlans.PlansItem::new, new Item.Properties().stacksTo(1));
		ShipShot.register();
		Bombardment.register();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.insertAfter(Items.BAMBOO_CHEST_RAFT, HELM_ITEM);
			output.insertAfter(HELM_ITEM, SAIL_ITEM);
			output.insertAfter(SAIL_ITEM, OAR_ITEM);
			output.insertAfter(OAR_ITEM, CANNON_ITEM);
			output.insertAfter(CANNON_ITEM, ROUND_SHOT);
			output.insertAfter(ROUND_SHOT, HEAVY_SHOT);
			output.insertAfter(HEAVY_SHOT, SHELL);
			output.insertAfter(SHELL, CHAIN_SHOT);
			output.insertAfter(CHAIN_SHOT, GRAPE_SHOT);
			output.insertAfter(GRAPE_SHOT, STONE_SHOT);
			output.insertAfter(STONE_SHOT, FIRE_SHOT);
			output.insertAfter(FIRE_SHOT, ROWBOAT_KIT);
			output.insertAfter(ROWBOAT_KIT, SLOOP_KIT);
			output.insertAfter(SLOOP_KIT, BRIG_KIT);
			output.insertAfter(BRIG_KIT, COG_KIT);
			output.insertAfter(COG_KIT, FRIGATE_KIT);
			output.insertAfter(FRIGATE_KIT, SMACK_KIT);
			output.insertAfter(SMACK_KIT, GALLEY_KIT);
			output.insertAfter(GALLEY_KIT, SHIP_PLANS);
			output.insertAfter(SHIP_PLANS, BOMB_HATCH_ITEM);
			output.insertAfter(BOMB_HATCH_ITEM, STAR_ENGINE_ITEM);
			output.insertAfter(STAR_ENGINE_ITEM, STAR_BELL_ITEM);
			output.insertAfter(STAR_BELL_ITEM, STAR_GUN_ITEM);
			output.insertAfter(STAR_GUN_ITEM, ESCAPE_HATCH_ITEM);
			output.insertAfter(ESCAPE_HATCH_ITEM, WAYFARER_PLANS);
			output.insertAfter(WAYFARER_PLANS, CAPTAINS_KEY);
		});
		Figureheads.register();
		ShipNet.register();
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	private static Item blockItem(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}
}
