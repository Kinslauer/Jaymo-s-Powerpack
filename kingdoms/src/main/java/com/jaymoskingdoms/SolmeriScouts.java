package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the Solmeri scouts say to one of the blood they find left for dead (Andy, 2026-12-25; Powers' {@code SolmereScouts} has
 * who comes, when, and the flight home). A story scene ({@link StoryScenes}) for each of the three kinds, since the city-born, the
 * island-born and the blood that stayed are three different things to find in a field: who they are, how they found you, what
 * Solmere is, as you ask, and then whether you come.
 * <p>
 * And where the scouts meet a camp (Andy's picks m1, m2 and m4, 2026-12-25):
 * <ul>
 * <li><b>Over chains</b>: once a minute, one chance in {@link #CHAINS_ONE_IN} (about one day in eight held) that the scouts come down
 * on the camp holding one of the blood in its chains ({@code SolmereScouts.overChains}). The camp fights them; they strike the
 * chains off ({@link #unchain}) and ask with a scene of its own about the chains.</li>
 * <li><b>Solmere as home</b>: on Solmere, one of the blood tells anyone of the camp they got loose of ({@link #camp}), is
 * believed, and is flown back down to it to break it themselves; the two watch from the sky till it falls ({@link #campStands}).</li>
 * <li><b>Over a raid</b>: a raid led by one of the blood comes up on the camp with one chance in {@link #RAID_ONE_IN} that two of them watch
 * it from the sky ({@link #overRaid}), and they are told how it ended ({@link #raidOver}).</li>
 * </ul>
 */
public final class SolmeriScouts {
	/** The kinds, as the scenes' files and Powers name them. */
	static final String CITY = "city", ISLES = "isles", STAYED = "stayed";
	private static final String SCENE = "solmeri_scouts_", CHAINS = "chains_";
	/** How often a player of the blood held in chains is looked at (ticks), and one in how many looks the scouts come (8 days of 20 looks). */
	static final int CHAINS_EVERY = 1200, CHAINS_ONE_IN = 8 * 20;
	/** How far about the chains the camp's people are who fight them (blocks). */
	static final double CHAINS_FOES = 36.0;
	/** One raid in this many led by one of the blood has the scouts watching. */
	static final int RAID_ONE_IN = 3;
	private static final String POWERS_SCOUTS = "com.jaymospowers.power.zfighter.solmere.SolmereScouts", POWERS_WATCH = "com.jaymospowers.power.zfighter.solmere.SolmereWatch";

	private static @Nullable Method answered, overChains, overRaid, raidOver;
	private static boolean looked;

	private SolmeriScouts() {
	}

	static void register() {
		StoryScenes.outcome("solmeri_scouts.yes", (player, playing) -> answer(player, true));
		StoryScenes.outcome("solmeri_scouts.no", (player, playing) -> answer(player, false));
		ServerTickEvents.END_SERVER_TICK.register(SolmeriScouts::tick);
	}

	/** Called by Powers (reflection): which kind of the blood {@code player} is. */
	public static String kind(Player player) {
		HeritageVariants.Variant v = HeritageVariants.of(player);
		return v == HeritageVariants.Variant.ISLANDBORN ? ISLES : v == HeritageVariants.Variant.STAYEDBLOOD ? STAYED : CITY;
	}

	/** Called by Powers (reflection): the scout whose eyes are at {@code eyes} speaks to {@code player}; false if it can't be played now. */
	public static boolean talk(ServerPlayer player, Vec3 eyes) {
		return talk(player, eyes, false);
	}

	/** Called by Powers (reflection): as {@link #talk(ServerPlayer, Vec3)}, {@code chained}: they were just struck out of a camp's chains. */
	public static boolean talk(ServerPlayer player, Vec3 eyes, boolean chained) {
		return StoryScenes.play(player, SCENE + (chained ? CHAINS : "") + kind(player), eyes);
	}

	/** Called by Powers (reflection): whether {@code player} is still in a scene. */
	public static boolean talking(ServerPlayer player) {
		return StoryScenes.playing(player);
	}

	// ---- over chains ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHAINS_EVERY != 0 || !FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			int camp = StoryHard.shackleCamp(player);
			if (camp >= 0 && player.level().dimension() == Level.OVERWORLD && player.isAlive() && !player.isSpectator() && Heritage.is(player, Heritage.Kind.SOLMERI)
				&& !StoryScenes.playing(player) && player.getRandom().nextInt(CHAINS_ONE_IN) == 0) {
				chains(player.level(), player, camp);
			}
		}
	}

	/** The scouts come down on camp {@code camp}, which holds {@code player}: whoever of it is about and awake goes for them. */
	private static void chains(ServerLevel level, ServerPlayer player, int camp) {
		List<Mob> foes = level.getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(CHAINS_FOES), m -> CampNights.ofCamp(m, camp));
		Method m = method("overChains");
		if (m == null) {
			return;
		}
		List<?> came;
		try {
			came = m.invoke(null, player, new ArrayList<LivingEntity>(foes)) instanceof List<?> l ? l : List.of();
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri scouts couldn't come for {}", player.getScoreboardName(), e);
			return;
		}
		if (came.isEmpty()) {
			return;
		}
		JaymosKingdoms.LOGGER.info("Solmeri scouts come down on camp {} for {} ({} about)", camp, player.getScoreboardName(), foes.size());
		for (Mob foe : foes) {
			if (CampNights.asleep(foe) || foe.isSleeping()) {
				continue;
			}
			Mob nearest = null;
			for (Object o : came) {
				if (o instanceof Mob scout && (nearest == null || scout.distanceToSqr(foe) < nearest.distanceToSqr(foe))) {
					nearest = scout;
				}
			}
			if (nearest != null) {
				Comrades.aim(foe, nearest);
			}
		}
	}

	/** Called by Powers (reflection): the scouts have put the camp down, and strike {@code player}'s chains off. */
	public static void unchain(ServerPlayer player) {
		StoryHard.free(player, "solmeri");
	}

	// ---- Solmere as home ------------------------------------------------------------------------------------------------------

	/**
	 * Called by Powers (reflection): the camp {@code player} got loose of and has still to tell of ({id, x, y, z}: its middle), while
	 * it stands and no raid of theirs is on it; null if none.
	 */
	public static int @Nullable [] camp(ServerPlayer player) {
		TakenHome.Taken k = TakenHome.taken(player);
		if (k == null || CampRaids.raiding(player)) {
			return null;
		}
		Faction f = Factions.get(player.level().getServer(), k.camp());
		if (f == null || f.fallen()) {
			return null;
		}
		BlockPos at = k.at();
		return new int[] {k.camp(), at.getX(), at.getY(), at.getZ()};
	}

	/** Called by Powers (reflection): whether camp {@code camp} still stands. */
	public static boolean campStands(ServerPlayer player, int camp) {
		Faction f = Factions.get(player.level().getServer(), camp);
		Camps.CampData d = Camps.data(player.level().getServer(), camp);
		return f != null && !f.fallen() && (d == null || d.clearedAt() < 0);
	}

	// ---- over a raid --------------------------------------------------------------------------------------------------------

	/** ({@link CampRaids}) {@code leader}'s raid has come up on camp {@code camp} at {@code at}: one of the blood may have two watching it. */
	static void overRaid(ServerPlayer leader, int camp, BlockPos at) {
		if (!Heritage.is(leader, Heritage.Kind.SOLMERI) || leader.getRandom().nextInt(RAID_ONE_IN) != 0) {
			return;
		}
		Method m = method("overRaid");
		try {
			if (m != null && Boolean.TRUE.equals(m.invoke(null, leader, at.getX(), at.getY(), at.getZ(), camp))) {
				JaymosKingdoms.LOGGER.info("Solmeri scouts watch {}'s raid on camp {}", leader.getScoreboardName(), camp);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri scouts couldn't watch the raid", e);
		}
	}

	/** ({@link CampRaids}) {@code leader}'s raid is over: won, broke, or neither (bought off). */
	static void raidOver(ServerPlayer leader, boolean won, boolean broke) {
		Method m = method("raidOver");
		try {
			if (m != null) {
				m.invoke(null, leader, won, broke);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri scouts couldn't be told how the raid went", e);
		}
	}

	// ---- Powers --------------------------------------------------------------------------------------------------------------

	/** Powers' {@code name} here, looked up once with the rest; null without Powers, or an older one. */
	private static @Nullable Method method(String name) {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				answered = find(POWERS_SCOUTS, "answered", ServerPlayer.class, boolean.class);
				overChains = find(POWERS_SCOUTS, "overChains", ServerPlayer.class, List.class);
				overRaid = find(POWERS_WATCH, "overRaid", ServerPlayer.class, int.class, int.class, int.class, int.class);
				raidOver = find(POWERS_WATCH, "raidOver", ServerPlayer.class, boolean.class, boolean.class);
			}
		}
		return switch (name) {
			case "answered" -> answered;
			case "overChains" -> overChains;
			case "overRaid" -> overRaid;
			case "raidOver" -> raidOver;
			default -> null;
		};
	}

	private static @Nullable Method find(String cls, String name, Class<?>... types) {
		try {
			return Class.forName(cls).getMethod(name, types);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Powers has no {}.{} ({})", cls, name, e.toString());
			return null;
		}
	}

	/** Powers is told; what the scouts left behind is what comes back. */
	private static List<Component> answer(ServerPlayer player, boolean yes) {
		Method m = method("answered");
		if (m == null) {
			return List.of();
		}
		try {
			if (m.invoke(null, player, yes) instanceof List<?> given) {
				return given.stream().filter(Component.class::isInstance).map(Component.class::cast).toList();
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri scouts couldn't be told", e);
		}
		return List.of();
	}
}
