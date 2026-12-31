package com.jaymoskingdoms.monsters.frost;

import com.jaymoskingdoms.monsters.FrostArenas;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;

/**
 * The frost giant of Hunter's Road 5 ({@link FrostGiant}), the frost anchor it drops ({@link FrostAnchorItem}) and the anchor
 * as it flies ({@link FrostAnchorThrown}); its ice cave over a frozen pass is {@link FrostArenas}.
 */
public final class FrostGiants {
	public static EntityType<FrostGiant> FROST_GIANT;
	public static EntityType<FrostAnchorThrown> FROST_ANCHOR_THROWN;
	public static Item FROST_ANCHOR;

	/** The anchor's melee: harm over the plain hand (half hearts) and the speed it is swung at (a slow, heavy swing). */
	static final float MELEE_DAMAGE = 7.0F, MELEE_SPEED = -3.2F;

	private FrostGiants() {
	}

	public static void register() {
		FROST_GIANT = Beasts.type("frost_giant", EntityType.Builder.of(FrostGiant::new, MobCategory.MONSTER).sized(2.6F, 6.2F).clientTrackingRange(16),
			FrostGiant.createAttributes());
		ResourceKey<EntityType<?>> thrown = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("frost_anchor_thrown"));
		FROST_ANCHOR_THROWN = Registry.register(BuiltInRegistries.ENTITY_TYPE, thrown, EntityType.Builder.<FrostAnchorThrown>of(FrostAnchorThrown::new, MobCategory.MISC)
			.sized(0.8F, 0.8F).clientTrackingRange(10).updateInterval(2).build(thrown));
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("frost_anchor"));
		FROST_ANCHOR = Registry.register(BuiltInRegistries.ITEM, key, new FrostAnchorItem(new Item.Properties().setId(key)
			.sword(ToolMaterial.IRON, MELEE_DAMAGE, MELEE_SPEED).rarity(Rarity.RARE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.insertAfter(Items.NETHERITE_SWORD, FROST_ANCHOR));
		// sneak and use, anywhere, hauls back the anchor you have out
		UseItemCallback.EVENT.register((player, level, hand) -> player.isShiftKeyDown() && haulBack(player) ? InteractionResult.SUCCESS : InteractionResult.PASS);
		FrostArenas.register();
	}

	/** Hauls back every frost anchor of {@code player}'s that is out; true if there was one. */
	static boolean haulBack(Player player) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		boolean any = false;
		for (FrostAnchorThrown anchor : level.getEntitiesOfClass(FrostAnchorThrown.class, player.getBoundingBox().inflate(FrostAnchorThrown.RANGE_OUT), a -> a.getOwner() == player)) {
			anchor.haul();
			any = true;
		}
		return any;
	}
}
