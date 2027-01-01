package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/**
 * What can be made out of the falling worlds from home, by somebody who sits up and watches (Andy's Sky-watchers picks,
 * 2026-12-30; {@code docs/Sky-Watchers-Plan.md}): which are falling and how long each has left, whether two lights are drawing together
 * before the next, the star that hums, and which way the far galaxies lie. The star-readers ask it here; Jaymo's Kingdoms' hermits,
 * stargazers and observatories ask it by name ({@code SkyWord}), so everything it needs is public and of plain types.
 */
public final class SkyWatch {
	/** The ones that can be seen as smudges from home, in the order they're told of. */
	private static final List<Galaxy> SMUDGES = List.of(Galaxy.CORVID, Galaxy.TESSALY, Galaxy.CROWN);
	/** The worlds whose names on the star map begin with a capital The, or want one, said in the middle of a sentence. */
	private static final Set<String> SAID = Set.of("moon", "maw", "verdant", "hush", "wroth", "spared", "works");
	/** How far up or down (of a unit) counts as up or down. */
	private static final double LEVEL = 0.3;

	private SkyWatch() {
	}

	/** Whether world {@code world} can be seen from home, with whatever falls on it: ours, and those round our sun; not the Far Shore's, nor another Overworld by a sun of its own. */
	public static boolean ours(int world) {
		return !ShoreWorld.is(world) && OtherSun.of(world) == null;
	}

	/** Every falling world there is to be seen from home ({@link #ours}), the soonest first: {the world it falls on (-1 the Overworld), what it is ({@link Incursion.Kind}), 1 seen, 2 closing in or 3 the last day, how long it has left (ticks of play)}. */
	public static int[][] falls(MinecraftServer server) {
		return Incursion.all(server).stream().filter(s -> ours(s.target())).sorted(java.util.Comparator.comparingDouble(Incursion.State::gap))
			.map(s -> new int[] {s.target(), s.kind(), stage(s), left(s)}).toArray(int[][]::new);
	}

	/** The last of them to end, wherever they fell, the oldest first: {the world it fell on, what it was ({@link Incursion.Kind}), how it ended (1 pushed away, 2 broken, 3 it landed), when (game time)}. */
	public static long[][] ended(MinecraftServer server) {
		return Aftermath.ended(server).stream().map(l -> new long[] {l.target(), l.kind(), l.how(), l.at()}).toArray(long[][]::new);
	}

	/** 1 seen, 2 closing in, 3 the last day. */
	static int stage(Incursion.State state) {
		return state.near() >= Upfall.Stage.FOLK.from() ? 3 : state.closing() ? 2 : 1;
	}

	/** How long {@code state}'s has left (ticks of play). */
	static int left(Incursion.State state) {
		return (int) (state.gap() / Incursion.PACE);
	}

	/** Whether the next one gives itself away already, to somebody counting ({@link Comings#signs}). */
	public static boolean signs(MinecraftServer server) {
		return Comings.signs(server);
	}

	/** Whether the next one is on its way at all: not before somebody has been to another planet, nor once the last has come. */
	public static boolean counting(MinecraftServer server) {
		return server.overworld().hasAttached(Comings.DUE) && !LastIncursion.over(server);
	}

	/** {the world the humming star has hold of, which day of it}; empty while it has none. */
	public static int[] star(MinecraftServer server) {
		Parthenon.Star star = Parthenon.at(server);
		return star.holds() ? new int[] {star.world(), star.day()} : new int[0];
	}

	/** The name of world {@code world} (-1 the Overworld) as it's said in the middle of a sentence. */
	public static Component name(int world) {
		String key = world >= 0 && world < ZFighterSpace.DESTS.length ? ZFighterSpace.DESTS[world].key() : "home";
		return Component.translatable("space.jaymospowers." + (world == SpaceFlight.HOME || SAID.contains(key) ? "said." : "dest.") + key);
	}

	/** Which way each of the smudges lies out of our own galaxy: {a compass point (0 north, 1 north-east ... 7 north-west), -1 down, 0 level or 1 up}. */
	public static int[][] smudges() {
		return SMUDGES.stream().map(g -> {
			Vec3 way = Galaxy.OURS.way(g);
			double bearing = Math.toDegrees(Math.atan2(way.x, -way.z));
			return new int[] {Math.floorMod(Math.round(bearing / 45.0), 8), way.y > LEVEL ? 1 : way.y < -LEVEL ? -1 : 0};
		}).toArray(int[][]::new);
	}
}
