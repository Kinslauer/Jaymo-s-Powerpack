package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.BandTallies;
import com.jaymoskingdoms.fight.tactics.Callouts;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * War parties: when a player is near a kingdom, fiefdom or village, the nearest barbarian camp within reach may raid
 * it. The raid is announced to the players nearby (war horns), and the party comes over the land from the camp's
 * side ({@link #MUSTER_DISTANCE} out), marches on the seat, falls on it (the target counts as {@link Economy#underAttack
 * under attack}), and loots its storage (real items, carried visibly, dropped if the carrier dies). Then the survivors
 * head home, and what they carry goes into the camp's loot pile (or is kept for it until its pile is loaded).
 *
 * <p>A war party is the camp's war band, mustered for the raid: it isn't counted in the camp's roster, and the camp
 * doesn't lose (or replace) the raiders who fall. Raids aren't saved: raiders left over after a restart go home.
 *
 * <p>A barbarian camp's party is its raiders ({@link Folk}); an illager camp's is pillagers and vindicators
 * ({@link Illagers}: one vindicator to every {@link #PILLAGERS_PER_VINDICATOR} pillagers), who carry their plunder in
 * their off hands.
 */
public final class Raids {
	/** How often a camp considers a raid (ticks), the chance it does when it can, and the wait after one (ticks: two days). */
	static final int CHECK_TICKS = 200;
	static final float RAID_CHANCE = 0.12F;
	/** (0.7.123) The raid chance's factor in summer and in winter (Kitchen's seasons). */
	static final float SUMMER_RAIDS = 1.5F, WINTER_RAIDS = 0.4F;
	/** (0.7.490) The raid chance's factor for a camp that can't feed its folk ({@link HordeEconomy#hungry}). */
	static final float HUNGRY_RAIDS = 3.0F;
	/** (Andy's camp raid pick r2) The raid chance's factor for a camp raiding with its own band that's short of food: a little likelier. */
	static final float BAND_HUNGRY_RAIDS = 1.5F;
	static final long COOLDOWN_TICKS = 48000L;
	/** The same settlement isn't raided again for this long (ticks: a day), by any camp. */
	static final long TARGET_COOLDOWN_TICKS = 24000L;
	/** A camp raids settlements this far from its fire, when a player is this near their seat. */
	static final double REACH = 420.0, PLAYER_RANGE = 80.0;
	/** (a3) A camp with a grudge raids that realm half as often again, from half as far again. */
	static final float GRUDGE_RAIDS = 1.5F;
	static final double GRUDGE_REACH = 1.5;
	/** The party: a base, one more per this many raiders in the camp, at most this many. */
	static final int PARTY_BASE = 3, PARTY_PER = 2, PARTY_MAX = 8;
	/**
	 * (medieval picks) Mountain goblins: a goblin village up in the mountains swarms down on the north's settlements (in
	 * snowy or taiga land) even when it's fed, this much likelier than a camp's raid, in a horde this much bigger, to at most this.
	 */
	static final float HORDE_RAIDS = 1.5F;
	static final int HORDE_EXTRA = 3, HORDE_MAX = 11;
	/** A goblin seat at or above this height counts as up in the mountains whatever its biome. */
	static final int HIGH_GROUND = 110;
	/** Where it musters: this far from the seat, toward the camp (other distances tried if that ground isn't loaded). */
	static final int[] MUSTER_DISTANCE = {48, 40, 56, 32, 64};
	/** The raid is announced to players this near the target's seat. */
	static final double ANNOUNCE_RANGE = 160.0;
	/** How often the raid is driven (ticks); raiders march at this pace, walking to a waypoint this far ahead. */
	static final int TICK = 10;
	static final double MARCH_SPEED = 1.0, WAYPOINT = 16.0;
	/** Raiders keep within this of the seat while they're on the attack. */
	static final int RAID_HOME_RADIUS = 20;
	/** It has arrived when most raiders are this near the seat, or after this long (ticks). */
	static final double ARRIVE_RANGE = 14.0;
	static final long MARCH_TICKS = 20 * 90;
	/** Plundering: how near the storage a raider must be, how much one carries away, and how long they keep at it. */
	static final double LOOT_REACH = 4.0;
	static final int LOOT_PER_RAIDER = 32;
	static final long PLUNDER_TICKS = 20 * 120;
	/** (0.7.490) How far (blocks) from the seat a party looks for loose chests and barrels to break into. */
	static final int LOOSE_SCAN = 28;
	/** Golems this near a raider at the seat turn on him. */
	static final double GOLEM_RANGE = 20.0;
	/** Going home: a raider is home this near the camp's fire, or once no player is this near him (he's gone off over the land). */
	static final double HOME_REACH = 12.0, VANISH_RANGE = 48.0;
	/** A raid that drags on this long (ticks) is given up: its raiders go home. */
	static final long RAID_MAX_TICKS = 20 * 60 * 8;
	/** Reputation with the target for every raider a player kills during its raid. */
	static final int REP_RAIDER_SLAIN = 5;
	/** What raiders' {@link Folk#task} says. */
	static final String TASK = "raid";
	/** An illager war party: pillagers to each vindicator. */
	static final int PILLAGERS_PER_VINDICATOR = 2;
	/** (0.5.47) An orc war band: every this many, one is a ranger. */
	static final int ORCS_PER_RANGER = 3;
	/** (0.7.42) A pirate landing party: every this many, one is a gunner (pistols). */
	static final int PIRATES_PER_GUNNER = 3;
	/** (0.7.107) ...and every this many, one is a bombardier (dynamite), off the roster too. */
	static final int PIRATES_PER_BOMBARDIER = 4;

	enum Phase {
		MARCH, PLUNDER, RETURN
	}

	static final class Raid {
		final int camp, target;
		final List<UUID> party = new ArrayList<>();
		/** Raiders who found nothing left to take. */
		final Set<UUID> emptyHanded = new HashSet<>();
		Phase phase = Phase.MARCH;
		/** Raiders who made it home. */
		int home;
		/** (0.7.490) How many items and coins the party has taken so far. */
		int looted;
		/** (0.7.490) Loose chests and barrels on the target's land, looked for once when the party arrives (null until then). */
		@Nullable List<BlockPos> loose;
		final long started;
		long phaseAt;
		final RaidFormation formation = new RaidFormation();
		/** Whether the band passed the remembered approach and whether it has noted its own way in. */
		boolean pastWay;
		boolean wayNoted;
		/** A player has seen the band on this march, so its call has gone up ({@link WarDrums#crest}). */
		boolean sighted;
		/** Its drummers hold off until then (the call that went up as it was sighted is still sounding). */
		long drumsFrom;
		/** (r1) Where it mustered, for band members who join it late. */
		@Nullable BlockPos muster;

		Raid(int camp, int target, long now) {
			this.camp = camp;
			this.target = target;
			this.started = now;
			this.phaseAt = now;
		}
	}

	/** Camp id → its raid under way. */
	private static final Map<Integer, Raid> ACTIVE = new HashMap<>();
	/** Settlement id → game time it was last raided. */
	private static final Map<Integer, Long> RAIDED = new HashMap<>();
	/** Camps whose raider fell (the roster's loss is undone next tick: raiders aren't on it). */
	private static final List<int[]> UNDO = new ArrayList<>();
	/** Raiders loaded with no raid to belong to (sent home next tick). */
	private static final List<Mob> STRAYS = new ArrayList<>();

	private Raids() {
	}

	/** Every raid under way (ScoutReports' patrols look for them). */
	static java.util.Collection<Raid> active() {
		return ACTIVE.values();
	}

	public static boolean raiding(int camp) {
		return ACTIVE.containsKey(camp);
	}

	/** (0.7.490) The settlement camp {@code camp} is raiding just now (its id), or -1 if it isn't. */
	static int targetOf(int camp) {
		Raid raid = ACTIVE.get(camp);
		return raid == null ? -1 : raid.target;
	}

	/** (0.7.490) Camp {@code a} is raiding camp {@code b} just now, or the other way about. */
	static boolean between(int a, int b) {
		Raid ab = ACTIVE.get(a), ba = ACTIVE.get(b);
		return ab != null && ab.target == b || ba != null && ba.target == a;
	}

	/** (0.7.443) Settlement {@code target} has a raid on it just now. */
	public static boolean raided(int target) {
		return ACTIVE.values().stream().anyMatch(r -> r.target == target);
	}

	public static boolean isRaider(Folk folk) {
		return folk.task().equals(TASK);
	}

	/** A raider of either kind: a barbarian on a raid (a folk or (0.7.295) an MCA villager), or an illager mustered for one. */
	public static boolean isRaider(Entity entity) {
		if (entity instanceof Worker folk) {
			return TASK.equals(folk.task());
		}
		Illagers.Tag tag = entity instanceof Mob ? Illagers.tag(entity) : null;
		return tag != null && tag.raid();
	}

	// ---- what raiders carry (a barbarian in his hands, an illager in his off hand) ---------------------------------------

	static boolean carrying(Mob raider) {
		return raider instanceof Worker folk ? folk.isCarrying() : !Illagers.carried(raider).isEmpty();
	}

	static void setCarried(Mob raider, ItemStack load) {
		if (raider instanceof Worker folk) {
			folk.setCarried(load);
		} else {
			Illagers.setCarried(raider, load);
		}
	}

	static ItemStack takeCarried(Mob raider) {
		return raider instanceof Worker folk ? folk.takeCarried() : Illagers.takeCarried(raider);
	}

	// ---- starting ------------------------------------------------------------------------------------------------

	/** (0.7.123) With Kitchen's seasons, raids are likelier in summer and rarer in winter, when camps sit by their fires. */
	static float seasonFactor(ServerLevel level) {
		String season = KitchenCompat.season(level);
		return "summer".equals(season) ? SUMMER_RAIDS : "winter".equals(season) ? WINTER_RAIDS : 1.0F;
	}

	/** Every {@link #CHECK_TICKS}: camps that may raid look for a settlement with a player near it. */
	private static void consider(MinecraftServer server, ServerLevel level) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		for (Faction camp : Factions.all(server, FactionType.BARBARIAN)) {
			if (camp.fallen() || camp.leader().isEmpty() || raiding(camp.id()) || CampRaiders.raidingUnseen(server, camp.id())) {
				continue;
			}
			Camps.CampData data = Camps.data(server, camp.id());
			// ((Andy's camp raid picks r1-r3) a plain barbarian camp raids with its own band, may go every day, a little likelier
			// short of food, and raids even where nobody sees: CampRaiders)
			boolean band = CampPosts.kept(server, camp.id());
			// ((0.7.490) a hungry greenskin camp raids twice as often, and a hungry goblin village raids at all)
			boolean hungry = data != null && (data.orc() || data.goblin()) && HordeEconomy.hungry(server, camp.id());
			// ((0.7.491) a greenskin realm on the warpath: it and its vassals all go for the one target, often)
			Faction warpath = data == null ? null : warpathTarget(server, level, camp);
			// ((Andy's camp raid pick a3) a camp that beat a realm's raid holds it against them: raids them sooner and likelier)
			Faction grudge = Factions.get(server, CampWatch.grudge(server, camp.id()));
			// (a sky cove's pirates don't go raiding on foot: their airship comes down on what they mark, SkyPirates)
			// ((medieval picks) a mountain goblin village, fed, still swarms down on the north)
			boolean horde = data != null && data.goblin() && !hungry && warpath == null && mountainGoblins(level, camp);
			if (data == null || data.clearedAt() >= 0 || IllagerSites.noRaids(server, camp.id()) || SkyPirates.KIND.equals(data.kind())
				|| now - data.lastRaid() < (warpath != null ? COOLDOWN_TICKS / 4 : hungry || band || grudge != null ? COOLDOWN_TICKS / 2 : COOLDOWN_TICKS)
				|| (data.illager() && level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) || data.goblin() && !hungry && warpath == null && !horde) {
				// (goblin villages don't raid: they're somewhere to go, unless they're starving or their king calls, or they're the mountains')
				continue;
			}
			Faction target = warpath != null ? warpath : grudged(server, level, camp, grudge) ? grudge : target(server, level, camp, horde);
			// ((0.7.530) a wall and a watchtower put raiders off; a horde on the warpath isn't)
			float chance = warpath != null ? HordeCity.RAID_CHANCE
				: Moons.raidChance(server, RAID_CHANCE) * seasonFactor(level) * (hungry ? HUNGRY_RAIDS : horde ? HORDE_RAIDS : 1.0F)
					* (band && shortOfFood(level, camp, data) ? BAND_HUNGRY_RAIDS : 1.0F) * TownProjects.raidFactor(server, target)
					* (grudge != null && target != null && target.id() == grudge.id() ? GRUDGE_RAIDS : 1.0F);
			if (target != null && random.nextFloat() < chance) {
				start(level, camp, target);
			} else if (target == null && band) {
				// (r3) nobody near any town in reach: it may go all the same, where no one sees
				Faction unseen = grudge != null && !grudge.fallen() && !playerNear(level, grudge.seat(), PLAYER_RANGE) && horizontal(grudge.seat(), camp.seat()) < REACH * GRUDGE_REACH
					&& now - RAIDED.getOrDefault(grudge.id(), -TARGET_COOLDOWN_TICKS) >= TARGET_COOLDOWN_TICKS ? grudge : unseenTarget(server, level, camp);
				float odds = Moons.raidChance(server, RAID_CHANCE) * seasonFactor(level) * (shortOfFood(level, camp, data) ? BAND_HUNGRY_RAIDS : 1.0F);
				if (unseen != null && random.nextFloat() < odds * TownProjects.raidFactor(server, unseen)) {
					CampRaiders.raidUnseen(level, camp, unseen, partySize(camp.holdings().count(Folk.BARBARIAN)));
				}
			}
		}
	}

	/** (r2) A camp that raids with its own band is short of food: less in its larder than one meal for each of its raiders. */
	private static boolean shortOfFood(ServerLevel level, Faction camp, Camps.CampData data) {
		return level.isPositionEntityTicking(data.center()) && CampLarder.count(level, data.center(), CampLarder::food) < camp.holdings().count(Folk.BARBARIAN);
	}

	/**
	 * (a3) Whether {@code camp} goes for {@code grudge}, the realm it holds a grudge against, before the nearest: it can be
	 * raided now (loaded, a player near, not raided lately nor under raid) and it's within half again the usual reach.
	 */
	private static boolean grudged(MinecraftServer server, ServerLevel level, Faction camp, @Nullable Faction grudge) {
		long now = level.getGameTime();
		return grudge != null && !grudge.fallen() && !SolmereConquests.busy(server, grudge.id()) && horizontal(grudge.seat(), camp.seat()) < REACH * GRUDGE_REACH
			&& level.isPositionEntityTicking(grudge.seat()) && playerNear(level, grudge.seat(), PLAYER_RANGE)
			&& now - RAIDED.getOrDefault(grudge.id(), -TARGET_COOLDOWN_TICKS) >= TARGET_COOLDOWN_TICKS
			&& ACTIVE.values().stream().noneMatch(r -> r.target == grudge.id());
	}

	/** A plain camp's party for a band of {@code band} raiders. */
	static int partySize(int band) {
		return Math.min(PARTY_MAX, PARTY_BASE + band / PARTY_PER);
	}

	/** (r3) The nearest settlement within {@link #REACH} of {@code camp} with no player near it, not raided lately nor under raid. */
	private static @Nullable Faction unseenTarget(MinecraftServer server, ServerLevel level, Faction camp) {
		long now = level.getGameTime();
		Faction best = null;
		double bestDist = REACH * REACH;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || SolmereConquests.busy(server, f.id()) || f.type() == FactionType.BARBARIAN || now - RAIDED.getOrDefault(f.id(), -TARGET_COOLDOWN_TICKS) < TARGET_COOLDOWN_TICKS) {
				continue;
			}
			double d = horizontal(f.seat(), camp.seat());
			if (d >= bestDist || playerNear(level, f.seat(), PLAYER_RANGE) || ACTIVE.values().stream().anyMatch(r -> r.target == f.id())) {
				continue;
			}
			best = f;
			bestDist = d;
		}
		return best;
	}

	/** (r3) {@code camp} raided {@code target} out of anyone's sight just now. */
	static void noteUnseen(ServerLevel level, Faction camp, Faction target, long now) {
		RAIDED.put(target.id(), now);
		Camps.noteRaid(level.getServer(), camp.id(), now);
	}

	/**
	 * (r1) {@code m}, one of {@code camp}'s band who walked off to its raid, is out of sight: at the muster and on the raid's roll,
	 * if the raid is still going there. False if it isn't.
	 */
	static boolean joined(ServerLevel level, int camp, Mob m) {
		Raid raid = ACTIVE.get(camp);
		Faction target = raid == null ? null : Factions.get(level.getServer(), raid.target);
		if (raid == null || raid.phase == Phase.RETURN || raid.muster == null || target == null) {
			return false;
		}
		CampRaiders.toMuster(level, m, target, raid.muster);
		raid.party.add(m.getUUID());
		return true;
	}

	/** The nearest standing settlement within {@link #REACH} of {@code camp} that has a player near it and hasn't been raided lately. */
	static @Nullable Faction target(MinecraftServer server, ServerLevel level, Faction camp) {
		return target(server, level, camp, false);
	}

	/** (medieval picks) Whether {@code camp} is a goblin village up in the mountains (or the high hills). */
	static boolean mountainGoblins(ServerLevel level, Faction camp) {
		var biome = Loaded.biome(level, camp.seat());
		return Camps.goblin(level.getServer(), camp.id()) && (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL)
			|| biome.is(net.minecraft.world.level.biome.Biomes.GROVE) || camp.seat().getY() >= HIGH_GROUND);
	}

	/** (medieval picks) Whether {@code f} is one of the north's settlements: in snowy or taiga land. */
	static boolean northern(ServerLevel level, Faction f) {
		Climate climate = Climate.at(level, f.seat());
		return climate == Climate.SNOWY || climate == Climate.TAIGA;
	}

	/** {@link #target(MinecraftServer, ServerLevel, Faction)}, only among the north's settlements if {@code north}. */
	static @Nullable Faction target(MinecraftServer server, ServerLevel level, Faction camp, boolean north) {
		long now = level.getGameTime();
		boolean pirates = Camps.pirate(server, camp.id());
		Faction best = null;
		double bestDist = REACH * REACH;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || SolmereConquests.busy(server, f.id()) || f.type() == FactionType.BARBARIAN && !Brutality.rival(server, camp, f) || now - RAIDED.getOrDefault(f.id(), -TARGET_COOLDOWN_TICKS) < TARGET_COOLDOWN_TICKS) {
				continue;
			}
			double d = horizontal(f.seat(), camp.seat());
			if (d >= bestDist || !level.isPositionEntityTicking(f.seat()) || !playerNear(level, f.seat(), PLAYER_RANGE)) {
				continue;
			}
			if (ACTIVE.values().stream().anyMatch(r -> r.target == f.id())) {
				continue;
			}
			if ((Camps.orc(server, camp.id()) || Camps.goblin(server, camp.id())) && TribePacts.spared(server, camp, f)) {
				// (0.7.441) a haven that lives alongside the tribes isn't raided by them; (0.7.443) nor one that pays them
				continue;
			}
			if (HordeCity.spared(server, camp, f)) {
				// (0.7.491) nor a realm that pays the greenskin king tribute
				continue;
			}
			if (pirates && !PirateCoves.coastal(level, f)) {
				// (0.7.42) pirates raid only from the sea
				continue;
			}
			if (north && !northern(level, f)) {
				continue;
			}
			best = f;
			bestDist = d;
		}
		return best;
	}

	/**
	 * (0.7.491) The target of the warpath {@code camp}'s greenskin realm is on ({@link HordeCity#warpath}), if it can be
	 * raided now: loaded, a player near its seat, and this camp not already at it.
	 */
	private static @Nullable Faction warpathTarget(MinecraftServer server, ServerLevel level, Faction camp) {
		Faction f = HordeCity.warpath(server, camp);
		if (f == null || SolmereConquests.busy(server, f.id()) || !level.isPositionEntityTicking(f.seat()) || !playerNear(level, f.seat(), PLAYER_RANGE)) {
			return null;
		}
		return f;
	}

	/** The nearest standing settlement to {@code camp}, however far (for {@code /faction camp raid}). */
	static @Nullable Faction nearestTarget(MinecraftServer server, Faction camp) {
		Faction best = null;
		double bestDist = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			double d = horizontal(f.seat(), camp.seat());
			if (!f.fallen() && f.type() != FactionType.BARBARIAN && d < bestDist) {
				best = f;
				bestDist = d;
			}
		}
		return best;
	}

	/** Musters {@code camp}'s war party on {@code target}'s land and sends it in. False if there was nowhere loaded to muster. */
	static boolean start(ServerLevel level, Faction camp, Faction target) {
		if (SolmereConquests.busy(level.getServer(), target.id())) {
			return false;
		}
		if (FieldMusters.feud(level, camp, target) || FieldMusters.beforeWalls(level, camp, target)) {
			// (Andy's field-battle picks o2, o4) a camp's feud with another met in the open instead, as a field battle; an
			// illager hold's army met before the walls
			return true;
		}
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		if (Sides.holdsBack(level, Rivals.of(server, camp.id()))) {
			// (short of stores, or lately beaten: half its raids stay home)
			return false;
		}
		boolean pirates = Camps.pirate(server, camp.id());
		BlockPos muster = pirates ? PirateCoves.landing(level, target) : muster(level, camp, target);
		if (muster == null || raiding(camp.id())) {
			return false;
		}
		long now = level.getGameTime();
		// ((Andy's camp raid pick r1) a plain barbarian camp's party is its own band, walking out of the camp: CampRaiders)
		boolean ownBand = CampPosts.kept(server, camp.id());
		Camps.CampData campData = Camps.data(server, camp.id());
		List<Mob> drafted = ownBand && campData != null ? CampRaiders.draft(level, camp, campData.center(), partySize(camp.holdings().count(Folk.BARBARIAN)))
			: List.of();
		if (ownBand && drafted.isEmpty()) {
			return false;
		}
		Raid raid = new Raid(camp.id(), target.id(), now);
		raid.muster = muster;
		ACTIVE.put(camp.id(), raid);
		RAIDED.put(target.id(), now);
		// (0.7.530) a watchtower warns players near the town where the party musters
		TownProjects.watch(level, target, muster);
		// (0.7.443) a tribe that favours one of the raided realm's own may send them a war band
		TribePacts.called(level, target, camp);
		Camps.noteRaid(server, camp.id(), now);
		boolean illagers = Camps.illager(server, camp.id()), orcs = Camps.orc(server, camp.id()), goblins = Camps.goblin(server, camp.id());
		int band = illagers ? Illagers.fighters(camp) : orcs ? OrcCamps.fighters(camp) : goblins ? GoblinVillages.goblins(camp) : pirates ? PirateCoves.fighters(camp)
			: camp.holdings().count(Folk.BARBARIAN);
		// ((0.7.491) a warpath's bands are bigger)
		Faction path = HordeCity.warpath(server, camp);
		boolean warpath = path != null && path.id() == target.id();
		// ((medieval picks) and a mountain goblin horde coming down on the north is a swarm)
		boolean horde = !warpath && mountainGoblins(level, camp) && northern(level, target);
		int size = warpath ? Math.min(HordeCity.PARTY_MAX, PARTY_BASE + HordeCity.PARTY_EXTRA + band / PARTY_PER)
			: horde ? Math.min(HORDE_MAX, PARTY_BASE + HORDE_EXTRA + band / PARTY_PER) : Math.min(PARTY_MAX, PARTY_BASE + band / PARTY_PER);
		if (ownBand) {
			for (Mob m : CampRaiders.setOut(level, camp, target, muster, drafted)) {
				raid.party.add(m.getUUID());
			}
			size = 0;
		}
		for (int i = 0; i < size; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, muster.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
			Mob member = member(level, camp, i, at, target.seat(), RAID_HOME_RADIUS, true);
			if (member == null) {
				continue;
			}
			if (member instanceof Worker w) {
				// (after it's added: its load mustn't take it for a stray)
				w.setTask(TASK);
				// (0.5.47) some ride steppe ponies (not pirates: they come ashore from their ship)
				if (!pirates) {
					Stables.pony(level, w, camp, i);
				}
			}
			raid.party.add(member.getUUID());
		}
		// an orc or a barbarian band takes its drummer along (Drummers)
		Drummers.join(level, camp.id(), raid.party);
		tell(level, target.seat(), Component.translatable(illagers ? "message.jaymoskingdoms.raid.announce.illager"
				: orcs ? "message.jaymoskingdoms.raid.announce.orc" : pirates ? "message.jaymoskingdoms.raid.announce.pirate"
				: "message.jaymoskingdoms.raid.announce",
			camp.name(), target.name()).withStyle(ChatFormatting.RED));
		for (ServerPlayer player : players(level, target.seat(), ANNOUNCE_RANGE)) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2.0F, 0.8F);
		}
		if (pirates) {
			// (0.7.42) their ship stands off the landing while it's on
			PirateCoves.raidStarted(level, camp, muster);
		}
		// its praised fighters and bought swords go too (docs/Pawn-Plan.md rows A3, A6)
		BandTallies.raidStarted(level, camp, target, muster);
		JaymosKingdoms.LOGGER.info("{} raids {} with {} raiders from {}", camp.name(), target.name(), raid.party.size(), muster);
		return true;
	}

	/**
	 * One of {@code camp}'s fighters, the {@code i}th of a band, made at {@code at} and kept within {@code radius} of
	 * {@code home}: a pillager or vindicator for an illager camp, else its own kind (an MCA villager in a raider's place
	 * with MCA). {@code raid}: on a raid (an illager's tag says so; a raider's task is the caller's to set).
	 */
	static @Nullable Mob member(ServerLevel level, Faction camp, int i, BlockPos at, BlockPos home, int radius, boolean raid) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		boolean pirates = Camps.pirate(server, camp.id());
		boolean illagers = Camps.illager(server, camp.id()), orcs = Camps.orc(server, camp.id()), goblins = Camps.goblin(server, camp.id());
		if (illagers) {
			int role = i % (PILLAGERS_PER_VINDICATOR + 1) == PILLAGERS_PER_VINDICATOR ? Illagers.VINDICATOR : Illagers.PILLAGER;
			return Illagers.spawn(level, camp, role, at, home, radius, raid);
		}
		if (raid && !pirates && !orcs && !goblins) {
			// (a barbarian camp a pillager band lives with sends some of the band along, MohkneeBands)
			Mob band = MohkneeBands.raider(level, camp, i, at, home, radius, raid);
			if (band != null) {
				return band;
			}
		}
		Folk raider = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (raider == null) {
			return null;
		}
		raider.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		// (0.5.47) an orc war band: grunts, every third one a ranger
		int role = pirates ? (i % PIRATES_PER_GUNNER == PIRATES_PER_GUNNER - 1 ? Pirates.GUNNER
				: i % PIRATES_PER_BOMBARDIER == 1 ? Pirates.BOMBARDIER : Pirates.DECKHAND)
			: goblins ? i % ORCS_PER_RANGER == ORCS_PER_RANGER - 1 ? Goblins.SLINGER : Goblins.GOBLIN
			: !orcs ? Folk.BARBARIAN : i % ORCS_PER_RANGER == ORCS_PER_RANGER - 1 ? Orcs.RANGER : Orcs.GRUNT;
		raider.setup(role, camp, home, radius);
		// (a bandit hold's raiders in their masks)
		IllagerSites.dress(raider, camp.id(), false);
		level.addFreshEntity(raider);
		// (0.7.295) with MCA, an MCA villager in his place (Andy, retiring the folk: "all mca please")
		if (McaCompat.raider(level, raider) instanceof Mob v && v instanceof Worker) {
			return v;
		}
		return raider;
	}

	/** Loaded open ground on {@code target}'s land toward {@code camp}, a march from its seat. */
	private static @Nullable BlockPos muster(ServerLevel level, Faction camp, Faction target) {
		double dx = camp.seat().getX() - target.seat().getX(), dz = camp.seat().getZ() - target.seat().getZ();
		double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
		for (int distance : MUSTER_DISTANCE) {
			double d = Math.min(distance, Math.max(8.0, len - 8.0));
			BlockPos column = target.seat().offset(Mth.floor(dx / len * d), 0, Mth.floor(dz / len * d));
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (level.getFluidState(at.below()).isEmpty() && level.getFluidState(at).isEmpty()) {
				return at;
			}
		}
		return null;
	}

	// ---- driving ---------------------------------------------------------------------------------------------------

	static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		for (int[] lost : UNDO) {
			// (camp, role: a barbarian, or one of an orc war band)
			int role = lost[1];
			Factions.update(server, lost[0], f -> f.withHoldings(f.holdings().adjust(role, 1).adjustVacancy(role, -1)));
		}
		UNDO.clear();
		if (!STRAYS.isEmpty()) {
			List<Mob> strays = List.copyOf(STRAYS);
			STRAYS.clear();
			for (Mob stray : strays) {
				Raid raid = ACTIVE.get(campOf(stray));
				// (looked at a tick late: a new war party's illagers load before they're on its roll)
				if (stray.isAlive() && !stray.isRemoved() && (raid == null || !raid.party.contains(stray.getUUID()))) {
					goHome(level, Factions.get(server, campOf(stray)), stray);
				}
			}
		}
		long now = level.getGameTime();
		if (now % CHECK_TICKS == 0) {
			consider(server, level);
		}
		if (now % TICK != 0) {
			return;
		}
		for (Raid raid : List.copyOf(ACTIVE.values())) {
			drive(level, raid, now);
		}
	}

	private static void drive(ServerLevel level, Raid raid, long now) {
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, raid.camp);
		Faction target = Factions.get(server, raid.target);
		List<Mob> party = new ArrayList<>();
		for (UUID id : raid.party) {
			if (level.getEntity(id) instanceof Mob raider && raider.isAlive()) {
				party.add(raider);
			}
		}
		if (camp == null || camp.fallen()) {
			// (its chief is dead: see scatter)
			end(level, raid, party, null);
			return;
		}
		if (party.isEmpty() && raid.phase != Phase.RETURN && CampRaiders.leavingFor(raid.camp)) {
			// ((r1) its band is still walking out of the camp: they join it at the muster once out of sight)
			return;
		}
		if (party.isEmpty()) {
			if (raid.phase != Phase.RETURN && target != null) {
				tell(level, target.seat(), Component.translatable("message.jaymoskingdoms.raid.beaten", camp.name()).withStyle(ChatFormatting.GREEN));
				// (Black Panther k5: its people thank whoever fought it off)
				SettlementThanks.over(level, raid.camp, target, true);
			}
			end(level, raid, party, camp);
			return;
		}
		if (now - raid.started > RAID_MAX_TICKS) {
			end(level, raid, party, camp);
			return;
		}
		if (target == null || target.fallen()) {
			raid.phase = Phase.RETURN;
		}
		// (an orc or barbarian band's drummers beat it on: slow as it comes, quicker once it's on the town; none left, no drums)
		List<Mob> drummers = Drummers.of(party);
		if (raid.phase != Phase.RETURN && now >= raid.drumsFrom) {
			Drummers.play(raid.camp, drummers, raid.phase == Phase.MARCH ? Drummers.Pace.MARCH : Drummers.Pace.ATTACK, Drummers.REACH, now);
		}
		if (Camps.goblin(server, raid.camp) && (raid.sighted || raid.phase != Phase.MARCH)) {
			// (a goblin band keeps its racket up from when it's first seen until the raid ends, CampRacket)
			CampRacket.keep(level, raid.camp, party, List.of(), now);
		}
		switch (raid.phase) {
			case MARCH -> {
				boolean arrived = now - raid.phaseAt > MARCH_TICKS;
				// (its big call as it first comes into sight; the drummers take over when it ends)
				if (!raid.sighted && WarDrums.crest(level, raid.camp, party, now)) {
					raid.sighted = true;
					CampCalls call = CampCalls.of(Camps.kind(server, raid.camp));
					raid.drumsFrom = call == null ? now : now + call.crestTicks;
				}
				// a camp that has got into this town before comes the same way in (docs/Pawn-Plan.md row B2)
				BlockPos way = Wayfinding.wayIn(server, raid.camp, raid.target);
				raid.pastWay |= way == null || RaidFormation.near(party, way, 6) || now - raid.phaseAt > MARCH_TICKS / 3;
				BlockPos goal = raid.pastWay ? target.seat() : way;
				arrived |= RaidFormation.near(party, target.seat(), ARRIVE_RANGE);
				boolean ordered = raid.formation.drive(level, party, goal, !arrived, now);
				for (Mob raider : party) {
					if (!arrived && !ordered && RaidFormation.available(raider) && Comrades.target(raider) == null) {
						walk(level, raider, goal);
					}
					if (!raid.wayNoted && raider.distanceToSqr(Vec3.atCenterOf(target.seat())) < Wayfinding.WAY_IN_NEAR * Wayfinding.WAY_IN_NEAR) {
						raid.wayNoted = true;
						Wayfinding.noteWayIn(server, raid.camp, raid.target, raider.blockPosition());
						if (way != null) {
							Callouts.say(raider, "raid.way", null, false);
						}
					}
				}
				if (arrived) {
					raid.phase = Phase.PLUNDER;
					raid.phaseAt = now;
					Economy.noteAttack(server, target, party.getFirst());
					tell(level, target.seat(), Component.translatable("message.jaymoskingdoms.raid.arrive", camp.name(), target.name())
						.withStyle(ChatFormatting.RED));
				}
			}
			case PLUNDER -> {
				Economy.noteAttack(server, target, party.getFirst());
				BlockPos depot = Builders.depot(target);
				if (raid.loose == null) {
					raid.loose = new ArrayList<>(Plunder.looseAll(level, target, LOOSE_SCAN));
				}
				// (0.7.490) once the storehouse is bare they break into the chests and barrels standing about the land
				boolean bare = !raid.loose.isEmpty() && Storage.contents(level, target).isEmpty();
				boolean done = true;
				List<Mob> free = party.stream().filter(m -> !carrying(m) && !raid.emptyHanded.contains(m.getUUID())).toList();
				boolean fighting = raid.formation.drive(level, free, depot, false, now);
				for (Mob raider : party) {
					for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, raider.getBoundingBox().inflate(GOLEM_RANGE),
						g -> g.isAlive() && g.getTarget() == null)) {
						golem.setTarget(raider);
					}
					if (carrying(raider) || raid.emptyHanded.contains(raider.getUUID())) {
						continue;
					}
					if (Drummers.is(raider)) {
						// (a drummer carries nothing off: it keeps with the band and plays)
						if (Drummers.holdsBack(raider) && RaidFormation.available(raider)) {
							walk(level, raider, depot);
						}
						continue;
					}
					done = false;
					if (fighting || !RaidFormation.available(raider) || Comrades.target(raider) != null) {
						continue;
					}
					// (gv_raid_beasts) a free raider may turn on the town's livestock first
					if (KidnapRaids.step(level, raider, target, camp) || RaidBeasts.pick(level, raider, target)) {
						continue;
					}
					// (0.7.490) the last loose chest may have gone to an earlier raider this pass: back to the depot then
					bare &= !raid.loose.isEmpty();
					BlockPos aim = bare ? raid.loose.get(Math.floorMod(raider.getUUID().hashCode(), raid.loose.size())) : depot;
					if (raider.distanceToSqr(Vec3.atCenterOf(aim)) <= LOOT_REACH * LOOT_REACH || !bare && nearStorage(raider, target)) {
						plunder(level, raider, target, raid);
						if (bare && raid.emptyHanded.remove(raider.getUUID())) {
							// (that one was bare or smashed already: on to the next)
							raid.loose.remove(aim);
						}
					} else {
						walk(level, raider, aim);
					}
				}
				if (done || now - raid.phaseAt > PLUNDER_TICKS) {
					raid.phase = Phase.RETURN;
					raid.phaseAt = now;
					for (Mob raider : party) {
						raider.setHomeTo(camp.seat(), Folk.HOME_RADIUS);
					}
				}
			}
			case RETURN -> {
				for (Mob raider : party) {
					if (raider.distanceToSqr(Vec3.atCenterOf(camp.seat())) < HOME_REACH * HOME_REACH || !playerNear(level, raider.blockPosition(), VANISH_RANGE)) {
						goHome(level, camp, raider);
						raid.party.remove(raider.getUUID());
						raid.home++;
					} else if (RaidFormation.available(raider) && Comrades.target(raider) == null) {
						walk(level, raider, camp.seat());
					}
				}
				// (raiders who wandered out of loaded land are home: they'll be sent on when they load)
				int before = raid.party.size();
				raid.party.removeIf(id -> !(level.getEntity(id) instanceof Mob));
				raid.home += before - raid.party.size();
				if (raid.party.isEmpty() && target != null) {
					if (raid.looted > 0) {
						tell(level, target.seat(), Component.translatable("message.jaymoskingdoms.raid.looted", camp.name(), raid.looted).withStyle(ChatFormatting.GOLD));
					}
					tell(level, target.seat(), raid.home > 0
						? Component.translatable("message.jaymoskingdoms.raid.withdraw", camp.name()).withStyle(ChatFormatting.GOLD)
						: Component.translatable("message.jaymoskingdoms.raid.beaten", camp.name()).withStyle(ChatFormatting.GREEN));
					if (raid.home == 0) {
						SettlementThanks.over(level, raid.camp, target, true);
					}
				}
			}
		}
	}

	/** (0.7.295) A raider's foe: a villager's is its brain's. */
	/**
	 * (0.7.295) A raider who's an MCA villager ({@code Workers.step}): true while he marches, makes for the storehouse or
	 * goes home as his raid sends him (in place of his brain); false for a fight (a foe on him or near).
	 */
	static boolean villagerStep(ServerLevel level, Worker w) {
		net.minecraft.world.entity.PathfinderMob mob = w.mob();
		if (mob instanceof Folk || !isRaider(mob) || Rulers.target(mob) != null || McaCompat.busy(mob) || Downed.isDowned(mob)) {
			return false;
		}
		Raid raid = ACTIVE.get(w.factionId());
		return raid != null && raid.party.contains(mob.getUUID()) && !Rulers.foeNear(level, mob);
	}

	private static boolean nearStorage(Mob raider, Faction target) {
		for (BlockPos pos : target.holdings().storage()) {
			if (raider.distanceToSqr(Vec3.atCenterOf(pos)) <= LOOT_REACH * LOOT_REACH) {
				return true;
			}
		}
		return false;
	}

	/** (0.7.490) What a raider (or a war's victor) takes first: coin of any realm, anything gold, iron and diamonds. */
	static boolean valuable(ItemStack s) {
		return Plunder.valuable(s);
	}

	/**
	 * A raider at the settlement takes what he can carry ({@link Plunder#take}): coin now and then, valuables from its
	 * storage first, then the chests and barrels standing loose on its land, which he breaks into (0.7.490).
	 */
	private static void plunder(ServerLevel level, Mob raider, Faction target, Raid raid) {
		ItemStack taken = Plunder.take(level, raider, target, LOOT_PER_RAIDER, Plunder.SMASH_CHANCE, PirateCoves.is(level.getServer(), raid.camp));
		if (taken.isEmpty()) {
			raid.emptyHanded.add(raider.getUUID());
			return;
		}
		raid.looted += taken.getCount();
		setCarried(raider, taken);
	}

	/** Sends {@code raider} toward {@code to}, a waypoint at a time (long paths fail). */
	private static void walk(ServerLevel level, Mob raider, BlockPos to) {
		if (!raider.getNavigation().isDone() && level.getGameTime() % (TICK * 4) != 0) {
			return;
		}
		double dx = to.getX() + 0.5 - raider.getX(), dz = to.getZ() + 0.5 - raider.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		BlockPos goal = to;
		if (len > WAYPOINT) {
			BlockPos column = BlockPos.containing(raider.getX() + dx / len * WAYPOINT, raider.getY(), raider.getZ() + dz / len * WAYPOINT);
			goal = com.jaymoskingdoms.Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : column;
		}
		raider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, MARCH_SPEED);
	}

	/** A raider is home: what he carries goes into the loot pile (or is kept for it), and he rejoins the camp. */
	private static void goHome(ServerLevel level, @Nullable Faction camp, Mob raider) {
		Drummers.leave(raider);
		ItemStack load = takeCarried(raider);
		if (camp != null && !camp.fallen() && !load.isEmpty()) {
			// ((0.7.490) a greenskin camp bends what it brings home)
			Camps.deposit(level, camp, Camps.orc(level.getServer(), camp.id()) || Camps.goblin(level.getServer(), camp.id()) ? Plunder.bend(load) : load);
		} else if (!load.isEmpty()) {
			raider.spawnAtLocation(level, load);
		}
		if (CampRaiders.home(level, camp, raider)) {
			// ((r1) one of the camp's own band: back to it, not out of the world)
			return;
		}
		// ((0.7.295) a villager out of MCA's family tree too)
		McaCompat.vanish(raider);
	}

	private static void end(ServerLevel level, Raid raid, List<Mob> party, @Nullable Faction camp) {
		KidnapRaids.raidEnded(raid.camp);
		ACTIVE.remove(raid.camp);
		// (whoever fought a raid that wasn't beaten is forgotten with it)
		SettlementThanks.over(level, raid.camp, null, false);
		// (0.7.530) the town is left to pick up the pieces
		TownTroubles.event(level.getServer(), raid.target, TownTroubles.RAID, Integer.toString(raid.camp));
		// (am-upgrades) and its lord, threatened, minded to build
		Faction threatened = Factions.get(level.getServer(), raid.target);
		if (threatened != null) {
			Defences.afterThreat(level, threatened);
		}
		for (Mob raider : party) {
			goHome(level, camp, raider);
		}
	}

	// ---- events ------------------------------------------------------------------------------------------------------

	/**
	 * A raider of {@code camp} fell: off the party; the camp doesn't count the loss (a barbarian's death is undone on its
	 * roster: {@code folk}); a player who killed him earns the target's thanks.
	 */
	static void raiderDied(ServerLevel level, LivingEntity raider, int camp, DamageSource source, boolean folk) {
		if (folk && !(raider instanceof Worker sailor && Pirates.offRoster(sailor.role())) && !raider.entityTags().contains(CampRaiders.TAG)) {
			// ((r1) one of the camp's own band who falls is gone until it grows again: its loss stands)
			// ((0.7.42) a pirate gunner in a landing party was never on the roster)
			UNDO.add(new int[] {camp, raider instanceof Worker f ? f.role() : Folk.BARBARIAN});
		}
		Raid raid = ACTIVE.get(camp);
		if (raid == null) {
			return;
		}
		raid.party.remove(raider.getUUID());
		Faction target = Factions.get(level.getServer(), raid.target);
		if (target != null && target.type() != FactionType.BARBARIAN && source.getEntity() instanceof ServerPlayer player) {
			Reputation.change(player, target, REP_RAIDER_SLAIN);
			SettlementThanks.felled(camp, player);
		}
	}

	/** A raider loaded: if his raid is over (or was lost to a restart), he's sent home next tick. */
	static void loaded(Entity entity) {
		if (entity instanceof Mob raider && isRaider(entity)) {
			Raid raid = ACTIVE.get(campOf(raider));
			if (raid == null || !raid.party.contains(raider.getUUID())) {
				STRAYS.add(raider);
			}
		}
	}

	/** The camp a raider (of either kind) belongs to. */
	/** The camp {@code raider} marches for (-1: none). */
	static int campOfRaider(Mob raider) {
		return campOf(raider);
	}

	private static int campOf(Mob raider) {
		if (raider instanceof Worker folk) {
			return folk.factionId();
		}
		Illagers.Tag tag = Illagers.tag(raider);
		return tag == null ? -1 : tag.camp();
	}

	/** {@code camp}'s chief is dead: its raiders lose heart and flee, dropping their plunder. */
	static void scatter(ServerLevel level, int camp) {
		Raid raid = ACTIVE.remove(camp);
		if (raid == null) {
			return;
		}
		for (UUID id : raid.party) {
			if (level.getEntity(id) instanceof Mob raider && raider.isAlive()) {
				ItemStack load = takeCarried(raider);
				if (!load.isEmpty()) {
					raider.spawnAtLocation(level, load);
				}
				if (CampRaiders.home(level, Factions.get(level.getServer(), camp), raider)) {
					// ((r1) one of the camp's own band runs home, not out of the world)
					continue;
				}
				level.sendParticles(ParticleTypes.POOF, raider.getX(), raider.getY() + 1.0, raider.getZ(), 10, 0.3, 0.5, 0.3, 0.02);
				McaCompat.vanish(raider);
			}
		}
	}

	static void clear() {
		ACTIVE.clear();
		RAIDED.clear();
		UNDO.clear();
		STRAYS.clear();
	}

	// ---- helpers -----------------------------------------------------------------------------------------------------

	/** What {@link #horizontal} answers for two places in different bands of a stacked world: further than anything reaches. */
	static final double NO_ROAD = 1.0e18;

	/**
	 * How far apart two places are over the ground (squared). In a stacked world a place in the Aether and one below it
	 * have no road between them ({@link Stacked#band}), so they are {@link #NO_ROAD} apart: nothing that goes by this
	 * (wars, raids, rivalries, spacing) reaches from one to the other.
	 */
	public static double horizontal(BlockPos a, BlockPos b) {
		if (a.getY() != b.getY()) {
			MinecraftServer server = Rulers.server();
			if (server != null && Stacked.band(server, a.getY()) != Stacked.band(server, b.getY())) {
				return NO_ROAD;
			}
		}
		double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	public static boolean playerNear(ServerLevel level, BlockPos pos, double range) {
		return !players(level, pos, range).isEmpty();
	}

	static List<ServerPlayer> players(ServerLevel level, BlockPos pos, double range) {
		double r2 = range * range;
		return level.players().stream().filter(p -> !p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(pos)) <= r2).toList();
	}

	/** Tells the players near {@code pos}. */
	static void tell(ServerLevel level, BlockPos pos, Component message) {
		// (no words in chat: the town cries it, or it's news)
		Heard.tell(level, Vec3.atCenterOf(pos), ANNOUNCE_RANGE, message);
	}
}
