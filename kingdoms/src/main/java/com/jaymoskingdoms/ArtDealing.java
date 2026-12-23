package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
 * again; a statue ({@link Statues}) is stood indoors there instead ({@link Statues#standBought}). A court buys one only
 * every {@link #COURT_REST_DAYS} days. They won't touch a work with a thief's mark on it; one taken from their own
 * realm, or a stolen masterwork from anywhere, they know on sight: they keep it and cry thief.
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

	/** Andy's answers: a fence's job pays twice what a noble would, and the next comes 3 days after the last ends. */
	static final float JOB_FACTOR = 2.0F;
	static final long JOB_REST_DAYS = 3L;
	public static final String JOB = "fence_job";

	/** A den's job: the realm whose hall the fence wants a work off (-1: none open), and the day the last one ended. */
	record FenceJob(int target, long ended) {
		static final Codec<FenceJob> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("target").forGetter(FenceJob::target),
			Codec.LONG.fieldOf("ended").forGetter(FenceJob::ended)
		).apply(i, FenceJob::new));
	}

	/** Den (its realm's id) → its fence's job. On the overworld. */
	static final AttachmentType<Map<String, FenceJob>> JOBS = AttachmentRegistry.create(JaymosKingdoms.id("fence_jobs"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, FenceJob.CODEC)));

	private ArtDealing() {
	}

	private static Map<String, FenceJob> jobs(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(JOBS, Map.<String, FenceJob>of());
	}

	private static void setJob(MinecraftServer server, Faction den, FenceJob job) {
		Map<String, FenceJob> all = new HashMap<>(jobs(server));
		all.put(Integer.toString(den.id()), job);
		server.overworld().setAttached(JOBS, Map.copyOf(all));
	}

	static boolean offersJob(LivingEntity v) {
		return v.entityTags().contains(Underworld.FENCE_TAG);
	}

	/**
	 * (pick s-jobs) {@code player} asks the fence {@code v} for work: one open job a den (Andy's answer), a work off the
	 * walls of a castle or lord's hall in another realm, paid at twice a noble's price when it is sold to them. The
	 * next comes {@link #JOB_REST_DAYS} after the last ends. What the fence says.
	 */
	static @Nullable Component askJob(ServerPlayer player, LivingEntity v) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		MinecraftServer server = level.getServer();
		Faction den = Theft.lawAt(level, v.blockPosition());
		if (den == null) {
			return null;
		}
		FenceJob job = jobs(server).get(Integer.toString(den.id()));
		Faction target = job == null || job.target() < 0 ? null : Factions.get(server, job.target());
		if (target != null && !target.fallen()) {
			return Component.translatable("message.jaymoskingdoms.art.job_open", target.name());
		}
		long today = level.getGameTime() / 24000L;
		if (job != null && today < job.ended() + JOB_REST_DAYS) {
			return Component.translatable("message.jaymoskingdoms.art.job_none", job.ended() + JOB_REST_DAYS - today);
		}
		List<Faction> realms = Factions.all(server).stream().filter(o -> o.id() != den.id() && !o.fallen()
			&& (o.type() == FactionType.KINGDOM || o.type() == FactionType.FIEFDOM)).toList();
		if (realms.isEmpty()) {
			return Component.translatable("message.jaymoskingdoms.art.job_none", 1);
		}
		Faction pick = realms.get(level.getRandom().nextInt(realms.size()));
		setJob(server, den, new FenceJob(pick.id(), job == null ? -1L : job.ended()));
		return Component.translatable("message.jaymoskingdoms.art.job_new." + level.getRandom().nextInt(3), pick.name());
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
		ItemStack sold = held.copyWithCount(1);
		held.shrink(1);
		Money.pay(player, f, price);
		Map<String, Long> after = new HashMap<>(next);
		after.put(key, today + COURT_REST_DAYS);
		server.overworld().setAttached(NEXT, Map.copyOf(after));
		if (f != null && Statues.isStatue(sold)) {
			// (a statue is stood in their seat, as a painting is hung there)
			Statues.standBought(level, f, sold);
		} else if (f != null && variant != null) {
			HungWorks.hangBought(level, f, variant, work);
		} else if (f != null && ImmersiveArt.isItem(sold)) {
			// (a canvas of a player's own picture goes up in their seat the same way)
			ImmersiveArt.hangBought(level, f, sold, work);
		}
		if (f != null) {
			// (a Painter's order for a noble's work: Careers)
			Careers.artSold(level, player, f, work.grade());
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
		MinecraftServer server = level.getServer();
		FenceJob job = f == null ? null : jobs(server).get(Integer.toString(f.id()));
		boolean asked = job != null && job.target() >= 0 && StolenGoods.stolenFrom(held, job.target());
		long price = asked ? (long)(Artworks.noblePrice(server, work) * JOB_FACTOR) : Artworks.fencePrice(server, work);
		Component title = Artworks.title(held);
		held.shrink(1);
		Money.pay(player, f, price);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 0.9F);
		if (asked) {
			setJob(server, f, new FenceJob(-1, level.getGameTime() / 24000L));
			return Component.translatable("message.jaymoskingdoms.art.job_done." + level.getRandom().nextInt(3), title, Money.textPaid(f, price));
		}
		return Component.translatable("message.jaymoskingdoms.art.fenced." + level.getRandom().nextInt(3), title, Money.textPaid(f, price));
	}
}
