package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A home for marriage and the spouse's allowance (Andy's pick E9, questions q65 and q66).
 * <p>
 * <b>A home.</b> A player has a home if they own or rent a house ({@link Landlord}), hold a homestead
 * ({@link Homesteads}), were given a house by a town ({@link GiftHouses}), hold a forged deed to one
 * ({@link ForgedPapers#householder}), or have claimed one: sleeping in a bed that is roofed, has a door within
 * {@link #DOOR} blocks, and is in no house that is someone else's ({@link #CLAIM}). MCA's rings
 * ({@link com.jaymoskingdoms.mixin.mca.McaMarriageHomeMixin}) are turned down without a home: the villager says so
 * ({@link #refusesProposal}).
 * <p>
 * <b>The allowance.</b> Sneaking with an empty hand on a lectern inside your home opens the ledger ({@link #ledger}): the
 * spouse (or, if they are not by, kin who are) asks how many coins a week you set aside, {@link #SUMS}; with nobody by, each
 * use turns to the next sum. A coin is {@link Money#UNIT} (an emerald's worth). Once a week ({@link #WEEK} days, from the
 * first time they are seen married) the allowance is taken from you ({@link Money#chargeUpTo}; a week that came due while you
 * were away is settled when you are next on, at most {@link #MOST_WEEKS} weeks' worth). The spouse is unhappy for a week in
 * which the allowance is under what they want ({@link #want}: their temper's sum, up to twice that by your standing where
 * you live), or short of what was set, or in which you were not within {@link #NEAR} blocks of your home for
 * {@link #AWAY} days. They say so ({@link #WARNINGS} times, with a good week between clearing them); one more unhappy week
 * and they leave for kin with the children ({@link #leave}), the marriage ended as MCA's divorce papers end it.
 */
public final class Household {
	// ---- tuning ----------------------------------------------------------------------------------------------------
	/** A door this near the bed (blocks) makes a room a house. */
	static final int DOOR = 8;
	/** How far (blocks) the lectern may be from the claimed bed, sideways and up or down, to be in a claimed home. */
	static final int ROOM = 12, ROOM_HEIGHT = 6;
	/** The sums a ledger offers (coins a week). */
	static final int[] SUMS = {0, 2, 5, 10, 20};
	/** What a spouse of each temper wants a week (coins), by default; up to double that by your standing. */
	static final int WANT_HIGH = 8, WANT_MID = 6, WANT_BASE = 4, WANT_LOW = 2;
	/** Days between settlements; the most weeks' worth taken at once; days away from home that make them unhappy. */
	static final int WEEK = 7, MOST_WEEKS = 4, AWAY = 5;
	/** How near (blocks) your home you must be to be at home. */
	static final int NEAR = 48;
	/** Unhappy weeks they put up with warning you; the next one is the last. */
	static final int WARNINGS = 2;
	/** Nights slept beside the spouse in a week ({@link SharedBeds}) that forgive one reason they had to be unhappy with it. */
	static final int FORGIVING_NIGHTS = 2;
	/** A speech bubble is shown when the player is this near (blocks). */
	static final double HEARD = 16.0;
	/** Ticks between looks. */
	static final int EVERY = 200;
	/** How near (blocks) a player must be for a leaving family to be seen, and how far one can see them; ticks between looks at a family on the road, and the most ticks they walk before they are let be. */
	static final double SEEN = 48.0, SIGHT = 128.0;
	static final int WALK_EVERY = 40, WALK_MOST = 20 * 60 * 5;
	/** How far (blocks) a leaving family is sent along the way each time. */
	static final int LEG = 32;
	/** How near (blocks) a villager's home bed can be to count as taken, looking for the villagers who keep it. */
	static final int KEPT = 64;

	/** A leaving family member on the road, to be moved to where they are going once no player is near: who, where (dimension, near, bed), and the tick they stop being waited for. */
	record Going(UUID id, ResourceKey<Level> dimension, BlockPos near, @Nullable BlockPos bed, long until) {
	}

	/** Those who have left and are still being seen; cleared when the server stops. */
	private static final List<Going> ROAD = new ArrayList<>();

	// ---- what's kept -----------------------------------------------------------------------------------------------

	/**
	 * A player's allowance: coins a week, the day it is next taken, warnings given, the last day they were home, whether the
	 * player has set the sum themselves ({@code chosen}; until then it is whatever the spouse wants), how many days they were
	 * online and away from home running ({@code away}), and the last day counted ({@code seen}). Saved.
	 */
	record Ledger(int coins, long due, int warnings, long home, boolean chosen, int away, long seen, int nights) {
		Ledger(int coins, long due, int warnings, long home, boolean chosen, int away, long seen) {
			this(coins, due, warnings, home, chosen, away, seen, 0);
		}

		static final Codec<Ledger> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("coins").forGetter(Ledger::coins),
			Codec.LONG.fieldOf("due").forGetter(Ledger::due),
			Codec.INT.optionalFieldOf("warnings", 0).forGetter(Ledger::warnings),
			Codec.LONG.optionalFieldOf("home", 0L).forGetter(Ledger::home),
			Codec.BOOL.optionalFieldOf("chosen", false).forGetter(Ledger::chosen),
			Codec.INT.optionalFieldOf("away", 0).forGetter(Ledger::away),
			Codec.LONG.optionalFieldOf("seen", 0L).forGetter(Ledger::seen),
			Codec.INT.optionalFieldOf("nights", 0).forGetter(Ledger::nights)).apply(i, Ledger::new));

		/** The sum the player set: it stays as set, whatever the spouse comes to want. */
		Ledger coins(int to) {
			return new Ledger(to, this.due, this.warnings, this.home, true, this.away, this.seen, this.nights);
		}

		/** The coins a week in force: the player's own, or until they set one, what the spouse wants ({@code want}). */
		int sum(int want) {
			return this.chosen ? this.coins : Math.max(this.coins, want);
		}

		/** Settled: next due on {@code next}, {@code warned} warnings; the week's nights together start again. */
		Ledger due(long next, int warned) {
			return new Ledger(this.coins, next, warned, this.home, this.chosen, this.away, this.seen, 0);
		}

		/** One more night slept beside the spouse this week ({@link SharedBeds}). */
		Ledger night() {
			return new Ledger(this.coins, this.due, this.warnings, this.home, this.chosen, this.away, this.seen, this.nights + 1);
		}

		Ledger days(long home, int away, long seen) {
			return new Ledger(this.coins, this.due, this.warnings, home, this.chosen, away, seen, this.nights);
		}
	}

	/** The bed a player has claimed as their own home by sleeping in it. */
	static final AttachmentType<BlockPos> CLAIM = AttachmentRegistry.create(JaymosKingdoms.id("home_claim"),
		builder -> builder.persistent(BlockPos.CODEC).copyOnDeath());

	/** The player's allowance to their spouse. */
	static final AttachmentType<Ledger> LEDGER = AttachmentRegistry.create(JaymosKingdoms.id("allowance"),
		builder -> builder.persistent(Ledger.CODEC));

	private Household() {
	}

	static void register() {
		EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
				claim(level, player, pos);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && level instanceof ServerLevel server && player.isShiftKeyDown()
				&& player.getMainHandItem().isEmpty() && level.getBlockState(hit.getBlockPos()).is(Blocks.LECTERN) && spouseId(server.getServer(), sp) != null
				&& inHome(sp, server, hit.getBlockPos())) {
				ledger(server, sp);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(Household::tick);
		// (one who logs in at home is home: a day offline is not a day away)
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			Ledger l = player.getAttached(LEDGER);
			if (l != null && atHome(player)) {
				long today = Deeds.today(server);
				player.setAttached(LEDGER, l.days(today, 0, today));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ROAD.clear());
	}

	// ---- a home ----------------------------------------------------------------------------------------------------

	/** Whether {@code player} has a home to bring a spouse to. */
	public static boolean hasHome(ServerPlayer player) {
		return homeSpot(player) != null;
	}

	/** Somewhere in {@code player}'s home (their house, claimed bed, homestead, gift house, or the seat of a town whose deed they hold), or null. */
	public static @Nullable BlockPos homeSpot(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		BlockPos owned = Landlord.homeOf(player);
		if (owned != null) {
			return owned;
		}
		BlockPos claimed = claimed(player);
		if (claimed != null) {
			return claimed;
		}
		BlockPos tent = Homesteads.of(Factions.level(server), player.getUUID());
		if (tent != null) {
			return tent;
		}
		for (Faction f : Factions.all(server)) {
			GiftHouses.Gift gift = GiftHouses.of(server, player.getUUID(), f.id());
			if (gift != null && gift.stage() == GiftHouses.BUILT) {
				return gift.house();
			}
			if (ForgedPapers.householder(player, f)) {
				return f.seat();
			}
		}
		return null;
	}

	/** The bed {@code player} claimed, if it is still there. */
	private static @Nullable BlockPos claimed(ServerPlayer player) {
		BlockPos bed = player.getAttached(CLAIM);
		if (bed == null) {
			return null;
		}
		ServerLevel level = player.level().getServer().overworld();
		return !Loaded.made(level, bed) || level.getBlockState(bed).is(BlockTags.BEDS) ? bed : null;
	}

	/** {@code pos} is inside {@code player}'s home (for where a ledger may be kept). */
	static boolean inHome(ServerPlayer player, ServerLevel level, BlockPos pos) {
		BoundingBox box = Landlord.homeBox(player);
		if (box != null && box.isInside(pos) || Landlord.ownsOrRents(player, pos) || Homesteads.owns(player, level, pos)) {
			return true;
		}
		if (level != level.getServer().overworld()) {
			return false;
		}
		BlockPos bed = claimed(player);
		if (bed != null && roomAround(bed, pos)) {
			return true;
		}
		for (Faction f : Factions.all(level.getServer())) {
			GiftHouses.Gift gift = GiftHouses.of(level.getServer(), player.getUUID(), f.id());
			if (gift != null && gift.stage() == GiftHouses.BUILT && roomAround(gift.house(), pos)) {
				return true;
			}
		}
		return false;
	}

	private static boolean roomAround(BlockPos centre, BlockPos pos) {
		return Math.abs(pos.getX() - centre.getX()) <= ROOM && Math.abs(pos.getZ() - centre.getZ()) <= ROOM && Math.abs(pos.getY() - centre.getY()) <= ROOM_HEIGHT;
	}

	/** Sleeping in {@code bed} claims it as {@code player}'s home if it is a room of their own; they are told the first time. */
	private static void claim(ServerLevel level, ServerPlayer player, BlockPos bed) {
		if (level != level.getServer().overworld() || bed.equals(player.getAttached(CLAIM)) || !level.getBlockState(bed).is(BlockTags.BEDS)
			|| level.canSeeSky(bed.above()) || !doorNear(level, bed) || Landlord.heldByOther(player, bed) || villagersBed(level, bed)) {
			return;
		}
		UUID other = Homesteads.ownerAt(level, bed);
		if (other != null && !other.equals(player.getUUID())) {
			return;
		}
		boolean first = player.getAttached(CLAIM) == null;
		player.setAttached(CLAIM, bed.immutable());
		if (first) {
			player.sendOverlayMessage(Component.translatable("household.jaymoskingdoms.claimed").withStyle(ChatFormatting.GOLD));
		}
	}

	/**
	 * {@code bed} is a villager's home: an occupied home point of interest at it (either half), or the home of a villager
	 * about ({@link McaCompat#home}). A bed whose points cannot be read yet is taken as theirs, to be claimed another night.
	 */
	private static boolean villagersBed(ServerLevel level, BlockPos bed) {
		if (!Loaded.poiReady(level, bed, 2)) {
			return true;
		}
		if (level.getPoiManager().getInSquare(h -> h.is(PoiTypes.HOME), bed, 1, PoiManager.Occupancy.IS_OCCUPIED).anyMatch(r -> r.getPos().distManhattan(bed) <= 1)) {
			return true;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(bed).inflate(KEPT), Villager::isAlive)) {
			GlobalPos home = McaCompat.home(v).orElse(null);
			if (home != null && home.dimension() == level.dimension() && home.pos().distManhattan(bed) <= 1) {
				return true;
			}
		}
		return false;
	}

	private static boolean doorNear(ServerLevel level, BlockPos bed) {
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-DOOR, -3, -DOOR), bed.offset(DOOR, 3, DOOR))) {
			if (level.getBlockState(p).is(BlockTags.DOORS)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A ring of MCA's would be taken ({@code villager} would say yes): if {@code player} has no home, the villager says so
	 * aloud instead and true is returned (the proposal is turned down).
	 */
	public static boolean refusesProposal(ServerPlayer player, LivingEntity villager) {
		if (hasHome(player) || !(villager.level() instanceof ServerLevel level)) {
			return false;
		}
		Speech.say(level, villager, Component.translatable("household.jaymoskingdoms.no_home." + level.getRandom().nextInt(3)), Speech.YELLOW, HEARD);
		player.sendOverlayMessage(Component.translatable("household.jaymoskingdoms.no_home_hint").withStyle(ChatFormatting.GRAY));
		return true;
	}

	// ---- who they are ----------------------------------------------------------------------------------------------

	private static @Nullable Entity find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity e = level.getEntity(id);
			if (e != null) {
				return e;
			}
		}
		return null;
	}

	/** The id of the villager {@code player} is married to; null if single, or married to another player (online or not). */
	private static @Nullable UUID spouseId(MinecraftServer server, ServerPlayer player) {
		UUID id = McaCompat.spouse(player);
		return id == null || !McaCompat.LOADED || !HouseholdMca.marriedToVillager(player) || server.getPlayerList().getPlayer(id) != null ? null : id;
	}

	private static @Nullable Villager spouse(MinecraftServer server, UUID id) {
		return find(server, id) instanceof Villager v && v.isAlive() ? v : null;
	}

	/** What {@code spouse} (null: not by) wants a week from {@code player}, in coins. */
	static int want(ServerPlayer player, @Nullable Villager spouse) {
		Temperament t = spouse == null ? null : Temperaments.of(spouse);
		int base = t == null ? WANT_BASE : switch (t) {
			case GREEDY, PROUD -> WANT_HIGH;
			case SPITEFUL, HOTHEADED, SUSPICIOUS -> WANT_MID;
			case KINDHEARTED, DEVOUT -> WANT_LOW;
			default -> WANT_BASE;
		};
		BlockPos at = homeSpot(player);
		Faction f = Factions.near(player.level().getServer(), at == null ? player.blockPosition() : at, 160.0);
		int rep = f == null ? 0 : Math.max(0, Reputation.get(player, f.id()));
		return Math.round(base * (1.0F + (float)rep / Reputation.MAX));
	}

	// ---- the ledger ------------------------------------------------------------------------------------------------

	/** {@code player} spent the night beside their spouse ({@link SharedBeds}): counted toward this week's settling. */
	static void sharedNight(ServerPlayer player) {
		Ledger l = player.getAttached(LEDGER);
		if (l != null) {
			player.setAttached(LEDGER, l.night());
		}
	}

	/** The ledger of {@code player}, or a new one: it starts at what the spouse wants ({@code want}), first due a week on, so a marriage is not punished from its first day. */
	private static Ledger ledgerOf(ServerPlayer player, long today, int want) {
		Ledger l = player.getAttached(LEDGER);
		return l != null ? l : new Ledger(want, today + WEEK, 0, today, false, 0, today);
	}

	/** {@code player} is within {@link #NEAR} blocks of their home, in the overworld, or of a husband or wife who lives on Solmere. */
	static boolean atHome(ServerPlayer player) {
		UUID id = McaCompat.spouse(player);
		if (id != null && player.level().getEntity(id) instanceof Entity e && SolmeriKin.solmeri(e) && e.distanceTo(player) <= NEAR) {
			return true;
		}
		BlockPos home = homeSpot(player);
		return home != null && player.level().dimension() == Level.OVERWORLD && player.blockPosition().distSqr(home) <= (double)NEAR * NEAR;
	}

	/** {@code player} sneaks on a lectern in their home. */
	private static void ledger(ServerLevel level, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		UUID id = spouseId(server, player);
		if (id == null) {
			player.sendOverlayMessage(Component.translatable("household.jaymoskingdoms.ledger.single").withStyle(ChatFormatting.GRAY));
			return;
		}
		long today = Deeds.today(server);
		Villager spouse = spouse(server, id);
		Ledger l = ledgerOf(player, today, want(player, spouse));
		player.setAttached(LEDGER, l);
		int now = l.sum(want(player, spouse));
		Villager speaker = spouse != null && spouse.distanceTo(player) <= Menus.REACH ? spouse : null;
		if (speaker == null) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(Menus.REACH - 1.0), v -> v.isAlive() && McaCompat.family(v, player))) {
				speaker = v;
				break;
			}
		}
		if (speaker == null) {
			// (nobody by to ask: each use turns to the next sum)
			int next = 0;
			for (int i = 0; i < SUMS.length; i++) {
				if (SUMS[i] == now) {
					next = SUMS[(i + 1) % SUMS.length];
				}
			}
			set(player, next);
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (int sum : SUMS) {
			Component label = sum == 0 ? Component.translatable("household.jaymoskingdoms.ledger.none") : Component.translatable("household.jaymoskingdoms.ledger.sum", sum);
			choices.add(Menus.Choice.of(sum == now ? label.copy().append(Component.translatable("household.jaymoskingdoms.ledger.now")) : label, p -> set(p, sum)));
		}
		Component words = speaker == spouse
			? Component.translatable("household.jaymoskingdoms.ledger.ask", want(player, spouse), now)
			: Component.translatable("household.jaymoskingdoms.ledger.ask_kin", now);
		Menus.ask(player, speaker, words, choices);
	}

	private static void set(ServerPlayer player, int coins) {
		MinecraftServer server = player.level().getServer();
		UUID id = spouseId(server, player);
		Ledger l = ledgerOf(player, Deeds.today(server), want(player, id == null ? null : spouse(server, id)));
		player.setAttached(LEDGER, l.coins(coins));
		player.sendOverlayMessage(coins == 0 ? Component.translatable("household.jaymoskingdoms.ledger.set_none").withStyle(ChatFormatting.GRAY)
			: Component.translatable("household.jaymoskingdoms.ledger.set", coins).withStyle(ChatFormatting.GOLD));
	}

	// ---- the weeks -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!ROAD.isEmpty() && server.getTickCount() % WALK_EVERY == 0) {
			walk(server);
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long today = Deeds.today(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isSpectator()) {
				round(server, player, today);
			}
		}
	}

	private static void round(MinecraftServer server, ServerPlayer player, long today) {
		UUID id = spouseId(server, player);
		Ledger l = player.getAttached(LEDGER);
		if (id == null) {
			if (l != null) {
				player.removeAttached(LEDGER);
			}
			return;
		}
		Villager spouse = spouse(server, id);
		int want = want(player, spouse);
		if (l == null) {
			player.setAttached(LEDGER, ledgerOf(player, today, want));
			player.sendOverlayMessage(Component.translatable("household.jaymoskingdoms.ledger.start").withStyle(ChatFormatting.GOLD));
			return;
		}
		// (days online and away: a day offline is not counted; a day is away once it has ended without them home)
		if (atHome(player)) {
			if (l.home() != today || l.away() != 0 || l.seen() != today) {
				l = l.days(today, 0, today);
				player.setAttached(LEDGER, l);
			}
		} else if (l.seen() != today) {
			int away = l.seen() != 0L && l.home() < l.seen() ? l.away() + 1 : 0;
			l = l.days(l.home(), away, today);
			player.setAttached(LEDGER, l);
		}
		if (l.warnings() > WARNINGS) {
			// (they are leaving, but were not about to go)
			if (spouse != null) {
				leave(server, player, spouse);
			}
			return;
		}
		if (today < l.due()) {
			return;
		}
		long passed = (today - l.due()) / WEEK + 1;
		long weeks = Math.min(MOST_WEEKS, passed);
		long next = l.due() + passed * WEEK;
		int coins = l.sum(want);
		long owed = (long)coins * Money.UNIT * weeks;
		long paid = Money.chargeUpTo(player, owed);
		boolean away = l.away() >= AWAY;
		boolean unpaid = paid < owed;
		boolean short_ = coins < want;
		if (l.nights() >= FORGIVING_NIGHTS && (away ? 1 : 0) + (unpaid ? 1 : 0) + (short_ ? 1 : 0) == 1) {
			// (Andy's pick: a week with two or more nights side by side forgives one unhappy reason)
			away = unpaid = short_ = false;
		}
		if (!away && !unpaid && !short_) {
			player.setAttached(LEDGER, l.due(next, 0));
			if (spouse != null) {
				McaCompat.cheer(spouse, 2);
			}
			return;
		}
		String why = away ? "away" : unpaid ? "pay" : "want";
		if (l.warnings() >= WARNINGS) {
			player.setAttached(LEDGER, l.due(next, WARNINGS + 1));
			if (spouse != null) {
				leave(server, player, spouse);
			}
			return;
		}
		player.setAttached(LEDGER, l.due(next, l.warnings() + 1));
		player.sendOverlayMessage(Component.translatable("household.jaymoskingdoms.warn." + why, want).withStyle(ChatFormatting.YELLOW));
		if (spouse != null && spouse.level() instanceof ServerLevel level && spouse.distanceTo(player) <= HEARD) {
			Speech.say(level, spouse, Component.translatable("household.jaymoskingdoms.warn_say." + why + "." + level.getRandom().nextInt(2), want), Speech.YELLOW, HEARD);
		}
	}

	// ---- leaving ---------------------------------------------------------------------------------------------------

	/**
	 * {@code spouse} leaves {@code player} for kin, taking their children who are not yet grown: the marriage ends (as MCA's
	 * divorce papers end it), and they go to a relative's home (a parent's or a brother's or sister's, if one is about), else
	 * to another town's seat, else only give up their bed. Nobody vanishes in view: those a player is near or can see walk
	 * away ({@link #walk}) and are moved only once none does; and nobody is moved into land not made yet or into another
	 * dimension, they only give up their bed.
	 */
	private static void leave(MinecraftServer server, ServerPlayer player, Villager spouse) {
		List<Villager> going = new ArrayList<>();
		going.add(spouse);
		Villager kin = null;
		for (String[] rel : McaCompat.family(spouse)) {
			boolean child = rel[2].startsWith("child");
			if (!child && !rel[2].startsWith("parent") && !rel[2].startsWith("sibling")) {
				continue;
			}
			if (find(server, UUID.fromString(rel[0])) instanceof Villager v && v.isAlive() && v != spouse) {
				if (child) {
					// (the children not yet grown, never a grown or married one)
					if (v.isBaby() || !McaCompat.teenOrOlder(v)) {
						going.add(v);
					}
				} else if (kin == null || McaCompat.home(kin).isEmpty() && McaCompat.home(v).isPresent()) {
					kin = v;
				}
			}
		}
		ServerLevel from = (ServerLevel)spouse.level();
		if (spouse.distanceTo(player) <= HEARD) {
			Speech.say(from, spouse, Component.translatable("household.jaymoskingdoms.leaves." + from.getRandom().nextInt(2)), Speech.YELLOW, HEARD);
		}
		if (McaCompat.LOADED) {
			HouseholdMca.divorce(spouse, player);
		}
		ServerLevel to = null;
		BlockPos near = null;
		BlockPos bed = null;
		if (kin != null) {
			Optional<GlobalPos> kinHome = McaCompat.home(kin);
			if (kinHome.isPresent() && server.getLevel(kinHome.get().dimension()) != null) {
				to = server.getLevel(kinHome.get().dimension());
				near = kinHome.get().pos();
				bed = near;
			} else {
				to = (ServerLevel)kin.level();
				near = kin.blockPosition();
			}
		} else {
			Faction other = null;
			double best = Double.MAX_VALUE;
			Faction here = Factions.near(server, spouse.blockPosition(), 160.0);
			for (Faction f : Factions.all(server)) {
				double d = f.seat().distSqr(spouse.blockPosition());
				if (!f.fallen() && (here == null || f.id() != here.id()) && d < best) {
					best = d;
					other = f;
				}
			}
			if (other != null) {
				to = Factions.level(server);
				near = other.seat();
			}
		}
		for (Villager v : going) {
			McaCompat.leaveHome(v);
			if (to == null || v.level() != to) {
				// (nowhere to go, or across dimensions: they only give up their bed)
				continue;
			}
			if (seen(server, v)) {
				ROAD.add(new Going(v.getUUID(), to.dimension(), near, bed, server.getTickCount() + WALK_MOST));
				stride(server, v, to, near);
			} else {
				settle(to, v, near, bed);
			}
		}
		player.removeAttached(LEDGER);
		player.sendOverlayMessage(Component.translatable("household.jaymoskingdoms.left", spouse.getDisplayName(), going.size() - 1).withStyle(ChatFormatting.RED));
	}

	/** A player is within {@link #SEEN} blocks of {@code v}, or can see them (in line of sight within {@link #SIGHT}). */
	private static boolean seen(MinecraftServer server, Entity v) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.level() == v.level() && !p.isSpectator()) {
				double d = p.distanceTo(v);
				if (d <= SEEN || d <= SIGHT && p.hasLineOfSight(v)) {
					return true;
				}
			}
		}
		return false;
	}

	/** {@code v} walks on towards {@code near} if that land is made, else straight away from the nearest player. */
	private static void stride(MinecraftServer server, Villager v, ServerLevel to, BlockPos near) {
		if (!(v.level() instanceof ServerLevel level) || !v.getNavigation().isDone()) {
			return;
		}
		Vec3 heading = null;
		if (level == to && Loaded.made(level, near)) {
			heading = Vec3.atCenterOf(near).subtract(v.position());
		} else {
			ServerPlayer nearest = null;
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (p.level() == level && !p.isSpectator() && (nearest == null || p.distanceToSqr(v) < nearest.distanceToSqr(v))) {
					nearest = p;
				}
			}
			if (nearest != null) {
				heading = v.position().subtract(nearest.position());
			}
		}
		if (heading == null) {
			return;
		}
		double len = Math.sqrt(heading.x * heading.x + heading.z * heading.z);
		if (len < 1.0E-3) {
			return;
		}
		double step = Math.min(LEG, len);
		BlockPos goal = BlockPos.containing(v.getX() + heading.x / len * step, v.getY(), v.getZ() + heading.z / len * step);
		if (!Loaded.made(level, goal)) {
			return;
		}
		BlockPos ground = Loaded.top(level, net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, goal);
		if (Loaded.made(level, ground)) {
			v.getNavigation().moveTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, 0.6);
		}
	}

	/** Those on the road walk on while a player sees them, and are moved to where they are going once none does; they are let be after {@link #WALK_MOST} ticks. */
	private static void walk(MinecraftServer server) {
		ROAD.removeIf(g -> {
			if (server.getTickCount() > g.until() || !(find(server, g.id()) instanceof Villager v) || !v.isAlive()) {
				return true;
			}
			ServerLevel to = server.getLevel(g.dimension());
			if (to == null || v.level() != to) {
				return true;
			}
			if (seen(server, v)) {
				stride(server, v, to, g.near());
				return false;
			}
			settle(to, v, g.near(), g.bed());
			return true;
		});
	}

	/** {@code v} is moved to near {@code near} (and takes the bed at {@code bed}, if any), if that land is made; else left where they are, without a bed. */
	private static void settle(ServerLevel to, Villager v, BlockPos near, @Nullable BlockPos bed) {
		if (v.level() != to || !Loaded.made(to, near.offset(-5, 0, -5), near.offset(5, 0, 5))) {
			return;
		}
		BlockPos at = Construction.standable(to, near, 4);
		v.teleportTo(to, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.<Relative>of(), v.getYRot(), v.getXRot(), false);
		if (bed != null && Loaded.made(to, bed.offset(-16, 0, -16), bed.offset(16, 0, 16)) && Loaded.poiReady(to, bed, 16)) {
			McaCompat.homeAt(v, to, bed);
		}
	}
}
