package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.ZFighterSpaceMissions;
import com.jaymospowers.power.zfighter.incursion.Comings;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
 * The Parthenon (Andy's picks, 2026-12-29): a star made of wrecks. It was one small part off a ship, made to mend whatever it was
 * fixed to; fixed to nothing, it mended wreck to wreck till it was the size of a moon, and it has what's left of the Iron-Master in
 * it. It takes hold of a living world for the heat in it, one after another, and leaves each one grey.
 * <ul>
 * <li><b>When.</b> {@link #FIRST_DAYS} days of play after somebody has settled Rustfall, freed or taken. It never comes while another
 * world is falling ({@link Incursion}), and none falls while it has hold of one.</li>
 * <li><b>Where.</b> Rustfall, Glacia, Cinder or the Verdant World ({@link #WORLDS}), whichever; never one that's gone.</li>
 * <li><b>How long.</b> {@link #HOLD_DAYS} days, the land going greyer every one of them ({@link GreyLand}). Then it lets go and takes
 * the next, a size bigger, till there's none it hasn't had; and then it goes back out into the dark for {@link #AGAIN_DAYS} days.
 * What it left grows back by itself.</li>
 * <li><b>Counted in play.</b> Its clock only runs with someone on the server.</li>
 * </ul>
 * The client is told of it now and then ({@link Sync}) and counts on by itself ({@link #seen}). Operators bring it with {@code /parthenon}.
 * <p>
 * Its name in the game is Perfection (Andy, 2026-12-30: "Change the parthenon name to Perfection"); the code keeps the name it was built under.
 */
public final class Parthenon {
	// ---- tuning ----
	static final int DAY = 24000;
	/** Days of play from Rustfall being settled till it first comes, from one world to the next, after the last of them, and after it's been stopped. */
	static final int FIRST_DAYS = 10, BETWEEN_DAYS = 1, AGAIN_DAYS = 40, STOPPED_DAYS = 60;
	/** Days it holds a world, and how long it's seen coming in first (ticks). */
	public static final int HOLD_DAYS = 20;
	static final int HOLD = HOLD_DAYS * DAY, ARRIVE = DAY / 2;
	/** The living worlds it may take. */
	static final int[] WORLDS = {ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.VERDANT};
	/** How big it is in deep space (radius, blocks), and how much bigger for each world it has had. */
	static final double RADIUS = 52.0, GROWS = 14.0;
	/** How far off its world's face it hangs once it has hold, and how far off it's first seen (blocks). */
	static final double GAP = 36.0, FROM = 1500.0;
	/** Out from the sun, turned up to this far either way (radians). */
	private static final double MOST_TURN = 0.7;
	/** How wide it looks from the ground (degrees, half): coming in, holding, and more for each world it has had; and how high it hangs. */
	private static final double WIDE_FROM = 1.0, WIDE = 12.0, WIDE_MORE = 3.0, HIGH = 52.0;
	/** How often its clock is moved on, and how often the clients are told (ticks). */
	private static final int EVERY = 20, SYNC_EVERY = 200;
	/** How often it's heard from the ground of the world it holds (ticks). */
	private static final int HUM_EVERY = 500;
	/** From this many days in, nothing on the world it holds grows. */
	static final int BARREN_DAY = 14;

	/** It holds nothing. */
	public static final int NONE = SpaceFlight.NONE;

	/**
	 * How it stands: how long till it comes (ticks of play; under 0 while nothing has set it off), the world it has hold of ({@link
	 * #NONE} for none), how long it has had it (under 0 while it's still coming in), how many it has had before this one since it came,
	 * and which (a bit each, by their place in {@link #WORLDS}), which way it hangs, how many times it has taken hold in all (so nothing
	 * of one hold is taken for another's), and whether the cry for help from this one has been heard and found.
	 */
	public record Star(int due, int world, int held, int visits, int had, double turn, int hold, boolean found) {
		public static final Star QUIET = new Star(-1, NONE, 0, 0, 0, 0.0, 0, false);
		static final Codec<Star> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("due", -1).forGetter(Star::due),
			Codec.INT.optionalFieldOf("world", NONE).forGetter(Star::world),
			Codec.INT.optionalFieldOf("held", 0).forGetter(Star::held),
			Codec.INT.optionalFieldOf("visits", 0).forGetter(Star::visits),
			Codec.INT.optionalFieldOf("had", 0).forGetter(Star::had),
			Codec.DOUBLE.optionalFieldOf("turn", 0.0).forGetter(Star::turn),
			Codec.INT.optionalFieldOf("hold", 0).forGetter(Star::hold),
			Codec.BOOL.optionalFieldOf("found", false).forGetter(Star::found)).apply(i, Star::new));
		static final StreamCodec<RegistryFriendlyByteBuf, Star> STREAM = StreamCodec.of(
			(buf, s) -> {
				// (none of ours is under NONE, so from there up it's never negative)
				buf.writeVarInt(s.world - NONE);
				buf.writeInt(s.held);
				buf.writeVarInt(s.visits);
				buf.writeDouble(s.turn);
			},
			buf -> new Star(-1, buf.readVarInt() + NONE, buf.readInt(), buf.readVarInt(), 0, buf.readDouble(), 0, false));

		/** Whether it's over one of our worlds: coming in, or with hold of it. */
		public boolean on() {
			return this.world != NONE;
		}

		/** Whether it has hold of its world, and isn't still coming in. */
		public boolean holds() {
			return on() && this.held >= 0;
		}

		/** Which day of its hold it is, from 1. */
		public int day() {
			return Math.min(HOLD_DAYS, Math.max(0, this.held) / DAY + 1);
		}

		/** How far in it has come: 0 when it's first seen, 1 once it has hold. */
		public float near() {
			return this.held >= 0 ? 1.0F : Mth.clamp(1.0F + this.held / (float) ARRIVE, 0.0F, 1.0F);
		}

		/** How much of its world it has drained (0-1). */
		public float drained() {
			return on() ? Mth.clamp(this.held / (float) HOLD, 0.0F, 1.0F) : 0.0F;
		}

		/** Its size in deep space (radius, blocks). */
		public double radius() {
			return RADIUS + GROWS * this.visits;
		}

		Star waits(int due) {
			return new Star(due, this.world, this.held, this.visits, this.had, this.turn, this.hold, this.found);
		}

		Star held(int held) {
			return new Star(this.due, this.world, held, this.visits, this.had, this.turn, this.hold, this.found);
		}

		Star foundOut() {
			return new Star(this.due, this.world, this.held, this.visits, this.had, this.turn, this.hold, true);
		}

		/** Over {@code world} now, still coming in. */
		Star over(int world, double turn) {
			return new Star(0, world, -ARRIVE, this.visits, this.had, turn, this.hold + 1, false);
		}

		/** Done with its world: on to the next in {@code due} ticks. */
		Star onward(int due) {
			return new Star(due, NONE, 0, this.visits + 1, this.had | bit(this.world), 0.0, this.hold, false);
		}

		/** Gone back out into the dark, or in pieces: it starts again from small in {@code due} ticks. */
		Star gone(int due) {
			return new Star(due, NONE, 0, 0, 0, 0.0, this.hold, false);
		}
	}

	/** Server → client: how it stands. */
	public record Sync(Star star) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("parthenon"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec((p, buf) -> Star.STREAM.encode(buf, p.star), buf -> new Sync(Star.STREAM.decode(buf)));

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	/** On the Overworld: how it stands. */
	public static final AttachmentType<Star> STAR = AttachmentRegistry.create(JaymosPowers.id("parthenon"), b -> b.persistent(Star.CODEC));

	/** The client's: what the server last said, counted on by itself between times. */
	private static volatile Star seen = Star.QUIET;
	/** The server's, for {@link #now}. */
	private static volatile Star live = Star.QUIET;

	private Parthenon() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		GreyLand.init();
		Roots.init();
		Copies.init();
		Inside.init();
		SmallStar.init();
		ServerTickEvents.END_SERVER_TICK.register(Parthenon::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, new Sync(at(server))));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> live = at(server));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			seen = Star.QUIET;
			live = Star.QUIET;
			GreyLand.forget();
			Roots.forget();
			Copies.forget();
			Inside.forget();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> ParthenonCommand.register(dispatcher));
	}

	// ---------------------------------------------------------------- how it stands

	public static Star at(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STAR, Star.QUIET);
	}

	/** Whether it's over one of our worlds: nothing else falls meanwhile ({@link Comings}). */
	public static boolean holding(MinecraftServer server) {
		return at(server).on();
	}

	/** It as whichever side is asking last had it: the server's once a second, or the client's ({@code pod.SpacePlaces}, which both read). */
	public static Star now() {
		return seen.on() ? seen : live;
	}

	/** The client's. */
	public static Star seen() {
		return seen;
	}

	/** (Client) What the server says of it. */
	public static void seen(Star star) {
		seen = star;
	}

	/** (Client, every tick the game runs) Counted on, as the server has it. */
	public static void drift() {
		if (seen.on()) {
			seen = seen.held(Math.min(HOLD, seen.held + 1));
		}
	}

	/** Whether nothing grows in {@code level} for it. */
	public static boolean barren(ServerLevel level) {
		// (asked for every chunk every tick: the plainest question first)
		return live.on() && live.held >= BARREN_DAY * DAY && level.dimension() == ZFighterSpace.DESTS[live.world].level();
	}

	static void set(MinecraftServer server, Star star) {
		server.overworld().setAttached(STAR, star);
		live = star;
		tell(server);
	}

	private static void tell(MinecraftServer server) {
		Sync sync = new Sync(at(server));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, sync);
		}
	}

	// ---------------------------------------------------------------- where it is

	/** Where it hangs in deep space now, or null when it's nowhere near. */
	public static @Nullable Vec3 centre(Star star) {
		if (!star.on()) {
			return null;
		}
		// (as a falling world would hang over that world, clear of all the others: only its size and how far off are its own)
		double gap = Mth.lerp((double) star.near(), FROM, GAP) + star.radius() - new Incursion.State(star.world, 0, 0.0, 0.0, 0.0F, 0.0F).radius();
		return Incursion.centre(new Incursion.State(star.world, 0, gap, star.turn, 0.0F, 0.0F), gap);
	}

	/** The way to it in the sky of the world it holds (unit). */
	public static Vec3 sky(Star star) {
		double e = Math.toRadians(HIGH), a = Math.PI * 0.75 + star.turn;
		return new Vec3(Math.cos(e) * Math.cos(a), Math.sin(e), Math.cos(e) * Math.sin(a));
	}

	/** How much of that sky it takes: half its width (radians). */
	public static double halfWidth(Star star) {
		double near = star.near();
		return Math.toRadians(Mth.lerp(near * near, WIDE_FROM, WIDE + WIDE_MORE * star.visits));
	}

	// ---------------------------------------------------------------- its clock

	private static int bit(int world) {
		for (int i = 0; i < WORLDS.length; i++) {
			if (WORLDS[i] == world) {
				return 1 << i;
			}
		}
		return 0;
	}

	static @Nullable ServerLevel level(MinecraftServer server, int world) {
		return world >= 0 && world < ZFighterSpace.DESTS.length ? server.getLevel(ZFighterSpace.DESTS[world].level()) : null;
	}

	/** The worlds it may take next: alive, and not one it has had since it came. */
	static List<Integer> worlds(MinecraftServer server, Star star) {
		List<Integer> worlds = new ArrayList<>();
		for (int world : WORLDS) {
			if ((star.had & bit(world)) == 0 && level(server, world) != null && !LostWorlds.is(server, world)) {
				worlds.add(world);
			}
		}
		return worlds;
	}

	/** Whether {@code server} has somebody on it who has settled Rustfall, one way or the other. */
	private static boolean setOff(MinecraftServer server) {
		int rustfall = ZFighterSpaceMissions.planetAt(ZFighterSpace.RUSTFALL);
		return server.getPlayerList().getPlayers().stream().anyMatch(p -> ZFighterSpaceMissions.of(p).settled(rustfall));
	}

	/** Comes over {@code world}. False when it can't: it's over one already, another world is falling, or that one's gone. */
	static boolean come(MinecraftServer server, int world) {
		Star star = at(server);
		if (star.on() || Incursion.falling(server) || bit(world) == 0 || SpaceFlight.centre(world) == null || LostWorlds.is(server, world)) {
			return false;
		}
		set(server, star.over(world, (server.overworld().getRandom().nextDouble() * 2.0 - 1.0) * MOST_TURN));
		toll(server, world, 0.5F);
		return true;
	}

	/** Somebody has gone out to the cry for help and found who sent it: it isn't heard again from this world. */
	public static void found(MinecraftServer server) {
		Star star = at(server);
		if (star.on() && !star.found) {
			set(server, star.foundOut());
		}
	}

	/** Lets go of its world, drained, and goes looking for the next. */
	static void leave(MinecraftServer server) {
		Star star = at(server);
		if (!star.on()) {
			return;
		}
		GreyLand.leave(server, star);
		Roots.over(server);
		toll(server, star.world, 0.6F);
		Star next = star.onward(BETWEEN_DAYS * DAY);
		set(server, worlds(server, next).isEmpty() ? next.gone(AGAIN_DAYS * DAY) : next);
	}

	/** It has been stopped. */
	static void stop(MinecraftServer server) {
		Star star = at(server);
		if (star.on()) {
			GreyLand.leave(server, star);
		}
		Roots.over(server);
		set(server, star.gone(STOPPED_DAYS * DAY));
	}

	private static void tick(MinecraftServer server) {
		GreyLand.tick(server, live);
		Roots.tick(server, live);
		Inside.tick(server);
		if (server.getTickCount() % EVERY != 0 || server.getPlayerList().getPlayers().isEmpty()) {
			return;
		}
		GreyLand.count(server, EVERY);
		Star star = at(server);
		live = star;
		if (!star.on()) {
			idle(server, star);
			return;
		}
		if (LostWorlds.is(server, star.world)) {
			// (an operator's doing: nothing left to hold)
			leave(server);
			return;
		}
		if (Inside.ending(server)) {
			// (nothing's running it any more: it has two minutes)
			return;
		}
		Star now = star.held(star.held + EVERY);
		if (now.held >= HOLD) {
			leave(server);
			return;
		}
		server.overworld().setAttached(STAR, now);
		live = now;
		if (star.held < 0 && now.held >= 0) {
			toll(server, now.world, 1.0F);
			tell(server);
		} else if (server.getTickCount() % SYNC_EVERY == 0) {
			tell(server);
		}
		if (now.holds() && server.getTickCount() % HUM_EVERY == 0) {
			hum(server, now);
		}
	}

	/** Nowhere near yet: on toward the day it comes. */
	private static void idle(MinecraftServer server, Star star) {
		if (star.due < 0) {
			if (setOff(server)) {
				server.overworld().setAttached(STAR, star.waits(FIRST_DAYS * DAY));
			}
			return;
		}
		if (star.due > EVERY) {
			server.overworld().setAttached(STAR, star.waits(star.due - EVERY));
			return;
		}
		// (it waits its turn: never over another falling world, a siege, a conquest or the world's ending)
		if (Incursion.falling(server) || !Comings.quiet(server)) {
			return;
		}
		List<Integer> worlds = worlds(server, star);
		if (!worlds.isEmpty()) {
			come(server, worlds.get(server.overworld().getRandom().nextInt(worlds.size())));
		} else if (star.had != 0) {
			// (the last of those it hadn't had is gone)
			set(server, star.gone(AGAIN_DAYS * DAY));
		}
	}

	/** A long low note, felt by everyone on the world it has come to. */
	private static void toll(MinecraftServer server, int world, float volume) {
		ServerLevel level = level(server, world);
		if (level == null) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			level.playSound(null, p.getX(), p.getY() + 16.0, p.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.AMBIENT, 4.0F * volume, 0.5F);
		}
	}

	/** Its works turning over, heard down on the ground, louder the longer it's there. */
	private static void hum(MinecraftServer server, Star star) {
		ServerLevel level = level(server, star.world);
		if (level == null) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			level.playSound(null, p.getX(), p.getY() + 24.0, p.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.AMBIENT, 1.0F + 2.0F * star.drained(), 0.5F);
		}
	}
}
