package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farwatch.FarwatchMeetings;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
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
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An incursion: another world falling out of the dark onto one of ours (Andy's picks, 2026-12-25, after Davitotty1's
 * Incursions: Colliding Worlds, with their leave; {@code docs/Incursions-Plan.md}). This is the falling world itself: which
 * of ours it is falling on, how far off it still is, and where that puts it in deep space ({@link SpaceFlight#DEEP_SPACE}).
 * <ul>
 * <li><b>Its way in.</b> It starts {@link #FAR} blocks off the face of the world it falls on, out on the side away from the
 * sun, and comes on at one steady pace for {@link #TICKS} of play (Andy: "about 80 minutes": two days of warning, then two of
 * closing in, {@link #closing}). Its world goes on round its orbit all the while, and it follows.</li>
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
 */
public final class Incursion {
	// ---- tuning ----
	private static final long DAY = 24000L;
	/** How far off the face of its target it starts (blocks of deep space), and how long it takes to come all the way (ticks of play). */
	public static final double FAR = 2600.0;
	static final long TICKS = 4 * DAY;
	/** Blocks nearer each tick. */
	static final double PACE = FAR / TICKS;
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
		WROTH;

		static Kind of(int index) {
			return index >= 0 && index < values().length ? values()[index] : LIVING;
		}
	}

	/** No world is falling. */
	public static final int NONE = SpaceFlight.NONE;

	/**
	 * One as it stands: the world it falls on (a pod destination, or {@link SpaceFlight#HOME}; {@link #NONE} for none), what it
	 * is, how far off that world's face its own still is, which way it comes from (radians, turned from straight out), and how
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

	/** Server → client: the falling world as it stands, and the worlds that are gone ({@link LostWorlds}, a bit each), and how many worlds' stars are out ({@link Pace#out}). */
	public record Sync(State state, int lost, int out) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("incursion"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				// (none of ours is under NONE, so from there up it's never negative)
				buf.writeVarInt(p.state.target - NONE);
				buf.writeVarInt(p.state.kind);
				buf.writeDouble(p.state.gap);
				buf.writeDouble(p.state.turn);
				buf.writeFloat(p.state.pushed);
				buf.writeFloat(p.state.cracked);
				buf.writeInt(p.lost);
				buf.writeVarInt(p.out);
			},
			buf -> new Sync(new State(buf.readVarInt() + NONE, buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat()), buf.readInt(), buf.readVarInt()));

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	/** Kept with the world (on the Overworld). */
	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("incursion"), b -> b.persistent(State.CODEC));

	/** The client's: what the server last said, moved on by itself between times. */
	private static volatile State seen = State.QUIET;
	/** The server's, for {@link #now}. */
	private static volatile State live = State.QUIET;
	/** Whether it has been fought since the clients were last told. */
	private static boolean fought;

	private Incursion() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Incursion::tick);
		Endings.init();
		Upfall.init();
		Landing.init();
		Ferry.init();
		StarGun.init();
		Raids.init();
		Answer.init();
		Lifts.init();
		Wroth.init();
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, new Sync(state(server), LostWorlds.all(server), Pace.out(server))));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			seen = State.QUIET;
			live = State.QUIET;
			Upfall.forget();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> IncursionCommand.register(dispatcher));
	}

	// ---------------------------------------------------------------- how it stands

	/** How long till the next one appears (ticks somebody plays); a very long time while nobody has been to another planet. */
	public static int due(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(Comings.DUE, Integer.MAX_VALUE);
	}

	/** The falling world as the server has it. */
	public static State state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.QUIET);
	}

	static void set(MinecraftServer server, State state) {
		server.overworld().setAttached(STATE, state);
		tell(server, state);
	}

	/** It's been fought: kept, and told to the clients soon ({@link #FOUGHT_EVERY}). */
	static void fought(MinecraftServer server, State state) {
		server.overworld().setAttached(STATE, state);
		fought = true;
	}

	/** The falling world as whichever side is asking last had it: the server's once a second, or the client's ({@code pod.SpacePlaces}, which both read). */
	public static State now() {
		return seen.on() ? seen : live;
	}

	/** The client's falling world. */
	public static State seen() {
		return seen;
	}

	/** (Client) What the server says of it, of the worlds gone, and of the stars. */
	public static void seen(State state, int lost, int out) {
		seen = state;
		Pace.seen(out);
		LostWorlds.seenAll(lost);
	}

	/** (Client, every tick the game runs) On a little further, as the server has it. */
	public static void drift() {
		State s = seen;
		if (s.on()) {
			seen = s.at(Math.max(0.0, s.gap - PACE));
		}
	}

	// ---------------------------------------------------------------- where it is

	/** Where {@code state}'s falling world hangs in deep space now, or null when there's none (or no such world of ours). */
	public static @Nullable Vec3 centre(State state) {
		Vec3 target = state.on() ? SpaceFlight.centre(state.target) : null;
		if (target == null) {
			return null;
		}
		double off = SpaceFlight.size(state.target) + state.gap + state.radius();
		return target.add(clear(state, target, way(state, target).scale(off), off));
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
	 * The way out to it from the middle of the world it falls on (unit): away from whatever that world goes round (the sun; for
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
		return centre == null || target == null ? null : centre.add(way(state, target).scale(state.radius() + BESIDE));
	}

	/** The way to it in its target's sky (unit): it climbs as it comes. */
	public static Vec3 sky(State state) {
		double e = Math.toRadians(Mth.lerp((double) state.near() * state.near(), LOW, HIGH)), a = Math.PI * 1.25 + state.turn;
		return new Vec3(Math.cos(e) * Math.cos(a), Math.sin(e), Math.cos(e) * Math.sin(a));
	}

	/** How much of the sky it takes seen from the ground of the world it falls on: half its width (radians). */
	public static double halfWidth(State state) {
		double radius = state.radius();
		return Math.asin(Mth.clamp(radius / (radius + Math.max(0.0, state.gap)), 0.0, 1.0));
	}

	// ---------------------------------------------------------------- its clock

	/** One comes, over {@code target} (a pod destination, or {@link SpaceFlight#HOME}). False when one is on already or there's no such world. */
	public static boolean begin(MinecraftServer server, int target, Kind kind) {
		if (state(server).on() || SpaceFlight.centre(target) == null || LostWorlds.is(server, target)) {
			return false;
		}
		double turn = (server.overworld().getRandom().nextDouble() * 2.0 - 1.0) * MOST_TURN;
		set(server, new State(target, kind.ordinal(), FAR, turn, 0.0F, 0.0F));
		Landing.fresh(server);
		toll(server, target, 0.5F);
		word(server, target, "seen");
		return true;
	}

	/** The Wroth is brought down on {@code target} by somebody who's beaten it ({@code wroth.WrothWorlds}): the days of warning are gone already. */
	public static boolean bring(MinecraftServer server, int target) {
		if (!begin(server, target, Kind.WROTH)) {
			return false;
		}
		unwarned(server);
		return true;
	}

	/** The one that has just come is all but closing in: nobody saw it in time ({@link Pace#sudden}). */
	static void unwarned(MinecraftServer server) {
		set(server, state(server).at(CLOSING + PACE * EVERY));
	}

	/** Whether a world is falling on one of ours (Jaymo's Kingdoms asks, by name). */
	public static boolean falling(MinecraftServer server) {
		return state(server).on();
	}

	/** It's gone. */
	static void end(MinecraftServer server) {
		int target = state(server).target();
		com.jaymospowers.power.zfighter.wroth.WrothWorlds.over(server, target, false);
		server.overworld().removeAttached(Blows.DEEDS);
		server.overworld().removeAttached(Aftermath.BREAKERS);
		set(server, State.QUIET);
		StarGun.rest(server, target);
	}

	private static void tick(MinecraftServer server) {
		Upfall.tick(server);
		LostWorlds.tick(server);
		Landing.tick(server);
		Raids.tick(server);
		Answer.tick(server);
		Lifts.tick(server, state(server));
		Comings.tick(server);
		if (fought && server.getTickCount() % FOUGHT_EVERY == 0) {
			fought = false;
			tell(server, state(server));
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		State s = state(server);
		live = s;
		if (!s.on() || server.getPlayerList().getPlayers().isEmpty()) {
			return;
		}
		boolean was = s.closing();
		// (the Farwatch may slow it, hold it, or wind it back)
		State now = s.at(Math.clamp(s.gap - PACE * EVERY * FarwatchMeetings.pace(server, s.near(), EVERY) + FarwatchMeetings.woundBack(server, s.near()) * FAR, 0.0, FAR));
		if (now.gap <= 0.0) {
			if (Answer.holds(server, now)) {
				// the empowered stopped it by themselves, at the last
				Endings.pushedAway(server, now);
			} else {
				Endings.struck(server, now);
			}
			return;
		}
		server.overworld().setAttached(STATE, now);
		if (s.near() < Upfall.Stage.FOLK.from && now.near() >= Upfall.Stage.FOLK.from) {
			FarwatchMeetings.lastDay(server);
		}
		if (!was && now.closing()) {
			toll(server, now.target, 1.0F);
			word(server, now.target, "closing");
			FarwatchMeetings.closing(server);
			tell(server, now);
		} else if (server.getTickCount() % SYNC_EVERY == 0) {
			tell(server, now);
		}
	}

	private static void tell(MinecraftServer server, State state) {
		Sync sync = new Sync(state, LostWorlds.all(server), Pace.out(server));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, sync);
		}
	}

	/**
	 * What's become of one of the Far Shore's worlds, told to everyone who has been out there, wherever they are now: it's too far off to
	 * be seen from home.
	 */
	static void word(MinecraftServer server, int target, String what) {
		if (!ShoreWorld.is(target)) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (FarShore.been(player)) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.incursion.shore." + what, Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[target].key()))
					.withStyle(ChatFormatting.RED));
			}
		}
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
