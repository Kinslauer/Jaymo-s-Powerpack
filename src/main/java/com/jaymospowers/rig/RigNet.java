package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * The Rig's packets: the client's key presses ({@link Use}, {@link Lock}) and the suit's state for the HUD
 * ({@link Status}), a scan's finds ({@link Scan}) and the Mind taking over ({@link Takeover}).
 */
public final class RigNet {
	/** {@link Use} actions. The first four are the power keys' order (R G V B) for a powerless wearer. */
	public static final int HOVER = 0, PALM = 1, LAUNCHER = 2, REPORT = 3;
	/** (0.11.87) Scan (level 3), call or park the suit (level 3), toggle full flight while hovering (level 5). */
	public static final int SCAN = 4, CALL = 5, FLIGHT = 6;
	/** (0.11.107) The Unibeam (level 4; no power: Sneak + G). */
	public static final int UNIBEAM = 7;
	/** (0.11.110) The Helm's switches, from the Rig menu: the faceplate up / down, night vision on / off. */
	public static final int FACEPLATE = 8, NIGHT = 9;
	/** The sentry post: stand the worn suit where you are, or call it if it stands. */
	public static final int SENTRY = 10;
	/** One piece on its own: a worn one parks by itself, a parked one flies in by itself ({@link RigCall#piece}), in {@link Rig.Piece} order. */
	public static final int PIECE_HELM = 120, PIECE_CORE = 121, PIECE_ARMS = 122, PIECE_THRUSTERS = 123;

	public static boolean isPiece(int action) {
		return action >= PIECE_HELM && action <= PIECE_THRUSTERS;
	}
	/** The Rig prosthetics: the arm's repulsor shot and the leg's thruster kick (no suit needed, just the fitted limb). */
	public static final int LIMB_SHOT = 11, LIMB_KICK = 12;
	/** The most targets one missile volley marks. */
	public static final int MAX_MARKS = 6;
	/** (0.11.112) The Rig's gun actives ({@link RigGuns}). */
	public static final int PALM_CHARGE = 13, GATLING = 14, RAILGUN = 15, SONIC = 16, TWIN = 17, SIEGE = 18;
	/** The actives J cycles through, in order (the stage-2 ones only once the Mind's level has them). */
	public static final int[] CYCLE = {HOVER, PALM, LAUNCHER, UNIBEAM, SCAN, CALL, PALM_CHARGE, GATLING, RAILGUN, SONIC, TWIN, SIEGE};
	/** The first three of {@link #CYCLE} need no level. */
	public static final int ACTIVES = 3;

	/** {@link Status} warning bits (the Mind's, see {@link RigMind}). */
	public static final int WARN_LOW_CHARGE = 1, WARN_LOW_HEALTH = 2, WARN_PROJECTILE = 4, WARN_EXPLOSION = 8, WARN_LAVA = 16,
	WARN_VOID = 32, WARN_BEHIND = 64;

	/** Server → client: open the Rig Forge's screen for the Forge at {@code pos}; {@code octo}: whether this player may pick the Octo Core ({@link RigOcto#canBuild}). */
	public record ForgeOpen(net.minecraft.core.BlockPos pos, boolean octo) implements CustomPacketPayload {
	public static final Type<ForgeOpen> TYPE = new Type<>(JaymosPowers.id("rig_forge_open"));
	public static final StreamCodec<ByteBuf, ForgeOpen> CODEC = StreamCodec.composite(net.minecraft.core.BlockPos.STREAM_CODEC, ForgeOpen::pos,
		ByteBufCodecs.BOOL, ForgeOpen::octo, ForgeOpen::new);

		@Override
		public Type<ForgeOpen> type() {
	return TYPE;
		}
	}

	/** The Forge screen's finish pick ({@link RigFinish}), for the suit worn. */
	public record Finish(net.minecraft.core.BlockPos pos, int finish) implements CustomPacketPayload {
	public static final Type<Finish> TYPE = new Type<>(JaymosPowers.id("rig_finish"));
	public static final StreamCodec<ByteBuf, Finish> CODEC = StreamCodec.composite(net.minecraft.core.BlockPos.STREAM_CODEC, Finish::pos,
	ByteBufCodecs.VAR_INT, Finish::finish, Finish::new);

		@Override
		public Type<Finish> type() {
	return TYPE;
		}
	}

	/**
	 * Client → server, from the Forge's screen: what it is set to build ({@code selection}, {@code frame} by ordinal), the
	 * four paints in {@link RigForgeEntity#PLATES} order (an rgb, {@link #PAINT_WASH} to wash it off, {@link #PAINT_LEAVE}
	 * to leave it), and whether to build now.
	 */
	public record ForgeSet(net.minecraft.core.BlockPos pos, int selection, int frame, java.util.List<Integer> paints, boolean build) implements CustomPacketPayload {
	public static final Type<ForgeSet> TYPE = new Type<>(JaymosPowers.id("rig_forge_set"));
	public static final StreamCodec<ByteBuf, ForgeSet> CODEC = StreamCodec.composite(
	net.minecraft.core.BlockPos.STREAM_CODEC, ForgeSet::pos, ByteBufCodecs.VAR_INT, ForgeSet::selection, ByteBufCodecs.VAR_INT, ForgeSet::frame,
	ByteBufCodecs.INT.apply(ByteBufCodecs.list(RigForgeEntity.PAINTS)), ForgeSet::paints, ByteBufCodecs.BOOL, ForgeSet::build, ForgeSet::new);

		@Override
		public Type<ForgeSet> type() {
	return TYPE;
		}
	}

	/** The Forge screen's "Raise": the Forge one tier up ({@link RigTiers}). */
	public record ForgeRaise(net.minecraft.core.BlockPos pos) implements CustomPacketPayload {
	public static final Type<ForgeRaise> TYPE = new Type<>(JaymosPowers.id("rig_forge_raise"));
	public static final StreamCodec<ByteBuf, ForgeRaise> CODEC = StreamCodec.composite(net.minecraft.core.BlockPos.STREAM_CODEC, ForgeRaise::pos,
		ForgeRaise::new);

		@Override
		public Type<ForgeRaise> type() {
	return TYPE;
		}
	}

	public static final int PAINT_WASH = -1, PAINT_LEAVE = -2;

	/** {@link Scan} kinds. */
	public static final int FOUND_HOSTILE = 0, FOUND_PLAYER = 1, FOUND_CHEST = 2, FOUND_ORE = 3;

	/** Client → server: a Rig key was pressed ({@link #HOVER}, {@link #PALM}, ... {@link #FLIGHT}). */
	public record Use(int action) implements CustomPacketPayload {
	public static final Type<Use> TYPE = new Type<>(JaymosPowers.id("rig_use"));
	public static final StreamCodec<ByteBuf, Use> CODEC = ByteBufCodecs.VAR_INT.map(Use::new, Use::action);

		@Override
		public Type<Use> type() {
	return TYPE;
		}
	}

	/** (0.11.87) Client → server: lock on to this entity (by id), or let go (-1). */
	public record Lock(int entity) implements CustomPacketPayload {
	public static final Type<Lock> TYPE = new Type<>(JaymosPowers.id("rig_lock"));
	public static final StreamCodec<ByteBuf, Lock> CODEC = ByteBufCodecs.VAR_INT.map(Lock::new, Lock::entity);

		@Override
		public Type<Lock> type() {
	return TYPE;
		}
	}

	/** Client → server: the targets marked by sweeping the view (entity ids, up to {@link #MAX_MARKS}): each gets a missile. */
	public record Volley(List<Integer> targets) implements CustomPacketPayload {
	public static final Type<Volley> TYPE = new Type<>(JaymosPowers.id("rig_volley"));
	public static final StreamCodec<ByteBuf, Volley> CODEC = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_MARKS)).map(Volley::new, Volley::targets);

		@Override
		public Type<Volley> type() {
	return TYPE;
		}
	}

	/**
	 * Server → client: hovering (and in full flight), the Mind's current warnings, the actives' cooldowns (ticks), the
	 * locked target's entity id (-1: none), the takeover save's cooldown (seconds; 0 ready), the Unibeam's (ticks), and how
	 * long the Core's overcharge has left (ticks; 0 none), and the flight actives' states.
	 */
		public record Status(boolean hovering, boolean flying, int warnings, int palmCooldown, int launcherCooldown, int scanCooldown, int lock,
			int takeoverSeconds, int unibeamCooldown, int overcharge, boolean pullup, boolean hyper, boolean banking, boolean smoothOthers) implements CustomPacketPayload {
			public static final Status NONE = new Status(false, false, 0, 0, 0, 0, -1, 0, 0, 0, false, false, false, false);
			public static final Type<Status> TYPE = new Type<>(JaymosPowers.id("rig_status"));
			public static final StreamCodec<ByteBuf, Status> CODEC = StreamCodec.of((buf, s) -> {
				buf.writeByte((s.hovering ? 1 : 0) | (s.flying ? 2 : 0) | (s.pullup ? 4 : 0) | (s.hyper ? 8 : 0) | (s.banking ? 16 : 0) | (s.smoothOthers ? 32 : 0));
				ByteBufCodecs.VAR_INT.encode(buf, s.warnings);
				ByteBufCodecs.VAR_INT.encode(buf, s.palmCooldown);
				ByteBufCodecs.VAR_INT.encode(buf, s.launcherCooldown);
				ByteBufCodecs.VAR_INT.encode(buf, s.scanCooldown);
				ByteBufCodecs.VAR_INT.encode(buf, s.lock + 1);
				ByteBufCodecs.VAR_INT.encode(buf, s.takeoverSeconds);
				ByteBufCodecs.VAR_INT.encode(buf, s.unibeamCooldown);
				ByteBufCodecs.VAR_INT.encode(buf, s.overcharge);
			}, buf -> {
				int flags = buf.readByte();
				return new Status((flags & 1) != 0, (flags & 2) != 0, ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
					ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf) - 1,
					ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
					(flags & 4) != 0, (flags & 8) != 0, (flags & 16) != 0, (flags & 32) != 0);
			});

			@Override
			public Type<Status> type() {
				return TYPE;
			}
		}

	/**
	 * (0.11.87) Server → client: what a scan found, for the wearer's eyes only: entities (by id) glow, blocks (packed
	 * positions) are marked on the HUD; {@code kinds} holds a {@code FOUND_} kind for each, entities first.
	 */
	/**
	 * A scan's finds. {@code sonar}: an ore ping ({@link RigScan#sonar}), whose ores replace the last ones and leave the
	 * creatures lit. {@code threat}: the heaviest threat the scan found (an entity id, -1 for none) and its rating 1 to
	 * {@link RigScan#THREAT_MAX}.
	 */
	public record Scan(List<Integer> entities, List<Long> blocks, List<Integer> kinds, boolean sonar, int threat, int rating) implements CustomPacketPayload {
	public static final Type<Scan> TYPE = new Type<>(JaymosPowers.id("rig_scan"));
	public static final StreamCodec<ByteBuf, Scan> CODEC = StreamCodec.composite(
	ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Scan::entities,
	ByteBufCodecs.LONG.apply(ByteBufCodecs.list()), Scan::blocks,
	ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Scan::kinds,
	ByteBufCodecs.BOOL, Scan::sonar,
	ByteBufCodecs.VAR_INT, Scan::threat,
	ByteBufCodecs.VAR_INT, Scan::rating,
	Scan::new);

		@Override
		public Type<Scan> type() {
	return TYPE;
		}
	}

	/** The Helm's blood sense ({@link RigSenses}): who bleeds near the wearer now (empty: the sense is off). */
	public record Bleeders(List<Integer> entities) implements CustomPacketPayload {
		public static final Type<Bleeders> TYPE = new Type<>(JaymosPowers.id("rig_bleeders"));
		public static final StreamCodec<ByteBuf, Bleeders> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Bleeders::entities, Bleeders::new);

		@Override
		public Type<Bleeders> type() {
			return TYPE;
		}
	}

	/** (0.11.87) Server → client: the Mind has taken over, thrusting away from {@code threat}. */
	public record Takeover(Vec3 threat) implements CustomPacketPayload {
	public static final Type<Takeover> TYPE = new Type<>(JaymosPowers.id("rig_takeover"));
	public static final StreamCodec<ByteBuf, Takeover> CODEC = Vec3.STREAM_CODEC.map(Takeover::new, Takeover::threat);

		@Override
		public Type<Takeover> type() {
	return TYPE;
		}
	}

	private RigNet() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Lock.TYPE, Lock.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Volley.TYPE, Volley.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ForgeSet.TYPE, ForgeSet.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Finish.TYPE, Finish.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ForgeOpen.TYPE, ForgeOpen.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Finish.TYPE, (payload, context) -> RigFinish.set(context.player(), payload.pos(), payload.finish()));
		ServerPlayNetworking.registerGlobalReceiver(ForgeSet.TYPE, (payload, context) -> RigForgeBlock.set(context.player(), payload));
		PayloadTypeRegistry.serverboundPlay().register(ForgeRaise.TYPE, ForgeRaise.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ForgeRaise.TYPE, (payload, context) -> RigForgeBlock.raise(context.player(), payload.pos()));
		PayloadTypeRegistry.clientboundPlay().register(Status.TYPE, Status.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Scan.TYPE, Scan.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Bleeders.TYPE, Bleeders.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Takeover.TYPE, Takeover.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> com.jaymospowers.combat.strings.AbilityLinks.waits(context.player(), true, () -> RigActives.use(context.player(), payload.action())));
		ServerPlayNetworking.registerGlobalReceiver(Lock.TYPE, (payload, context) -> RigActives.lock(context.player(), payload.entity()));
		ServerPlayNetworking.registerGlobalReceiver(Volley.TYPE, (payload, context) -> RigActives.volley(context.player(), payload.targets()));
	}
}
