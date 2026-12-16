package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The Void Blossom and what goes with it (Bosses of Mass Destruction; LGPL-3.0, miyo6032): its cavern at the bottom of the
 * world, the unseen block it sleeps in, its spores and petal blades, the healing blossoms it grows and the bramble walls
 * round them, and the Void Thorn it leaves.
 */
public final class VoidCavern {
	public static EntityType<VoidBlossom> VOID_BLOSSOM;
	public static EntityType<SporeBall> SPORE_BALL;
	public static EntityType<PetalBlade> PETAL_BLADE;
	public static VineWallBlock VINE_WALL;
	/** The healing blossom ({@code jaymoskingdoms:void_blossom}, the old mod's block id). */
	public static HealingBlossomBlock HEALING_BLOSSOM;
	/** Where the Void Blossom sleeps ({@code jaymoskingdoms:void_blossom_block}). */
	public static VoidBlossomSummonBlock SLEEPING_BLOSSOM;
	public static Item VOID_THORN;
	/** Its cavern. */
	public static final ResourceKey<Structure> CAVERN = ResourceKey.create(Registries.STRUCTURE, JaymosKingdoms.id("void_blossom_cavern"));
	/** What the old mod's Void Lily points its pollen at ({@code #jaymoskingdoms:void_lily_target}): the cavern. */
	public static final TagKey<Structure> LILY_TARGET = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("void_lily_target"));

	private VoidCavern() {
	}

	static void register() {
		VOID_BLOSSOM = Beasts.type("void_blossom", EntityType.Builder.of(VoidBlossom::new, MobCategory.MONSTER).fireImmune().sized(3.0F, 8.5F)
			.eyeHeight(6.5F).clientTrackingRange(10).updateInterval(1), VoidBlossom.createAttributes());
		SPORE_BALL = Bomd.type("spore_ball", EntityType.Builder.<SporeBall>of(SporeBall::new, MobCategory.MISC).sized(0.25F, 0.25F)
			.clientTrackingRange(6).updateInterval(1));
		PETAL_BLADE = Bomd.type("petal_blade", EntityType.Builder.<PetalBlade>of(PetalBlade::new, MobCategory.MISC).sized(0.25F, 0.25F)
			.clientTrackingRange(6).updateInterval(1));

		VINE_WALL = Bomd.block("vine_wall", VineWallBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).sound(SoundType.WOOD)
			.strength(2.0F, 6.0F).noOcclusion().noLootTable());
		HEALING_BLOSSOM = Bomd.block("void_blossom", HealingBlossomBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.instabreak().noCollision().noOcclusion().lightLevel(state -> 11).sound(SoundType.SPORE_BLOSSOM).noLootTable()
			.pushReaction(PushReaction.POPPED));
		SLEEPING_BLOSSOM = Bomd.block("void_blossom_block", VoidBlossomSummonBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.NONE)
			.strength(-1.0F, 3600000.0F).noLootTable().noOcclusion().pushReaction(PushReaction.IMMOVEABLE));
		Item wall = Bomd.blockItem(VINE_WALL);
		Item blossom = Bomd.blockItem(HEALING_BLOSSOM);
		VOID_THORN = Bomd.item("void_thorn", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());
		VoidBlossomCavern.register();

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(VOID_THORN));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(blossom);
			output.accept(wall);
		});
	}
}
