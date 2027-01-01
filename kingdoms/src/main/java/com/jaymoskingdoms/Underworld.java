package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.money.Coinage;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.world.hunters.DeadWord;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentExactPredicate;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.211) The criminal underbelly, stage 1. Andy (2026-10-25): "Id like to see illegal goods traded amongst the people.
 * Rare commodities like Pmeh and Shash bricks go for sale around specific cities that eventually become known as hotbeds
 * for trafficking goods and gambling. You should be able to find these speakeasies hidden from the guard as being caught
 * facilitating sale would end up with you flogged, imprisoned, or worse."
 *
 * <p>(Andy: "One in three cities that are wealthier, giving the criminals a pool to siphon from.") The wealthiest
 * third of the realms ({@link #DEN_SHARE}, by {@code Wealth.worth}) keep a <b>speakeasy</b>; a realm that grows rich
 * enough to join them gets one too, and a den once dug stays when its city's fortunes fall. It's a back room dug under the town ({@link Speakeasy}), reached by a ladder under a hatch in
 * the grass. Its <b>fence</b> sells and buys the contraband, <b>Pmeh</b> (Jaymo's Kitchen's herb: roll it into a joint
 * there to smoke it) and <b>Shash bricks</b>; each den makes one of the
 * two ({@link Den#makes}), so it's cheap there and dear in a den that makes the other: buy in one city, carry it across
 * the land, sell in another. Once a den is warm enough ({@link #DICE_HEAT}) a dice-thrower sets up there too (hold
 * emeralds and right-click him: a throw of two dice each, higher takes the pot).
 *
 * <p>Every sale warms the city ({@link Den#heat}); so does each day. Hot enough ({@link #KNOWN_HEAT}) and it's known
 * across the land (the Tidings carry it) as a hotbed of trafficking and gambling: more of its crooks buy off you in the
 * street. Nobody gives a den away to just anyone, but in a hotbed's streets its crooks whisper the way to strangers
 * ({@link #whispers}), out of a guard's hearing.
 *
 * <p>Dealing outside the den is a crime ({@code Theft.Crime#DEALING}), and so is waving the stuff about in front of a
 * guard ({@code Theft.Crime#CONTRABAND}); either, seen, has you hunted, and caught (downed by the guards, or yielding:
 * sneak empty-handed up to one) you're sentenced on the spot ({@link Busts}): flogged, thrown in the cells, or beheaded.
 * Each bust cools the city down.
 *
 * <p>(0.7.224) Every den keeps a <b>bookie</b> ({@link Bookies}), the only one who takes wagers on wars, and on the
 * bouts in the den's <b>fight pit</b> ({@link FightPit}), dug off the den as a backroom (or a makeshift ring where
 * that's all there's room for).
 *
 * <p>The second stage: the watch raids a den that runs too hot ({@link DenRaids}); a hotbed's smugglers carry its good to
 * the other dens and to cities that have none, where the trade takes root, and a fence hands out sealed bundles for a player
 * to run ({@link Smuggling}).
 */
public final class Underworld {
	/** One realm in this many keeps a den: the richest. */
	static final int DEN_SHARE = 3;
	/** Heat: what the den starts at, a sale adds, a day adds, a bust takes off; the dice from this; known from this; never above this. */
	static final int START_HEAT = 0, HEAT_PER_SALE = 1, HEAT_PER_DAY = 2, HEAT_PER_BUST = -8, DICE_HEAT = 10, KNOWN_HEAT = 40, MAX_HEAT = 100;
	/** One dice game in this many warms the city a point. */
	static final int GAMES_PER_HEAT = 4;
	/** The fence's prices in emeralds (the den's own make, the other city's), and how many a day: Pmeh. (0.7.498) Set in the town's coin when a trade opens ({@link Currencies#localize}). */
	static final int PMEH_SELL_HOME = 3, PMEH_SELL_AWAY = 12, PMEH_BUY_HOME = 2, PMEH_BUY_AWAY = 8;
	/** The same for a Shash brick. */
	static final int SHASH_SELL_HOME = 7, SHASH_SELL_AWAY = 24, SHASH_BUY_HOME = 4, SHASH_BUY_AWAY = 16;
	static final int HOME_STOCK = 8, AWAY_STOCK = 2, BUY_STOCK = 6;
	/** A hotbed's crooks buy in the street: these prices, this many a day. */
	static final int STREET_PMEH = 5, STREET_SHASH = 11, STREET_STOCK = 3;
	/**
	 * (Andy: "you can also sell to any villagers receptive enough to listen") Sneak and right-click any grown villager
	 * with contraband in hand to offer it. They're receptive if hearts + mood x {@link #PITCH_MOOD} + their personality's
	 * lean ({@link #leaning}) + {@link #PITCH_HOTBED} in a known hotbed reaches {@link #PITCH_LISTEN}; then they buy one at
	 * street price, once a day each. Below {@link #PITCH_SNITCH} they tell the guard. Guards and rulers always do.
	 */
	static final int PITCH_LISTEN = 30, PITCH_SNITCH = -10, PITCH_MOOD = 2, PITCH_HOTBED = 15, PITCH_SOURED = -5, STREET_JOINT = 3;
	/** How often dens are looked after (ticks); a missing fence or dice-thrower is replaced after this long. */
	static final int CHECK_TICKS = 200;
	static final long REPLACE_TICKS = 24000L;
	/** Whispers: how often each player may be told (ticks); the chance each check; how close the whisperer; no guard this close. */
	static final long WHISPER_GAP = 2400L;
	static final float WHISPER_CHANCE = 0.35F;
	static final double WHISPER_RANGE = 10.0, GUARD_EARSHOT = 12.0;
	/** Open carry: a guard this close who sees it in your hand calls it (checked this often, ticks; then not again for this long). */
	static final double CARRY_SIGHT = 10.0;
	static final int CARRY_CHECK = 20;
	static final long CARRY_GAP = 1200L;
	/** Dice: the most a throw takes, how long between throws (ticks), how far the thrower's words carry. */
	static final int MOST_WAGER = 8, DICE_COOLDOWN = 50;
	static final double DEN_SPEECH = 12.0;
	/** The trading experience a fence or a street buyer gets a deal, and how prices drift with demand. */
	static final int XP = 2;
	static final float PRICE_MULTIPLIER = 0.05F;
	/** Lines each (lang {@code underworld.jaymoskingdoms.<key>.<n>}). */
	static final int LINES = 3;

	/**
	 * (0.7.450) Andy (2026-10-31): "guards overhearing talk of the speakeasy will begin to crackdown, so deals out in the
	 * open are frowned upon and rare." A guard who overhears it (a bookie asked about his book in the street, a street
	 * deal seen) has the watch crack down on the city for this long: no crook whispers the way, the street won't buy
	 * ({@link #CRACKDOWN_WARY} off how receptive they are), and no bookie will be seen leading anyone to the den.
	 */
	static final long CRACKDOWN_TICKS = 24000L;
	static final int CRACKDOWN_WARY = 25;
	/**
	 * (0.7.450) Andy: "so many villagers stuck on the speakeasy ladder". The den's hands are kept at home (checked this
	 * often, ticks): one found outside his room is put back at his spot; anyone stuck in the shaft this many checks
	 * running is put out at its nearer end. The bookie alone may go up into town by day ({@link Bookies}).
	 */
	static final int HOME_CHECK = 40, SHAFT_STUCK = 2;
	/**
	 * Andy: "why do they keep spawning back in the speakeasy then going out the ladder?" Someone on the ladder who has
	 * climbed at least this far (blocks) since the last check is getting somewhere and is left to it; only one who hasn't
	 * counts towards {@link #SHAFT_STUCK}. One still on the ladder after this many checks is put out all the same.
	 */
	static final double CLIMBING = 0.5;
	static final int SHAFT_LONGEST = 8;
	/** A stranger found in a den's room this many checks running, with no player down there, is put out up top. */
	static final int ROOM_STUCK = 3;
	/**
	 * Andy (2026-12-05), a clip of two of Storgard's people "watching for danger" in the fight pit's ring: "npcs still have
	 * issues escaping the speakeasy". A frightened villager now runs for the hatch, up the ladder and through the ring's
	 * gate ({@link Frights}, {@link Passages#passes}), and a frightened hand isn't put back at his spot until he's calm.
	 * One down there frightened (a fright of ours or MCA's panic) who hasn't moved {@link #CLIMBING} in this many checks
	 * running (the hatch barred, say), or is still down there after {@link #SHAFT_LONGEST}, is put out up top and runs on
	 * from there. A fighter on the card is in a bout and is left to it.
	 */
	static final int SCARED_STUCK = 3;
	/** A den's open hatch falls shut once no player is this near it (blocks) or down below. */
	static final double HATCH_CLEAR = 6.0;
	/** How far round a den its hands are looked for. */
	static final double HANDS_RANGE = 64.0;
	/** A den is looked at for a way out ({@link #wayOut}) only from this near its hatch (blocks). */
	static final double WAY_OUT_NEAR = 32.0;

	/** The den's people (scoreboard tags). */
	public static final String FENCE_TAG = "jaymoskingdoms.fence", DICER_TAG = "jaymoskingdoms.dicer";
	/** What a den makes. */
	static final int PMEH = 0, SHASH = 1;

	public static Item SHASH_BRICK;
	/** (Andy: "Pmeh has to be rolled like it is in kitchen") Pmeh is Jaymo's Kitchen's herb, rolled into its joints there to smoke. */
	static final Identifier KITCHEN_PMEH = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "pmeh"),
		KITCHEN_JOINT = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "joint"),
		KITCHEN_FRESH_PMEH = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "fresh_pmeh"),
		KITCHEN_PMEH_GRADE = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "pmeh_grade");
	/**
	 * (Andy: "you just have to be good at growing and drying the plant to have quality enough to sell like the dealers
	 * do") Kitchen grades Pmeh 0 scraggly, 1 fair, 2 fine, 3 prime; dealers buy fine and prime only, and sell prime.
	 */
	static final int FINE = 2, PRIME = 3;
	/** What a dealer pays for prime over fine. */
	static final float PRIME_BONUS = 1.5F;

	/** Kitchen's Pmeh (null without Jaymo's Kitchen: then every den deals in Shash). */
	static @Nullable Item pmeh() {
		return BuiltInRegistries.ITEM.getOptional(KITCHEN_PMEH).orElse(null);
	}

	/** Kitchen's Pmeh grade component (null on a Kitchen too old to grade). */
	@SuppressWarnings("unchecked")
	private static @Nullable DataComponentType<Integer> grade() {
		return (DataComponentType<Integer>) BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(KITCHEN_PMEH_GRADE).orElse(null);
	}

	private static @Nullable Item joint() {
		return BuiltInRegistries.ITEM.getOptional(KITCHEN_JOINT).orElse(null);
	}

	/** What a new den makes: either, or Shash if there's no Pmeh to be had. */
	private static int makes(RandomSource random) {
		return pmeh() == null ? SHASH : random.nextInt(2);
	}

	/** The lang key of what a den makes. */
	static String good(Den d) {
		return d.makes() == PMEH ? "item.jaymoskitchen.pmeh" : "item.jaymoskingdoms.shash_brick";
	}

	/**
	 * A realm's underworld: whether it has a den at all ({@code has}: among the richest, or the trade spread to it), what it
	 * makes, where its hatch is ({@code built} once dug), how hot it runs, whether it's a known hotbed, the last day counted,
	 * and its cells (once built, for {@link Busts}). Then the second stage's: until when the watch has it shut after a raid
	 * ({@code shut}, {@link Raids}), how many of the other city's goods its smugglers have brought in for the fence
	 * ({@code supply}, {@link Smuggling}), how many smugglers' visits a city without a den has had ({@code seeds}: enough and
	 * the trade takes root), when its next smuggler sets out ({@code nextRun}), and when a raid on it is due ({@code raidAt},
	 * 0 for none).
	 */
	public record Den(int realm, boolean has, int makes, BlockPos hatch, boolean built, int heat, boolean known, long day, Optional<BlockPos> cell,
		long shut, int supply, int seeds, long nextRun, long raidAt, Optional<DenWays.Way> way) {
		static final Codec<Den> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Den::realm),
			Codec.BOOL.fieldOf("has").forGetter(Den::has),
			Codec.INT.fieldOf("makes").forGetter(Den::makes),
			BlockPos.CODEC.fieldOf("hatch").forGetter(Den::hatch),
			Codec.BOOL.fieldOf("built").forGetter(Den::built),
			Codec.INT.fieldOf("heat").forGetter(Den::heat),
			Codec.BOOL.fieldOf("known").forGetter(Den::known),
			Codec.LONG.fieldOf("day").forGetter(Den::day),
			BlockPos.CODEC.optionalFieldOf("cell").forGetter(Den::cell),
			Codec.LONG.optionalFieldOf("shut", 0L).forGetter(Den::shut),
			Codec.INT.optionalFieldOf("supply", 0).forGetter(Den::supply),
			Codec.INT.optionalFieldOf("seeds", 0).forGetter(Den::seeds),
			Codec.LONG.optionalFieldOf("next_run", 0L).forGetter(Den::nextRun),
			Codec.LONG.optionalFieldOf("raid_at", 0L).forGetter(Den::raidAt),
			DenWays.Way.CODEC.optionalFieldOf("way").forGetter(Den::way)
		).apply(i, Den::new));

		static Den fresh(int realm, boolean has, int makes, BlockPos seat, long day) {
			return new Den(realm, has, makes, seat, false, START_HEAT, false, day, Optional.empty(), 0L, 0, 0, 0L, 0L, Optional.empty());
		}

		Den withHeat(int heat) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, Math.clamp(heat, 0, MAX_HEAT), this.known, this.day, this.cell,
				this.shut, this.supply, this.seeds, this.nextRun, this.raidAt, this.way);
		}

		/** Dug at {@code base} (the room is measured from it), entered by {@code way}. */
		Den withWay(BlockPos base, DenWays.Way way) {
			return new Den(this.realm, this.has, this.makes, base, true, this.heat, this.known, this.day, this.cell,
				this.shut, this.supply, this.seeds, this.nextRun, this.raidAt, Optional.of(way));
		}

		/** Its way in, as it stands now (opened, or shut again). */
		Den withWay(DenWays.Way way) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, this.cell,
				this.shut, this.supply, this.seeds, this.nextRun, this.raidAt, Optional.of(way));
		}

		/**
		 * Where it's entered: the hatch over a ladder (a den dug before the hidden ways had only that, and {@link #hatch}
		 * is it), or the top of a hidden stair. Everything below is measured from {@link #hatch}.
		 */
		public BlockPos door() {
			return this.way.map(DenWays.Way::top).orElse(this.hatch);
		}

		/** Its way down is a stair (else a ladder under the hatch). */
		boolean stairs() {
			return this.way.map(DenWays.Way::stairs).orElse(false);
		}

		Den withDay(long day, int heat, boolean known) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, Math.clamp(heat, 0, MAX_HEAT), known, day, this.cell,
				this.shut, this.supply, this.seeds, this.nextRun, this.raidAt, this.way);
		}

		Den withCell(BlockPos cell) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, Optional.of(cell),
				this.shut, this.supply, this.seeds, this.nextRun, this.raidAt, this.way);
		}

		Den opened(int makes) {
			return new Den(this.realm, true, makes, this.hatch, false, this.heat, this.known, this.day, this.cell,
				this.shut, this.supply, this.seeds, this.nextRun, this.raidAt, this.way);
		}

		/** Raided: shut till {@code until}, cooled to {@code heat}, no longer a known hotbed, nothing smuggled in waiting. */
		Den raided(long until, int heat) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, Math.clamp(heat, 0, MAX_HEAT), false, this.day, this.cell,
				until, 0, this.seeds, this.nextRun, 0L, this.way);
		}

		Den withSupply(int supply) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, this.cell,
				this.shut, Math.clamp(supply, 0, Smuggling.SUPPLY_MOST), this.seeds, this.nextRun, this.raidAt, this.way);
		}

		Den withSeeds(int seeds) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, this.cell,
				this.shut, this.supply, seeds, this.nextRun, this.raidAt, this.way);
		}

		Den withNextRun(long nextRun) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, this.cell,
				this.shut, this.supply, this.seeds, nextRun, this.raidAt, this.way);
		}

		Den withRaidAt(long raidAt) {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, this.cell,
				this.shut, this.supply, this.seeds, this.nextRun, raidAt, this.way);
		}

		/** Open again after a raid's shutting. */
		Den reopened() {
			return new Den(this.realm, this.has, this.makes, this.hatch, this.built, this.heat, this.known, this.day, this.cell,
				0L, this.supply, this.seeds, this.nextRun, 0L, this.way);
		}

		/** Shut by the watch just now (after a raid). */
		boolean shutAt(long now) {
			return now < this.shut;
		}
	}

	/** Every realm's den (realm id → it), kept on the Overworld. */
	static final AttachmentType<Map<String, Den>> DENS = AttachmentRegistry.create(JaymosKingdoms.id("dens"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Den.CODEC)));
	/** (0.7.450) Realm id → the game time the watch's crackdown there ends. Kept on the Overworld. */
	static final AttachmentType<Map<String, Long>> CRACKDOWNS = AttachmentRegistry.create(JaymosKingdoms.id("den_crackdowns"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** Per player: the realms whose den they've found (ids). Saved. */
	static final AttachmentType<List<Integer>> FOUND = AttachmentRegistry.create(JaymosKingdoms.id("dens_found"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath());

	/** Player → when they were last whispered to; when a guard last called their open carry. */
	private static final Map<UUID, Long> WHISPERED = new HashMap<>(), CARRY_CALLED = new HashMap<>();
	/** Realm → when its den last lost its fence (or dice-thrower). */
	private static final Map<String, Long> MISSING_FENCE = new HashMap<>(), MISSING_DICER = new HashMap<>(), MISSING_BOOKIE = new HashMap<>(),
		MISSING_FIXER = new HashMap<>();
	/** On a fence: the day their stock was last laid out (game day). Saved, so a reload doesn't lay it out again. */
	static final AttachmentType<Long> STOCKED = AttachmentRegistry.create(JaymosKingdoms.id("den_stock_laid"),
		builder -> builder.persistent(Codec.LONG));
	/** Player → when they may throw dice again; games thrown (to warm the city). */
	private static final Map<UUID, Long> DICE_NEXT = new HashMap<>();
	private static int games;
	/** Realm → the day a site for its den was last looked for and none found (looked for once a day after that). */
	private static final Map<String, Long> NO_SITE = new HashMap<>();
	/**
	 * Villager or townsman → how many checks running it's been found stranded in a den's shaft or room ({@code still}: of
	 * those, how many running it hadn't moved up or down the ladder), and its height at the last one.
	 */
	private static final Map<UUID, Stranded> IN_SHAFT = new HashMap<>();
	/** Anyone found frightened down in a den: how many checks running, of those how many it hadn't moved, and where it was. */
	private static final Map<UUID, Scared> SCARED_BELOW = new HashMap<>();
	/** The den's hands hiding behind the bar from a fright ({@link DenWays}). */
	private static final java.util.Set<UUID> HIDING = new java.util.HashSet<>();

	private record Scared(int checks, int still, Vec3 at) {
	}

	private record Stranded(int checks, int still, double y) {
	}

	private Underworld() {
	}

	static void register() {
		SHASH_BRICK = item("shash_brick", Item::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(SHASH_BRICK);
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || world.isClientSide() || !(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)
				|| !(entity instanceof Villager v) || !v.isAlive() || v.isBaby() || Downed.isDowned(v) || sp.isSpectator()) {
				return InteractionResult.PASS;
			}
			// (0.7.224) the bookie keeps the book on wars and pit fights
			if (v.entityTags().contains(Bookies.TAG)) {
				Bookies.open(level, sp, v);
				return InteractionResult.SUCCESS;
			}
			if (v.entityTags().contains(Fixers.TAG)) {
				// (am-fixer) the fixer mends your name with a realm, for a price
				Fixers.open(level, sp, v);
				return InteractionResult.SUCCESS;
			}
			if (v.entityTags().contains(FightPit.FIGHTER_TAG) && FightPit.onCard(v.getUUID())) {
				// (between bouts the champion will talk)
				return InteractionResult.SUCCESS;
			}
			if (v.entityTags().contains(DICER_TAG) && !sp.isShiftKeyDown()) {
				// the dice-thrower's table: dice or cards for coin, with whoever else sits down ({@link Tables})
				Tables.sitAtDicer(level, sp, v);
				return InteractionResult.SUCCESS;
			}
			if (sp.isShiftKeyDown() && contraband(sp.getMainHandItem()) && !Smuggling.isBundle(sp.getMainHandItem()) && !v.entityTags().contains(FENCE_TAG) && !v.entityTags().contains(DICER_TAG)) {
				pitch(level, sp, v);
				return InteractionResult.SUCCESS;
			}
			if (v.getTradingPlayer() == null) {
				stock(level, v);
			}
			return InteractionResult.PASS;
		});
		Busts.register();
		Smuggling.register();
		DenRaids.register();
		DenWays.register();
		ServerTickEvents.END_SERVER_TICK.register(Underworld::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WHISPERED.clear();
			CARRY_CALLED.clear();
			SCARED_BELOW.clear();
			MISSING_FENCE.clear();
			MISSING_DICER.clear();
			MISSING_BOOKIE.clear();
			MISSING_FIXER.clear();
			PITCHED.clear();
			DICE_NEXT.clear();
			NO_SITE.clear();
			IN_SHAFT.clear();
			HIDING.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(Commands.literal("underworld")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("den").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				String said = openHere(player);
				c.getSource().sendSuccess(() -> Component.translatable(said), true);
				return 1;
			}))
			.then(Commands.literal("heat").then(Commands.argument("heat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, MAX_HEAT))
				.executes(c -> {
					ServerPlayer player = c.getSource().getPlayerOrException();
					Faction f = Theft.lawAt(player.level(), player.blockPosition());
					if (f == null || den(c.getSource().getServer(), f.id()) == null) {
						c.getSource().sendFailure(Component.translatable("commands.jaymoskingdoms.underworld.none"));
						return 0;
					}
					int heat = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "heat");
					warm(c.getSource().getServer(), f, heat - den(c.getSource().getServer(), f.id()).heat());
					c.getSource().sendSuccess(() -> Component.translatable("commands.jaymoskingdoms.underworld.heat", f.name(), heat), true);
					return 1;
				})))));
	}

	static Item item(String name, java.util.function.Function<Item.Properties, Item> make, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	// ---- the dens ------------------------------------------------------------------------------------------------------

	static boolean contraband(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Item pmeh = pmeh(), joint = joint(), fresh = BuiltInRegistries.ITEM.getOptional(KITCHEN_FRESH_PMEH).orElse(null);
		return stack.is(SHASH_BRICK) || Smuggling.isBundle(stack) || pmeh != null && stack.is(pmeh) || joint != null && stack.is(joint) || fresh != null && stack.is(fresh);
	}

	static @Nullable Den den(MinecraftServer server, int realm) {
		return Factions.level(server).getAttachedOrElse(DENS, Map.of()).get(Integer.toString(realm));
	}

	static void put(MinecraftServer server, Den den) {
		ServerLevel level = Factions.level(server);
		Map<String, Den> all = new HashMap<>(level.getAttachedOrElse(DENS, Map.of()));
		all.put(Integer.toString(den.realm()), den);
		level.setAttached(DENS, Map.copyOf(all));
	}

	/** {@code f}'s den, if it has one dug. */
	public static @Nullable Den builtDen(MinecraftServer server, Faction f) {
		Den d = den(server, f.id());
		return d != null && d.has() && d.built() ? d : null;
	}

	/** {@code d}'s realm keeps its cells at {@code cell}. */
	static void putCell(MinecraftServer server, Den d, BlockPos cell) {
		Den now = den(server, d.realm());
		put(server, (now == null ? d : now).withCell(cell));
	}

	/** The city warms (or, a bust, cools) by {@code by}; hot enough, and it's known across the land. */
	static void warm(MinecraftServer server, Faction f, int by) {
		Den d = den(server, f.id());
		if (d == null || !d.has()) {
			return;
		}
		int heat = Math.clamp(d.heat() + by, 0, MAX_HEAT);
		boolean known = d.known() || heat >= KNOWN_HEAT;
		if (known && !d.known()) {
			Post.news(server, Component.translatable("news.jaymoskingdoms.underworld.hotbed", f.name(),
				Component.translatable(good(d))));
		}
		put(server, d.withDay(d.day(), heat, known));
	}

	/** (/underworld den) The realm the player stands in keeps a den, dug now if a site can be found. A lang key for the answer. */
	private static String openHere(ServerPlayer player) {
		ServerLevel level = player.level();
		Faction f = Theft.lawAt(level, player.blockPosition());
		if (f == null || !f.type().isRealm()) {
			return "commands.jaymoskingdoms.underworld.none";
		}
		MinecraftServer server = level.getServer();
		Den d = den(server, f.id());
		if (d == null) {
			d = Den.fresh(f.id(), true, makes(level.getRandom()), f.seat(), level.getGameTime() / 24000L);
		} else if (!d.has()) {
			d = d.opened(makes(level.getRandom()));
		}
		put(server, d);
		if (!d.built()) {
			// (a woodshed staked for it doesn't count here: the command wants it dug now)
			DenWays.Plan plan = DenWays.inBuilding(level, f, null, level.getRandom());
			if (plan == null) {
				plan = DenWays.inTheOpen(level, f, level.getRandom());
			}
			if (plan == null) {
				return "commands.jaymoskingdoms.underworld.nosite";
			}
			DenWays.dig(level, plan);
			put(server, d.withWay(plan.base(), plan.way()));
		}
		return "commands.jaymoskingdoms.underworld.made";
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % CARRY_CHECK == 0) {
			for (ServerPlayer player : level.players()) {
				openCarry(level, player, now);
			}
		}
		if (now % HOME_CHECK == 0) {
			keepHome(level, now);
		}
		if (now % CHECK_TICKS != 0) {
			return;
		}
		long day = now / 24000L;
		RandomSource random = level.getRandom();
		java.util.Set<Integer> rich = richest(server);
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			Den d = den(server, f.id());
			if (d == null || !d.has() && rich.contains(f.id())) {
				// one of the richest third: the criminals come where the money is
				d = d == null ? Den.fresh(f.id(), rich.contains(f.id()), makes(random), f.seat(), day)
					: d.opened(makes(random));
				put(server, d);
			}
			if (!d.has()) {
				continue;
			}
			if (day > d.day()) {
				put(server, d.withDay(day, d.heat(), d.known()));
				if (!d.shutAt(now)) {
					// (a den the watch has shut doesn't warm)
					warm(server, f, HEAT_PER_DAY * (int)Math.min(day - d.day(), 5L));
				}
				d = den(server, f.id());
			}
			String key = Integer.toString(f.id());
			if (!d.built()) {
				Long tried = NO_SITE.get(key);
				if ((tried == null || tried < day) && level.isPositionEntityTicking(f.seat())) {
					DenWays.Site site = DenWays.site(level, f);
					if (site.plan() == null) {
						// (none, or a woodshed staked for it: DenWays.built digs it once that's up)
						NO_SITE.put(key, day);
					} else {
						DenWays.dig(level, site.plan());
						put(server, d.withWay(site.plan().base(), site.plan().way()));
						JaymosKingdoms.LOGGER.debug("a speakeasy dug under {} at {}", f.name(), site.plan().base());
					}
				}
				continue;
			}
			if (d.way().isEmpty() && level.isPositionEntityTicking(d.hatch()) && !d.shutAt(now) && !DenRaids.live(f.id()) && d.raidAt() == 0L) {
				// (Andy's s5) a den dug before the hidden ways: moved once, when nobody's near to see it go
				Long tried = NO_SITE.get(key);
				if ((tried == null || tried < day) && !Raids.playerNear(level, d.hatch(), DenWays.MOVE_HIDE)) {
					DenWays.Site site = DenWays.site(level, f);
					if (site.plan() != null && !Raids.playerNear(level, site.plan().base(), DenWays.MOVE_HIDE)
						&& !Raids.playerNear(level, site.plan().way().top(), DenWays.MOVE_HIDE)) {
						move(level, f, d, site.plan());
						d = den(server, f.id());
					} else {
						NO_SITE.put(key, day);
					}
				}
			}
			// the watch's raids, and the den's smugglers
			DenRaids.check(level, f, d, now);
			d = den(server, f.id());
			Smuggling.maybeSend(level, f, d, now);
			d = den(server, f.id());
			if (level.isPositionEntityTicking(d.hatch()) && !d.shutAt(now) && !DenRaids.live(f.id())) {
				staff(level, f, d, now);
			}
		}
		for (ServerPlayer player : level.players()) {
			visit(level, player, now);
		}
	}

	/** The richest {@link #DEN_SHARE}th of the standing realms (at least one), by worth. */
	static java.util.Set<Integer> richest(MinecraftServer server) {
		List<Faction> realms = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen()) {
				realms.add(f);
			}
		}
		realms.sort((a, b) -> Long.compare(Wealth.worth(server, b), Wealth.worth(server, a)));
		java.util.Set<Integer> out = new java.util.HashSet<>();
		int n = (realms.size() + DEN_SHARE - 1) / DEN_SHARE;
		for (int i = 0; i < n; i++) {
			out.add(realms.get(i).id());
		}
		return out;
	}

	/** The den keeps its fence (and, warm enough, its dice-thrower): one gone is replaced after a day. */
	private static void staff(ServerLevel level, Faction f, Den d, long now) {
		AABB box = Speakeasy.room(d.hatch()).inflate(2.0);
		String key = Integer.toString(f.id());
		if (level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && v.entityTags().contains(FENCE_TAG)).isEmpty()) {
			Long since = MISSING_FENCE.get(key);
			if (since == null) {
				// (the first look after a restart, or the first ever: no waiting)
				MISSING_FENCE.put(key, now - REPLACE_TICKS);
			} else if (now - since >= REPLACE_TICKS) {
				hire(level, Speakeasy.fenceSpot(d.hatch()), FENCE_TAG);
				MISSING_FENCE.remove(key);
			}
		} else {
			MISSING_FENCE.remove(key);
		}
		// (0.7.224) the bookie, from the first: the den's the only place a war is bet on; and the pit off the den
		// (0.7.450) he may be up in town by day: only missing if he's nowhere about
		if (level.getEntitiesOfClass(Villager.class, box.inflate(HANDS_RANGE, HANDS_RANGE, HANDS_RANGE),
			v -> v.isAlive() && v.entityTags().contains(Bookies.TAG)).isEmpty()) {
			Long since = MISSING_BOOKIE.get(key);
			if (since == null) {
				MISSING_BOOKIE.put(key, now - REPLACE_TICKS);
			} else if (now - since >= REPLACE_TICKS) {
				hire(level, Speakeasy.bookieSpot(d.hatch()), Bookies.TAG);
				MISSING_BOOKIE.remove(key);
			}
		} else {
			MISSING_BOOKIE.remove(key);
		}
		// (am-fixer) and the fixer, beside him
		if (level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && v.entityTags().contains(Fixers.TAG)).isEmpty()) {
			Long since = MISSING_FIXER.get(key);
			if (since == null) {
				MISSING_FIXER.put(key, now - REPLACE_TICKS);
			} else if (now - since >= REPLACE_TICKS) {
				hire(level, Fixers.spot(d.hatch()), Fixers.TAG);
				MISSING_FIXER.remove(key);
			}
		} else {
			MISSING_FIXER.remove(key);
		}
		FightPit.ensure(level, f, d);
		if (d.heat() < DICE_HEAT) {
			return;
		}
		if (level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && v.entityTags().contains(DICER_TAG)).isEmpty()) {
			Long since = MISSING_DICER.get(key);
			if (since == null) {
				MISSING_DICER.put(key, now - REPLACE_TICKS);
			} else if (now - since >= REPLACE_TICKS) {
				hire(level, Speakeasy.diceSpot(d.hatch()), DICER_TAG);
				MISSING_DICER.remove(key);
			}
		} else {
			MISSING_DICER.remove(key);
		}
	}

	// ---- (0.7.450) crackdowns, and the den's hands kept at home ---------------------------------------------------------

	/** Whether the watch is cracking down on talk of {@code realm}'s den just now. */
	static boolean crackdown(MinecraftServer server, int realm) {
		Long until = Factions.level(server).getAttachedOrElse(CRACKDOWNS, Map.of()).get(Integer.toString(realm));
		return until != null && Factions.level(server).getGameTime() < until;
	}

	/** A guard among {@code heard} overheard talk of the den ({@code player}'s): the watch cracks down. False if no guard heard. */
	static boolean overheard(ServerLevel level, Faction f, List<? extends LivingEntity> heard, @Nullable ServerPlayer player) {
		LivingEntity guard = null;
		for (LivingEntity e : heard) {
			if (!guards(level, f, e.getBoundingBox().inflate(0.5)).stream().filter(w -> w.mob() == e).toList().isEmpty()) {
				guard = e;
				break;
			}
		}
		if (guard == null) {
			return false;
		}
		crackDown(level, f, guard, player);
		return true;
	}

	/** {@code guard} heard talk of the den: the watch cracks down on the city for {@link #CRACKDOWN_TICKS} (null: no one says so aloud). */
	static void crackDown(ServerLevel level, Faction f, @Nullable LivingEntity guard, @Nullable ServerPlayer player) {
		MinecraftServer server = level.getServer();
		boolean already = crackdown(server, f.id());
		Map<String, Long> all = new HashMap<>(level.getAttachedOrElse(CRACKDOWNS, Map.of()));
		all.put(Integer.toString(f.id()), level.getGameTime() + CRACKDOWN_TICKS);
		level.setAttached(CRACKDOWNS, Map.copyOf(all));
		if (guard != null) {
			Speech.say(level, guard, Component.translatable("underworld.jaymoskingdoms.crackdown.guard." + level.getRandom().nextInt(LINES)), Speech.RED, DEN_SPEECH);
		}
		if (player != null && !already) {
			player.sendSystemMessage(Component.translatable("underworld.jaymoskingdoms.crackdown", f.name()).withStyle(ChatFormatting.RED));
		}
	}

	/** Which of the den's hands {@code v} is (his tag), or null. */
	public static @Nullable String hand(Villager v) {
		for (String tag : new String[] {FENCE_TAG, DICER_TAG, Bookies.TAG, Fixers.TAG, FightPit.ATTENDANT_TAG, FightPit.FIGHTER_TAG}) {
			if (v.entityTags().contains(tag)) {
				return tag;
			}
		}
		return null;
	}

	/** The way down: the ladder's column under the hatch. */
	static AABB shaft(BlockPos hatch) {
		return new AABB(hatch.getX(), hatch.getY() - Speakeasy.DEPTH + 1, hatch.getZ(), hatch.getX() + 1, hatch.getY() + 1, hatch.getZ() + 1);
	}

	/** {@code d}'s way down: its ladder's shaft, or its hidden stair ({@link DenWays#passage}). */
	static AABB passage(Den d) {
		DenWays.Way w = d.way().orElse(null);
		return w != null && w.stairs() ? DenWays.passage(w) : shaft(d.hatch());
	}

	/** The built den {@code at} is down in (its room, its way down or its fight pit), or null. */
	public static @Nullable Den denAt(ServerLevel level, Vec3 at) {
		MinecraftServer server = level.getServer();
		if (level != Factions.level(server)) {
			return null;
		}
		for (Den d : level.getAttachedOrElse(DENS, Map.of()).values()) {
			if (!d.has() || !d.built() || Vec3.atCenterOf(d.hatch()).distanceToSqr(at) > WAY_OUT_NEAR * WAY_OUT_NEAR) {
				continue;
			}
			Speakeasy.Pit pit = FightPit.pit(server, d.realm());
			if (Speakeasy.room(d.hatch()).inflate(1.0).contains(at) || passage(d).inflate(0.5).contains(at) || pit != null && pit.room().inflate(1.0).contains(at)) {
				return d;
			}
		}
		return null;
	}

	/**
	 * Every den nearby: its way in fitted and shut when nobody's by it, no work sites down there (or at its shut look) to
	 * draw the town's folk in, nobody but its hands left in it or on its way down, its hands kept at home, one of each, and
	 * hiding behind the bar when something down there frightens them; a body down there seen to quietly; nobody stood on
	 * its way in; and anyone who sees into it while it's open goes to the watch ({@link DenWays}).
	 */
	private static void keepHome(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		java.util.Set<UUID> stuck = new java.util.HashSet<>(), scared = new java.util.HashSet<>(), stood = new java.util.HashSet<>();
		List<Vec3> ways = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			Den d = builtDen(server, f);
			if (d == null) {
				continue;
			}
			ways.add(DenWays.middle(d));
			if (!level.isPositionEntityTicking(d.hatch()) || DenRaids.live(f.id())) {
				// (a den under a raid isn't kept: DenRaids sees to it)
				continue;
			}
			BlockPos hatch = d.hatch(), door = d.door();
			AABB room = Speakeasy.room(hatch).inflate(1.0), shaft = passage(d);
			Speakeasy.Pit pit = FightPit.pit(server, f.id());
			AABB pitRoom = pit == null ? null : pit.room().inflate(1.0);
			if (!d.stairs()) {
				Speakeasy.fitHatch(level, door);
			} else {
				// (a barrel's a fisherman's work site: not the ones over the stair)
				Speakeasy.clearWorkSites(level, new AABB(DenWays.middle(d), DenWays.middle(d)).inflate(2.0, 2.0, 2.0));
			}
			Speakeasy.clearWorkSites(level, room);
			if (pitRoom != null) {
				Speakeasy.clearWorkSites(level, pitRoom);
			}
			boolean playerBelow = false, playerNear = false;
			for (ServerPlayer p : level.players()) {
				if (p.isSpectator()) {
					continue;
				}
				boolean below = room.contains(p.position()) || shaft.intersects(p.getBoundingBox()) || pitRoom != null && pitRoom.contains(p.position());
				playerBelow |= below;
				playerNear |= below || p.distanceToSqr(DenWays.middle(d)) <= HATCH_CLEAR * HATCH_CLEAR;
			}
			if (!playerNear) {
				DenWays.shut(level, d);
			} else {
				DenWays.watch(level, f, d, now);
			}
			DenWays.keepOff(level, d, stood);
			d = den(server, f.id());
			boolean kept = !d.shutAt(now);
			if (kept) {
				bodies(level, f, d, room, shaft, pitRoom, playerBelow);
			}
			Map<String, Villager> keptHands = new HashMap<>();
			boolean hid = false;
			int hiding = 0;
			AABB around = room.inflate(HANDS_RANGE, HANDS_RANGE, HANDS_RANGE);
			for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, around,
				m -> m.isAlive() && !m.isPassenger() && !m.isLeashed() && (m instanceof Villager || m instanceof Folk))) {
				if (Arrests.held(m) || Arrests.busy(m) || DenRaids.involved(m.getUUID())) {
					// a guard about an arrest and the man he's taking (in or out): theirs to walk, not ours to move
					continue;
				}
				boolean inShaft = shaft.intersects(m.getBoundingBox()) && !room.contains(m.position());
				boolean inRoom = room.contains(m.position()) || pitRoom != null && pitRoom.contains(m.position());
				String tag = m instanceof Villager v ? hand(v) : null;
				if ((inShaft || inRoom) && m instanceof Villager v && frightened(v)) {
					if (tag != null && kept) {
						// (Andy's c3) one of the den's own: he stays down, behind the bar, and the way in is kept shut
						Vec3 spot = Speakeasy.hideSpot(hatch, hiding++);
						if (v.position().distanceToSqr(spot) > 1.0) {
							v.snapTo(spot.x, spot.y, spot.z, v.getYRot(), 0.0F);
							v.getNavigation().stop();
							v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
						}
						HIDING.add(v.getUUID());
						hid = true;
						continue;
					}
					// frightened down here, with no way up by himself: up and out beside the way in, and on from there
					if (escape(v, scared)) {
						Vec3 out = DenWays.topside(level, d);
						v.snapTo(out.x, out.y, out.z, v.getYRot(), 0.0F);
						v.getNavigation().stop();
						v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
						if (tag == null) {
							forgetDen(v, room, pitRoom);
						}
						IN_SHAFT.remove(v.getUUID());
						SCARED_BELOW.remove(v.getUUID());
						Frights.outOf(level, v);
					}
					continue;
				}
				if (tag == null) {
					// anyone else down there this long can't get out by himself (nobody else lives there, and a villager
					// can't work a trapdoor): up and out beside the way in. With a player below, a stranger in the room may
					// be with them, and one on the way down nearer its foot is put down there instead.
					if (inShaft || inRoom && !playerBelow) {
						if (stranded(m, inShaft, stuck)) {
							boolean down = inShaft && playerBelow && m.getY() - room.minY < door.getY() - m.getY();
							Vec3 out = down ? Speakeasy.wakeSpot(hatch) : DenWays.topside(level, d);
							m.snapTo(out.x, out.y, out.z, m.getYRot(), 0.0F);
							m.getNavigation().stop();
							if (m instanceof Villager v) {
								forgetDen(v, room, pitRoom);
							}
							IN_SHAFT.remove(m.getUUID());
						}
					}
					continue;
				}
				Villager v = (Villager)m;
				if (!kept) {
					// (a den shut after a raid has no hands: DenRaids takes them off)
					continue;
				}
				if (tag.equals(FightPit.FIGHTER_TAG) && (FightPit.onCard(v.getUUID()) || pitRoom == null)) {
					continue;
				}
				AABB home = tag.equals(FightPit.FIGHTER_TAG) || tag.equals(FightPit.ATTENDANT_TAG) && pitRoom != null ? pitRoom : room;
				boolean atHome = home.contains(v.position()) || tag.equals(FightPit.ATTENDANT_TAG) && room.contains(v.position());
				if (HIDING.remove(v.getUUID())) {
					// (calm again: out from behind the bar to his own place)
					atHome = false;
				}
				if (tag.equals(Bookies.TAG) && (Bookies.walking(v.getUUID()) || !atHome && (!inShaft || !stranded(v, true, stuck))
					&& Bookies.outAndAbout(level, v, d))) {
					// the bookie, up in town on his own business (or climbing out to it), or leading someone down
					if (!keptHands.containsKey(tag)) {
						keptHands.put(tag, v);
					}
					continue;
				}
				if (!tag.equals(FightPit.FIGHTER_TAG)) {
					Villager first = keptHands.get(tag);
					if (first != null && first != v) {
						// one of each: a second hand hired while the first was off wandering goes back to town, an ordinary man
						v.removeTag(tag);
						Vec3 out = Speakeasy.release(level, f);
						v.snapTo(out.x, out.y, out.z, v.getYRot(), 0.0F);
						continue;
					}
					keptHands.put(tag, v);
				}
				if (!atHome && frightened(v)) {
					// (out of the den from something down there: put back only once he's calm)
					continue;
				}
				if (!atHome) {
					Vec3 spot = spotOf(level, d, tag, pit);
					v.snapTo(spot.x, spot.y, spot.z, v.getYRot(), 0.0F);
					v.getNavigation().stop();
					v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
				}
			}
			if (hid) {
				DenWays.shut(level, den(server, f.id()));
			}
		}
		DenWays.remember(ways);
		DenWays.retain(stood);
		IN_SHAFT.keySet().retainAll(stuck);
		SCARED_BELOW.keySet().retainAll(scared);
	}

	/** Where {@code tag}'s hand of {@code d}'s belongs (the pit's attendant ringside, its fighters in it). */
	private static Vec3 spotOf(ServerLevel level, Den d, String tag, Speakeasy.@Nullable Pit pit) {
		BlockPos hatch = d.hatch();
		if (tag.equals(FightPit.ATTENDANT_TAG) && pit != null) {
			return FightPit.ringside(level, d, pit);
		}
		return switch (tag) {
			case FENCE_TAG -> Speakeasy.fenceSpot(hatch);
			case DICER_TAG -> Speakeasy.diceSpot(hatch);
			case Bookies.TAG -> Speakeasy.bookieSpot(hatch);
			case Fixers.TAG -> Fixers.spot(hatch);
			default -> pit != null ? Vec3.atBottomCenterOf(pit.center()) : Speakeasy.wakeSpot(hatch);
		};
	}

	/**
	 * (Andy's c2) A body down in the den, that no honest townsman has seen and cried: the den's people see to it quietly.
	 * It's dragged to the back, and after dark it's got rid of; never while a player is down there to see it done.
	 */
	private static void bodies(ServerLevel level, Faction f, Den d, AABB room, AABB way, @Nullable AABB pitRoom, boolean playerBelow) {
		if (playerBelow || !KitchenCompat.corpsesExist()) {
			return;
		}
		AABB box = pitRoom == null ? room.minmax(way) : room.minmax(way).minmax(pitRoom);
		Vec3 back = Speakeasy.backSpot(d.hatch());
		for (Entity body : level.getEntities((Entity)null, box, KitchenCompat::isFreeCorpse)) {
			if (KitchenCompat.isPlayerCorpse(body) || DeadWord.cried(body.getUUID()) || !Bearers.who(level, body).person()) {
				continue;
			}
			if (level.isDarkOutside()) {
				JaymosKingdoms.LOGGER.debug("{}'s den got rid of a body after dark", f.name());
				body.discard();
			} else if (body.position().distanceToSqr(back) > 2.25) {
				body.teleportTo(back.x, back.y, back.z);
			}
		}
	}

	/**
	 * {@code d}, dug before the hidden ways (a hatch in the grass anywhere in town), moved to {@code p} (Andy's s5): the
	 * new den dug, the same hands brought down to it (the fence keeps his stock, the den its heat), anything else left down
	 * there brought along, and the old one filled in and grassed over. Its fight pit is dug again by the new one.
	 */
	static void move(ServerLevel level, Faction f, Den d, DenWays.Plan p) {
		MinecraftServer server = level.getServer();
		BlockPos old = d.hatch();
		Speakeasy.Pit pit = FightPit.pit(server, f.id());
		AABB from = Speakeasy.room(old).inflate(2.0).minmax(shaft(old).inflate(1.0));
		if (pit != null) {
			from = from.minmax(pit.room().inflate(1.0));
		}
		DenWays.dig(level, p);
		Den moved = d.withWay(p.base(), p.way());
		put(server, moved);
		FightPit.forget(server, f.id());
		Vec3 wake = Speakeasy.wakeSpot(p.base()), back = Speakeasy.backSpot(p.base());
		for (Entity e : level.getEntities((Entity)null, from, e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
			if (e instanceof Villager v && hand(v) != null) {
				Vec3 spot = spotOf(level, moved, hand(v), null);
				v.snapTo(spot.x, spot.y, spot.z, v.getYRot(), 0.0F);
				v.getNavigation().stop();
				v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
			} else if (KitchenCompat.isFreeCorpse(e)) {
				e.teleportTo(back.x, back.y, back.z);
			} else if (e instanceof LivingEntity) {
				Vec3 out = Vec3.atBottomCenterOf(Construction.standable(level, old.offset(-2, 1, 0), 2));
				e.teleportTo(out.x, out.y, out.z);
			} else {
				e.teleportTo(wake.x, wake.y, wake.z);
			}
		}
		Speakeasy.fill(level, old, pit);
		JaymosKingdoms.LOGGER.info("{}'s speakeasy moved from {} to a hidden way in ({}) at {}", f.name(), old, p.way().kind(), p.way().top());
	}

	/**
	 * {@code v} is frightened (running or hiding from something: {@link Frights}, or MCA's panic), and not a fighter on the
	 * card, who is in a bout ({@link FightPit}).
	 */
	private static boolean frightened(Villager v) {
		return (Frights.scared(v.getUUID()) || McaCompat.panicking(v)) && !FightPit.onCard(v.getUUID());
	}

	/**
	 * {@code v}, frightened down in a den, can't get out by itself: it hasn't moved {@link #CLIMBING} in {@link #SCARED_STUCK}
	 * checks running, or has been down there {@link #SHAFT_LONGEST}. {@code seen} gathers everyone counted.
	 */
	private static boolean escape(Villager v, java.util.Set<UUID> seen) {
		Scared was = SCARED_BELOW.get(v.getUUID());
		boolean moving = was != null && was.at().distanceTo(v.position()) >= CLIMBING;
		Scared now = was == null ? new Scared(1, 1, v.position()) : new Scared(was.checks() + 1, moving ? 0 : was.still() + 1, v.position());
		SCARED_BELOW.put(v.getUUID(), now);
		seen.add(v.getUUID());
		return now.still() >= SCARED_STUCK || now.checks() >= SHAFT_LONGEST;
	}

	/**
	 * {@code m}, found in a den's shaft ({@code inShaft}) or room where he doesn't belong, has been there long enough to be
	 * put out. One climbing up or down the ladder isn't stuck: only the checks he hasn't moved count, unless he's been on it
	 * far too long. {@code seen} gathers everyone counted this round.
	 */
	private static boolean stranded(PathfinderMob m, boolean inShaft, java.util.Set<UUID> seen) {
		Stranded was = IN_SHAFT.get(m.getUUID());
		boolean moving = inShaft && was != null && Math.abs(m.getY() - was.y()) >= CLIMBING;
		Stranded now = was == null ? new Stranded(1, 1, m.getY()) : new Stranded(was.checks() + 1, moving ? 0 : was.still() + 1, m.getY());
		IN_SHAFT.put(m.getUUID(), now);
		seen.add(m.getUUID());
		return inShaft ? now.still() >= SHAFT_STUCK || now.checks() >= SHAFT_LONGEST : now.checks() >= ROOM_STUCK;
	}

	/** {@code v}'s work site, meeting place or home, if any was down in the den (taken before it kept none): forgotten. */
	private static void forgetDen(Villager v, AABB room, @Nullable AABB pitRoom) {
		for (net.minecraft.world.entity.ai.memory.MemoryModuleType<net.minecraft.core.GlobalPos> m : List.of(
			net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE, net.minecraft.world.entity.ai.memory.MemoryModuleType.POTENTIAL_JOB_SITE,
			net.minecraft.world.entity.ai.memory.MemoryModuleType.MEETING_POINT, net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME)) {
			if (!v.getBrain().checkMemory(m, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
				continue;
			}
			v.getBrain().getMemory(m).ifPresent(g -> {
				Vec3 at = Vec3.atCenterOf(g.pos());
				if (g.dimension() == v.level().dimension() && (room.contains(at) || pitRoom != null && pitRoom.contains(at))) {
					v.getBrain().eraseMemory(m);
				}
			});
		}
	}

	/**
	 * {@code at} is down in a built speakeasy (its room, its shaft or its fight pit): the way out, standing room up beside
	 * its hatch ({@link #topside}); else null. A frightened villager down there runs for it ({@link Frights}).
	 */
	static @Nullable BlockPos wayOut(ServerLevel level, Vec3 at) {
		Den d = denAt(level, at);
		return d == null ? null : BlockPos.containing(DenWays.topside(level, d));
	}

	/** Standing room up top, beside the hatch (never on it). */
	static Vec3 topside(ServerLevel level, BlockPos hatch) {
		BlockPos at = Construction.standable(level, hatch.offset(-2, 1, 0), 2);
		return Vec3.atBottomCenterOf(at);
	}

	static @Nullable Villager hire(ServerLevel level, Vec3 at, String tag) {
		Villager v = McaCompat.newVillager(level, at);
		if (v == null) {
			return null;
		}
		v.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		v.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.EVENT, null);
		v.addTag(tag);
		v.setPersistenceRequired();
		level.addFreshEntity(v);
		return v;
	}

	/** {@code player} in a den finds it (once, told); in a hotbed's streets, a crook may whisper the way to it. */
	private static void visit(ServerLevel level, ServerPlayer player, long now) {
		if (player.isSpectator()) {
			return;
		}
		Faction f = Theft.lawAt(level, player.blockPosition());
		if (f == null || !f.type().isRealm()) {
			return;
		}
		Den d = builtDen(level.getServer(), f);
		if (d == null) {
			return;
		}
		List<Integer> found = player.getAttachedOrElse(FOUND, List.of());
		if (Speakeasy.room(d.hatch()).inflate(0.5).contains(player.position())) {
			if (!found.contains(f.id())) {
				List<Integer> more = new ArrayList<>(found);
				more.add(f.id());
				player.setAttached(FOUND, List.copyOf(more));
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.underworld.found", f.name()).withStyle(ChatFormatting.DARK_PURPLE));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.AMBIENT, 0.6F, 0.7F);
			}
			return;
		}
		if (!found.contains(f.id())) {
			whispers(level, player, f, d, now);
		}
	}

	/** A crook (in a known hotbed, any grown townsman) out of a guard's earshot whispers the way to the den. */
	private static void whispers(ServerLevel level, ServerPlayer player, Faction f, Den d, long now) {
		Long last = WHISPERED.get(player.getUUID());
		if (last != null && now - last < WHISPER_GAP || level.getRandom().nextFloat() >= WHISPER_CHANCE || Theft.wanted(player, f.id())
			|| crackdown(level.getServer(), f.id()) || d.shutAt(now)
			|| !guards(level, f, player.getBoundingBox().inflate(GUARD_EARSHOT)).isEmpty()) {
			return;
		}
		Villager speaker = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WHISPER_RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && v.hasLineOfSight(player))) {
			if (Crooks.isCrook(v) || d.known() && Workers.near(level, v.getBoundingBox(), w -> w.mob() == v).isEmpty()) {
				speaker = v;
				break;
			}
		}
		if (speaker == null) {
			return;
		}
		WHISPERED.put(player.getUUID(), now);
		BlockPos hatch = d.door();
		double dx = hatch.getX() + 0.5 - speaker.getX(), dz = hatch.getZ() + 0.5 - speaker.getZ();
		int paces = Math.max(5, (int)Math.round(Math.sqrt(dx * dx + dz * dz) / 5.0) * 5);
		Component way = Component.translatable("direction.jaymoskingdoms." + compass(dx, dz));
		speaker.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.tell(level, speaker, player, Component.translatable("underworld.jaymoskingdoms.whisper." + level.getRandom().nextInt(LINES), way, paces,
			Component.translatable(good(d))), Speech.GOLD);
	}

	/** The eight winds, from a step of {@code dx, dz} (north is -z). */
	static String compass(double dx, double dz) {
		String[] names = {"east", "southeast", "south", "southwest", "west", "northwest", "north", "northeast"};
		double angle = Math.toDegrees(Math.atan2(dz, dx));
		int i = Math.floorMod((int)Math.round(angle / 45.0), 8);
		return names[i];
	}

	/** {@code f}'s guards (folk and its MCA guards, not its ruler) in {@code box}, standing. */
	public static List<Worker> guards(ServerLevel level, Faction f, AABB box) {
		return Workers.near(level, box, w -> w.mob().isAlive() && w.factionId() == f.id() && !Downed.isDowned(w.mob())
			&& (w instanceof Folk folk ? folk.combatant() && !folk.leader() : w.role() == Folk.GUARD));
	}

	/** Contraband in hand in front of a guard: he calls it. */
	private static void openCarry(ServerLevel level, ServerPlayer player, long now) {
		if (player.isSpectator() || player.isCreative() || !contraband(player.getMainHandItem()) && !contraband(player.getOffhandItem())) {
			return;
		}
		Long last = CARRY_CALLED.get(player.getUUID());
		if (last != null && now - last < CARRY_GAP) {
			return;
		}
		Faction f = Theft.lawAt(level, player.blockPosition());
		if (f == null || !f.type().isRealm() || Theft.wanted(player, f.id())) {
			return;
		}
		Den d = builtDen(level.getServer(), f);
		if (d != null && Speakeasy.room(d.hatch()).contains(player.position())) {
			return;
		}
		for (Worker w : guards(level, f, player.getBoundingBox().inflate(CARRY_SIGHT))) {
			LivingEntity guard = w.mob();
			if (guard.hasLineOfSight(player)) {
				CARRY_CALLED.put(player.getUUID(), now);
				Theft.commit(player, level, f, Theft.Crime.CONTRABAND, null, false, List.of(guard));
				Busts.charge(player, f, "contraband");
				return;
			}
		}
	}

	// ---- trade ---------------------------------------------------------------------------------------------------------

	/** Before the trading screen opens: a fence lays out the day's stock; a hotbed's crook in the street, what he'd buy. */
	private static void stock(ServerLevel level, Villager v) {
		Faction f = Theft.lawAt(level, v.blockPosition());
		if (f == null || !f.type().isRealm()) {
			return;
		}
		Den d = builtDen(level.getServer(), f);
		if (d == null) {
			return;
		}
		long day = level.getGameTime() / 24000L;
		if (v.entityTags().contains(FENCE_TAG)) {
			Long last = v.getAttached(STOCKED);
			if (last != null && last >= day) {
				return;
			}
			v.setAttached(STOCKED, day);
			MerchantOffers offers = v.getOffers();
			offers.clear();
			boolean home = d.makes() == PMEH;
			// what the smugglers brought in of the other city's good: more of it, cheaper, for the day
			int extra = Math.min(d.supply(), Smuggling.SUPPLY_MOST);
			Item pmeh = pmeh();
			if (pmeh != null) {
				offers.add(sellPrime(pmeh, home ? PMEH_SELL_HOME : smuggled(PMEH_SELL_AWAY, extra), home ? HOME_STOCK : AWAY_STOCK + extra));
			}
			offers.add(sell(SHASH_BRICK, home ? smuggled(SHASH_SELL_AWAY, extra) : SHASH_SELL_HOME, home ? AWAY_STOCK + extra : HOME_STOCK));
			if (pmeh != null) {
				buyGraded(offers, pmeh, home ? PMEH_BUY_HOME : PMEH_BUY_AWAY, BUY_STOCK);
			}
			offers.add(buy(SHASH_BRICK, home ? SHASH_BUY_AWAY : SHASH_BUY_HOME, BUY_STOCK));
			// forged papers, never crafted: a fence has them
			offers.add(sell(ForgedPapers.PASS, ForgedPapers.PASS_PRICE, ForgedPapers.STOCK));
			offers.add(sell(ForgedPapers.PARDON, ForgedPapers.PARDON_PRICE, ForgedPapers.STOCK));
			offers.add(sell(ForgedPapers.SEAL, ForgedPapers.SEAL_PRICE, 1));
			offers.add(sell(ForgedPapers.DEED, ForgedPapers.DEED_PRICE, 1));
			// and the sealed bundles a player can run to the other dens
			Smuggling.bundles(level, f, offers);
			// and what the den's crooks took off players and brought in (TakenGear): theirs to buy back
			TakenGear.fenceOffers(level.getServer(), f.id(), offers);
			if (extra > 0) {
				put(level.getServer(), d.withSupply(d.supply() - extra));
			}
			return;
		}
		if (!d.known() || !Crooks.isCrook(v)) {
			return;
		}
		MerchantOffers offers = v.getOffers();
		if (offers.stream().anyMatch(o -> o.getCostA().is(SHASH_BRICK))) {
			return;
		}
		// a hotbed's crook buys in the street (offers kept once made, as with whale goods; the brick row says they're made)
		Item pmeh = pmeh();
		if (pmeh != null) {
			buyGraded(offers, pmeh, STREET_PMEH, STREET_STOCK);
		}
		offers.add(buy(SHASH_BRICK, STREET_SHASH, STREET_STOCK));
		// and the especially shady ones sell forged papers, for more than the fence
		if (Crooks.notoriety(v) > 0) {
			offers.add(sell(ForgedPapers.PASS, ForgedPapers.PASS_PRICE + ForgedPapers.CROOK_EXTRA, 1));
			offers.add(sell(ForgedPapers.PARDON, ForgedPapers.PARDON_PRICE + ForgedPapers.CROOK_EXTRA, 1));
			// and the worst of them, the two that can hang a man: a writ under the lord's seal, a deed
			if (Crooks.notoriety(v) > 1) {
				offers.add(sell(ForgedPapers.SEAL, ForgedPapers.SEAL_PRICE + ForgedPapers.CROOK_EXTRA, 1));
				offers.add(sell(ForgedPapers.DEED, ForgedPapers.DEED_PRICE + ForgedPapers.CROOK_EXTRA, 1));
			}
		}
	}

	/** A price, cheaper while there's smuggled stock. */
	private static int smuggled(int emeralds, int extra) {
		return extra > 0 ? Math.max(1, Math.round(emeralds * Smuggling.SUPPLY_PRICE)) : emeralds;
	}

	private static MerchantOffer sell(Item item, int emeralds, int uses) {
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), new ItemStack(item), uses, XP, PRICE_MULTIPLIER);
	}

	/** Villager → the day they were last offered contraband (once a day each). */
	private static final Map<UUID, Long> PITCHED = new HashMap<>();

	/** How a personality takes to being offered contraband. */
	static int leaning(String personality) {
		return switch (personality) {
			case "relaxed", "odd", "lazy", "playful", "flirty", "extroverted", "witty" -> 15;
			case "greedy", "confident" -> 10;
			case "anxious", "sensitive", "shy", "peaceful" -> -10;
			case "crabby", "grumpy", "stubborn" -> -15;
			default -> 0;
		};
	}

	/**
	 * What a receptive villager pays for {@code stack} in the street (-1: not dried yet). (Andy: "not everyone knows the
	 * difference") Townsfolk can't tell grades apart, so any dried Pmeh fetches the same; only dealers check the grade.
	 */
	private static int streetPrice(ItemStack stack) {
		if (stack.is(SHASH_BRICK)) {
			return STREET_SHASH;
		}
		Item pmeh = pmeh(), joint = joint();
		if (joint != null && stack.is(joint)) {
			return STREET_JOINT;
		}
		return pmeh != null && stack.is(pmeh) ? STREET_PMEH : -1;
	}

	/** {@code player} offers {@code v} the contraband in hand: a sale, a no, or a word to the guard. */
	private static void pitch(ServerLevel level, ServerPlayer player, Villager v) {
		Faction f = Theft.lawAt(level, v.blockPosition());
		boolean realm = f != null && f.type().isRealm();
		boolean law = Downed.isGuard(v) || realm && f.leader().isPresent() && f.leader().get().equals(v.getUUID());
		long day = level.getGameTime() / 24000L;
		Long last = PITCHED.get(v.getUUID());
		if (!law && last != null && last >= day) {
			Speech.tell(level, v, player, Component.translatable("underworld.jaymoskingdoms.pitch.again"), Speech.GOLD);
			return;
		}
		PITCHED.put(v.getUUID(), day);
		Den d = realm ? den(level.getServer(), f.id()) : null;
		int score = law ? Integer.MIN_VALUE : McaCompat.heartsOf(v, player) + McaCompat.mood(v) * PITCH_MOOD + leaning(McaCompat.personality(v))
			+ (d != null && d.known() ? PITCH_HOTBED : 0) - (realm && crackdown(level.getServer(), f.id()) ? CRACKDOWN_WARY : 0);
		if (score >= PITCH_LISTEN) {
			ItemStack stack = player.getMainHandItem();
			int price = streetPrice(stack);
			if (price < 0) {
				Speech.tell(level, v, player, Component.translatable("underworld.jaymoskingdoms.pitch.fresh"), Speech.GOLD);
				PITCHED.remove(v.getUUID());
				return;
			}
			int sold = stack.is(SHASH_BRICK) ? SHASH : PMEH;
			stack.consume(1, player);
			Money.pay(player, f, Money.worth(price));
			Speech.tell(level, v, player, Component.translatable("underworld.jaymoskingdoms.pitch.yes." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6F, 1.0F);
			if (realm) {
				warm(level.getServer(), f, HEAT_PER_SALE);
				if (d == null || !d.has()) {
					// a city with no den getting a taste for it: the trade spreads ({@link Smuggling#seed})
					Smuggling.seed(level.getServer(), f, Smuggling.SEEDS_PER_SALE, sold);
				}
				List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
				seen.removeIf(e -> e == v || Crooks.isCrook(e));
				if (!seen.isEmpty()) {
					Theft.commit(player, level, f, Theft.Crime.DEALING, null, false, seen);
					Busts.charge(player, f, "dealing");
					overheard(level, f, seen, player);
				}
			}
			return;
		}
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 1.0F);
		McaCompat.hearts(v, player, PITCH_SOURED);
		if (score >= PITCH_SNITCH || !realm) {
			Speech.tell(level, v, player, Component.translatable("underworld.jaymoskingdoms.pitch.no." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			return;
		}
		// they tell the guard: a dealing charge as if a guard had seen it
		Speech.tell(level, v, player, Component.translatable("underworld.jaymoskingdoms.pitch.snitch." + level.getRandom().nextInt(LINES)), Speech.RED);
		Theft.commit(player, level, f, Theft.Crime.DEALING, null, false, List.of(v));
		Busts.charge(player, f, "dealing");
	}

	/** Prime Pmeh for sale (plain, if Kitchen doesn't grade). */
	private static MerchantOffer sellPrime(Item pmeh, int emeralds, int uses) {
		ItemStack stack = new ItemStack(pmeh);
		DataComponentType<Integer> grade = grade();
		if (grade != null) {
			stack.set(grade, PRIME);
		}
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), stack, uses, XP, PRICE_MULTIPLIER);
	}

	/** Buys fine Pmeh at {@code emeralds} and prime for more; nothing worse (any Pmeh if Kitchen doesn't grade). */
	private static void buyGraded(MerchantOffers offers, Item pmeh, int emeralds, int uses) {
		DataComponentType<Integer> grade = grade();
		if (grade == null) {
			offers.add(buy(pmeh, emeralds, uses));
			return;
		}
		for (int g : new int[] {FINE, PRIME}) {
			int pay = g == PRIME ? Math.round(emeralds * PRIME_BONUS) : emeralds;
			ItemCost cost = new ItemCost(pmeh.builtInRegistryHolder(), 1, DataComponentExactPredicate.expect(grade, g));
			offers.add(new MerchantOffer(cost, new ItemStack(Items.EMERALD, pay), uses, XP, PRICE_MULTIPLIER));
		}
	}

	private static MerchantOffer buy(Item item, int emeralds, int uses) {
		return new MerchantOffer(new ItemCost(item, 1), new ItemStack(Items.EMERALD, emeralds), uses, XP, PRICE_MULTIPLIER);
	}

	/** A den's fence takes no toll for the realm (it never sees the coin). */
	public static boolean blackMarket(Entity trader) {
		return trader.entityTags().contains(FENCE_TAG);
	}

	/**
	 * (From the trade mixin) a trade went through. Contraband warms the city; dealt outside a den, it's a crime for whoever
	 * of the realm's people sees it (the buyer himself won't tell).
	 */
	public static void traded(Villager v, MerchantOffer offer) {
		if (!(v.level() instanceof ServerLevel level) || !(v.getTradingPlayer() instanceof ServerPlayer player)) {
			return;
		}
		// (class trees) Fence's Friend: a den's fence pays a friend more for what he buys of them
		if (v.entityTags().contains(FENCE_TAG)) {
			RogueExtras.fencePaid(level, player, v, offer.getResult());
			Faction at = Theft.lawAt(level, v.blockPosition());
			if (at != null && TakenGear.marked(offer.getResult())) {
				// one of the things his crooks brought in: off his list
				TakenGear.sold(level.getServer(), at.id(), offer.getResult());
			}
		}
		if (!contraband(offer.getResult()) && !contraband(offer.getCostA()) && !contraband(offer.getCostB())) {
			return;
		}
		// (0.7.419) a road deed: something traded that the law forbids
		Deeds.done(player, "market.black");
		Faction f = Theft.lawAt(level, v.blockPosition());
		if (f == null || !f.type().isRealm()) {
			return;
		}
		warm(level.getServer(), f, HEAT_PER_SALE);
		Den d = builtDen(level.getServer(), f);
		if (v.entityTags().contains(FENCE_TAG) && Smuggling.isBundle(offer.getCostA())) {
			// a sealed bundle run here: stock for the fence
			Smuggling.delivered(level.getServer(), f);
		}
		if (v.entityTags().contains(FENCE_TAG) && d != null && Speakeasy.room(d.hatch()).inflate(1.0).contains(v.position())) {
			return;
		}
		List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
		seen.removeIf(e -> e == v || Crooks.isCrook(e));
		if (seen.isEmpty()) {
			return;
		}
		Theft.commit(player, level, f, Theft.Crime.DEALING, null, false, seen);
		Busts.charge(player, f, "dealing");
	}

	// ---- dice ----------------------------------------------------------------------------------------------------------

	/** A hand was played at the dice-thrower's table: every so many of them warm the city. */
	static void played(ServerLevel level, BlockPos at) {
		if (++games % GAMES_PER_HEAT == 0) {
			Faction f = Theft.lawAt(level, at);
			if (f != null) {
				warm(level.getServer(), f, 1);
			}
		}
	}
}
