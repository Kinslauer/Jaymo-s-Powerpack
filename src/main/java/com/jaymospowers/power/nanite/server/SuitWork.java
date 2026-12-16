package com.jaymospowers.power.nanite.server;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import com.jaymospowers.power.nanite.form.SuitRules;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Crouch and call a worn piece to hold it out. Releasing crouch withdraws consent. */
public final class SuitWork {
	private SuitWork() {}

	private static int worn(ServerPlayer player) {
		return SuitEnchants.on(player) ? SuitRules.built(player) | (NanoAttachments.available(player) & 16) : 0;
	}

	static boolean offer(ServerPlayer player, int bit) {
		if (Integer.bitCount(bit) != 1 || (worn(player) & bit) == 0 || !player.getMainHandItem().isEmpty()) return false;
		player.getAttachedOrCreate(NanoAttachments.REPAIRS).offer = bit;
		player.sendOverlayMessage(SuitCall.name(bit));
		return true;
	}

	private static int offered(ServerPlayer player) {
		var repairs = player.getAttached(NanoAttachments.REPAIRS);
		return repairs == null || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() ? 0 : repairs.offer & worn(player);
	}

	/** Called by the Sorcerer Imbue after its normal unlock, cooldown and mana checks. */
	public static boolean imbue(ServerPlayer wearer, String element, boolean apply) {
		int bit = offered(wearer);
		if (bit == 0) return false;
		if (apply) {
			var old = wearer.getAttached(NanoAttachments.ELEMENTS);
			Map<Integer, String> next = old == null ? new HashMap<>() : new HashMap<>(old);
			next.put(bit, element);
			wearer.setAttached(NanoAttachments.ELEMENTS, Map.copyOf(next));
			wearer.getAttachedOrCreate(NanoAttachments.REPAIRS).offer = 0;
			wearer.sendOverlayMessage(SuitCall.name(bit).copy().append(" + ").append(element));
		}
		return true;
	}

	static void strike(LivingEntity attacker, LivingEntity defender) {
		if (attacker instanceof ServerPlayer player && player.getMainHandItem().isEmpty()) trigger(player, defender, 16);
		if (defender instanceof ServerPlayer player) trigger(player, attacker, 15);
	}

	private static void trigger(ServerPlayer wearer, LivingEntity foe, int bits) {
		var elements = wearer.getAttached(NanoAttachments.ELEMENTS);
		if (elements == null || !foe.isAlive() || wearer.isAlliedTo(foe)) return;
		int active = bits & worn(wearer);
		for (int bit = 1; bit <= 16; bit <<= 1) {
			if ((active & bit) == 0 || !elements.containsKey(bit)) continue;
			KingdomsCompat.call("Spellcraft", "suitStrike", new Class<?>[]{ServerPlayer.class, LivingEntity.class, String.class},
				null, wearer, foe, elements.get(bit));
			break;
		}
	}

	static void init() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer wearer) || hand != InteractionHand.MAIN_HAND
				|| !(entity instanceof Villager villager) || !villager.isAlive() || wearer.isSpectator()) return InteractionResult.PASS;
			int bit = offered(wearer);
			if (bit == 0) return InteractionResult.PASS;
			var key = switch (bit) {
				case 1 -> Enchantments.RESPIRATION;
				case 2 -> Enchantments.PROTECTION;
				case 4 -> Enchantments.SWIFT_SNEAK;
				case 8 -> Enchantments.FEATHER_FALLING;
				default -> Enchantments.SHARPNESS;
			};
			var enchant = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
			int rank = SuitEnchants.of(wearer).getLevel(enchant) + 1;
			if (rank > enchant.value().getMaxLevel()) return InteractionResult.FAIL;
			var book = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
			book.set(enchant, rank);
			var from = book.toImmutable();
			if (!SuitEnchants.merge(SuitEnchants.of(wearer), from).any()) return InteractionResult.FAIL;
			if (!Boolean.TRUE.equals(KingdomsCompat.call("EnchanterOrders", "suitOrder",
				new Class<?>[]{ServerPlayer.class, Villager.class}, false, wearer, villager))) return InteractionResult.PASS;
			SuitEnchants.soak(wearer, from, List.of());
			wearer.getAttachedOrCreate(NanoAttachments.REPAIRS).offer = 0;
			wearer.sendOverlayMessage(net.minecraft.world.item.enchantment.Enchantment.getFullname(enchant, rank));
			return InteractionResult.SUCCESS;
		});
	}
}
