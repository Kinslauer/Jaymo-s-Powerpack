package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterInvasions;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreCradle;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/**
 * When another world comes, and over which of ours (Andy's picks): after so many days of play ({@link Pace#wait}), beginning after
 * somebody's first trip to another planet. The Pale Moon, Rustfall, Glacia, Cinder and the Verdant World may be under it, Solmere
 * once somebody has found it, and the Overworld once somebody there has reached the Dread tier; never the Maw, nor a world that's
 * gone. Half of them fall on the Far Shore's worlds instead, once somebody's been there ({@link #shore}), and none fall anywhere while
 * the cradle's brake is held ({@code farshore.ShoreCradle}). It waits while a tyrant's siege, a Solmeri conquest or the world's ending is on.
 * Nothing is counted toward the next while one falls, but now and then a second comes over another world a few hours to a day after the
 * first ({@link #SECOND}, {@link Pace#two}), if the first is still on its way.
 */
public final class Comings {
	// ---- tuning ----
	private static final int DAY = 24000, FIRST_DAYS = 20;
	/** Give or take this part of the wait. */
	private static final int GIVE = 5;
	/** How often it's counted (ticks). */
	private static final int COUNT = 200;
	/** The Overworld is at risk from this world tier (Dread). */
	private static final int DREAD = 3;
	/** A world somebody has been to is this many times as likely. */
	private static final int KNOWN = 3;
	/** One in this many is the Wroth; of the rest, one in {@link #STRIPPED} is a world already stripped bare. */
	private static final int WROTH = 20, STRIPPED = 5;
	private static final int[] PLANETS = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.VERDANT};

	/** How long till the next (ticks somebody plays); not there until somebody has been to another planet. */
	public static final AttachmentType<Integer> DUE = AttachmentRegistry.create(JaymosPowers.id("incursion_due"), b -> b.persistent(Codec.INT));

	/** The next comes this near before it gives itself away to somebody counting the stars ({@link #signs}; ticks). */
	static final int SIGNS = 3 * DAY;
	/** Whether the next will be one that nobody sees in time, once that's been settled; not there before. */
	static final AttachmentType<Boolean> SUDDEN = AttachmentRegistry.create(JaymosPowers.id("incursion_sudden"), b -> b.persistent(Codec.BOOL));

	/** With one falling, how long till a second does (ticks somebody plays); not there when none will. */
	static final AttachmentType<Integer> SECOND = AttachmentRegistry.create(JaymosPowers.id("incursion_second"), b -> b.persistent(Codec.INT));
	/** The second comes this long after the first, and up to this much more. */
	private static final int SECOND_LEAST = DAY / 4, SECOND_MORE = DAY * 3 / 4;

	/** One offering between natural falls, shared by every temple and kept across restarts. */
	private static final AttachmentType<Boolean> OFFERED = AttachmentRegistry.create(JaymosPowers.id("incursion_offered"), b -> b.persistent(Codec.BOOL));

	private Comings() {
	}

	/**
	 * A temple victory brings the next fall forward, with its full warning and no second world. {@code ended} once the last incursion is
	 * over ({@link LastIncursion}): nothing falls for it any more, and nothing is taken, but a patron can be fought and killed all the same.
	 */
	public static String offering(MinecraftServer server, String cause) {
		if (LastIncursion.over(server)) {
			return "ended";
		}
		if (Incursion.falling(server) || ShoreCradle.stayed(server) || !quiet(server)) {
			return "busy";
		}
		ServerLevel home = server.overworld();
		if (home.getAttachedOrElse(OFFERED, false)) {
			return "spent";
		}
		if (!home.hasAttached(DUE) && !travelled(server)) {
			return "travel";
		}
		if ("challenge".equals(cause)) {
			return "ready";
		}
		RandomSource random = home.getRandom();
		if ("hunt".equals(cause)) {
			if (!home.hasAttached(DUE)) {
				home.setAttached(DUE, FIRST_DAYS * DAY);
			}
			// (one cap for all that brings it nearer: a patron's hunts and the big powers' footprints)
			return Footprint.hasten(server, DAY) > 0 ? "nearer" : "spent";
		}
		int target = comes(server, random);
		if (target == Incursion.NONE) {
			return "busy";
		}
		if ("stamp".equals(cause)) {
			Incursion.unwarned(server, target);
		}
		home.setAttached(OFFERED, true);
		home.removeAttached(SECOND);
		home.removeAttached(SUDDEN);
		home.setAttached(DUE, days(random, Pace.wait(server)));
		Footprint.reset(server);
		return "called";
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % COUNT != 0 || ShoreCradle.stayed(server) || LastIncursion.over(server) || server.getPlayerList().getPlayers().isEmpty()) {
			return;
		}
		ServerLevel home = server.overworld();
		RandomSource random = home.getRandom();
		if (Incursion.falling(server)) {
			second(server, random);
			return;
		}
		// (the first ended before it came: it doesn't)
		home.removeAttached(SECOND);
		Integer due = home.getAttached(DUE);
		if (due == null) {
			if (travelled(server)) {
				home.setAttached(DUE, days(random, FIRST_DAYS));
			}
			return;
		}
		if (due > COUNT) {
			home.setAttached(DUE, due - COUNT);
			return;
		}
		// (it waits its turn: never over a siege, a conquest or the world's ending)
		if (!quiet(server)) {
			return;
		}
		home.setAttached(DUE, days(random, Pace.wait(server)));
		Footprint.reset(server);
		Boolean settled = home.removeAttached(SUDDEN);
		boolean sudden = settled != null ? settled : Pace.sudden(server, random);
		int target = comes(server, random);
		if (target != Incursion.NONE) {
			home.removeAttached(OFFERED);
			if (sudden) {
				Incursion.unwarned(server, target);
			}
			if (!LastIncursion.active(server) && Pace.two(server, random)) {
				home.setAttached(SECOND, SECOND_LEAST + random.nextInt(SECOND_MORE));
			}
		}
	}

	/**
	 * Whether the next is near enough that somebody who counts the stars can tell ({@link #SIGNS}): two lights drawing together. Not for one that
	 * nobody is to see in time ({@link Pace#sudden}), which is settled here, so what's told beforehand and what comes agree; nor while anything
	 * holds the next one off.
	 */
	static boolean signs(MinecraftServer server) {
		ServerLevel home = server.overworld();
		Integer due = home.getAttached(DUE);
		if (due == null || due > SIGNS || Incursion.falling(server) || ShoreCradle.stayed(server) || LastIncursion.over(server) || !quiet(server)) {
			return false;
		}
		Boolean sudden = home.getAttached(SUDDEN);
		if (sudden == null) {
			sudden = Pace.sudden(server, home.getRandom());
			home.setAttached(SUDDEN, sudden);
		}
		return !sudden;
	}

	/** With one falling: on toward the second, if there's to be one. */
	static void second(MinecraftServer server, RandomSource random) {
		ServerLevel home = server.overworld();
		if (LastIncursion.active(server)) {
			home.removeAttached(SECOND);
			return;
		}
		Integer in = home.getAttached(SECOND);
		if (in == null) {
			return;
		}
		if (in > COUNT) {
			home.setAttached(SECOND, in - COUNT);
		} else if (quiet(server)) {
			home.removeAttached(SECOND);
			comes(server, random);
		}
	}

	/** One comes, over one of those it may that nothing falls on yet. Returns which, or {@link Incursion#NONE}. */
	private static int comes(MinecraftServer server, RandomSource random) {
		return comes(server, random, worlds(server), shore(server));
	}

	/** As {@link #comes(MinecraftServer, RandomSource)}, over one of {@code worlds} or of {@code shore}'s. */
	static int comes(MinecraftServer server, RandomSource random, List<Integer> worlds, List<Integer> shore) {
		// (the last one comes alone: it waits for what's falling now, and nothing else takes its place over the Overworld meanwhile)
		boolean last = LastIncursion.due(server);
		if (last && Incursion.falling(server)) {
			worlds.removeIf(w -> w == SpaceFlight.HOME);
		}
		worlds.removeIf(w -> Incursion.state(server, w).on());
		shore.removeIf(w -> Incursion.state(server, w).on());
		// (one clock for both, and half of them out there once somebody's been)
		if (!shore.isEmpty() && (worlds.isEmpty() || random.nextBoolean())) {
			worlds = shore;
		}
		if (worlds.isEmpty()) {
			return Incursion.NONE;
		}
		int target = worlds.get(random.nextInt(worlds.size()));
		if (last && target == SpaceFlight.HOME) {
			if (!Incursion.begin(server, target, Incursion.Kind.LIVING)) {
				return Incursion.NONE;
			}
			LastIncursion.begin(server);
			Pace.came(server);
			return target;
		}
		// (there's only the one Wroth)
		boolean wroth = random.nextInt(WROTH) == 0 && worlds != shore && Incursion.all(server).stream().noneMatch(s -> s.what() == Incursion.Kind.WROTH);
		Incursion.Kind kind = wroth ? Incursion.Kind.WROTH : random.nextInt(STRIPPED) == 0 ? Incursion.Kind.STRIPPED
			: random.nextBoolean() ? Incursion.Kind.LIVING : Incursion.Kind.DEAD;
		if (!Incursion.begin(server, target, kind)) {
			return Incursion.NONE;
		}
		Pace.came(server);
		return target;
	}

	private static int days(RandomSource random, int about) {
		int give = about / GIVE;
		return (about + random.nextInt(give * 2 + 1) - give) * DAY;
	}

	private static boolean travelled(MinecraftServer server) {
		for (int world : PLANETS) {
			if (been(server, world)) {
				return true;
			}
		}
		return server.getPlayerList().getPlayers().stream().anyMatch(FarShore::been);
	}

	/** Whether anyone has set down there (its landing ground is there). */
	private static boolean been(MinecraftServer server, int world) {
		ServerLevel level = Incursion.level(server, world);
		return level != null && level.hasAttached(ZFighterSpace.PAD);
	}

	/** Whether nothing else is on that they'd come over: a siege, a conquest, the world's ending, the Parthenon with hold of a world ({@code parthenon.Parthenon}), or the black over ours ({@code web.BlackShell}). */
	public static boolean quiet(MinecraftServer server) {
		return !ZFighterInvasions.about(server) && !Parthenon.holding(server) && !com.jaymospowers.power.web.BlackShell.here(server)
			&& !(KingdomsCompat.call("StarMuster", "trouble", new Class<?>[] {MinecraftServer.class}, false, server) instanceof Boolean trouble && trouble);
	}

	/**
	 * The Far Shore's worlds one may fall on: none till somebody has been out there, or once the way there has shut; Halfday the likeliest,
	 * since there are people on it to notice; and the Works, which lets them go, only when it's the last one left.
	 */
	static List<Integer> shore(MinecraftServer server) {
		if (!FarShore.open() || server.getPlayerList().getPlayers().stream().noneMatch(FarShore::been)) {
			return new ArrayList<>();
		}
		List<Integer> worlds = new ArrayList<>();
		for (ShoreWorld world : ShoreWorld.values()) {
			if (world != ShoreWorld.WORKS && Incursion.level(server, world.dest()) != null && !LostWorlds.is(server, world.dest())) {
				for (int i = 0; i < (world == ShoreWorld.HALFDAY ? KNOWN : 1); i++) {
					worlds.add(world.dest());
				}
			}
		}
		if (worlds.isEmpty() && Incursion.level(server, ShoreWorld.WORKS.dest()) != null && !LostWorlds.is(server, ShoreWorld.WORKS.dest())) {
			worlds.add(ShoreWorld.WORKS.dest());
		}
		return worlds;
	}

	/** Whether one may fall on the Spared again: only once somebody's been there and its war is over, so nobody's story there is cut short by it. */
	private static boolean spared(MinecraftServer server) {
		return Incursion.level(server, ZFighterSpace.SPARED) != null && !LostWorlds.is(server, ZFighterSpace.SPARED)
			&& server.getPlayerList().getPlayers().stream().anyMatch(com.jaymospowers.power.zfighter.others.OtherSun.SPARED::been)
			&& KingdomsCompat.call("spared.SparedEnd", "settled", new Class<?>[] {MinecraftServer.class}, false, server) instanceof Boolean settled && settled;
	}

	/** The worlds one may fall on, the likelier ones more than once. */
	static List<Integer> worlds(MinecraftServer server) {
		List<Integer> worlds = new ArrayList<>();
		for (int world : PLANETS) {
			if (Incursion.level(server, world) != null && !LostWorlds.is(server, world)) {
				for (int i = 0; i < (been(server, world) ? KNOWN : 1); i++) {
					worlds.add(world);
				}
			}
		}
		boolean dread = false, solmere = false;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			dread |= ZFighterKingdoms.worldTier(player) >= DREAD;
			solmere |= player.getAttachedOrElse(Solmere.CHARTED, false);
		}
		if (solmere && !LostWorlds.is(server, ZFighterSpace.SOLMERE)) {
			worlds.add(ZFighterSpace.SOLMERE);
		}
		if (spared(server)) {
			worlds.add(ZFighterSpace.SPARED);
		}
		// (the joined land is what a loss there leaves, and can't be struck again)
		if (dread && !com.jaymospowers.power.zfighter.pangaea.Pangaea.joined()) {
			worlds.add(SpaceFlight.HOME);
		}
		return worlds;
	}
}
