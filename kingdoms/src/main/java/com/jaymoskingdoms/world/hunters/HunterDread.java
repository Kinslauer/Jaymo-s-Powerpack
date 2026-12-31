package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Conversations;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Liars;
import com.jaymoskingdoms.Prejudice;
import com.jaymoskingdoms.Purists;
import com.jaymoskingdoms.Quests;
import com.jaymoskingdoms.Speech;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road, feared and needed (N3). Folk pay a known hunter and keep away from them. How well known a hunter is
 * is a score: each <b>hunt done</b> ({@link #HUNT_KINDS} board work brought back, up to {@link #HUNT_CAP}), each
 * <b>trophy carried</b> (a head, a fang, a gland: {@link #TROPHIES}, up to {@link #TROPHY_CAP}) and a <b>hunter's eyes</b>
 * ({@link HunterLink#eyes}) all count, and so does each step of a <b>mutation</b> ({@link Mutagens}). From {@link #KNOWN} the town knows what you are; from {@link #FEARED} it is afraid.
 * Then, by who is looking:
 * <ul>
 * <li>children run from you ({@link Purists#slink}), and folk mutter ({@link #tick});</li>
 * <li>traders charge more ({@link #prices}), a share more for each step;</li>
 * <li>the tavern has no room, though it has ({@link #noRoom}): a lie ({@link Liars.Kind#ROOM}) a sharp eye sees through.</li>
 * </ul>
 * Who is afraid is the same all through a talk and all through a day (a roll seeded by who they are and the day, standing
 * ruling #1034). The kindhearted and cheerful ({@link Prejudice#tolerant}) are afraid less, and folk who already mind your blood
 * ({@link Prejudice#minds}) more. <b>Saving a village warms it, slowly</b>: each hunt done for a town takes {@link #WARM_PER_SAVE}
 * off the score its folk see, so a town you have saved a few times no longer fears you; its folk may still be wary elsewhere.
 */
public final class HunterDread {
	// ---- tuning ----
	/** The board work that counts as a hunt done. */
	static final java.util.List<String> HUNT_KINDS = java.util.List.of("pack", "elite", "incursion", "contract");
	/** What each counts for in the score, and the most it can add. */
	static final int HUNT_WEIGHT = 1, HUNT_CAP = 6, TROPHY_WEIGHT = 1, TROPHY_CAP = 4, EYES_WEIGHT = 3;
	/** What each step of a mutation ({@link Mutagens}) counts for: a body that has changed is feared (three steps are six). */
	static final int MUTATION_WEIGHT = 2;
	/** From this score the town knows a hunter; from this, fears one. */
	static final int KNOWN = 3, FEARED = 7;
	/** What a town's warmth for each of its saved hunts takes off its score. */
	static final int WARM_PER_SAVE = 2;
	/** The share more a trader charges at each step (known, feared). */
	static final float PRICE_SHARE = 0.12F;
	/** The chance a townsperson is afraid at each step; the kindhearted keep this share of it; those who mind your blood add this. */
	static final float AFRAID_KNOWN = 0.4F, AFRAID_FEARED = 0.8F, TOLERANT_KEEP = 0.4F, MINDS_ADD = 0.2F;
	/** How often (ticks) the town looks at a hunter, how far they notice (blocks), and the quiet between mutters (ticks). */
	static final int TICK = 40;
	static final double NOTICE = 8.0;
	static final long MUTTER_GAP = 20L * 90, RUN_GAP = 20L * 20;
	static final double SPEECH_RANGE = 12.0;

	/** The things a hunter carries off a kill. */
	public static final TagKey<Item> TROPHIES = TagKey.create(Registries.ITEM, JaymosKingdoms.id("hunter_trophies"));

	/** How many hunts a player has done. Saved, kept through death. */
	static final AttachmentType<Integer> HUNTS = AttachmentRegistry.create(JaymosKingdoms.id("hunts_done"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** Each town's warmth for a player (faction id to hunts done for it). Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> WARMTH = AttachmentRegistry.create(JaymosKingdoms.id("hunter_warmth"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	private static final Map<UUID, Long> MUTTERED = new HashMap<>(), RAN = new HashMap<>();

	private HunterDread() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HunterDread::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MUTTERED.clear();
			RAN.clear();
		});
	}

	// ---- the score ---------------------------------------------------------------------------------------------------------

	/** A hunt of {@code kind} for {@code f} was brought back: it counts, and warms the town. */
	public static void hunted(ServerPlayer player, Faction f, String kind) {
		if (!HUNT_KINDS.contains(kind)) {
			return;
		}
		player.setAttached(HUNTS, player.getAttachedOrElse(HUNTS, 0) + 1);
		Map<String, Integer> warmth = new HashMap<>(player.getAttachedOrElse(WARMTH, Map.of()));
		warmth.merge(Integer.toString(f.id()), 1, Integer::sum);
		player.setAttached(WARMTH, Map.copyOf(warmth));
	}

	/** Trophies in {@code player}'s pack. */
	static int trophies(Player player) {
		int n = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(TROPHIES)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** How known a hunter {@code player} is, before any town's warmth. */
	static int score(ServerPlayer player) {
		return Math.min(HUNT_CAP, player.getAttachedOrElse(HUNTS, 0)) * HUNT_WEIGHT + Math.min(TROPHY_CAP, trophies(player)) * TROPHY_WEIGHT
			+ (HunterLink.eyes(player) ? EYES_WEIGHT : 0) + Mutagens.step(player) * MUTATION_WEIGHT;
	}

	/** What the folk of {@code f} see: 0 nothing, 1 a hunter, 2 a hunter to be afraid of. */
	static int tier(ServerPlayer player, @Nullable Faction f) {
		int warm = f == null ? 0 : player.getAttachedOrElse(WARMTH, Map.of()).getOrDefault(Integer.toString(f.id()), 0) * WARM_PER_SAVE;
		int s = score(player) - warm;
		return s >= FEARED ? 2 : s >= KNOWN ? 1 : 0;
	}

	/**
	 * Whether {@code who} is afraid of {@code player}: the same all day (a roll seeded by who they are and the day), so it
	 * never changes in the middle of a talk.
	 */
	static boolean afraid(ServerLevel level, LivingEntity who, ServerPlayer player) {
		Faction f = Quests.settlement(level, who);
		int tier = tier(player, f);
		if (tier == 0 || f == null) {
			return false;
		}
		float chance = tier == 2 ? AFRAID_FEARED : AFRAID_KNOWN;
		if (Prejudice.tolerant(who)) {
			chance *= TOLERANT_KEEP;
		}
		if (Prejudice.minds(who, player) > 0.0F) {
			chance += MINDS_ADD;
		}
		long h = who.getUUID().getLeastSignificantBits() * 31L + who.getUUID().getMostSignificantBits() + level.getGameTime() / 24000L * 7919L + 104729L;
		h ^= h >>> 29;
		h *= 0x9E3779B97F4A7C15L;
		h ^= h >>> 32;
		return (h & 0xFFFFL) / 65536.0F < chance;
	}

	// ---- what it costs -------------------------------------------------------------------------------------------------------

	/** {@code villager}'s offers to {@code player} (from {@code VillagerPriceMixin}): dearer if they are afraid. */
	public static void prices(AbstractVillager villager, Player player) {
		if (!(villager.level() instanceof ServerLevel level) || !(player instanceof ServerPlayer p) || !afraid(level, villager, p)) {
			return;
		}
		int tier = tier(p, Quests.settlement(level, villager));
		for (MerchantOffer offer : villager.getOffers()) {
			offer.addToSpecialPriceDiff(Math.max(1, (int)Math.ceil(offer.getBaseCostA().getCount() * PRICE_SHARE * tier)));
		}
	}

	/**
	 * The tavern's keeper has no room for {@code player}, though it has: true if they say so (and, to a sharp eye, show it is a
	 * lie). Only for those the town is afraid of, and who the keeper is afraid of.
	 */
	public static boolean noRoom(ServerLevel level, ServerPlayer player, LivingEntity host) {
		Faction f = Quests.settlement(level, host);
		if (tier(player, f) < 2 || !afraid(level, host, player)) {
			return false;
		}
		Speech.tell(level, host, player, Component.translatable("hunter_dread.jaymoskingdoms.room." + level.getRandom().nextInt(3)), Speech.WHITE);
		Liars.tell(player, host, Liars.Kind.ROOM);
		return true;
	}

	// ---- the town looking --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % TICK != 0) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.isCreative() || !p.isAlive() || score(p) < KNOWN) {
				continue;
			}
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(NOTICE), x -> x instanceof Villager && x.isAlive()
				&& !x.isSleeping() && x.hasLineOfSight(p) && !Conversations.busy(x))) {
				if (!afraid(level, near, p)) {
					continue;
				}
				if (near.isBaby()) {
					if (now - RAN.getOrDefault(near.getUUID(), Long.MIN_VALUE / 2) >= RUN_GAP) {
						RAN.put(near.getUUID(), now);
						Purists.slink(near, p);
						Speech.mutter(level, near, p, Component.translatable("hunter_dread.jaymoskingdoms.child." + level.getRandom().nextInt(3)), Speech.YELLOW, SPEECH_RANGE);
					}
				} else if (now - MUTTERED.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) >= MUTTER_GAP && level.getRandom().nextFloat() < 0.5F) {
					MUTTERED.put(p.getUUID(), now);
					Speech.mutter(level, near, p, Component.translatable("hunter_dread.jaymoskingdoms.mutter." + level.getRandom().nextInt(3)), Speech.YELLOW, SPEECH_RANGE);
				}
			}
		}
	}
}
