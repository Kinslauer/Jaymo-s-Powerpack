package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * Cold Sweat's fur and hide gear (Andy's Cold Sweat picks, 2026-12-24), on our body heat. The items, their armour numbers
 * and their art come from Cold Sweat by Mikul (GPL-3.0, an unofficial port with his blessing; {@code LICENSE_cold_sweat});
 * how they're got and what they do here is ours.
 * <ul>
 * <li><b>Goat fur</b>: shears on a grown goat take a tuft ({@link #FUR_REGROWS} to grow back), and a goat that dies drops
 * one. Four pieces sewn from it (cap, parka, pants, boots: Cold Sweat's numbers) are warm clothes
 * ({@code jaymoskitchen:warm_clothing}), fur to the body-heat rules ({@code armour_kind/fur}), and keep powder snow's
 * freeze off as leather does.</li>
 * <li><b>Hoglin hide</b>: four pieces sewn from leather tanned from a hoglin's hide (Kitchen's {@code hide_of} stamp,
 * {@link com.jaymoskitchen.tanning.HideOrigin}): thick and heavy, they keep the sun and the Nether's heat off
 * ({@code jaymoskitchen:cool_clothing}). Cold Sweat's own hoglin hide item isn't ported: here a hoglin's hide is tanned.</li>
 * </ul>
 * Their 3D shapes (horned cap, fluffed parka, tusked headpiece) are drawn on the client by {@code ColdSweatArmourClient}.
 * Also here: animals that die in air too harsh for them drop half their loot ({@link HarshBreeding#tooHarsh}).
 */
public final class ColdSweatGear {
	/** Ticks a sheared goat takes to grow its fur back: one in-game day. */
	static final long FUR_REGROWS = 24000L;

	/** Cold Sweat's goat fur: durability 10, defence cap 2, parka 5, pants 4, boots 1, enchantability 15. */
	static final ArmorMaterial GOAT_FUR = new ArmorMaterial(10, ArmorMaterials.makeDefense(1, 4, 5, 2, 5), 15,
		SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F, tag("furs/goat"),
		ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKitchen.id("goat_fur")));
	/** Cold Sweat's hoglin hide: durability 14, defence 3, 6, 5, 2, enchantability 25, toughness 1.5. */
	static final ArmorMaterial HOGLIN = new ArmorMaterial(14, ArmorMaterials.makeDefense(2, 5, 6, 3, 6), 25,
		SoundEvents.ARMOR_EQUIP_LEATHER, 1.5F, 0.0F, TagKey.create(Registries.ITEM, JaymosKitchen.id("repairs_hoglin_armour")),
		ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKitchen.id("hoglin")));

	public static Item GOAT_FUR_ITEM;
	public static Item GOAT_FUR_HELMET, GOAT_FUR_CHESTPLATE, GOAT_FUR_LEGGINGS, GOAT_FUR_BOOTS;
	public static Item HOGLIN_HELMET, HOGLIN_CHESTPLATE, HOGLIN_LEGGINGS, HOGLIN_BOOTS;

	/** On a goat: the game time its sheared fur has grown back by. */
	public static final AttachmentType<Long> FUR_BACK = AttachmentRegistry.create(JaymosKitchen.id("goat_fur_back"),
		builder -> builder.persistent(Codec.LONG));

	private ColdSweatGear() {
	}

	private static TagKey<Item> tag(String path) {
		return TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", path));
	}

	static void register() {
		GOAT_FUR_ITEM = item("goat_fur", new Item.Properties());
		GOAT_FUR_HELMET = piece("goat_fur_helmet", GOAT_FUR, ArmorType.HELMET);
		GOAT_FUR_CHESTPLATE = piece("goat_fur_chestplate", GOAT_FUR, ArmorType.CHESTPLATE);
		GOAT_FUR_LEGGINGS = piece("goat_fur_leggings", GOAT_FUR, ArmorType.LEGGINGS);
		GOAT_FUR_BOOTS = piece("goat_fur_boots", GOAT_FUR, ArmorType.BOOTS);
		HOGLIN_HELMET = piece("hoglin_helmet", HOGLIN, ArmorType.HELMET);
		HOGLIN_CHESTPLATE = piece("hoglin_chestplate", HOGLIN, ArmorType.CHESTPLATE);
		HOGLIN_LEGGINGS = piece("hoglin_leggings", HOGLIN, ArmorType.LEGGINGS);
		HOGLIN_BOOTS = piece("hoglin_boots", HOGLIN, ArmorType.BOOTS);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.LEATHER_BOOTS;
			for (Item item : List.of(GOAT_FUR_HELMET, GOAT_FUR_CHESTPLATE, GOAT_FUR_LEGGINGS, GOAT_FUR_BOOTS,
				HOGLIN_HELMET, HOGLIN_CHESTPLATE, HOGLIN_LEGGINGS, HOGLIN_BOOTS)) {
				output.insertAfter(after, item);
				after = item;
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(GOAT_FUR_ITEM));

		// shears on a grown goat take a tuft of fur, which grows back in a day
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			ItemStack held = player.getItemInHand(hand);
			if (!(entity instanceof Goat goat) || goat.isBaby() || !held.is(Items.SHEARS) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (!(level instanceof ServerLevel server)) {
				return InteractionResult.SUCCESS;
			}
			long now = server.getGameTime();
			if (goat.getAttachedOrElse(FUR_BACK, 0L) > now) {
				return InteractionResult.PASS;
			}
			goat.setAttached(FUR_BACK, now + FUR_REGROWS);
			goat.spawnAtLocation(server, new ItemStack(GOAT_FUR_ITEM));
			server.playSound(null, goat.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0F, 1.0F);
			held.hurtAndBreak(1, player, hand);
			return InteractionResult.SUCCESS;
		});

		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (!(context.getOptional(LootContextParams.THIS_ENTITY) instanceof LivingEntity victim)
				|| victim.getLootTable().filter(table::is).isEmpty()) {
				return;
			}
			// a goat that dies drops a tuft of its fur (Cold Sweat's own drop)
			if (victim instanceof Goat goat && !goat.isBaby()) {
				drops.add(new ItemStack(GOAT_FUR_ITEM));
			}
			// (Cold Sweat picks) an animal left out in air too harsh for its kind is thin: half its loot, rounded down
			if (victim instanceof Animal animal && HarshBreeding.tooHarsh(animal)) {
				for (ItemStack drop : drops) {
					drop.setCount(drop.getCount() / 2);
				}
				drops.removeIf(ItemStack::isEmpty);
			}
		});
	}

	private static Item item(String id, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	private static Item piece(String id, ArmorMaterial material, ArmorType type) {
		return item(id, new Item.Properties().humanoidArmor(material, type));
	}
}
