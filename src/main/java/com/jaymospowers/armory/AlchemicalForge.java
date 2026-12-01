package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * (Hunter's Road, patch 8, "T-D3") The alchemical forge and what it makes ({@link AlchemicalForgeBlock}): the forge itself, its
 * plans (found in ruins, spent in the grid to make one), the toxin blade (keener with your toxic load, {@link NamedArms}), the
 * injecting scalpel ({@link ScalpelItem}), and the endless bandolier ({@code alchemy/oil/OilSashItem#ENDLESS}).
 */
public final class AlchemicalForge {
	public static Block FORGE;
	public static Item PLANS, TOXIN_BLADE, INJECTING_SCALPEL;

	private AlchemicalForge() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("alchemical_forge"));
		FORGE = Registry.register(BuiltInRegistries.BLOCK, key, new AlchemicalForgeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
			.strength(3.5F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
			.lightLevel(state -> state.getValue(AlchemicalForgeBlock.LIT) ? 13 : 0).setId(key)));
		Armory.item("alchemical_forge", p -> new BlockItem(FORGE, p), p -> p.useBlockDescriptionPrefix().component(DataComponents.LORE,
			new ItemLore(List.of(Component.translatable("block.jaymospowers.alchemical_forge.hint").withStyle(ChatFormatting.GRAY)))));
		PLANS = Armory.item("alchemical_forge_plans", Item::new, p -> p.stacksTo(1).rarity(Rarity.RARE).component(DataComponents.LORE,
			new ItemLore(List.of(Component.translatable("item.jaymospowers.alchemical_forge_plans.hint").withStyle(ChatFormatting.GRAY)))));
		TOXIN_BLADE = Armory.item("toxin_blade", Item::new, p -> p.sword(ToolMaterial.IRON, 3.0F, -2.4F).rarity(Rarity.RARE).component(DataComponents.LORE,
			new ItemLore(List.of(Component.translatable("item.jaymospowers.toxin_blade.hint").withStyle(ChatFormatting.GRAY)))));
		INJECTING_SCALPEL = Armory.item("injecting_scalpel", ScalpelItem::new, p -> p.sword(ToolMaterial.IRON, 1.5F, -1.8F).rarity(Rarity.RARE)
			.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.injecting_scalpel.hint").withStyle(ChatFormatting.GRAY)))));
		AlchemicalForgeBlock.fusions();
	}
}
