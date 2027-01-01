package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import com.jaymoskingdoms.money.Money;
import org.jspecify.annotations.Nullable;

/**
 * Stolen goods are known (Andy's pick from Chest DNA, 2026-11-24). What is taken from a realm's storehouses or its
 * people's homes ({@link Theft}) or lifted from a pocket ({@link Pickpocket}) carries a {@link #STOLEN} mark naming the
 * realm. That realm's merchants know their own: put a marked thing in a trade with one and they close the deal, keep it
 * and cry thief ({@link #offered}); a guard's search finds it and it goes back to the stores ({@link #confiscate}). A fence
 * in a speakeasy cleans the marks off for a cut ({@link #clean}). Coins are never marked. Marked and unmarked things don't
 * stack together, so a thief can see which are which.
 * <p>
 * Andy (2026-12-16): "If they find something missing on you, you should get increased jailtime or even banishment, and
 * finding it on a dead enemy or npc absolves you", with his picks:
 * <ul>
 * <li><b>Found on you</b> ({@link #punish}, {@link #takenIn}): on a guard's stop-and-search, and every time you're taken in
 * or locked up. What it costs goes by what the goods are worth ({@link #score}): a little is the fine, as before; more,
 * the cells ({@link #minutes}: two minutes and one for each point, up to twenty); a big haul, a stolen masterwork or a
 * third find there gets you banished from the realm for good, until a pardon ({@link Banishments}). Each find there
 * before adds to it ({@link #FINDS}); a tyrant or a paranoid king banishes sooner, a noble or a reveller later
 * ({@link #banishAt}). A guard who takes bribes won't take one for a haul worth banishment ({@link #banishable}).</li>
 * <li><b>Cleared</b> ({@link #foundOn}): each mark also remembers, unseen, who took it and whether anyone saw
 * ({@link Mark#by}, {@link Mark#seen}). When a guard finds it on someone else, living or dead ({@link GuardSearches}), a
 * theft nobody saw is no longer theirs: the suspicion and the realm's ill will for it are dropped ({@link #clear}). A seen
 * theft stands, and goods seen slipped into someone's pockets clear nothing. Only a guard's own find counts.</li>
 * </ul>
 */
public final class StolenGoods {
	/** A fence's cut: so much a piece, and a share of what the goods are worth (milli per {@link Lockpicking#worth} point). */
	static final long FENCE_PER_PIECE = 50L, FENCE_PER_WORTH = 200L, FENCE_LEAST = 100L;
	/** A home's chest: one this near a bed, inside a realm's law. */
	static final int HOME_BED_REACH = 6;
	/** How far off (blocks) the merchant a player trades with is looked for. */
	static final double TRADER_REACH = 8.0;

	/**
	 * The realm it was taken from, and the day; who took it, and whether anyone saw (never shown: a guard who finds it on
	 * someone else clears a theft nobody saw, {@link #foundOn}).
	 */
	public record Mark(int realm, long day, Optional<UUID> by, boolean seen) {
		public static final Codec<Mark> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Mark::realm),
			Codec.LONG.optionalFieldOf("day", 0L).forGetter(Mark::day),
			UUIDUtil.CODEC.optionalFieldOf("by").forGetter(Mark::by),
			Codec.BOOL.optionalFieldOf("seen", false).forGetter(Mark::seen)
		).apply(i, Mark::new));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Mark> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Mark::realm, ByteBufCodecs.VAR_LONG, Mark::day, UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs::optional), Mark::by,
			ByteBufCodecs.BOOL, Mark::seen, Mark::new);

		public Mark(int realm, long day) {
			this(realm, day, Optional.empty(), false);
		}

		Mark seenNow() {
			return new Mark(this.realm, this.day, this.by, true);
		}
	}

	/** On a player: realm → how many times stolen goods have been found on them there. Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> FINDS = AttachmentRegistry.create(JaymosKingdoms.id("stolen_finds"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/**
	 * On a player: realm → how many thefts nobody saw it has noticed and held against them ({@link Theft}'s notice), not yet
	 * cleared by the goods turning up on someone else. Saved, kept through death.
	 */
	static final AttachmentType<Map<String, Integer>> UNSEEN = AttachmentRegistry.create(JaymosKingdoms.id("stolen_unseen"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** On the overworld: player UUID → realms that cleared them while they were away (put right when they come back). Saved. */
	static final AttachmentType<Map<String, List<Integer>>> OWED = AttachmentRegistry.create(JaymosKingdoms.id("stolen_cleared_owed"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf())));

	/** What a find is weighed by: each piece this much over what it's worth ({@link Lockpicking#worth}); each find there before, this. */
	static final float PIECE_POINTS = 0.1F, PER_FIND = 2.0F;
	/** The cells from this score; banishment from this, moved by the ruler's temper this share of its lean, never under this. */
	static final float CELLS_FROM = 1.0F, BANISH_AT = 20.0F, LEAN_SHARE = 0.4F, BANISH_LEAST = 6.0F;
	/** The cells: this many minutes and one more for each point of the score, up to this many. */
	static final int CELL_MINUTES = 2, CELL_MOST = 20;
	/** The finds there before that make the next one banishment whatever was carried (the third). */
	static final int BANISH_FINDS = 2;
	static final int LINES = 3;

	public static DataComponentType<Mark> STOLEN;
	/** Players whose trade screen changed this tick, to look over for stolen goods next tick (not inside the screen's own update). */
	private static final Map<UUID, Integer> OFFERED = new HashMap<>();

	private StolenGoods() {
	}

	static void register() {
		STOLEN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("stolen"),
			DataComponentType.<Mark>builder().persistent(Mark.CODEC).networkSynchronized(Mark.STREAM_CODEC).build());
		ServerTickEvents.END_SERVER_TICK.register(StolenGoods::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OFFERED.clear());
		// (cleared while away: put right as they come back)
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> owed(server, handler.player));
	}

	// ---- marking ----------------------------------------------------------------------------------------------------

	/** Marks {@code stack} as taken from {@code f} (not coins), by nobody known. */
	static void mark(ServerLevel level, ItemStack stack, Faction f) {
		mark(level, stack, f, null, false);
	}

	/** Marks {@code stack} as taken from {@code f} by {@code by} (not coins); {@code seen}: someone saw it taken. */
	public static void mark(ServerLevel level, ItemStack stack, Faction f, @Nullable ServerPlayer by, boolean seen) {
		if (STOLEN != null && !stack.isEmpty() && !Currencies.isMoney(stack)) {
			stack.set(STOLEN, new Mark(f.id(), level.getGameTime() / 24000L, Optional.ofNullable(by).map(ServerPlayer::getUUID), seen));
		}
	}

	/**
	 * (From {@link Theft#commit}) {@code player} was seen at a theft from {@code f}: what they took from it today, in their
	 * pack or on their cursor, is marked as seen taken, so finding it on someone else won't clear them.
	 */
	static void seenTaking(ServerPlayer player, Faction f) {
		if (STOLEN == null) {
			return;
		}
		long today = player.level().getGameTime() / 24000L;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			seenTaking(inventory.getItem(i), player.getUUID(), f.id(), today);
		}
		seenTaking(player.containerMenu.getCarried(), player.getUUID(), f.id(), today);
	}

	private static void seenTaking(ItemStack stack, UUID by, int realm, long today) {
		Mark m = stack.isEmpty() ? null : stack.get(STOLEN);
		if (m != null && !m.seen() && m.realm() == realm && m.day() == today && m.by().filter(by::equals).isPresent()) {
			stack.set(STOLEN, m.seenNow());
		}
	}

	/** {@code stack}, if stolen, marked as seen slipped into someone's pockets: finding it on them clears nothing. */
	static void seenPlanted(ItemStack stack) {
		Mark m = STOLEN == null || stack.isEmpty() ? null : stack.get(STOLEN);
		if (m != null && !m.seen()) {
			stack.set(STOLEN, m.seenNow());
		}
	}

	/**
	 * {@code n} of {@code item} that {@code player} just took from {@code f}'s chest: that many unmarked ones in their pack
	 * are split off and marked (they took them, whichever they were).
	 */
	static void markTaken(ServerPlayer player, ServerLevel level, Item item, int n, Faction f) {
		markTaken(player, level, item, n, f, false);
	}

	/** {@link #markTaken}, {@code seen} saying whether anyone saw it taken. */
	static void markTaken(ServerPlayer player, ServerLevel level, Item item, int n, Faction f, boolean seen) {
		if (n <= 0 || STOLEN == null) {
			return;
		}
		var inventory = player.getInventory();
		List<ItemStack> marked = new ArrayList<>();
		for (int i = 0; i < inventory.getContainerSize() && n > 0; i++) {
			ItemStack s = inventory.getItem(i);
			if (!s.is(item) || s.has(STOLEN) || Currencies.isMoney(s)) {
				continue;
			}
			ItemStack part = s.split(Math.min(n, s.getCount()));
			n -= part.getCount();
			mark(level, part, f, player, seen);
			marked.add(part);
		}
		for (ItemStack part : marked) {
			if (!inventory.add(part) && !part.isEmpty()) {
				player.drop(part, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		inventory.setChanged();
	}

	/** {@code stack} was taken from realm {@code realm} (or any realm, for -1). */
	static boolean stolenFrom(ItemStack stack, int realm) {
		Mark m = STOLEN == null ? null : stack.get(STOLEN);
		return m != null && (realm < 0 || m.realm() == realm);
	}

	/**
	 * {@code realm}'s people know {@code stack} for stolen: taken from them, or a stolen masterwork, which every crier has
	 * told of whatever realm lost it ({@link PaintingTheft}), or their own house's sword ({@link HouseBlades}).
	 */
	static boolean known(ItemStack stack, int realm) {
		return stolenFrom(stack, realm) || stolenFrom(stack, -1) && Artworks.masterwork(stack) || HouseBlades.stolenFrom(stack, realm);
	}

	/** {@code player} carries something taken from {@code realm} (-1: from anyone). */
	static boolean carries(ServerPlayer player, int realm) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (stolenFrom(inventory.getItem(i), realm)) {
				return true;
			}
		}
		return false;
	}

	/** A chest that is someone's at home: near a bed, where {@code f}'s law holds (Theft's opened). */
	static boolean homeChest(ServerLevel level, net.minecraft.core.BlockPos pos) {
		for (net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.betweenClosed(pos.offset(-HOME_BED_REACH, -2, -HOME_BED_REACH),
			pos.offset(HOME_BED_REACH, 2, HOME_BED_REACH))) {
			if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.BEDS)) {
				return true;
			}
		}
		return false;
	}

	// ---- found out --------------------------------------------------------------------------------------------------

	/**
	 * A guard found what {@code player} took from {@code f}: it's taken off them, cleaned, and goes back to the realm's
	 * stores (what doesn't fit is kept by the guard). How many pieces.
	 */
	static int confiscate(ServerLevel level, ServerPlayer player, Faction f) {
		var inventory = player.getInventory();
		int n = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack s = inventory.getItem(i);
			if (known(s, f.id())) {
				ItemStack back = inventory.removeItemNoUpdate(i);
				n += back.getCount();
				putBack(level.getServer(), f, back);
			}
		}
		if (n > 0) {
			inventory.setChanged();
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.stolen.confiscated", n, f.name()).withStyle(ChatFormatting.RED));
		}
		return n;
	}

	/** {@code back} (taken off a thief) is {@code f}'s again: in its stores, or a house's sword on its wall. */
	private static void putBack(MinecraftServer server, Faction f, ItemStack back) {
		if (HouseBlades.stolenFrom(back, f.id())) {
			HouseBlades.home(server, f);
			return;
		}
		back.remove(STOLEN);
		Storage.put(Factions.level(server), f, back);
	}

	// ---- found on you: what it costs ------------------------------------------------------------------------------------

	/** What {@code f}'s guards would find on someone: how many pieces, what they're worth, and whether a stolen masterwork is among them. */
	record Haul(int pieces, float worth, boolean masterwork) {
		static final Haul NONE = new Haul(0, 0.0F, false);

		boolean any() {
			return this.pieces > 0;
		}
	}

	/** What the court thinks of a find. */
	enum Verdict {
		/** Taken back, and the fine as before. */
		FINE,
		/** The cells ({@link #minutes}). */
		CELLS,
		/** Banished from the realm for good, until a pardon ({@link Banishments}). */
		BANISH
	}

	/** What {@code player} carries that {@code f}'s people know for stolen (in their pack and on their cursor). */
	static Haul haul(ServerPlayer player, Faction f) {
		List<ItemStack> goods = new ArrayList<>();
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (known(inventory.getItem(i), f.id())) {
				goods.add(inventory.getItem(i));
			}
		}
		if (known(player.containerMenu.getCarried(), f.id())) {
			goods.add(player.containerMenu.getCarried());
		}
		return haul(goods);
	}

	static Haul haul(List<ItemStack> goods) {
		int pieces = 0;
		boolean masterwork = false;
		for (ItemStack s : goods) {
			pieces += s.getCount();
			masterwork |= Artworks.masterwork(s) || HouseBlades.house(s) >= 0;
		}
		return pieces == 0 ? Haul.NONE : new Haul(pieces, Lockpicking.worth(goods), masterwork);
	}

	/** How many times stolen goods have been found on {@code player} in {@code f} before. */
	static int finds(ServerPlayer player, Faction f) {
		return player.getAttachedOrElse(FINDS, Map.of()).getOrDefault(Integer.toString(f.id()), 0);
	}

	private static void found(ServerPlayer player, Faction f) {
		Map<String, Integer> finds = new HashMap<>(player.getAttachedOrElse(FINDS, Map.of()));
		finds.merge(Integer.toString(f.id()), 1, Integer::sum);
		player.setAttached(FINDS, Map.copyOf(finds));
	}

	/** A find weighed: what the goods are worth, a little for each piece, and more for each find there before. */
	static float score(Haul haul, int before) {
		return haul.worth() + haul.pieces() * PIECE_POINTS + before * PER_FIND;
	}

	/** The cells for a find of {@code score}: two minutes and one more a point, up to twenty. */
	static int minutes(float score) {
		return Math.min(CELL_MOST, CELL_MINUTES + (int) Math.floor(score));
	}

	/** The score from which {@code f} banishes: sooner under a tyrant or a paranoid king, later under a noble or a reveller. */
	static float banishAt(MinecraftServer server, Faction f) {
		boolean noble = NobleTyrants.law(server, f) != null;
		Tempers.Temper temper = noble ? Tempers.Temper.NOBLE_TYRANT : Tempers.of(f);
		int lean = Arrests.TEMPER_LEAN[temper == null ? Arrests.TEMPER_LEAN.length - 1 : temper.ordinal()];
		return Math.max(BANISH_LEAST, BANISH_AT - lean * LEAN_SHARE);
	}

	static Verdict verdict(MinecraftServer server, Faction f, Haul haul, int before) {
		float score = score(haul, before);
		if (haul.masterwork() || before >= BANISH_FINDS || score >= banishAt(server, f)) {
			return Verdict.BANISH;
		}
		return score >= CELLS_FROM ? Verdict.CELLS : Verdict.FINE;
	}

	/** Whether what {@code player} carries would get them banished from {@code f} if a guard found it (no bribe covers that). */
	static boolean banishable(ServerLevel level, ServerPlayer player, Faction f) {
		Haul haul = haul(player, f);
		return haul.any() && verdict(level.getServer(), f, haul, finds(player, f)) == Verdict.BANISH;
	}

	/** Whether what {@code player} carries would put them in {@code f}'s cells, or worse, if found. */
	static boolean jails(ServerLevel level, ServerPlayer player, Faction f) {
		Haul haul = haul(player, f);
		return haul.any() && verdict(level.getServer(), f, haul, finds(player, f)) != Verdict.FINE;
	}

	/**
	 * (From a guard's stop-and-search, {@link Approaches}) {@code guard} found {@code haul} on {@code player}, already taken
	 * back: it's on their record, and past a fine they're walked to the cells or banished. True if it went past a fine (the
	 * caller fines them otherwise).
	 */
	static boolean punish(ServerLevel level, ServerPlayer player, Faction f, LivingEntity guard, Haul haul) {
		if (!haul.any()) {
			return false;
		}
		int before = finds(player, f);
		found(player, f);
		Verdict v = verdict(level.getServer(), f, haul, before);
		RandomSource random = level.getRandom();
		if (v == Verdict.FINE) {
			return false;
		}
		// (Andy's pick h1, 2026-12-17) past a fine, held for a hearing: the goods are their own evidence, and the court's
		// sentence goes by their worth (Hearings)
		Speech.say(level, guard, Component.translatable("stolen.jaymoskingdoms.verdict.cells." + random.nextInt(LINES)), Speech.RED, 24.0);
		note(player, f, v, score(haul, before));
		Hearings.takeIn(level, player, f, guard instanceof PathfinderMob mob ? mob : null, null, false);
		return true;
	}

	/** Stolen goods found on {@code player} go on {@code f}'s charge sheet, worth what the haul was ({@link Hearings}). */
	private static void note(ServerPlayer player, Faction f, Verdict v, float score) {
		int weight = v == Verdict.BANISH ? Hearings.BANISH_FROM : Math.max(Hearings.MEDIUM, Math.min(Hearings.BANISH_FROM - 1, (int) Math.ceil(score)));
		Hearings.note(player, f, "stolen_goods", weight, List.of(), true);
	}

	/**
	 * (From {@link Busts} and {@link HeldBack}, as {@code player} is taken in or locked up in {@code f}) their pack is gone
	 * through: what carries the realm's mark goes back, it's on their record, and by its worth they sit longer in the cells
	 * (or, not in them, are put there) or are banished once they're out.
	 */
	static void takenIn(ServerLevel level, ServerPlayer player, Faction f, @Nullable LivingEntity guard) {
		Haul haul = haul(player, f);
		if (!haul.any()) {
			return;
		}
		confiscate(level, player, f);
		int before = finds(player, f);
		found(player, f);
		Verdict v = verdict(level.getServer(), f, haul, before);
		if (Hearings.taking(player)) {
			// (being taken in for a hearing: what's found is one more charge, heard with the rest)
			note(player, f, v, score(haul, before));
			return;
		}
		if (v == Verdict.CELLS) {
			int minutes = minutes(score(haul, before));
			if (Busts.jailed(player)) {
				Busts.longer(player, minutes * 1200L);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.stolen.longer", minutes).withStyle(ChatFormatting.RED));
			} else {
				Busts.lockUp(level, player, f, level.getGameTime() + minutes * 1200L, Post.nameOf(player));
			}
		} else if (v == Verdict.BANISH) {
			Banishments.banish(level, player, f, guard);
		}
	}

	// ---- found on someone else: cleared ------------------------------------------------------------------------------

	/**
	 * (From {@link GuardSearches}) {@code f}'s guard found {@code goods} (as they were, marks and all) on {@code where},
	 * someone else, living or dead: each who took a piece of them unseen is cleared of that theft, and the town talks of
	 * where it turned up.
	 */
	static void foundOn(ServerLevel level, Faction f, List<ItemStack> goods, Component where) {
		Set<UUID> thieves = new HashSet<>();
		for (ItemStack s : goods) {
			Mark m = STOLEN == null ? null : s.get(STOLEN);
			if (m != null && m.realm() == f.id() && !m.seen()) {
				m.by().ifPresent(thieves::add);
			}
		}
		MinecraftServer server = level.getServer();
		for (UUID id : thieves) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) {
				clear(player, f);
			} else {
				Map<String, List<Integer>> owed = new HashMap<>(server.overworld().getAttachedOrElse(OWED, Map.of()));
				List<Integer> realms = new ArrayList<>(owed.getOrDefault(id.toString(), List.of()));
				realms.add(f.id());
				owed.put(id.toString(), List.copyOf(realms));
				server.overworld().setAttached(OWED, Map.copyOf(owed));
			}
		}
		RandomSource random = level.getRandom();
		Overheard.gossip(server, f.id(), List.of(
			Component.translatable("talk.jaymoskingdoms.crime_gossip.found." + random.nextInt(Theft.GOSSIP_LINES), where),
			Component.translatable("talk.jaymoskingdoms.crime_gossip.found.reply." + random.nextInt(Theft.GOSSIP_LINES), where)));
	}

	/**
	 * {@code player} is cleared of one theft from {@code f} that nobody saw: one not yet noticed is never noticed now, or
	 * one noticed and held against them gives back the ill will it cost, and the town's suspicion of them is dropped
	 * (unless they're hunted there for something seen).
	 */
	static void clear(ServerPlayer player, Faction f) {
		boolean pending = Theft.forgetNotice(player.getUUID(), f.id());
		boolean held = false;
		if (!pending) {
			Map<String, Integer> unseen = new HashMap<>(player.getAttachedOrElse(UNSEEN, Map.of()));
			String key = Integer.toString(f.id());
			int n = unseen.getOrDefault(key, 0);
			if (n > 0) {
				held = true;
				if (n == 1) {
					unseen.remove(key);
				} else {
					unseen.put(key, n - 1);
				}
				player.setAttached(UNSEEN, Map.copyOf(unseen));
				Reputation.change(player, f, -Theft.REP_UNSEEN);
			}
		}
		if ((pending || held) && !Theft.wanted(player, f.id())) {
			Approaches.clearSuspicion(player, f.id());
		}
	}

	/** (From {@link Theft}) {@code f} noticed a theft of {@code player}'s nobody saw, and holds it against them. */
	static void noticed(ServerPlayer player, Faction f) {
		Map<String, Integer> unseen = new HashMap<>(player.getAttachedOrElse(UNSEEN, Map.of()));
		unseen.merge(Integer.toString(f.id()), 1, Integer::sum);
		player.setAttached(UNSEEN, Map.copyOf(unseen));
	}

	/** {@code player} is back: realms that cleared them while they were away do it now. */
	private static void owed(MinecraftServer server, ServerPlayer player) {
		Map<String, List<Integer>> owed = server.overworld().getAttachedOrElse(OWED, Map.of());
		List<Integer> realms = owed.get(player.getUUID().toString());
		if (realms == null) {
			return;
		}
		Map<String, List<Integer>> rest = new HashMap<>(owed);
		rest.remove(player.getUUID().toString());
		server.overworld().setAttached(OWED, Map.copyOf(rest));
		for (int id : realms) {
			Faction f = Factions.get(server, id);
			if (f != null) {
				clear(player, f);
			}
		}
	}

	/**
	 * (From {@link GuardSearches}) Of {@code taken} (already off whoever carried it), what {@code f}'s people know for
	 * stolen is cleaned and put back in the realm's stores; returned as it was found (marks and all), for {@link #foundOn}.
	 */
	static List<ItemStack> takeBack(ServerLevel level, Faction f, List<ItemStack> taken) {
		List<ItemStack> found = new ArrayList<>();
		for (ItemStack s : taken) {
			if (known(s, f.id())) {
				found.add(s.copy());
				ItemStack back = s.copy();
				putBack(level.getServer(), f, back);
			}
		}
		return found;
	}

	/** MerchantContainer.updateSellItem: {@code player}'s trade changed; looked at next tick. */
	public static void offered(ServerPlayer player) {
		OFFERED.put(player.getUUID(), player.containerMenu.containerId);
	}

	private static void tick(MinecraftServer server) {
		if (OFFERED.isEmpty()) {
			return;
		}
		Map<UUID, Integer> now = new HashMap<>(OFFERED);
		OFFERED.clear();
		for (var e : now.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player != null && player.containerMenu instanceof MerchantMenu menu && menu.containerId == e.getValue()) {
				recognise(player, menu);
			}
		}
	}

	/**
	 * Something marked lies in {@code player}'s trade with a merchant of the realm it was taken from: the merchant knows
	 * it. The deal is off, they keep it for the stores, and they cry thief.
	 */
	private static void recognise(ServerPlayer player, MerchantMenu menu) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Villager merchant = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TRADER_REACH), v -> v.getTradingPlayer() == player)
			.stream().findFirst().orElse(null);
		if (merchant == null) {
			return;
		}
		Faction f = Theft.lawAt(level, merchant.blockPosition());
		if (f == null) {
			return;
		}
		boolean found = false;
		for (int slot = 0; slot < 2; slot++) {
			ItemStack s = menu.getSlot(slot).getItem();
			if (known(s, f.id())) {
				ItemStack back = menu.getSlot(slot).remove(s.getCount());
				putBack(level.getServer(), f, back);
				found = true;
			}
		}
		if (!found) {
			return;
		}
		player.closeContainer();
		Speech.say(level, merchant, Component.translatable("message.jaymoskingdoms.stolen.known." + level.getRandom().nextInt(3)), Speech.RED, 16.0);
		level.playSound(null, merchant.getX(), merchant.getY(), merchant.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
		List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
		if (!seen.contains(merchant)) {
			seen.add(merchant);
		}
		Theft.commit(player, level, f, Theft.Crime.TAKE, null, true, seen);
	}

	// ---- the fence --------------------------------------------------------------------------------------------------

	/** What the fence asks to clean everything marked {@code player} carries (milli), or 0 if they carry nothing marked. */
	static long cut(ServerPlayer player) {
		List<ItemStack> goods = new ArrayList<>();
		long pieces = 0;
		// (a work of art is cleaned for a share of what a noble would pay for it: Artworks#cleanCut)
		long works = 0L;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack s = inventory.getItem(i);
			Artworks.Work work = Artworks.work(s);
			if (work != null && stolenFrom(s, -1) && player.level().getServer() != null) {
				works += Artworks.cleanCut(player.level().getServer(), work) * s.getCount();
				continue;
			}
			if (stolenFrom(s, -1)) {
				goods.add(s);
				pieces += s.getCount();
			}
		}
		if (pieces == 0) {
			return works;
		}
		return works + Math.max(FENCE_LEAST, pieces * FENCE_PER_PIECE + (long)(Lockpicking.worth(goods) * FENCE_PER_WORTH));
	}

	/** The fence's Clean the Goods button: for their cut, the marks come off. What they say. */
	static @Nullable Component clean(ServerPlayer player, LivingEntity fence) {
		long cut = cut(player);
		if (cut <= 0L) {
			return null;
		}
		if (!Money.charge(player, cut)) {
			return Component.translatable("message.jaymoskingdoms.stolen.fence.short", Money.text(player, cut));
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack s = inventory.getItem(i);
			if (stolenFrom(s, -1)) {
				s.remove(STOLEN);
			}
		}
		inventory.setChanged();
		fence.level().playSound(null, fence.getX(), fence.getY(), fence.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 0.9F);
		return Component.translatable("message.jaymoskingdoms.stolen.fence.done", Money.textPaid(player, cut));
	}
}
