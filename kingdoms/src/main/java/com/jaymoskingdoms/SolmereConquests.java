package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.sailing.Ship;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Solmeri come to conquer (Andy's picks, 2026-12-24). They are no kingdom of the map: here is only what they hold, and
 * what they mean to. Powers' {@code SolmereCampaign} has their bodies and their talk, and asks here whom each fights and where
 * they go.
 * <ul>
 * <li><b>When</b>: {@link #FIRST} after anyone first reaches the Dread tier, then every {@link #EVERY} (twice that, and three of
 * them instead of six, once the letter was read aloud on Solmere). By this world's own days, slept through or not.</li>
 * <li><b>Over whom</b> ({@link #pick}): the strongest kingdom they don't hold; after someone freed one, whichever that player rules
 * or is best liked in. One they were driven from, or that was freed, is let be for {@link #SPARED}.</li>
 * <li><b>The ship</b> ({@link SolmereRaidShip}) hangs over it for {@link #HANGS}, all of them aboard, and can be boarded. Then they
 * come down: guards fight and mostly fall senseless, and it is over when the ruler kneels, or their warrior is beaten. A player
 * who rules it is asked to kneel; killed or away, their council does it for them. With no player near it always falls.</li>
 * <li><b>Held</b> ({@link Hold}): the warrior has the throne, two stand at the doors, four mind the ship, and a third of all it makes
 * is theirs. It fights no wars and makes no treaties. Beat the one on the throne and they are gone.</li>
 * <li><b>Whoever holds the throne on Solmere</b>: no more ships come, and the kingdoms are theirs to keep or free.</li>
 * </ul>
 * One look a second, over the one or few realms concerned; bodies and ship are only in the world with a player near.
 */
public final class SolmereConquests {
	// ---- tuning ----
	static final long DAY = 24000L;
	/** After the first at Dread; between ships; how long one hangs; how long a realm is let be; how long before a ship its mark is chosen. */
	static final long FIRST = 10 * DAY, EVERY = 40 * DAY, HANGS = 3 * DAY, SPARED = 80 * DAY, AHEAD = 2 * DAY;
	/** The last of the days before she comes, their ship is on her way through deep space (Powers' {@code SpaceTraffic}), where she can be met. */
	static final long CROSSES = DAY;
	/** How many come down, and how many do once the letter was read aloud; how many hold a kingdom, ship and all. */
	static final int PARTY = 6, SMALL_PARTY = 3, GARRISON = 7;
	/** Share of what a held realm makes that is theirs: one part in this many. */
	static final int TRIBUTE_PART = 3;
	/** Stacks of it kept at most (the oldest go home with whoever fetches it). */
	static final int TRIBUTE_MOST = 54;
	/** Bodies and ship are put out with a player this near the seat, and away again beyond the other. */
	static final double NEAR = 144.0, FAR = 176.0;
	/** This long near (looks) before a ship is put out: one asleep in the chunks may only be waking. */
	static final int SETTLES = 4;
	/** On coming down: the fewest and most ticks before the ruler kneels, and how long a player keeps it from ending by striking their warrior. */
	static final int LEAST = 20 * 30, LONG = 20 * 150, KEPT_UP = 20 * 20, MOST = 20 * 600;
	/** A player who rules is waited on this long for an answer. */
	static final int ANSWERS = 20 * 60;
	/** They remember being struck this long, look for guards and strikers this far off, and the warrior takes a ruler within this. */
	static final int ANGRY = 20 * 30;
	static final double GUARDS = 48.0, STRIKERS = 48.0, KNEELS_AT = 5.0;
	/** Still by their ship this long (ticks) after they came down, her side has caught them. */
	static final int CAUGHT = 20 * 8;
	/** This near the one on the throne with a weapon in hand is a challenge. */
	static final double CHALLENGE = 8.0;
	/** This near the throne, the one who has it sits down on it. */
	static final double TAKES = 6.0;
	/** Off the ship, back at their place aboard within this. */
	static final double AT_POST = 12.0;
	/** The people look up, and one in reach of a player mutters about it, one look in this many. */
	static final int MUTTERS = 25;
	static final double HEARD = 12.0;
	static final int REP_FREED = 60, REP_SAVED = 40;
	/** How near one of their own blood is spoken to, ways to say it, what the town makes of the answer, and a share of the spoils (gold ingots). */
	static final double KIN_NEAR = 14.0;
	static final int KIN_LINES = 2, REP_WITH = 60, REP_AGAINST = 15, KIN_SHARE = 12;

	/** What a raid is at: a mark chosen, not there yet; hanging over it; come down. */
	static final int CHOSEN = 0, HANG = 1, FIGHT = 2;

	/** The one realm they mean to take: until when its phase lasts (by {@link State#clock}), which of them have died, whether word was brought ahead, whether their ship is lost. */
	static final class Raid {
		static final Codec<Raid> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(r -> r.realm),
			Codec.INT.fieldOf("phase").forGetter(r -> r.phase),
			Codec.LONG.fieldOf("until").forGetter(r -> r.until),
			Codec.INT.listOf().optionalFieldOf("dead", List.of()).forGetter(r -> List.copyOf(r.dead)),
			Codec.BOOL.optionalFieldOf("warned", false).forGetter(r -> r.warned),
			Codec.BOOL.optionalFieldOf("no_ship", false).forGetter(r -> r.noShip)).apply(i, Raid::new));

		final int realm;
		int phase;
		long until;
		final Set<Integer> dead;
		boolean warned, noShip;

		Raid(int realm, int phase, long until, List<Integer> dead, boolean warned, boolean noShip) {
			this.realm = realm;
			this.phase = phase;
			this.until = until;
			this.dead = new HashSet<>(dead);
			this.warned = warned;
			this.noShip = noShip;
		}
	}

	/** A realm they hold: since when, whether the holder of their throne chose to keep it, what it has paid that nobody fetched, their dead, whether the ship is lost. */
	static final class Hold {
		static final Codec<Hold> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("since").forGetter(h -> h.since),
			Codec.BOOL.optionalFieldOf("kept", false).forGetter(h -> h.kept),
			ItemStack.CODEC.listOf().optionalFieldOf("tribute", List.of()).forGetter(h -> h.tribute),
			Codec.INT.listOf().optionalFieldOf("dead", List.of()).forGetter(h -> List.copyOf(h.dead)),
			Codec.BOOL.optionalFieldOf("no_ship", false).forGetter(h -> h.noShip)).apply(i, Hold::new));

		final long since;
		boolean kept, noShip;
		final List<ItemStack> tribute;
		final Set<Integer> dead;

		Hold(long since, boolean kept, List<ItemStack> tribute, List<Integer> dead, boolean noShip) {
			this.since = since;
			this.kept = kept;
			this.tribute = new ArrayList<>(tribute);
			this.dead = new HashSet<>(dead);
			this.noShip = noShip;
		}

		void pay(ItemStack stack) {
			for (ItemStack there : this.tribute) {
				if (stack.isEmpty()) {
					return;
				}
				if (ItemStack.isSameItemSameComponents(there, stack)) {
					int n = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
					there.grow(n);
					stack.shrink(n);
				}
			}
			if (!stack.isEmpty()) {
				this.tribute.add(stack);
			}
			while (this.tribute.size() > TRIBUTE_MOST) {
				this.tribute.removeFirst();
			}
		}
	}

	/** On the Overworld: their days counted, when the next ship is due (-1: nobody has reached Dread), and everything they hold or mean to. */
	static final class State {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("clock").forGetter(s -> s.clock),
			Codec.LONG.fieldOf("next").forGetter(s -> s.next),
			Raid.CODEC.optionalFieldOf("raid").forGetter(s -> Optional.ofNullable(s.raid)),
			Codec.unboundedMap(Codec.STRING, Hold.CODEC).fieldOf("holds").forGetter(s -> keyed(s.holds)),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).fieldOf("spared").forGetter(s -> keyed(s.spared)),
			UUIDUtil.CODEC.optionalFieldOf("freer").forGetter(s -> Optional.ofNullable(s.freer)),
			Codec.BOOL.optionalFieldOf("obey", false).forGetter(s -> s.obey)).apply(i, State::new));

		long clock, next;
		@Nullable Raid raid;
		final Map<Integer, Hold> holds = new HashMap<>();
		final Map<Integer, Long> spared = new HashMap<>();
		/** Who last freed a kingdom of them: the next ship is for one that player cares about. */
		@Nullable UUID freer;
		/** Whether a player held their throne when last looked. */
		boolean obey;

		State(long clock, long next, Optional<Raid> raid, Map<String, Hold> holds, Map<String, Long> spared, Optional<UUID> freer, boolean obey) {
			this.clock = clock;
			this.next = next;
			this.raid = raid.orElse(null);
			holds.forEach((id, h) -> this.holds.put(Integer.parseInt(id), h));
			spared.forEach((id, at) -> this.spared.put(Integer.parseInt(id), at));
			this.freer = freer.orElse(null);
			this.obey = obey;
		}

		private static <T> Map<String, T> keyed(Map<Integer, T> map) {
			Map<String, T> out = new HashMap<>();
			map.forEach((id, v) -> out.put(Integer.toString(id), v));
			return out;
		}
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("solmere_conquests"), builder -> builder.persistent(State.CODEC));

	/** One of them in the world: which realm's, and their place among them ({@code 0} leads, or has the throne). */
	private static final class Soldier {
		final PathfinderMob mob;
		final int realm;
		int index;
		@Nullable LivingEntity foe;
		@Nullable Vec3 goal;
		/** Which side of their ship they went down by (null until they set out), and whether they are clear of her. */
		@Nullable Boolean port;
		boolean clear;

		Soldier(PathfinderMob mob, int realm, int index) {
			this.mob = mob;
			this.realm = realm;
			this.index = index;
		}
	}

	/** What goes on at one realm with players about; forgotten when they go. */
	private static final class Scene {
		final Map<Integer, Soldier> soldiers = new HashMap<>();
		/** Players who struck one of them, and when. */
		final Map<UUID, Long> angry = new HashMap<>();
		@Nullable Ship ship;
		int looks;
		/** Of the fight: when they came down; when a player last struck their warrior; when the player who rules was asked, and whether they said no. */
		long downAt = -1L, struckAt = Long.MIN_VALUE / 2, askedAt = -1L;
		boolean refused, said, told;
		/** Players of their own blood who have been spoken to, and those who chose to go in with them. */
		final Set<UUID> spoken = new HashSet<>(), with = new HashSet<>();
		/** The ruler stays on their knees until then. */
		long kneels;
	}

	private static final Map<Integer, Scene> SCENES = new HashMap<>();
	private static final Map<PathfinderMob, Soldier> SOLDIERS = new IdentityHashMap<>();
	/** Where a held realm's ruler stands by the throne. */
	private static final Map<Integer, BlockPos> ASIDE = new HashMap<>();
	private static long lastTime = -1L;
	/** The realm whose daily makings are being put away just now, or -1 ({@link #taxing}). */
	private static int taxed = -1;

	private static final String CAMPAIGN = "com.jaymospowers.power.zfighter.solmere.SolmereCampaign";
	private static final Map<String, Method> CALLS = new HashMap<>();

	static {
		if (McaCompat.LOADED && FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				for (Method m : Class.forName(CAMPAIGN, false, SolmereConquests.class.getClassLoader()).getMethods()) {
					CALLS.put(m.getName(), m);
				}
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("The Solmeri stay home: {}", e.toString());
			}
		}
	}

	private SolmereConquests() {
	}

	static void register() {
		SolmereRaidShip.register();
		JaymosKingdoms.LOGGER.debug("The Solmeri's conquests: {}", STATE);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 7) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SCENES.clear();
			SOLDIERS.clear();
			ASIDE.clear();
			lastTime = -1L;
			taxed = -1;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> command(dispatcher));
	}

	private static @Nullable Object call(String method, @Nullable Object otherwise, @Nullable Object... args) {
		Method m = CALLS.get(method);
		if (m == null) {
			return otherwise;
		}
		try {
			return m.invoke(null, args);
		} catch (InvocationTargetException | IllegalAccessException | IllegalArgumentException e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri's conquests: {}", method, e);
			return otherwise;
		}
	}

	static State state(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		State s = level.getAttached(STATE);
		if (s == null) {
			s = new State(0L, -1L, Optional.empty(), Map.of(), Map.of(), Optional.empty(), false);
			level.setAttached(STATE, s);
		}
		return s;
	}

	private static @Nullable State known(MinecraftServer server) {
		return Factions.level(server).getAttached(STATE);
	}

	// ---- what the rest of the realm asks ----------------------------------------------------------------------------------

	/** Whether the Solmeri hold realm {@code id}. */
	static boolean held(MinecraftServer server, int id) {
		State s = known(server);
		return s != null && s.holds.containsKey(id);
	}

	/** Whether they hold it, or hang over it, or fight for it. */
	static boolean busy(MinecraftServer server, int id) {
		State s = known(server);
		return s != null && (s.holds.containsKey(id) || s.raid != null && s.raid.realm == id && s.raid.phase != CHOSEN);
	}

	/** What {@code realm} makes in a day is put away from here till this is called with -1: their share of it goes to them. */
	static void taxing(ServerLevel level, int realm) {
		taxed = realm >= 0 && held(level.getServer(), realm) ? realm : -1;
	}

	/** Of {@code count} of {@code item} just made by the realm being taxed, how many are left it (its coin was shared already, {@link #taxes}). */
	static int taxed(ServerLevel level, Faction f, Item item, int count) {
		if (taxed != f.id() || count <= 0 || Currencies.isMoney(new ItemStack(item))) {
			return count;
		}
		Hold hold = state(level.getServer()).holds.get(f.id());
		int theirs = part(level, count);
		pay(hold, item, theirs);
		return count - theirs;
	}

	/** A third of {@code count}, what doesn't divide going either way by chance. */
	private static int part(ServerLevel level, int count) {
		return Math.min(count, (count + level.getRandom().nextInt(TRIBUTE_PART)) / TRIBUTE_PART);
	}

	private static void pay(@Nullable Hold hold, Item item, int count) {
		int each = item.getDefaultMaxStackSize();
		for (int left = Math.min(count, each * TRIBUTE_MOST); hold != null && left > 0; left -= each) {
			hold.pay(new ItemStack(item, Math.min(each, left)));
		}
	}

	/** What one of {@code f}'s own workers brought in, less the Solmeri's share if they hold it. */
	static ItemStack share(ServerLevel level, Faction f, ItemStack brought) {
		if (brought.isEmpty() || !held(level.getServer(), f.id())) {
			return brought;
		}
		int theirs = part(level, brought.getCount());
		if (theirs <= 0) {
			return brought;
		}
		state(level.getServer()).holds.get(f.id()).pay(brought.copyWithCount(theirs));
		return brought.copyWithCount(brought.getCount() - theirs);
	}

	/** {@code f}'s taxes, less the Solmeri's share if they hold it (kept for them in its own coin). */
	static long taxes(MinecraftServer server, Faction f, long taxes) {
		Hold hold = taxes <= 0 ? null : known(server) instanceof State s ? s.holds.get(f.id()) : null;
		if (hold == null) {
			return taxes;
		}
		long theirs = taxes / TRIBUTE_PART;
		Currency money = Currencies.of(server, f);
		pay(hold, money.item(), (int)Math.min(Integer.MAX_VALUE, theirs * 1000L / money.base));
		return taxes - theirs;
	}

	/** Its ruler stands by the throne one of the Solmeri has. */
	static void standsBy(ServerLevel level, PathfinderMob ruler, int realm, BlockPos throne) {
		GroundSeats.standUp(ruler);
		BlockPos at = ASIDE.computeIfAbsent(realm, id -> {
			BlockPos best = null;
			for (BlockPos p : BlockPos.betweenClosed(throne.offset(-4, -1, -4), throne.offset(4, 1, 4))) {
				double d = Math.sqrt(p.distSqr(throne));
				if (d >= 2.5 && d <= 4.5 && stands(level, p) && (best == null || d < Math.sqrt(best.distSqr(throne)))) {
					best = p.immutable();
				}
			}
			return best == null ? throne : best;
		});
		if (ruler.distanceToSqr(Vec3.atBottomCenterOf(at)) > 2.0) {
			if (ruler.getNavigation().isDone()) {
				ruler.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.6);
			}
		} else {
			ruler.getNavigation().stop();
			ruler.getLookControl().setLookAt(throne.getX() + 0.5, throne.getY() + 0.8, throne.getZ() + 0.5);
		}
	}

	private static boolean stands(ServerLevel level, BlockPos p) {
		return Rooms.passable(level, p) && Rooms.passable(level, p.above()) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP);
	}

	// ---- when they come ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (CALLS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		State s = state(server);
		long time = level.getOverworldClockTime();
		if (lastTime >= 0L) {
			// (a night slept through counts; the clock set back doesn't)
			s.clock += Math.clamp(time - lastTime, 0L, DAY);
		}
		lastTime = time;
		if (s.next < 0L && server.getPlayerList().getPlayers().stream().anyMatch(p -> WorldTiers.of(p).ordinal() >= WorldTiers.Tier.DREAD.ordinal())) {
			s.next = s.clock + FIRST;
		}
		obeys(server, s);
		s.holds.keySet().removeIf(id -> {
			Faction f = Factions.get(server, id);
			return f == null || f.fallen();
		});
		s.spared.values().removeIf(until -> until <= s.clock);
		if (!s.obey && s.next >= 0L) {
			due(server, level, s);
		}
		scenes(server, level, s);
	}

	// ---- called by Powers (reflection) ------------------------------------------------------------------------------------

	/** How far their ship has come from Solmere to this world, 0 to 1; less than 0 when she isn't out there. */
	public static float crossing(MinecraftServer server) {
		State s = server.overworld().getAttached(STATE);
		if (s == null || s.raid == null || s.raid.phase != CHOSEN || s.obey || PowersCompat.worldFalling(server)) {
			return -1.0F;
		}
		long left = s.raid.until - s.clock;
		return left > CROSSES ? -1.0F : 1.0F - Math.max(0L, left) / (float)CROSSES;
	}

	/** Their ship was broken on the way: the kingdom she was for is let be, and it is a while before there's another. */
	public static void sunk(MinecraftServer server) {
		State s = server.overworld().getAttached(STATE);
		if (s == null || s.raid == null || s.raid.phase != CHOSEN) {
			return;
		}
		Faction f = Factions.get(server, s.raid.realm);
		s.spared.put(s.raid.realm, s.clock + SPARED);
		s.raid = null;
		s.next = s.clock + every(server);
		server.overworld().setAttached(STATE, s);
		if (f != null) {
			KingdomEvents.announce(server, Component.translatable("news.jaymoskingdoms.solmeri.sunk", f.name()).withStyle(ChatFormatting.GOLD));
		}
	}

	/** Someone holds the throne on Solmere, and they stay home; or lost it, and they begin again. */
	private static void obeys(MinecraftServer server, State s) {
		boolean obey = call("holder", null, server) != null;
		if (obey && s.raid != null) {
			s.raid = null;
		}
		if (s.obey && !obey) {
			s.holds.values().forEach(h -> h.kept = false);
			s.next = s.clock + every(server);
		}
		s.obey = obey;
	}

	private static boolean truth(MinecraftServer server) {
		return call("letter", 0, server) instanceof Integer fate && fate == 1;
	}

	private static long every(MinecraftServer server) {
		return truth(server) ? EVERY * 2 : EVERY;
	}

	static void due(MinecraftServer server, ServerLevel level, State s) {
		Raid raid = s.raid;
		if (raid == null) {
			if (s.clock < s.next - AHEAD) {
				return;
			}
			Faction f = pick(server, level, s);
			if (f == null) {
				// (nobody left worth having, or none they may: they look again tomorrow)
				s.next = Math.max(s.next, s.clock + AHEAD) + DAY;
				return;
			}
			s.next = Math.max(s.next, s.clock);
			s.raid = new Raid(f.id(), CHOSEN, Math.max(s.next, s.clock), List.of(), false, false);
			return;
		}
		Faction f = Factions.get(server, raid.realm);
		if (f == null || f.fallen() || raid.phase == CHOSEN && !eligible(server, level, s, f)) {
			// (it fell some other way, or a worse one has it now)
			s.raid = null;
			if (raid.phase == CHOSEN) {
				s.next = s.clock + AHEAD;
			}
			return;
		}
		if (raid.phase == CHOSEN && !raid.warned && truth(server) && call("letterBy", null, server) instanceof UUID id
			&& server.getPlayerList().getPlayer(id) instanceof ServerPlayer player && player.level() == level && server.getTickCount() % 200 < 20) {
			raid.warned = call("warn", false, player, f.name()) instanceof Boolean b && b;
		}
		if (s.clock < raid.until) {
			return;
		}
		if (raid.phase == CHOSEN && PowersCompat.worldFalling(server)) {
			// (nor do they set out under a falling world: they wait for it to be over)
			return;
		}
		if (raid.phase == CHOSEN) {
			comes(server, level, s, f);
		} else if (raid.phase == HANG) {
			if (SCENES.containsKey(f.id())) {
				comesDown(server, level, raid);
			} else {
				falls(server, level, s, f, null, null);
			}
		}
	}

	/** Whether they'd have {@code f}: a kingdom standing with a ruler, not theirs already, let be, or some tyrant's. */
	private static boolean eligible(MinecraftServer server, ServerLevel level, State s, Faction f) {
		return f.type() == FactionType.KINGDOM && !f.fallen() && f.leader().isPresent() && !FarRealms.sacred(server, f) && !HonorCity.is(server, f) && !s.holds.containsKey(f.id()) && !s.spared.containsKey(f.id())
			&& !(call("tyrants", false, level, f.seat()) instanceof Boolean b && b);
	}

	/** The kingdom the next ship is for, or null. */
	static @Nullable Faction pick(MinecraftServer server, ServerLevel level, State s) {
		// (kept quiet, the letter bought its bearer's own kingdom off)
		UUID bought = call("letter", 0, server) instanceof Integer fate && fate == 2 && call("letterBy", null, server) instanceof UUID id ? id : null;
		List<Faction> all = Factions.all(server, FactionType.KINGDOM).stream()
			.filter(f -> eligible(server, level, s, f) && (bought == null || !Crowns.rules(server, f, bought))).toList();
		if (s.freer != null) {
			Faction crowned = Crowns.crownOf(server, s.freer);
			if (crowned != null && all.contains(crowned)) {
				return crowned;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(s.freer);
			Faction liked = player == null ? null : all.stream().max(Comparator.comparingInt(f -> Reputation.get(player, f.id()))).orElse(null);
			if (liked != null && Reputation.get(player, liked.id()) > Reputation.WELCOME) {
				return liked;
			}
		}
		return all.stream().max(Comparator.comparingLong(f -> strength(server, f))).orElse(null);
	}

	private static long strength(MinecraftServer server, Faction f) {
		return Wealth.worth(server, f) + (long)Wars.army(server, f.id()) * GreatWars.MERC_COST;
	}

	/** The ship is over {@code f}: the news, and its ruler's word to anyone who might help. */
	private static void comes(MinecraftServer server, ServerLevel level, State s, Faction f) {
		s.raid = new Raid(f.id(), HANG, s.clock + HANGS, List.of(), true, false);
		s.next = s.clock + every(server);
		s.freer = null;
		KingdomEvents.announce(server, Component.translatable("news.jaymoskingdoms.solmeri.ship", f.name()).withStyle(ChatFormatting.RED));
		UUID sovereign = Crowns.sovereign(server, f);
		if (sovereign != null) {
			Post.report(sovereign, Component.translatable("message.jaymoskingdoms.solmeri.own_ship", f.name()));
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.getUUID().equals(sovereign) && Reputation.get(player, f.id()) > Reputation.HOSTILE) {
				Post.report(player.getUUID(), Component.translatable("message.jaymoskingdoms.solmeri.plea." + level.getRandom().nextInt(3), f.name()));
			}
		}
		JaymosKingdoms.LOGGER.info("The Solmeri come for {}", f.name());
	}

	private static void comesDown(MinecraftServer server, ServerLevel level, Raid raid) {
		raid.phase = FIGHT;
		Scene scene = SCENES.get(raid.realm);
		if (scene != null) {
			scene.downAt = level.getGameTime();
		}
		Faction f = Factions.get(server, raid.realm);
		if (f != null) {
			level.playSound(null, f.seat(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 6.0F, 0.6F);
		}
	}

	// ---- how it ends ---------------------------------------------------------------------------------------------------------

	/** {@code f} is theirs: {@code ruler} knelt (if there to), or {@code sovereign}, a player, did. */
	private static void falls(MinecraftServer server, ServerLevel level, State s, Faction f, @Nullable PathfinderMob ruler, @Nullable ServerPlayer sovereign) {
		Raid raid = s.raid;
		s.raid = null;
		Set<Integer> dead = new HashSet<>(raid == null ? Set.of() : raid.dead);
		// (the warrior who took it sits; whoever of the rest is left fills the doors first)
		dead.remove(0);
		s.holds.put(f.id(), new Hold(s.clock, false, List.of(), List.copyOf(dead), raid != null && raid.noShip));
		for (WarData.War war : List.copyOf(Wars.warsOf(server, f.id()))) {
			Wars.end(server, war, Component.translatable("message.jaymoskingdoms.solmeri.war_stops", f.name()));
		}
		GreatWars.unpledge(server, f.id());
		UUID crowned = Crowns.sovereign(server, f);
		KingdomEvents.announce(server, Component.translatable("news.jaymoskingdoms.solmeri." + (sovereign != null ? "knelt" : crowned != null ? "council" : "fell"), f.name())
			.withStyle(ChatFormatting.DARK_RED));
		if (crowned != null && sovereign == null) {
			Post.report(crowned, Component.translatable("message.jaymoskingdoms.solmeri.own_council", f.name()));
		}
		Overheard.gossip(server, f.id(), List.of(Component.translatable("talk.jaymoskingdoms.solmeri.taken.0"), Component.translatable("talk.jaymoskingdoms.solmeri.taken.1")));
		Scene scene = SCENES.get(f.id());
		if (scene != null) {
			scene.kneels = level.getGameTime() + 20 * 15;
			scene.angry.clear();
			scene.soldiers.values().forEach(x -> x.foe = null);
			say(scene.soldiers.get(0), "taken", 3);
			for (UUID id : scene.with) {
				if (level.getPlayerByUUID(id) instanceof ServerPlayer p) {
					// (their share, for whoever of the blood went in with them)
					p.getInventory().placeItemBackInInventory(new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, KIN_SHARE), Prediction.SERVER_ONLY);
					if (scene.soldiers.get(0) instanceof Soldier lead) {
						kinAnswer(level, lead.mob, p, "story.jaymoskingdoms.raid_kin.share");
					}
				}
			}
			if (ruler != null) {
				GroundSeats.standUp(ruler);
				ruler.getNavigation().stop();
				ruler.setShiftKeyDown(true);
				Speech.say(level, ruler, Component.translatable("heard.jaymoskingdoms.solmeri.kneels." + level.getRandom().nextInt(3)), Speech.GOLD, Heard.NEAR);
			}
		}
		JaymosKingdoms.LOGGER.info("{} fell to the Solmeri", f.name());
	}

	/** {@code f} is rid of them, for {@link #SPARED}: driven off before it knelt, or freed. {@code by} (if a player) has its thanks, and their notice. */
	private static void rid(MinecraftServer server, State s, Faction f, boolean freed, @Nullable ServerPlayer by) {
		if (freed) {
			s.holds.remove(f.id());
		} else {
			s.raid = null;
		}
		s.spared.put(f.id(), s.clock + SPARED);
		Scene scene = SCENES.get(f.id());
		if (scene != null) {
			for (Soldier x : List.copyOf(scene.soldiers.values())) {
				goes(x);
			}
			scene.soldiers.clear();
		}
		ASIDE.remove(f.id());
		KingdomEvents.announce(server, Component.translatable("news.jaymoskingdoms.solmeri." + (freed ? "freed" : "driven"), f.name()).withStyle(ChatFormatting.GREEN));
		if (by != null) {
			if (freed) {
				s.freer = by.getUUID();
			}
			Reputation.change(by, f, freed ? REP_FREED : REP_SAVED);
			Overheard.townTalk(by, f.id(), List.of(Component.translatable("talk.jaymoskingdoms.solmeri.thanks.0"), Component.translatable("talk.jaymoskingdoms.solmeri.thanks.1"),
				Component.translatable("talk.jaymoskingdoms.solmeri.thanks.2")), false);
			if (!Crowns.rules(server, f, by.getUUID())) {
				Post.report(by.getUUID(), Component.translatable("message.jaymoskingdoms.solmeri." + (freed ? "thanks_freed" : "thanks_saved"), f.name()));
			}
		}
		JaymosKingdoms.LOGGER.info("The Solmeri are gone from {}", f.name());
	}

	/** One of them leaves: up, and away. */
	private static void goes(Soldier x) {
		SOLDIERS.remove(x.mob);
		GroundSeats.standUp(x.mob);
		if (x.mob.getVehicle() instanceof Ship ship) {
			SolmereRaidShip.overboard(ship, x.mob);
		}
		if (!x.mob.isRemoved()) {
			call("leave", null, x.mob);
		}
	}

	private static void say(@Nullable Soldier x, String key, int n, Object... args) {
		if (x != null && x.mob.isAlive()) {
			call("say", null, x.mob, key, n, args);
		}
	}

	// ---- with players about -----------------------------------------------------------------------------------------------------

	private static void scenes(MinecraftServer server, ServerLevel level, State s) {
		Set<Integer> live = new HashSet<>(s.holds.keySet());
		if (s.raid != null && s.raid.phase != CHOSEN) {
			live.add(s.raid.realm);
		}
		for (Integer id : List.copyOf(SCENES.keySet())) {
			if (!live.contains(id)) {
				// (over: whoever is still about goes, her too)
				SCENES.remove(id).soldiers.values().forEach(SolmereConquests::goes);
				ASIDE.remove(id);
			}
		}
		Map<Integer, Ship> ships = new HashMap<>();
		for (Ship ship : SolmereRaidShip.all(level)) {
			int id = SolmereRaidShip.realm(ship);
			if (!live.contains(id)) {
				SolmereRaidShip.leaves(level, ship);
			} else if (ships.putIfAbsent(id, ship) != null && !SolmereRaidShip.boarded(level, ship)) {
				stow(s, id, ship);
			}
		}
		for (int id : live) {
			Faction f = Factions.get(server, id);
			if (f == null) {
				continue;
			}
			Vec3 seat = Vec3.atBottomCenterOf(Crowns.throne(server, f));
			Scene scene = SCENES.get(id);
			boolean awake = level.isPositionEntityTicking(BlockPos.containing(seat));
			if (!awake || !SolmereRaidShip.near(level, seat, scene == null ? NEAR : FAR)) {
				if (scene != null) {
					SCENES.remove(id);
					away(level, s, id, scene, ships.get(id));
				}
				if (s.raid != null && s.raid.realm == id && s.raid.phase == FIGHT) {
					// (whoever could have stopped it is gone)
					falls(server, level, s, f, null, null);
				}
				continue;
			}
			if (scene == null) {
				scene = new Scene();
				SCENES.put(id, scene);
			}
			scene.ship = ships.get(id);
			scene(server, level, s, f, scene, seat);
		}
	}

	private static void away(ServerLevel level, State s, int id, Scene scene, @Nullable Ship ship) {
		for (Soldier x : scene.soldiers.values()) {
			SOLDIERS.remove(x.mob);
			GroundSeats.standUp(x.mob);
			x.mob.discard();
		}
		if (ship != null) {
			stow(s, id, ship);
		}
	}

	/** She is put away, what is left in her hold kept for when she's next seen. */
	private static void stow(State s, int id, Ship ship) {
		Hold hold = s.holds.get(id);
		List<ItemStack> cargo = ship.takeCargo(TRIBUTE_MOST * 4);
		if (hold != null) {
			cargo.forEach(hold::pay);
		}
		Navies.stow(ship);
	}

	private static void scene(MinecraftServer server, ServerLevel level, State s, Faction f, Scene scene, Vec3 seat) {
		long now = level.getGameTime();
		Raid raid = s.raid != null && s.raid.realm == f.id() ? s.raid : null;
		Hold hold = s.holds.get(f.id());
		scene.looks++;
		scene.angry.values().removeIf(at -> now - at > ANGRY);
		boolean noShip = raid != null ? raid.noShip : hold == null || hold.noShip;
		if (!noShip) {
			ship(level, f, scene, hold);
		}
		scene.soldiers.values().removeIf(x -> {
			boolean gone = x.mob.isRemoved() || !x.mob.isAlive();
			if (!gone && scene.ship != null && x.mob.getVehicle() == scene.ship && x.mob.distanceTo(scene.ship) > SolmereRaidShip.HALF * 2) {
				// (left behind where she was, asleep: put out again at their place)
				x.mob.stopRiding();
				x.mob.discard();
				gone = true;
			}
			if (gone) {
				SOLDIERS.remove(x.mob);
			}
			return gone;
		});
		Set<Integer> dead = raid != null ? raid.dead : hold != null ? hold.dead : Set.of();
		int many = raid == null ? GARRISON : truth(server) ? SMALL_PARTY : PARTY;
		for (int i = 0; i < many && scene.looks > SETTLES; i++) {
			if (!scene.soldiers.containsKey(i) && !dead.contains(i)) {
				put(server, level, f, scene, raid, i, seat);
			}
		}
		if (raid != null && raid.phase == FIGHT) {
			fight(server, level, s, f, scene, seat, now);
		} else if (raid != null) {
			crew(level, scene, 0, PARTY, now);
		} else if (hold != null) {
			holding(server, level, f, scene, hold, seat, now);
		}
		if (scene.ship != null) {
			talked(level, f, scene, hold != null, now);
		}
		if (scene.kneels > 0L && now >= scene.kneels) {
			scene.kneels = 0L;
			PathfinderMob ruler = Rulers.of(level, f);
			if (ruler != null) {
				ruler.setShiftKeyDown(false);
			}
		}
	}

	private static void ship(ServerLevel level, Faction f, Scene scene, @Nullable Hold hold) {
		if (scene.ship != null) {
			if (scene.looks % 30 == 1) {
				Vec3 mark = SolmereRaidShip.mark(level, f.seat());
				if (mark != null) {
					SolmereRaidShip.hangs(scene.ship, mark);
				}
			}
			return;
		}
		if (scene.looks <= SETTLES || scene.looks % 5 != 0) {
			return;
		}
		Vec3 mark = SolmereRaidShip.mark(level, f.seat());
		Ship ship = mark == null ? null : SolmereRaidShip.launch(level, f.id(), mark);
		if (ship == null) {
			return;
		}
		SolmereRaidShip.hangs(ship, mark);
		scene.ship = ship;
		if (hold != null && !hold.tribute.isEmpty()) {
			List<ItemStack> all = List.copyOf(hold.tribute);
			hold.tribute.clear();
			for (ItemStack stack : all) {
				ItemStack left = ship.intoHold(stack);
				if (!left.isEmpty()) {
					hold.tribute.add(left);
				}
			}
		}
	}

	/** The {@code i}th of them is put out: at their place aboard, or on the throne or at its doors, or (their ship lost) out of the sky. */
	private static void put(MinecraftServer server, ServerLevel level, Faction f, Scene scene, @Nullable Raid raid, int i, Vec3 seat) {
		boolean aboard = raid != null || i > 2;
		if (aboard && scene.ship != null && !SolmereRaidShip.close(scene.ship)) {
			return;
		}
		Vec3 place = aboard && scene.ship != null ? SolmereRaidShip.seat(scene.ship, raid != null ? i : i - 3) : null;
		if (aboard && place == null && (raid == null || raid.phase != FIGHT)) {
			// (no ship, no crew)
			return;
		}
		Vec3 at = place != null ? scene.ship.toWorld(place.x, place.y, place.z) : aboard ? seat.add((i % 3 - 1) * 5.0, 40.0, (i / 3) * 5.0)
			: post(server, level, f, i, seat);
		if (!(call("soldier", null, level, at, level.getRandom().nextFloat() * 360.0F, i == 0) instanceof PathfinderMob mob)) {
			return;
		}
		Soldier x = new Soldier(mob, f.id(), i);
		scene.soldiers.put(i, x);
		SOLDIERS.put(mob, x);
		if (place != null) {
			scene.ship.takeAboard(mob, place);
		}
	}

	/** Where the one on the throne (0) and the two at the doors stand. */
	private static Vec3 post(MinecraftServer server, ServerLevel level, Faction f, int i, Vec3 seat) {
		Castle.Keep keep = Factions.keep(server, f.id());
		if (i == 0) {
			return seat;
		}
		BlockPos door = keep != null ? keep.hall() : BlockPos.containing(seat);
		int side = i == 1 ? -2 : 2;
		boolean alongX = Math.abs(door.getZ() + 0.5 - seat.z) >= Math.abs(door.getX() + 0.5 - seat.x);
		for (int step = Math.abs(side); step >= 0; step--) {
			int d = Integer.signum(side) * step;
			for (int y = 0; y <= 2; y++) {
				BlockPos p = door.offset(alongX ? d : 0, y, alongX ? 0 : d);
				if (stands(level, p)) {
					return Vec3.atBottomCenterOf(p);
				}
			}
		}
		return Vec3.atBottomCenterOf(door);
	}

	/** Those {@code from} to {@code to} have the ship: they fight whoever comes aboard, and go back to their places. */
	private static void crew(ServerLevel level, Scene scene, int from, int to, long now) {
		Ship ship = scene.ship;
		ServerPlayer boarder = ship == null ? null : level.players().stream().filter(p -> fair(p) && SolmereRaidShip.aboard(ship, p)).findFirst().orElse(null);
		for (Soldier x : scene.soldiers.values()) {
			if (x.index < from || x.index >= to) {
				continue;
			}
			LivingEntity striker = striker(level, scene, x, now);
			x.foe = striker != null ? striker : boarder;
			x.goal = null;
			Vec3 place = ship == null ? null : SolmereRaidShip.seat(ship, x.index - from);
			if (x.foe != null || place == null || x.mob.getVehicle() == ship) {
				continue;
			}
			Vec3 at = ship.toWorld(place.x, place.y, place.z);
			// (straight up from under her they'd only knock their heads on her keel)
			Vec3 beside = SolmereRaidShip.beside(ship, place);
			Vec3 by = beside == null ? at : beside;
			Vec3 out = SolmereRaidShip.outFromUnder(ship, x.mob, place);
			if (out != null) {
				x.goal = out;
				continue;
			}
			if (Math.min(at.distanceTo(x.mob.position()), by.distanceTo(x.mob.position())) > AT_POST || !ship.takeAboard(x.mob, place)) {
				x.goal = by;
			}
		}
	}

	/** Whether they'd fight {@code p} at all: about, and alive, and no sovereign of their own. */
	private static boolean fair(ServerPlayer p) {
		return p.isAlive() && !p.isCreative() && !p.isSpectator() && !Downed.isDowned(p) && !p.getUUID().equals(call("holder", null, p.level().getServer()));
	}

	/** The nearest player who struck one of them lately and may still be fought, or null. */
	private static @Nullable ServerPlayer striker(ServerLevel level, Scene scene, Soldier x, long now) {
		ServerPlayer best = null;
		double bestD = STRIKERS;
		for (UUID id : scene.angry.keySet()) {
			if (level.getPlayerByUUID(id) instanceof ServerPlayer p && p.isAlive() && !p.isCreative() && !p.isSpectator() && !Downed.isDowned(p) && p.distanceTo(x.mob) < bestD) {
				best = p;
				bestD = p.distanceTo(x.mob);
			}
		}
		return best;
	}

	// ---- the fight ---------------------------------------------------------------------------------------------------------------

	private static void fight(MinecraftServer server, ServerLevel level, State s, Faction f, Scene scene, Vec3 seat, long now) {
		if (scene.downAt < 0L) {
			scene.downAt = now;
		}
		Soldier lead = scene.soldiers.get(0);
		if (lead == null) {
			return;
		}
		List<PathfinderMob> guards = new ArrayList<>();
		for (Worker w : Workers.near(level, AABB.ofSize(seat, GUARDS * 2, GUARDS * 2, GUARDS * 2), w -> w.role() == Folk.GUARD && w.factionId() == f.id())) {
			if (w.mob().isAlive() && !Downed.isDowned(w.mob())) {
				guards.add(w.mob());
			}
		}
		UUID crowned = Crowns.sovereign(server, f);
		ServerPlayer sovereign = crowned != null && level.getPlayerByUUID(crowned) instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && !Downed.isDowned(p)
			&& p.position().distanceTo(seat) < NEAR ? p : null;
		PathfinderMob ruler = Rulers.of(level, f);
		Vec3 heart = sovereign != null ? sovereign.position() : ruler != null ? ruler.position() : seat;
		for (Soldier x : scene.soldiers.values()) {
			if (x.mob.getVehicle() instanceof Ship ship) {
				SolmereRaidShip.overboard(ship, x.mob);
			}
			LivingEntity striker = striker(level, scene, x, now);
			PathfinderMob near = null;
			double nearD = x.index == 0 ? KNEELS_AT + 1.0 : GUARDS * 2;
			for (PathfinderMob g : guards) {
				double d = g.distanceTo(x.mob) + (x.foe == g ? -6.0 : 0.0);
				if (d < nearD) {
					nearD = d;
					near = g;
				}
			}
			x.foe = striker != null ? striker : near;
			double a = x.index * Math.PI * 2.0 / PARTY;
			if (x.port == null && scene.ship != null) {
				x.port = SolmereRaidShip.toPort(scene.ship, x.mob);
			}
			// (clear of her once is clear of her: a roof under her would send them up to her and out again for ever)
			Vec3 off = scene.ship == null || x.clear ? null : SolmereRaidShip.clearOf(scene.ship, x.mob, x.port);
			x.clear |= scene.ship != null && off == null;
			if (off != null && now - scene.downAt > CAUGHT && level.noCollision(x.mob, x.mob.getBoundingBox().move(off.subtract(x.mob.position())))) {
				// (caught in under her side: out from her at once, too quick to follow)
				x.mob.snapTo(off.x, off.y, off.z, x.mob.getYRot(), 0.0F);
				x.mob.setDeltaMovement(Vec3.ZERO);
			}
			x.goal = off != null ? off : x.index == 0 ? shortOf(x.mob.position(), heart, 2.2) : heart.add(Math.cos(a) * 5.0, 0.0, Math.sin(a) * 5.0);
		}
		for (PathfinderMob g : guards) {
			Soldier nearest = scene.soldiers.values().stream().min(Comparator.comparingDouble(x -> x.mob.distanceToSqr(g))).orElse(lead);
			if (nearest.mob.distanceTo(g) < GUARDS) {
				if (g.isSleeping()) {
					g.stopSleeping();
				}
				Rulers.charge(g, nearest.mob);
			}
		}
		kin(level, f, scene, sovereign);
		if (!scene.said && lead.mob.position().distanceTo(heart) < 24.0) {
			scene.said = true;
			say(lead, "land", 3);
		}
		long at = now - scene.downAt;
		boolean there = lead.mob.position().distanceTo(heart) < KNEELS_AT;
		if (sovereign != null) {
			if (!scene.refused) {
				if (scene.askedAt < 0L && there) {
					scene.askedAt = now;
					say(lead, "demand", 3);
				} else if (scene.askedAt >= 0L && now - scene.askedAt > ANSWERS) {
					refuses(scene, sovereign, now);
				}
				if (scene.askedAt < 0L && at > MOST) {
					falls(server, level, s, f, ruler, null);
				}
				return;
			}
			// (they said no: it goes on until one of them is down)
			scene.angry.put(sovereign.getUUID(), now);
			if (at > MOST && now - scene.struckAt > KEPT_UP) {
				falls(server, level, s, f, ruler, null);
			}
			return;
		}
		if (there && !scene.told) {
			scene.told = true;
			say(lead, "kneel", 3);
		}
		if (now - scene.struckAt < KEPT_UP && at < MOST) {
			// (someone is still fighting for it)
			return;
		}
		if (at >= MOST || at >= LEAST && (there || ruler == null) && (guards.isEmpty() || at >= LONG || crowned != null)) {
			falls(server, level, s, f, ruler, null);
		}
	}

	/**
	 * (Andy's story picks, 2026-12-25: "Conquering Solmeri know you on sight") One of them near a player of the blood who isn't
	 * fighting them speaks first, once: stand aside, come with us, or stand with the town, which makes you one more to fight.
	 */
	private static void kin(ServerLevel level, Faction f, Scene scene, @Nullable ServerPlayer sovereign) {
		for (ServerPlayer player : level.players()) {
			if (player == sovereign || scene.spoken.contains(player.getUUID()) || scene.angry.containsKey(player.getUUID()) || Heritage.of(player) != Heritage.Kind.SOLMERI
				|| !fair(player) || Identities.maskedAs(player) != null || Menus.asking(player)) {
				continue;
			}
			Soldier near = scene.soldiers.values().stream().filter(x -> x.mob.isAlive() && x.mob.distanceTo(player) < KIN_NEAR && x.mob.hasLineOfSight(player))
				.min(Comparator.comparingDouble(x -> x.mob.distanceToSqr(player))).orElse(null);
			if (near == null) {
				continue;
			}
			scene.spoken.add(player.getUUID());
			String k = "story.jaymoskingdoms.raid_kin.";
			int realm = f.id();
			PathfinderMob mob = near.mob;
			Menus.ask(player, mob, Component.translatable(k + "ask." + level.getRandom().nextInt(KIN_LINES)), List.of(
				Menus.Choice.of(Component.translatable(k + "aside"), p -> kinAnswer(level, mob, p, k + "aside.reply")),
				Menus.Choice.of(Component.translatable(k + "with"), p -> {
					Faction town = Factions.get(level.getServer(), realm);
					if (town != null && SCENES.get(realm) == scene) {
						scene.with.add(p.getUUID());
						Reputation.change(p, town, -REP_WITH);
						kinAnswer(level, mob, p, k + "with.reply");
					}
				}),
				Menus.Choice.of(Component.translatable(k + "against"), p -> {
					Faction town = Factions.get(level.getServer(), realm);
					if (town != null && SCENES.get(realm) == scene) {
						scene.angry.put(p.getUUID(), level.getGameTime());
						Reputation.change(p, town, REP_AGAINST);
						kinAnswer(level, mob, p, k + "against.reply");
					}
				})));
		}
	}

	private static void kinAnswer(ServerLevel level, PathfinderMob mob, ServerPlayer player, String key) {
		if (mob.isAlive()) {
			Speech.tell(level, mob, player, Component.translatable(key), Speech.WHITE);
		}
	}

	/** As near {@code to} as {@code off}, coming from {@code from}. */
	private static Vec3 shortOf(Vec3 from, Vec3 to, double off) {
		Vec3 back = new Vec3(from.x - to.x, 0.0, from.z - to.z);
		return back.lengthSqr() < off * off ? from.with(net.minecraft.core.Direction.Axis.Y, to.y) : to.add(back.normalize().scale(off));
	}

	private static void refuses(Scene scene, ServerPlayer sovereign, long now) {
		if (!scene.refused) {
			scene.refused = true;
			scene.askedAt = scene.askedAt < 0L ? now : scene.askedAt;
			scene.struckAt = now;
			scene.angry.put(sovereign.getUUID(), now);
			say(scene.soldiers.get(0), "defied", 2);
		}
	}

	// ---- a realm held ---------------------------------------------------------------------------------------------------------------

	private static void holding(MinecraftServer server, ServerLevel level, Faction f, Scene scene, Hold hold, Vec3 seat, long now) {
		crew(level, scene, 3, GARRISON, now);
		Object holder = call("holder", null, server);
		Soldier sitter = scene.soldiers.get(0);
		ServerPlayer challenger = sitter == null ? null : level.players().stream().filter(p -> fair(p) && p.distanceTo(sitter.mob) < CHALLENGE && Blows.weapon(p.getMainHandItem())
			&& !Crowns.rules(server, f, p.getUUID())).findFirst().orElse(null);
		for (int i = 0; i < 3; i++) {
			Soldier x = scene.soldiers.get(i);
			if (x == null) {
				continue;
			}
			LivingEntity striker = striker(level, scene, x, now);
			x.foe = striker != null ? striker : holder == null ? challenger : null;
			x.goal = null;
			if (x.foe != null) {
				GroundSeats.standUp(x.mob);
				continue;
			}
			Vec3 at = post(server, level, f, i, seat);
			if (GroundSeats.sitting(x.mob)) {
				continue;
			}
			double off = x.mob.position().distanceTo(at);
			Rooms.Sit sit = i == 0 && off < TAKES ? Rooms.sitBefore(level, BlockPos.containing(at)) : null;
			if (sit != null && GroundSeats.sitOn(x.mob, sit.seat(), sit.height(), sit.yaw())) {
				continue;
			}
			if (off > 1.6) {
				x.goal = at;
			}
		}
	}

	/** The people about a player look up at her, and now and then one says something under their breath. */
	private static void talked(ServerLevel level, Faction f, Scene scene, boolean held, long now) {
		boolean mutters = level.getRandom().nextInt(MUTTERS) == 0;
		if (scene.looks % 4 != 0 && !mutters) {
			return;
		}
		Vec3 up = scene.ship.position().add(0.0, 10.0, 0.0);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || Math.hypot(player.getX() - f.seat().getX(), player.getZ() - f.seat().getZ()) > NEAR) {
				continue;
			}
			boolean said = false;
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(HEARD), v -> v.isAlive() && !v.isSleeping() && !v.isBaby()
				&& !ZFighterFolk.is(v) && !Downed.isDowned(v))) {
				if (level.canSeeSky(v.blockPosition().above()) && level.getRandom().nextInt(held ? 6 : 2) == 0) {
					Gestures.look(v, up);
				}
				if (mutters && !said && !Rulers.is(v) && !Overheard.inScene(v)) {
					said = true;
					Speech.mutter(level, v, player, Component.translatable("heard.jaymoskingdoms.solmeri." + (held ? "afraid." : "sky.") + level.getRandom().nextInt(6)),
						Speech.WHITE, HEARD);
				}
			}
		}
	}

	// ---- called by Powers (reflection), of one of them ------------------------------------------------------------------------------

	/** Whom {@code mob} fights now, or null. */
	public static @Nullable LivingEntity foe(PathfinderMob mob) {
		Soldier x = SOLDIERS.get(mob);
		LivingEntity foe = x == null ? null : x.foe;
		return foe != null && foe.isAlive() && !foe.isRemoved() && !Downed.isDowned(foe) ? foe : null;
	}

	/** Where {@code mob} is to be, with nobody to fight; null to stay as they are. */
	public static @Nullable Vec3 goal(PathfinderMob mob) {
		Soldier x = SOLDIERS.get(mob);
		return x == null || GroundSeats.sitting(mob) ? null : x.goal;
	}

	/** {@code player} struck {@code mob}. */
	public static void struck(PathfinderMob mob, ServerPlayer player) {
		Soldier x = SOLDIERS.get(mob);
		Scene scene = x == null ? null : SCENES.get(x.realm);
		if (scene == null) {
			return;
		}
		long now = mob.level().getGameTime();
		scene.angry.put(player.getUUID(), now);
		if (x.index == 0) {
			scene.struckAt = now;
			State s = state(player.level().getServer());
			if (s.raid != null && s.raid.realm == x.realm && s.raid.phase == FIGHT
				&& Crowns.rules(player.level().getServer(), Factions.get(player.level().getServer(), x.realm), player.getUUID())) {
				refuses(scene, player, now);
			}
		}
		if (x.foe == null && !player.isCreative()) {
			GroundSeats.standUp(mob);
			x.foe = player;
		}
	}

	/** The one who leads {@code mob}'s lot is beaten, by {@code by} if a player: it is over. */
	public static void beaten(PathfinderMob mob, @Nullable ServerPlayer by) {
		Soldier x = SOLDIERS.get(mob);
		MinecraftServer server = mob.level().getServer();
		Faction f = x == null || server == null ? null : Factions.get(server, x.realm);
		if (f == null || x.index != 0) {
			return;
		}
		State s = state(server);
		boolean held = s.holds.containsKey(f.id());
		say(x, held ? "yield" : "beaten", 2);
		if (held && call("chart", ItemStack.EMPTY) instanceof ItemStack chart && !chart.isEmpty() && mob.level() instanceof ServerLevel level) {
			if (by != null && by.distanceTo(mob) < 8.0) {
				say(x, "chart", 2);
				by.getInventory().placeItemBackInInventory(chart, Prediction.SERVER_ONLY);
			} else {
				mob.spawnAtLocation(level, chart);
			}
		}
		rid(server, s, f, held, by);
	}

	/** {@code mob} was killed: nobody takes their place until this is over. */
	public static void fell(PathfinderMob mob) {
		Soldier x = SOLDIERS.remove(mob);
		MinecraftServer server = mob.level().getServer();
		if (x == null || server == null) {
			return;
		}
		State s = state(server);
		if (s.raid != null && s.raid.realm == x.realm) {
			s.raid.dead.add(x.index);
		} else if (s.holds.get(x.realm) instanceof Hold hold) {
			hold.dead.add(x.index);
		}
		Scene scene = SCENES.get(x.realm);
		if (scene != null) {
			scene.soldiers.remove(x.index, x);
		}
		if (x.index == 0) {
			// (killed outright, past yielding: the same end)
			Faction f = Factions.get(server, x.realm);
			if (f != null) {
				rid(server, s, f, s.holds.containsKey(f.id()), mob.getKillCredit() instanceof ServerPlayer p ? p : null);
			}
		}
	}

	public static boolean knows(PathfinderMob mob) {
		return SOLDIERS.containsKey(mob);
	}

	/** What {@code mob} has to say to {@code player}: {@code demand}, {@code mine}, {@code hang}, {@code sitter}, {@code post}, or nothing in particular. */
	public static String talks(ServerPlayer player, PathfinderMob mob) {
		Soldier x = SOLDIERS.get(mob);
		if (x == null) {
			return "";
		}
		MinecraftServer server = player.level().getServer();
		State s = state(server);
		if (player.getUUID().equals(call("holder", null, server))) {
			return "mine";
		}
		if (s.raid != null && s.raid.realm == x.realm) {
			Scene scene = SCENES.get(x.realm);
			if (s.raid.phase == FIGHT) {
				return x.index == 0 && scene != null && !scene.refused && Crowns.rules(server, Factions.get(server, x.realm), player.getUUID()) ? "demand" : "";
			}
			return "hang";
		}
		return x.index == 0 ? "sitter" : "post";
	}

	/** {@code player}, who rules the realm they came down on, answers their warrior. */
	public static void answer(ServerPlayer player, boolean kneels) {
		MinecraftServer server = player.level().getServer();
		State s = state(server);
		Faction f = s.raid == null || s.raid.phase != FIGHT ? null : Factions.get(server, s.raid.realm);
		Scene scene = f == null ? null : SCENES.get(f.id());
		if (scene == null || scene.refused || !Crowns.rules(server, f, player.getUUID())) {
			return;
		}
		if (kneels) {
			say(scene.soldiers.get(0), "kneels", 2);
			falls(server, Factions.level(server), s, f, Rulers.of(Factions.level(server), f), player);
		} else {
			refuses(scene, player, player.level().getGameTime());
		}
	}

	/** The realm {@code mob} sits over, as {@link #realms}; empty if none. */
	public static CompoundTag realm(PathfinderMob mob) {
		Soldier x = SOLDIERS.get(mob);
		MinecraftServer server = mob.level().getServer();
		return x == null || server == null || !held(server, x.realm) ? new CompoundTag() : tag(server, x.realm, state(server).holds.get(x.realm));
	}

	private static CompoundTag tag(MinecraftServer server, int id, Hold hold) {
		CompoundTag tag = new CompoundTag();
		tag.putInt("id", id);
		tag.putString("name", Factions.get(server, id) instanceof Faction f ? f.name() : "");
		tag.putBoolean("kept", hold.kept);
		return tag;
	}

	/** Every realm they hold: its {@code id}, {@code name}, and whether it is {@code kept} by the holder of their throne. */
	public static List<CompoundTag> realms(MinecraftServer server) {
		List<CompoundTag> out = new ArrayList<>();
		state(server).holds.forEach((id, hold) -> out.add(tag(server, id, hold)));
		return out;
	}

	/** {@code player}, who holds their throne, keeps realm {@code id} or lets it go. */
	public static boolean decide(ServerPlayer player, int id, boolean keep) {
		MinecraftServer server = player.level().getServer();
		State s = state(server);
		Hold hold = s.holds.get(id);
		Faction f = Factions.get(server, id);
		if (hold == null || f == null || !player.getUUID().equals(call("holder", null, server))) {
			return false;
		}
		if (keep) {
			hold.kept = true;
		} else {
			rid(server, s, f, true, player);
			// (they had their orders; nobody is any angrier for it)
			s.freer = null;
		}
		return true;
	}

	/** What the kept realms have paid is handed to {@code player}, as much as they can carry: how many of it. */
	public static Integer collect(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		int n = 0;
		for (Map.Entry<Integer, Hold> e : state(server).holds.entrySet()) {
			Hold hold = e.getValue();
			if (!hold.kept) {
				continue;
			}
			for (Ship ship : SolmereRaidShip.all(Factions.level(server))) {
				if (SolmereRaidShip.realm(ship) == e.getKey()) {
					ship.takeCargo(TRIBUTE_MOST * 4).forEach(hold::pay);
				}
			}
			for (ItemStack stack : hold.tribute) {
				int before = stack.getCount();
				player.getInventory().add(stack);
				n += before - stack.getCount();
			}
			hold.tribute.removeIf(ItemStack::isEmpty);
		}
		return n;
	}

	/** Whether a ship is over some kingdom of ours now. */
	static boolean over(MinecraftServer server) {
		State s = known(server);
		return s != null && s.raid != null && s.raid.phase != CHOSEN;
	}

	/** Whether a ship is on its way to {@code kingdom}, or over it, or they are down fighting for it. */
	public static boolean coming(MinecraftServer server, String kingdom) {
		State s = state(server);
		return s.raid != null && Factions.get(server, s.raid.realm) instanceof Faction f && f.name().equals(kingdom);
	}

	/** Whether the realm whose seat is at {@code seat} is theirs, or they are over it: others who raid leave it be. */
	public static boolean theirs(MinecraftServer server, BlockPos seat) {
		State s = known(server);
		if (s == null) {
			return false;
		}
		if (s.raid != null && s.raid.phase != CHOSEN && Factions.get(server, s.raid.realm) instanceof Faction f && f.seat().equals(seat)) {
			return true;
		}
		return s.holds.keySet().stream().anyMatch(id -> Factions.get(server, id) instanceof Faction f && f.seat().equals(seat));
	}

	/** Their ship goes down: whoever was aboard flies clear. Hanging there still, they come down at once; over a held realm, her crew go home. */
	static void shipLost(ServerLevel level, Ship ship) {
		State s = state(level.getServer());
		int id = SolmereRaidShip.realm(ship);
		if (s.raid != null && s.raid.realm == id) {
			s.raid.noShip = true;
			if (s.raid.phase == HANG) {
				s.raid.until = s.clock;
			}
			return;
		}
		Hold hold = s.holds.get(id);
		Scene scene = SCENES.get(id);
		if (hold != null) {
			hold.noShip = true;
			for (int i = 3; i < GARRISON; i++) {
				hold.dead.add(i);
				Soldier x = scene == null ? null : scene.soldiers.remove(i);
				if (x != null) {
					goes(x);
				}
			}
		}
	}

	// ---- for ops ----------------------------------------------------------------------------------------------------------------------

	/** {@code /solmeri status | hurry | ship <kingdom> | free <kingdom>}: to see it without waiting out the days. */
	private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("solmeri").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.executes(SolmereConquests::status)
			.then(Commands.literal("status").executes(SolmereConquests::status))
			.then(Commands.literal("hurry").executes(SolmereConquests::hurry))
			.then(Commands.literal("ship").then(named().executes(c -> ship(c, StringArgumentType.getString(c, "kingdom")))))
			.then(Commands.literal("free").then(named().executes(c -> free(c, StringArgumentType.getString(c, "kingdom"))))));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> named() {
		return Commands.argument("kingdom", StringArgumentType.greedyString()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
			Factions.all(c.getSource().getServer(), FactionType.KINGDOM).stream().filter(f -> !f.fallen()).map(Faction::name), b));
	}

	private static int status(CommandContext<CommandSourceStack> c) {
		MinecraftServer server = c.getSource().getServer();
		State s = state(server);
		List<Component> lines = new ArrayList<>();
		lines.add(s.obey ? Component.translatable("command.jaymoskingdoms.solmeri.obey") : s.next < 0L ? Component.translatable("command.jaymoskingdoms.solmeri.never")
			: Component.translatable("command.jaymoskingdoms.solmeri.next", days(s.next - s.clock)));
		if (s.raid != null && Factions.get(server, s.raid.realm) instanceof Faction f) {
			lines.add(Component.translatable("command.jaymoskingdoms.solmeri.phase." + s.raid.phase, f.name(), days(s.raid.until - s.clock)));
		}
		s.holds.forEach((id, hold) -> lines.add(Component.translatable("command.jaymoskingdoms.solmeri.held", tag(server, id, hold).getStringOr("name", ""),
			hold.tribute.stream().mapToInt(ItemStack::getCount).sum())));
		lines.forEach(line -> c.getSource().sendSuccess(() -> line, false));
		return lines.size();
	}

	private static String days(long ticks) {
		return String.format(java.util.Locale.ROOT, "%.1f", Math.max(0L, ticks) / (double)DAY);
	}

	/** Whatever comes next, comes now. */
	private static int hurry(CommandContext<CommandSourceStack> c) {
		State s = state(c.getSource().getServer());
		if (s.raid != null) {
			s.raid.until = s.clock;
		} else {
			s.next = s.clock;
		}
		return status(c);
	}

	private static int ship(CommandContext<CommandSourceStack> c, String kingdom) {
		MinecraftServer server = c.getSource().getServer();
		State s = state(server);
		Faction f = Factions.byName(server, kingdom);
		if (f == null || s.obey || !sends(server, f)) {
			c.getSource().sendFailure(Component.translatable("command.jaymoskingdoms.solmeri.cannot", kingdom));
			return 0;
		}
		return status(c);
	}

	/** A ship for {@code f}, now. False if they wouldn't have it. */
	static boolean sends(MinecraftServer server, Faction f) {
		State s = state(server);
		ServerLevel level = Factions.level(server);
		s.spared.remove(f.id());
		if (s.raid != null && s.raid.phase != CHOSEN || !eligible(server, level, s, f)) {
			return false;
		}
		comes(server, level, s, f);
		return true;
	}

	private static int free(CommandContext<CommandSourceStack> c, String kingdom) {
		MinecraftServer server = c.getSource().getServer();
		State s = state(server);
		Faction f = Factions.byName(server, kingdom);
		if (f == null || !busy(server, f.id())) {
			c.getSource().sendFailure(Component.translatable("command.jaymoskingdoms.solmeri.cannot", kingdom));
			return 0;
		}
		rid(server, s, f, s.holds.containsKey(f.id()), null);
		return status(c);
	}

	/** Which of them {@code e} is, or -1. */
	static int indexOf(Entity e) {
		return e instanceof PathfinderMob mob && SOLDIERS.get(mob) instanceof Soldier x ? x.index : -1;
	}
}
