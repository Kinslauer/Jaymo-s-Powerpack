package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Selling a work (picks b-nobles, s-fence). Held in hand, a work can be offered on the Interact page to a king or lord,
 * a trade city's steward or relic dealer ({@link #OFFER}): they pay half again over the studio price
 * ({@link Artworks#noblePrice}) and hang it on their walls ({@link HungWorks#hangBought}), where it can be stolen
 * again. A court buys one only every {@link #COURT_REST_DAYS} days. They won't touch a work with a thief's mark on it;
 * one taken from their own realm, or a stolen masterwork from anywhere, they know on sight: they keep it and cry thief.
 *
 * <p>A speakeasy's fence buys a marked work outright ({@link #FENCE}) for 60% of a noble's price ({@link Artworks#fencePrice}),
 * or cleans the mark off it for {@link Artworks#cleanCut} ({@link StolenGoods#cut}), to sell to a noble yourself.
 */
final class ArtDealing {
	public static final String OFFER = "offer_work", FENCE = "fence_work";
	/** A court buys at most one work this often (days): its walls only take so many. */
	static final int COURT_REST_DAYS = 3;

	/** Buyer key ("realm:id", or "buyer:uuid" for one with no realm) → the day they will buy again. On the overworld. */
	static final AttachmentType<Map<String, Long>> NEXT = AttachmentRegistry.create(JaymosKingdoms.id("art_buyers_next"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private ArtDealing() {
	}

	/** {@code v} buys works for a court or a great house. */
	static boolean buyer(LivingEntity v) {
		return Rulers.is(v) || TradeCities.is(v, TradeCities.Role.STEWARD) || TradeCities.is(v, TradeCities.Role.RELIC_DEALER);
	}

	static boolean offersBuy(ServerPlayer player, LivingEntity v) {
		return buyer(v) && Artworks.work(player.getMainHandItem()) != null;
	}

	static boolean offersFence(ServerPlayer player, LivingEntity v) {
		ItemStack held = player.getMainHandItem();
		return v.entityTags().contains(Underworld.FENCE_TAG) && Artworks.work(held) != null && StolenGoods.stolenFrom(held, -1);
	}

	/** {@code player} offers the work in their hand to {@code v}. What they say. */
	static @Nullable Component offer(ServerPlayer player, LivingEntity v) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		ItemStack held = player.getMainHandItem();
		Artworks.Work work = Artworks.work(held);
		if (work == null) {
			return null;
		}
		MinecraftServer server = level.getServer();
		Faction f = Theft.lawAt(level, v.blockPosition());
		if (StolenGoods.stolenFrom(held, -1)) {
			if (f != null && (StolenGoods.stolenFrom(held, f.id()) || Artworks.masterwork(held))) {
				// (their own, or a masterwork every crier has told of: they know it, keep it, and cry thief)
				ItemStack taken = held.split(held.getCount());
				taken.remove(StolenGoods.STOLEN);
				Storage.put(Factions.level(server), f, taken);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
				List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
				if (!seen.contains(v)) {
					seen.add(v);
				}
				Theft.commit(player, level, f, Theft.Crime.PAINTING, Artworks.masterwork(taken) ? Theft.Weight.HEAVY : null, true, seen);
				return Component.translatable("message.jaymoskingdoms.art.known." + level.getRandom().nextInt(3), Artworks.title(taken));
			}
			return Component.translatable("message.jaymoskingdoms.art.marked." + level.getRandom().nextInt(3));
		}
		String key = f != null ? "realm:" + f.id() : "buyer:" + v.getUUID();
		long today = level.getGameTime() / 24000L;
		Map<String, Long> next = server.overworld().getAttachedOrElse(NEXT, Map.<String, Long>of());
		long from = next.getOrDefault(key, 0L);
		if (today < from) {
			return Component.translatable("message.jaymoskingdoms.art.full", from - today);
		}
		long price = Artworks.noblePrice(server, work);
		Holder<PaintingVariant> variant = held.get(DataComponents.PAINTING_VARIANT);
		Component title = Artworks.title(held);
		held.shrink(1);
		Money.pay(player, f, price);
		Map<String, Long> after = new HashMap<>(next);
		after.put(key, today + COURT_REST_DAYS);
		server.overworld().setAttached(NEXT, Map.copyOf(after));
		if (f != null && variant != null) {
			HungWorks.hangBought(level, f, variant, work);
		}
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		return Component.translatable("message.jaymoskingdoms.art.bought." + level.getRandom().nextInt(3), title, Money.textPaid(f, price));
	}

	/** {@code player} sells the marked work in their hand to the fence {@code v}. What they say. */
	static @Nullable Component fence(ServerPlayer player, LivingEntity v) {
		if (!(player.level() instanceof ServerLevel level) || !offersFence(player, v)) {
			return null;
		}
		ItemStack held = player.getMainHandItem();
		Artworks.Work work = Artworks.work(held);
		Faction f = Theft.lawAt(level, v.blockPosition());
		long price = Artworks.fencePrice(level.getServer(), work);
		Component title = Artworks.title(held);
		held.shrink(1);
		Money.pay(player, f, price);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 0.9F);
		return Component.translatable("message.jaymoskingdoms.art.fenced." + level.getRandom().nextInt(3), title, Money.textPaid(f, price));
	}
}
