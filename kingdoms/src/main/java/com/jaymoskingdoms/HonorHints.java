package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Pilgrims;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The way to Honor City, by Andy's pick of 2026-12-24: "Travellers and old books hint at it. Three hints together give you a
 * direction, never a mark on the map". Each traveller on the road or aboard ship knows one of {@value #TALES} tales (always the same
 * one), told when they are asked about a far place ({@link FarPlaces}); {@link #BOOKS} lie in old chests, one hint each. With
 * {@value #NEEDED} different ones a player can tell which way it lies, from wherever they stand when they hear another.
 */
final class HonorHints {
	static final int TALES = 4, NEEDED = 3;
	/** The old books (lore books: {@code data/jaymoskingdoms/lore/}). */
	static final List<String> BOOKS = List.of("a_squires_song", "a_muster_roll", "a_pilots_complaint");
	/** The chests one may lie in, and how often. */
	private static final Map<String, Float> CHESTS = Map.of(
		"minecraft:chests/stronghold_library", 0.3F, "minecraft:chests/woodland_mansion", 0.15F, "minecraft:chests/shipwreck_map", 0.2F,
		"minecraft:chests/underwater_ruin_big", 0.1F, "minecraft:chests/village/village_cartographer", 0.1F, "minecraft:chests/simple_dungeon", 0.05F,
		"jaymoskingdoms:chests/castle_library", 0.15F);
	private static final String BOOK = "jaymoskingdoms:";

	/** On a player: the hints they have had. */
	static final AttachmentType<List<String>> HEARD = AttachmentRegistry.create(JaymosKingdoms.id("honor_hints"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	private HonorHints() {
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> table.unwrapKey().ifPresent(key -> {
			Float chance = CHESTS.get(key.identifier().toString());
			if (chance != null && context.getRandom().nextFloat() < chance) {
				ItemStack book = LoreBooks.book(BOOKS.get(context.getRandom().nextInt(BOOKS.size())));
				if (!book.isEmpty()) {
					drops.add(book);
				}
			}
		}));
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player instanceof ServerPlayer p) {
				read(p, LoreBooks.idOf(p.getItemInHand(hand)));
			}
			return InteractionResult.PASS;
		});
	}

	/** {@code e} has come a long way: a wayfarer, a pilgrim, one of a band on the road, or a hand aboard ship. */
	static boolean traveller(Entity e) {
		return Wayfarers.is(e) || Pilgrims.is(e) || e.hasAttached(Bands.BAND_OF) || ShipRounds.canAsk(e);
	}

	/** {@code p} opened (or put in their codex) the lore book {@code id}. */
	static void read(ServerPlayer p, String id) {
		if (id.startsWith(BOOK) && BOOKS.contains(id.substring(BOOK.length())) && !FarPlaces.known(p, FarRealms.HONOR)) {
			hear(p, id.substring(BOOK.length()));
		}
	}

	/** One more hint; true if it is new to {@code p}. The third says which way. */
	static boolean hear(ServerPlayer p, String hint) {
		List<String> had = p.getAttachedOrElse(HEARD, List.of());
		if (had.contains(hint)) {
			return false;
		}
		List<String> now = new ArrayList<>(had);
		now.add(hint);
		p.setAttached(HEARD, List.copyOf(now));
		if (now.size() == NEEDED && way(p, p) instanceof Component way) {
			Post.aside(p.getUUID(), Component.translatable("message.jaymoskingdoms.honor.way", way));
		}
		return true;
	}

	/** What {@code v} says of it: their own tale, or, to one who has pieced it together, which way. */
	static Component answer(ServerPlayer p, Villager v) {
		if (p.getAttachedOrElse(HEARD, List.of()).size() >= NEEDED && way(p, v) instanceof Component way) {
			return Component.translatable("talk.jaymoskingdoms.far.honor.way", way);
		}
		int tale = Math.floorMod(v.getUUID().hashCode(), TALES);
		hear(p, "tale_" + tale);
		return Component.translatable("talk.jaymoskingdoms.far.honor.tale." + tale);
	}

	private static @Nullable Component way(ServerPlayer p, LivingEntity from) {
		BlockPos there = HonorCity.where(p.level().getServer());
		return there == null || from.level() != p.level().getServer().overworld() ? null : FarPlaces.way(from.blockPosition(), there);
	}
}
