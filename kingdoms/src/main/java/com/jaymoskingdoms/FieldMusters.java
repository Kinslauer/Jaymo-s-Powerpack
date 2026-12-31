package com.jaymoskingdoms;

import com.jaymoskingdoms.FieldBattles.Band;
import com.jaymoskingdoms.FieldBattles.Battle;
import com.jaymoskingdoms.FieldBattles.Book;
import com.jaymoskingdoms.FieldBattles.Host;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.inhabitants.fts.Froglin;
import com.jaymoskingdoms.inhabitants.fts.Fts;
import com.jaymoskingdoms.monsters.Monsters;
import com.jaymoskingdoms.monsters.Ogre;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's field-battle picks o1-o3, 2026-12-19) Field battles outside wars, on {@link FieldBattles}' machinery: what sets
 * each off, who comes, and what it settles.
 * <ul>
 * <li><b>Greenskin warhosts</b> (o1): a horde camp at its top tiers ({@link #WARHOST_TIER}) now and then sends a warhost at
 * the nearest realm (orcs or goblins, with a goblin band of its tribe beside an orc camp's, war barrels from the goblins,
 * ogres, froglins), and the realm comes out to meet it. The warhost wins: the realm pays ({@link #PLUNDER}) and a raid
 * goes in after it; it loses: the camp's warhost is a long while mending.</li>
 * <li><b>Camp feuds</b> (o2): a camp that would raid another camp (a feud: {@link Brutality#rival}) half the time meets
 * its band in the open instead: two crowds, no ranks, their chiefs at the front. The winner takes a share of the
 * loser's hoard.</li>
 * <li><b>Risings</b> (o3): a rising in a tyrant's realm that still stands at dawn ({@link #RISING_LEAST} risers on their
 * feet) takes to the field the next morning against the tyrant's host, the player who raised it leading the risers;
 * win, and the crown is theirs as if the tyrant fell; lose, and it's broken. A fiefdom that rises in a great war
 * declares its own war ({@link GreatWars}), and so meets its old lord's host in the field as any war's side does.</li>
 * <li><b>Before the walls</b> (o4): an illager hold's raid on a realm half the time comes as its army (vindicators in
 * front, pillagers' crossbows behind, its evoker, a ravager, a redstone golem or two) drawn up before the walls, the
 * realm's host out to meet it; the illagers win and the raid goes in.</li>
 * <li><b>Haven and purists</b> (o5): once a purist realm and a haven have struck at each other twice
 * ({@link BorderClashes}), the next clash is a field battle between their hosts.</li>
 * <li><b>Horde days</b> (o6): as a horde day dawns, each realm with a player near draws its host up outside its walls
 * against the dead (zombies, skeletons behind; fire arrows, no charge into them; the dead don't break till nearly all
 * are down).</li>
 * <li><b>Challenges</b> (o7, {@link FieldChallenges}): a lord plants a banner in the open and names a foe and a day.</li>
 * </ul>
 */
public final class FieldMusters {
	/** (o1) A greenskin camp of this tier or more sends warhosts; the first a day after it gets there, then one this often (a fourth sooner at the top tier). */
	static final int WARHOST_TIER = 3;
	static final long WARHOST_FIRST = 24000L, WARHOST_EVERY = 120000L, WARHOST_NONE = 24000L;
	/** (o1) At the nearest realm this near; its warhost's size: {@code 12 + fighters/2}, kept to 12-30 (25-40 at the top tier). */
	static final double WARHOST_REACH = 1200.0;
	static final int WARHOST_MIN = 12, WARHOST_MAX = 30, TOP_MIN = 25, TOP_MAX = 40;
	/** (o1) A goblin band of the orcs' tribe within this comes along. */
	static final double TRIBE_NEAR = 400.0;
	/** (o1) A beaten realm pays this part of its chest to the camp, at most this much. */
	static final float PLUNDER = 0.1F;
	static final long PLUNDER_MOST = 150L;
	/** (o2) A camp's feud raid is met in the field this often; both bands need this many fighters; one feud field per pair this often at most. */
	static final float FEUD_FIELD = 0.5F;
	static final int FEUD_LEAST = 8, FEUD_MIN = 8, FEUD_MAX = 24;
	static final long FEUD_REST = 72000L;
	/** (o2) The winning camp takes this part of the loser's hoard. */
	static final float FEUD_TAKE = 0.2F;
	/** (o3) A rising goes to the field with this many risers still on their feet at dawn; its field this far out from the seat. */
	static final int RISING_LEAST = 6, RISING_MAX = 30;
	static final double RISING_OUT = 140.0;
	/** (o4) An illager hold's raid is met before the walls this often; it needs this many fighters; one such field per hold this often at most. */
	static final float WALLS_FIELD = 0.5F;
	static final int WALLS_LEAST = 8, WALLS_MIN = 12, WALLS_MAX = 30, WALLS_GOLEMS_AT = 20;
	static final long WALLS_REST = 72000L;
	/** (o4) Its field this far out from the realm's seat, toward the hold. */
	static final double WALLS_OUT = 64.0;
	/** (o5) The clash after this many is a field battle; the winner takes this part of the loser's chest. */
	static final int CLASHES_TO_FIELD = 2;
	static final float CLASH_TAKE = 0.1F;
	/** (o6) Realms with a player this near their seat draw up against the dead; their field this far out; the dead come half again as many. */
	static final double HORDE_PLAYER = 256.0, HORDE_OUT = 80.0;
	static final float DEAD_MORE = 1.5F;
	/** (o6) One of the dead in this many a husk; one in this many of their archers a stray. */
	static final int HUSK_ONE_IN = 4, STRAY_ONE_IN = 4;
	/** (o7) A challenge's winner takes this part of the loser's chest (a camp beaten gives up its hoard's share as a feud's). */
	static final float CHALLENGE_TAKE = 0.1F;
	/** (o4) Set while a won field's raid goes in, so it isn't met in the field again. */
	private static boolean raiding;
	/** What risers take up when their trade gives them nothing. */
	private static final net.minecraft.world.item.Item[] ARMS = {Items.IRON_AXE, Items.STONE_AXE, Items.IRON_HOE, Items.STONE_SWORD, Items.IRON_SWORD,
		Items.WOODEN_SHOVEL};

	private FieldMusters() {
	}

	// ---- what sets them off ---------------------------------------------------------------------------------------------

	/** (FieldBattles.plan) Each top-tier greenskin camp whose time has come sends its warhost. Whether the book changed. */
	static boolean plan(MinecraftServer server, ServerLevel level, Book book, long now) {
		boolean changed = false;
		for (Faction camp : Factions.all(server, FactionType.BARBARIAN)) {
			if (camp.fallen() || !Hordes.greenskin(server, camp.id())) {
				continue;
			}
			int tier = Hordes.tier(server, camp.id());
			Camps.CampData data = Camps.data(server, camp.id());
			String key = "w|" + camp.id();
			if (tier < WARHOST_TIER || data == null || data.clearedAt() >= 0) {
				changed |= book.next.remove(key) != null;
				continue;
			}
			Long next = book.next.get(key);
			if (next == null) {
				book.next.put(key, now + WARHOST_FIRST);
				changed = true;
				continue;
			}
			if (now < next || FieldBattles.booked(server, FieldBattles.K_WARHOST, camp.id())) {
				continue;
			}
			Battle b = warhost(level, camp, tier);
			long every = tier >= 4 ? WARHOST_EVERY * 3 / 4 : WARHOST_EVERY;
			book.next.put(key, now + (b == null ? WARHOST_NONE : every));
			changed = true;
		}
		return changed;
	}

	/** (o1) {@code camp}'s warhost against the nearest realm it would raid; null if there's none to go at. */
	private static @Nullable Battle warhost(ServerLevel level, Faction camp, int tier) {
		MinecraftServer server = level.getServer();
		Faction target = null;
		double best = WARHOST_REACH * WARHOST_REACH;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() || HordeCity.spared(server, camp, f) || TribePacts.spared(server, camp, f)) {
				continue;
			}
			double d = Raids.horizontal(f.seat(), camp.seat());
			if (d < best) {
				best = d;
				target = f;
			}
		}
		if (target == null) {
			return null;
		}
		boolean orc = Camps.orc(server, camp.id()), top = tier >= 4;
		int fighters = orc ? OrcCamps.fighters(camp) : GoblinVillages.goblins(camp);
		int size = top ? Mth.clamp(TOP_MIN + fighters / 2, TOP_MIN, TOP_MAX) : Mth.clamp(WARHOST_MIN + fighters / 2, WARHOST_MIN, WARHOST_MAX);
		List<Band> bands = new java.util.ArrayList<>();
		Faction goblins = orc ? tribeGoblins(server, camp) : null;
		int own = goblins == null ? size : size * 2 / 3;
		bands.add(new Band(camp.id(), own - own / 4, own / 4, 0));
		Map<String, Integer> kit = new HashMap<>();
		if (goblins != null) {
			int theirs = size - own;
			bands.add(new Band(goblins.id(), theirs - theirs / 4, theirs / 4, 0));
		}
		if (!orc || goblins != null) {
			// the goblins' war barrels
			kit.put("b", top ? 2 : 1);
		}
		kit.put("o", top ? 2 : 1);
		kit.put("f", top ? 4 : 2);
		int start = 0;
		for (Band band : bands) {
			start += band.standing();
		}
		int reserve = start / 4;
		Host a = new Host(0, camp.id(), bands, reserve, start + reserve, 0, 0, 0, 0, kit);
		int army = target.holdings().count(Folk.GUARD) + target.holdings().count(Folk.ARCHER);
		Host d = FieldBattles.realmHost(server, 1, target, top ? Mth.clamp(FieldBattles.LARGE_MIN + army / 4, FieldBattles.LARGE_MIN, FieldBattles.LARGE_MAX)
			: Mth.clamp(FieldBattles.MEDIUM_MIN + army / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), top);
		return FieldBattles.call(level, FieldBattles.K_WARHOST, camp.id(), camp, target, a, d, top, null, 0.0F);
	}

	/** (o1) The nearest standing goblin village of {@code orcs}' tribe, if one is near enough to send its band. */
	private static @Nullable Faction tribeGoblins(MinecraftServer server, Faction orcs) {
		String tribe = Tribes.of(server, orcs.id());
		if (tribe == null) {
			return null;
		}
		Faction best = null;
		double near = TRIBE_NEAR * TRIBE_NEAR;
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = Camps.data(server, f.id());
			if (f.fallen() || !Camps.goblin(server, f.id()) || data == null || data.clearedAt() >= 0 || !tribe.equals(Tribes.of(server, f.id()))) {
				continue;
			}
			double d = Raids.horizontal(f.seat(), orcs.seat());
			if (d < near) {
				near = d;
				best = f;
			}
		}
		return best;
	}

	/**
	 * (o2, from {@link Raids#start}) {@code camp} would raid {@code target}, another camp: now and then their bands meet in
	 * the open instead. True if a field battle was booked (no raid, then).
	 */
	static boolean feud(ServerLevel level, Faction camp, Faction target) {
		MinecraftServer server = level.getServer();
		if (target.type() != FactionType.BARBARIAN || level.getRandom().nextFloat() >= FEUD_FIELD) {
			return false;
		}
		int ours = fighters(server, camp), theirs = fighters(server, target);
		int ref = pair(camp.id(), target.id());
		Book book = FieldBattles.book(level);
		long now = level.getGameTime();
		if (ours < FEUD_LEAST || theirs < FEUD_LEAST || FieldBattles.booked(server, FieldBattles.K_FEUD, ref)
			|| now < book.next.getOrDefault("f|" + ref, Long.MIN_VALUE)) {
			return false;
		}
		Host a = crowd(0, camp, ours), d = crowd(1, target, theirs);
		Battle b = FieldBattles.call(level, FieldBattles.K_FEUD, ref, camp, target, a, d, false, null, 0.0F);
		if (b != null) {
			book.next.put("f|" + ref, now + FEUD_REST);
			FieldBattles.save(level, book);
		}
		return b != null;
	}

	static int pair(int a, int b) {
		return Math.min(a, b) * 4096 + Math.max(a, b);
	}

	static int fighters(MinecraftServer server, Faction camp) {
		return Camps.orc(server, camp.id()) ? OrcCamps.fighters(camp) : Camps.goblin(server, camp.id()) ? GoblinVillages.goblins(camp)
			: Camps.illager(server, camp.id()) ? Illagers.fighters(camp) : camp.holdings().count(Folk.BARBARIAN);
	}

	/** (o2) A camp's band as a crowd: no ranks, no bows, its chief at its front. */
	static Host crowd(int side, Faction camp, int fighters) {
		int size = Mth.clamp(FEUD_MIN + fighters / 2, FEUD_MIN, FEUD_MAX);
		return new Host(side, camp.id(), List.of(new Band(camp.id(), size, 0, 0)), 0, size, 0, 0, FieldBattles.H_CROWD, 0);
	}

	/**
	 * (o3, from {@link Uprisings}) Dawn, and {@code f}'s tyrant still stands: with enough risers still on their feet the
	 * rising takes to the field the next morning, the player who raised it at its head. True if it did (the rising goes
	 * on there); false and it's broken as before.
	 */
	static boolean rising(ServerLevel level, Faction f, UUID player) {
		MinecraftServer server = level.getServer();
		int risers = 0;
		for (Villager v : Villages.people(level, f)) {
			if (v.entityTags().contains(Uprisings.RISER_TAG) && v.isAlive() && !Downed.isDowned(v)) {
				risers++;
			}
		}
		if (risers < RISING_LEAST || FieldBattles.booked(server, FieldBattles.K_REBELLION, f.id())) {
			return false;
		}
		int size = Math.min(RISING_MAX, risers);
		Host a = new Host(0, f.id(), List.of(new Band(f.id(), size, 0, 0)), 0, size, 0, 0, FieldBattles.H_REBELS | FieldBattles.H_CROWD, 0);
		int army = f.holdings().count(Folk.GUARD) + f.holdings().count(Folk.ARCHER);
		Host d = FieldBattles.realmHost(server, 1, f, Mth.clamp(FieldBattles.MEDIUM_MIN + army / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), false);
		RandomSource random = level.getRandom();
		float yaw = random.nextFloat() * 360.0F;
		// (out of the town, the risers facing back toward it)
		Vec3 out = Vec3.atBottomCenterOf(f.seat()).add(Formations.facing(yaw).scale(-RISING_OUT));
		Battle b = FieldBattles.call(level, FieldBattles.K_REBELLION, f.id(), f, f, a, d, false, BlockPos.containing(out), yaw);
		if (b == null) {
			return false;
		}
		// (the one who raised it leads the risers: Andy's p3)
		b.players.put(player.toString(), FieldHeralds.LEAD | FieldHeralds.ASKED_0);
		FieldBattles.save(level, FieldBattles.book(level));
		return true;
	}

	/**
	 * (o4, from {@link Raids#start}) Illager hold {@code camp} would raid {@code target}, a realm: now and then its army is
	 * drawn up before the walls instead, and the realm's host comes out to meet it. True if a field battle was booked.
	 */
	static boolean beforeWalls(ServerLevel level, Faction camp, Faction target) {
		MinecraftServer server = level.getServer();
		if (raiding || !Camps.illager(server, camp.id()) || !target.type().isRealm() || level.getRandom().nextFloat() >= WALLS_FIELD) {
			return false;
		}
		int fighters = Illagers.fighters(camp);
		Book book = FieldBattles.book(level);
		long now = level.getGameTime();
		if (fighters < WALLS_LEAST || FieldBattles.booked(server, FieldBattles.K_ILLAGER, camp.id())
			|| now < book.next.getOrDefault("i|" + camp.id(), Long.MIN_VALUE)) {
			return false;
		}
		Host a = campHost(server, 0, camp, Mth.clamp(WALLS_MIN + fighters / 2, WALLS_MIN, WALLS_MAX));
		int army = target.holdings().count(Folk.GUARD) + target.holdings().count(Folk.ARCHER);
		Host d = FieldBattles.realmHost(server, 1, target, Mth.clamp(FieldBattles.MEDIUM_MIN + army / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), false);
		// (before the walls: out from the realm's seat toward the hold, the illagers facing the town)
		Vec3 seat = Vec3.atBottomCenterOf(target.seat()), hold = Vec3.atBottomCenterOf(camp.seat());
		Vec3 toward = new Vec3(hold.x - seat.x, 0.0, hold.z - seat.z);
		if (toward.lengthSqr() < 1.0) {
			return false;
		}
		Vec3 spot = seat.add(toward.normalize().scale(Math.min(WALLS_OUT, toward.length() / 2.0)));
		Battle b = FieldBattles.call(level, FieldBattles.K_ILLAGER, camp.id(), camp, target, a, d, false, BlockPos.containing(spot),
			Formations.yawTo(hold, seat));
		if (b != null) {
			book.next.put("i|" + camp.id(), now + WALLS_REST);
			FieldBattles.save(level, book);
		}
		return b != null;
	}

	/**
	 * A camp's host for the field: its fighters a quarter archers; an illager hold's with its evoker, a ravager and a redstone
	 * golem (two in a big one), a greenskin camp's with an ogre.
	 */
	static Host campHost(MinecraftServer server, int side, Faction camp, int size) {
		Map<String, Integer> kit = new HashMap<>();
		if (Camps.illager(server, camp.id())) {
			kit.put("g", Illagers.fighters(camp) >= WALLS_GOLEMS_AT ? 2 : 1);
			kit.put("r", 1);
			kit.put("e", 1);
		} else if (Hordes.greenskin(server, camp.id())) {
			kit.put("o", 1);
		}
		int archers = size / 4, reserve = size / FieldBattles.RESERVE_PART;
		return new Host(side, camp.id(), List.of(new Band(camp.id(), size - archers, archers, 0)), reserve, size + reserve, 0, 0, 0, 0, kit);
	}

	/**
	 * (o5, from {@link BorderClashes#start}) {@code from} would strike at {@code target} (a purist realm and a haven): once
	 * they've struck at each other {@link #CLASHES_TO_FIELD} times, this one is a field battle between their hosts. True if
	 * it was booked (no party sets out, then).
	 */
	static boolean clash(ServerLevel level, Faction from, Faction target) {
		MinecraftServer server = level.getServer();
		int ref = pair(from.id(), target.id());
		Book book = FieldBattles.book(level);
		String key = "hc|" + ref;
		long struck = book.next.getOrDefault(key, 0L);
		if (struck < CLASHES_TO_FIELD || FieldBattles.booked(server, FieldBattles.K_HAVEN, ref)) {
			if (!FieldBattles.booked(server, FieldBattles.K_HAVEN, ref)) {
				book.next.put(key, struck + 1);
				FieldBattles.save(level, book);
			}
			return false;
		}
		int armyA = from.holdings().count(Folk.GUARD) + from.holdings().count(Folk.ARCHER);
		int armyD = target.holdings().count(Folk.GUARD) + target.holdings().count(Folk.ARCHER);
		Host a = FieldBattles.realmHost(server, 0, from, Mth.clamp(FieldBattles.MEDIUM_MIN + armyA / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), false);
		Host d = FieldBattles.realmHost(server, 1, target, Mth.clamp(FieldBattles.MEDIUM_MIN + armyD / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), false);
		Battle b = FieldBattles.call(level, FieldBattles.K_HAVEN, ref, from, target, a, d, false, null, 0.0F);
		if (b == null) {
			return false;
		}
		// (counted afresh after it)
		book.next.put(key, 0L);
		FieldBattles.save(level, book);
		return true;
	}

	/** (o6, from {@link HordeDays}) A horde day dawns: each realm with a player near draws up its host outside its walls against the dead. */
	public static void hordeDay(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		RandomSource random = level.getRandom();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() || FieldBattles.booked(server, FieldBattles.K_HORDE, f.id())
				|| !Raids.playerNear(level, f.seat(), HORDE_PLAYER)) {
				continue;
			}
			int army = f.holdings().count(Folk.GUARD) + f.holdings().count(Folk.ARCHER);
			int size = Mth.clamp(FieldBattles.MEDIUM_MIN + army / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX);
			Host realm = FieldBattles.realmHost(server, 0, f, size, false);
			int dead = Math.round(realm.start * DEAD_MORE), bows = dead / 5;
			Host horde = new Host(1, f.id(), List.of(new Band(f.id(), dead - bows, bows, 0)), 0, dead, 0, 0, FieldBattles.H_DEAD | FieldBattles.H_CROWD, 0);
			// (outside its walls, the realm's host facing out at the dead)
			float yaw = random.nextFloat() * 360.0F;
			Vec3 out = Vec3.atBottomCenterOf(f.seat()).add(Formations.facing(yaw).scale(HORDE_OUT));
			Battle b = FieldBattles.call(level, FieldBattles.K_HORDE, f.id(), f, f, realm, horde, false, BlockPos.containing(out), yaw);
			if (b != null) {
				// (the dead are already coming: no night's camp before it)
				b.phase = FieldBattles.FIGHT;
				b.phaseAt = level.getGameTime();
				b.round = 0;
				FieldBattles.save(level, FieldBattles.book(level));
			}
		}
	}

	// ---- in the field ---------------------------------------------------------------------------------------------------

	/** (FieldBattles.drive) Whether battle {@code b} (not a war's) still has its sides. */
	static boolean valid(MinecraftServer server, Battle b) {
		Faction from = Factions.get(server, b.from), target = Factions.get(server, b.target);
		if (from == null || target == null || from.fallen() || target.fallen()) {
			return false;
		}
		return switch (b.kind()) {
			case FieldBattles.K_WARHOST -> standing(server, from.id());
			case FieldBattles.K_FEUD -> standing(server, from.id()) && standing(server, target.id());
			case FieldBattles.K_REBELLION -> Uprisings.inField(server, from.id());
			case FieldBattles.K_ILLAGER -> standing(server, from.id());
			case FieldBattles.K_HAVEN, FieldBattles.K_HORDE -> true;
			case FieldBattles.K_CHALLENGE -> (from.type().isRealm() || standing(server, from.id())) && (target.type().isRealm() || standing(server, target.id()));
			default -> false;
		};
	}

	private static boolean standing(MinecraftServer server, int camp) {
		Camps.CampData data = Camps.data(server, camp);
		return data != null && data.clearedAt() < 0;
	}

	/** (FieldBattles.spawn) One of camp {@code camp}'s band for the field, of {@code kind}: its own kind of fighter, bows for archers, a chief to lead. */
	static @Nullable PathfinderMob member(ServerLevel level, Battle b, Host host, int kind, Faction camp, BlockPos at, float yaw, BlockPos goal, int index) {
		int i = kind == FieldBattles.ARCHER ? Raids.ORCS_PER_RANGER - 1 : Camps.illager(level.getServer(), camp.id()) ? Raids.PILLAGERS_PER_VINDICATOR : 0;
		if (kind == FieldBattles.ARCHER && Camps.illager(level.getServer(), camp.id())) {
			i = 0;
		}
		// (an illager on a raid's footing: off the hold's roster while out, and kept to the field, not sent home)
		Mob m = Raids.member(level, camp, i, at, goal, Raids.RAID_HOME_RADIUS, Camps.illager(level.getServer(), camp.id()));
		if (!(m instanceof PathfinderMob mob)) {
			if (m != null) {
				m.discard();
			}
			return null;
		}
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		if (mob instanceof Worker w) {
			// (the field drives him, as a war party's soldier: WarParties.villagerStep)
			w.setTask(WarParties.TASK);
		}
		if (kind == FieldBattles.COMMANDER) {
			Ranks.lead(mob);
		}
		return mob;
	}

	/** (FieldBattles.spawn) One of a host's beasts: a war barrel, an ogre or a froglin of its camp; an illager hold's evoker, ravager or redstone golem. */
	static @Nullable PathfinderMob beast(ServerLevel level, Battle b, Host host, char letter, BlockPos at, float yaw) {
		int camp = host.lead;
		if (letter == 'r' || letter == 'e') {
			Faction hold = Factions.get(level.getServer(), camp);
			Mob m = hold == null ? null : Illagers.spawn(level, hold, letter == 'r' ? Illagers.RAVAGER : Illagers.EVOKER, at, at, Raids.RAID_HOME_RADIUS, true);
			if (m instanceof PathfinderMob mob) {
				mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				return mob;
			}
			if (m != null) {
				m.discard();
			}
			return null;
		}
		PathfinderMob beast = switch (letter) {
			case 'b' -> WarBarrel.field(level, camp, at, yaw);
			case 'g' -> Beasts.REDSTONE_GOLEM == null ? null : Beasts.REDSTONE_GOLEM.create(level, EntitySpawnReason.EVENT);
			case 'o' -> Monsters.OGRE == null ? null : Monsters.OGRE.create(level, EntitySpawnReason.EVENT);
			case 'f' -> Fts.FROGLIN == null ? null : Fts.FROGLIN.create(level, EntitySpawnReason.EVENT);
			default -> null;
		};
		if (beast == null) {
			return null;
		}
		if (letter != 'b') {
			beast.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
			beast.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			beast.setHomeTo(at, Raids.RAID_HOME_RADIUS);
			if (beast instanceof Froglin froglin) {
				froglin.setCamp(camp);
			}
			if (beast instanceof Ogre ogre) {
				ogre.setTwoHeads(level.getRandom().nextInt(4) == 0);
			}
			level.addFreshEntity(beast);
		}
		return beast;
	}

	/** (FieldBattles.spawn, o6) One of a horde day's dead, of {@code kind}: zombies (now and then a husk) in front, skeletons behind, an armoured one to lead. */
	static @Nullable PathfinderMob dead(ServerLevel level, int kind, BlockPos at, float yaw, BlockPos goal) {
		RandomSource random = level.getRandom();
		EntityType<? extends PathfinderMob> type = kind == FieldBattles.ARCHER ? random.nextInt(STRAY_ONE_IN) == 0 ? EntityTypes.STRAY : EntityTypes.SKELETON
			: random.nextInt(HUSK_ONE_IN) == 0 ? EntityTypes.HUSK : EntityTypes.ZOMBIE;
		PathfinderMob mob = type.create(level, EntitySpawnReason.EVENT);
		if (mob == null) {
			return null;
		}
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		if (kind == FieldBattles.COMMANDER) {
			// (the one at their front: in a dead knight's iron)
			mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		}
		mob.setPersistenceRequired();
		mob.setHomeTo(goal, Raids.RAID_HOME_RADIUS);
		level.addFreshEntity(mob);
		return mob;
	}

	/** (o3) A riser in the field: in their own clothes, with what their trade would take up. */
	static void rebel(ServerLevel level, PathfinderMob mob) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) {
			mob.setItemSlot(slot, ItemStack.EMPTY);
		}
		if (mob instanceof Villager v && !Arsenal.give(v, Arsenal.trade(v), Arsenal.campMetal(v)).isEmpty()) {
			return;
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ARMS[level.getRandom().nextInt(ARMS.length)]));
	}

	// ---- what it settles ------------------------------------------------------------------------------------------------

	/** (FieldBattles.decide) Battle {@code b} won by host {@code winner}: what that settles. */
	static void decided(ServerLevel level, Book book, Battle b, int winner, long now) {
		MinecraftServer server = level.getServer();
		Faction from = Factions.get(server, b.from), target = Factions.get(server, b.target);
		if (from == null || target == null) {
			return;
		}
		switch (b.kind()) {
			case FieldBattles.K_WARHOST -> {
				if (winner == 0) {
					// (o1) the realm beaten in the field pays, and the warhost goes on in
					long take = Math.min((long)(target.treasury() * PLUNDER), PLUNDER_MOST);
					Factions.update(server, target.id(), f -> f.withTreasury(Math.max(0L, f.treasury() - take)));
					Factions.update(server, from.id(), f -> f.withTreasury(f.treasury() + take));
					if (level.isPositionEntityTicking(target.seat())) {
						Raids.start(level, from, target);
					}
				} else {
					// (its warhost broken, the camp is a long while mending)
					book.next.put("w|" + from.id(), now + WARHOST_EVERY * 2);
				}
			}
			case FieldBattles.K_FEUD -> {
				take(server, winner == 0 ? from : target, winner == 0 ? target : from, FEUD_TAKE);
				// (two sides' camps: their standing, and their war if they've one)
				SideWars.fought(level, from, target, winner);
			}
			case FieldBattles.K_REBELLION -> {
				if (winner == 0) {
					Uprisings.fieldWon(level, from);
				} else {
					Uprisings.fieldLost(level, from);
				}
			}
			case FieldBattles.K_ILLAGER -> {
				// (o4) the hold's dead are off its roster; won, and its raid goes in over the field
				lose(server, from, b.host(0).fallen);
				if (winner == 0 && level.isPositionEntityTicking(target.seat())) {
					raiding = true;
					try {
						Raids.start(level, from, target);
					} finally {
						raiding = false;
					}
				}
			}
			case FieldBattles.K_HAVEN -> take(server, winner == 0 ? from : target, winner == 0 ? target : from, CLASH_TAKE);
			case FieldBattles.K_CHALLENGE -> FieldChallenges.decided(level, b, winner, now);
			default -> {
			}
		}
	}

	/** {@code won} takes {@code part} of {@code lost}'s chest. */
	static void take(MinecraftServer server, Faction won, Faction lost, float part) {
		long take = (long)(lost.treasury() * part);
		Factions.update(server, lost.id(), f -> f.withTreasury(Math.max(0L, f.treasury() - take)));
		Factions.update(server, won.id(), f -> f.withTreasury(f.treasury() + take));
	}

	/** (o4) An illager hold's {@code fallen} in the field off its roster: its crossbowmen and axemen as they come. */
	static void lose(MinecraftServer server, Faction hold, int fallen) {
		if (!Camps.illager(server, hold.id()) || fallen <= 0) {
			return;
		}
		Factions.update(server, hold.id(), f -> {
			int axes = Math.min(f.holdings().count(Illagers.VINDICATOR), fallen / (Raids.PILLAGERS_PER_VINDICATOR + 1));
			int bows = Math.min(f.holdings().count(Illagers.PILLAGER), fallen - axes);
			return f.withHoldings(f.holdings().adjust(Illagers.VINDICATOR, -axes).adjust(Illagers.PILLAGER, -bows));
		});
	}

	/** The word a battle of {@code b}'s kind goes into the road as: gathering, or won by host {@code winner} ({@code -1}: gathering). */
	static String word(Battle b, int winner) {
		String kind = switch (b.kind()) {
			case FieldBattles.K_WARHOST -> "warhost";
			case FieldBattles.K_FEUD -> "feud";
			case FieldBattles.K_REBELLION -> "rising";
			case FieldBattles.K_ILLAGER -> "walls";
			case FieldBattles.K_HAVEN -> "haven";
			case FieldBattles.K_HORDE -> "horde";
			case FieldBattles.K_CHALLENGE -> "challenge";
			default -> "battle";
		};
		if (winner < 0) {
			return kind + "_gathering";
		}
		if (b.kind() == FieldBattles.K_HORDE) {
			return winner == 0 ? "horde_held" : "horde_won";
		}
		return b.kind() == FieldBattles.K_REBELLION ? winner == 0 ? "rising_won" : "rising_broken" : kind + "_won";
	}
}
