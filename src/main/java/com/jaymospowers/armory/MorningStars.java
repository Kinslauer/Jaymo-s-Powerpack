package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemLore;

/** The Morning Star ({@link MorningStarItem}), its chain sounds (the Gritshell mod's, by Kerdo), and the flails' build-up. */
public final class MorningStars {
	/** Its attack damage over the hand on iron (the mod's sword of 7 on iron) and attack speed (the mod's -3.3). */
	static final float DAMAGE = 7.0F, SPEED = -3.3F;
	public static Item MORNING_STAR;
	public static SoundEvent CHAIN, CHAIN_HIT;

	private MorningStars() {
	}

	static void init() {
		CHAIN = sound("morning_star.chain");
		CHAIN_HIT = sound("morning_star.chain_hit");
		MORNING_STAR = Armory.item("morning_star", MorningStarItem::new, p -> p.sword(ToolMaterial.IRON, DAMAGE, SPEED).rarity(Rarity.UNCOMMON)
			.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.morning_star.hint").withStyle(ChatFormatting.GRAY)))));
		FlailBuildUp.init();
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosPowers.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
