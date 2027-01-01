package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.TrollHolds;
import com.jaymoskingdoms.night.undead.GreatNecromancer;
import com.jaymoskingdoms.night.undead.Necropolis;
import com.jaymoskingdoms.night.vampires.NpcVampires;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.faith.Temples;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Overworld wakeups. Andy (2026-12-18): "We need more wakeup variety in overworld too". When nobody of Jaymo's Powers' own
 * lists (captors, cells, spiders' lairs, a ship's berth, a friendly village's shelter) has one left for dead, or one out
 * cold, someone or something else may find them ({@link #find}, Powers' {@code Mortality.FOUND}). Andy's picks:
 * <ul>
 * <li>Who put them down decides first, where it fits: a wolf or bear drags them to its <b>den</b>, a vampire to its
 * <b>cellar</b>, the dead near a crypt or a necromancer to his <b>slab</b>, a troll to its <b>pen</b>. Else a roll of the
 * ones that fit where they fell: carried <b>home</b> to their own bed by family, a hedge <b>witch</b>'s hut in the woods or
 * the swamp, a druid's <b>grove</b>, a <b>temple</b>'s infirmary, a wayside <b>inn</b>, <b>fisher</b>folk of a coastal
 * village (drowned or washed up), a drifter's <b>campfire</b>, the back of a caravan's <b>cart</b>, <b>looted</b> where they
 * lay, <b>buried</b> for dead outside a village that doesn't like them, or taken in on a <b>bounty</b> by a realm that
 * named them outlaw. (Sold on to slavers is in {@link Captors#take}.)</li>
 * <li>About one time in four ({@link #PLAIN}) they still just wake alone in the wild; never the same wakeup twice in a row
 * ({@link #LAST}).</li>
 * <li>Out cold (a faint, a knock-out) only those right there take them: the beasts, a vampire, the crypt's dead, looters,
 * and the kind ones if they're near ({@link #NEAR}).</li>
 * <li>Gear: kept with the kind ones; the bad ones put it where it can be got back (among the den's bones, a chest in the
 * cellar or the vault, the looters' camp); the grave and the troll leave it on them.</li>
 * <li>The witch, the temple, the inn and the troll want paying ({@link Debt}): emeralds, due in {@link #DEBT_DAYS} days,
 * paid by talking to them. Unpaid, that place thinks less of them, the witch turns on them, and the troll comes to collect.</li>
 * <li>The injury still applies; the kind ones dress it (Powers' {@code TakenCare}, by {@link CaptiveCare#keptBy}).</li>
 * <li>The Overworld and its stacked sky and sea bands only.</li>
 * </ul>
 */
public final class Wakeups {
	// ---- tuning ----
	/** The share of wakeups left plain: alone in the wild. */
	static final float PLAIN = 0.25F;
	/** Out cold, how near (blocks) whoever takes them must be. */
	static final double NEAR = 32.0;
	/** How far (blocks) from where they fell each kind of place may be. */
	static final double HOME_RANGE = 500.0, HOME_FOLK = 48.0, WITCH_RANGE = 600.0, GROVE_RANGE = 200.0, TEMPLE_RANGE = 400.0,
		INN_RANGE = 400.0, FISHER_RANGE = 320.0, CART_RANGE = 96.0, TROLL_RANGE = 160.0, CRYPT_RANGE = 600.0, NECROMANCER_NEAR = 64.0,
		GRAVE_RANGE = 320.0, BOUNTY_RANGE = 1500.0, BEAST_PACK = 24.0;
	/** Sold on: the chance captors who aren't orcs sell a captive to an orc camp, and how far (blocks) that camp may be. */
	static final float SOLD_CHANCE = 0.25F;
	static final double SOLD_RANGE = 1500.0;
	/** Debts: days to pay, emeralds owed to each, and the reputation lost with the place when it goes unpaid. */
	static final int DEBT_DAYS = 3, WITCH_FEE = 8, TEMPLE_FEE = 12, INN_FEE = 10, TROLL_FEE = 16, DEBT_REP = 15;
	static final long DAY = 24000L;
	/** How many heaves a cellar's chain or a slab's straps take. */
	static final int HEAVES = 12;
	/** Sleepers (a den's beasts, a vault's dead): the least and most they sleep (ticks), and how near a careless step wakes them. */
	static final int SLEEP_LEAST = 20 * 45, SLEEP_MOST = 20 * 90;
	static final double SLEEP_HEAR = 6.0;
	/** A vampire in its cellar sleeps at least this long (ticks), then till night. */
	static final int VAMPIRE_SLEEP = 20 * 60;
	/** Greetings: how long (ticks) one is waited for, and how far (blocks) the speaker may be. */
	static final int GREET_WAIT = 20 * 180;
	static final double SPEAKER_RANGE = 20.0;
	/** A drifter who lit a fire for them leaves this long (ticks) after they come round. */
	static final int DRIFTER_STAYS = 20 * 120;
	/** How often (ticks) debts and sleepers are looked at. */
	static final int EVERY = 10, DEBTS_EVERY = 100;
	/** Lines each speaker has ({@code wakeups.jaymoskingdoms.<kind>.<n>}). */
	static final int LINES = 3;

	static final String HOME = "home", WITCH = "witch", GROVE = "grove", TEMPLE = "temple", INN = "inn", FISHERS = "fishers",
		CAMPFIRE = "campfire", CART = "cart", DEN = "den", TROLL = "troll", CELLAR = "cellar", SLAB = "slab", LOOTED = "looted",
		BURIED = "buried", BOUNTY = "bounty", SOLD = "sold";
	/** The roll's wakeups (those who put them down pick the den, cellar, slab and troll first). */
	static final List<String> ROLLED = List.of(HOME, WITCH, GROVE, TEMPLE, INN, FISHERS, CAMPFIRE, CART, DEN, TROLL, SLAB, LOOTED, BURIED, BOUNTY);

	/** A hedge witch who took one in (she never turns on a player, till a debt to her goes unpaid). */
	static final String HOST_TAG = "jaymoskingdoms.wakeup_witch";
	/** One asleep in a den or a vault (no thought, no blow) till it wakes. */
	static final String SLEEPER_TAG = "jaymoskingdoms.wakeup_sleeper";
	/** A drifter who lit a fire for one found by the road. */
	static final String FIRE_TAG = "jaymoskingdoms.wakeup_drifter";

	/** The last wakeup they had (kept through the life), so the next is never the same. */
	static final AttachmentType<String> LAST = AttachmentRegistry.create(JaymosKingdoms.id("wakeup_last"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());

	/** What they owe for being taken in: whose, to which faction (-1 none), where, who, how many emeralds, and by when. */
	record Debt(String kind, int faction, long at, Optional<UUID> creditor, int owed, long due) {
		static final Codec<Debt> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("kind").forGetter(Debt::kind),
				Codec.INT.fieldOf("faction").forGetter(Debt::faction),
				Codec.LONG.fieldOf("at").forGetter(Debt::at),
				UUIDUtil.CODEC.optionalFieldOf("creditor").forGetter(Debt::creditor),
				Codec.INT.fieldOf("owed").forGetter(Debt::owed),
				Codec.LONG.fieldOf("due").forGetter(Debt::due))
			.apply(i, Debt::new));

		BlockPos pos() {
			return BlockPos.of(this.at);
		}
	}

	static final AttachmentType<List<Debt>> DEBTS = AttachmentRegistry.create(JaymosKingdoms.id("wakeup_debts"),
		builder -> builder.persistent(Debt.CODEC.listOf()).copyOnDeath());
	/** On the Overworld: the hedge witches' huts put up (packed). */
	static final AttachmentType<List<Long>> HUTS = AttachmentRegistry.create(JaymosKingdoms.id("wakeup_witch_huts"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** One to speak to them once they come round: near where, who may say it, the line's key, since when; then what (or null). */
	private record Greet(BlockPos at, Predicate<Entity> who, String key, long since, @Nullable Runnable then) {
	}

	/** One asleep: when they wake (server tick; Long.MAX_VALUE: at night), the player they took, and whether a step wakes them. */
	private record Sleeper(long wakeAt, UUID player, boolean light) {
	}

	private static final Map<UUID, Greet> GREETS = new HashMap<>();
	private static final Map<UUID, Sleeper> SLEEPERS = new HashMap<>();
	/** A stowaway and the cart they were laid in. */
	private static final Map<UUID, UUID> CARTS = new HashMap<>();
	/** A fire's drifter, and when he leaves (server tick; 0: not yet set). */
	private static final Map<UUID, Long> DRIFTERS = new HashMap<>();
	/** One sold on: the orc camp, for a word as they come round. */
	private static final Map<UUID, Integer> SOLD_TO = new HashMap<>();

	/** What a place builds or does to take them, and where they wake (null: it doesn't fit). */
	@FunctionalInterface
	private interface Way {
		@Nullable BlockPos take(Find f);
	}

	/** One looked for: the world, the player, who put them down, where they fell, whether they're dying, the dice. */
	private record Find(ServerLevel level, ServerPlayer player, @Nullable Entity by, BlockPos fell, boolean dying, RandomSource random) {
		MinecraftServer server() {
			return this.level.getServer();
		}

		/** How far (blocks) a place's folk may be: wide left for dead, right there out cold. */
		double reach(double range) {
			return this.dying ? range : Math.min(range, NEAR);
		}
	}

	private Wakeups() {
	}

	static void register() {
		PowersCompat.tellFound(Wakeups::find);
		ServerTickEvents.END_SERVER_TICK.register(Wakeups::tick);
		UseEntityCallback.EVENT.register(Wakeups::pay);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a sleeper saved asleep, and its wake lost with a restart: up it gets)
			if (entity.entityTags().contains(SLEEPER_TAG) && !SLEEPERS.containsKey(entity.getUUID()) && entity instanceof Mob mob) {
				rouse(mob, null);
			}
			if (entity.entityTags().contains(FIRE_TAG) && !DRIFTERS.containsKey(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GREETS.clear();
			SLEEPERS.clear();
			CARTS.clear();
			DRIFTERS.clear();
			SOLD_TO.clear();
		});
	}

	// ---- who finds them --------------------------------------------------------------------------------------------

	/** (Powers' {@code Mortality.FOUND}) Where {@code player}, put down by {@code by} (or nothing known), wakes and the line; null: no one. */
	static Map.@Nullable Entry<GlobalPos, String> find(ServerPlayer player, @Nullable Entity by) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Factions.level(server);
		if (player.level() != level || !overworldBand(player) || player.getRandom().nextFloat() < PLAIN) {
			return null;
		}
		Find f = new Find(level, player, by, player.blockPosition(), PowersCompat.waking(player), player.getRandom());
		String last = player.getAttached(LAST);
		// who put them down decides first, where it fits
		String first = by == null ? null : byKind(f, by);
		if (first != null && !first.equals(last)) {
			Map.Entry<GlobalPos, String> found = take(f, first);
			if (found != null) {
				return found;
			}
		}
		// else a roll of the ones that fit where they fell
		List<String> roll = new ArrayList<>(ROLLED);
		Collections.shuffle(roll, new java.util.Random(f.random().nextLong()));
		for (String kind : roll) {
			if (kind.equals(last) || kind.equals(first)) {
				continue;
			}
			if (!f.dying() && !takesOutCold(kind)) {
				continue;
			}
			Map.Entry<GlobalPos, String> found = take(f, kind);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Out cold, only those right there take them: the beasts, a vampire, the crypt's dead, looters, and the kind ones near by. */
	private static boolean takesOutCold(String kind) {
		return !kind.equals(BURIED) && !kind.equals(BOUNTY) && !kind.equals(TROLL);
	}

	/** The wakeup whoever put them down makes, or null. */
	private static @Nullable String byKind(Find f, Entity by) {
		if (beast(by)) {
			return DEN;
		}
		if (Vampires.isVampire(by) || NpcVampires.bleeder(by)) {
			return CELLAR;
		}
		if (by instanceof com.jaymoskingdoms.creatures.Troll) {
			return TROLL;
		}
		if (by.is(EntityTypeTags.UNDEAD) && necromancy(f)) {
			return SLAB;
		}
		return null;
	}

	/** The wakeup {@code kind} for them, done; null if it doesn't fit. */
	private static Map.@Nullable Entry<GlobalPos, String> take(Find f, String kind) {
		Way way = switch (kind) {
			case HOME -> Wakeups::home;
			case WITCH -> Wakeups::witch;
			case GROVE -> Wakeups::grove;
			case TEMPLE -> Wakeups::temple;
			case INN -> Wakeups::inn;
			case FISHERS -> Wakeups::fishers;
			case CAMPFIRE -> Wakeups::campfire;
			case CART -> Wakeups::cart;
			case DEN -> Wakeups::den;
			case TROLL -> Wakeups::troll;
			case CELLAR -> Wakeups::cellar;
			case SLAB -> Wakeups::slab;
			case LOOTED -> Wakeups::looted;
			case BURIED -> Wakeups::buried;
			case BOUNTY -> Wakeups::bounty;
			default -> null;
		};
		if (way == null) {
			return null;
		}
		BlockPos at;
		try {
			at = way.take(f);
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The {} wakeup failed for {}", kind, f.player().getScoreboardName(), e);
			return null;
		}
		if (at == null) {
			return null;
		}
		f.player().setAttached(LAST, kind);
		JaymosKingdoms.LOGGER.info("{} wakes ({}) at {}", f.player().getScoreboardName(), kind, at.toShortString());
		return Map.entry(GlobalPos.of(f.level().dimension(), at), kind);
	}

	// ---- the kind ones ---------------------------------------------------------------------------------------------

	/** Carried home to their own bed by their family (MCA), or by a pet of theirs that stayed by them. */
	private static @Nullable BlockPos home(Find f) {
		ServerPlayer player = f.player();
		ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn == null || respawn.respawnData().dimension() != f.level().dimension() || !kindTakes(player)) {
			return null;
		}
		BlockPos bed = respawn.respawnData().pos();
		if (Raids.horizontal(bed, f.fell()) > HOME_RANGE * HOME_RANGE || !Loaded.made(f.level(), bed)
			|| !(f.level().getBlockState(bed).getBlock() instanceof BedBlock)) {
			return null;
		}
		// (their family about the house; out cold, one of them right there)
		Villager kin = nearest(f.level(), Villager.class, f.dying() ? bed : f.fell(), f.dying() ? HOME_FOLK : NEAR,
			v -> McaCompat.family(v, player));
		boolean pet = f.dying() && !f.level().getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(NEAR),
			a -> a.isAlive() && a.isTame() && a.isOwnedBy(player)).isEmpty();
		if (kin == null && !pet) {
			return null;
		}
		CaptiveCare.keptBy(player, CaptiveCare.VILLAGE);
		BlockPos at = Construction.standable(f.level(), bed, 3);
		greet(player, bed, e -> e instanceof Villager v && McaCompat.family(v, player), HOME, () -> BedRest.lay(player, bed));
		return at;
	}

	/** A hedge witch's hut in the woods or the swamp: one she has, else one put up now; she wants paying. */
	private static @Nullable BlockPos witch(Find f) {
		Holder<Biome> biome = f.level().getBiome(f.fell());
		if (!kindTakes(f.player()) || !(biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA)
			|| biome.is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags.IS_SWAMP))) {
			return null;
		}
		ServerLevel level = f.level();
		BlockPos hut = null;
		double best = f.reach(WITCH_RANGE) * f.reach(WITCH_RANGE);
		for (long packed : level.getAttachedOrElse(HUTS, List.<Long>of())) {
			BlockPos h = BlockPos.of(packed);
			double d = Raids.horizontal(h, f.fell());
			if (d < best && Loaded.made(level, h)) {
				best = d;
				hut = h;
			}
		}
		if (hut == null) {
			if (!f.dying()) {
				return null;
			}
			BlockPos site = spot(level, f.fell(), 24, 64, f.random());
			if (site == null) {
				return null;
			}
			hut = buildHut(level, site);
			List<Long> huts = new ArrayList<>(level.getAttachedOrElse(HUTS, List.<Long>of()));
			huts.add(hut.asLong());
			level.setAttached(HUTS, huts);
		}
		Witch witch = nearest(level, Witch.class, hut, 24.0, w -> w.entityTags().contains(HOST_TAG));
		if (witch == null) {
			witch = EntityTypes.WITCH.spawn(level, hut.offset(2, -1, -1), EntitySpawnReason.EVENT);
			if (witch == null) {
				return null;
			}
			witch.addTag(HOST_TAG);
			witch.setPersistenceRequired();
		}
		CaptiveCare.keptBy(f.player(), CaptiveCare.HAVEN);
		owe(f.player(), WITCH, -1, hut, witch.getUUID(), WITCH_FEE);
		UUID her = witch.getUUID();
		greet(f.player(), hut, e -> e.getUUID().equals(her), WITCH, null);
		return hut;
	}

	/** A druid of a grove near by takes them in among the trees. */
	private static @Nullable BlockPos grove(Find f) {
		if (!kindTakes(f.player())) {
			return null;
		}
		Villager druid = nearest(f.level(), Villager.class, f.fell(), f.reach(GROVE_RANGE), Groves::is);
		if (druid == null) {
			return null;
		}
		CaptiveCare.keptBy(f.player(), CaptiveCare.HAVEN);
		greet(f.player(), druid.blockPosition(), Groves::is, GROVE, null);
		return Construction.standable(f.level(), druid.blockPosition().offset(2, 0, 0), 4);
	}

	/** A temple's infirmary (a great temple, or a town's cleric and brewing stand); the temple wants paying. */
	private static @Nullable BlockPos temple(Find f) {
		if (!kindTakes(f.player())) {
			return null;
		}
		ServerLevel level = f.level();
		MinecraftServer server = f.server();
		String world = level.dimension().identifier().toString();
		BlockPos at = null;
		int faction = -1;
		double best = f.reach(TEMPLE_RANGE) * f.reach(TEMPLE_RANGE);
		for (Temples.Temple t : Temples.all(server)) {
			if (t.kind() != Temples.GREAT || !world.equals(t.world()) || !Loaded.made(level, t.altar())) {
				continue;
			}
			double d = Raids.horizontal(t.altar(), f.fell());
			Faction owner = t.faction() >= 0 ? Factions.get(server, t.faction()) : null;
			if (d < best && (owner == null || Reputation.get(f.player(), owner.id()) > Reputation.HOSTILE)) {
				best = d;
				at = t.altar();
				faction = t.faction();
			}
		}
		if (at == null) {
			// (a town's cleric: their brewing stand, in a town that doesn't hate them)
			Optional<BlockPos> stand = level.getPoiManager().findClosest(type -> type.is(PoiTypes.CLERIC), f.fell(), (int)f.reach(TEMPLE_RANGE),
				PoiManager.Occupancy.ANY);
			if (stand.isEmpty() || !Loaded.made(level, stand.get())) {
				return null;
			}
			Faction town = Factions.around(server, level, stand.get(), 160.0);
			if (town == null || town.is(FactionType.BARBARIAN) || Reputation.get(f.player(), town.id()) <= Reputation.HOSTILE) {
				return null;
			}
			at = stand.get();
			faction = town.id();
		}
		BlockPos spot = Construction.standable(level, at, 5);
		CaptiveCare.keptBy(f.player(), CaptiveCare.VILLAGE);
		owe(f.player(), TEMPLE, faction, spot, null, TEMPLE_FEE);
		greet(f.player(), spot, Wakeups::healer, TEMPLE, null);
		return spot;
	}

	/** A wayside inn whose keeper is in: a bed there; the inn wants paying. */
	private static @Nullable BlockPos inn(Find f) {
		if (!kindTakes(f.player())) {
			return null;
		}
		ServerLevel level = f.level();
		BlockPos keeperAt = null;
		double best = f.reach(INN_RANGE) * f.reach(INN_RANGE);
		for (WaysideInns.Inn inn : level.getAttachedOrElse(WaysideInns.INNS, Map.<String, WaysideInns.Inn>of()).values()) {
			if (inn.at() == Roads.NONE || inn.gone() != WaysideInns.PRESENT) {
				continue;
			}
			BlockPos at = BlockPos.of(inn.at());
			double d = Raids.horizontal(at, f.fell());
			if (d < best && Loaded.made(level, at)) {
				best = d;
				keeperAt = at;
			}
		}
		if (keeperAt == null || !f.dying() && nearest(level, Villager.class, f.fell(), NEAR, Wakeups::innkeeper) == null) {
			return null;
		}
		BlockPos bed = bedNear(level, keeperAt, 16, f.random());
		BlockPos spot = bed != null ? Construction.standable(level, bed, 2) : Construction.standable(level, keeperAt, 4);
		Faction court = WaysideInns.owner(f.server(), keeperAt, 64.0);
		CaptiveCare.keptBy(f.player(), CaptiveCare.VILLAGE);
		owe(f.player(), INN, court == null ? -1 : court.id(), keeperAt, null, INN_FEE);
		ServerPlayer player = f.player();
		greet(player, spot, Wakeups::innkeeper, INN, bed == null ? null : () -> BedRest.lay(player, bed));
		return spot;
	}

	/** Drowned or washed up: fisherfolk of a coastal village that doesn't mind them pull them out and put them in a bed. */
	private static @Nullable BlockPos fishers(Find f) {
		String cause = PowersCompat.wakeCause(f.player());
		boolean wet = "drowning".equals(cause) || "sea".equals(cause) || f.player().isInWater() || water(f.level().getBiome(f.fell()));
		if (!wet || !kindTakes(f.player())) {
			return null;
		}
		MinecraftServer server = f.server();
		Faction home = null;
		double best = f.reach(FISHER_RANGE) * f.reach(FISHER_RANGE);
		for (Faction fac : Factions.all(server)) {
			if (fac.fallen() || fac.is(FactionType.BARBARIAN) || fac.seat() == null || Reputation.get(f.player(), fac.id()) < Reputation.WELCOME) {
				continue;
			}
			double d = Raids.horizontal(fac.seat(), f.fell());
			if (d < best && Loaded.made(f.level(), fac.seat()) && coastal(f.level(), fac.seat())) {
				best = d;
				home = fac;
			}
		}
		if (home == null) {
			return null;
		}
		BlockPos bed = bedNear(f.level(), home.seat(), 64, f.random());
		if (bed == null) {
			return null;
		}
		boolean haven = Havens.is(server, home);
		CaptiveCare.keptBy(f.player(), haven ? CaptiveCare.HAVEN : CaptiveCare.VILLAGE);
		ServerPlayer player = f.player();
		greet(player, bed, e -> e instanceof Villager v && !v.isBaby(), FISHERS, () -> BedRest.lay(player, bed));
		return Construction.standable(f.level(), bed, 2);
	}

	/** A drifter on the road lights a fire by them, sits them up and feeds them, then goes on his way. */
	private static @Nullable BlockPos campfire(Find f) {
		if (!McaCompat.LOADED || !kindTakes(f.player())) {
			return null;
		}
		ServerLevel level = f.level();
		Villager drifter = nearest(level, Villager.class, f.fell(), NEAR, Drifters::unhired);
		BlockPos site = spot(level, f.fell(), 3, 10, f.random());
		if (site == null || drifter == null && !f.dying()) {
			return null;
		}
		level.setBlockAndUpdate(site, Blocks.CAMPFIRE.defaultBlockState());
		if (drifter == null) {
			drifter = Drifters.make(level, Vec3.atBottomCenterOf(Construction.standable(level, site.east(2), 3)), null, Veterans.GREEN,
				level.getGameTime());
			if (drifter == null) {
				level.removeBlock(site, false);
				return null;
			}
			drifter.addTag(FIRE_TAG);
			DRIFTERS.put(drifter.getUUID(), 0L);
		}
		CaptiveCare.keptBy(f.player(), CaptiveCare.TRAVELLER);
		UUID him = drifter.getUUID();
		ServerPlayer player = f.player();
		greet(player, site, e -> e.getUUID().equals(him), CAMPFIRE, () -> {
			give(player, new ItemStack(Items.BREAD, 2));
			DRIFTERS.computeIfPresent(him, (k, v) -> (long)player.level().getServer().getTickCount() + DRIFTER_STAYS);
		});
		return Construction.standable(level, site.west(2), 3);
	}

	/** Laid in the back of a caravan's cart going by; they ride on with it. */
	private static @Nullable BlockPos cart(Find f) {
		if (!kindTakes(f.player())) {
			return null;
		}
		Wagon wagon = nearest(f.level(), Wagon.class, f.fell(), f.reach(CART_RANGE),
			w -> w.entityTags().contains(Caravans.TAG) && (w.kind() == Wagon.CART || w.kind() == Wagon.HANDCART) && w.getPassengers().isEmpty());
		if (wagon == null) {
			return null;
		}
		CaptiveCare.keptBy(f.player(), CaptiveCare.TRAVELLER);
		CARTS.put(f.player().getUUID(), wagon.getUUID());
		greet(f.player(), wagon.blockPosition(), e -> e.entityTags().contains(Caravans.TAG) && e instanceof Villager, CART, null);
		return Construction.standable(f.level(), wagon.blockPosition(), 3);
	}

	// ---- the bad ones ----------------------------------------------------------------------------------------------

	/** Dragged to a beast's den: their gear among the bones, the beasts asleep round them till a careless step or time wakes them. */
	private static @Nullable BlockPos den(Find f) {
		ServerLevel level = f.level();
		Mob beast = f.by() instanceof Mob m && beast(m) && m.isAlive() && m.level() == level ? m
			: nearest(level, Mob.class, f.fell(), NEAR, m -> beast(m) && !(m instanceof TamableAnimal t && t.isTame()));
		if (beast == null) {
			return null;
		}
		BlockPos site = spot(level, f.fell(), 8, 24, f.random());
		if (site == null) {
			return null;
		}
		// a hollow scraped out two deep, its floor bare earth
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
					continue;
				}
				for (int dy = 0; dy <= 2; dy++) {
					level.removeBlock(site.offset(dx, -dy + 1, dz), false);
				}
				level.setBlockAndUpdate(site.offset(dx, -2, dz), Blocks.COARSE_DIRT.defaultBlockState());
			}
		}
		BlockPos floor = site.below();
		List<ItemStack> gear = strip(f.player(), null);
		for (ItemStack stack : gear) {
			drop(level, floor, stack, f.random());
		}
		for (int i = 0; i < 3 + f.random().nextInt(4); i++) {
			drop(level, floor, new ItemStack(Items.BONE), f.random());
		}
		// the beasts lie down round them
		List<Mob> pack = new ArrayList<>();
		pack.add(beast);
		for (Mob m : level.getEntitiesOfClass(Mob.class, beast.getBoundingBox().inflate(BEAST_PACK),
			m -> m != beast && m.isAlive() && m.getType() == beast.getType() && !(m instanceof TamableAnimal t && t.isTame()))) {
			if (pack.size() < 3) {
				pack.add(m);
			}
		}
		long now = f.server().getTickCount();
		for (int i = 0; i < pack.size(); i++) {
			Mob m = pack.get(i);
			Direction side = Direction.from2DDataValue(i);
			m.teleportTo(floor.getX() + 0.5 + side.getStepX() * 1.5, floor.getY(), floor.getZ() + 0.5 + side.getStepZ() * 1.5);
			sleep(m, now + SLEEP_LEAST + f.random().nextInt(SLEEP_MOST - SLEEP_LEAST), f.player(), true);
		}
		return floor;
	}

	/** Penned by a troll near its hold till they pay its toll; their gear left on them. */
	private static @Nullable BlockPos troll(Find f) {
		if (!f.dying()) {
			return null;
		}
		ServerLevel level = f.level();
		BlockPos hold = null;
		double best = TROLL_RANGE * TROLL_RANGE;
		for (long packed : level.getAttachedOrElse(TrollHolds.HOLDS, List.<Long>of())) {
			BlockPos h = BlockPos.of(packed);
			double d = Raids.horizontal(h, f.fell());
			if (d < best && Loaded.made(level, h)) {
				best = d;
				hold = h;
			}
		}
		if (hold == null) {
			return null;
		}
		BlockPos site = spot(level, hold, 6, 14, f.random());
		if (site == null) {
			return null;
		}
		// a pen of stakes, its gate tied shut
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				BlockPos p = site.offset(dx, 0, dz);
				level.removeBlock(p, false);
				level.removeBlock(p.above(), false);
				if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
					BlockState post = dx == 0 && dz == 2
						? Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH)
						: Blocks.SPRUCE_FENCE.defaultBlockState();
					level.setBlockAndUpdate(p, post);
				}
			}
		}
		owe(f.player(), TROLL, -1, hold, null, TROLL_FEE);
		greet(f.player(), site, e -> e instanceof com.jaymoskingdoms.creatures.Troll, TROLL, null);
		return site;
	}

	/** A vampire's cellar: chained in the dark, bled, their gear in a chest there, the vampire asleep in the corner till night. */
	private static @Nullable BlockPos cellar(Find f) {
		ServerLevel level = f.level();
		Mob vampire = f.by() instanceof Mob m && (Vampires.isVampire(m) || NpcVampires.bleeder(m)) && m.isAlive() && m.level() == level ? m
			: nearest(level, Mob.class, f.fell(), NEAR, m -> Vampires.isVampire(m) || NpcVampires.bleeder(m));
		if (vampire == null) {
			return null;
		}
		BlockPos room = vault(level, f, Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
		if (room == null) {
			return null;
		}
		chest(level, room.offset(2, 0, 2), strip(f.player(), null), f.random());
		level.setBlockAndUpdate(room.above(2).north(), Blocks.IRON_CHAIN.defaultBlockState());
		vampire.teleportTo(room.getX() - 1.5, room.getY(), room.getZ() + 2.5);
		sleep(vampire, Long.MAX_VALUE, f.player(), false);
		// (bled: weak and slow a good while)
		f.player().addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 300, 0));
		f.player().addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20 * 120, 0));
		PowersCompat.strap(f.player(), room, HEAVES, null);
		return room;
	}

	/** A necromancer's slab in a vault under the ground: strapped down, their gear in a chest, his dead asleep along the walls. */
	private static @Nullable BlockPos slab(Find f) {
		if (!necromancy(f) || !f.dying() && nearest(f.level(), Mob.class, f.fell(), NEAR, m -> m.is(EntityTypeTags.UNDEAD)) == null) {
			return null;
		}
		ServerLevel level = f.level();
		BlockPos room = vault(level, f, Blocks.STONE_BRICKS.defaultBlockState(), Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
		if (room == null) {
			return null;
		}
		level.setBlockAndUpdate(room, Blocks.POLISHED_ANDESITE.defaultBlockState());
		level.setBlockAndUpdate(room.offset(-2, 0, -2), Blocks.SOUL_LANTERN.defaultBlockState());
		chest(level, room.offset(2, 0, 2), strip(f.player(), null), f.random());
		long now = f.server().getTickCount();
		for (int i = 0; i < 2; i++) {
			BlockPos at = room.offset(i == 0 ? -2 : 2, 0, i == 0 ? 1 : -1);
			Mob dead = (f.random().nextBoolean() ? EntityTypes.ZOMBIE : EntityTypes.SKELETON).spawn(level, at, EntitySpawnReason.EVENT);
			if (dead != null) {
				dead.setPersistenceRequired();
				sleep(dead, now + SLEEP_LEAST + f.random().nextInt(SLEEP_MOST - SLEEP_LEAST), f.player(), false);
			}
		}
		BlockPos on = room.above();
		PowersCompat.strap(f.player(), on, HEAVES, null);
		return on;
	}

	/** Looted where they lay: their things carried off to the looters' camp, tracks leading there. */
	private static @Nullable BlockPos looted(Find f) {
		ServerLevel level = f.level();
		if (!f.dying() && nearest(level, Mob.class, f.fell(), NEAR, m -> Looters.is(m) || Outlaws.is(m)) == null) {
			return null;
		}
		TakenGear.Home home = Looters.nearestHome(level, f.fell());
		BlockPos camp = home == null ? null : TakenGear.homeSpot(f.server(), home);
		if (camp == null || !Loaded.made(level, camp)) {
			return null;
		}
		Faction owners = Factions.get(f.server(), home.id());
		String by = owners == null ? "" : owners.name();
		List<ItemStack> gear = strip(f.player(), by);
		chest(level, Construction.standable(level, camp, 6), gear, f.random());
		BlockPos at = Construction.standable(level, f.fell(), 4);
		tracks(level, at, camp);
		return at;
	}

	/** Buried for dead by a village that doesn't like them: in the ground under a mound outside it, with their gear. */
	private static @Nullable BlockPos buried(Find f) {
		MinecraftServer server = f.server();
		Faction village = null;
		double best = GRAVE_RANGE * GRAVE_RANGE;
		for (Faction fac : Factions.all(server)) {
			if (fac.fallen() || fac.is(FactionType.BARBARIAN) || fac.seat() == null) {
				continue;
			}
			int rep = Reputation.get(f.player(), fac.id());
			double d = Raids.horizontal(fac.seat(), f.fell());
			if (rep < Reputation.WELCOME && rep > Reputation.HOSTILE && d < best && Loaded.made(f.level(), fac.seat())) {
				best = d;
				village = fac;
			}
		}
		if (village == null) {
			return null;
		}
		ServerLevel level = f.level();
		BlockPos site = spot(level, village.seat(), 32, 56, f.random());
		if (site == null) {
			return null;
		}
		// a grave two deep: room for the body, earth over it, a mound on top
		BlockPos feet = site.below(3);
		level.setBlockAndUpdate(feet, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(feet.above(), Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(feet.below(), Blocks.DIRT.defaultBlockState());
		level.setBlockAndUpdate(feet.above(2), Blocks.DIRT.defaultBlockState());
		level.setBlockAndUpdate(site.below(), Blocks.COARSE_DIRT.defaultBlockState());
		level.setBlockAndUpdate(site, Blocks.COARSE_DIRT.defaultBlockState());
		level.setBlockAndUpdate(site.north(), Blocks.ROOTED_DIRT.defaultBlockState());
		return feet;
	}

	/** Named outlaw by a realm near by: its bounty men take them in to its cells. */
	private static @Nullable BlockPos bounty(Find f) {
		MinecraftServer server = f.server();
		Faction realm = null;
		double best = BOUNTY_RANGE * BOUNTY_RANGE;
		for (Faction fac : Factions.all(server)) {
			if (fac.fallen() || !fac.type().isRealm() || fac.seat() == null || !Theft.outlaw(f.player(), fac.id())) {
				continue;
			}
			double d = Raids.horizontal(fac.seat(), f.fell());
			if (d < best) {
				best = d;
				realm = fac;
			}
		}
		if (realm == null) {
			return null;
		}
		BlockPos cell = Hearings.takeInCold(f.level(), f.player(), realm, null);
		CaptiveCare.keptBy(f.player(), CaptiveCare.realmKeeper(server, realm));
		return cell;
	}

	// ---- sold on (from Captors) ------------------------------------------------------------------------------------

	/**
	 * Captors who aren't orcs may sell a captive on to the slave pens of an orc camp within {@link #SOLD_RANGE} of theirs
	 * ({@link #SOLD_CHANCE}; never twice in a row): that camp, or null to keep them.
	 */
	static @Nullable Faction soldOn(ServerPlayer player, Faction captors) {
		MinecraftServer server = player.level().getServer();
		if (Camps.orc(server, captors.id()) || SOLD.equals(player.getAttached(LAST)) || player.getRandom().nextFloat() >= SOLD_CHANCE
			|| !PowersCompat.waking(player)) {
			return null;
		}
		Faction best = null;
		double bestD = SOLD_RANGE * SOLD_RANGE;
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			if (f.fallen() || f.seat() == null || !Camps.orc(server, f.id())) {
				continue;
			}
			double d = Raids.horizontal(f.seat(), captors.seat());
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		if (best != null) {
			player.setAttached(LAST, SOLD);
			SOLD_TO.put(player.getUUID(), best.id());
			greet(player, best.seat(), e -> e instanceof LivingEntity l && Orcs.isOrc(l), SOLD, null);
			JaymosKingdoms.LOGGER.info("{} was sold on by {} to {}", player.getScoreboardName(), captors.name(), best.name());
		}
		return best;
	}

	// ---- debts -----------------------------------------------------------------------------------------------------

	private static void owe(ServerPlayer player, String kind, int faction, BlockPos at, @Nullable UUID creditor, int emeralds) {
		List<Debt> debts = new ArrayList<>(player.getAttachedOrElse(DEBTS, List.<Debt>of()));
		long due = player.level().getGameTime() + DEBT_DAYS * DAY;
		debts.add(new Debt(kind, faction, at.asLong(), Optional.ofNullable(creditor), emeralds, due));
		player.setAttached(DEBTS, debts);
	}

	/** Whether {@code who} is the one {@code debt} is owed to. */
	private static boolean creditor(Debt debt, Entity who) {
		if (debt.creditor().isPresent()) {
			return debt.creditor().get().equals(who.getUUID());
		}
		double near = who.blockPosition().distSqr(debt.pos());
		return switch (debt.kind()) {
			case TEMPLE -> healer(who) && near <= 64.0 * 64.0;
			case INN -> innkeeper(who) && near <= 32.0 * 32.0;
			case TROLL -> who instanceof com.jaymoskingdoms.creatures.Troll && near <= 64.0 * 64.0;
			default -> false;
		};
	}

	/** Talking to one they owe, with emeralds on them: paid, as much as they have. */
	private static InteractionResult pay(Player player, Level level, InteractionHand hand, Entity target, net.minecraft.world.phys.@Nullable EntityHitResult hit) {
		if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server) || hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
			return InteractionResult.PASS;
		}
		List<Debt> debts = sp.getAttached(DEBTS);
		if (debts == null || debts.isEmpty()) {
			return InteractionResult.PASS;
		}
		for (int i = 0; i < debts.size(); i++) {
			Debt debt = debts.get(i);
			if (!creditor(debt, target)) {
				continue;
			}
			int paid = takeEmeralds(sp, debt.owed());
			List<Debt> left = new ArrayList<>(debts);
			if (paid <= 0) {
				Speech.sayTo(server, target, sp, Component.translatable("wakeups.jaymoskingdoms.debt.owe", debt.owed()), Speech.GOLD);
				return InteractionResult.PASS;
			}
			int owed = debt.owed() - paid;
			if (owed <= 0) {
				left.remove(i);
				Speech.sayTo(server, target, sp, Component.translatable("wakeups.jaymoskingdoms.debt.paid"), Speech.GOLD);
			} else {
				left.set(i, new Debt(debt.kind(), debt.faction(), debt.at(), debt.creditor(), owed, debt.due()));
				Speech.sayTo(server, target, sp, Component.translatable("wakeups.jaymoskingdoms.debt.part", owed), Speech.GOLD);
			}
			sp.setAttached(DEBTS, left);
			server.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.6F, 1.4F);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** Up to {@code most} emeralds out of {@code player}'s inventory; how many. */
	private static int takeEmeralds(ServerPlayer player, int most) {
		Inventory inv = player.getInventory();
		int taken = 0;
		for (int i = 0; i < inv.getContainerSize() && taken < most; i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(Items.EMERALD)) {
				int n = Math.min(stack.getCount(), most - taken);
				stack.shrink(n);
				taken += n;
			}
		}
		return taken;
	}

	/** A debt gone unpaid past its day: the place thinks less of them, the witch turns, the troll comes to collect. */
	private static void overdue(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<Debt> debts = player.getAttached(DEBTS);
			if (debts == null || debts.isEmpty()) {
				continue;
			}
			List<Debt> left = new ArrayList<>();
			boolean changed = false;
			for (Debt debt : debts) {
				if (now < debt.due()) {
					left.add(debt);
					continue;
				}
				if (!collect(server, level, player, debt)) {
					// (the witch not about yet: she turns when she is)
					left.add(debt);
					continue;
				}
				changed = true;
			}
			if (changed) {
				if (left.isEmpty()) {
					player.removeAttached(DEBTS);
				} else {
					player.setAttached(DEBTS, left);
				}
			}
		}
	}

	/** What an unpaid debt brings; false if it must wait (the one owed not about). */
	private static boolean collect(MinecraftServer server, ServerLevel level, ServerPlayer player, Debt debt) {
		Faction f = debt.faction() >= 0 ? Factions.get(server, debt.faction()) : null;
		if (f != null) {
			Reputation.change(player, f, -DEBT_REP);
		}
		switch (debt.kind()) {
			case WITCH -> {
				Entity her = debt.creditor().map(level::getEntity).orElse(null);
				if (her == null) {
					return false;
				}
				her.removeTag(HOST_TAG);
				if (her instanceof Mob witch && player.level() == level && witch.distanceTo(player) < 32.0F) {
					witch.setTarget(player);
				}
			}
			case TROLL -> {
				if (player.level() != level || !player.isAlive() || player.isSpectator() || !overworldBand(player)) {
					return false;
				}
				BlockPos from = spot(level, player.blockPosition(), 16, 28, player.getRandom());
				if (from == null) {
					return false;
				}
				com.jaymoskingdoms.creatures.Troll troll = com.jaymoskingdoms.creatures.Creatures.TROLL.spawn(level, from, EntitySpawnReason.EVENT);
				if (troll == null) {
					return false;
				}
				troll.setTarget(player);
				Speech.say(level, troll, Component.translatable("wakeups.jaymoskingdoms.debt.troll"), Speech.GOLD, 32.0);
			}
			default -> {
			}
		}
		JaymosKingdoms.LOGGER.info("{} never paid the {} ({} emeralds)", player.getScoreboardName(), debt.kind(), debt.owed());
		return true;
	}

	/** Whether {@code attacker} leaves {@code target} be (ThrallTargetMixin): a hedge witch who took one in, a troll owed its toll, one asleep. */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (attacker.entityTags().contains(SLEEPER_TAG)) {
			return true;
		}
		if (attacker instanceof Witch && target instanceof Player && attacker.entityTags().contains(HOST_TAG)) {
			return true;
		}
		if (attacker instanceof com.jaymoskingdoms.creatures.Troll && target instanceof Player player) {
			for (Debt d : player.getAttachedOrElse(DEBTS, List.<Debt>of())) {
				if (TROLL.equals(d.kind()) && player.level().getGameTime() < d.due()) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code passenger} may ride {@code wagon} though it isn't a seat (Wagon): one laid in the cart they wake in. */
	public static boolean stowaway(Entity passenger, Entity wagon) {
		UUID cart = CARTS.get(passenger.getUUID());
		return cart != null && cart.equals(wagon.getUUID());
	}

	// ---- the ticking -----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % DEBTS_EVERY == 0) {
			overdue(server);
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long now = server.getTickCount();
		greetings(server, now);
		sleepers(server, now);
		carts(server);
		drifters(server, now);
	}

	private static void greet(ServerPlayer player, BlockPos at, Predicate<Entity> who, String key, @Nullable Runnable then) {
		GREETS.put(player.getUUID(), new Greet(at.immutable(), who, key, player.level().getServer().getTickCount(), then));
	}

	/** Each found, once they've come round: the one who took them in has a word (and lays them in the bed). */
	private static void greetings(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Greet>> it = GREETS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Greet> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Greet g = e.getValue();
			if (player == null || !player.isAlive() || now - g.since() > GREET_WAIT) {
				it.remove();
				continue;
			}
			if (Downed.isDowned(player) || player.isPassenger() && !CARTS.containsKey(player.getUUID())
				|| player.blockPosition().distSqr(g.at()) > 48.0 * 48.0) {
				continue;
			}
			it.remove();
			if (g.then() != null) {
				try {
					g.then().run();
				} catch (RuntimeException ex) {
					JaymosKingdoms.LOGGER.warn("A wakeup's greeting failed for {}", player.getScoreboardName(), ex);
				}
			}
			ServerLevel level = player.level();
			Entity speaker = nearest(level, Entity.class, player.blockPosition(), SPEAKER_RANGE, g.who());
			if (speaker != null) {
				if (speaker instanceof Mob mob) {
					mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				}
				Speech.tell(level, speaker, player, Component.translatable("wakeups.jaymoskingdoms." + g.key() + "." + level.getRandom().nextInt(LINES)),
					Speech.WHITE);
				List<Debt> debts = player.getAttachedOrElse(DEBTS, List.<Debt>of());
				if (!debts.isEmpty() && debts.get(debts.size() - 1).kind().equals(g.key())) {
					Speech.tell(level, speaker, player, Component.translatable("wakeups.jaymoskingdoms.debt.ask", debts.get(debts.size() - 1).owed(), DEBT_DAYS),
						Speech.GOLD);
				}
			}
		}
		SOLD_TO.keySet().removeIf(id -> !GREETS.containsKey(id));
	}

	private static void sleep(Mob mob, long wakeAt, ServerPlayer player, boolean light) {
		mob.setTarget(null);
		mob.getNavigation().stop();
		mob.setNoAi(true);
		mob.addTag(SLEEPER_TAG);
		SLEEPERS.put(mob.getUUID(), new Sleeper(wakeAt, player.getUUID(), light));
	}

	/** Up it gets, and after them if they're near. */
	private static void rouse(Mob mob, @Nullable ServerPlayer player) {
		mob.setNoAi(false);
		mob.removeTag(SLEEPER_TAG);
		if (player != null && player.isAlive() && player.level() == mob.level() && mob.distanceTo(player) < 24.0F) {
			mob.setTarget(player);
		}
	}

	/** The den's beasts and the vault's dead, woken by time, a careless step near, a blow, or (a vampire) the night. */
	private static void sleepers(MinecraftServer server, long now) {
		if (SLEEPERS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (Iterator<Map.Entry<UUID, Sleeper>> it = SLEEPERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Sleeper> e = it.next();
			Sleeper s = e.getValue();
			if (!(level.getEntity(e.getKey()) instanceof Mob mob) || !mob.isAlive()) {
				if (level.getEntity(e.getKey()) == null && now - Math.min(s.wakeAt(), now) > SLEEP_MOST) {
					it.remove();
				}
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(s.player());
			boolean woke = mob.hurtTime > 0;
			if (s.wakeAt() == Long.MAX_VALUE) {
				// (a vampire: once its guest has lain a while, at night)
				woke |= NightTrouble.night(level) && player != null && !Downed.isDowned(player) && mob.tickCount > VAMPIRE_SLEEP;
			} else {
				woke |= now >= s.wakeAt();
			}
			if (s.light() && player != null && player.level() == level && !Downed.isDowned(player) && !player.isShiftKeyDown()
				&& mob.distanceTo(player) < SLEEP_HEAR && player.getDeltaMovement().horizontalDistanceSqr() > 0.003) {
				woke = true;
			}
			if (woke) {
				it.remove();
				rouse(mob, player);
			}
		}
	}

	/** A stowaway laid by their cart rides in it (Wagon lets them on); off it, they're done with it. */
	private static void carts(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, UUID>> it = CARTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, UUID> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive()) {
				it.remove();
				continue;
			}
			Entity wagon = player.level().getEntity(e.getValue());
			if (wagon == null || !wagon.isAlive()) {
				it.remove();
				continue;
			}
			if (player.getVehicle() == wagon) {
				continue;
			}
			if (player.isPassenger() || player.distanceTo(wagon) > 6.0F || !GREETS.containsKey(player.getUUID()) && !Downed.isDowned(player)) {
				// (got down, or was never laid in it)
				if (!Downed.isDowned(player)) {
					it.remove();
				}
				continue;
			}
			player.startRiding(wagon, true, true);
		}
	}

	/** A fire's drifter goes on his way a while after they come round (unless they took him on). */
	private static void drifters(MinecraftServer server, long now) {
		if (DRIFTERS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (Iterator<Map.Entry<UUID, Long>> it = DRIFTERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			Entity him = level.getEntity(e.getKey());
			if (him == null) {
				if (e.getValue() > 0 && now > e.getValue()) {
					it.remove();
				}
				continue;
			}
			if (!Drifters.unhired(him)) {
				him.removeTag(FIRE_TAG);
				it.remove();
				continue;
			}
			if (e.getValue() > 0 && now > e.getValue()) {
				it.remove();
				him.discard();
			}
		}
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	/** Whether {@code player} is in the Overworld or its sky and sea bands (not the stacked Nether, End or Aether). */
	private static boolean overworldBand(ServerPlayer player) {
		ResourceKey<Level> realm = Stacked.realm(player);
		return realm != Level.NETHER && realm != Level.END && !"aether".equals(realm.identifier().getNamespace());
	}

	/** Kind folk don't take in one of the walking dead who doesn't pass for living (as the village shelter). */
	private static boolean kindTakes(ServerPlayer player) {
		return !Heritage.is(player, Heritage.Kind.HOLLOW) || Prejudice.passesAsHuman(player);
	}

	private static boolean beast(Entity e) {
		if (e instanceof Wolf wolf) {
			return !wolf.isTame();
		}
		if (e instanceof PolarBear) {
			return true;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
		return e instanceof Mob && !(e instanceof TamableAnimal t && t.isTame()) && (path.contains("bear") || path.contains("wolf"));
	}

	/** Near a crypt still standing, or a necromancer about. */
	private static boolean necromancy(Find f) {
		for (Necropolis.Crypt c : f.level().getAttachedOrElse(Necropolis.CRYPTS, List.<Necropolis.Crypt>of())) {
			if (!c.done() && Raids.horizontal(c.hall(), f.fell()) <= CRYPT_RANGE * CRYPT_RANGE) {
				return true;
			}
		}
		return nearest(f.level(), GreatNecromancer.class, f.fell(), NECROMANCER_NEAR, n -> true) != null;
	}

	private static boolean healer(Entity e) {
		return e instanceof Villager v && (TownTrades.healer(v) || v.getVillagerData().profession().is(VillagerProfession.CLERIC));
	}

	private static boolean innkeeper(Entity e) {
		return e instanceof Villager && e.entityTags().contains(WaysideInns.TAG);
	}

	private static boolean water(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_RIVER);
	}

	/** A seat by the sea: open water or a beach within a short walk of it. */
	private static boolean coastal(ServerLevel level, BlockPos seat) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			for (int r = 0; r <= 48; r += 24) {
				BlockPos p = seat.relative(d, r);
				if (Loaded.made(level, p) && water(level.getBiome(p))) {
					return true;
				}
			}
		}
		return false;
	}

	/** The nearest loaded {@code type} within {@code range} of {@code at} that {@code ok} likes, or null. */
	private static <T extends Entity> @Nullable T nearest(ServerLevel level, Class<T> type, BlockPos at, double range, Predicate<? super T> ok) {
		T best = null;
		double bestD = range * range;
		for (T e : level.getEntitiesOfClass(type, new AABB(at).inflate(range), e -> e.isAlive() && ok.test(e))) {
			double d = e.distanceToSqr(Vec3.atCenterOf(at));
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** A dry, open spot to stand {@code min}-{@code max} blocks from {@code center} in made land, or null. */
	private static @Nullable BlockPos spot(ServerLevel level, BlockPos center, int min, int max, RandomSource random) {
		for (int i = 0; i < 24; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = min + random.nextInt(Math.max(1, max - min + 1));
			int x = center.getX() + (int)Math.round(Math.cos(angle) * r), z = center.getZ() + (int)Math.round(Math.sin(angle) * r);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int y = Stacked.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z, center.getY());
			BlockPos at = new BlockPos(x, y, z);
			if (Math.abs(y - center.getY()) > 24 || !level.getFluidState(at.below()).isEmpty() || !level.getFluidState(at).isEmpty()
				|| !level.getBlockState(at.below()).isSolid()) {
				continue;
			}
			return at;
		}
		return null;
	}

	/** A free bed's head indoors within {@code range} of {@code centre}, by the homes' points of interest; null if none loaded. */
	private static @Nullable BlockPos bedNear(ServerLevel level, BlockPos centre, int range, RandomSource random) {
		List<BlockPos> beds = new ArrayList<>(level.getPoiManager().getInRange(type -> type.is(PoiTypes.HOME), centre, range, PoiManager.Occupancy.ANY)
			.map(r -> r.getPos().immutable()).toList());
		Collections.shuffle(beds, new java.util.Random(random.nextLong()));
		for (BlockPos head : beds) {
			if (!Loaded.made(level, head)) {
				continue;
			}
			BlockState state = level.getBlockState(head);
			if (state.getBlock() instanceof BedBlock && !state.getValue(BedBlock.OCCUPIED)) {
				return head;
			}
		}
		return null;
	}

	/** A hedge witch's hut at {@code site}: a little room of logs and planks, her cauldron and stand, a straw cot. Where the cot is. */
	private static BlockPos buildHut(ServerLevel level, BlockPos site) {
		BlockState log = Blocks.DARK_OAK_LOG.defaultBlockState(), wall = Blocks.SPRUCE_PLANKS.defaultBlockState();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2, corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
				level.setBlockAndUpdate(site.offset(dx, -1, dz), wall);
				for (int dy = 0; dy <= 2; dy++) {
					BlockPos p = site.offset(dx, dy, dz);
					level.setBlockAndUpdate(p, corner ? log : edge ? (dy == 1 && dz == 0 ? Blocks.GLASS_PANE.defaultBlockState() : wall)
						: Blocks.AIR.defaultBlockState());
				}
				level.setBlockAndUpdate(site.offset(dx, 3, dz), Blocks.DARK_OAK_PLANKS.defaultBlockState());
			}
		}
		// the door: a gap on the south side
		level.setBlockAndUpdate(site.offset(0, 0, 2), Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(site.offset(0, 1, 2), Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(site.offset(-1, 0, -1), Blocks.CAULDRON.defaultBlockState());
		level.setBlockAndUpdate(site.offset(1, 0, -1), Blocks.BREWING_STAND.defaultBlockState());
		level.setBlockAndUpdate(site.offset(-1, 0, 1), Blocks.HAY_BLOCK.defaultBlockState());
		return site.offset(-1, 1, 1);
	}

	/**
	 * A room under the ground near where they fell (cellar or vault): five by five, three high, walled in {@code wall}
	 * ({@code worn} here and there), a ladder up to the open air. Where its middle floor is, or null with no ground for it.
	 */
	private static @Nullable BlockPos vault(ServerLevel level, Find f, BlockState wall, BlockState worn) {
		BlockPos top = spot(level, f.fell(), 4, 16, f.random());
		if (top == null) {
			return null;
		}
		BlockPos room = top.below(8);
		if (room.getY() <= level.getMinY() + 4) {
			return null;
		}
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				for (int dy = -1; dy <= 3; dy++) {
					BlockPos p = room.offset(dx, dy, dz);
					boolean shell = Math.abs(dx) == 3 || Math.abs(dz) == 3 || dy == -1 || dy == 3;
					level.setBlockAndUpdate(p, shell ? (f.random().nextInt(5) == 0 ? worn : wall) : Blocks.AIR.defaultBlockState());
				}
			}
		}
		// the way out: a ladder up the north wall to the air
		BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH);
		for (int y = room.getY(); y < top.getY(); y++) {
			BlockPos p = new BlockPos(room.getX(), y, room.getZ() - 2);
			if (y >= room.getY() + 3) {
				level.setBlockAndUpdate(p.north(), wall);
				level.setBlockAndUpdate(p.east(), wall);
				level.setBlockAndUpdate(p.west(), wall);
				level.setBlockAndUpdate(p.south(), wall);
			}
			level.setBlockAndUpdate(p, ladder);
		}
		return room;
	}

	/** Their things in a chest (more chests beside it as they fill) at {@code at}; what won't fit is dropped there. */
	private static void chest(ServerLevel level, BlockPos at, List<ItemStack> items, RandomSource random) {
		if (items.isEmpty()) {
			return;
		}
		int i = 0;
		BlockPos p = at;
		for (int c = 0; c < 4 && i < items.size(); c++, p = p.relative(Direction.WEST)) {
			level.setBlockAndUpdate(p, Blocks.CHEST.defaultBlockState());
			if (!(level.getBlockEntity(p) instanceof ChestBlockEntity chest)) {
				break;
			}
			for (int slot = 0; slot < chest.getContainerSize() && i < items.size(); slot++) {
				chest.setItem(slot, items.get(i++));
			}
			chest.setChanged();
		}
		for (; i < items.size(); i++) {
			drop(level, at.above(), items.get(i), random);
		}
	}

	/** Everything they carry and wear, the harness too; marked as theirs when {@code by} (who took it) is named. */
	private static List<ItemStack> strip(ServerPlayer player, @Nullable String by) {
		List<ItemStack> taken = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty()) {
				taken.add(stack.copy());
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
		for (ItemStack piece : Harness.worn(player)) {
			if (!piece.isEmpty()) {
				taken.add(piece.copy());
			}
		}
		Harness.clear(player);
		if (by != null && player.level() instanceof ServerLevel level) {
			for (ItemStack stack : taken) {
				TakenGear.mark(level, stack, player.getUUID(), player.getDisplayName().getString(), by);
			}
		}
		return taken;
	}

	/** {@code stack} on the ground at {@code at}, where it lies till picked up. */
	private static void drop(ServerLevel level, BlockPos at, ItemStack stack, RandomSource random) {
		ItemEntity item = new ItemEntity(level, at.getX() + 0.2 + random.nextDouble() * 0.6, at.getY() + 0.1, at.getZ() + 0.2 + random.nextDouble() * 0.6, stack);
		item.setUnlimitedLifetime();
		item.setDeltaMovement(Vec3.ZERO);
		level.addFreshEntity(item);
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack) && player.level() instanceof ServerLevel level) {
			drop(level, player.blockPosition(), stack, player.getRandom());
		}
	}

	/** Trodden earth every few blocks from {@code from} toward {@code to}, on grass, for the first stretch. */
	private static void tracks(ServerLevel level, BlockPos from, BlockPos to) {
		Vec3 way = Vec3.atCenterOf(to).subtract(Vec3.atCenterOf(from)).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0) {
			return;
		}
		way = way.normalize();
		for (int step = 3; step <= 36; step += 3) {
			int x = from.getX() + (int)Math.round(way.x * step), z = from.getZ() + (int)Math.round(way.z * step);
			if (!Loaded.made(level, x, z)) {
				return;
			}
			BlockPos ground = new BlockPos(x, Stacked.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z, from.getY()) - 1, z);
			if (level.getBlockState(ground).is(Blocks.GRASS_BLOCK) && level.getBlockState(ground.above()).isAir()) {
				level.setBlockAndUpdate(ground, Blocks.DIRT_PATH.defaultBlockState());
			}
		}
	}
}
