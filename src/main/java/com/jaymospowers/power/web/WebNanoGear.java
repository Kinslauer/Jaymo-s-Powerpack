package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Future-era Anti-Symbiote Nano Suit & modular gear (models and item art ported from Symbiotes Unleashed by Sev
 * Champion / AiroSheanX64, with author permission; gated out of medieval creative tabs and JEI like TaCZ and
 * Butterfingers, reserved for Los Perrito's future). Right-clicking any module toggles it on/off on the wearer.
 */
public final class WebNanoGear {
	public static final int BIT_SUIT = 1 << 0;
	public static final int BIT_JETPACK = 1 << 1;
	public static final int BIT_WINGS = 1 << 2;
	public static final int BIT_EYE = 1 << 3;
	public static final int BIT_BLADE = 1 << 4;

	private static final Identifier ARMOR_ID = JaymosPowers.id("nano_suit_armor");
	private static final Identifier BLADE_ID = JaymosPowers.id("nano_blade_damage");

	/** Active nano-module bitmask on a player (persisted and synced to all clients for rendering). */
	public static final AttachmentType<Integer> ACTIVE = AttachmentRegistry.create(JaymosPowers.id("web_nano_active"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	public static Item SUIT_CORE;
	public static Item JETPACK;
	public static Item DRAGONFLY_WINGS;
	public static Item EYE_MODULE;
	public static Item BLADE_MODULE;

	private WebNanoGear() {
	}

	public static int mask(Player player) {
		return player.getAttachedOrElse(ACTIVE, 0);
	}

	public static boolean has(Player player, int bit) {
		return (mask(player) & bit) != 0;
	}

	/** Whether this stack is a future-era anti-symbiote nano item (hidden from medieval JEI & creative tabs). */
	public static boolean isNano(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Item item = stack.getItem();
		return item == SUIT_CORE || item == JETPACK || item == DRAGONFLY_WINGS || item == EYE_MODULE || item == BLADE_MODULE;
	}

	static void register() {
		SUIT_CORE = registerModule("nano_suit_core", BIT_SUIT);
		JETPACK = registerModule("nano_jetpack_module", BIT_JETPACK);
		DRAGONFLY_WINGS = registerModule("nano_dragonfly_wings", BIT_WINGS);
		EYE_MODULE = registerModule("nano_eye_module", BIT_EYE);
		BLADE_MODULE = registerModule("nano_blade_module", BIT_BLADE);

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				int m = mask(player);
				if (m == 0) {
					continue;
				}
				if ((m & BIT_EYE) != 0 && player.tickCount % 40 == 0) {
					player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, true, false, false));
				}
				if ((m & BIT_WINGS) != 0 && !player.onGround() && player.getDeltaMovement().y < -0.15) {
					Vec3 vel = player.getDeltaMovement();
					player.setDeltaMovement(vel.x, Math.max(vel.y, -0.15), vel.z);
					player.resetFallDistance();
				}
				if ((m & BIT_JETPACK) != 0 && !player.onGround() && player.isShiftKeyDown() && player.getDeltaMovement().y < 0.45) {
					Vec3 vel = player.getDeltaMovement();
					player.setDeltaMovement(vel.x * 1.02, Math.min(0.45, vel.y + 0.14), vel.z * 1.02);
					player.needsSync = true;
					player.syncVelocity = true;
					player.resetFallDistance();
				}
			}
		});
	}

	private static Item registerModule(String id, int bit) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new NanoModuleItem(bit, new Item.Properties().setId(key).stacksTo(1)));
	}

	private static void syncAttributes(ServerPlayer player, int mask) {
		AttributeInstance armor = player.getAttribute(Attributes.ARMOR);
		if (armor != null) {
			if ((mask & BIT_SUIT) != 0) {
				if (!armor.hasModifier(ARMOR_ID)) {
					armor.addPermanentModifier(new AttributeModifier(ARMOR_ID, 12.0, AttributeModifier.Operation.ADD_VALUE));
				}
			} else {
				armor.removeModifier(ARMOR_ID);
			}
		}
		AttributeInstance dmg = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) {
			if ((mask & BIT_BLADE) != 0) {
				if (!dmg.hasModifier(BLADE_ID)) {
					dmg.addPermanentModifier(new AttributeModifier(BLADE_ID, 5.0, AttributeModifier.Operation.ADD_VALUE));
				}
			} else {
				dmg.removeModifier(BLADE_ID);
			}
		}
	}

	private static final class NanoModuleItem extends Item {
		private final int bit;

		NanoModuleItem(int bit, Properties props) {
			super(props);
			this.bit = bit;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (player instanceof ServerPlayer server) {
				int cur = mask(server);
				int next = (cur & this.bit) != 0 ? (cur & ~this.bit) : (cur | this.bit);
				if (next == 0) {
					server.removeAttached(ACTIVE);
				} else {
					server.setAttached(ACTIVE, next);
				}
				syncAttributes(server, next);
				boolean enabled = (next & this.bit) != 0;
				level.playSound(null, server.blockPosition(), enabled ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE,
					SoundSource.PLAYERS, 0.5F, enabled ? 1.5F : 1.1F);
				server.sendOverlayMessage(Component.translatable(this.getDescriptionId())
					.append(enabled ? " — ON" : " — OFF")
					.withStyle(enabled ? ChatFormatting.AQUA : ChatFormatting.GRAY));
			}
			return InteractionResult.SUCCESS;
		}
	}
}
