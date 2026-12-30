package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Flying the pod yourself (Patch 9, track B). A trip is a lift-off, a climb you pilot up through the sky bands of the world
 * you leave ({@link PodClimb}, in the real world, the server moving the pod), and then the crossing ({@link PodSpace}), flown
 * through deep space itself. The server holds the whole crossing (where the pod is, what is out there, what hits what); the client
 * ({@code FlightClient}, {@code PodSpaceClient}) only draws the {@link State} it is sent; the pilot's keys come in as any rider's,
 * and only the autopilot and slide keys as an {@link Input}. How a ship answers them is {@link ShipHandling}.
 * <p>
 * This class is the numbers every part shares (distances, speeds, how long a way takes), the two packets and what the server
 * last heard from each pilot.
 */
public final class PodFlight {
	// ---- tuning: the way between worlds ----
	/** Speeds (blocks a tick of flight space) at cruise and boosted; the climb's own (blocks a tick in the real world). */
	public static final double CRUISE = 1.7, BOOST = 3.6, CLIMB_CRUISE = 1.0, CLIMB_BOOST = 2.5;
	/** How much slower than cruise the autopilot goes into the air. */
	public static final double AUTO_SLOW_FLOOR = 0.55;
	/** The real world's top the climb goes up past before the crossing begins (blocks over the highest block). */
	public static final int CLIMB_OVER_TOP = 40;

	// ---- the input flags ----
	public static final int BOOST_KEY = 1, BRAKE_KEY = 2, FIRE_KEY = 4, TOOL_KEY = 8, DOCK_KEY = 16, AUTO_KEY = 32, SLIDE_KEY = 64, JUMP_KEY = 128;
	/** A press that moves power (read once each): to the engines, the guns, the shields, or even again ({@code ShipPower}). */
	public static final int POWER_ENGINES = 256, POWER_GUNS = 512, POWER_SHIELDS = 1024, POWER_EVEN = 2048, POWER_KEYS = POWER_ENGINES | POWER_GUNS | POWER_SHIELDS | POWER_EVEN;

	// ---- the state flags ----
	public static final int F_AUTO = 1, F_BOOST = 2, F_SHIELD = 4, F_CANNON = 8, F_BEAM = 16, F_TOW = 32, F_CAN_DOCK = 64, F_SKIM = 128, F_HIT = 256,
		F_ALERT = 512, F_THROWN = 1024;
	/** The engine is cut, and the ship slides on the way it was going. */
	public static final int F_COAST = 2048;
	/** Fuel is coming in from the sun; coming down through a world's sky, to land. */
	public static final int F_DRINK = 4096, F_LANDING = 8192;
	/** The fast gear is open; leaping; held in a raiders' snare ({@code ShipJump}). */
	public static final int F_GEAR = 16384, F_LEAP = 32768, F_SNARED = 65536;
	/** You're aboard a ship you walk about in, and not at its wheel: what is out there is drawn, but no cockpit. */
	public static final int F_DECK = 131072;
	public static final int PHASE_CLIMB = 0, PHASE_SPACE = 1, PHASE_END = 2;

	/** What a body in the crossing is (a world in the way is the server's alone: the sky draws the worlds; a ring is where the nose must be kept to win out of a snare; a
	 * place is one that stays put, {@link SpacePlaces}; a signal is something not yet seen for what it is; a hauler is one of a convoy). */
	public static final int ROCK = 0, WRECK = 1, RAIDER = 2, BOLT = 3, MAW = 4, POST = 5, PLANET = 6, RING = 7, PLACE = 8, SIGNAL = 9, HAULER = 10,
		/** One of the Patrol's cutters; the Solmeri's raid ship ({@link SpaceTraffic}). */
		CUTTER = 11, LINER = 12, RAID_SHIP = 13, BREACHER = 14;

	/**
	 * One thing out there: its id, what it is, where in deep space, how big, a number between 0 and 1 (how much of it is left), and
	 * a tag (a rock: the world it broke from, plus one; a raider or a cutter: its look and how it flies, {@link SpaceFlyer#packed}; a bolt: 1 for the Patrol's, more for a wreath's, two more than which).
	 */
	public record Obj(int id, int kind, float x, float y, float z, float r, float f, int tag) {
	}

	static void write(RegistryFriendlyByteBuf buf, List<Obj> objs) {
		int n = Math.min(objs.size(), 256);
		buf.writeVarInt(n);
		for (Obj o : objs.subList(0, n)) {
			buf.writeVarInt(o.id);
			buf.writeVarInt(o.kind);
			buf.writeFloat(o.x);
			buf.writeFloat(o.y);
			buf.writeFloat(o.z);
			buf.writeFloat(o.r);
			buf.writeFloat(o.f);
			buf.writeVarInt(o.tag);
		}
	}

	static List<Obj> read(RegistryFriendlyByteBuf buf) {
		int n = Math.min(buf.readVarInt(), 256);
		List<Obj> objs = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			objs.add(new Obj(buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readVarInt()));
		}
		return objs;
	}

	/**
	 * Server to client, every tick of the crossing (every other tick in a world's sky): everything the HUD and the pod's surroundings
	 * draw (where the pod is, its heading as an entity's yaw and pitch, how full its tank is, how hot its hull, how far a jump is wound up and where its power goes, {@code ShipPower#packed}). In a world's sky
	 * {@code rel} is how high it is over the ground (blocks; less than 0 for not known). {@code notice} is a line to show ({@code PodSpace.N_*}),
	 * {@code shot} counts the cannon's shots and {@code shotAt} is the id of what the
	 * last one hit (-1 for a miss).
	 */
	public record State(int phase, int flags, float speed, float progress, int eta, float hull, float shield, float boost, float fuel, float heat, float charge, int power, float x, float y, float z,
		float yaw, float pitch, int from, int to, int charts, int notice, int noticeArg, int shot, int shotAt, int toolTarget, float toolProgress, float rel,
		List<Obj> objs) implements CustomPacketPayload {
		/** The same with other flags. */
		State with(int flags) {
			return new State(phase, flags, speed, progress, eta, hull, shield, boost, fuel, heat, charge, power, x, y, z, yaw, pitch, from, to, charts, notice, noticeArg, shot, shotAt, toolTarget, toolProgress, rel, objs);
		}

		public static final Type<State> TYPE = new Type<>(JaymosPowers.id("pod_flight_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.phase);
			buf.writeVarInt(p.flags);
			buf.writeFloat(p.speed);
			buf.writeFloat(p.progress);
			buf.writeVarInt(p.eta);
			buf.writeFloat(p.hull);
			buf.writeFloat(p.shield);
			buf.writeFloat(p.boost);
			buf.writeFloat(p.fuel);
			buf.writeFloat(p.heat);
			buf.writeFloat(p.charge);
			buf.writeVarInt(p.power);
			buf.writeFloat(p.x);
			buf.writeFloat(p.y);
			buf.writeFloat(p.z);
			buf.writeFloat(p.yaw);
			buf.writeFloat(p.pitch);
			buf.writeVarInt(p.from + 1);
			buf.writeVarInt(p.to + 1);
			buf.writeVarInt(p.charts);
			buf.writeVarInt(p.notice);
			buf.writeVarInt(p.noticeArg);
			buf.writeVarInt(p.shot);
			buf.writeVarInt(p.shotAt + 1);
			buf.writeVarInt(p.toolTarget + 1);
			buf.writeFloat(p.toolProgress);
			buf.writeFloat(p.rel);
			write(buf, p.objs);
		}, buf -> {
			int phase = buf.readVarInt(), flags = buf.readVarInt();
			float speed = buf.readFloat(), progress = buf.readFloat();
			int eta = buf.readVarInt();
			float hull = buf.readFloat(), shield = buf.readFloat(), boost = buf.readFloat(), fuel = buf.readFloat(), heat = buf.readFloat(), charge = buf.readFloat();
			int power = buf.readVarInt();
			float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat(), yaw = buf.readFloat(), pitch = buf.readFloat();
			int from = buf.readVarInt() - 1, to = buf.readVarInt() - 1, charts = buf.readVarInt(), notice = buf.readVarInt(), arg = buf.readVarInt(), shot = buf.readVarInt();
			int shotAt = buf.readVarInt() - 1, tool = buf.readVarInt() - 1;
			float toolProgress = buf.readFloat(), rel = buf.readFloat();
			List<Obj> objs = read(buf);
			return new State(phase, flags, speed, progress, eta, hull, shield, boost, fuel, heat, charge, power, x, y, z, yaw, pitch, from, to, charts, notice, arg, shot, shotAt, tool,
				toolProgress, rel, objs);
		});

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	/** Client to server: the pilot's stick ({@code yaw} and {@code pitch} each -1, 0 or 1) and keys ({@code flags}). */
	public record Input(int yaw, int pitch, int flags) implements CustomPacketPayload {
		public static final Type<Input> TYPE = new Type<>(JaymosPowers.id("pod_flight_input"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeByte(p.yaw);
			buf.writeByte(p.pitch);
			buf.writeVarInt(p.flags);
		}, buf -> new Input(buf.readByte(), buf.readByte(), buf.readVarInt()));
		public static final Input NONE = new Input(0, 0, 0);

		public boolean has(int flag) {
			return (flags & flag) != 0;
		}

		@Override
		public Type<Input> type() {
			return TYPE;
		}
	}

	/** What each pilot last sent, and an autopilot press waiting to be read (it is read once). */
	private static final Map<UUID, Input> INPUTS = new HashMap<>();
	private static final Map<UUID, Boolean> TOGGLES = new HashMap<>();
	/** The last press that moved power, waiting to be read. */
	private static final Map<UUID, Integer> POWER = new HashMap<>();

	private PodFlight() {
	}

	static void init() {
		ShipSounds.init();
		SpaceField.init();
		SpaceSolo.init();
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Input.TYPE, Input.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Input.TYPE, (payload, ctx) -> {
			Input clean = new Input(Math.max(-1, Math.min(1, payload.yaw())), Math.max(-1, Math.min(1, payload.pitch())), payload.flags() & (AUTO_KEY | SLIDE_KEY | JUMP_KEY));
			INPUTS.put(ctx.player().getUUID(), clean);
			if (clean.has(AUTO_KEY)) {
				TOGGLES.put(ctx.player().getUUID(), Boolean.TRUE);
			}
			int power = Integer.lowestOneBit(payload.flags() & POWER_KEYS);
			if (power != 0) {
				POWER.put(ctx.player().getUUID(), power);
			}
		});
	}

	/** What {@code player} last sent. */
	static Input input(ServerPlayer player) {
		return INPUTS.getOrDefault(player.getUUID(), Input.NONE);
	}

	/** Whether {@code player} pressed the autopilot key since this was last asked (and forgets it). */
	static boolean toggled(ServerPlayer player) {
		return TOGGLES.remove(player.getUUID()) != null;
	}

	/** The power key {@code player} pressed since this was last asked (0: none), and forgets it. */
	static int power(ServerPlayer player) {
		Integer pressed = POWER.remove(player.getUUID());
		return pressed == null ? 0 : pressed;
	}

	/** The boost lighting at {@code at}, the nose toward {@code nose}: a roar, a push in the back and fire behind. */
	static void roar(ServerPlayer player, Vec3 at, Vec3 nose) {
		ServerLevel level = player.level();
		level.playSound(null, at.x, at.y, at.z, ShipSounds.LIGHT, SoundSource.PLAYERS, 1.6F, 1.0F);
		Shakes.send(player, 0.9F, at.subtract(nose.scale(4.0)));
		Vec3 tail = at.add(0.0, 0.6, 0.0).subtract(nose.scale(2.0));
		MagicFx.burst(level, tail.x, tail.y, tail.z, MagicFx.EMBER_COLOR, 0.9F, 14, 0.4, 0.3, 0.4);
	}

	/** Forgets {@code player}'s input when a trip ends. */
	public static void forget(ServerPlayer player) {
		INPUTS.remove(player.getUUID());
		TOGGLES.remove(player.getUUID());
		POWER.remove(player.getUUID());
	}

	// ---------------------------------------------------------------- the way (shared with the star map)

	/** A way that skirts the Hollow ({@code ZFighterSpace#skirtsHollow}) is this much longer: its pull drags the pod off course. */
	public static final double HOLLOW_STRETCH = 1.35;

	/** The speed multiplier of a class of pod: a class that flies a way in less time is this much faster. */
	public static double classSpeed(float flightShare) {
		return 1.0 / Math.max(0.5, flightShare);
	}

	/** About how long a clear run of {@code far} blocks takes (ticks) for a ship cruising at {@code cruise}: up through the fast gear and down again. */
	public static int runTicks(double far, double cruise) {
		// (it gains and loses speed at about what it slows by near a world, and takes a while to get going and to ease into the air)
		double top = Math.max(0.3, cruise) * PodSpace.GEAR, ramps = top * top / PodSpace.WELL_AUTO;
		return (int)Math.round(60.0 + (far >= ramps ? far / top + top / PodSpace.WELL_AUTO : 2.0 * Math.sqrt(far / PodSpace.WELL_AUTO)));
	}
}
