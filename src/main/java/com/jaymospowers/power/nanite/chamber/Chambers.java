package com.jaymospowers.power.nanite.chamber;

import com.jaymospowers.power.nanite.NaniteBody;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The Nanite Chamber and what goes with it (Andy's nanite suit picks a1, v1, f9): the chamber block, built at a Tinkerer's bench
 * (Kingdoms' Mimic list); the pod that carries a swarm out of it (only ever seen flying, as a display); and the helmet and chest a
 * pod pours on a friend (only ever worn while lent, see {@link LentSuit}).
 */
public final class Chambers {
	private Chambers() {
	}

	private static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, path);
	}

	private static <T extends Block> T block(final String name, final Function<BlockBehaviour.Properties, T> make, final BlockBehaviour.Properties properties) {
		final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static <T extends Item> T item(final String name, final Function<Item.Properties, T> make, final Item.Properties properties) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	/** The Nanite Chamber: a gunmetal tank with a glass waist, where a swarm can be left at home (see {@link NaniteChamber}). */
	public static final NaniteChamberBlock CHAMBER_BLOCK = block("nanite_chamber", NaniteChamberBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_GRAY)
		.strength(5.0F, 1200.0F)
		.requiresCorrectToolForDrops()
		.noOcclusion()
		.lightLevel(state -> state.getValue(NaniteChamberBlock.FULL) ? 6 : 0)
		.sound(SoundType.COPPER_BULB)
		.pushReaction(PushReaction.IMMOVEABLE));
	public static final Item CHAMBER = item("nanite_chamber", properties -> new BlockItem(CHAMBER_BLOCK, properties),
		new Item.Properties().useBlockDescriptionPrefix().rarity(Rarity.RARE));

	/** The pod as it flies (shown by an item display, never held): a gunmetal shell with an amethyst seam and a booster. */
	public static final Item POD = item("nanite_pod", Item::new, new Item.Properties().stacksTo(1));

	/** The helmet and chest a pod pours on a friend: gunmetal nanite plate, sealed. */
	public static final Item LENT_HELMET = item("lent_nanite_helmet", properties -> new LentSuit.Piece(properties, EquipmentSlot.HEAD),
		lent(EquipmentSlot.HEAD, 2.0));
	public static final Item LENT_CHEST = item("lent_nanite_chest", properties -> new LentSuit.Piece(properties, EquipmentSlot.CHEST),
		lent(EquipmentSlot.CHEST, 6.0));

	private static Item.Properties lent(final EquipmentSlot slot, final double armour) {
		final net.minecraft.world.entity.EquipmentSlotGroup group = net.minecraft.world.entity.EquipmentSlotGroup.bySlot(slot);
		return new Item.Properties().stacksTo(1).rarity(Rarity.RARE)
			.component(net.minecraft.core.component.DataComponents.EQUIPPABLE, Equippable.builder(slot)
				.setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, id("nanite")))
				.setEquipSound(net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_NETHERITE)
				.setDamageOnHurt(false)
				.build())
			.attributes(ItemAttributeModifiers.builder()
				.add(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR,
					new net.minecraft.world.entity.ai.attributes.AttributeModifier(id("lent_" + slot.getName()), armour,
						net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE), group)
				.build());
	}

	public static void init() {
		NaniteChamber.init();
		NanitePod.init();
		LentSuit.init();
		// (Andy's nanite suit pick l2) a sealed suit's air store refills beside a chamber too
		com.jaymospowers.power.nanite.server.SuitSeal.chamberNear = NaniteChamber::near;
		net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(net.minecraft.world.item.CreativeModeTabs.FUNCTIONAL_BLOCKS)
			.register(output -> output.accept(CHAMBER));
	}
}
