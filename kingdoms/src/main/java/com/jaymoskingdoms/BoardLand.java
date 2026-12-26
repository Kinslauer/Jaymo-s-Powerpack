package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Calamities;
import com.jaymoskingdoms.disasters.Calamity;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The land and the board (Andy's A-Life picks c2-c4, 2026-12-18, after STALKER's emissions that send every squad running
 * for cover, its offline faction fights that shift relations, and its campfires that anyone may share).
 * <ul>
 * <li><b>Shelter</b> (c2): a great storm (thunder, or a blizzard, a sandstorm or hail over them), a blood moon by night or
 * a quake over them sends every band of people on the road to the nearest roof (a town, an inn, a tavern; bandits to
 * their camp or a ruin), as dusk does ({@link Bands#choose}, and here those already on their way). Whoever's still out
 * in it ({@link #SHELTER_NEAR} from any roof) may lose one of theirs each {@link #LOSS_EVERY} ticks: left down where they
 * fell (a pack animal dead), found as any fight's leavings ({@link Aftermaths}), and that's word ({@code caught_storm},
 * {@code caught_blood_moon}, {@code caught_quake}).</li>
 * <li><b>Border clashes</b> (c3): the patrols of two rival realms (not at war) come to blows {@link #RIVAL_CLASH} of the
 * times they meet; each such fight adds {@link #CLASH_TENSION} to the tension between their realms ({@link GreatWars},
 * war at 80). Two or more realms' people who fight bandits side by side (on the road together, {@link Board#COMPANY})
 * ease it between each pair of them by {@link #TOGETHER_EASE}.</li>
 * <li><b>Contested spots</b> (c4): a well, a crossroads or a shrine ({@link #SPOT_NEAR} of where they meet): bands of
 * different sides stop there together and mostly share the fire (and hunters sell their game: {@link Meetings}), but
 * {@link #QUARREL_CHANCE} of the time (of rival realms', {@link #QUARREL_RIVALS}) a patrol or adventurers fall out with
 * the others over it ({@link #QUARREL}: word, and a little tension between realms).</li>
 * </ul>
 * Cost: bands looked over every {@link #SHELTER_EVERY} ticks and the board every {@link #LOSS_EVERY}, only while there's
 * weather, a blood moon or a quake.
 */
final class BoardLand {
	/** Word of a fight over a contested spot. */
	static final String QUARREL = "spot_quarrel";
	/** A spot is contested by those meeting this near it (blocks). */
	static final double SPOT_NEAR = 24.0;
	/** The chance bands of different sides fall out at a spot, and if their realms are rivals. */
	static final float QUARREL_CHANCE = 0.1F, QUARREL_RIVALS = 0.3F;
	/** The chance rival realms' patrols come to blows when they meet. */
	static final float RIVAL_CLASH = 0.25F;
	/** Tension (of 100) a border clash adds between two realms, a quarrel at a spot; and what fighting bandits together eases. */
	static final float CLASH_TENSION = 5.0F, QUARREL_TENSION = 2.0F, TOGETHER_EASE = 4.0F;
	/** Bands on the road are turned for shelter this often (ticks); those out in it may lose one this often (ticks). */
	static final int SHELTER_EVERY = 300, LOSS_EVERY = 600;
	/** The chance one out in it loses one of theirs (each {@link #LOSS_EVERY}): a storm or a blood moon, a quake. */
	static final float LOSS = 0.06F, LOSS_QUAKE = 0.15F;
	/** Within this of a roof is sheltered (blocks). */
	static final double SHELTER_NEAR = 32.0;
	/** A blizzard, sandstorm or hail this thick over a spot is a great storm there. */
	static final float STORM_COVER = 0.3F;

	private BoardLand() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BoardLand::tick);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % SHELTER_EVERY != 11) {
			return;
		}
		ServerLevel level = Factions.level(server);
		shelter(level);
		if (t % LOSS_EVERY == 11) {
			caught(level);
		}
	}

	// ---- shelter (c2) ----------------------------------------------------------------------------------------------------

	/** What's sending people under a roof at {@code at} just now: {@code storm}, {@code blood_moon}, {@code quake}; or null. */
	static @Nullable String hazard(ServerLevel level, BlockPos at) {
		double x = at.getX() + 0.5, z = at.getZ() + 0.5;
		if (Calamities.cover(level, Calamity.QUAKE, x, z) > 0.0F) {
			return "quake";
		}
		if (level.isThundering() || Calamities.cover(level, Calamity.BLIZZARD, x, z) >= STORM_COVER
			|| Calamities.cover(level, Calamity.SANDSTORM, x, z) >= STORM_COVER || Calamities.cover(level, Calamity.HAIL, x, z) >= STORM_COVER) {
			return "storm";
		}
		if (Bands.night(level) && Moons.blood(level.getServer())) {
			return "blood_moon";
		}
		return null;
	}

	/** Whether {@code u} is under a roof, or near enough one: a town, an inn, a tavern; a camp for its own. */
	private static boolean sheltered(MinecraftServer server, Board.Unseen u) {
		boolean camp = u.side().startsWith("camp:");
		return BoardPlaces.nearest(server, u.at(), SHELTER_NEAR, p -> p.kind().shelter() || camp && p.kind() == BoardPlaces.Kind.CAMP) != null;
	}

	/** Bands of people on the road with a hazard over them turn for the nearest roof. */
	private static void shelter(ServerLevel level) {
		MinecraftServer server = level.getServer();
		for (Bands.Band b : List.copyOf(Bands.bands(server).values())) {
			Bands.BandKind kind = b.kindOf();
			if (kind == null || kind == Bands.BandKind.MONSTERS || b.phase() != Bands.TRAVEL || !b.out() || hazard(level, b.at()) == null) {
				continue;
			}
			BoardPlaces.Place going = b.goalKey().isEmpty() ? null : BoardPlaces.get(server, b.goalKey());
			if (going != null && (going.kind().shelter() || going.key().equals(b.homeKey())
				|| kind == Bands.BandKind.BANDITS && (going.kind() == BoardPlaces.Kind.CAMP || going.kind() == BoardPlaces.Kind.RUIN))) {
				continue;
			}
			BoardPlaces.Place roof = Bands.nightPlace(server, b, kind);
			if (roof != null && !roof.key().equals(b.goalKey())) {
				Bands.put(server, b.going(roof.pos(), roof.key(), Bands.TRAVEL, 0L));
			}
		}
	}

	/** Whoever's out on the road in a hazard, unsheltered, may lose one of theirs: left where they fell, and word of it. */
	private static void caught(ServerLevel level) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		for (Board.Unseen u : Board.unseen()) {
			if (!(u.by() instanceof Board.Fights f)) {
				continue;
			}
			Meetings.Role role = Meetings.role(server, u);
			String what = role == null || role == Meetings.Role.MONSTER ? null : hazard(level, u.at());
			if (what == null || random.nextFloat() >= (what.equals("quake") ? LOSS_QUAKE : LOSS) || sheltered(server, u)) {
				continue;
			}
			try {
				List<Board.Fighter> people = f.fighters(level, u.id());
				if (people.isEmpty()) {
					continue;
				}
				// (the word's told of them before they're one fewer: what they are, where they're from)
				String who = RoadWord.kindOf(server, u, "");
				String from = RoadWord.from(server, u.side());
				List<Aftermaths.Lost> lost = new ArrayList<>();
				List<ItemStack> goods = new ArrayList<>();
				boolean cart = false;
				for (Board.Fallen one : f.fall(level, u.id(), List.of(random.nextInt(people.size())))) {
					// (people go down, never die of it; a pack animal does)
					lost.add(new Aftermaths.Lost(one.kind(), one.home(), one.body(),
						(Meetings.person(one.kind()) ? Meetings.Fate.DOWNED : Meetings.Fate.KILLED).name(), false));
					goods.addAll(one.goods());
					cart |= one.kind().equals("carter");
				}
				if (lost.isEmpty()) {
					continue;
				}
				String word = RoadWord.word(level, "caught_" + what, who, from, "", "", u.at(), lost.size());
				Aftermaths.leave(level, u.at(), lost, goods, cart, "", "", now, word);
				JaymosKingdoms.LOGGER.debug("[board] {} {} caught out in a {} near {} {}", u.by().kind(), u.id(), what, u.at().getX(), u.at().getZ());
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("[board] a {} caught out in the weather went wrong", u.by().kind(), e);
			}
		}
	}

	// ---- border clashes (c3) ---------------------------------------------------------------------------------------------

	/** (From {@link Meetings#hostile}) whether the patrols of realms {@code a} and {@code b}, rivals short of war, come to blows. */
	static boolean rivalsClash(ServerLevel level, int a, int b) {
		return a >= 0 && b >= 0 && rivals(level.getServer(), a, b) && level.getRandom().nextFloat() < RIVAL_CLASH;
	}

	/** Whether the realms at the head of {@code a}'s and {@code b}'s sides are rivals. */
	private static boolean rivals(MinecraftServer server, int a, int b) {
		Faction fa = Factions.get(server, a), fb = Factions.get(server, b);
		if (fa == null || fb == null) {
			return false;
		}
		Faction ta = Wars.top(server, fa), tb = Wars.top(server, fb);
		return ta.id() != tb.id() && Relations.between(server, ta.id(), tb.id()) == Relation.RIVAL;
	}

	/**
	 * (From {@link Meetings}) a fight on the road, {@code what}, between sides {@code a} (records' sides) and {@code b}:
	 * patrols' and quarrels' fights sour their realms, a fight against bandits warms the realms that fought side by side.
	 */
	static void fought(ServerLevel level, String what, List<String> a, Meetings.Role ra, List<String> b, Meetings.Role rb) {
		MinecraftServer server = level.getServer();
		if (what.equals("border_clash") || what.equals(QUARREL)) {
			float add = what.equals(QUARREL) ? QUARREL_TENSION : CLASH_TENSION;
			for (int x : realms(server, a)) {
				for (int y : realms(server, b)) {
					if (x != y) {
						// (the two Blossom clans' patrols fight whenever they meet: each clash counts for less)
						float sours = ClanPatrols.foes(server, x, y) ? Math.min(add, ClanPatrols.CLASH_TENSION) : add;
						GreatWars.setTension(server, x, y, GreatWars.tension(server, x, y) + sours);
					}
				}
			}
			return;
		}
		if (ra == Meetings.Role.CAMP || rb == Meetings.Role.CAMP) {
			List<Integer> together = new ArrayList<>(realms(server, ra == Meetings.Role.CAMP ? b : a));
			for (int i = 0; i < together.size(); i++) {
				for (int j = i + 1; j < together.size(); j++) {
					int x = together.get(i), y = together.get(j);
					GreatWars.setTension(server, x, y, GreatWars.tension(server, x, y) - TOGETHER_EASE);
				}
			}
		}
	}

	/** The realms (at the head of their sides) of these records' sides, each once. */
	private static Set<Integer> realms(MinecraftServer server, List<String> sides) {
		Set<Integer> out = new LinkedHashSet<>();
		for (String side : sides) {
			if (!side.startsWith("f:")) {
				continue;
			}
			Faction f = Factions.get(server, Meetings.home(side));
			if (f != null && !f.fallen()) {
				Faction top = Wars.top(server, f);
				if (top.type().isRealm()) {
					out.add(top.id());
				}
			}
		}
		return out;
	}

	// ---- contested spots (c4) --------------------------------------------------------------------------------------------

	/** The well, crossroads or shrine near {@code at} that those meeting there share, or null. */
	static BoardPlaces.@Nullable Place contested(MinecraftServer server, BlockPos at) {
		return BoardPlaces.nearest(server, at, SPOT_NEAR, p -> p.kind() == BoardPlaces.Kind.WELL || p.kind() == BoardPlaces.Kind.CROSSROADS
			|| p.kind() == BoardPlaces.Kind.SHRINE);
	}

	/** Whether two bands of different sides met at a contested spot fall out over it: a patrol or adventurers among them. */
	static boolean quarrel(ServerLevel level, Board.Unseen a, Meetings.Role ra, Board.Unseen b, Meetings.Role rb) {
		if (!a.by().kind().equals("band") || !b.by().kind().equals("band") || a.side().equals(b.side()) || !people(ra) || !people(rb)
			|| ra != Meetings.Role.PATROL && ra != Meetings.Role.ADVENTURER && rb != Meetings.Role.PATROL && rb != Meetings.Role.ADVENTURER) {
			return false;
		}
		MinecraftServer server = level.getServer();
		int ha = Meetings.home(a.side()), hb = Meetings.home(b.side());
		Faction fa = ha >= 0 ? Factions.get(server, ha) : null, fb = hb >= 0 ? Factions.get(server, hb) : null;
		if (fa != null && fb != null && Wars.top(server, fa).id() == Wars.top(server, fb).id()) {
			// (one realm's own don't fall out over a well)
			return false;
		}
		if (fa != null && fb != null && Relations.between(server, Wars.top(server, fa).id(), Wars.top(server, fb).id()) == Relation.ALLIED) {
			return false;
		}
		boolean rivals = ha >= 0 && hb >= 0 && rivals(server, ha, hb);
		return level.getRandom().nextFloat() < (rivals ? QUARREL_RIVALS : QUARREL_CHANCE);
	}

	private static boolean people(Meetings.Role r) {
		return r == Meetings.Role.PATROL || r == Meetings.Role.ADVENTURER || r == Meetings.Role.TRAVELLER;
	}
}
