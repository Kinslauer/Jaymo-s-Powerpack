package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.ShutSky;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who holds court in TryzzMC's castles ({@link HighCitadels} founds them), by Andy's picks of 2026-12-24:
 * <ul>
 * <li><b>The haunted castle: a vampire court.</b> Its ruler and every guard are vampires, turned as they take their
 * place; its townsfolk are living, know it, and are afraid. By day the court is polite, trades and gives audiences. After
 * dark anyone living inside the castle's walls who isn't one of its own is hunted ({@link Vampires}' court step); a few of
 * the guard fly out to hunt the lands around; and every {@value #GIFT_DAYS} days the town gives it one of its people, who
 * is one of the court from then on. A vampire player is welcome there at any hour, starts with a good name, and may feed and
 * sleep there with nobody minding. Whoever takes the crown frees the town (the vampires are gone in smoke, the people
 * grateful); a vampire may keep the court instead.</li>
 * <li><b>The fantasy castle: high elves.</b> An Elven realm that is proud of its blood whatever its ruler's temper
 * ({@link Purists}): outsiders pay {@value #OUTSIDER_PRICE} times the price and are walked out of the castle by its guards,
 * who never draw on them; a mask hides them until they're searched or caught, and then it goes worse. {@value #DEEDS} great
 * deeds, over any length of time, open the gate and bring the price down to one and a half times. Only an elf can take
 * work, an oath or the crown there.</li>
 * <li><b>The ice castle</b> is Frostborn ({@link Havens}), <b>Stonehill</b> a realm like any other; all four have
 * townsfolk in some of their beds the day they are founded.</li>
 * </ul>
 * Cost: once a second, a look at each player's place against the courts standing (a handful in a world); once every five
 * seconds, a court with a player near looks over its guards. Kept in the Overworld attachment {@code castle_courts}.
 */
public final class CastleCourts {
	static final String HAUNTED = "haunted_castle", FANTASY = "fantasy_castle", ICE = "ice_castle", STONEHILL = "stonehill";
	/** The high elves' price for outsiders, and for one who has earned their thanks (times the usual). */
	static final double OUTSIDER_PRICE = 5.0, THANKED_PRICE = 1.5;
	/** Great deeds that win the high elves round. */
	static final int DEEDS = 3;
	/** The share of a vampire court's beds that stay empty. */
	static final double EMPTY_SHARE = 0.5;
	/** Days between the people the haunted town gives its court. */
	static final int GIFT_DAYS = 30;
	/** A vampire player's good name with the court the first time they come. */
	static final int KIN_NAME = 200;
	/** The town's thanks to whoever frees it; and what being caught behind a mask costs with the high elves. */
	static final int FREED_NAME = 300, CAUGHT_NAME = -150;
	/** How long the high elves' guards keep one caught behind a mask out of the whole city (ticks). */
	private static final long CAUGHT_TICKS = 24000L;
	/** One in this many of the court's guards flies out to hunt on a given night; how far past the walls (blocks). */
	private static final int OUTRIDER_IN = 4, OUT_NEAR = 40, OUT_FAR = 80;
	/** As many of the court hunt one intruder at once. */
	public static final int HUNTERS = 3;
	/** A monster with this much health, killed within this of the elves' land, is a great one (health, blocks). */
	private static final float GREAT_HEALTH = 100.0F;
	private static final double GREAT_RANGE = 96.0;
	/** Townsfolk settled at founding: one bed in so many has someone, at least and at most so many to a quarter. */
	private static final int BEDS_PER = 3, HAUNTED_BEDS_PER = 2, LEAST = 6, MOST = 16;
	/** At most so many to each of Honor City's sixteen parts. */
	private static final int CITY_MOST = 10;
	private static final int TICK = 20, COURT_TICK = 100;
	static final double COURT_RANGE = 176.0;
	private static final int LINES = 8, WARN_LINES = 3, GATE_LINES = 4;
	private static final long LINE_GAP = 20L * 90, WARN_GAP = 20L * 45, GIFT_WALK = 20L * 60;

	/**
	 * A castle's court: which castle, the box of its walls (not its town's houses), the day the town last gave it someone,
	 * whether it's over, the players it has made welcome, and the deeds each player has done for it.
	 */
	record Court(String castle, List<Integer> walls, long gift, boolean over, List<String> welcomed, Map<String, Integer> deeds) {
		static final Codec<Court> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("castle").forGetter(Court::castle),
			Codec.INT.listOf().fieldOf("walls").forGetter(Court::walls),
			Codec.LONG.optionalFieldOf("gift", 0L).forGetter(Court::gift),
			Codec.BOOL.optionalFieldOf("over", false).forGetter(Court::over),
			Codec.STRING.listOf().optionalFieldOf("welcomed", List.of()).forGetter(Court::welcomed),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("deeds", Map.of()).forGetter(Court::deeds)
		).apply(i, Court::new));

		boolean inside(double x, double y, double z) {
			return this.walls.size() == 6 && x >= this.walls.get(0) && y >= this.walls.get(1) - 4 && z >= this.walls.get(2)
				&& x < this.walls.get(3) + 1 && y < this.walls.get(4) + 8 && z < this.walls.get(5) + 1;
		}

		boolean inside(Entity e) {
			return this.inside(e.getX(), e.getY(), e.getZ());
		}

		Court withGift(long day) {
			return new Court(this.castle, this.walls, day, this.over, this.welcomed, this.deeds);
		}

		Court ended() {
			return new Court(this.castle, this.walls, this.gift, true, this.welcomed, this.deeds);
		}
	}

	static final AttachmentType<Map<String, Court>> COURTS = AttachmentRegistry.create(JaymosKingdoms.id("castle_courts"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Court.CODEC)));
	/** On one of the vampire court's own: the faction whose court it is. */
	static final AttachmentType<Integer> COURTIER = AttachmentRegistry.create(JaymosKingdoms.id("castle_courtier"),
		builder -> builder.persistent(Codec.INT));

	/** One the town is giving its court tonight: whose court, and when the walk to the throne must be over. */
	private record Given(int faction, long until) {
	}

	private static final Map<UUID, Given> GIVEN = new HashMap<>();
	private static final Map<UUID, Long> SPOKEN = new HashMap<>(), WARNED = new HashMap<>();
	/** Who the court has had tonight (left alone till the next), and which guard has flown out tonight. */
	private static final Map<UUID, Long> SPARED = new HashMap<>(), OUT = new HashMap<>();

	private CastleCourts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CastleCourts::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (dead instanceof Enemy && dead.getMaxHealth() >= GREAT_HEALTH && source.getEntity() instanceof ServerPlayer player
				&& dead.level() instanceof ServerLevel level && level == level.getServer().overworld()) {
				deed(level, player, Factions.around(level.getServer(), level, dead.blockPosition(), GREAT_RANGE), "monster");
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GIVEN.clear();
			SPOKEN.clear();
			WARNED.clear();
			SPARED.clear();
			OUT.clear();
			HiddenCourt.clear();
		});
	}

	// ---- which court ---------------------------------------------------------------------------------------------------

	static Map<String, Court> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(COURTS, Map.of());
	}

	static @Nullable Court of(@Nullable MinecraftServer server, @Nullable Faction f) {
		return server == null || f == null || f.fallen() ? null : all(server).get(Integer.toString(f.id()));
	}

	private static @Nullable Court standing(@Nullable MinecraftServer server, @Nullable Faction f, String castle) {
		Court c = of(server, f);
		return c != null && !c.over() && c.castle().equals(castle) ? c : null;
	}

	/** {@code f} is a vampire court's, and it still holds: the haunted castle's, or the hill palace's that hides it ({@link HiddenCourt}). */
	static boolean vampires(@Nullable MinecraftServer server, @Nullable Faction f) {
		return night(server, f) != null;
	}

	/** The vampire court {@code f} is, if it is one and it still holds. */
	private static @Nullable Court night(@Nullable MinecraftServer server, @Nullable Faction f) {
		Court c = of(server, f);
		return c != null && !c.over() && night(c.castle()) ? c : null;
	}

	private static boolean night(String castle) {
		return castle.equals(HAUNTED) || castle.equals(FarRealms.HILL);
	}

	/** {@code f}'s town stands half empty, for fear of its court. */
	static boolean halfEmpty(@Nullable MinecraftServer server, @Nullable Faction f) {
		return standing(server, f, HAUNTED) != null;
	}

	/** {@code f} is the high elves'. */
	static boolean elves(@Nullable Faction f) {
		return f != null && standing(Rulers.server(), f, FANTASY) != null;
	}

	static void put(MinecraftServer server, int id, UnaryOperator<Court> change) {
		Map<String, Court> next = new HashMap<>(all(server));
		Court c = next.get(Integer.toString(id));
		if (c != null) {
			next.put(Integer.toString(id), change.apply(c));
			server.overworld().setAttached(COURTS, Map.copyOf(next));
		}
	}

	// ---- founding ------------------------------------------------------------------------------------------------------

	/** {@code f} holds this quarter of {@code castle} now ({@link HighCitadels}): its walls are the court's, and people live in it. */
	static void settle(ServerLevel level, Faction f, StructureStart start, String castle) {
		MinecraftServer server = level.getServer();
		BoundingBox walls = null;
		String mark = "/" + castle + "/" + castle + "_";
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof MapBuilds.Piece p && p.id().contains(mark)) {
				walls = walls == null ? p.getBoundingBox() : BoundingBox.encapsulating(walls, p.getBoundingBox());
			}
		}
		Map<String, Court> next = new HashMap<>(all(server));
		String key = Integer.toString(f.id());
		Court had = next.get(key);
		if (walls != null) {
			if (had != null && had.walls().size() == 6) {
				List<Integer> w = had.walls();
				walls = BoundingBox.encapsulating(walls, new BoundingBox(w.get(0), w.get(1), w.get(2), w.get(3), w.get(4), w.get(5)));
			}
			List<Integer> box = List.of(walls.minX(), walls.minY(), walls.minZ(), walls.maxX(), walls.maxY(), walls.maxZ());
			next.put(key, had == null ? new Court(castle, box, Production.day(server), false, List.of(), Map.of())
				: new Court(had.castle(), box, had.gift(), had.over(), had.welcomed(), had.deeds()));
			server.overworld().setAttached(COURTS, Map.copyOf(next));
		}
		List<Villager> folk = people(level, start, castle, had == null);
		if (castle.equals(FANTASY)) {
			Havens.make(level, f, Heritage.Kind.ELVEN.key());
		} else if (castle.equals(ICE)) {
			Havens.make(level, f, "frostborn");
		} else if (FarRealms.ours(castle)) {
			FarRealms.settled(level, f, castle, folk);
		}
	}

	/** Townsfolk in some of this quarter's beds (about the first quarter's hall too, where its beds are few). */
	private static List<Villager> people(ServerLevel level, StructureStart start, String castle, boolean first) {
		BoundingBox box = start.getBoundingBox();
		int reach = Math.max(box.getXSpan(), box.getZSpan());
		List<BlockPos> beds = Homes.loadedHomes(level, box.getCenter(), reach, PoiManager.Occupancy.ANY).map(PoiRecord::getPos)
			.filter(box::isInside).map(BlockPos::immutable).sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
		RandomSource random = level.getRandom();
		boolean far = FarRealms.ours(castle);
		int want = Math.min(castle.equals(FarRealms.HONOR) ? CITY_MOST : MOST, beds.size() / (castle.equals(HAUNTED) || far ? HAUNTED_BEDS_PER : BEDS_PER));
		if (first) {
			want = Math.max(LEAST, want);
		}
		Villager last = null;
		List<Villager> out = new ArrayList<>();
		for (int i = 0; i < want; i++) {
			Vec3 at = i < beds.size() ? beside(level, beds.get((int)((long)i * beds.size() / Math.max(want, 1)))) : null;
			if (at == null && FarRealms.aloft(castle)) {
				// (no land about it: only where it has beds)
				continue;
			}
			if (at == null) {
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					new BlockPos(box.getCenter().getX() + random.nextInt(25) - 12, 0, box.getCenter().getZ() + random.nextInt(25) - 12));
				at = Vec3.atBottomCenterOf(ground);
			}
			Villager v = McaCompat.visitor(level, at, trade(castle, i, random), false);
			// (some of them couples)
			if (v != null && last != null && i % 4 == 1) {
				McaCompat.marry(last, v);
			}
			if (v != null) {
				out.add(v);
			}
			last = v;
		}
		return out;
	}

	/** Priests for one in two of the Truth's people, millers' farmers and cooks for the hanging town, scholars for the mages'; any trade elsewhere. */
	private static net.minecraft.world.entity.npc.villager.VillagerProfession trade(String castle, int i, RandomSource random) {
		var job = switch (castle) {
			case FarRealms.CATHEDRAL, FarRealms.NOMPORT -> i % 2 == 0 ? net.minecraft.world.entity.npc.villager.VillagerProfession.CLERIC : null;
			case FarRealms.MAGES, FarRealms.ERNMORE -> i % 3 != 2 ? net.minecraft.world.entity.npc.villager.VillagerProfession.LIBRARIAN : null;
			case FarRealms.HONOR -> i % 5 == 0 ? net.minecraft.world.entity.npc.villager.VillagerProfession.ARMORER
				: i % 5 == 1 ? net.minecraft.world.entity.npc.villager.VillagerProfession.WEAPONSMITH : null;
			case FarRealms.HANGING -> i % 3 == 0 ? net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER : null;
			default -> null;
		};
		return job == null ? trade(random) : net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(job).value();
	}

	private static net.minecraft.world.entity.npc.villager.VillagerProfession trade(RandomSource random) {
		return net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Newcomers.TRADES.get(random.nextInt(Newcomers.TRADES.size()))).value();
	}

	/** A free spot to stand by {@code bed}, or null. */
	private static @Nullable Vec3 beside(ServerLevel level, BlockPos bed) {
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-2, 0, -2), bed.offset(2, 0, 2))) {
			if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
				&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP) && level.getFluidState(p).isEmpty()) {
				return Vec3.atBottomCenterOf(p);
			}
		}
		return null;
	}

	// ---- every second --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (now % TICK != 0) {
			return;
		}
		Map<String, Court> courts = all(server);
		if (courts.isEmpty() || level.players().isEmpty()) {
			return;
		}
		for (Map.Entry<String, Court> e : courts.entrySet()) {
			Court c = e.getValue();
			if (!night(c.castle()) && !c.castle().equals(FANTASY)) {
				continue;
			}
			Faction f = Factions.get(server, Integer.parseInt(e.getKey()));
			if (f == null || f.fallen() || !Raids.playerNear(level, f.seat(), COURT_RANGE)) {
				continue;
			}
			for (ServerPlayer p : level.players()) {
				if (p.isCreative() || p.isSpectator() || !p.isAlive()) {
					continue;
				}
				if (c.castle().equals(FANTASY)) {
					gate(level, f, c, p, now);
				} else if (!c.over()) {
					visit(level, f, c, p, now);
				}
			}
			if (night(c.castle()) && now % COURT_TICK == 0) {
				if (c.over()) {
					leave(level, f);
				} else {
					court(level, f, c, now);
				}
			}
		}
		walks(level, now);
	}

	// ---- the vampire court ---------------------------------------------------------------------------------------------

	/** The court's own near its seat: ruler, guards and archers. */
	private static List<Worker> own(ServerLevel level, Faction f) {
		return Workers.near(level, new AABB(f.seat()).inflate(COURT_RANGE), w -> w.factionId() == f.id() && w.mob().isAlive() && !w.mob().isBaby()
			&& (w.role() == Folk.GUARD || w.role() == Folk.ARCHER || Rulers.leaderRole(w.role())));
	}

	private static void court(ServerLevel level, Faction f, Court c, long now) {
		long clock = level.getOverworldClockTime();
		boolean night = Vampires.night(clock), about = night || ShutSky.shut(level.getServer());
		long nightNo = Vampires.nightIndex(clock);
		// (with no sun they fly out by day as well, others of them)
		long flight = nightNo * 2L + (night ? 0L : 1L);
		for (Worker w : own(level, f)) {
			PathfinderMob mob = w.mob();
			if (!Vampires.isVampire(mob)) {
				Vampires.turn(level, mob, Vampires.Kind.FEEDER);
			}
			if (!Vampires.isVampire(mob)) {
				continue;
			}
			mob.setAttached(COURTIER, f.id());
			if (about && w.role() == Folk.GUARD && Math.floorMod(mob.getUUID().getLeastSignificantBits() ^ flight * 31L, (long)OUTRIDER_IN) == 0
				&& OUT.getOrDefault(mob.getUUID(), -1L) != flight && Vampires.prey(mob) == null && mob.getTarget() == null && !Downed.isDowned(mob)) {
				Vec3 to = afield(level, c);
				if (to != null && Vampires.searchFlight(level, mob, to)) {
					OUT.put(mob.getUUID(), flight);
				}
			}
		}
		if (c.castle().equals(HAUNTED)) {
			CourtWitch.tend(level, f);
		}
		long day = Production.day(level.getServer());
		if (night && c.castle().equals(HAUNTED) && day - c.gift() >= GIFT_DAYS && give(level, f, now)) {
			put(level.getServer(), f.id(), x -> x.withGift(day));
		}
	}

	/** Somewhere out past the walls, on land that is loaded, or null. */
	private static @Nullable Vec3 afield(ServerLevel level, Court c) {
		RandomSource random = level.getRandom();
		List<Integer> w = c.walls();
		for (int i = 0; i < 6; i++) {
			int off = OUT_NEAR + random.nextInt(OUT_FAR - OUT_NEAR);
			boolean alongX = random.nextBoolean(), low = random.nextBoolean();
			int x = alongX ? w.get(0) + random.nextInt(Math.max(1, w.get(3) - w.get(0))) : low ? w.get(0) - off : w.get(3) + off;
			int z = !alongX ? w.get(2) + random.nextInt(Math.max(1, w.get(5) - w.get(2))) : low ? w.get(2) - off : w.get(5) + off;
			if (Loaded.made(level, x, z) && level.isPositionEntityTicking(new BlockPos(x, level.getSeaLevel(), z))) {
				return Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)));
			}
		}
		return null;
	}

	/** One of the townsfolk goes up to the throne tonight. True if there was one to go. */
	private static boolean give(ServerLevel level, Faction f, long now) {
		List<Villager> town = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(COURT_RANGE), v -> v.isAlive() && !v.isBaby()
			&& !Vampires.isVampire(v) && !Downed.isDowned(v) && !Lycans.cursed(v) && !Captives.bound(v) && !McaCompat.busy(v) && !McaCompat.hiredMercenary(v)
			&& !(v instanceof Worker w && w.role() >= 0) && Factions.at(level.getServer(), level, v.blockPosition()) instanceof Faction at && at.id() == f.id()
			&& level.players().stream().noneMatch(p -> McaCompat.kinOf(v, p.getUUID()) != 0));
		if (town.size() <= LEAST / 2) {
			// (too few left to give)
			return false;
		}
		Villager v = town.get(level.getRandom().nextInt(town.size()));
		GIVEN.put(v.getUUID(), new Given(f.id(), now + GIFT_WALK));
		v.stopSleeping();
		level.playSound(null, f.seat(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2.0F, 0.6F);
		Speech.say(level, v, Component.translatable("talk.jaymoskingdoms.court.given." + level.getRandom().nextInt(WARN_LINES)), Speech.WHITE, 16.0);
		return true;
	}

	private static void walks(ServerLevel level, long now) {
		if (GIVEN.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Given> e : new ArrayList<>(GIVEN.entrySet())) {
			Faction f = Factions.get(level.getServer(), e.getValue().faction());
			if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive() || !vampires(level.getServer(), f) || Vampires.isVampire(v)) {
				GIVEN.remove(e.getKey());
				continue;
			}
			BlockPos throne = Crowns.throne(level.getServer(), f);
			if (!v.blockPosition().closerThan(throne, 5.0) && now < e.getValue().until()) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPosTracker(throne), 0.5F, 2);
				continue;
			}
			GIVEN.remove(e.getKey());
			Vampires.turn(level, v, Vampires.Kind.FEEDER);
			if (Vampires.isVampire(v)) {
				v.setAttached(COURTIER, f.id());
				level.playSound(null, v.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.HOSTILE, 0.9F, 0.55F);
			}
		}
	}

	/** A player on the vampire court's land: kin made welcome, the living told, by whoever is by, what they would rather not say. */
	private static void visit(ServerLevel level, Faction f, Court c, ServerPlayer p, long now) {
		boolean inside = c.inside(p);
		if (!inside && !(Factions.at(level.getServer(), level, p.blockPosition()) instanceof Faction at && at.id() == f.id())) {
			return;
		}
		if (kin(p)) {
			if (!c.welcomed().contains(p.getStringUUID())) {
				List<String> known = new ArrayList<>(c.welcomed());
				known.add(p.getStringUUID());
				put(level.getServer(), f.id(), x -> new Court(x.castle(), x.walls(), x.gift(), x.over(), List.copyOf(known), x.deeds()));
				Reputation.change(p, f, KIN_NAME);
				PathfinderMob by = nearest(level, f, p, 24.0);
				if (by != null) {
					Speech.sayTo(level, by, p, Component.translatable("talk.jaymoskingdoms.court.kin." + level.getRandom().nextInt(WARN_LINES)), Speech.GOLD);
				}
			}
			return;
		}
		if (c.castle().equals(FarRealms.HILL)) {
			HiddenCourt.visit(level, f, c, p, now);
			return;
		}
		if (ShutSky.offers(level, f, p, now)) {
			return;
		}
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		if (inside && t >= 11000L && t < 13000L && !ShutSky.shut(level.getServer())) {
			// (the last of the daylight: one of the court sees them politely to the gate, in words)
			if (now - WARNED.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) >= WARN_GAP && nearest(level, f, p, 20.0) instanceof PathfinderMob by) {
				WARNED.put(p.getUUID(), now);
				Speech.sayTo(level, by, p, Component.translatable("talk.jaymoskingdoms.court.dusk." + level.getRandom().nextInt(WARN_LINES)), Speech.YELLOW);
			}
			return;
		}
		if (now - SPOKEN.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < LINE_GAP || level.getRandom().nextInt(8) != 0) {
			return;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(8.0), v -> v.isAlive() && !v.isBaby() && !v.isSleeping()
			&& !Vampires.isVampire(v) && !Downed.isDowned(v) && !McaCompat.busy(v) && v.hasLineOfSight(p));
		if (!near.isEmpty()) {
			SPOKEN.put(p.getUUID(), now);
			Speech.sayTo(level, near.getFirst(), p, Component.translatable("talk.jaymoskingdoms.court.afraid." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
	}

	public static @Nullable PathfinderMob nearest(ServerLevel level, Faction f, Entity to, double range) {
		return Workers.near(level, to.getBoundingBox().inflate(range), w -> w.factionId() == f.id() && w.role() == Folk.GUARD && w.mob().isAlive()
			&& !w.mob().isSleeping()).stream().map(Worker::mob).min(Comparator.comparingDouble(m -> m.distanceToSqr(to))).orElse(null);
	}

	/** A vampire player (not a half-turned one), one of the court's own kind. */
	private static boolean kin(Entity e) {
		return Vampires.isVampire(e) && !Vampires.dhampir(e);
	}

	/** The court {@code mob} belongs to, if it still stands. */
	private static @Nullable Court courtOf(PathfinderMob mob) {
		Integer id = mob.getAttached(COURTIER);
		MinecraftServer server = mob.level().getServer();
		return id == null || server == null || mob.level() != server.overworld() ? null : night(server, Factions.get(server, id));
	}

	/** {@code mob} is one of the vampire court's, inside its own walls. */
	public static boolean home(PathfinderMob mob) {
		Court c = courtOf(mob);
		return c != null && c.inside(mob) || FarTowns.red(mob);
	}

	/** Who one of the court in its walls goes for now: the nearest of the living in them who isn't of the realm, or null. */
	public static @Nullable LivingEntity quarry(ServerLevel level, PathfinderMob mob, double range, long nightNo) {
		Court c = courtOf(mob);
		if (c == null && !FarTowns.red(mob)) {
			return null;
		}
		return level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(range, range / 2, range), e -> e != mob && intruder(level, mob, c, e)
			&& SPARED.getOrDefault(e.getUUID(), -1L) != nightNo).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(mob))).orElse(null);
	}

	/** {@code e} is alive, in the walls, and nobody of the realm's (nor in its service, nor on their way to its throne). */
	private static boolean intruder(ServerLevel level, PathfinderMob mob, @Nullable Court c, LivingEntity e) {
		if (c == null) {
			return FarTowns.fair(level, mob, e);
		}
		if (!c.inside(e) || Downed.isDowned(e) || Captives.bound(e)) {
			return false;
		}
		int id = mob.getAttachedOrElse(COURTIER, -1);
		if (c.castle().equals(FarRealms.HILL) && !(e instanceof ServerPlayer found && HiddenCourt.proven(c, found.getUUID()))) {
			// (a court that hides hunts nobody at home but whoever has found it out)
			return false;
		}
		if (e instanceof ServerPlayer p) {
			Faction f = Factions.get(level.getServer(), id);
			return Vampires.mortal(p) && !ShutSky.spared(p) && f != null && !f.members().containsKey(p.getUUID()) && !Careers.passes(p, id) && !Audiences.passing(id, p.getUUID(), level.getGameTime());
		}
		// (its townsfolk live by the court's leave: only strangers, travellers and raiders)
		return Vampires.person(e) && Rulers.faction(e) != id && e instanceof Worker w && w.role() >= 0 && w.factionId() != id;
	}

	/** Still fair game for one of the court in its walls. */
	public static boolean still(ServerLevel level, PathfinderMob mob, LivingEntity prey) {
		Court c = courtOf(mob);
		return (c != null || FarTowns.red(mob)) && intruder(level, mob, c, prey);
	}

	/** The court has had {@code prey}: it leaves them be until tomorrow night. */
	public static void had(LivingEntity prey, long nightNo) {
		SPARED.put(prey.getUUID(), nightNo);
	}

	/** {@code mob}, one of the court out of its walls, leaves {@code e} alone: they're on the court's own land. */
	public static boolean spares(PathfinderMob mob, LivingEntity e) {
		Court c = courtOf(mob);
		if (c == null) {
			return false;
		}
		Faction at = Factions.at(mob.level().getServer(), mob.level(), e.blockPosition());
		return at != null && at.id() == mob.getAttachedOrElse(COURTIER, -1);
	}

	/** One of a vampire court's own on its land: nobody cries out at what everyone there knows. */
	static boolean known(Entity e) {
		if (!(e instanceof PathfinderMob mob)) {
			return e instanceof ServerPlayer p && refuge(p);
		}
		return spares(mob, mob) || FarTowns.red(mob);
	}

	/** A vampire player on a vampire court's land: hidden from nobody, minded by nobody. */
	public static boolean refuge(ServerPlayer p) {
		MinecraftServer server = p.level().getServer();
		if (server == null || all(server).isEmpty() || p.level() != server.overworld() || !kin(p)) {
			return false;
		}
		Faction at = Factions.at(server, p.level(), p.blockPosition());
		return vampires(server, at) && Reputation.get(p, at.id()) > Reputation.HOSTILE;
	}

	// ---- taking it -----------------------------------------------------------------------------------------------------

	/** {@code player} has just taken {@code f}'s crown: a vampire is asked whether the court stays; anyone else ends it. */
	static void taken(MinecraftServer server, Faction f, UUID player) {
		if (!vampires(server, f)) {
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(player);
		if (p == null || !kin(p)) {
			end(server, f, p);
			return;
		}
		p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.court.choose", f.name()).withStyle(ChatFormatting.GOLD));
		p.sendSystemMessage(choice("keep", ChatFormatting.DARK_RED).append("   ").append(choice("free", ChatFormatting.GREEN)));
	}

	private static net.minecraft.network.chat.MutableComponent choice(String what, ChatFormatting color) {
		return Component.translatable("message.jaymoskingdoms.court." + what).withStyle(s -> s.withColor(color).withUnderlined(true)
			.withClickEvent(new ClickEvent.RunCommand("/kingdom court " + what)));
	}

	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("court")
			.then(Commands.literal("keep").executes(c -> chosen(c, true)))
			.then(Commands.literal("free").executes(c -> chosen(c, false)));
	}

	private static int chosen(CommandContext<CommandSourceStack> c, boolean keep) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		MinecraftServer server = c.getSource().getServer();
		Faction f = Crowns.crownOf(server, p.getUUID());
		if (f == null || !vampires(server, f)) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.court.none"));
			return 0;
		}
		if (keep) {
			p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.court.kept", f.name()).withStyle(ChatFormatting.DARK_RED));
		} else {
			end(server, f, p);
		}
		return 1;
	}

	/** The vampires of {@code f} are gone; the town is its new ruler's, and glad of it. */
	static void end(MinecraftServer server, Faction f, @Nullable ServerPlayer by) {
		put(server, f.id(), Court::ended);
		leave(server.overworld(), f);
		if (by != null) {
			Reputation.change(by, f, FREED_NAME);
		}
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.court.freed", f.name()).withStyle(ChatFormatting.GOLD));
	}

	/** Those of a court that is over who are about: gone in smoke, their places on the roster to be filled by the living. */
	private static void leave(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(f.seat()).inflate(COURT_RANGE),
			m -> m.isAlive() && m.getAttachedOrElse(COURTIER, -1) == f.id())) {
			Faction now = Factions.get(server, f.id());
			if (now != null && now.leader().map(mob.getUUID()::equals).orElse(false)) {
				Factions.update(server, f.id(), x -> x.withLeader(Optional.empty()).withSuccessionAt(level.getGameTime() + KingdomEvents.SUCCESSION_TICKS));
			} else {
				if (mob instanceof Worker w && w.role() >= 0 && !CourtWitch.is(mob)) {
					KingdomEvents.departed(server, f, w.role());
				}
			}
			level.sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY(0.5), mob.getZ(), 24, 0.3, 0.6, 0.3, 0.03);
			level.playSound(null, mob.blockPosition(), SoundEvents.BAT_TAKEOFF, SoundSource.HOSTILE, 1.0F, 0.6F);
			McaCompat.vanish(mob);
		}
	}

	// ---- the high elves ------------------------------------------------------------------------------------------------

	/** Whether {@code e} passes with {@code f}'s high elves: one of theirs, or a player whose mask they haven't seen under. */
	static boolean passes(Faction f, Entity e) {
		return e instanceof ServerPlayer p && Prejudice.behindMask(p) && Identities.hidden(p, f.id());
	}

	/** {@code p} has done the high elves of {@code f} deeds enough. */
	static boolean thanked(Faction f, Player p) {
		Court c = of(Rulers.server(), f);
		return c != null && c.deeds().getOrDefault(p.getStringUUID(), 0) >= DEEDS;
	}

	/** What an outsider pays the high elves over the usual (a share of it). */
	static double markup(Faction f, Player p) {
		return (thanked(f, p) ? THANKED_PRICE : OUTSIDER_PRICE) - 1.0;
	}

	/** {@code f} is the high elves' and {@code p} isn't Elven (mask or no mask): no work, no oath, no crown there. */
	static boolean barred(@Nullable Faction f, Player p) {
		return elves(f) && !Heritage.is(p, Heritage.Kind.ELVEN) || FarRealms.sacred(Rulers.server(), f);
	}

	/** As {@link #barred(Faction, Player)}; one who isn't about to be asked is taken for an outsider. */
	static boolean barred(MinecraftServer server, @Nullable Faction f, UUID player) {
		if (FarRealms.sacred(server, f)) {
			return true;
		}
		if (!elves(f)) {
			return false;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(player);
		return p == null || barred(f, p);
	}

	/** {@code player} may not wear {@code f}'s crown: barred there altogether, or it is Honor City's and they never took it in a siege. */
	public static boolean crownless(MinecraftServer server, @Nullable Faction f, UUID player) {
		return barred(server, f, player) || HonorCity.barred(server, f, player);
	}

	/** An outsider in the elves' castle is walked back out of it. */
	private static void gate(ServerLevel level, Faction f, Court c, ServerPlayer p, long now) {
		if (!c.inside(p) || !Purists.outsider(f, p) || thanked(f, p) || Crowns.rules(level.getServer(), f, p.getUUID()) || Retinue.passage(f, p, now)) {
			return;
		}
		Retinue.exile(level, f, p, TICK * 3L);
		if (now - WARNED.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) >= WARN_GAP && nearest(level, f, p, 20.0) instanceof PathfinderMob by) {
			WARNED.put(p.getUUID(), now);
			Speech.sayTo(level, by, p, Component.translatable("talk.jaymoskingdoms.elves.gate." + level.getRandom().nextInt(GATE_LINES)), Speech.RED);
		}
	}

	/** The people of {@code f} have just seen under {@code p}'s mask ({@link Identities#link}). */
	static void caught(ServerLevel level, ServerPlayer p, Faction f) {
		if (!elves(f) || !Purists.outsider(f, p)) {
			return;
		}
		Reputation.change(p, f, CAUGHT_NAME);
		Retinue.exile(level, f, p, CAUGHT_TICKS);
		p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.elves.caught", f.name()).withStyle(ChatFormatting.DARK_RED));
	}

	/** {@code p} has done {@code f} a great deed ({@code what}: raid, monster, captive, siege): counted if they're high elves and {@code p} an outsider. */
	static void deed(ServerLevel level, ServerPlayer p, @Nullable Faction f, String what) {
		if (!elves(f) || !Purists.outsider(f, p)) {
			return;
		}
		int had = of(level.getServer(), f).deeds().getOrDefault(p.getStringUUID(), 0);
		if (had >= DEEDS) {
			return;
		}
		put(level.getServer(), f.id(), x -> {
			Map<String, Integer> deeds = new HashMap<>(x.deeds());
			deeds.put(p.getStringUUID(), had + 1);
			return new Court(x.castle(), x.walls(), x.gift(), x.over(), x.welcomed(), Map.copyOf(deeds));
		});
		p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.elves." + (had + 1 >= DEEDS ? "thanked" : "deed." + what), f.name())
			.withStyle(ChatFormatting.GOLD));
	}
}
