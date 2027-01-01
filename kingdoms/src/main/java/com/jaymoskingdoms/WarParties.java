package com.jaymoskingdoms;

import com.jaymoskingdoms.WarData.War;
import com.jaymoskingdoms.fight.tactics.BreakOff;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.player.faith.Blessings;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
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
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import com.jaymoskingdoms.money.Money;
import org.jspecify.annotations.Nullable;

/**
 * NPC war parties, as the barbarians' {@link Raids} but between realms: while a war is on, each side now and then sends
 * a party of soldiers against a realm of the other side that has a player near its seat (so it's seen). The party
 * musters on the enemy's land, on its frontier toward the attacker where it can; its bearer plants their banner on the
 * first chunk it can claim and leaves {@link #BANNER_GUARDS} to hold it; the rest march on the seat, plant a banner
 * there (a siege) and fight round it in waves ({@link Sieges}); then the survivors withdraw. Its size comes from the
 * army of the realm that sends it. A party is mustered for the march: it isn't on the realm's roster, and its dead
 * aren't replaced. Parties aren't saved: soldiers left after a restart go home.
 *
 * <p>(0.5.28) <b>Marching with a party.</b> A player sworn to a realm at war can join its side's party in the field with
 * the Faction tab's Join the war party ({@link MenuNet}); with none out, standing at their realm's seat, they call one up there, and it marches the
 * whole way to the nearest enemy seat with them ({@link #join}).
 *
 * <p>(0.5.28) <b>The spoils cart.</b> Every party takes a horse-drawn storage cart (a {@link Wagon} with its carter), or
 * it doesn't march. When its siege is over, the party sacks the seat ({@link #seize}): a share of the enemy's treasury
 * and goods from its storehouse go into the cart, which hauls them home into the realm's storehouse and treasury; the
 * players who marched get a cut and the realm's thanks ({@link #deliver}). Break the cart open, or kill its horse or
 * carter, and the spoils spill on the ground for the taking ({@link #cartBroken}). If the soldiers fall, a laden cart
 * goes on home alone.
 *
 * <p><b>The siege train.</b> A realm's party with soldiers enough brings siege engines, pushed by their crews
 * ({@link SiegeTrain}).
 */
public final class WarParties {
	/** How often each side of a war considers sending a party (ticks), the chance it does, and the least time between two (ticks). */
	static final int CHECK_TICKS = 200;
	static final float PARTY_CHANCE = 0.15F;
	static final long COOLDOWN_TICKS = 6000L;
	/** A party goes against a realm with a player this near its seat. */
	static final double PLAYER_RANGE = 96.0;
	/** The party: a base, one more per this many of the army (guards and archers), at most this many. */
	static final int PARTY_BASE = 3, PARTY_PER = 3, PARTY_MAX = 9;
	/** Soldiers left to hold the frontier banner (the party keeps at least {@code MARCHERS_KEPT} marching). */
	static final int BANNER_GUARDS = 2, MARCHERS_KEPT = 2;
	/** Where it musters: this far from the enemy's seat toward the attacker (the first loaded place that's claimable, else any loaded one). */
	static final int[] MUSTER_DISTANCE = {104, 96, 88, 112, 80, 72, 64, 120, 56, 48};
	/** How often parties are driven (ticks); their pace; waypoints this far ahead. */
	static final int TICK = 10;
	static final double MARCH_SPEED = 1.0, WAYPOINT = 16.0;
	/** It has arrived at the seat this near it, or after this long (ticks). */
	static final double ARRIVE_RANGE = 16.0;
	static final long MARCH_TICKS = 20 * 120;
	/** The siege: soldiers keep within this of their banner (its waves and lulls are {@link Sieges}'). */
	static final int SIEGE_RADIUS = 14, HOLD_RADIUS = 6;
	/** Withdrawing: a soldier is gone this near his own seat, or once no player is this near him; the whole party after this long (ticks). */
	static final double HOME_REACH = 16.0, VANISH_RANGE = 48.0;
	static final long PARTY_MAX_TICKS = 20 * 60 * 16;
	/** What soldiers' {@link Folk#task} says. */
	static final String TASK = "war";
	/** (0.5.28) A party called up by a player: it musters within this of their realm's seat; its march may take this long, the whole outing this long (ticks). */
	static final double CALL_RANGE = 64.0;
	static final long JOINED_MARCH_TICKS = 20 * 60 * 8, JOINED_MAX_TICKS = 20 * 60 * 40;
	/** Its spoils cart keeps this far behind the party's lead on the march, and this far back from the siege. */
	static final double CART_BEHIND = 6.0, CART_SIEGE_BACK = 12.0;
	/** Marching soldiers wait for their cart when they're this far ahead of it; it's steered this far ahead at a time. */
	static final double CART_WAIT = 20.0, CART_WAYPOINT = 18.0;
	static final String CART_TAG = "jaymoskingdoms.war_cart";
	/** A realm's court caster marching with its party (and how far from its seat they're looked for, how many go). */
	static final String CASTER_TAG = "jaymoskingdoms.war_caster";
	static final double CASTER_RANGE = 128.0;
	static final int CASTERS_MAX = 2;
	/** (medieval picks) Soldiers to a squad; a squad's men keep in column behind their leader within this (blocks). */
	static final int SQUAD_SIZE = 6;
	static final double COLUMN_NEAR = 24.0;
	/** At the siege the squads' shield walls stand this far apart, this far out from the banner toward the seat (blocks). */
	static final double WALL_GAP = 2.0, WALL_AHEAD = 3.0;
	/** The players' cut of the spoils' silver (percent, shared among them), and the reputation each gains. */
	static final int PLAYERS_CUT = 25, SPOILS_REPUTATION = 15;

	public enum Phase {
		MARCH, SIEGE, RETURN
	}

	public static final class Party {
		public final int war, side, faction, target;
		final List<UUID> soldiers = new ArrayList<>();
		final Set<UUID> holders = new HashSet<>();
		public Phase phase = Phase.MARCH;
		final long started;
		long phaseAt;
		boolean frontierPlanted, seatPlanted;
		/** (0.5.28) The players marching with it, and what it carries home. */
		final Set<UUID> players = new HashSet<>();
		final List<ItemStack> spoils = new ArrayList<>();
		long spoilsSilver;
		@Nullable BlockPos lastAt, rally;
		/** Its spoils cart: carter, horse and wagon; and whether it was broken open. */
		@Nullable UUID carter, horse, wagon;
		boolean cartBroken;
		/** Set when the siege took the enemy's riches; the Crowned Sun's deed is paid once for it. */
		boolean sacked;
		/** Where its cart last got on, and when (to help it over what stops it). */
		@Nullable Vec3 cartMark;
		long cartMarkAt;
		/** Its siege engines, and the soldiers who push and work them ({@link SiegeTrain}). */
		final List<UUID> engines = new ArrayList<>();
		final Set<UUID> crew = new HashSet<>();
		/** (medieval picks) Its squads, each headed by its first, a leader ({@link Ranks#lead}): a column on the march, a shield wall at the siege. */
		final List<List<UUID>> squads = new ArrayList<>();
		/**
		 * (am-sieges) Its siege's waves ({@link Sieges}): the wave it's on (0 before the first), whether it's the lull after
		 * it, and since when; where it falls back to in a lull; whether the siege is over; each player's side in it.
		 * Muster period before the first wave: true while the siege is mustering and drawing supplies from camps.
		 */
		int wave;
		boolean lull, siegeOver, siegeEnded, muster;
		long waveAt;
		@Nullable BlockPos camp;
		/**
		 * Supplies drawn from the raider camps near its goal during the muster ({@link Sieges}); -1 while no camp has supplied
		 * it (its reinforcements come as they always have). The camps that gave, so one cleared mid-siege weakens it.
		 */
		int supply = -1;
		final List<Integer> supplyCamps = new ArrayList<>();
		final Map<UUID, Integer> sides = new HashMap<>();
		/** (am-warchest) The guards the besieged's war chest took on, the gate it shut (place, block), what the siege broke (place, what stood). */
		final List<UUID> levies = new ArrayList<>();
		final Map<Long, net.minecraft.world.level.block.state.BlockState> gate = new HashMap<>(), breaches = new HashMap<>();
		boolean strongGate;
		/** (am-sappers) Its sappers ({@link Sappers}). */
		final List<Sappers.Sapper> sappers = new ArrayList<>();
		/** (siege-war-escalade) A great war's ladders and tower ({@link Escalade}), or null. */
		Escalade.@Nullable State escalade;
		/** (walled-city picks s1, s2) Its siege of a walled city ({@link CitySieges}), or null; beaten off at the last wave short of the keep. */
		CitySieges.@Nullable Front city;
		boolean repulsed;
		/** (am-homeraid) The homestead it marches on, and whose, instead of a realm's seat ({@link HomeRaids}). */
		@Nullable BlockPos home;
		@Nullable UUID homeOwner;

		boolean laden() {
			return !this.spoils.isEmpty() || this.spoilsSilver > 0;
		}

		Party(int war, int side, int faction, int target, long now) {
			this.war = war;
			this.side = side;
			this.faction = faction;
			this.target = target;
			this.started = now;
			this.phaseAt = now;
		}
	}

	/** "war|side" → its party in the field; and when each last sent one. */
	private static final Map<String, Party> ACTIVE = new HashMap<>();
	private static final Map<String, Long> LAST = new HashMap<>();
	/** Realms whose soldier fell (the roster's loss is undone next tick: parties aren't on it). */
	private static final List<Integer> UNDO = new ArrayList<>();
	/** Soldiers loaded with no party to belong to (sent home next tick). */
	private static final List<PathfinderMob> STRAYS = new ArrayList<>();
	/** Spoils carts (carter, horse, wagon) loaded with no party (sent away next tick). */
	private static final List<Entity> STRAY_CARTS = new ArrayList<>();

	private WarParties() {
	}

	private static String key(int war, int side) {
		return war + "|" + side;
	}

	static boolean isSoldier(Worker folk) {
		return folk.task().equals(TASK);
	}

	/** (am-sieges) Every party in the field. */
	public static java.util.Collection<Party> active() {
		return ACTIVE.values();
	}

	/** (am-homeraid) Where {@code party} marches: the homestead it's sent against, else its target's seat; null if neither stands. */
	public static @Nullable BlockPos goal(MinecraftServer server, Party party) {
		if (party.home != null) {
			return party.home;
		}
		Faction target = party.target >= 0 ? Factions.get(server, party.target) : null;
		return target == null ? null : target.seat();
	}

	/** A party of {@code war} is in the field. */
	static boolean fighting(int war) {
		return ACTIVE.values().stream().anyMatch(p -> p.war == war);
	}

	/**
	 * (0.7.65) Where a party marching on (or besieging) {@code faction} is: its lead, or its target's seat before it's
	 * been seen; null if none is coming ({@link WarAlert}).
	 */
	static @Nullable BlockPos incoming(MinecraftServer server, int faction) {
		for (Party party : ACTIVE.values()) {
			if (party.target == faction && party.phase != Phase.RETURN) {
				if (party.lastAt != null) {
					return party.lastAt;
				}
				Faction from = Factions.get(server, party.faction);
				return from != null ? from.seat() : null;
			}
		}
		return null;
	}

	// ---- sending -------------------------------------------------------------------------------------------------------

	private static void consider(MinecraftServer server, ServerLevel level, long now) {
		RandomSource random = level.getRandom();
		for (War war : WarData.wars(server)) {
			if (!war.active() || Wars.joined(server, war)) {
				// (a war whose sides have since joined, waiting on Wars.check to end it, sends no one)
				continue;
			}
			for (int side : new int[] {war.attacker().principal(), war.defender().principal()}) {
				String key = key(war.id(), side);
				// (0.7.224) a great war's parties go twice as often
				long cooldown = GreatWars.great(server, war) ? COOLDOWN_TICKS / 2 : COOLDOWN_TICKS;
				if (ACTIVE.containsKey(key) || now - LAST.getOrDefault(key, -cooldown) < cooldown || random.nextFloat() >= Tempers.warChance(server, side, PARTY_CHANCE)
					// (field battles) not while a battle of the war is coming (the march is its host's), nor while the side that lost one rests
					|| FieldBattles.holds(server, war.id(), side, now)) {
					continue;
				}
				send(level, war, side, false);
			}
		}
	}

	/** {@code side} of {@code war} sends a party, if there's a target with a player near. Returns the party's target, or null. */
	static @Nullable Faction send(ServerLevel level, War war, int side, boolean anywhere) {
		MinecraftServer server = level.getServer();
		int enemy = Wars.otherSide(war, side);
		List<Faction> ours = Wars.members(server, side);
		if (ours.isEmpty()) {
			return null;
		}
		Faction target = null, from = null;
		double best = Double.MAX_VALUE;
		for (Faction t : Wars.members(server, enemy)) {
			if (Wars.onSide(server, t.id(), side) || !level.isPositionEntityTicking(t.seat()) || (!anywhere && !Raids.playerNear(level, t.seat(), PLAYER_RANGE))) {
				// (a realm on our own side too, its seat changed hands or its overlord pledged, is never our target)
				continue;
			}
			for (Faction f : ours) {
				if (f.id() == t.id()) {
					continue;
				}
				double d = Raids.horizontal(f.seat(), t.seat());
				if (d < best) {
					best = d;
					target = t;
					from = f;
				}
			}
		}
		if (target == null || ACTIVE.containsKey(key(war.id(), side))) {
			return null;
		}
		return start(level, war, side, from, target, null, 0) != null ? target : null;
	}

	/** Sends {@code from}'s party against {@code target}: from {@code muster} (its own seat, for a party a player calls), else on the enemy's frontier. */
	private static @Nullable Party start(ServerLevel level, War war, int side, Faction from, Faction target, @Nullable BlockPos musterAt, int extra) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		if (from.id() == target.id() || Wars.onSide(server, target.id(), side)) {
			// (never a realm's party against itself or its own side)
			return null;
		}
		BlockPos muster = musterAt != null ? musterAt : muster(level, side, Wars.otherSide(war, side), from, target);
		if (muster == null) {
			return null;
		}
		long now = level.getGameTime();
		Party party = new Party(war.id(), side, from.id(), target.id(), now);
		ACTIVE.put(key(war.id(), side), party);
		LAST.put(key(war.id(), side), now);
		int army = from.holdings().count(Folk.GUARD) + from.holdings().count(Folk.ARCHER);
		// (0.7.224) a great war's parties are bigger, and take sellswords from the war chest
		boolean great = GreatWars.great(server, war);
		int size = Math.min(great ? GreatWars.PARTY_MAX : PARTY_MAX, PARTY_BASE + army / PARTY_PER) + Tempers.warExtra(from) + extra;
		if (great) {
			size += GreatWars.draftMercs(server, war, side, GreatWars.MERCS_PER_PARTY);
		}
		for (int i = 0; i < size; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, muster.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
			Worker soldier = soldier(level, from, at, random.nextFloat() * 360.0F, target.seat());
			if (soldier == null) {
				continue;
			}
			// (0.5.14) a prosperous realm's soldiers ride, some of them
			if (i % Cavalry.PARTY_RIDER_ONE_IN == 0 && Wealth.atLeast(server, from, Wealth.Tier.PROSPEROUS)) {
				Cavalry.mount(level, soldier, from, true);
			}
			party.soldiers.add(soldier.getUUID());
		}
		squads(level, party);
		// (Andy, 2026-11-12) its court casters march too, all but one, who stays so the realm is never without
		if (!party.soldiers.isEmpty()) {
			for (Worker caster : casters(level, from)) {
				PathfinderMob mob = caster.mob();
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, muster.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
				mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, mob.getYRot(), 0.0F);
				mob.setHomeTo(target.seat(), Raids.RAID_HOME_RADIUS);
				mob.addTag(CASTER_TAG);
				party.soldiers.add(mob.getUUID());
			}
		}
		if (party.soldiers.isEmpty() || !hitchCart(level, party, from, muster, target.seat())) {
			// (no spoils cart, no march)
			for (UUID id : party.soldiers) {
				if (level.getEntity(id) instanceof PathfinderMob soldier) {
					Cavalry.dismiss(soldier);
					McaCompat.vanish(soldier);
				}
			}
			ACTIVE.remove(key(war.id(), side));
			return null;
		}
		SiegeTrain.muster(level, party, from, target.seat(), muster, great);
		// (siege-war-mantlets) its archers with mantlets to come on behind
		SiegeTrain.mantlets(level, party, from, target.seat(), muster);
		// (am-sappers) and its sappers, with their ram and kegs
		Sappers.muster(level, party, from);
		// (siege-war-escalade) a great war's, its ladders and tower
		Escalade.muster(level, party, from, target.seat(), muster, great);
		// (Andy's noble tyrant, q25) the women see it off
		NobleTyrants.seeOff(level, from, muster);
		Banners.tell(level, target.seat(), war, Component.translatable("message.jaymoskingdoms.war.party", from.name(), target.name())
			.withStyle(ChatFormatting.RED));
		for (ServerPlayer player : Raids.players(level, target.seat(), Raids.ANNOUNCE_RANGE)) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2.0F, 1.1F);
		}
		Treasuries.wages(server, from, party.soldiers.size());
		// (Andy's noble tyrant, q27) a war party sent against him is a real wrong
		NobleTyrants.wronged(server, target.id(), from.id(), NobleTyrants.WRONG_RAID);
		JaymosKingdoms.LOGGER.info("{} sends {} soldiers against {} from {}", from.name(), party.soldiers.size(), target.name(), muster);
		return party;
	}

	/** (am-homeraid) A party is already out against {@code owner}'s homestead. */
	static boolean raidingHome(UUID owner) {
		return ACTIVE.containsKey("home|" + owner);
	}

	/**
	 * (am-homeraid) {@code from} sends a party against {@code owner}'s homestead at {@code home}, mustered at {@code muster}:
	 * soldiers, their spoils cart and their siege train, as against a seat. Null if it can't be raised.
	 */
	static @Nullable Party startHome(ServerLevel level, Faction from, UUID owner, BlockPos home, BlockPos muster) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		String key = "home|" + owner;
		if (ACTIVE.containsKey(key)) {
			return null;
		}
		long now = level.getGameTime();
		Party party = new Party(-1, from.id(), from.id(), -1, now);
		party.home = home;
		party.homeOwner = owner;
		party.sides.put(owner, Sieges.DEFEND);
		ACTIVE.put(key, party);
		int army = from.holdings().count(Folk.GUARD) + from.holdings().count(Folk.ARCHER);
		int size = Math.min(PARTY_MAX, PARTY_BASE + army / PARTY_PER) + Tempers.warExtra(from);
		for (int i = 0; i < size; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, muster.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
			Worker soldier = soldier(level, from, at, random.nextFloat() * 360.0F, home);
			if (soldier != null) {
				party.soldiers.add(soldier.getUUID());
			}
		}
		squads(level, party);
		if (party.soldiers.isEmpty() || !hitchCart(level, party, from, muster, home)) {
			for (UUID id : party.soldiers) {
				if (level.getEntity(id) instanceof PathfinderMob soldier) {
					McaCompat.vanish(soldier);
				}
			}
			ACTIVE.remove(key);
			return null;
		}
		// (its engines and sappers by how rich the realm is, as at a seat)
		SiegeTrain.muster(level, party, from, home, muster, false);
		Sappers.muster(level, party, from);
		Treasuries.wages(server, from, party.soldiers.size());
		JaymosKingdoms.LOGGER.info("{} sends {} soldiers against a homestead at {} from {}", from.name(), party.soldiers.size(), home, muster);
		return party;
	}

	/**
	 * (0.7.295) One of {@code from}'s soldiers at {@code at}, marching on {@code goal}: with MCA an MCA guard of its
	 * people (Andy, retiring the folk), else a folk.
	 */
	static @Nullable Worker soldier(ServerLevel level, Faction from, BlockPos at, float yaw, BlockPos goal) {
		// ((a village's soldiers too: Andy, "all humanoid mobs that arent bosse should be mca"))
		if (from.type().isRealm() || from.type() == FactionType.VILLAGE) {
			Worker w = McaCompat.escort(level, from, at, yaw, TASK, Raids.RAID_HOME_RADIUS);
			if (w != null) {
				w.mob().setHomeTo(goal, Raids.RAID_HOME_RADIUS);
				return w;
			}
		}
		Folk soldier = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (soldier == null) {
			return null;
		}
		soldier.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		soldier.setup(Folk.GUARD, from, goal, Raids.RAID_HOME_RADIUS);
		level.addFreshEntity(soldier);
		soldier.setTask(TASK);
		return soldier;
	}

	/**
	 * (0.7.295) A soldier who's an MCA villager ({@code Workers.step}, before its brain): true while he marches as his
	 * party sends him (in place of his brain); false for a fight (a foe near), or at the siege where his brain fights
	 * round the banner.
	 */
	static boolean villagerStep(ServerLevel level, Worker w) {
		PathfinderMob mob = w.mob();
		if (FieldChallenges.walking(mob)) {
			// (Andy's field-battle pick o7) a herald come to carry a lord's challenge: walked to them
			return true;
		}
		Boolean field = FieldBattles.step(level, w);
		if (field != null) {
			// (field battles) one of a battle's soldiers: the battle moves him
			return field;
		}
		if (mob instanceof Folk || Rulers.target(mob) != null || mob.isSleeping() || McaCompat.busy(mob) || Downed.isDowned(mob)) {
			return false;
		}
		for (Party party : ACTIVE.values()) {
			if (party.soldiers.contains(mob.getUUID())) {
				// ((am-sieges) in a lull the party walks him back to its camp; (am-sappers) a sapper at his work is the party's too)
				return (party.phase != Phase.SIEGE || party.lull || SiegeTrain.pushing(level, party, mob) || Sappers.busy(party, mob)
					|| Escalade.busy(party, mob))
					&& !party.holders.contains(mob.getUUID())
					&& !Rulers.foeNear(level, mob);
			}
		}
		return false;
	}

	/**
	 * (am-mages) A court caster out with a party ({@link #CASTER_TAG}), when he has no foe to cast at: true while the
	 * party walks him (on the march, in a lull, or back to the rally when he's strayed from it at the siege).
	 */
	static boolean casterStep(ServerLevel level, Worker w) {
		if (villagerStep(level, w)) {
			return true;
		}
		PathfinderMob mob = w.mob();
		if (mob instanceof Folk || Rulers.target(mob) != null || Downed.isDowned(mob)) {
			return false;
		}
		for (Party party : ACTIVE.values()) {
			if (party.soldiers.contains(mob.getUUID()) && party.phase == Phase.SIEGE && party.rally != null
				&& mob.distanceToSqr(Vec3.atBottomCenterOf(party.rally)) > SIEGE_RADIUS * SIEGE_RADIUS) {
				walk(level, mob, party.rally);
				return true;
			}
		}
		return false;
	}

	// ---- players marching with a party ------------------------------------------------------------------------------

	/**
	 * {@code player} marches with their side's party: the one in the field, or (at their realm's seat, with none out) one
	 * called up there to march on the nearest enemy seat. Returns what to tell them, and whether they joined.
	 */
	record Joined(boolean ok, Component message) {
	}

	/** (Andy's pick w1) Whether {@code player}'s realm (or the one a warlord's decree sends them for) has a war under way to march to: the Faction tab offers {@link #join} then. */
	static boolean canJoin(MinecraftServer server, ServerPlayer player) {
		Faction mine = Factions.of(server, player.getUUID());
		int led = Quests.warbandRealm(player);
		if (led >= 0 && Factions.get(server, led) != null) {
			mine = Factions.get(server, led);
		}
		if (mine == null) {
			return false;
		}
		for (War war : WarData.wars(server)) {
			if (war.active() && Wars.sideOf(server, war, mine.id()) >= 0) {
				return true;
			}
		}
		return false;
	}

	static Joined join(ServerLevel level, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		Faction mine = Factions.of(server, player.getUUID());
		// (0.5.29) sent by a warlord's decree to lead his party: his realm's, sworn or not
		int led = Quests.warbandRealm(player);
		if (led >= 0 && Factions.get(server, led) != null) {
			mine = Factions.get(server, led);
		}
		if (mine == null) {
			return new Joined(false, Component.translatable("message.jaymoskingdoms.war.join_unsworn"));
		}
		Faction his = NobleTyrants.swornWoman(player);
		if (his != null && NobleTyrants.law(server, mine) == his) {
			// (Andy's noble tyrant, q23) his party won't take a woman sworn to him: it's not her fight (she may still fight of her own will)
			NobleTyrants.notHerFight(level, player, his);
			return new Joined(false, Component.translatable("message.jaymoskingdoms.war.not_her_fight", his.name()));
		}
		for (War war : WarData.wars(server)) {
			int side = war.active() ? Wars.sideOf(server, war, mine.id()) : -1;
			if (side < 0) {
				continue;
			}
			Party out = ACTIVE.get(key(war.id(), side));
			if (out != null && out.phase != Phase.RETURN) {
				out.players.add(player.getUUID());
				Faction target = Factions.get(server, out.target);
				Entity lead = out.soldiers.stream().map(level::getEntity).filter(e -> e instanceof Worker).findFirst().orElse(null);
				BlockPos at = lead != null ? lead.blockPosition() : out.lastAt != null ? out.lastAt : target != null ? target.seat() : player.blockPosition();
				Company.march(level, player);
				return new Joined(true, Component.translatable("message.jaymoskingdoms.war.joined", name(Factions.get(server, out.faction)), name(target), at.getX(), at.getZ()));
			}
			if (out != null) {
				continue;
			}
			if (!mine.type().isRealm() || player.distanceToSqr(Vec3.atCenterOf(mine.seat())) > CALL_RANGE * CALL_RANGE) {
				return new Joined(false, Component.translatable("message.jaymoskingdoms.war.join_seat", mine.name()));
			}
			Faction target = null;
			double best = Double.MAX_VALUE;
			for (Faction t : Wars.members(server, Wars.otherSide(war, side))) {
				if (t.id() == mine.id() || Wars.onSide(server, t.id(), side)) {
					continue;
				}
				double d = Raids.horizontal(mine.seat(), t.seat());
				if (d < best) {
					best = d;
					target = t;
				}
			}
			if (target == null) {
				continue;
			}
			BlockPos muster = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.blockPosition());
			// (0.7.509) the Crowned Sun's Banner-Bearer musters more
			Party party = start(level, war, side, mine, target, muster, Blessings.partyExtra(player));
			if (party == null) {
				continue;
			}
			party.players.add(player.getUUID());
			Company.march(level, player);
			// (the muster at the gate: a word, a cheer, and you at their head, ErrandsAfield)
			ErrandsAfield.muster(level, player, party.soldiers, target);
			return new Joined(true, Component.translatable("message.jaymoskingdoms.war.called", mine.name(), target.name(), target.seat().getX(), target.seat().getZ()));
		}
		return new Joined(false, Component.translatable("message.jaymoskingdoms.war.join_none", mine.name()));
	}

	/**
	 * Its siege over, a party with players in it takes the enemy's riches: all of its treasury, and (with a cart to haul
	 * them) everything in its storehouse (Andy: "their resources go to the victor"). The town's guards are routed.
	 */
	private static void seize(ServerLevel level, Party party, Faction target) {
		party.sacked = true;
		MinecraftServer server = level.getServer();
		boolean cart = cart(level, party) != null;
		long silver = target.treasury();
		if (silver > 0) {
			Factions.update(server, target.id(), f -> f.withTreasury(0L));
			party.spoilsSilver += silver;
		}
		int goods = 0;
		if (cart && Storage.loaded(level, target)) {
			List<ItemStack> contents = Storage.contents(level, target);
			for (ItemStack stack : contents) {
				ItemStack taken = Storage.take(level, target, x -> ItemStack.isSameItemSameComponents(x, stack), stack.getCount());
				if (!taken.isEmpty()) {
					goods += taken.getCount();
					party.spoils.add(taken);
				}
			}
		}
		tellPlayers(level, party, Component.translatable(cart ? "message.jaymoskingdoms.war.seized" : "message.jaymoskingdoms.war.seized_no_cart",
			target.name(), silver, goods).withStyle(ChatFormatting.GOLD));
		// the town's guards break and run from the victors (the land goes by the banner on the seat, as it always has)
		Sieges.routDefender(level, party, target);
		// (0.7.530) the sacked town is in trouble
		TownTroubles.event(server, target.id(), TownTroubles.WAR, Integer.toString(party.faction));
		// (0.5.29) a warlord's war-party decree done
		for (UUID id : party.players) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) {
				Quests.sacked(p, party.faction, target);
			}
		}
	}

	/** The spoils are home: goods into the storehouse (what won't fit, at the seat), silver into the treasury; the players their cut, paid in coins. */
	private static void deliver(ServerLevel level, Party party, @Nullable Faction from) {
		// (Andy's noble tyrant, q25) and welcome it home
		NobleTyrants.welcome(level, from);
		// (0.7.509) marching home from a won siege pleases the Crowned Sun (once per party)
		if (party.sacked) {
			party.sacked = false;
			for (java.util.UUID id : party.players) {
				ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
				if (p != null) {
					Patrons.deed(p, Patron.CROWNED_SUN, Patrons.DEED_GREAT, "siege");
				}
			}
		}
		if (from == null || party.spoils.isEmpty() && party.spoilsSilver == 0) {
			return;
		}
		MinecraftServer server = level.getServer();
		boolean stored = Storage.loaded(level, from);
		long inCoin = 0;
		for (ItemStack stack : party.spoils) {
			ItemStack left = stored ? Storage.put(level, from, stack) : stack;
			if (left.isEmpty()) {
				continue;
			}
			if (level.isLoaded(from.seat())) {
				net.minecraft.world.entity.item.ItemEntity item = new net.minecraft.world.entity.item.ItemEntity(level, from.seat().getX() + 0.5,
					from.seat().getY() + 1.0, from.seat().getZ() + 0.5, left);
				level.addFreshEntity(item);
			} else {
				inCoin += left.getCount() / 8;
			}
		}
		List<ServerPlayer> marched = party.players.stream().map(id -> server.getPlayerList().getPlayer(id)).filter(p -> p != null).toList();
		long cut = marched.isEmpty() ? 0 : party.spoilsSilver * PLAYERS_CUT / 100;
		long toTreasury = party.spoilsSilver - cut + inCoin;
		Factions.update(server, from.id(), f -> f.withTreasury(f.treasury() + toTreasury));
		for (ServerPlayer p : marched) {
			int each = (int)(cut / marched.size());
			if (each > 0) {
				// (0.7.498) their cut in silver: the worn purse first, then the pack, then the ground
				Money.pay(p, Money.worth(each));
			}
			Reputation.change(p, from, SPOILS_REPUTATION);
			p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.war.spoils_home", from.name(), toTreasury, each).withStyle(ChatFormatting.GOLD));
		}
		party.spoils.clear();
		party.spoilsSilver = 0;
	}

	// ---- the spoils cart ---------------------------------------------------------------------------------------------

	/** {@code from}'s spoils cart for {@code party}, set down at {@code muster} behind the soldiers. False if it can't be had. */
	private static boolean hitchCart(ServerLevel level, Party party, Faction from, BlockPos muster, BlockPos goal) {
		double dx = muster.getX() - goal.getX(), dz = muster.getZ() - goal.getZ();
		double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
		BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			muster.offset(Mth.floor(dx / len * CART_BEHIND), 0, Mth.floor(dz / len * CART_BEHIND)));
		float yaw = (float)(Math.atan2(-dz, -dx) * (180.0 / Math.PI)) - 90.0F;
		// ((0.7.295) with MCA, one of the realm's people: Drivers)
		Worker carter = Drivers.hire(level, from, spot, yaw, Caravans.TASK, 64, null);
		if (carter == null) {
			return false;
		}
		// (tagged once in the world, so its own loading doesn't count it a stray)
		carter.mob().addTag(CART_TAG);
		Entity horse = Cavalry.mount(level, carter, from, true);
		if (horse == null) {
			McaCompat.vanish(carter.mob());
			return false;
		}
		horse.addTag(CART_TAG);
		horse.setYRot(yaw);
		Wagon wagon = Wagon.hitch(level, Wagon.CART, from, horse, Wagon.WAR_CART, 0);
		wagon.addTag(CART_TAG);
		wagon.setLoad(Wagon.EMPTY);
		party.carter = carter.getUUID();
		party.horse = horse.getUUID();
		party.wagon = wagon.getUUID();
		return true;
	}

	/** Its spoils cart, whole and in the world; else null. */
	private static @Nullable Wagon cart(ServerLevel level, Party party) {
		return party.wagon != null && level.getEntity(party.wagon) instanceof Wagon w && !w.isRemoved() ? w : null;
	}

	/** The cart follows the party: behind its lead on the march, back from the fighting at the siege, home after. */
	private static void driveCart(ServerLevel level, String key, Party party, List<PathfinderMob> soldiers, @Nullable Faction from, @Nullable BlockPos goal) {
		Wagon wagon = cart(level, party);
		if (wagon == null) {
			return;
		}
		Entity carter = party.carter == null ? null : level.getEntity(party.carter);
		Entity horse = party.horse == null ? null : level.getEntity(party.horse);
		if (!(carter instanceof PathfinderMob driver) || !(carter instanceof Worker) || !driver.isAlive() || horse == null || !horse.isAlive()) {
			// (its carter or horse fell: the cart is left where it stands, broken open)
			Caravans.cartLost(level, wagon);
			return;
		}
		Caravans.remount(driver, horse);
		wagon.setLoad(party.laden() ? Wagon.GOODS : Wagon.EMPTY);
		Vec3 to;
		if (party.phase == Phase.RETURN || goal == null) {
			if (from == null) {
				dismissCart(level, party);
				return;
			}
			boolean home = horse.distanceToSqr(Vec3.atCenterOf(from.seat())) < HOME_REACH * HOME_REACH;
			if (home || !Raids.playerNear(level, horse.blockPosition(), VANISH_RANGE)) {
				// home (or gone on out of sight, to get there unseen) with what it carries
				deliver(level, party, from);
				dismissCart(level, party);
				return;
			}
			to = Vec3.atBottomCenterOf(from.seat());
		} else {
			BlockPos toward = party.phase == Phase.SIEGE && party.rally != null ? party.rally : null;
			PathfinderMob lead = null;
			for (PathfinderMob s : soldiers) {
				if (!party.holders.contains(s.getUUID()) && (lead == null
					|| s.distanceToSqr(Vec3.atCenterOf(goal)) < lead.distanceToSqr(Vec3.atCenterOf(goal)))) {
					lead = s;
				}
			}
			Vec3 front = toward != null ? Vec3.atBottomCenterOf(toward) : lead != null ? lead.position() : horse.position();
			Vec3 back = from != null ? Vec3.atBottomCenterOf(from.seat()).subtract(front) : horse.position().subtract(front);
			back = new Vec3(back.x, 0.0, back.z);
			double len = back.length();
			to = len < 1.0E-3 ? front : front.add(back.scale((toward != null ? CART_SIEGE_BACK : CART_BEHIND) / len));
		}
		// a point on the way at a time (a path that far is more than a carter can find)
		Vec3 here = horse.position();
		Vec3 flat = new Vec3(to.x - here.x, 0.0, to.z - here.z);
		double far = flat.length();
		if (far > CART_WAYPOINT) {
			BlockPos column = BlockPos.containing(here.add(flat.scale(CART_WAYPOINT / far)));
			to = Vec3.atBottomCenterOf(com.jaymoskingdoms.Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : column);
		}
		// (a wall, a roof, a ravine: stuck a while short of where it's headed, it's helped over)
		long now = level.getGameTime();
		if (party.cartMark == null || horse.position().distanceToSqr(party.cartMark) > 4.0) {
			party.cartMark = horse.position();
			party.cartMarkAt = now;
		} else if (now - party.cartMarkAt > Caravans.STUCK_TICKS && horse.position().distanceTo(to) > 4.0) {
			Caravans.hop(level, driver, horse, wagon, to);
			party.cartMark = null;
		}
		driver.setHomeTo(driver.blockPosition(), 64);
		Caravans.steer(driver, to);
	}

	/** The cart, its horse and carter go (home, or away). */
	private static void dismissCart(ServerLevel level, Party party) {
		for (UUID id : new UUID[] {party.carter, party.horse, party.wagon}) {
			Entity e = id == null ? null : level.getEntity(id);
			if (e != null) {
				Caravans.steer(e, null);
				level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 1.0, e.getZ(), 8, 0.4, 0.5, 0.4, 0.02);
				McaCompat.vanish(e);
			}
		}
		party.carter = party.horse = party.wagon = null;
	}

	private static @Nullable Party partyOf(Wagon wagon) {
		for (Party party : ACTIVE.values()) {
			if (wagon.getUUID().equals(party.wagon)) {
				return party;
			}
		}
		return null;
	}

	/** A spoils cart broke (struck open, or its horse or carter fell): its spoils spill where it stands. */
	static void cartBroken(ServerLevel level, Wagon wagon) {
		Party party = partyOf(wagon);
		if (party == null) {
			return;
		}
		party.cartBroken = true;
		BlockPos at = wagon.blockPosition();
		for (ItemStack stack : party.spoils) {
			net.minecraft.world.level.block.Block.popResource(level, at, stack);
		}
		// (0.7.498) the silver spills as coins (the treasury counts in silver)
		for (ItemStack coins : Money.stacks(Money.worth(party.spoilsSilver))) {
			net.minecraft.world.level.block.Block.popResource(level, at, coins);
		}
		tellPlayers(level, party, Component.translatable(party.laden() ? "message.jaymoskingdoms.war.spoils_spilled" : "message.jaymoskingdoms.war.cart_lost",
			at.getX(), at.getZ()).withStyle(ChatFormatting.RED));
		party.spoils.clear();
		party.spoilsSilver = 0;
		party.carter = party.horse = party.wagon = null;
	}

	/** What a spoils cart carries, for a player who looks. */
	static Component describe(ServerLevel level, Wagon wagon) {
		Party party = partyOf(wagon);
		String whose = name(Factions.get(level.getServer(), party != null ? party.faction : wagon.faction()));
		if (party == null || !party.laden()) {
			return Component.translatable("message.jaymoskingdoms.war.cart_empty", whose);
		}
		int goods = party.spoils.stream().mapToInt(ItemStack::getCount).sum();
		return Component.translatable("message.jaymoskingdoms.war.cart", whose, party.spoilsSilver, goods);
	}

	private static void tellPlayers(ServerLevel level, Party party, Component message) {
		for (UUID id : party.players) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p != null) {
				p.sendSystemMessage(message);
			}
		}
	}

	/** Loaded open ground on {@code target}'s land toward {@code from}: a claimable frontier chunk if there is one. */
	private static @Nullable BlockPos muster(ServerLevel level, int side, int enemy, Faction from, Faction target) {
		MinecraftServer server = level.getServer();
		double dx = from.seat().getX() - target.seat().getX(), dz = from.seat().getZ() - target.seat().getZ();
		double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
		BlockPos fallback = null;
		for (int distance : MUSTER_DISTANCE) {
			double d = Math.min(distance, Math.max(8.0, len - 8.0));
			BlockPos column = target.seat().offset(Mth.floor(dx / len * d), 0, Mth.floor(dz / len * d));
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(at.below()).isEmpty() || !level.getFluidState(at).isEmpty()) {
				continue;
			}
			ChunkPos chunk = ChunkPos.containing(at);
			Faction owner = Banners.owner(server, chunk);
			if (owner != null && Wars.onSide(server, owner.id(), enemy) && Banners.claimable(server, side, chunk)) {
				return at;
			}
			if (fallback == null) {
				fallback = at;
			}
		}
		return fallback;
	}

	// ---- driving -------------------------------------------------------------------------------------------------------

	static void tick(MinecraftServer server, ServerLevel level, long now) {
		for (int faction : UNDO) {
			Factions.update(server, faction, f -> f.withHoldings(f.holdings().adjust(Folk.GUARD, 1).adjustVacancy(Folk.GUARD, -1)));
		}
		UNDO.clear();
		if (!STRAYS.isEmpty()) {
			List<PathfinderMob> strays = List.copyOf(STRAYS);
			STRAYS.clear();
			for (PathfinderMob stray : strays) {
				if (stray.isAlive()) {
					vanish(level, stray);
				}
			}
		}
		if (!STRAY_CARTS.isEmpty()) {
			List<Entity> strays = List.copyOf(STRAY_CARTS);
			STRAY_CARTS.clear();
			for (Entity stray : strays) {
				McaCompat.vanish(stray);
			}
		}
		if (now % CHECK_TICKS == 0) {
			consider(server, level, now);
		}
		if (now % TICK != 0 || ACTIVE.isEmpty()) {
			return;
		}
		for (Map.Entry<String, Party> e : List.copyOf(ACTIVE.entrySet())) {
			drive(level, e.getKey(), e.getValue(), now);
		}
	}

	private static void drive(ServerLevel level, String key, Party party, long now) {
		MinecraftServer server = level.getServer();
		War war = party.war >= 0 ? WarData.war(server, party.war) : null;
		Faction from = Factions.get(server, party.faction);
		Faction target = party.target >= 0 ? Factions.get(server, party.target) : null;
		// (am-homeraid) a homestead it marches on, else the target's seat
		boolean raid = party.home != null;
		BlockPos goal = goal(server, party);
		List<PathfinderMob> soldiers = new ArrayList<>();
		for (UUID id : party.soldiers) {
			// ((0.7.295) folk, or MCA guards)
			if (level.getEntity(id) instanceof PathfinderMob folk && folk instanceof Worker && folk.isAlive()) {
				soldiers.add(folk);
			}
		}
		if (soldiers.isEmpty()) {
			Wagon wagon = cart(level, party);
			if (wagon != null && party.laden() && from != null) {
				// the soldiers fallen, the laden cart goes on home alone
				party.phase = Phase.RETURN;
				driveCart(level, key, party, soldiers, from, goal);
				return;
			}
			ACTIVE.remove(key);
			// (am-sieges) a siege broken: the gate opened, the levies paid off, the lord minded to build
			Sieges.end(level, party);
			// (its engines stand where their crews fell)
			SiegeTrain.end(level, party, party.phase == Phase.RETURN);
			if (wagon != null) {
				dismissCart(level, party);
			} else if (!party.cartBroken && party.laden()) {
				// (the cart out of sight: it gets home unseen)
				deliver(level, party, from);
			}
			if (party.phase != Phase.RETURN && target != null && war != null) {
				Banners.tell(level, target.seat(), war, Component.translatable("message.jaymoskingdoms.war.party_beaten", name(from), target.name())
					.withStyle(ChatFormatting.GREEN));
			}
			return;
		}
		party.lastAt = soldiers.getFirst().blockPosition();
		boolean joined = !party.players.isEmpty();
		if ((!raid && (war == null || !war.active() || target == null || target.fallen() || target.id() == party.faction
			|| Wars.onSide(server, target.id(), party.side))) || from == null || from.fallen() || goal == null
			|| now - party.started > (joined ? JOINED_MAX_TICKS : PARTY_MAX_TICKS)) {
			withdraw(party, soldiers, from, now);
			Sieges.end(level, party);
		}
		driveCart(level, key, party, soldiers, from, goal);
		SiegeTrain.drive(level, party, from, party.phase == Phase.RETURN ? null : goal);
		switch (party.phase) {
			case MARCH -> {
				if (!party.frontierPlanted && (raid || war == null)) {
					// (a homestead has no land to claim on the way)
					party.frontierPlanted = true;
				} else if (!party.frontierPlanted) {
					plantFrontier(level, war, party, soldiers, from, target);
				}
				boolean arrived = now - party.phaseAt > (joined ? JOINED_MARCH_TICKS : MARCH_TICKS);
				Wagon wagon = cart(level, party);
				Vec3 seat = Vec3.atCenterOf(goal);
				// (medieval picks) each squad marches in column behind its leader
				Set<UUID> columned = columns(level, party);
				for (PathfinderMob soldier : soldiers) {
					if (party.holders.contains(soldier.getUUID()) || SiegeTrain.serving(level, party, soldier) != null) {
						continue;
					}
					if (Rulers.target(soldier) == null) {
						if (wagon != null && soldier.distanceToSqr(wagon) > CART_WAIT * CART_WAIT
							&& soldier.distanceToSqr(seat) < wagon.distanceToSqr(seat)) {
							// (too far ahead of the cart: they wait for it)
							soldier.getNavigation().stop();
						} else if (!columned.contains(soldier.getUUID())) {
							walk(level, soldier, goal);
						}
					}
					arrived |= soldier.distanceToSqr(seat) < ARRIVE_RANGE * ARRIVE_RANGE || target != null && CitySieges.atWall(level, target, soldier);
				}
				if (arrived) {
					party.phase = Phase.SIEGE;
					party.phaseAt = now;
					if (target != null) {
						Economy.noteAttack(server, target, soldiers.getFirst());
					}
					PathfinderMob bearer = soldiers.stream().filter(s -> !party.holders.contains(s.getUUID()))
						.min((a, b) -> Double.compare(a.distanceToSqr(seat), b.distanceToSqr(seat)))
						.orElse(soldiers.getFirst());
					BlockPos at = bearer.blockPosition();
					// (walled-city picks) before a city wall, the banner goes up where they've come to it
					if (Raids.horizontal(at, goal) > Banners.SEAT_RANGE * Banners.SEAT_RANGE && !(target != null && CitySieges.atWall(level, target, bearer))) {
						at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, goal.offset(4, 0, 4));
					}
					BlockPos planted = !raid && war != null ? Banners.plantFor(level, war, from, target, true, at) : null;
					party.seatPlanted = planted != null;
					// ((am-homeraid) before a homestead, they form up where they stand)
					BlockPos rally = planted != null ? planted : raid ? at : goal;
					party.rally = rally;
					for (PathfinderMob soldier : soldiers) {
						if (!party.holders.contains(soldier.getUUID())) {
							soldier.setHomeTo(rally, SIEGE_RADIUS);
						}
					}
					if (!raid && war != null) {
						Banners.tell(level, target.seat(), war, Component.translatable("message.jaymoskingdoms.war.party_arrives", from.name(), target.name())
							.withStyle(ChatFormatting.RED));
						tellPlayers(level, party, Component.translatable("message.jaymoskingdoms.war.party_arrives", from.name(), target.name())
							.withStyle(ChatFormatting.RED));
					}
				}
			}
			case SIEGE -> {
				if (target != null) {
					Economy.noteAttack(server, target, soldiers.getFirst());
				}
				// (am-sieges) five waves with a lull between ({@link Sieges}); then the sack
				if (Sieges.drive(level, party, soldiers, from, target, goal, now)) {
					if (raid) {
						HomeRaids.sack(level, party);
					} else if (party.repulsed) {
						// (walled-city pick s2) the last wave spent short of the keep: beaten off, nothing sacked
						if (war != null && target != null) {
							Banners.tell(level, target.seat(), war, Component.translatable("message.jaymoskingdoms.war.repulsed", target.name(), name(from))
								.withStyle(ChatFormatting.RED));
						}
					} else {
						seize(level, party, target);
					}
					withdraw(party, soldiers, from, now);
					Sieges.end(level, party);
				} else if (!party.lull) {
					shieldWalls(level, party, goal);
				}
			}
			case RETURN -> {
				for (PathfinderMob soldier : soldiers) {
					boolean home = from != null && soldier.distanceToSqr(Vec3.atCenterOf(from.seat())) < HOME_REACH * HOME_REACH;
					if (home || !Raids.playerNear(level, soldier.blockPosition(), VANISH_RANGE)) {
						vanish(level, soldier);
						party.soldiers.remove(soldier.getUUID());
					} else if (Rulers.target(soldier) == null && from != null && !SiegeTrain.pushing(level, party, soldier)) {
						walk(level, soldier, from.seat());
					}
				}
				party.soldiers.removeIf(id -> !(level.getEntity(id) instanceof Worker));
				if (party.soldiers.isEmpty() && cart(level, party) == null) {
					// (the cart out of sight gets home unseen; a broken one's spoils were spilled, and what's left the soldiers carried)
					deliver(level, party, from);
					ACTIVE.remove(key);
					SiegeTrain.end(level, party, true);
				}
			}
		}
	}

	/** The bearer plants the party's banner on the first claimable chunk of the enemy's land he stands on, and some stay to hold it. */
	private static void plantFrontier(ServerLevel level, War war, Party party, List<PathfinderMob> soldiers, Faction from, Faction target) {
		MinecraftServer server = level.getServer();
		int enemy = Wars.otherSide(war, party.side);
		for (PathfinderMob bearer : soldiers) {
			ChunkPos chunk = ChunkPos.containing(bearer.blockPosition());
			Faction owner = Banners.owner(server, chunk);
			if (owner == null || !Wars.onSide(server, owner.id(), enemy) || !Banners.claimable(server, party.side, chunk)) {
				continue;
			}
			BlockPos planted = Banners.plantFor(level, war, from, owner, false, bearer.blockPosition());
			party.frontierPlanted = true;
			if (planted == null) {
				return;
			}
			int keep = Math.min(BANNER_GUARDS, soldiers.size() - MARCHERS_KEPT);
			for (PathfinderMob guard : soldiers) {
				if (keep <= 0) {
					break;
				}
				if (party.crew.contains(guard.getUUID())) {
					continue;
				}
				guard.setHomeTo(planted, HOLD_RADIUS);
				party.holders.add(guard.getUUID());
				keep--;
			}
			return;
		}
	}

	private static void withdraw(Party party, List<PathfinderMob> soldiers, @Nullable Faction from, long now) {
		if (party.phase == Phase.RETURN) {
			return;
		}
		party.phase = Phase.RETURN;
		party.phaseAt = now;
		for (PathfinderMob soldier : soldiers) {
			if (from != null) {
				soldier.setHomeTo(from.seat(), Folk.HOME_RADIUS);
			}
		}
	}

	// ---- (medieval picks) squads: ranks, columns and shield walls ----------------------------------------------------

	/** {@code party}'s soldiers split into squads of {@link #SQUAD_SIZE}, the first of each made its leader ({@link Ranks#lead}). */
	private static void squads(ServerLevel level, Party party) {
		List<UUID> squad = null;
		for (UUID id : party.soldiers) {
			if (squad == null || squad.size() >= SQUAD_SIZE) {
				squad = new ArrayList<>();
				party.squads.add(squad);
				if (level.getEntity(id) instanceof net.minecraft.world.entity.Mob leader) {
					Ranks.lead(leader);
				}
			}
			squad.add(id);
		}
	}

	/** The squad's soldiers in the field, its leader first; those holding a banner, working an engine, out of reach or fallen back ({@link BreakOff}) left out. */
	private static List<PathfinderMob> squadIn(ServerLevel level, Party party, List<UUID> squad, boolean fightingToo) {
		List<PathfinderMob> out = new ArrayList<>();
		for (UUID id : squad) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive() && m instanceof Worker && !party.holders.contains(id)
				&& !party.crew.contains(id) && SiegeTrain.serving(level, party, m) == null && !Sappers.busy(party, m) && !Escalade.busy(party, m)
				&& (fightingToo || Rulers.target(m) == null) && !BreakOff.away(m)) {
				out.add(m);
			}
		}
		return out;
	}

	/** On the march, each squad's soldiers fall in two abreast behind their leader (while he's near and not fighting): those who did. */
	private static Set<UUID> columns(ServerLevel level, Party party) {
		Set<UUID> done = new HashSet<>();
		for (List<UUID> squad : party.squads) {
			if (squad.isEmpty() || !(level.getEntity(squad.getFirst()) instanceof PathfinderMob leader) || !leader.isAlive() || Rulers.target(leader) != null) {
				continue;
			}
			List<PathfinderMob> rest = squadIn(level, party, squad, false);
			rest.remove(leader);
			rest.removeIf(m -> m.distanceToSqr(leader) > COLUMN_NEAR * COLUMN_NEAR);
			if (rest.isEmpty()) {
				continue;
			}
			float yaw = leader.getYRot();
			Formations.drill(level, rest, Formations.COLUMN, leader.position().subtract(Formations.facing(yaw).scale(Formations.SPACING)), yaw, true, leader.position());
			for (PathfinderMob m : rest) {
				done.add(m.getUUID());
			}
		}
		return done;
	}

	/**
	 * At the siege each squad locks a shield wall round the party's banner, side by side, facing the seat (or the foe
	 * that comes at it): its militia's shields in front, its bows behind ({@link Formations#drill}).
	 */
	private static void shieldWalls(ServerLevel level, Party party, BlockPos goal) {
		if (party.rally == null || party.squads.isEmpty()) {
			return;
		}
		Vec3 rally = Vec3.atBottomCenterOf(party.rally), seat = Vec3.atBottomCenterOf(goal);
		float yaw = rally.distanceToSqr(seat) > 4.0 ? Formations.yawTo(rally, seat) : 0.0F;
		Vec3 ahead = Formations.facing(yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		int n = party.squads.size();
		double width = SQUAD_SIZE * Formations.SPACING + WALL_GAP;
		for (int i = 0; i < n; i++) {
			List<PathfinderMob> squad = squadIn(level, party, party.squads.get(i), true);
			if (squad.isEmpty()) {
				continue;
			}
			Vec3 anchor = rally.add(right.scale((i - (n - 1) / 2.0) * width)).add(ahead.scale(WALL_AHEAD));
			Formations.wall(level, squad, anchor, yaw);
		}
	}

	private static void walk(ServerLevel level, PathfinderMob soldier, BlockPos to) {
		if (!soldier.getNavigation().isDone() && level.getGameTime() % (TICK * 4) != 0) {
			return;
		}
		double dx = to.getX() + 0.5 - soldier.getX(), dz = to.getZ() + 0.5 - soldier.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		BlockPos goal = to;
		if (len > WAYPOINT) {
			BlockPos column = BlockPos.containing(soldier.getX() + dx / len * WAYPOINT, soldier.getY(), soldier.getZ() + dz / len * WAYPOINT);
			goal = com.jaymoskingdoms.Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : column;
		}
		soldier.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, MARCH_SPEED);
	}

	/**
	 * The court casters of {@code from} to march with a party: all but one of those it keeps (the one nearest the seat stays
	 * home), at most {@link #CASTERS_MAX}; none if it keeps fewer than two. Only those about the seat now (loaded).
	 */
	static List<Worker> casters(ServerLevel level, Faction from) {
		List<Worker> court = new ArrayList<>(Workers.near(level, new net.minecraft.world.phys.AABB(from.seat()).inflate(CASTER_RANGE),
			w -> w.isAlive() && w.factionId() == from.id() && (w.role() == Sorcery.WIZARD || w.role() == Sorcery.NECROMANCER)
				&& !w.mob().entityTags().contains(CASTER_TAG) && !Downed.isDowned(w.mob()) && !w.mob().isPassenger()
				// (Andy's noble tyrant, q19) his court's women casters stay home
				&& !(NobleTyrants.woman(w.mob()) && NobleTyrants.menOnly(level.getServer(), from))));
		int kept = from.holdings().count(Sorcery.WIZARD) + from.holdings().count(Sorcery.NECROMANCER);
		if (kept < 2 || court.isEmpty()) {
			return List.of();
		}
		Vec3 seat = Vec3.atCenterOf(from.seat());
		court.sort((a, b) -> Double.compare(a.mob().distanceToSqr(seat), b.mob().distanceToSqr(seat)));
		// the nearest stays (and any not loaded count as staying)
		int send = Math.min(CASTERS_MAX, Math.min(kept - 1, court.size() - (court.size() >= kept ? 1 : 0)));
		return send <= 0 ? List.of() : List.copyOf(court.subList(court.size() - send, court.size()));
	}

	private static void vanish(ServerLevel level, PathfinderMob soldier) {
		if (homeCaster(level, soldier)) {
			return;
		}
		Cavalry.dismiss(soldier);
		level.sendParticles(ParticleTypes.POOF, soldier.getX(), soldier.getY() + 1.0, soldier.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
		// ((0.7.295) a villager out of MCA's family tree too)
		McaCompat.vanish(soldier);
	}

	/**
	 * A court caster back from a march (a war party's or a purist raid's, {@link BorderClashes}): not mustered for it but the
	 * realm's own, so home to the hall, not out of the world. False for anyone else.
	 */
	static boolean homeCaster(ServerLevel level, PathfinderMob soldier) {
		if (soldier.entityTags().contains(CASTER_TAG)) {
			soldier.removeTag(CASTER_TAG);
			Worker w = soldier instanceof Worker worker ? worker : null;
			Faction f = w == null ? null : Factions.get(level.getServer(), w.factionId());
			if (f != null) {
				Castle.Keep keep = Factions.keep(level.getServer(), f.id());
				BlockPos hall = keep != null ? keep.hall() : f.seat();
				level.sendParticles(ParticleTypes.ENCHANT, soldier.getX(), soldier.getY() + 1.0, soldier.getZ(), 20, 0.3, 0.6, 0.3, 0.4);
				soldier.snapTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, soldier.getYRot(), 0.0F);
				soldier.setHomeTo(hall, Folk.HOME_RADIUS);
			}
			return true;
		}
		return false;
	}

	private static String name(@Nullable Faction f) {
		return f == null ? "?" : f.name();
	}

	// ---- events ------------------------------------------------------------------------------------------------------

	/** A soldier fell: off his party, and his realm doesn't count the loss (he was never on its roster). */
	static void soldierDied(Worker folk) {
		if (folk.mob().entityTags().contains(WarChest.LEVY_TAG) || folk.mob().entityTags().contains(Hunts.TAG) && folk.role() == Folk.GUARD) {
			// (am-warchest) a guard taken on for a siege was never on the roster either; (am-hunts) nor a realm's hunter
			UNDO.add(folk.factionId());
			return;
		}
		if (!isSoldier(folk)) {
			return;
		}
		UNDO.add(folk.factionId());
		for (Party party : ACTIVE.values()) {
			party.soldiers.remove(folk.getUUID());
			party.holders.remove(folk.getUUID());
		}
	}

	/** A soldier loaded: if his party is over (or was lost to a restart), he goes home next tick. */
	static void loaded(Entity entity) {
		if (FieldBattles.member(entity.getUUID())) {
			// (one of a field battle's, in its field)
			return;
		}
		if (entity.entityTags().contains(CART_TAG)) {
			for (Party party : ACTIVE.values()) {
				if (entity.getUUID().equals(party.carter) || entity.getUUID().equals(party.horse) || entity.getUUID().equals(party.wagon)) {
					return;
				}
			}
			STRAY_CARTS.add(entity);
			return;
		}
		if (entity instanceof PathfinderMob levy && entity.entityTags().contains(WarChest.LEVY_TAG)) {
			// (am-warchest) a guard taken on for a siege that's over (or lost to a restart): paid off
			for (Party party : ACTIVE.values()) {
				if (party.levies.contains(levy.getUUID())) {
					return;
				}
			}
			STRAYS.add(levy);
			return;
		}
		if (entity instanceof PathfinderMob caster && entity.entityTags().contains(CASTER_TAG) && entity.level() instanceof ServerLevel level) {
			// a court caster still out from a march lost to a restart: home with them
			for (Party party : ACTIVE.values()) {
				if (party.soldiers.contains(caster.getUUID())) {
					return;
				}
			}
			if (!BorderClashes.member(caster)) {
				STRAYS.add(caster);
			}
			return;
		}
		if (entity instanceof PathfinderMob folk && folk instanceof Worker w && isSoldier(w)) {
			for (Party party : ACTIVE.values()) {
				if (party.soldiers.contains(folk.getUUID())) {
					return;
				}
			}
			STRAYS.add(folk);
		}
	}

	/** (Formations' home squads) whether {@code id} is out with a war party. */
	/**
	 * {@code soldier} is out on a war party against the side of {@code faction} (the people it would be a danger to): the
	 * townsfolk of a town it marches on drop their chores, mourning and idling for it ({@link Frights#menace}), as for a
	 * monster. Not a homestead raid's, nor one passing through friends.
	 */
	static boolean againstSide(MinecraftServer server, net.minecraft.world.entity.Mob soldier, int faction) {
		if (faction < 0 || !(soldier instanceof Worker)) {
			return false;
		}
		for (Party party : ACTIVE.values()) {
			if (!party.soldiers.contains(soldier.getUUID())) {
				continue;
			}
			if (party.war < 0 || party.faction == faction) {
				return false;
			}
			War war = WarData.war(server, party.war);
			return war != null && war.active() && Wars.sideOf(server, war, faction) == Wars.otherSide(war, party.side);
		}
		return false;
	}

	public static boolean marching(UUID id) {
		for (Party party : ACTIVE.values()) {
			if (party.soldiers.contains(id)) {
				return true;
			}
		}
		return false;
	}

	static void clear() {
		ACTIVE.clear();
		LAST.clear();
		UNDO.clear();
		STRAYS.clear();
		STRAY_CARTS.clear();
		SiegeTrain.clear();
		Sieges.clear();
		Defences.clear();
	}
}
