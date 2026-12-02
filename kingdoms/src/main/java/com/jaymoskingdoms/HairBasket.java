package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

/**
 * The basket by a tailor's chair (Andy's hair salon pick C5): what the tailor cuts off someone lies in it for a day, and
 * anyone who rummages it (the tailor's Rummage the Basket button) comes away with a lock of that person's hair, for
 * scrying ({@link Hair}). A coin more in the chair has it burned instead ({@link HairSalon#BURN}). Kept in memory: a
 * restart empties every basket.
 */
public final class HairBasket {
	public static final String COMMAND = "hair_basket";
	static final long DAY = 24000L;

	/** Someone's cut hair in a basket: whose, their name, and when it was cut. */
	private record Cutting(UUID owner, String name, long at) {
	}

	private static final Map<UUID, List<Cutting>> BASKETS = new HashMap<>();

	private HairBasket() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> BASKETS.clear());
	}

	/** {@code rows} of {@code owner}'s hair go in {@code tailor}'s basket. */
	static void add(ServerLevel level, UUID tailor, UUID owner, String name, float rows) {
		if (rows <= 0.0F) {
			return;
		}
		List<Cutting> basket = BASKETS.computeIfAbsent(tailor, k -> new ArrayList<>());
		basket.removeIf(c -> level.getGameTime() - c.at() > DAY || c.owner().equals(owner));
		basket.add(new Cutting(owner, name, level.getGameTime()));
	}

	/** Whatever of {@code owner}'s hair is in {@code tailor}'s basket goes in the fire. */
	static void burn(UUID tailor, UUID owner) {
		List<Cutting> basket = BASKETS.get(tailor);
		if (basket != null) {
			basket.removeIf(c -> c.owner().equals(owner));
		}
	}

	/** {@code player} rummages {@code tailor}'s basket: the newest lock of someone else's hair from the last day, if any. */
	public static void rummage(ServerPlayer player, Villager tailor) {
		ServerLevel level = player.level();
		if (!Tailors.is(tailor)) {
			Speech.tell(level, tailor, player, Component.translatable("tailor.jaymoskingdoms.not"), Speech.WHITE);
			return;
		}
		List<Cutting> basket = BASKETS.get(tailor.getUUID());
		Cutting found = null;
		if (basket != null) {
			basket.removeIf(c -> level.getGameTime() - c.at() > DAY);
			for (Cutting c : basket) {
				if (!c.owner().equals(player.getUUID()) && (found == null || c.at() > found.at())) {
					found = c;
				}
			}
		}
		level.playSound(null, tailor.getX(), tailor.getY(), tailor.getZ(), SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.PLAYERS, 0.6F, 1.1F);
		if (found == null) {
			Speech.tell(level, tailor, player, Component.translatable("salon.jaymoskingdoms.basket_empty"), Speech.WHITE);
			return;
		}
		basket.remove(found);
		ItemStack lock = Hair.lockOf(found.owner(), found.name());
		if (!player.getInventory().add(lock)) {
			player.drop(lock, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		Speech.tell(level, tailor, player, Component.translatable("salon.jaymoskingdoms.basket_found"), Speech.WHITE);
	}
}
