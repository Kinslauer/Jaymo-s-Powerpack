package com.jaymoskingdoms.fieldguide;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.fight.tactics.FoeStudy;
import com.jaymoskingdoms.Groves;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Rangers;
import com.jaymoskingdoms.Spores;
import com.jaymoskingdoms.WildShapes;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * Field Guide tied to our classes (Andy's 24 picks, 2026-12-08; docs/FieldGuide-Plan.md). Every page a player gains, however
 * it came (a spyglass scan, prints read, droppings read, a ranger's lesson, the grove's old druid, a scouter, a kill), runs
 * through {@link #unlocked}:
 * <ul>
 * <li><b>Druid</b>: the guide is the list of shapes, so the page teaches the beast's shape (and its kin's) at once
 * ({@link Druids#paged}). Shapes studied before the guide get their pages on join and now and then after
 * ({@link #backfill}). A full chapter wakes a gift by circle ({@link #gifts}): Moon, the predators' (a blow in a shape a
 * little harder, {@link #moonGift}); Land, any country's beasts (one scroll a day not used up, {@link #scrollKept}); Spores,
 * the fungi (the haze reaches further, {@link #sporeReach}). A plant's page makes that plant's herbal remedy stronger in a
 * Druid's hands (Powers' {@code Herbal.setHand}).</li>
 * <li><b>Ranger</b>: a page of a favoured foe (a Ranger's quarry) gives its first foe star; knowing most of a country's beasts
 * makes it a second favoured land ({@link #secondLand}); knowing most of the forest's makes the forest rangers greet you
 * as a watcher, with the leaf cloak cheaper ({@link #watcher}). The Hunter's monsters give their first star only when the
 * page came from a kill.</li>
 * <li>A forest ranger's lesson and the grove's old druid ({@link #taught}) give pages for beasts of the country round them,
 * with a word on each page ({@link #HINTS}, drawn on the client).</li>
 * </ul>
 * "Most" is {@link #CHAPTER_SHARE} of a chapter's beasts, so one rare spawn never holds it back.
 */
public final class FieldGuideTies {
	// ---- tuning (Andy's cards; recommended answers until he picks) ----
	/** The share of a chapter's members that counts as knowing it (second land, watcher, circle gifts). */
	public static final float CHAPTER_SHARE = 0.75F;
	/** How far a Ranger scans with the naked eye (blocks); everyone else needs a spyglass. */
	public static final double RANGER_EYE = 16.0;
	/** The leaf cloak's price to a watcher, as a share of its own. */
	public static final float WATCHER_PRICE = 0.5F;
	/** How much stronger a plant's herbal remedy is in a Druid's hands who has that plant's page. */
	public static final float PLANT_STRENGTH = 1.25F;
	/** Moon's gift: this much more on a blow in a shape (on top of the circle's own). */
	public static final float MOON_GIFT = 0.10F;
	/** Spores' gift: the haze reaches this many times as far. */
	public static final double SPORE_REACH = 1.5;
	/** How many beasts a lesson or the old druid writes about. */
	static final int TAUGHT_MOST = 3;
	/** How often (ticks) every player's chapters are looked at again. */
	static final int LOOK_EVERY = 20 * 60;
	/** Lines the watcher's greeting and the old druid's answer pick from. */
	public static final int WATCHER_LINES = 3, WILD_LINES = 3;

	/** Who wrote a word on a page ({@link #HINTS} bits). */
	public static final int RANGER_WORD = 1, DRUID_WORD = 2;
	/** The old druid's answer on MCA's talk wheel. */
	public static final String WILD_ANSWER = "jaymoskingdoms_druid_wild";
	/** The plants of our herbal remedies (Powers' wounds), by a word in their ids. */
	public static final List<String> REMEDY_PLANTS = List.of("comfrey", "plantain", "wild_garlic", "chamomile", "yarrow", "poppy");
	private static final TagKey<EntityType<?>> PREDATORS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("predators"));

	/** On a player: beasts (entity ids) with a word written on their page, and who wrote it. Sent to their own player. */
	public static final AttachmentType<Map<String, Integer>> HINTS = AttachmentRegistry.create(JaymosKingdoms.id("guide_words"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath()
			.syncWith(ByteBufCodecs.<io.netty.buffer.ByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
				AttachmentSyncPredicate.targetOnly()));
	/** On a Ranger: the second favoured land their guide earned them (one of {@link Rangers#LANDS}). */
	static final AttachmentType<String> SECOND_LAND = AttachmentRegistry.create(JaymosKingdoms.id("guide_second_land"),
		b -> b.persistent(Codec.STRING).copyOnDeath());
	/** On a player: the circle gifts their guide has woken ("moon", "land", "spores"), so each is told once. */
	static final AttachmentType<List<String>> GIFTS = AttachmentRegistry.create(JaymosKingdoms.id("guide_gifts"),
		b -> b.persistent(Codec.STRING.listOf()).copyOnDeath());
	/** On a Druid of the Land: the day (game days) their kept scroll was last used. */
	static final AttachmentType<Long> SCROLL_DAY = AttachmentRegistry.create(JaymosKingdoms.id("guide_scroll_day"),
		b -> b.persistent(Codec.LONG).copyOnDeath());

	/** Players whose chapters should be looked at again soon (a page came in). */
	private static final Set<UUID> DIRTY = Collections.synchronizedSet(new HashSet<>());
	/** Whether a creature of a type is a Ranger's or a Hunter's quarry (worked out once from one made for the asking). */
	private static final Map<EntityType<?>, Byte> QUARRY = new HashMap<>();
	/** The type a Hunter is killing right now (its page then gives a star). */
	private static @Nullable EntityType<?> killing;

	private FieldGuideTies() {
	}

	static void init() {
		if (!FieldGuide.ON) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(FieldGuideTies::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DIRTY.clear();
			QUARRY.clear();
		});
		// the Hunter's monsters: a kill gives the page, and the page a star
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer hunter && !(entity instanceof Player) && Classes.is(hunter, PlayerClass.HUNTER)
				&& Rangers.hunterQuarry(entity)) {
				killing = entity.getType();
				try {
					FieldGuide.grant(hunter, entity.getType());
				} finally {
					killing = null;
				}
			}
		});
		// a plant's page makes its remedy stronger in a Druid's hands (Powers' Herbal asks)
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				java.util.function.BiFunction<Player, String, Float> hand = FieldGuideTies::hand;
				Class.forName("com.jaymospowers.core.wounds.Herbal").getMethod("setHand", java.util.function.BiFunction.class).invoke(null, hand);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers is too old for Druids' herbal pages: {}", e.toString());
			}
		}
	}

	// ---- pages coming in ------------------------------------------------------------------------------------------------------

	/** Field Guide gave {@code player} the page {@code key} (its unlock mixin, {@code mixin/fieldguide}). */
	public static void page(ServerPlayer player, Identifier key) {
		try {
			unlocked(player, FieldGuideHooks.typeOf(key));
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Field Guide page {} for {} went wrong in Kingdoms' tie-ins", key, player.getName().getString(), e);
		}
	}

	/** Field Guide took a scan of {@code target} by {@code player} (its scan mixin, {@code mixin/fieldguide}). */
	public static void scan(ServerPlayer player, @Nullable Entity target) {
		try {
			if (target != null) {
				scanned(player, target);
			}
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Field Guide scan by {} went wrong in Kingdoms' tie-ins", player.getName().getString(), e);
		}
	}

	/** A new page for {@code player} (called from the unlock mixin): {@code type} is its creature, or null for a plant or other. */
	static void unlocked(ServerPlayer player, @Nullable EntityType<?> type) {
		DIRTY.add(player.getUUID());
		if (type == null) {
			return;
		}
		// the Druid: the page is the shape
		Druids.paged(player, type);
		String kind = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
		// the Ranger: a favoured foe's page is its first star
		if (Classes.is(player, PlayerClass.RANGER) && quarry(player.level(), type, true) && FoeStudy.stars(player, kind) == 0) {
			star(player, kind, type);
		}
		// the Hunter: only a kill's page
		if (killing == type && Classes.is(player, PlayerClass.HUNTER) && FoeStudy.stars(player, kind) == 0) {
			star(player, kind, type);
		}
	}

	/** A spyglass scan of {@code target} by {@code player} (called from the scan mixin), before its page is unlocked. */
	static void scanned(ServerPlayer player, Entity target) {
		if (target instanceof LivingEntity && !(target instanceof Player)) {
			// a Druid's scan teaches the shapes it is kin to, as watching would
			Druids.scanned(player, player.level(), FoeStudy.kind(target));
		}
	}

	private static void star(ServerPlayer player, String kind, EntityType<?> type) {
		Map<String, Integer> taught = new HashMap<>(player.getAttachedOrElse(FoeStudy.TAUGHT, Map.<String, Integer>of()));
		taught.merge(kind, 1, Integer::sum);
		player.setAttached(FoeStudy.TAUGHT, taught);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.fieldguide.studied", type.getDescription())
			.withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC));
	}

	/** Whether a creature of {@code type} is a Ranger's ({@code ranger}) or a Hunter's quarry; one is made once to ask. */
	private static boolean quarry(ServerLevel level, EntityType<?> type, boolean ranger) {
		Byte known = QUARRY.get(type);
		if (known == null) {
			byte bits = 0;
			try {
				if (type.create(level, EntitySpawnReason.LOAD) instanceof LivingEntity e) {
					bits = (byte)((Rangers.rangerQuarry(e) ? 1 : 0) | (Rangers.hunterQuarry(e) ? 2 : 0));
					e.discard();
				}
			} catch (RuntimeException e) {
				// (a creature that can't be made out of the world is no one's quarry)
			}
			QUARRY.put(type, bits);
			known = bits;
		}
		return (known & (ranger ? 1 : 2)) != 0;
	}

	// ---- teachers ---------------------------------------------------------------------------------------------------------

	/** Whether {@code villager} answers {@link #WILD_ANSWER}: a grove's old druid, with the guide in the pack. */
	public static boolean canAskWild(Entity villager) {
		return FieldGuide.ON && Groves.is(villager);
	}

	/**
	 * A forest ranger's lesson ({@link #RANGER_WORD}) or the grove's old druid ({@link #DRUID_WORD}): up to {@link #TAUGHT_MOST}
	 * beasts of the country round {@code teacher} that {@code player} has no word on yet get their page, with the teacher's word
	 * on it (pages they lack first). Returns what the teacher says (the old druid; a ranger's lesson has its own words).
	 */
	public static Component taught(ServerPlayer player, Entity teacher, int word) {
		if (!FieldGuide.ON || !(teacher.level() instanceof ServerLevel level)) {
			return Component.translatable("dialogue.chat.jaymoskingdoms.druid_wild_none");
		}
		String land = Rangers.landAt(level, teacher.blockPosition());
		Map<String, Integer> hints = player.getAttachedOrElse(HINTS, Map.<String, Integer>of());
		List<EntityType<?>> lacking = new ArrayList<>(), known = new ArrayList<>();
		for (EntityType<?> type : FieldGuide.members(Chapters.LAND + land)) {
			if ((hints.getOrDefault(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), 0) & word) == 0) {
				(FieldGuide.has(player, type) ? known : lacking).add(type);
			}
		}
		Collections.shuffle(lacking, new java.util.Random(player.getRandom().nextLong()));
		Collections.shuffle(known, new java.util.Random(player.getRandom().nextLong()));
		lacking.addAll(known);
		if (lacking.isEmpty()) {
			return Component.translatable("dialogue.chat.jaymoskingdoms.druid_wild_none");
		}
		Map<String, Integer> now = new HashMap<>(hints);
		for (EntityType<?> type : lacking.subList(0, Math.min(TAUGHT_MOST, lacking.size()))) {
			now.merge(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), word, (a, b) -> a | b);
			FieldGuide.grant(player, type);
		}
		player.setAttached(HINTS, Map.copyOf(now));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.fieldguide.written").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		return Component.translatable("dialogue.chat.jaymoskingdoms.druid_wild." + player.getRandom().nextInt(WILD_LINES));
	}

	// ---- what the chapters earn ---------------------------------------------------------------------------------------------

	/** A Ranger's second favoured land (one of {@link Rangers#LANDS}), or "" for none. */
	public static String secondLand(Player player) {
		return player.getAttachedOrElse(SECOND_LAND, "");
	}

	/** Whether {@code player} knows the forest's beasts: the forest rangers' watcher. */
	public static boolean watcher(ServerPlayer player) {
		return FieldGuide.share(player, Chapters.LAND + "forest") >= CHAPTER_SHARE;
	}

	/** Moon's gift on a blow in a shape (0 without it). */
	public static float moonGift(ServerPlayer druid) {
		return gift(druid, "moon") && WildShapes.has(druid, WildShapes.MOON) ? MOON_GIFT : 0.0F;
	}

	/** How many times as far a Druid's spore haze reaches (1 without Spores' gift). */
	public static double sporeReach(ServerPlayer druid) {
		return gift(druid, "spores") && WildShapes.has(druid, Spores.KEY) ? SPORE_REACH : 1.0;
	}

	/** Land's gift: the first scroll a Druid of the Land casts each day isn't used up. True if this one is kept. */
	public static boolean scrollKept(ServerPlayer reader) {
		if (!gift(reader, "land") || !WildShapes.has(reader, WildShapes.LAND)) {
			return false;
		}
		long day = reader.level().getOverworldClockTime() / 24000L;
		if (reader.getAttachedOrElse(SCROLL_DAY, -1L) == day) {
			return false;
		}
		reader.setAttached(SCROLL_DAY, day);
		reader.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.fieldguide.scroll_kept").withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC));
		return true;
	}

	private static boolean gift(Player player, String gift) {
		return player.getAttachedOrElse(GIFTS, List.<String>of()).contains(gift);
	}

	/** Powers' Herbal asks: how much stronger {@code healer}'s remedy of {@code plant} is (a Druid with the plant's page). */
	static float hand(Player healer, String plant) {
		if (!(healer instanceof ServerPlayer player) || !Classes.is(player, PlayerClass.DRUID)) {
			return 1.0F;
		}
		for (String id : FieldGuide.plantPages(player)) {
			if (id.contains(plant)) {
				return PLANT_STRENGTH;
			}
		}
		return 1.0F;
	}

	// ---- the look now and then ----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean due = (player.tickCount + player.getId()) % LOOK_EVERY == 0 || player.tickCount == 100;
			if (!due && !(player.tickCount % 20 == 0 && DIRTY.remove(player.getUUID()))) {
				continue;
			}
			if (player.tickCount == 100 || due) {
				backfill(player);
			}
			lands(player);
			gifts(player);
		}
	}

	/** A Druid's shapes studied before the guide (or by watching, or fighting) get their pages: the guide and the wheel agree. */
	private static void backfill(ServerPlayer player) {
		if (!Classes.is(player, PlayerClass.DRUID)) {
			return;
		}
		for (String form : com.jaymoskingdoms.BeastForms.studiedForms(player)) {
			EntityType<?> type = com.jaymoskingdoms.BeastForms.typeOf(form);
			if (type != null && !FieldGuide.has(player, type)) {
				FieldGuide.grant(player, type);
			}
		}
	}

	/** A Ranger's second favoured land: the best-known country (not their own) past {@link #CHAPTER_SHARE}, kept once earned. */
	private static void lands(ServerPlayer player) {
		if (!Classes.is(player, PlayerClass.RANGER)) {
			return;
		}
		String own = Rangers.land(player), second = secondLand(player);
		if (!second.isEmpty() && !second.equals(own)) {
			return;
		}
		String best = "";
		float most = CHAPTER_SHARE;
		for (String land : Rangers.LANDS) {
			if (land.equals(own)) {
				continue;
			}
			float share = FieldGuide.share(player, Chapters.LAND + land);
			if (share >= most) {
				most = share;
				best = land;
			}
		}
		if (!best.equals(second)) {
			player.setAttached(SECOND_LAND, best);
			if (!best.isEmpty()) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.fieldguide.second_land",
					Component.translatable("option.jaymoskingdoms.land." + best)).withStyle(ChatFormatting.DARK_GREEN));
			}
		}
	}

	/** A Druid's circle gifts, woken by full chapters: told once each. */
	private static void gifts(ServerPlayer player) {
		if (!Classes.is(player, PlayerClass.DRUID)) {
			return;
		}
		List<String> had = player.getAttachedOrElse(GIFTS, List.<String>of());
		List<String> now = new ArrayList<>(had);
		if (!now.contains("moon") && predatorShare(player) >= CHAPTER_SHARE) {
			now.add("moon");
		}
		if (!now.contains("land")) {
			for (String land : Rangers.LANDS) {
				if (FieldGuide.share(player, Chapters.LAND + land) >= CHAPTER_SHARE) {
					now.add("land");
					break;
				}
			}
		}
		if (!now.contains("spores") && fungiShare(player) >= CHAPTER_SHARE) {
			now.add("spores");
		}
		if (now.size() != had.size()) {
			player.setAttached(GIFTS, List.copyOf(now));
			for (String gift : now) {
				if (!had.contains(gift)) {
					player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.fieldguide.gift." + gift).withStyle(ChatFormatting.DARK_GREEN));
				}
			}
		}
	}

	/** How many of the beasts that hunt (the tag {@code jaymoskingdoms:predators}) with a chapter have pages. */
	private static float predatorShare(ServerPlayer player) {
		int all = 0, known = 0;
		for (var holder : BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(PREDATORS)) {
			EntityType<?> type = holder.value();
			if (FieldGuide.chapterOf(type) == null) {
				continue;
			}
			all++;
			if (FieldGuide.has(player, type)) {
				known++;
			}
		}
		return all == 0 ? 0.0F : known / (float)all;
	}

	/** How many of the guide's fungi have pages. */
	private static float fungiShare(ServerPlayer player) {
		Set<String> pages = FieldGuide.plantPages(player);
		int all = 0, known = 0;
		for (Object o : Chapters.entries(Chapters.FUNGI)) {
			if (o instanceof Block block) {
				all++;
				Identifier id = BuiltInRegistries.BLOCK.getKey(block);
				if (pages.contains(id.toString())) {
					known++;
				}
			}
		}
		return all == 0 ? 0.0F : known / (float)all;
	}
}
