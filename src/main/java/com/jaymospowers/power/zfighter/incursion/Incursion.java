package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.SpaceView;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farwatch.FarwatchMeetings;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An incursion: another world falling out of the dark onto one of ours (Andy's picks, 2026-12-25, after Davitotty1's
 * Incursions: Colliding Worlds, with their leave; {@code docs/Incursions-Plan.md}). This is the falling world itself: which
 * of ours it is falling on, how far off it still is, and where that puts it in deep space ({@link SpaceFlight#DEEP_SPACE}).
 * <ul>
 * <li><b>Its way in.</b> It starts {@link #FAR} blocks off the face of the world it falls on, out on the side away from the
 * sun (over home, where home's own sky shows it), and comes on for {@link #TICKS} of play (Andy: "about 80 minutes": two days of warning, then two of
 * closing in, {@link #closing}). Its clock ({@link State#gap}) runs at one steady pace, and what its pull does goes by that; but where it's seen, out there and in the
 * sky, it hangs back and rushes in at the end ({@link State#off}). Its world goes on round its orbit all the while, and it follows.</li>
 * <li><b>What it is</b> ({@link Kind}, Andy: "either, rolled each time"): a living world like ours, with lights on its
 * night side, or a dead one that a tyrant has harnessed.</li>
 * <li><b>Counted in play.</b> Its clock only runs with someone on the server.</li>
 * </ul>
 * Beams push it away and big blasts break it ({@link Blows}), or it can be come down on ({@link Landing}); any of them ends
 * it ({@link Endings}). As it closes in it sends down {@link Raids}, and a {@link StarGun great gun} answers. If nothing does, the world it
 * falls on is gone ({@link LostWorlds}). One comes every so often by itself ({@link Comings}), and the empowered answer it unasked
 * ({@link Answer}). Operators bring one with {@code /incursion}. The client is told of it
 * now and then ({@link Sync}) and works out the rest itself ({@link #seen}). All the while its pull turns gravity over on
 * the world under it, a little more each day ({@link Upfall}).
 * Now and then a second one falls while the first still does ({@link Pace#two}), on another of ours: each has its own clock and its
 * own end ({@link Falls}).
 */
public final class Incursion {
	// ---- tuning ----
	private static final long DAY = 24000L;
	/** How far off the face of its target it starts (blocks of deep space), and how long it takes to come all the way (ticks of play). */
	public static final double FAR = 2600.0;
	static final long TICKS = 4 * DAY;
	/** Blocks nearer each tick. */
	public static final double PACE = FAR / TICKS;
	/** It hangs back and then rushes in (Andy's pick, 2026-12-31): out there it has come as much of its way as its share of the time, to this. Half its time gone, it has come less than a fifth. */
	static final double RUSH = 2.5;
	/** It is closing in, and no longer only seen, from this near. */
	public static final double CLOSING = FAR / 2.0;
	/** Its size (radius, blocks): its target's own, but at least this. */
	static final double LEAST_RADIUS = 80.0;
	/** Out from the sun, turned up to this far either way (radians), and rising this much. */
	static final double MOST_TURN = 0.7, RISE = 0.18;
	/** It passes the other worlds with this much room (blocks), looked for this many times over. */
	static final double ROOM = 20.0;
	static final int CLEAR_PASSES = 8;
	/** How often its clock is moved on, and how often the clients are told (ticks). */
	private static final int EVERY = 20, SYNC_EVERY = 100;
	/** While it's being fought, how often the clients are told (ticks). */
	private static final int FOUGHT_EVERY = 5;
	/** How high it hangs in its target's sky when it first shows and as it touches (degrees above the horizon). */
	static final double LOW = 24.0, HIGH = 68.0;
	/** Leaving it, you come out this far off its face (blocks). */
	private static final double BESIDE = 30.0;

	/** What is falling. */
	public enum Kind {
		/** Another world like ours, alive. */
		LIVING,
		/** A dead world with a tyrant's army on it. */
		DEAD,
		/** Our own world's burnt double ({@code wroth.Wroth}), now and then. */
		WROTH,
		/** A silent world already stripped bare by raiders who ride incursions from world to world. */
		STRIPPED;

		static Kind of(int index) {
			return index >= 0 && index < values().length ? values()[index] : LIVING;
		}
	}

	/** No world is falling. */
	public static final int NONE = SpaceFlight.NONE;

	/**
	 * One as it stands: the world it falls on (a pod destination, or {@link SpaceFlight#HOME}; {@link #NONE} for none), what it
	 * is, how far off that world's face its own still would be at one steady pace (its clock: {@link #off} is how far it really is), which way it comes from (radians, turned from straight out), and how
	 * much of the pushing and of the breaking is done (0-1 each; at 1 it's over).
	 */
	public record State(int target, int kind, double gap, double turn, float pushed, float cracked) {
		public static final State QUIET = new State(NONE, 0, FAR, 0.0, 0.0F, 0.0F);
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("target").forGetter(State::target),
			Codec.INT.optionalFieldOf("kind", 0).forGetter(State::kind),
			Codec.DOUBLE.optionalFieldOf("gap", FAR).forGetter(State::gap),
			Codec.DOUBLE.optionalFieldOf("turn", 0.0).forGetter(State::turn),
			Codec.FLOAT.optionalFieldOf("pushed", 0.0F).forGetter(State::pushed),
			Codec.FLOAT.optionalFieldOf("cracked", 0.0F).forGetter(State::cracked)).apply(i, State::new));
		static final StreamCodec<RegistryFriendlyByteBuf, State> STREAM = StreamCodec.of(
			(buf, s) -> {
				// (none of ours is under NONE, so from there up it's never negative)
				buf.writeVarInt(s.target - NONE);
				buf.writeVarInt(s.kind);
				buf.writeDouble(s.gap);
				buf.writeDouble(s.turn);
				buf.writeFloat(s.pushed);
				buf.writeFloat(s.cracked);
			},
			buf -> new State(buf.readVarInt() + NONE, buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat()));

		public boolean on() {
			return this.target != NONE;
		}

		public Kind what() {
			return Kind.of(this.kind);
		}

		/** How near it is: 0 when it first shows, 1 when the two worlds touch. */
		public float near() {
			return (float) Mth.clamp(1.0 - this.gap / FAR, 0.0, 1.0);
		}

		/** How far off that world's face its own really is now (blocks of deep space). */
		public double off() {
			return Incursion.off(this.gap);
		}

		/** Whether it is past the days of warning and closing in. */
		public boolean closing() {
			return on() && this.gap <= CLOSING;
		}

		/** Its size in deep space (radius, blocks). */
		public double radius() {
			return Math.max(LEAST_RADIUS, SpaceFlight.size(this.target));
		}

		State at(double gap) {
			return new State(this.target, this.kind, gap, this.turn, this.pushed, this.cracked);
		}

		/** Fought: pushed and cracked this much altogether. */
		State fought(float pushed, float cracked) {
			return new State(this.target, this.kind, this.gap, this.turn, pushed, cracked);
		}
	}

	/** Server → client: every falling world as it stands, and the worlds that are gone ({@link LostWorlds}, a bit each), how many worlds' stars are out ({@link Pace#out}), and whether the lands have joined. */
	public record Sync(List<State> states, int lost, int out, boolean joined) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("incursion"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.states.size());
				p.states.forEach(s -> State.STREAM.encode(buf, s));
				buf.writeInt(p.lost);
				buf.writeVarInt(p.out);
				buf.writeBoolean(p.joined);
			},
			buf -> {
				int many = buf.readVarInt();
				List<State> states = new ArrayList<>();
				for (int i = 0; i < many; i++) {
					states.add(State.STREAM.decode(buf));
				}
				return new Sync(List.copyOf(states), buf.readInt(), buf.readVarInt(), buf.readBoolean());
			});

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	/** The client's: what the server last said, moved on by itself between times. */
	private static volatile List<State> seen = List.of();
	/** The server's, for {@link #now}. */
	private static volatile List<State> live = List.of();
	/** Whether any has been fought since the clients were last told. */
	private static boolean fought;

	private Incursion() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Incursion::tick);
		Endings.init();
		Unmarked.init();
		Upfall.init();
		Landing.init();
		LastIncursion.init();
		HeartShard.init();
		Footprint.init();
		WorldBomb.init();
		Ferry.init();
		StarGun.init();
		Raids.init();
		Answer.init();
		Lifts.init();
		Wroth.init();
		com.jaymospowers.power.zfighter.others.Others.init();
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, sync(server)));
		ServerLifecycleEvents.SERVER_STARTED.register(Falls::old);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			seen = List.of();
			live = List.of();
			fought = false;
			Upfall.forget();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> IncursionCommand.register(dispatcher));
	}

	// ---------------------------------------------------------------- how it stands

	/** How long till the next one appears (ticks somebody plays); a very long time while nobody has been to another planet. */
	public static int due(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(Comings.DUE, Integer.MAX_VALUE);
	}

	/** Every falling world as the server has it. */
	public static List<State> all(MinecraftServer server) {
		return Falls.all(server).stream().map(Falls.Fall::state).toList();
	}

	/** The one that will be here soonest; {@link State#QUIET} with none falling. */
	public static State state(MinecraftServer server) {
		State found = State.QUIET;
		for (Falls.Fall fall : Falls.all(server)) {
			if (!found.on() || fall.state().gap < found.gap) {
				found = fall.state();
			}
		}
		return found;
	}

	/** The one falling on {@code world}, or {@link State#QUIET}. */
	public static State state(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		return fall == null ? State.QUIET : fall.state();
	}

	/** The one falling on {@code level}, or {@link State#QUIET}. */
	public static State on(ServerLevel level) {
		// (asked for every body on it every tick: nothing is made)
		for (Falls.Fall fall : Falls.all(level.getServer())) {
			if (level(level.getServer(), fall.state().target) == level) {
				return fall.state();
			}
		}
		return State.QUIET;
	}

	/** The one that whoever is at {@code at} in {@code level} has to do with: they're on it, or under it, or out in the dark with it the nearest; else {@link State#QUIET}. */
	public static State about(ServerLevel level, Vec3 at) {
		if (Landing.on(level)) {
			return Landing.at(level, at);
		}
		if (level.dimension() != SpaceFlight.DEEP_SPACE) {
			return on(level);
		}
		State found = State.QUIET;
		double best = Double.MAX_VALUE;
		for (State state : all(level.getServer())) {
			Vec3 centre = centre(state);
			double off = centre == null ? Double.MAX_VALUE : at.distanceTo(centre) - state.radius();
			if (off < best) {
				best = off;
				found = state;
			}
		}
		return found;
	}

	/** {@code state} is how the one falling on its world stands now. */
	static void set(MinecraftServer server, State state) {
		Falls.change(server, state.target, f -> f.with(state));
		tell(server);
	}

	/** It's been fought: kept, and told to the clients soon ({@link #FOUGHT_EVERY}). */
	static void fought(MinecraftServer server, State state) {
		Falls.change(server, state.target, f -> f.with(state));
		fought = true;
	}

	/** Every falling world as whichever side is asking last had them: the server's once a second, or the client's ({@code pod.SpacePlaces}, which both read). */
	public static List<State> now() {
		return seen.isEmpty() ? live : seen;
	}

	/** The one falling on {@code world}, as {@link #now()} has it. */
	public static State now(int world) {
		return of(now(), world);
	}

	/** The client's falling worlds. */
	public static List<State> seen() {
		return seen;
	}

	/** The client's, falling on {@code level}; or {@link State#QUIET}. */
	public static State seen(Level level) {
		for (State state : seen) {
			if (FallingSky.on(level, state.target)) {
				return state;
			}
		}
		return State.QUIET;
	}

	private static State of(List<State> states, int world) {
		for (State state : states) {
			if (state.target == world) {
				return state;
			}
		}
		return State.QUIET;
	}

	/** (Client) What the server says of them, of the worlds gone, and of the stars. */
	public static void seen(List<State> states, int lost, int out) {
		seen = states;
		Pace.seen(out);
		LostWorlds.seenAll(lost);
	}

	/** (Client, every tick the game runs) On a little further, as the server has it. */
	public static void drift() {
		if (!seen.isEmpty()) {
			seen = seen.stream().map(s -> s.at(Math.max(0.0, s.gap - PACE))).toList();
		}
	}

	// ---------------------------------------------------------------- where it is

	/** How far off it is with {@code gap} left on its clock. (Pushed out past where it began, it's as far off as it says.) */
	static double off(double gap) {
		return gap <= 0.0 || gap >= FAR ? gap : FAR * (1.0 - Math.pow(1.0 - gap / FAR, RUSH));
	}

	/** Where {@code state}'s falling world hangs in deep space now, or null when there's none (or no such world of ours). */
	public static @Nullable Vec3 centre(State state) {
		return centre(state, state.off());
	}

	/** Where it would hang {@code from} blocks off that world's face. */
	public static @Nullable Vec3 centre(State state, double from) {
		Vec3 target = state.on() ? SpaceFlight.centre(state.target) : null;
		if (target == null) {
			return null;
		}
		double off = SpaceFlight.size(state.target) + from + state.radius();
		return target.add(clear(state, target, way(state, target, off).scale(off), off));
	}

	/**
	 * {@code out} (from the middle of the world it falls on, {@code off} long) lifted or lowered, keeping its length, to pass over
	 * or under every other world it would cut through on its way in, by {@link #ROOM} blocks.
	 */
	private static Vec3 clear(State state, Vec3 target, Vec3 out, double off) {
		for (int pass = 0; pass < CLEAR_PASSES; pass++) {
			boolean moved = false;
			for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
				Vec3 other = world == state.target ? null : SpaceFlight.centre(world);
				if (other == null) {
					continue;
				}
				Vec3 from = target.add(out).subtract(other);
				double least = SpaceFlight.size(world) + state.radius() + ROOM, flat = from.x * from.x + from.z * from.z;
				if (flat + from.y * from.y >= least * least) {
					continue;
				}
				double rise = Math.sqrt(least * least - flat) * (from.y < 0.0 ? -1.0 : 1.0);
				out = out.add(0.0, rise - from.y, 0.0);
				out = out.scale(off / out.length());
				moved = true;
			}
			if (!moved) {
				break;
			}
		}
		return out;
	}

	/**
	 * The way out to it from the middle of the world it falls on (unit), {@code off} away. Falling on home, it hangs the way it hangs
	 * in home's sky ({@link #sky(State)}), as seen from just off the top of home: fly up at it, and it's there. On any other it's
	 * the way {@link #way(State, Vec3)} has it.
	 */
	private static Vec3 way(State state, Vec3 target, double off) {
		if (state.target != SpaceFlight.HOME) {
			return way(state, target);
		}
		Vec3 eye = SpaceFlight.homeExit(0.0, 0.0).subtract(target), sky = sky(state);
		double along = eye.dot(sky);
		return eye.add(sky.scale(-along + Math.sqrt(along * along - eye.lengthSqr() + off * off))).scale(1.0 / off);
	}

	/**
	 * The way out to it from the middle of a far world it falls on (unit): away from whatever that world goes round (the sun; for
	 * a moon, its own planet, so it never falls through that), turned a little to one side and rising.
	 */
	static Vec3 way(State state, Vec3 target) {
		Vec3 round = state.target == ZFighterSpace.MOON ? SpaceFlight.homeCentre()
			: state.target == ZFighterSpace.VERDANT ? SpaceFlight.centre(ZFighterSpace.GIANT) : com.jaymospowers.power.zfighter.farshore.FarShore.sun(target);
		Vec3 out = round == null ? target : target.subtract(round);
		double length = Math.sqrt(out.x * out.x + out.z * out.z);
		double x = length < 1.0E-3 ? 1.0 : out.x / length, z = length < 1.0E-3 ? 0.0 : out.z / length;
		double c = Math.cos(state.turn), s = Math.sin(state.turn);
		return new Vec3(x * c - z * s, RISE, x * s + z * c).normalize();
	}

	/** Out in the dark just off it, on its far side from the world it falls on; or null. */
	static @Nullable Vec3 beside(State state) {
		Vec3 centre = centre(state), target = SpaceFlight.centre(state.target);
		return centre == null || target == null ? null : centre.add(centre.subtract(target).normalize().scale(state.radius() + BESIDE));
	}

	/** The way to it in its target's sky (unit): it climbs as it comes. */
	public static Vec3 sky(State state) {
		double e = Math.toRadians(Mth.lerp((double) state.near() * state.near(), LOW, HIGH)), a = Math.PI * 1.25 + state.turn;
		return new Vec3(Math.cos(e) * Math.cos(a), Math.sin(e), Math.cos(e) * Math.sin(a));
	}

	/** The way to it for somebody at {@code at} up in home's high sky, which has {@code settled} this far ({@link SpaceView#settled}): from there on up it's where it will be out in deep space. */
	public static Vec3 sky(State state, double settled, Vec3 at) {
		Vec3 centre = settled > 0.0 && state.target == SpaceFlight.HOME ? centre(state) : null;
		return centre == null ? sky(state) : SpaceView.between(sky(state), SpaceView.seen(at.x, at.z, centre, state.radius()), settled);
	}

	/** How much of the sky it takes from there (half its width, radians). */
	public static double halfWidth(State state, double settled, Vec3 at) {
		Vec3 centre = settled > 0.0 && state.target == SpaceFlight.HOME ? centre(state) : null;
		return centre == null ? halfWidth(state) : Mth.lerp(settled, halfWidth(state),
			SpaceView.halfWidth(centre, state.radius(), SpaceView.off(SpaceView.facing(at.x, at.z, centre, state.radius()))));
	}

	/** How much of the sky it takes seen from the ground of the world it falls on: half its width (radians). */
	public static double halfWidth(State state) {
		double radius = state.radius();
		return Math.asin(Mth.clamp(radius / (radius + Math.max(0.0, state.off())), 0.0, 1.0));
	}

	// ---------------------------------------------------------------- its clock

	/** One comes, over {@code target} (a pod destination, or {@link SpaceFlight#HOME}). False while the Parthenon has hold of a world, when one falls there already or there's no such world, when there are {@link Falls#MOST}, or for a second Wroth: there's only the one. */
	public static boolean begin(MinecraftServer server, int target, Kind kind) {
		List<State> all = all(server);
		if (all.size() >= Falls.MOST || com.jaymospowers.power.zfighter.parthenon.Parthenon.holding(server) || LastIncursion.active(server) || state(server, target).on() || SpaceFlight.centre(target) == null || LostWorlds.is(server, target)
			|| kind == Kind.WROTH && all.stream().anyMatch(s -> s.what() == Kind.WROTH)) {
			return false;
		}
		double turn = (server.overworld().getRandom().nextDouble() * 2.0 - 1.0) * MOST_TURN;
		Falls.add(server, new Falls.Fall(new State(target, kind.ordinal(), FAR, turn, 0.0F, 0.0F), Landing.fresh(server), Map.of(), Map.of(), 0, Parley.Talks.NONE, Map.of()));
		tell(server);
		toll(server, target, 0.5F);
		word(server, target, "seen");
		return true;
	}

	/** The Wroth is brought down on {@code target} by somebody who's beaten it ({@code wroth.WrothWorlds}): the days of warning are gone already. Never while another falls. */
	public static boolean bring(MinecraftServer server, int target) {
		if (falling(server) || !begin(server, target, Kind.WROTH)) {
			return false;
		}
		unwarned(server, target);
		return true;
	}

	/** The one that has just come over {@code target} is all but closing in: nobody saw it in time ({@link Pace#sudden}). */
	static void unwarned(MinecraftServer server, int target) {
		set(server, state(server, target).at(CLOSING + PACE * EVERY));
	}

	/** Whether a world is falling on one of ours (Jaymo's Kingdoms asks, by name). */
	public static boolean falling(MinecraftServer server) {
		return !Falls.all(server).isEmpty();
	}

	/** The one falling on {@code target} is gone. */
	static void end(MinecraftServer server, int target) {
		State state = state(server, target);
		if (!state.on()) {
			return;
		}
		com.jaymospowers.power.zfighter.wroth.WrothWorlds.over(server, target, false, state.what() == Kind.WROTH);
		Falls.remove(server, target);
		if (target == SpaceFlight.HOME) {
			LastIncursion.clearActive(server);
		}
		tell(server);
		StarGun.rest(server, target);
	}

	/** Every one of them is gone. */
	static void end(MinecraftServer server) {
		all(server).forEach(s -> end(server, s.target));
	}

	private static void tick(MinecraftServer server) {
		Upfall.tick(server);
		LostWorlds.tick(server);
		Landing.tick(server);
		Parley.tick(server);
		Unmarked.tick(server);
		Charge.tick(server);
		Survivor.tick(server);
		Raids.tick(server);
		Answer.tick(server);
		all(server).forEach(s -> Lifts.tick(server, s));
		Comings.tick(server);
		if (fought && server.getTickCount() % FOUGHT_EVERY == 0) {
			fought = false;
			tell(server);
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		live = all(server);
		if (!server.getPlayerList().getPlayers().isEmpty()) {
			for (State s : live) {
				// (the end of one never touches the other, but an operator's may have taken it)
				if (state(server, s.target).on()) {
					nearer(server, state(server, s.target));
				}
			}
		}
	}

	/** One of them, on by another second. */
	private static void nearer(MinecraftServer server, State s) {
		boolean was = s.closing();
		// (the Farwatch may slow it, hold it, or wind it back)
		State now = s.at(Math.clamp(s.gap - PACE * EVERY * FarwatchMeetings.pace(server, s.target, s.near(), EVERY) + FarwatchMeetings.woundBack(server, s.target, s.near()) * FAR, 0.0, FAR));
		if (now.gap <= 0.0) {
			if (Answer.holds(server, now)) {
				// the empowered stopped it by themselves, at the last
				Endings.pushedAway(server, now);
			} else {
				Endings.struck(server, now);
			}
			return;
		}
		Falls.change(server, now.target, f -> f.with(now));
		if (s.near() < Upfall.Stage.FOLK.from && now.near() >= Upfall.Stage.FOLK.from) {
			FarwatchMeetings.lastDay(server, now.target);
		}
		if (!was && now.closing()) {
			toll(server, now.target, 1.0F);
			word(server, now.target, "closing");
			FarwatchMeetings.closing(server, now.target);
			tell(server);
		} else if (server.getTickCount() % SYNC_EVERY == 0) {
			tell(server);
		}
	}

	private static Sync sync(MinecraftServer server) {
		return new Sync(all(server), LostWorlds.all(server), Pace.out(server), com.jaymospowers.power.zfighter.pangaea.PangaeaView.round() != 0);
	}

	/** Every client is told how things stand. */
	public static void tell(MinecraftServer server) {
		Sync sync = sync(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, sync);
		}
	}

	/**
	 * What's become of one of the Far Shore's worlds, or another Overworld by a sun of its own, told to everyone who has been out there,
	 * wherever they are now: it's too far off to be seen from home. The Farwatch's post writes to them ({@link #written}).
	 */
	static void word(MinecraftServer server, int target, String what) {
		com.jaymospowers.power.zfighter.others.OtherSun other = com.jaymospowers.power.zfighter.others.OtherSun.of(target);
		if (other != null) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (other.been(player) && !written(player, "other_sun", what.equals("dark") ? "lost" : what, target)) {
					player.sendSystemMessage(Component.translatable("message.jaymospowers.incursion.other_sun." + (what.equals("dark") ? "lost" : what),
						Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[target].key())).withStyle(ChatFormatting.RED));
				}
			}
			return;
		}
		if (!ShoreWorld.is(target)) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (FarShore.been(player) && !written(player, "shore", what, target)) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.incursion.shore." + what, Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[target].key()))
					.withStyle(ChatFormatting.RED));
			}
		}
	}

	/** The Farwatch's post has written to {@code player} of it (Jaymo's Kingdoms' {@code SkyLetters}); without Kingdoms there are no letters, and it's a line in chat. */
	private static boolean written(ServerPlayer player, String kind, String what, int target) {
		return com.jaymospowers.compat.KingdomsCompat.call("SkyLetters", "post", new Class<?>[] {ServerPlayer.class, String.class, String.class, Component.class}, false,
			player, kind, what, SkyWatch.name(target)) instanceof Boolean written && written;
	}

	/** A long low note, felt by everyone on the world it's falling on. */
	private static void toll(MinecraftServer server, int target, float volume) {
		ServerLevel level = level(server, target);
		if (level == null) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			level.playSound(null, p.getX(), p.getY() + 16.0, p.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.AMBIENT, 4.0F * volume, 0.5F);
		}
	}

	/** The level of the world {@code target} (the Overworld for {@link SpaceFlight#HOME}), or null. */
	static @Nullable ServerLevel level(MinecraftServer server, int target) {
		if (target == SpaceFlight.HOME) {
			return server.overworld();
		}
		return target >= 0 && target < ZFighterSpace.DESTS.length ? server.getLevel(ZFighterSpace.DESTS[target].level()) : null;
	}
}
