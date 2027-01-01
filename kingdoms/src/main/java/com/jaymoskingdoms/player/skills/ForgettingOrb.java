package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;

/**
 * The Orb of Forgetting (Andy's Skill Tree picks, M6: an item that gives back every point; Skill Tree's own orb is All
 * Rights Reserved, so only the idea): a clouded glass orb found in old dungeons and ruins. Gazed into (use), it gives back
 * every point spent on the skill web and the class trees, as the court wizard's respec does ({@link Skills#respec}): the
 * levels stay, and what a trainer taught stays.
 */
public final class ForgettingOrb {
	/** The chance a dungeon, mineshaft or desert or jungle temple chest holds one. */
	static final float LOOT_CHANCE = 0.03F;

	public static Item ORB;

	private ForgettingOrb() {
	}

	public static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("orb_of_forgetting"));
		ORB = Registry.register(BuiltInRegistries.ITEM, key, new Orb(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ORB));
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.unwrapKey().filter(k -> k.equals(BuiltInLootTables.SIMPLE_DUNGEON) || k.equals(BuiltInLootTables.ABANDONED_MINESHAFT)
				|| k.equals(BuiltInLootTables.DESERT_PYRAMID) || k.equals(BuiltInLootTables.JUNGLE_TEMPLE)).isPresent()
				&& context.getRandom().nextFloat() < LOOT_CHANCE) {
				drops.add(new ItemStack(ORB));
			}
		});
	}

	/** The orb: gazed into, every point comes back; nothing learned, nothing used. */
	static final class Orb extends Item {
		Orb(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			if (Skills.of(sp).spent() == 0) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.forgetting_orb.nothing").withStyle(ChatFormatting.GRAY));
				return InteractionResult.FAIL;
			}
			sp.getItemInHand(hand).consume(1, sp);
			Skills.respec(sp);
			Fx.orb(sp.level(), sp.getEyePosition(), 0.6F, 0xB8B8D8, 30);
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9F, 0.6F);
			sp.sendSystemMessage(Component.translatable("message.jaymoskingdoms.forgetting_orb.used").withStyle(ChatFormatting.LIGHT_PURPLE));
			return InteractionResult.SUCCESS;
		}
	}
}
