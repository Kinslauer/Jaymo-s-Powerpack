package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * The living blade (Black Panther port, row B7; its picture is the Black Panther Mod's black sword icon, CC0 1.0; what it does is
 * ours): the {@link ReefKing}'s sword, dropped when the King goes down, and found nowhere else. A sword of the black symbiote
 * itself, still alive. Every life taken with it in hand <b>feeds</b> it ({@link #FED}, up to {@link #MAX_FED}), each feeding
 * {@link #PER_FED} more damage. Held in hand and unfed for {@link #HUNGRY_TICKS}, it grows dull by one feeding; with nothing left
 * to lose it <b>bites</b> the hand that holds it ({@link #BITE}) every {@link #BITE_EVERY} until it is fed again.
 */
public final class LivingBlade {
	// ---- tuning ----
	/** Its blow and speed unfed (on top of a netherite sword's), the most it can be fed, and what each feeding adds. */
	static final float DAMAGE = 4.0F, SPEED = -2.4F;
	static final int MAX_FED = 6;
	static final double PER_FED = 1.0;
	/** Held unfed this long (ticks: five minutes), it dulls; with nothing to lose it bites this hard, this often. */
	static final long HUNGRY_TICKS = 6000L, BITE_EVERY = 1200L;
	static final float BITE = 2.0F;

	/** How fed it is, and when it last fed (game time). */
	public static DataComponentType<Integer> FED;
	public static DataComponentType<Long> FED_AT;

	private LivingBlade() {
	}

	static Item register() {
		FED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("living_blade_fed"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		FED_AT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("living_blade_fed_at"),
			DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("living_blade"));
		Item blade = Registry.register(BuiltInRegistries.ITEM, key, new BladeItem(new Item.Properties().setId(key)
			.sword(ToolMaterial.NETHERITE, DAMAGE, SPEED).rarity(Rarity.EPIC).fireResistant()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof LivingEntity killer && killer != entity) {
				ItemStack held = killer.getMainHandItem();
				if (held.is(blade)) {
					feed(killer, held);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(LivingBlade::tick);
		return blade;
	}

	/** It takes a life: fed by one, keener, and no longer hungry. */
	static void feed(LivingEntity holder, ItemStack stack) {
		int fed = Math.min(MAX_FED, stack.getOrDefault(FED, 0) + 1);
		set(stack, fed);
		stack.set(FED_AT, holder.level().getGameTime());
		holder.level().playSound(null, holder.getX(), holder.getY() + 1.0, holder.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.8F, 1.4F);
	}

	/** Sets how fed it is, and its blow with it. */
	static void set(ItemStack stack, int fed) {
		stack.set(FED, fed);
		double damage = ToolMaterial.NETHERITE.attackDamageBonus() + DAMAGE + fed * PER_FED;
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
			.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage, AttributeModifier.Operation.ADD_VALUE),
				EquipmentSlotGroup.MAINHAND)
			.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, SPEED, AttributeModifier.Operation.ADD_VALUE),
				EquipmentSlotGroup.MAINHAND)
			.build());
	}

	/** Once a second: a hungry blade in hand dulls, then bites. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack held = player.getMainHandItem();
			// (it never turns on whoever it answers to)
			if (!held.is(ReefWorld.LIVING_BLADE) || ReefCrown.has(player) || !player.isAlive() || player.isSpectator() || player.isCreative()) {
				continue;
			}
			long now = player.level().getGameTime();
			if (!held.has(FED_AT)) {
				held.set(FED_AT, now);
				continue;
			}
			if (now - held.getOrDefault(FED_AT, now) < HUNGRY_TICKS) {
				continue;
			}
			int fed = held.getOrDefault(FED, 0);
			if (fed > 0) {
				set(held, fed - 1);
				held.set(FED_AT, now);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.living_blade.dull").withStyle(ChatFormatting.DARK_GRAY));
			} else {
				held.set(FED_AT, now - HUNGRY_TICKS + BITE_EVERY);
				player.hurtServer(player.level(), player.damageSources().magic(), BITE);
				player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 0.6F, 1.6F);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.living_blade.bite").withStyle(ChatFormatting.DARK_RED));
			}
		}
	}

	/** The blade: how fed it is under its name. */
	static final class BladeItem extends Item {
		BladeItem(Item.Properties properties) {
			super(properties);
		}

		/** Raised by whoever has the Reef King's place: it calls, or sets free ({@link ReefCrown}). In anybody else's hand it does nothing. */
		@Override
		public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
			if (!ReefCrown.has(player)) {
				return net.minecraft.world.InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				ReefCrown.raise(server, player.getItemInHand(hand));
			}
			return net.minecraft.world.InteractionResult.SUCCESS;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.living_blade.desc").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("item.jaymospowers.living_blade.fed", stack.getOrDefault(FED, 0), MAX_FED).withStyle(ChatFormatting.DARK_RED));
		}
	}
}
