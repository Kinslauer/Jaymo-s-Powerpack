package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jspecify.annotations.Nullable;

/**
 * Bosses of Mass Destruction by miyo6032 (Barribob), LGPL-3.0 (kingdoms/src/main/resources/licenses/
 * bosses-of-mass-destruction): the Night Lich, the Obsidilith, the Nether Gauntlet and the Void Blossom, their arenas,
 * blocks and projectiles, ported to 26.3 with Mojang names. Its own libraries (Maelstrom's particles, event scheduler,
 * multipart hitboxes, Cardinal Components) aren't carried over: moves are scheduled with {@link Events}, effects are the
 * pack's typed {@code Fx}, and animations are GeckoLib 5's.
 */
public final class Bomd {
	/** A blow that goes through a raised shield (the Obsidilith's burst). */
	public static final ResourceKey<DamageType> SHIELD_PIERCING = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosKingdoms.id("shield_piercing"));

	private Bomd() {
	}

	public static void register() {
		BomdSounds.register();
		Events.register();
		MoveHistory.register();
		Lich.register();
		EndArena.register();
		NetherArena.register();
		VoidCavern.register();
	}

	/** A blow from {@code by} that a shield doesn't stop. */
	public static DamageSource piercing(ServerLevel level, @Nullable Entity by) {
		return level.damageSources().source(SHIELD_PIERCING, by);
	}

	static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	static Item blockItem(Block block) {
		return blockItem(block, new Item.Properties());
	}

	static Item blockItem(Block block, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, properties.setId(key).useBlockDescriptionPrefix()));
	}

	/** A block's item with a grey line under its name ({@code tip}, a lang key). */
	static Item blockItem(Block block, Item.Properties properties, String tip) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
		return Registry.register(BuiltInRegistries.ITEM, key, new TipBlockItem(block, properties.setId(key).useBlockDescriptionPrefix(), tip));
	}

	static final class TipBlockItem extends BlockItem {
		private final String tip;

		TipBlockItem(Block block, Item.Properties properties, String tip) {
			super(block, properties);
			this.tip = tip;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable(this.tip).withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	static <I extends Item> I item(String name, Function<Item.Properties, I> make, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}
}
