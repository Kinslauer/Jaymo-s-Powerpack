package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import org.jspecify.annotations.Nullable;

/**
 * What each person likes (Andy's picks E5 and E7, 2026-12-03, after Fable II's villagers). Everyone (a humanoid with a
 * temperament, {@link Temperaments}) has, fixed for life from who they are:
 * <ul>
 * <li><b>Two likes and two dislikes</b> among the kinds of expression (scary, flirty, funny, calm: Powers' ] wheel,
 * {@link Crowd}) and of look (armoured, finely dressed, plainly dressed: {@link #looks}). Dislikes can be a kind of
 * gift too.</li>
 * <li><b>Two favourite kinds of gift</b>, by temper, purse and age (Andy's answer: "the poor want food and tools, the rich
 * gems, perfume and fine cloth, children toys"): the right kind given through MCA's Gift is worth three times the hearts
 * ({@link #gifted}). A gift worth more than a day's wage ({@link #DAY_WAGE}) is a little light (Karma).</li>
 * </ul>
 * You find these out one at a time (Andy's answer: "ask them on the hail wheel, watch how they take what you do, or hear it
 * from their friends"): the hail wheel's What do you like? ({@link #ask}, once a day each, and a friend's word about a
 * neighbour now and then); how they take an expression or a gift ({@link #learn}, from {@link Crowd} and {@link #gifted});
 * and what you've found shows only in the middle of the hail wheel when you lock on to them ({@link #packed}: Andy kept it
 * on the wheel, HUD-less in play). Nothing is ever written to chat.
 */
public final class Likes {
	/** What can be liked or disliked. */
	public enum Thing {
		SCARY(Group.EXPRESSION), FLIRTY(Group.EXPRESSION), FUNNY(Group.EXPRESSION), CALM(Group.EXPRESSION),
		ARMOURED(Group.LOOK), FINE(Group.LOOK), PLAIN(Group.LOOK),
		FOOD(Group.GIFT), TOOLS(Group.GIFT), GEMS(Group.GIFT), FINERY(Group.GIFT), TOYS(Group.GIFT), FLOWERS(Group.GIFT), SWEETS(Group.GIFT),
		BOOKS(Group.GIFT), DRINK(Group.GIFT);

		public final Group group;

		Thing(Group group) {
			this.group = group;
		}

		public String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		/** The kind of expression named {@code topic} (Powers' {@code Expressions.TOPICS}), or null. */
		static @Nullable Thing topic(String topic) {
			return switch (topic) {
				case "scary" -> SCARY;
				case "flirty" -> FLIRTY;
				case "funny" -> FUNNY;
				case "calm" -> CALM;
				default -> null;
			};
		}

		public static @Nullable Thing of(int i) {
			return i >= 0 && i < values().length ? values()[i] : null;
		}
	}

	public enum Group {
		EXPRESSION, LOOK, GIFT
	}

	/** One person's likes, dislikes and favourite gifts. */
	public record Profile(Thing like0, Thing like1, Thing dislike0, Thing dislike1, Thing gift0, Thing gift1) {
		public boolean likes(Thing t) {
			return t == like0 || t == like1 || t == gift0 || t == gift1;
		}

		public boolean dislikes(Thing t) {
			return t == dislike0 || t == dislike1;
		}

		/** The fact bit ({@link #TEMPER} .. {@link #GIFT1}) that {@code t} is, liked or disliked; 0 if none. */
		int fact(Thing t) {
			return t == like0 ? LIKE0 : t == like1 ? LIKE1 : t == dislike0 ? DISLIKE0 : t == dislike1 ? DISLIKE1 : t == gift0 ? GIFT0 : t == gift1 ? GIFT1 : 0;
		}
	}

	/** What can be found out about someone (bits). */
	public static final int TEMPER = 1, LIKE0 = 2, LIKE1 = 4, DISLIKE0 = 8, DISLIKE1 = 16, GIFT0 = 32, GIFT1 = 64, ALL = 127;
	/** A day's wage, in emeralds' worth: a gift worth more than this is generous ({@code Careers.WAGES}' best). */
	static final int DAY_WAGE = 5;
	/** Light for a generous gift. */
	static final float GENEROUS = 1.0F;
	/** The right kind of gift is worth this many times the hearts. */
	static final int FAVOURITE_TIMES = 3;
	/** A friend tells you of a neighbour this often (one in), from this near. */
	static final int GOSSIP_ODDS = 2;
	static final double GOSSIP_RANGE = 32.0;
	/** Their lines' colour. */
	static final int SAY = Speech.WHITE;
	static final int LINES = 3;
	/** The most people a player keeps what they've found out about (the oldest go past it). */
	static final int KEPT = 600;

	/** On a player: each person's id → what they've found out about them ({@link #TEMPER} .. bits). Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("likes_known"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	/** "player|person" → the day they last told the player what they like. Not kept. */
	private static final Map<String, Long> ASKED = new HashMap<>();
	private static final Map<UUID, Profile> PROFILES = new HashMap<>();

	private Likes() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKED.clear();
			PROFILES.clear();
		});
	}

	// ---- who likes what ------------------------------------------------------------------------------------------------

	/** {@code who}'s likes (fixed by who they are); null for one with no temperament (a beast). */
	public static @Nullable Profile of(LivingEntity who) {
		// (a wayfarer's are their own, fixed in the cast)
		Profile own = Wayfarers.likes(who);
		if (own != null) {
			return own;
		}
		Temperament t = Temperaments.of(who);
		if (t == null) {
			return null;
		}
		Profile p = PROFILES.get(who.getUUID());
		if (p == null) {
			p = make(who, t);
			if (PROFILES.size() > 4096) {
				PROFILES.clear();
			}
			PROFILES.put(who.getUUID(), p);
		}
		return p;
	}

	private static Profile make(LivingEntity who, Temperament t) {
		UUID id = who.getUUID();
		Random r = new Random(id.getMostSignificantBits() * 31L ^ id.getLeastSignificantBits() ^ 0x51CE5L);
		boolean child = who.isBaby();
		int[] like = new int[Thing.values().length];
		int[] dislike = new int[Thing.values().length];
		for (Thing th : Thing.values()) {
			if (th.group != Group.GIFT) {
				like[th.ordinal()] = 1;
				dislike[th.ordinal()] = 1;
			}
		}
		// (by nature: what each warms to, and what puts them off)
		switch (t) {
			case CHEERFUL -> weigh(like, dislike, new Thing[] {Thing.FUNNY, Thing.FUNNY, Thing.FLIRTY}, new Thing[] {Thing.SCARY, Thing.SCARY});
			case KINDHEARTED -> weigh(like, dislike, new Thing[] {Thing.CALM, Thing.CALM, Thing.FUNNY}, new Thing[] {Thing.SCARY, Thing.SCARY, Thing.ARMOURED});
			case DEVOUT -> weigh(like, dislike, new Thing[] {Thing.CALM, Thing.CALM, Thing.CALM, Thing.PLAIN}, new Thing[] {Thing.FLIRTY, Thing.FLIRTY, Thing.FUNNY});
			case DUTIFUL -> weigh(like, dislike, new Thing[] {Thing.CALM, Thing.ARMOURED, Thing.ARMOURED}, new Thing[] {Thing.FUNNY, Thing.FLIRTY});
			case BRAVE -> weigh(like, dislike, new Thing[] {Thing.ARMOURED, Thing.ARMOURED, Thing.SCARY, Thing.FUNNY}, new Thing[] {Thing.FINE, Thing.CALM});
			case PROUD -> weigh(like, dislike, new Thing[] {Thing.FINE, Thing.FINE, Thing.FINE, Thing.CALM}, new Thing[] {Thing.FUNNY, Thing.PLAIN, Thing.PLAIN});
			case GREEDY -> weigh(like, dislike, new Thing[] {Thing.FINE, Thing.FINE, Thing.FLIRTY}, new Thing[] {Thing.PLAIN, Thing.PLAIN});
			case SUSPICIOUS -> weigh(like, dislike, new Thing[] {Thing.PLAIN, Thing.CALM}, new Thing[] {Thing.FLIRTY, Thing.FLIRTY, Thing.SCARY});
			case TIMID -> weigh(like, dislike, new Thing[] {Thing.CALM, Thing.CALM, Thing.FUNNY}, new Thing[] {Thing.SCARY, Thing.SCARY, Thing.SCARY, Thing.ARMOURED});
			case HOTHEADED -> weigh(like, dislike, new Thing[] {Thing.SCARY, Thing.SCARY, Thing.FUNNY}, new Thing[] {Thing.CALM, Thing.FINE});
			case SPITEFUL -> weigh(like, dislike, new Thing[] {Thing.SCARY, Thing.SCARY, Thing.FINE}, new Thing[] {Thing.FLIRTY, Thing.CALM});
			case GLOOMY -> weigh(like, dislike, new Thing[] {Thing.CALM, Thing.PLAIN}, new Thing[] {Thing.FUNNY, Thing.FUNNY, Thing.FLIRTY});
		}
		if (child) {
			// children: anything funny, and nothing stiff
			weigh(like, dislike, new Thing[] {Thing.FUNNY, Thing.FUNNY, Thing.FUNNY, Thing.FUNNY}, new Thing[] {Thing.CALM, Thing.CALM});
			like[Thing.FLIRTY.ordinal()] = 0;
			dislike[Thing.FLIRTY.ordinal()] = 0;
		}
		Thing like0 = pick(r, like, null, null);
		Thing like1 = pick(r, like, like0, null);
		dislike[like0.ordinal()] = 0;
		dislike[like1.ordinal()] = 0;
		// favourite gifts, by purse, age and nature
		int[] gift = new int[Thing.values().length];
		if (child) {
			gift[Thing.TOYS.ordinal()] = 6;
			gift[Thing.SWEETS.ordinal()] = 6;
			gift[Thing.FLOWERS.ordinal()] = 1;
		} else {
			boolean rich = Pickpocket.rich(who) || Rulers.is(who);
			boolean poor = !rich && poor(who);
			if (rich) {
				gift[Thing.GEMS.ordinal()] = 4;
				gift[Thing.FINERY.ordinal()] = 4;
				gift[Thing.BOOKS.ordinal()] = 2;
				gift[Thing.DRINK.ordinal()] = 1;
			} else if (poor) {
				gift[Thing.FOOD.ordinal()] = 4;
				gift[Thing.TOOLS.ordinal()] = 4;
				gift[Thing.DRINK.ordinal()] = 2;
			} else {
				for (Thing th : new Thing[] {Thing.FOOD, Thing.FLOWERS, Thing.SWEETS, Thing.TOOLS, Thing.BOOKS, Thing.DRINK, Thing.FINERY}) {
					gift[th.ordinal()] = 2;
				}
			}
			switch (t) {
				case DEVOUT -> bump(gift, 3, Thing.BOOKS, Thing.FLOWERS);
				case GREEDY -> bump(gift, 4, Thing.GEMS);
				case CHEERFUL -> bump(gift, 3, Thing.SWEETS, Thing.FLOWERS);
				case GLOOMY -> bump(gift, 3, Thing.DRINK, Thing.BOOKS);
				case HOTHEADED -> bump(gift, 3, Thing.DRINK);
				case KINDHEARTED -> bump(gift, 3, Thing.FLOWERS, Thing.FOOD);
				case PROUD -> bump(gift, 3, Thing.FINERY, Thing.GEMS);
				case BRAVE, DUTIFUL -> bump(gift, 3, Thing.TOOLS);
				default -> {
				}
			}
		}
		Thing gift0 = pick(r, gift, null, null);
		Thing gift1 = pick(r, gift, gift0, null);
		// the second dislike may be a kind of gift they've no use for
		for (Thing th : Thing.values()) {
			if (th.group == Group.GIFT && th != gift0 && th != gift1 && !(child && th == Thing.DRINK)) {
				dislike[th.ordinal()] = 1;
			}
		}
		Thing dislike0 = pick(r, dislike, null, null);
		Thing dislike1 = pick(r, dislike, dislike0, null);
		return new Profile(like0, like1, dislike0, dislike1, gift0, gift1);
	}

	private static void weigh(int[] like, int[] dislike, Thing[] likes, Thing[] dislikes) {
		for (Thing th : likes) {
			like[th.ordinal()] += 2;
			dislike[th.ordinal()] = 0;
		}
		for (Thing th : dislikes) {
			dislike[th.ordinal()] += 2;
			like[th.ordinal()] = 0;
		}
	}

	private static void bump(int[] weights, int by, Thing... things) {
		for (Thing th : things) {
			weights[th.ordinal()] += by;
		}
	}

	private static Thing pick(Random r, int[] weights, @Nullable Thing not, @Nullable Thing nor) {
		int total = 0;
		for (int i = 0; i < weights.length; i++) {
			if (Thing.values()[i] != not && Thing.values()[i] != nor) {
				total += Math.max(0, weights[i]);
			}
		}
		if (total <= 0) {
			for (Thing th : Thing.values()) {
				if (th != not && th != nor && th.group != Group.GIFT) {
					return th;
				}
			}
			return Thing.CALM;
		}
		int at = r.nextInt(total);
		for (int i = 0; i < weights.length; i++) {
			if (Thing.values()[i] == not || Thing.values()[i] == nor) {
				continue;
			}
			at -= Math.max(0, weights[i]);
			if (at < 0) {
				return Thing.values()[i];
			}
		}
		return Thing.CALM;
	}

	/** {@code who} has little: a villager without a trade (or a fool), or a camp's folk. */
	private static boolean poor(LivingEntity who) {
		if (who instanceof Villager v) {
			String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
			return job.equals("none") || job.equals("nitwit");
		}
		return !(who instanceof Villager);
	}

	// ---- looks and gifts ------------------------------------------------------------------------------------------------

	/** The looks {@code player} wears now: armoured (a breastplate on), finely dressed (gold or a trim), plainly dressed (neither). */
	public static List<Thing> looks(Player player) {
		List<Thing> out = new ArrayList<>(2);
		ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
		boolean armoured = !chest.isEmpty() && chest.has(DataComponents.EQUIPPABLE) && !chest.has(DataComponents.GLIDER);
		boolean fine = false;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack worn = player.getItemBySlot(slot);
			if (!worn.isEmpty() && (worn.has(DataComponents.TRIM) || path(worn).contains("gold") || worn.getRarity() != Rarity.COMMON)) {
				fine = true;
			}
		}
		if (armoured) {
			out.add(Thing.ARMOURED);
		}
		if (fine) {
			out.add(Thing.FINE);
		}
		if (!armoured && !fine) {
			out.add(Thing.PLAIN);
		}
		return out;
	}

	/**
	 * (From {@code Hails}' greeting) how {@code who} takes the look of {@code player}, once a day: a look they like eases
	 * them (and a heart with MCA's folk), one they dislike puts them off, and either way they let it show, so it's found
	 * out (Andy: "watch how they take what you do").
	 */
	static void lookedAt(ServerLevel level, ServerPlayer player, Mob who) {
		Profile p = of(who);
		if (p == null) {
			return;
		}
		Thing liked = null, disliked = null;
		for (Thing t : looks(player)) {
			if (t == p.like0 || t == p.like1) {
				liked = t;
			} else if (p.dislikes(t)) {
				disliked = t;
			}
		}
		Thing shown = liked != null ? liked : disliked;
		if (shown == null) {
			return;
		}
		long day = Deeds.today(level.getServer());
		String key = "look|" + player.getUUID() + "|" + who.getUUID();
		Long was = ASKED.get(key);
		if (was != null && was == day) {
			return;
		}
		ASKED.put(key, day);
		boolean likes = shown == liked;
		Speech.sayTo(level, who, player, Component.translatable("likes.jaymoskingdoms.look." + (likes ? "like" : "dislike") + "." + level.getRandom().nextInt(LINES),
			Component.translatable("likes.jaymoskingdoms.thing." + shown.key())), likes ? SAY : Speech.YELLOW);
		Hails.nudge(who, player, likes ? -0.5F : 0.5F);
		if (likes) {
			McaCompat.hearts(who, player, 1);
		}
		learn(player, who, p.fact(shown));
	}

	private static String path(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	/** The kind of gift {@code stack} is, or null. */
	public static @Nullable Thing gift(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		String path = path(stack);
		if (stack.getItem() instanceof BlockItem block && (block.getBlock().defaultBlockState().is(BlockTags.FLOWERS)
			|| block.getBlock().defaultBlockState().is(BlockTags.SMALL_FLOWERS))) {
			return Thing.FLOWERS;
		}
		if (stack.is(Items.CAKE) || stack.is(Items.COOKIE) || stack.is(Items.PUMPKIN_PIE) || stack.is(Items.HONEY_BOTTLE) || stack.is(Items.SWEET_BERRIES)
			|| has(path, "cake", "cookie", "pie", "candy", "chocolate", "sweet", "tart", "pudding", "jam", "honey", "sugar")) {
			return Thing.SWEETS;
		}
		if (stack.is(Items.POTION) || has(path, "ale", "beer", "wine", "mead", "cider", "rum", "whisk", "brew", "vodka", "grog", "stout", "lager")) {
			return Thing.DRINK;
		}
		if (stack.is(Items.DIAMOND) || stack.is(Items.EMERALD) || stack.is(Items.AMETHYST_SHARD) || stack.is(Items.LAPIS_LAZULI) || stack.is(Items.GOLD_INGOT)
			|| has(path, "gem", "ruby", "sapphire", "jade", "topaz", "garnet", "opal") || path.contains("pearl") && !path.contains("ender")) {
			return Thing.GEMS;
		}
		if (stack.is(Items.BOOK) || stack.is(Items.WRITABLE_BOOK) || stack.is(Items.WRITTEN_BOOK) || stack.is(Items.ENCHANTED_BOOK) || path.contains("book")) {
			return Thing.BOOKS;
		}
		if (stack.is(Items.SNOWBALL) || stack.is(Items.SLIME_BALL) || stack.is(Items.FIREWORK_ROCKET) || stack.is(Items.SPYGLASS)
			|| has(path, "toy", "doll", "rattle", "kite", "marble", "puppet", "whistle")) {
			return Thing.TOYS;
		}
		if (stack.is(ItemTags.WOOL) || has(path, "ribbon", "silk", "perfume", "cloth", "lace", "scarf", "jewel", "necklace", "ring", "amulet", "brooch", "dress")) {
			return Thing.FINERY;
		}
		if (stack.has(DataComponents.TOOL) || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)
			|| stack.is(Items.SHEARS) || stack.is(Items.FISHING_ROD) || stack.is(Items.BRUSH)) {
			return Thing.TOOLS;
		}
		if (stack.has(DataComponents.FOOD)) {
			return Thing.FOOD;
		}
		return null;
	}

	private static boolean has(String path, String... words) {
		for (String w : words) {
			if (path.contains(w)) {
				return true;
			}
		}
		return false;
	}

	/** About what {@code stack} is worth, in emeralds: coin at its face, gems and gold, and anything rare. */
	static long worth(ItemStack stack) {
		long coin = Currencies.worthOf(stack);
		if (coin > 0) {
			return coin;
		}
		int n = stack.getCount();
		if (stack.is(Items.DIAMOND)) {
			return 4L * n;
		}
		if (stack.is(Items.EMERALD) || stack.is(Items.GOLD_INGOT)) {
			return n;
		}
		if (stack.is(Items.NETHERITE_INGOT)) {
			return 16L * n;
		}
		return switch (stack.getRarity()) {
			case EPIC -> 12L;
			case RARE -> 8L;
			case UNCOMMON -> 3L;
			default -> stack.isEnchanted() ? 4L : 0L;
		};
	}

	/**
	 * (MCA's Gift, {@code McaCommandMixin}) {@code player} gave {@code who} {@code stack}, and MCA moved their hearts by
	 * {@code gained}. The right kind is worth three times the hearts, and they show it; it's found out besides. A generous
	 * gift is a little light.
	 */
	public static void gifted(Villager who, ServerPlayer player, ItemStack stack, int gained) {
		Profile p = of(who);
		Thing kind = gift(stack);
		int counted = gained;
		if (p != null && kind != null && gained > 0 && (kind == p.gift0 || kind == p.gift1)) {
			counted = gained * FAVOURITE_TIMES;
			McaCompat.hearts(who, player, gained * (FAVOURITE_TIMES - 1));
			learn(player, who, p.fact(kind));
			Speech.sayTo(player.level(), who, player, Component.translatable("likes.jaymoskingdoms.favourite." + player.level().getRandom().nextInt(LINES)), SAY);
		} else if (p != null && kind != null && p.dislikes(kind)) {
			learn(player, who, p.fact(kind));
		}
		if (gained > 0 && worth(stack) > DAY_WAGE) {
			Karma.light(player, GENEROUS, "generous_gift");
		}
		FriendAsks.gave(who, player, stack);
		// (a wayfarer's birthday: it counts three times over; and a wayfarer near who hates the kind is soured on them)
		WayfarerFeasts.gifted(who, player, counted);
		WayfarerBonds.gifted(who, player, stack);
	}

	// ---- finding out ----------------------------------------------------------------------------------------------------

	/** What {@code player} has found out about {@code who} ({@link #TEMPER} .. bits). */
	public static int known(Player player, LivingEntity who) {
		Map<String, Integer> known = player.getAttached(KNOWN);
		Integer bits = known == null ? null : known.get(who.getUUID().toString());
		return bits == null ? 0 : bits;
	}

	/** {@code player} finds out {@code fact} about {@code who}: true if it was new. A soft note marks it; nothing is written. */
	public static boolean learn(ServerPlayer player, LivingEntity who, int fact) {
		if (fact == 0 || of(who) == null) {
			return false;
		}
		Map<String, Integer> known = new HashMap<>(player.getAttachedOrElse(KNOWN, Map.of()));
		String id = who.getUUID().toString();
		int was = known.getOrDefault(id, 0);
		if ((was & fact) == fact) {
			return false;
		}
		if (known.size() >= KEPT && !known.containsKey(id)) {
			// (full: one old one goes)
			known.remove(known.keySet().iterator().next());
		}
		known.put(id, was | fact);
		player.setAttached(KNOWN, known);
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.5F, 1.3F);
		return true;
	}

	/**
	 * What {@code player} knows of {@code who}, for the hail wheel's middle ({@code Hails.Offer}): the known bits (7), then
	 * the temperament (ordinal + 1, 4 bits) and each like, dislike and gift ({@link Thing} ordinal + 1, 5 bits each), only
	 * those found out; 0 for one with no likes.
	 */
	public static long packed(ServerPlayer player, LivingEntity who) {
		Profile p = of(who);
		Temperament t = Temperaments.of(who);
		if (p == null || t == null) {
			return 0L;
		}
		int k = known(player, who);
		long out = k;
		out |= (long)((k & TEMPER) != 0 ? t.ordinal() + 1 : 0) << 7;
		Thing[] things = {p.like0, p.like1, p.dislike0, p.dislike1, p.gift0, p.gift1};
		int[] bits = {LIKE0, LIKE1, DISLIKE0, DISLIKE1, GIFT0, GIFT1};
		for (int i = 0; i < things.length; i++) {
			out |= (long)((k & bits[i]) != 0 ? things[i].ordinal() + 1 : 0) << (11 + 5 * i);
		}
		return out;
	}

	/** (Client) the thing at place {@code i} (0 like, 1 like, 2 dislike, 3 dislike, 4 gift, 5 gift) of {@code packed}, or null. */
	public static @Nullable Thing unpack(long packed, int i) {
		return Thing.of((int)(packed >> (11 + 5 * i) & 31L) - 1);
	}

	/** (Client) the temperament in {@code packed}, or null when it isn't known. */
	public static @Nullable Temperament unpackTemper(long packed) {
		int t = (int)(packed >> 7 & 15L) - 1;
		return t >= 0 && t < Temperament.values().length ? Temperament.values()[t] : null;
	}

	/**
	 * The hail wheel's What do you like? ({@code Hails.Act#ASK_LIKES}): once a day each they tell you one thing you didn't
	 * know of them, and now and then a friend's word about a neighbour. Someone who can't stand you won't.
	 */
	static void ask(ServerLevel level, ServerPlayer player, Mob who) {
		Profile p = of(who);
		if (p == null) {
			return;
		}
		if (Recollections.rememberer(who) && Recollections.refuses(who, player) || who instanceof Villager v && McaCompat.isMca(v) && McaCompat.heartsOf(v, player) < 0) {
			say(level, player, who, "refuse." + level.getRandom().nextInt(LINES));
			return;
		}
		long day = Deeds.today(level.getServer());
		String key = player.getUUID() + "|" + who.getUUID();
		Long was = ASKED.get(key);
		if (was != null && was == day) {
			say(level, player, who, "again." + level.getRandom().nextInt(LINES));
			return;
		}
		ASKED.put(key, day);
		int fact = unknown(player, who, level.getRandom().nextInt(7));
		if (fact == 0) {
			say(level, player, who, "all." + level.getRandom().nextInt(LINES));
		} else {
			Speech.sayTo(level, who, player, tell(who, p, fact, level.getRandom().nextInt(LINES)), SAY);
			learn(player, who, fact);
		}
		if (level.getRandom().nextInt(GOSSIP_ODDS) == 0) {
			gossip(level, player, who);
		}
	}

	/** A fact about {@code who} that {@code player} doesn't know, starting the search at {@code from}; 0 if they know all. */
	private static int unknown(ServerPlayer player, LivingEntity who, int from) {
		int k = known(player, who);
		for (int i = 0; i < 7; i++) {
			int bit = 1 << (from + i) % 7;
			if ((k & bit) == 0) {
				return bit;
			}
		}
		return 0;
	}

	/** {@code who} tells of {@code fact} about themselves. */
	private static Component tell(LivingEntity who, Profile p, int fact, int n) {
		if (fact == TEMPER) {
			Temperament t = Temperaments.of(who);
			return Component.translatable("likes.jaymoskingdoms.tell.temper." + n,
				Component.translatable("temperament.jaymoskingdoms." + (t == null ? "cheerful" : t.key())));
		}
		Thing th = thing(p, fact);
		String how = fact == GIFT0 || fact == GIFT1 ? "gift" : fact == DISLIKE0 || fact == DISLIKE1 ? "dislike" : "like";
		return Component.translatable("likes.jaymoskingdoms.tell." + how + "." + n, Component.translatable("likes.jaymoskingdoms.thing." + th.key()));
	}

	private static Thing thing(Profile p, int fact) {
		return switch (fact) {
			case LIKE0 -> p.like0;
			case LIKE1 -> p.like1;
			case DISLIKE0 -> p.dislike0;
			case DISLIKE1 -> p.dislike1;
			case GIFT0 -> p.gift0;
			default -> p.gift1;
		};
	}

	/** {@code teller} passes on something about a neighbour {@code player} hasn't found out yet. */
	private static void gossip(ServerLevel level, ServerPlayer player, Mob teller) {
		Faction here = Theft.lawAt(level, teller.blockPosition());
		for (Mob other : level.getEntitiesOfClass(Mob.class, teller.getBoundingBox().inflate(GOSSIP_RANGE),
			m -> m != teller && m.isAlive() && !m.isBaby() && Temperaments.humanoid(m) && of(m) != null && Introductions.knows(player, m))) {
			if (here != null && Theft.lawAt(level, other.blockPosition()) != here) {
				continue;
			}
			int fact = unknown(player, other, level.getRandom().nextInt(7));
			if (fact == 0 || fact == TEMPER) {
				continue;
			}
			Profile p = of(other);
			String how = fact == GIFT0 || fact == GIFT1 ? "gift" : fact == DISLIKE0 || fact == DISLIKE1 ? "dislike" : "like";
			Speech.sayTo(level, teller, player, Component.translatable("likes.jaymoskingdoms.gossip." + how + "." + level.getRandom().nextInt(LINES),
				Introductions.called(player, other), Component.translatable("likes.jaymoskingdoms.thing." + thing(p, fact).key())), SAY);
			learn(player, other, fact);
			return;
		}
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob who, String key) {
		Speech.sayTo(level, who, player, Component.translatable("likes.jaymoskingdoms." + key), SAY);
	}
}
