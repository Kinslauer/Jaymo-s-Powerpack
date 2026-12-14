package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;

/**
 * The Nether Gauntlet and what goes with it (Bosses of Mass Destruction; LGPL-3.0, miyo6032): its arena sunk in the
 * Nether's blackstone with the sealed shrine it sleeps in, the Blazing Eye it leaves, and the two things made with that
 * eye, the Blast Amplifier and the Table of Elevation.
 */
public final class NetherArena {
	/** How far a Blast Amplifier strengthens blasts (blocks, each way), and by how much. */
	public static final int AMPLIFIER_REACH = 64;
	public static final float AMPLIFIER_BOOST = 1.3F;

	public static EntityType<NetherGauntlet> NETHER_GAUNTLET;
	public static GauntletBlackstoneBlock GAUNTLET_BLACKSTONE;
	public static Block SEALED_BLACKSTONE;
	public static BlastAmplifierBlock BLAST_AMPLIFIER;
	public static TableOfElevationBlock TABLE_OF_ELEVATION;
	public static Item BLAZING_EYE;
	public static final ResourceKey<PoiType> AMPLIFIER = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, JaymosKingdoms.id("blast_amplifier"));
	public static final ResourceKey<PoiType> TABLE = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, JaymosKingdoms.id("table_of_elevation"));
	/** The chest the Gauntlet leaves. */
	public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/nether_gauntlet"));

	private NetherArena() {
	}

	static void register() {
		NETHER_GAUNTLET = Beasts.type("nether_gauntlet", EntityType.Builder.of(NetherGauntlet::new, MobCategory.MONSTER).fireImmune().sized(2.0F, 4.0F)
			.eyeHeight(1.6F).clientTrackingRange(10).updateInterval(1), NetherGauntlet.createAttributes());

		GAUNTLET_BLACKSTONE = Bomd.block("gauntlet_blackstone", GauntletBlackstoneBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.requiresCorrectToolForDrops().strength(50.0F, 1200.0F).noLootTable());
		SEALED_BLACKSTONE = Bomd.block("sealed_blackstone", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(-1.0F, 3600000.0F).noLootTable().pushReaction(PushReaction.IMMOVEABLE));
		BLAST_AMPLIFIER = Bomd.block("monolith_block", BlastAmplifierBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 4).strength(10.0F, 1200.0F).pushReaction(PushReaction.IMMOVEABLE));
		TABLE_OF_ELEVATION = Bomd.block("levitation_block", TableOfElevationBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE)
			.requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 4).strength(10.0F, 1200.0F).sound(SoundType.METAL));
		Item carved = Bomd.blockItem(GAUNTLET_BLACKSTONE);
		Item sealed = Bomd.blockItem(SEALED_BLACKSTONE);
		Item amplifier = Bomd.blockItem(BLAST_AMPLIFIER, new Item.Properties().rarity(Rarity.RARE), "block.jaymoskingdoms.monolith_block.tooltip");
		Item table = Bomd.blockItem(TABLE_OF_ELEVATION, new Item.Properties().rarity(Rarity.RARE), "block.jaymoskingdoms.levitation_block.tooltip");
		BLAZING_EYE = Bomd.item("blazing_eye", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());
		PoiHelper.register(JaymosKingdoms.id("blast_amplifier"), 0, 1, BLAST_AMPLIFIER);
		PoiHelper.register(JaymosKingdoms.id("table_of_elevation"), 0, 1, TABLE_OF_ELEVATION);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(BLAZING_EYE));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(amplifier);
			output.accept(table);
			output.accept(carved);
			output.accept(sealed);
		});
		ServerTickEvents.END_SERVER_TICK.register(TableOfElevationBlock::tick);
	}

	/** How strong a blast of {@code radius} at {@code at} goes off: 30% more within reach of a Blast Amplifier. */
	public static float amplified(ServerLevel level, Vec3 at, float radius) {
		BlockPos pos = BlockPos.containing(at);
		if (!Loaded.poiReady(level, pos, AMPLIFIER_REACH)) {
			return radius;
		}
		boolean near = level.getPoiManager().getInSquare(t -> t.is(AMPLIFIER), pos, AMPLIFIER_REACH, PoiManager.Occupancy.ANY)
			.anyMatch(r -> Math.abs(r.getPos().getY() - pos.getY()) < AMPLIFIER_REACH);
		return near ? radius * AMPLIFIER_BOOST : radius;
	}
}
