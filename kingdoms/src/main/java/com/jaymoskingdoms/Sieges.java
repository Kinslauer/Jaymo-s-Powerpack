package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (am-sieges, medieval picks; Armed Mobs: Across the Ages' sieges, an idea only) A war party at a seat lays siege in
 * waves (Lore, "The realms' ways": a war on a seat comes in waves, with a lull between). It attacks for
 * {@link #WAVE_TICKS}; then its soldiers fall back to their camp and its engines go quiet for {@link #LULL_TICKS}, while
 * the besieged are resupplied out of their war chest ({@link WarChest#resupply}); then the next wave comes on, with
 * {@link #REINFORCE} fresh soldiers from home. After the {@link #WAVES}th the seat is sacked, as before. Beat every one of
 * them first and the siege is broken. A homestead is taken in {@link #HOME_WAVES} ({@link HomeRaids}). A seat behind a wall
 * holds out {@link CitySieges#WAVES} waves, and falls only once its keep has ({@link CitySieges}): the wall, then the
 * streets, then the keep.
 *
 * <p>When the siege begins, one of the besieged realm's people (its ruler, else a guard) comes to each player about the
 * seat who isn't sworn to either side and asks, on the talk card ({@link Menus}), which way they'll go: stand with the
 * seat (its guards count them a friend and they may spend its war chest), throw in with the attackers (who share their
 * spoils; the seat's guards go for them), or stay out of it (the attackers leave them be). A sworn player is on their
 * realm's side without asking. One who never answers and strikes one side's guards on purpose is with the other.
 */
public final class Sieges {
	/** Waves before the sack, at a seat and at a homestead; how long each lasts and the lull after it (ticks). */
	static final int WAVES = 5, HOME_WAVES = 1;
	static final long WAVE_TICKS = 20 * 75, LULL_TICKS = 20 * 40;
	/** Muster period before the first wave (ticks): attackers draw supplies from nearby camps. */
	static final long MUSTER_TICKS = 20 * 60;
	/** What one reinforcement costs a siege its camps supply (items drawn). */
	static final int SUPPLY_PER_SOLDIER = 10;
	/** The attackers' camp in a lull: this far back from their banner, and they keep within this of it (blocks). */
	static final double CAMP_BACK = 26.0;
	static final int CAMP_RADIUS = 6;
	/** Fresh soldiers the attackers bring up for each wave after the first. */
	static final int REINFORCE = 2;
	/** Players this near the seat are asked; the one who asks is found this near them, comes this close, and gives up after this long (ticks). */
	static final double ASK_RANGE = 64.0, ASKER_RANGE = 48.0, ASK_REACH = 5.0;
	static final long ASK_WALK_TICKS = 20 * 25;
	/** Good name with the besieged: standing with them, each wave held by one who stands with them, throwing in with the attackers. */
	static final int STAND_REP = 5, HELD_REP = 3, BETRAY_REP = -60;
	/** A defender who held the seat is thanked with this when the siege is broken. */
	static final int BROKEN_REP = 20;
	/** What the siege broke this near its seat is mended by the war chest ({@link WarChest}). */
	static final double BREACH_RANGE = 56.0;
	/** At most this many breaches are kept for a siege. */
	static final int BREACH_MOST = 2000;
	/** Lines for each (speech.jaymoskingdoms.siege.<key>.<n>). */
	static final int LINES = 2;

	/** The sides a player takes. */
	static final int DEFEND = 0, ATTACK = 1, OUT = 2;

	/** One of the besieged's people on their way to a player to ask which side they're on. */
	private record Ask(WarParties.Party party, UUID asker, long since) {
	}

	private static final Map<UUID, Ask> ASKS = new HashMap<>();

	private Sieges() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer p) {
				struck(p, victim, source);
			}
		});
	}

	static void clear() {
		ASKS.clear();
	}

	static int waves(WarParties.Party party) {
		// (walled-city pick s2) a city behind a wall holds out longer: the wall, then the streets, then the keep
		return party.home != null ? HOME_WAVES : party.city != null ? CitySieges.WAVES : WAVES;
	}

	// ---- the waves ---------------------------------------------------------------------------------------------------

	/**
	 * One step of {@code party}'s siege of {@code goal} ({@code target}'s seat, or a homestead with no target): its waves
	 * and lulls. True once the last wave is over (the sack follows).
	 */
	static boolean drive(ServerLevel level, WarParties.Party party, List<PathfinderMob> soldiers, Faction from, @Nullable Faction target, BlockPos goal,
		long now) {
		if (party.siegeOver) {
			return false;
		}
		if (party.wave == 0) {
			begin(level, party, from, target, goal, now);
			// they muster at their camp as in a lull: no assault until it's over
			party.muster = true;
			party.lull = true;
			party.waveAt = now;
			for (PathfinderMob s : soldiers) {
				if (!party.holders.contains(s.getUUID())) {
					s.setHomeTo(party.camp != null ? party.camp : goal, CAMP_RADIUS);
				}
			}
		}
		if (party.muster) {
			// Muster period: draw supplies from nearby camps
			if (now - party.waveAt < MUSTER_TICKS) {
				if (target != null && (now - party.waveAt) % (MUSTER_TICKS / 4) == 0) {
					drawFromCamps(level, party, from, target, goal);
				}
				return false;
			}
			// mustered: the first wave goes in
			party.muster = false;
			party.lull = false;
			party.wave = 1;
			party.waveAt = now;
			for (PathfinderMob s : soldiers) {
				if (!party.holders.contains(s.getUUID())) {
					s.setHomeTo(party.rally != null ? party.rally : goal, WarParties.SIEGE_RADIUS);
				}
			}
			horn(level, goal, 1.0F);
		}
		weakened(level, party, target);
		asks(level, party, target);
		if (!party.lull) {
			if (target != null) {
				CitySieges.drive(level, party, from, target, goal, now);
			}
			Sappers.drive(level, party, from, goal, now);
			Escalade.drive(level, party, target, goal, now);
			if (now - party.waveAt < WAVE_TICKS) {
				return false;
			}
			if (party.wave >= waves(party)) {
				party.siegeOver = true;
				// (walled-city pick s2) a walled city is sacked only once its keep has fallen: short of it, they're beaten off
				party.repulsed = CitySieges.held(party);
				return true;
			}
			// the wave spent: back to the camp, and the besieged see to their walls
			party.lull = true;
			party.waveAt = now;
			for (PathfinderMob s : soldiers) {
				Comrades.stand(s);
				s.setHomeTo(party.camp != null ? party.camp : goal, CAMP_RADIUS);
			}
			horn(level, goal, 0.7F);
			if (target != null) {
				WarChest.resupply(level, party, target);
				for (ServerPlayer p : Raids.players(level, goal, ASK_RANGE)) {
					if (side(party, p) == DEFEND) {
						Reputation.change(p, target, HELD_REP);
					}
				}
			}
			return false;
		}
		BlockPos camp = party.camp != null ? party.camp : goal;
		for (PathfinderMob s : soldiers) {
			if (Rulers.target(s) == null && !SiegeTrain.pushing(level, party, s) && s.distanceToSqr(Vec3.atBottomCenterOf(camp)) > (CAMP_RADIUS + 2) * (CAMP_RADIUS + 2)
				&& s.getNavigation().isDone()) {
				s.getNavigation().moveTo(camp.getX() + 0.5, camp.getY(), camp.getZ() + 0.5, WarParties.MARCH_SPEED);
			}
		}
		if (now - party.waveAt >= LULL_TICKS) {
			party.lull = false;
			party.wave++;
			party.waveAt = now;
			reinforce(level, party, from, camp, goal);
			for (UUID id : party.soldiers) {
				if (level.getEntity(id) instanceof PathfinderMob s && !party.holders.contains(id)) {
					s.setHomeTo(party.rally != null ? party.rally : goal, WarParties.SIEGE_RADIUS);
				}
			}
			horn(level, goal, 1.1F);
		}
		return false;
	}

	/** The first wave: the camp marked, the gate shut, and the players about asked which side they're on. */
	private static void begin(ServerLevel level, WarParties.Party party, Faction from, @Nullable Faction target, BlockPos goal, long now) {
		party.wave = 1;
		party.lull = false;
		party.waveAt = now;
		if (target != null && party.home == null) {
			// (walled-city picks s1, s2) behind a wall: the party rallies before the stretch of it facing them, and camps behind
			BlockPos was = party.rally != null ? party.rally : goal;
			CitySieges.begin(level, party, from, target, goal, Vec3.atBottomCenterOf(was));
		}
		BlockPos rally = party.rally != null ? party.rally : goal;
		Vec3 back = Vec3.atBottomCenterOf(rally).subtract(Vec3.atBottomCenterOf(goal)).multiply(1.0, 0.0, 1.0);
		if (back.lengthSqr() < 1.0) {
			back = Vec3.atBottomCenterOf(from.seat()).subtract(Vec3.atBottomCenterOf(goal)).multiply(1.0, 0.0, 1.0);
		}
		if (back.lengthSqr() < 1.0) {
			back = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 at = Vec3.atBottomCenterOf(rally).add(back.normalize().scale(CAMP_BACK));
		BlockPos column = BlockPos.containing(at);
		party.camp = Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : rally;
		if (party.city != null && party.camp != rally) {
			// (walled-city pick k1) before a walled city it pitches a fortified camp: tents and stakes
			SiegeCamps.fortify(level, party, from, party.camp, rally);
		}
		if (target != null) {
			WarChest.shutGate(level, party, target);
		}
		horn(level, goal, 1.0F);
		if (target == null) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (ServerPlayer p : Raids.players(level, goal, ASK_RANGE)) {
			if (p.isCreative() || p.isSpectator() || party.sides.containsKey(p.getUUID())) {
				continue;
			}
			Faction mine = Factions.of(server, p.getUUID());
			if (mine != null && Wars.warTop(server, mine).id() == Wars.warTop(server, target).id()) {
				party.sides.put(p.getUUID(), DEFEND);
			} else if (mine != null && Wars.warTop(server, mine).id() == Wars.warTop(server, from).id() || party.players.contains(p.getUUID())) {
				party.sides.put(p.getUUID(), ATTACK);
			} else {
				Mob asker = asker(level, target, p);
				if (asker != null) {
					ASKS.put(p.getUUID(), new Ask(party, asker.getUUID(), now));
				}
			}
		}
	}

	/** Raider camps this near the siege's goal supply it (blocks): the whole ring round its seat. */
	static final double SUPPLY_RANGE = Camps.CAMP_AREA;

	/**
	 * During the muster, the siege draws food, timber, iron and arrows from the raider camps standing near its goal; each
	 * camp that gave anything is noted ({@code party.supplyCamps}), and from then on the siege runs on what it drew: every
	 * reinforcement costs {@link #SUPPLY_PER_SOLDIER} ({@link #reinforce}). A siege no camp supplied musters as before.
	 */
	private static void drawFromCamps(ServerLevel level, WarParties.Party party, Faction from, Faction target, BlockPos goal) {
		MinecraftServer server = level.getServer();
		int taken = 0;
		for (Faction camp : Factions.all(server, FactionType.BARBARIAN)) {
			if (camp.fallen() || camp.id() == from.id() || !Camps.kind(server, camp.id()).equals(Camps.BARBARIAN)) {
				continue;
			}
			if (Raids.horizontal(camp.seat(), goal) > SUPPLY_RANGE * SUPPLY_RANGE) {
				continue;
			}
			Camps.CampData data = Camps.data(server, camp.id());
			if (data == null || data.clearedAt() >= 0 || !Storage.loaded(level, camp)) {
				continue;
			}
			int before = taken;
			taken += Storage.take(level, camp, Items.COOKED_MUTTON, 8).getCount();
			taken += Storage.take(level, camp, Items.COOKED_BEEF, 8).getCount();
			taken += Storage.take(level, camp, Items.COOKED_PORKCHOP, 8).getCount();
			taken += Storage.take(level, camp, Items.COOKED_CHICKEN, 8).getCount();
			taken += Storage.take(level, camp, Items.OAK_LOG, 16).getCount();
			taken += Storage.take(level, camp, Items.SPRUCE_LOG, 16).getCount();
			taken += Storage.take(level, camp, Items.IRON_INGOT, 4).getCount();
			taken += Storage.take(level, camp, Items.ARROW, 16).getCount();
			if (taken > before && !party.supplyCamps.contains(camp.id())) {
				party.supplyCamps.add(camp.id());
			}
		}
		if (taken > 0) {
			party.supply = Math.max(0, party.supply) + taken;
		}
	}

	/** A camp that supplied the siege has fallen or been cleared: the siege loses half of what it has left, and its players are told. */
	private static void weakened(ServerLevel level, WarParties.Party party, @Nullable Faction target) {
		if (party.supplyCamps.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (java.util.Iterator<Integer> it = party.supplyCamps.iterator(); it.hasNext();) {
			int id = it.next();
			Faction camp = Factions.get(server, id);
			Camps.CampData data = Camps.data(server, id);
			if (camp == null || camp.fallen() || data == null || data.clearedAt() >= 0) {
				it.remove();
				party.supply = Math.max(0, party.supply) / 2;
				Component told = Component.translatable("message.jaymoskingdoms.siege.camp_cleared_weakens",
					camp != null ? camp.name() : Component.translatable("message.jaymoskingdoms.someone"),
					target != null ? target.name() : Component.empty()).withStyle(ChatFormatting.GOLD);
				for (UUID player : party.players) {
					if (server.getPlayerList().getPlayer(player) instanceof ServerPlayer p) {
						p.sendOverlayMessage(told);
					}
				}
			}
		}
	}

	/** The besieged's ruler, if they're near {@code p}; else the nearest of its guards who can see them. */
	private static @Nullable Mob asker(ServerLevel level, Faction target, ServerPlayer p) {
		PathfinderMob ruler = Rulers.of(level, target);
		if (ruler != null && ruler.distanceTo(p) <= ASKER_RANGE && !Downed.isDowned(ruler)) {
			return ruler;
		}
		Mob best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(ASKER_RANGE), m -> m instanceof Worker w && m.isAlive()
			&& w.factionId() == target.id() && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER) && !Downed.isDowned(m) && Rulers.target(m) == null)) {
			double d = m.distanceToSqr(p);
			if (d < bestD && m.hasLineOfSight(p)) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	/** Those on their way to ask a player, walked over; once there, they ask. */
	private static void asks(ServerLevel level, WarParties.Party party, @Nullable Faction target) {
		if (ASKS.isEmpty() || target == null) {
			return;
		}
		long now = level.getGameTime();
		for (Iterator<Map.Entry<UUID, Ask>> it = ASKS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Ask> e = it.next();
			Ask a = e.getValue();
			if (a.party() != party) {
				continue;
			}
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
			Entity found = level.getEntity(a.asker());
			if (p == null || p.level() != level || !(found instanceof Mob asker) || !asker.isAlive() || now - a.since() > ASK_WALK_TICKS
				|| party.sides.containsKey(p.getUUID())) {
				it.remove();
				continue;
			}
			if (asker.distanceTo(p) > ASK_REACH) {
				if (asker instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, p, 0.6F, 2);
				} else if (asker instanceof PathfinderMob pm && pm.getNavigation().isDone()) {
					pm.getNavigation().moveTo(p, 0.9);
				}
				continue;
			}
			it.remove();
			ask(level, party, target, asker, p);
		}
	}

	/** {@code asker} puts it to {@code p}: which side are you on? */
	private static void ask(ServerLevel level, WarParties.Party party, Faction target, Mob asker, ServerPlayer p) {
		Faction from = Factions.get(level.getServer(), party.faction);
		String them = from == null ? "?" : from.name();
		asker.getLookControl().setLookAt(p, 30.0F, 30.0F);
		Component words = Component.translatable("speech.jaymoskingdoms.siege.ask." + level.getRandom().nextInt(LINES), them, target.name());
		Speech.tell(level, asker, p, words, Speech.GOLD);
		Menus.ask(p, asker, words, List.of(
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.siege.answer.defend", target.name()), sp -> {
				choose(party, sp, DEFEND);
				Reputation.change(sp, target, STAND_REP);
				Speech.tell(level, asker, sp, Component.translatable("speech.jaymoskingdoms.siege.reply.defend." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			}),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.siege.answer.attack", them), sp -> {
				choose(party, sp, ATTACK);
				Reputation.change(sp, target, BETRAY_REP);
				Speech.tell(level, asker, sp, Component.translatable("speech.jaymoskingdoms.siege.reply.attack." + level.getRandom().nextInt(LINES)), Speech.RED);
				Comrades.aim(asker, sp);
			}),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.siege.answer.out"), sp -> {
				choose(party, sp, OUT);
				Speech.tell(level, asker, sp, Component.translatable("speech.jaymoskingdoms.siege.reply.out." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			})));
	}

	/** {@code p} takes {@code side} in {@code party}'s siege: with the attackers, they march (and share the spoils) with them. */
	private static void choose(WarParties.Party party, ServerPlayer p, int side) {
		party.sides.put(p.getUUID(), side);
		if (side == ATTACK) {
			party.players.add(p.getUUID());
		} else {
			party.players.remove(p.getUUID());
		}
	}

	/** Each wave after the first, the attackers bring up fresh soldiers from home (paid from their treasury), a squad of their own. */
	private static void reinforce(ServerLevel level, WarParties.Party party, Faction from, BlockPos camp, BlockPos goal) {
		if (from.treasury() <= 0) {
			return;
		}
		// a siege its camps supply runs on what they gave: fewer reinforcements as it runs short (one no camp supplied, as before)
		int count = party.supply < 0 ? REINFORCE : Math.min(REINFORCE, party.supply / SUPPLY_PER_SOLDIER);
		if (count <= 0) {
			return;
		}
		if (party.supply >= 0) {
			party.supply -= count * SUPPLY_PER_SOLDIER;
		}
		List<UUID> squad = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, camp.offset(level.getRandom().nextInt(5) - 2, 0,
				level.getRandom().nextInt(5) - 2));
			Worker s = WarParties.soldier(level, from, at, level.getRandom().nextFloat() * 360.0F, goal);
			if (s == null) {
				continue;
			}
			if (squad.isEmpty()) {
				Ranks.lead(s.mob());
			}
			squad.add(s.getUUID());
			party.soldiers.add(s.getUUID());
		}
		if (!squad.isEmpty()) {
			party.squads.add(squad);
			Treasuries.wages(level.getServer(), from, squad.size());
		}
	}

	private static void horn(ServerLevel level, BlockPos goal, float pitch) {
		for (ServerPlayer p : Raids.players(level, goal, Raids.ANNOUNCE_RANGE)) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1.5F, pitch);
		}
	}

	/**
	 * {@code party}'s siege is over, won or broken (once): the gate opened, the levies paid off, the sappers stood down; a
	 * broken siege thanks those who held the seat; and the lord, having been threatened, is minded to build ({@link Defences}).
	 */
	static void end(ServerLevel level, WarParties.Party party) {
		if (party.siegeEnded) {
			return;
		}
		party.siegeEnded = true;
		ASKS.values().removeIf(a -> a.party() == party);
		Sappers.end(level, party);
		Escalade.end(level, party);
		CitySieges.end(level, party);
		// (walled-city pick s3) a walled city's breaches, the earth in its ditch and its broken gate are its builders' to mend
		CityMending.after(level, party);
		SiegeCamps.strike(level, party);
		// (what's left unmended when it's over stays broken, but for a walled city's)
		for (Map.Entry<Long, BlockState> e : party.breaches.entrySet()) {
			SiegeScars.breachDone(BlockPos.of(e.getKey()), e.getValue(), false);
		}
		party.breaches.clear();
		if (party.wave == 0) {
			return;
		}
		WarChest.openGate(level, party);
		WarChest.payOff(level, party);
		Faction target = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
		if (target == null || target.fallen()) {
			return;
		}
		if (!party.siegeOver || party.repulsed) {
			for (UUID id : party.sides.keySet()) {
				ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
				if (p != null && party.sides.get(id) == DEFEND && p.distanceToSqr(Vec3.atCenterOf(target.seat())) < ASK_RANGE * ASK_RANGE) {
					Reputation.change(p, target, BROKEN_REP);
					CastleCourts.deed(level, p, target, "siege");
					PlayerStory.add(p, PlayerStory.Kind.SIEGE, "", target);
				}
			}
		}
		Defences.afterThreat(level, target);
	}

	// ---- sides ---------------------------------------------------------------------------------------------------------

	/** {@code p}'s side in {@code party}'s siege, or -1 if they've taken none. */
	static int side(WarParties.Party party, ServerPlayer p) {
		Integer side = party.sides.get(p.getUUID());
		return side == null ? -1 : side;
	}

	/** The siege of {@code faction}'s seat under way (marching on it or at it), or null. */
	static WarParties.@Nullable Party of(int faction) {
		for (WarParties.Party party : WarParties.active()) {
			if (party.target == faction && party.phase != WarParties.Phase.RETURN) {
				return party;
			}
		}
		return null;
	}

	/** {@code faction} is the besieged realm of {@code party}, or one of its own side. */
	private static boolean besieged(MinecraftServer server, WarParties.Party party, int faction) {
		if (faction == party.target) {
			return true;
		}
		Faction f = Factions.get(server, faction), t = Factions.get(server, party.target);
		return f != null && t != null && Wars.warTop(server, f).id() == Wars.warTop(server, t).id();
	}

	/**
	 * Whether {@code fighter} counts {@code target} a foe for a siege's sake ({@link McaCompat#foe}, the folk's own
	 * targeting, {@link #spares}): the attackers go for one who stands with the seat and leave be one who stayed out or
	 * is with them; the besieged go for one who threw in with the attackers and spare one who stands with them. Null
	 * when no siege has a say.
	 */
	static @Nullable Boolean foe(LivingEntity fighter, LivingEntity target) {
		if (!(target instanceof ServerPlayer p) || !(fighter instanceof Worker w) || WarParties.active().isEmpty()) {
			return null;
		}
		MinecraftServer server = p.level().getServer();
		for (WarParties.Party party : WarParties.active()) {
			int side = party.phase == WarParties.Phase.RETURN ? -1 : side(party, p);
			if (side < 0) {
				continue;
			}
			if (party.soldiers.contains(fighter.getUUID())) {
				return side == DEFEND;
			}
			if (party.target >= 0 && w.factionId() >= 0 && besieged(server, party, w.factionId())) {
				return side == ATTACK ? Boolean.TRUE : side == DEFEND ? Boolean.FALSE : null;
			}
		}
		return null;
	}

	/** (ThrallTargetMixin, McaGuardFoesMixin) {@code attacker} leaves {@code target} be for a siege's sake. */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		return foe(attacker, target) == Boolean.FALSE;
	}

	/** A blow struck on purpose: the player's own swing, or something they shot or threw. */
	private static boolean deliberate(ServerPlayer p, DamageSource source) {
		return source.getEntity() == p && (source.getDirectEntity() == p && source.is(DamageTypes.PLAYER_ATTACK)
			|| source.getDirectEntity() instanceof Projectile);
	}

	/**
	 * {@code p} struck {@code victim} on purpose: one who's taken no side yet is now against whoever they struck (and
	 * one who struck the seat's guards stands as badly with it as one who chose the attackers). One who said they'd stay
	 * out and then strikes the seat's guards has done an assault, as any day. The card is the way to choose; this is
	 * for those who never answered it.
	 */
	private static void struck(ServerPlayer p, LivingEntity victim, DamageSource source) {
		if (!(victim instanceof Worker w) || w.role() != Folk.GUARD && w.role() != Folk.ARCHER || WarParties.active().isEmpty() || !deliberate(p, source)) {
			return;
		}
		MinecraftServer server = p.level().getServer();
		for (WarParties.Party party : WarParties.active()) {
			if (party.phase != WarParties.Phase.SIEGE) {
				continue;
			}
			boolean attacker = party.soldiers.contains(victim.getUUID());
			boolean defender = !attacker && party.target >= 0 && w.factionId() >= 0 && besieged(server, party, w.factionId());
			int side = side(party, p);
			if (!attacker && !defender || side == ATTACK || side == DEFEND) {
				continue;
			}
			Faction target = party.target >= 0 ? Factions.get(server, party.target) : null;
			if (side == OUT) {
				Faction theirs = defender ? Factions.get(server, w.factionId()) : null;
				if (theirs != null) {
					Theft.commit(p, p.level(), theirs, Theft.Crime.ASSAULT, victim.blockPosition(), null, true);
				}
				continue;
			}
			ASKS.remove(p.getUUID());
			if (attacker) {
				choose(party, p, DEFEND);
			} else {
				choose(party, p, ATTACK);
				if (target != null) {
					Reputation.change(p, target, BETRAY_REP);
				}
			}
		}
	}

	// ---- breaches ------------------------------------------------------------------------------------------------------

	/**
	 * (Bombardment, {@link Sappers}) {@code state} at {@code pos} was broken by a shot or a keg: if it was about a besieged
	 * seat, it's kept for the war chest's masons to put back ({@link WarChest#repair}).
	 */
	public static void broken(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.isAir() || level != Factions.level(level.getServer())) {
			return;
		}
		// (walled-city pick k1) a band's siege camp shelling a city's wall: what it breaks there is kept for the builders
		SiegeCamps.broken(level, pos, state);
		if (WarParties.active().isEmpty()) {
			return;
		}
		for (WarParties.Party party : WarParties.active()) {
			if (party.phase != WarParties.Phase.SIEGE || party.target < 0) {
				continue;
			}
			BlockPos goal = WarParties.goal(level.getServer(), party);
			if (goal != null && (goal.distSqr(pos) <= Mth.square(BREACH_RANGE) || party.city != null && target(level, party, pos)) && !party.gate.containsKey(pos.asLong())
				&& party.breaches.size() < BREACH_MOST && !party.breaches.containsKey(pos.asLong())) {
				party.breaches.put(pos.asLong(), state);
				// (in the world's books too: a restart mid-siege, and they're mended as their land loads)
				SiegeScars.breach(pos, state);
			}
		}
	}

	/** (walled-city picks) {@code pos} is a block of the wall round {@code party}'s besieged city, however far from its seat. */
	private static boolean target(ServerLevel level, WarParties.Party party, BlockPos pos) {
		Faction target = Factions.get(level.getServer(), party.target);
		return target != null && CitySieges.wallOf(level, target, pos);
	}

	/** The fighters of {@code party}'s besieged realm near {@code goal}: its guards and archers, and the levies. */
	static List<Mob> defenders(ServerLevel level, WarParties.Party party, Faction target, BlockPos goal) {
		MinecraftServer server = level.getServer();
		return level.getEntitiesOfClass(Mob.class, new AABB(goal).inflate(ASK_RANGE), m -> m.isAlive() && m instanceof Worker w
			&& (w.role() == Folk.GUARD || w.role() == Folk.ARCHER) && w.factionId() >= 0 && !party.soldiers.contains(m.getUUID())
			&& besieged(server, party, w.factionId()));
	}

	/** The sacked town's guards and archers this near its seat break when it falls (blocks). */
	static final double ROUT_RANGE = 160.0;

	/**
	 * The defender has lost the siege: its guards and archers near the seat break and run from the nearest of the victors
	 * ({@link Bloodshed#rout}): they flee and can be caught, never vanish. The town and its people stay; the land goes as a
	 * won siege's always has, by the banner planted on the seat.
	 */
	static void routDefender(ServerLevel level, WarParties.Party party, Faction defender) {
		List<PathfinderMob> victors = new ArrayList<>();
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob soldier && soldier.isAlive()) {
				victors.add(soldier);
			}
		}
		if (victors.isEmpty()) {
			return;
		}
		for (Worker w : Workers.near(level, new AABB(defender.seat()).inflate(ROUT_RANGE),
			w -> w.factionId() == defender.id() && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER))) {
			if (w.mob() instanceof PathfinderMob guard && guard.isAlive()) {
				PathfinderMob foe = victors.stream().min((a, b) -> Double.compare(a.distanceToSqr(guard), b.distanceToSqr(guard))).orElseThrow();
				Bloodshed.rout(level, guard, foe);
			}
		}
	}
}
