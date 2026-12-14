package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The Obsidilith and what goes with it (Bosses of Mass Destruction; LGPL-3.0, miyo6032): its arena on the End's
 * islands with the Obsidian Altar an eye of ender wakes it from, the runes that shield it, the Obsidian Heart it leaves,
 * and the Staff of Suppression made with it.
 */
public final class EndArena {
	/** How far the Staff of Suppression keeps mobs from spawning (blocks). */
	public static final int WARD_REACH = 64;

	public static EntityType<Obsidilith> OBSIDILITH;
	public static ObsidilithRuneBlock RUNE;
	public static ObsidilithFrameBlock FRAME;
	public static MobWardBlock MOB_WARD;
	public static Item OBSIDIAN_HEART;
	public static final ResourceKey<PoiType> WARD = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, JaymosKingdoms.id("mob_ward"));
	/** The shulker box on the pillar the Obsidilith leaves. */
	public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/obsidilith"));

	private EndArena() {
	}

	static void register() {
		OBSIDILITH = Beasts.type("obsidilith", EntityType.Builder.of(Obsidilith::new, MobCategory.MONSTER).fireImmune().sized(2.0F, 4.4F)
			.clientTrackingRange(10), Obsidilith.createAttributes());

		RUNE = Bomd.block("obsidilith_rune", ObsidilithRuneBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.requiresCorrectToolForDrops().strength(50.0F, 1200.0F).noLootTable());
		FRAME = Bomd.block("obsidilith_end_frame", ObsidilithFrameBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN)
			.sound(SoundType.GLASS).lightLevel(state -> 1).strength(-1.0F, 3600000.0F).noLootTable());
		MOB_WARD = Bomd.block("mob_ward", MobWardBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 15).strength(10.0F, 1200.0F).pushReaction(PushReaction.IMMOVEABLE));
		Item rune = Bomd.blockItem(RUNE);
		Item frame = Bomd.blockItem(FRAME);
		Item ward = Bomd.blockItem(MOB_WARD, new Item.Properties().rarity(Rarity.RARE), "block.jaymoskingdoms.mob_ward.tooltip");
		OBSIDIAN_HEART = Bomd.item("obsidian_heart", Item::new, new Item.Properties().rarity(Rarity.RARE));
		PoiHelper.register(JaymosKingdoms.id("mob_ward"), 0, 1, MOB_WARD);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(OBSIDIAN_HEART));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(ward);
			output.accept(frame);
			output.accept(rune);
		});
		UseBlockCallback.EVENT.register(ObsidilithFrameBlock::eyeUsed);
	}

	/** Whether {@code entity}, about to be spawned by the game's own mob spawning, is within reach of a Staff of Suppression. */
	public static boolean wardTurnsAway(ServerLevel level, Entity entity) {
		return Loaded.poiReady(level, entity.blockPosition(), WARD_REACH)
			&& level.getPoiManager().getCountInRange(type -> type.is(WARD), entity.blockPosition(), WARD_REACH, PoiManager.Occupancy.ANY) > 0;
	}
}
