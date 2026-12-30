package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import io.netty.buffer.ByteBuf;

/** Web Slinger's packets. */
public final class WebNet {
	private WebNet() {
	}

	/** The two swing webs: from the main hand (the swing key) and the off hand (G, while the off hand is empty). */
	public static final int MAIN = 0;
	public static final int OFF = 1;

	/** Client → server: the {@code hand}'s swing web stuck to {@code anchor} ({@code attach}), or was let go. */
	public record Swing(int hand, boolean attach, Vec3 anchor, int entityId) implements CustomPacketPayload {
		public static final Type<Swing> TYPE = new Type<>(JaymosPowers.id("web_swing"));
		public static final StreamCodec<ByteBuf, Swing> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Swing::hand,
			ByteBufCodecs.BOOL, Swing::attach,
			Vec3.STREAM_CODEC, Swing::anchor,
			ByteBufCodecs.VAR_INT, Swing::entityId,
			Swing::new);

		/** A web on a block (or let go). {@code entityId} is the creature, player or corpse it's stuck to, else -1. */
		public Swing(int hand, boolean attach, Vec3 anchor) {
			this(hand, attach, anchor, -1);
		}

		@Override
		public Type<Swing> type() {
			return TYPE;
		}
	}

	/** Server → client: the server refused the {@code hand}'s swing web (out of range, no line of sight, anchor gone): let go of it. */
	public record SwingReject(int hand) implements CustomPacketPayload {
		public static final Type<SwingReject> TYPE = new Type<>(JaymosPowers.id("web_swing_reject"));
		public static final StreamCodec<ByteBuf, SwingReject> CODEC = ByteBufCodecs.VAR_INT.map(SwingReject::new, SwingReject::hand);

		@Override
		public Type<SwingReject> type() {
			return TYPE;
		}
	}

	/**
	 * Server → everyone who can see it: a web line broke (it wasn't just let go), so it leaves a spent line behind.
	 * {@code entity} is the slinger ({@code line} {@link #MAIN} or {@link #OFF}) or, for {@link #HITCH_LINE}, the
	 * hitched creature with the line tied at {@code anchor}. {@code how}: {@link #SNAPPED} (cut, burnt or pulled apart
	 * at {@code at}: two broken halves), {@link #FREED} (what it was stuck to is gone: it all falls at once) or
	 * {@link #WORN} (it wore out and comes loose from where it was stuck).
	 */
	public record LineSnap(int entity, byte line, Vec3 anchor, Vec3 at, byte how) implements CustomPacketPayload {
		public static final Type<LineSnap> TYPE = new Type<>(JaymosPowers.id("web_line_snap"));
		public static final StreamCodec<ByteBuf, LineSnap> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, LineSnap::entity,
			ByteBufCodecs.BYTE, LineSnap::line,
			Vec3.STREAM_CODEC, LineSnap::anchor,
			Vec3.STREAM_CODEC, LineSnap::at,
			ByteBufCodecs.BYTE, LineSnap::how,
			LineSnap::new);

		@Override
		public Type<LineSnap> type() {
			return TYPE;
		}
	}

	public static final byte HITCH_LINE = 2;
	public static final byte SNAPPED = 0, FREED = 1, WORN = 2;

	/** Tells everyone tracking {@code owner} (and {@code owner}, if a player) that one of its lines broke. */
	public static void snap(net.minecraft.world.entity.Entity owner, int line, Vec3 anchor, Vec3 at, byte how) {
		LineSnap payload = new LineSnap(owner.getId(), (byte)line, anchor, at, how);
		for (net.minecraft.server.level.ServerPlayer watcher : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(owner)) {
			if (watcher == owner) {
				continue;
			}
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(watcher, payload);
		}
		if (owner instanceof net.minecraft.server.level.ServerPlayer self) {
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(self, payload);
		}
	}

	/**
	 * Server → client: reel yourself in along a web (Zip, or Yank on something too big to move). The line is stuck at
	 * {@code anchor}; the feet head for {@code target} (or for entity {@code entityId}, if it's not -1). {@code face}
	 * is the ordinal of the block face that was hit (-1 for none): a side face means "perch on top of the ledge".
	 * {@code keyed}: your own Web Zip, so letting go of its key (or a tap) turns the reel-in into one hard tug.
	 */
	public record Pull(Vec3 anchor, Vec3 target, int entityId, int maxTicks, byte face, boolean keyed) implements CustomPacketPayload {
		public static final Type<Pull> TYPE = new Type<>(JaymosPowers.id("web_pull"));
		public static final StreamCodec<ByteBuf, Pull> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, Pull::anchor,
			Vec3.STREAM_CODEC, Pull::target,
			ByteBufCodecs.VAR_INT, Pull::entityId,
			ByteBufCodecs.VAR_INT, Pull::maxTicks,
			ByteBufCodecs.BYTE, Pull::face,
			ByteBufCodecs.BOOL, Pull::keyed,
			Pull::new);

		/** A pull no key holds: it always reels all the way in. */
		public Pull(Vec3 anchor, Vec3 target, int entityId, int maxTicks, byte face) {
			this(anchor, target, entityId, maxTicks, face, false);
		}

		@Override
		public Type<Pull> type() {
			return TYPE;
		}
	}

	/** Client → server: web wings spread ({@code open}) or folded. */
	/** Client → server: the suit's charged jump is being held (falls don't count while it is). */
	public record ChargeHold(boolean held) implements CustomPacketPayload {
		public static final Type<ChargeHold> TYPE = new Type<>(JaymosPowers.id("web_charge_hold"));
		public static final StreamCodec<ByteBuf, ChargeHold> CODEC = ByteBufCodecs.BOOL.map(ChargeHold::new, ChargeHold::held);

		@Override
		public Type<ChargeHold> type() {
			return TYPE;
		}
	}

	/** The Power Skill key (X) for a web slinger with no symbiote (or Sneak + X with one): Webbed Fists. */
	public record Fists() implements CustomPacketPayload {
		public static final Type<Fists> TYPE = new Type<>(JaymosPowers.id("web_fists"));
		public static final StreamCodec<ByteBuf, Fists> CODEC = StreamCodec.unit(new Fists());

		@Override
		public Type<Fists> type() {
			return TYPE;
		}
	}

	public record Wings(boolean open) implements CustomPacketPayload {
		public static final Type<Wings> TYPE = new Type<>(JaymosPowers.id("web_wings"));
		public static final StreamCodec<ByteBuf, Wings> CODEC = ByteBufCodecs.BOOL.map(Wings::new, Wings::open);

		@Override
		public Type<Wings> type() {
			return TYPE;
		}
	}

	/** Client → server: spread wings flared to airbrake ({@code on}) or not. */
	public record WingsBrake(boolean on) implements CustomPacketPayload {
		public static final Type<WingsBrake> TYPE = new Type<>(JaymosPowers.id("web_wings_brake"));
		public static final StreamCodec<ByteBuf, WingsBrake> CODEC = ByteBufCodecs.BOOL.map(WingsBrake::new, WingsBrake::on);

		@Override
		public Type<WingsBrake> type() {
			return TYPE;
		}
	}

	/** Client → server: the slinger is hanging head down from a line above ({@code on}) or not (see {@link WebHanging}). */
	public record Upside(boolean on) implements CustomPacketPayload {
		public static final Type<Upside> TYPE = new Type<>(JaymosPowers.id("web_upside"));
		public static final StreamCodec<ByteBuf, Upside> CODEC = ByteBufCodecs.BOOL.map(Upside::new, Upside::on);

		@Override
		public Type<Upside> type() {
			return TYPE;
		}
	}

	/** Client → server: the slinger has settled into a balanced perch on a narrow top ({@code on}) or left it (see {@link WebPerch}). */
	public record Perch(boolean on) implements CustomPacketPayload {
		public static final Type<Perch> TYPE = new Type<>(JaymosPowers.id("web_perch"));
		public static final StreamCodec<ByteBuf, Perch> CODEC = ByteBufCodecs.BOOL.map(Perch::new, Perch::on);

		@Override
		public Type<Perch> type() {
			return TYPE;
		}
	}

	/** Client → server: picked a symbiote ability from the radial menu (see {@link WebSymbiote}'s ability indices). */
	public record SymbioteUse(int ability) implements CustomPacketPayload {
		public static final Type<SymbioteUse> TYPE = new Type<>(JaymosPowers.id("web_symbiote_use"));
		public static final StreamCodec<ByteBuf, SymbioteUse> CODEC = ByteBufCodecs.VAR_INT.map(SymbioteUse::new, SymbioteUse::ability);

		@Override
		public Type<SymbioteUse> type() {
			return TYPE;
		}
	}

	/** Client → server: a key pressed against a takeover's hold (the client swallows them all while it drives). */
	public record Struggle(boolean sneak) implements CustomPacketPayload {
		public static final Type<Struggle> TYPE = new Type<>(JaymosPowers.id("web_symbiote_struggle"));
		public static final StreamCodec<ByteBuf, Struggle> CODEC = ByteBufCodecs.BOOL.map(Struggle::new, Struggle::sneak);

		@Override
		public Type<Struggle> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: Wall Crawl's tendril on {@code hand}'s side has latched onto the wall at {@code at} and is dragging
	 * you there ({@code on} false: it let go). Shown to everyone as a cord from your back.
	 */
	public record ClimbLatch(int hand, Vec3 at, boolean on) implements CustomPacketPayload {
		public static final Type<ClimbLatch> TYPE = new Type<>(JaymosPowers.id("web_symbiote_climb_latch"));
		public static final StreamCodec<ByteBuf, ClimbLatch> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ClimbLatch::hand, Vec3.STREAM_CODEC, ClimbLatch::at, ByteBufCodecs.BOOL, ClimbLatch::on, ClimbLatch::new);

		@Override
		public Type<ClimbLatch> type() {
			return TYPE;
		}
	}

	/**
	 * (0.16.2) Client → server: climbing a wall in bounds (see {@code WebSymbioteClient.BOUND_GATHER}), the symbiote's hands
	 * and feet just slammed into it: your middle was at {@code at}, the wall facing {@code normal} (out of it, toward you).
	 * The server cracks the wall under all four, with dust and a thud, for everyone (WebTendrils.climbSlam).
	 */
	public record ClimbSlam(Vec3 at, Vec3 normal) implements CustomPacketPayload {
		public static final Type<ClimbSlam> TYPE = new Type<>(JaymosPowers.id("web_symbiote_climb_slam"));
		public static final StreamCodec<ByteBuf, ClimbSlam> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, ClimbSlam::at, Vec3.STREAM_CODEC, ClimbSlam::normal, ClimbSlam::new);

		@Override
		public Type<ClimbSlam> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client: fed on a takeover's kill, the symbiote coils a full charge where you stand and leaps clear, along
	 * ({@code x}, {@code z}) (zero: straight up). See {@link WebSymbiote#ESCAPE_CHANCE}.
	 */
	public record Escape(float x, float z) implements CustomPacketPayload {
		public static final Type<Escape> TYPE = new Type<>(JaymosPowers.id("web_symbiote_escape"));
		public static final StreamCodec<ByteBuf, Escape> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Escape::x,
			ByteBufCodecs.FLOAT, Escape::z,
			Escape::new);

		@Override
		public Type<Escape> type() {
			return TYPE;
		}
	}

	/**
	 * (0.15.69) Server → client: you went down and the symbiote got you up ({@link WebSymbioteRescue}). {@code leap} true:
	 * it has the legs, coils and leaps as high as it can; false: it hands you back the controls.
	 */
	public record Rescue(boolean leap) implements CustomPacketPayload {
		public static final Type<Rescue> TYPE = new Type<>(JaymosPowers.id("web_symbiote_rescue"));
		public static final StreamCodec<ByteBuf, Rescue> CODEC = ByteBufCodecs.BOOL.map(Rescue::new, Rescue::leap).cast();

		@Override
		public Type<Rescue> type() {
			return TYPE;
		}
	}

	/** (0.17.149) Client → server: Use pressed while the symbiote studies an item ({@link WebSymbioteCollect}): take it. */
	public record InspectGrab() implements CustomPacketPayload {
		public static final Type<InspectGrab> TYPE = new Type<>(JaymosPowers.id("web_symbiote_inspect_grab"));
		public static final StreamCodec<ByteBuf, InspectGrab> CODEC = StreamCodec.unit(new InspectGrab());

		@Override
		public Type<InspectGrab> type() {
			return TYPE;
		}
	}

	/** Server → client: the symbiote takes over for {@code ticks}, lurching at entity {@code entityId} (-1: it lets go). */
	public record Takeover(int entityId, int ticks, boolean flee) implements CustomPacketPayload {
		public static final Type<Takeover> TYPE = new Type<>(JaymosPowers.id("web_takeover"));
		public static final StreamCodec<ByteBuf, Takeover> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Takeover::entityId,
			ByteBufCodecs.VAR_INT, Takeover::ticks,
			ByteBufCodecs.BOOL, Takeover::flee,
			Takeover::new);

		@Override
		public Type<Takeover> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client, during a takeover: how it moves you. {@link #PATH}: along {@code nodes} (feet block positions,
	 * from where you are); {@link #DIRECT}: straight at the target (in reach, in clear sight); {@link #RIP}: hold still
	 * while the tendrils tear out {@code focus}; {@link #FALLBACK}: no path and nothing it may break (the old blind lurch).
	 */
	public record TakeoverPath(java.util.List<net.minecraft.core.BlockPos> nodes, int mode, net.minecraft.core.BlockPos focus) implements CustomPacketPayload {
		public static final int PATH = 0, DIRECT = 1, RIP = 2, FALLBACK = 3;
		public static final Type<TakeoverPath> TYPE = new Type<>(JaymosPowers.id("web_takeover_path"));
		public static final StreamCodec<ByteBuf, TakeoverPath> CODEC = StreamCodec.composite(
			net.minecraft.core.BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), TakeoverPath::nodes,
			ByteBufCodecs.VAR_INT, TakeoverPath::mode,
			net.minecraft.core.BlockPos.STREAM_CODEC, TakeoverPath::focus,
			TakeoverPath::new);

		@Override
		public Type<TakeoverPath> type() {
			return TYPE;
		}
	}

	/** Server → client: set your own velocity (a dodge's sidestep, a recoil). Player motion is client-authoritative. */
	public record Nudge(Vec3 velocity) implements CustomPacketPayload {
		public static final Type<Nudge> TYPE = new Type<>(JaymosPowers.id("web_nudge"));
		public static final StreamCodec<ByteBuf, Nudge> CODEC = Vec3.STREAM_CODEC.map(Nudge::new, Nudge::velocity);

		@Override
		public Type<Nudge> type() {
			return TYPE;
		}
	}

	/** Client → server: how much line {@code hand}'s swing web has out now (reeled in or let out), for everyone to draw. */
	public record Rope(int hand, float length) implements CustomPacketPayload {
		public static final Type<Rope> TYPE = new Type<>(JaymosPowers.id("web_rope"));
		public static final StreamCodec<ByteBuf, Rope> CODEC = StreamCodec.composite(
			net.minecraft.network.codec.ByteBufCodecs.VAR_INT, Rope::hand, net.minecraft.network.codec.ByteBufCodecs.FLOAT, Rope::length, Rope::new);

		@Override
		public Type<Rope> type() {
			return TYPE;
		}
	}

	/** Client → server: the corners {@code hand}'s swing web is bent round now, anchor end first ({@link WebBends}), for everyone to draw. */
	public record Bends(int hand, java.util.List<Vec3> points) implements CustomPacketPayload {
		public static final Type<Bends> TYPE = new Type<>(JaymosPowers.id("web_bends"));
		public static final StreamCodec<ByteBuf, Bends> CODEC = StreamCodec.composite(
			net.minecraft.network.codec.ByteBufCodecs.VAR_INT, Bends::hand,
			Vec3.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list(WebBends.MAX)), Bends::points, Bends::new);

		@Override
		public Type<Bends> type() {
			return TYPE;
		}
	}

	/** Server → client: add to your own velocity (a web line hauling you toward a heavy catch), keeping your momentum. */
	public record Shove(Vec3 add) implements CustomPacketPayload {
		public static final Type<Shove> TYPE = new Type<>(JaymosPowers.id("web_shove"));
		public static final StreamCodec<ByteBuf, Shove> CODEC = Vec3.STREAM_CODEC.map(Shove::new, Shove::add);

		@Override
		public Type<Shove> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client: the symbiote presses in on you for {@code ticks}: the screen darkens under a pulsing
	 * blackish-purple vignette, and (if {@code growl}) a low growl plays for you alone. Sent with every whisper, and
	 * kept up through a whole feeding. It's as strong as the bond is weak; {@code full}: at its strongest, kept for a
	 * weak bond's own lines (and every takeover). {@code urgency} (0-1): when it speaks, tendrils pulse in along the
	 * screen's edges, as many and as bright as the line is urgent (a whisper faint, the near-death alert at 1); 0 for
	 * none (no line, only the dark).
	 */
	public record Dread(int ticks, boolean growl, boolean full, float urgency) implements CustomPacketPayload {
		public static final Type<Dread> TYPE = new Type<>(JaymosPowers.id("web_symbiote_dread"));
		public static final StreamCodec<ByteBuf, Dread> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Dread::ticks,
			ByteBufCodecs.BOOL, Dread::growl,
			ByteBufCodecs.BOOL, Dread::full,
			ByteBufCodecs.FLOAT, Dread::urgency,
			Dread::new);

		@Override
		public Type<Dread> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client: the symbiote fights you for the suit as you take it off (WebSymbioteBond): your keys are
	 * struggles, {@code needed} of them to win, for at most {@code ticks}; needed 0: the fight's over.
	 */
	public record Peel(int needed, int ticks) implements CustomPacketPayload {
		public static final Type<Peel> TYPE = new Type<>(JaymosPowers.id("web_symbiote_peel"));
		public static final StreamCodec<ByteBuf, Peel> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Peel::needed,
			ByteBufCodecs.VAR_INT, Peel::ticks,
			Peel::new);

		@Override
		public Type<Peel> type() {
			return TYPE;
		}
	}

	/** Server → client: the creatures that mean you harm right now (Spider-Sense draws them outlined). */
	public record Sense(java.util.List<Integer> ids) implements CustomPacketPayload {
		public static final Type<Sense> TYPE = new Type<>(JaymosPowers.id("web_sense"));
		public static final StreamCodec<ByteBuf, Sense> CODEC = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).map(Sense::new, Sense::ids);

		@Override
		public Type<Sense> type() {
			return TYPE;
		}
	}

	/**
	 * (0.16.7) Client → server: G with the tendrils out, close to something living no bigger than a cow: the left hand
	 * seizes entity {@code entityId} and holds it up ({@link WebHeldGrab}); -1: the hand lets go of what it holds.
	 */
	public record HeldSeize(int entityId) implements CustomPacketPayload {
		public static final Type<HeldSeize> TYPE = new Type<>(JaymosPowers.id("web_held_seize"));
		public static final StreamCodec<ByteBuf, HeldSeize> CODEC = ByteBufCodecs.VAR_INT.map(HeldSeize::new, HeldSeize::entityId);

		@Override
		public Type<HeldSeize> type() {
			return TYPE;
		}
	}

	/** (0.16.7) Client → server: left click while the left hand holds something: one of the six attacks on it ({@link WebHeldGrab#attack}). */
	public record HeldAttack() implements CustomPacketPayload {
		public static final Type<HeldAttack> TYPE = new Type<>(JaymosPowers.id("web_held_attack"));
		public static final StreamCodec<ByteBuf, HeldAttack> CODEC = StreamCodec.unit(new HeldAttack());

		@Override
		public Type<HeldAttack> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(SymbioteUse.TYPE, SymbioteUse.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(InspectGrab.TYPE, InspectGrab.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(HeldSeize.TYPE, HeldSeize.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(HeldAttack.TYPE, HeldAttack.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Struggle.TYPE, Struggle.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClimbLatch.TYPE, ClimbLatch.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClimbSlam.TYPE, ClimbSlam.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Takeover.TYPE, Takeover.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Escape.TYPE, Escape.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Rescue.TYPE, Rescue.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TakeoverPath.TYPE, TakeoverPath.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Nudge.TYPE, Nudge.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Shove.TYPE, Shove.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Sense.TYPE, Sense.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Dread.TYPE, Dread.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Peel.TYPE, Peel.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Wings.TYPE, Wings.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(WingsBrake.TYPE, WingsBrake.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Upside.TYPE, Upside.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Perch.TYPE, Perch.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ChargeHold.TYPE, ChargeHold.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Fists.TYPE, Fists.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Swing.TYPE, Swing.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Rope.TYPE, Rope.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Bends.TYPE, Bends.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SwingReject.TYPE, SwingReject.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Pull.TYPE, Pull.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LineSnap.TYPE, LineSnap.CODEC);
	}
}
