package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.gear.Greatsword;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The new fight's core (Andy, 2026-12-25: "rebuild it ground up"): one swing at a time for each fighter, and nothing else
 * decides a blow. A swing has a {@link Move}, runs on the server tick by tick (wind-up, the live blade, follow-through,
 * recovery), and tells every client nearby which clip to play and how far in it is, so the body is drawn where the
 * server sweeps the blade ({@link BladeSweep}).
 *
 * <p>For now the greatsword alone fights on it, in combat mode (Cleave's two strokes: click for the first, click again
 * near its end or early in its recovery for the second, late in a recovery to start over). Every other weapon is
 * vanilla's until the next steps bring their clips. Off with {@code swings} in {@code fight.properties}.
 */
public final class Swing {
	/** A click this many ticks before a stroke ends is kept for the next one (Cleave's input buffer). */
	static final int BUFFER = 16;
	/** The second stroke follows from the first's recovery within this many ticks. */
	static final int CHAIN = 6;
	/** A recovery with this many ticks or fewer left can be cut short by a new first stroke. */
	static final int CANCEL_RECOVERY = 14;
	/** How much of its speed a fighter keeps while winding up, while the blade is live, after it, and early in the recovery. */
	static final double WINDUP_PACE = 0.75, LIVE_PACE = 0.55, FOLLOW_PACE = 0.75, RECOVERY_PACE = 0.85;

	private static final Identifier PACE = JaymosPowers.id("swing_pace");
	private static final Map<LivingEntity, Swing> LIVE = new IdentityHashMap<>();

	enum State {
		IDLE, ATTACK, RECOVERY
	}

	final LivingEntity owner;
	State state = State.IDLE;
	@Nullable Move move;
	int start;
	boolean queued;
	boolean sounded;
	boolean landed;
	boolean lifted;
	/** Thrown back off a wall or out-struck in a clash: the recovery plays with the jolt. */
	boolean recoil;
	/** The blow's share: 1, or more for one that won a clash. */
	float bonus = 1.0F;
	ItemStack weapon = ItemStack.EMPTY;
	final Set<LivingEntity> struck = new HashSet<>();
	/** Where the edge was at the last sweep (from, tip), or null before the blade went live. */
	Vec3 @Nullable [] last;
	final BodyRig rig = new BodyRig();
	final float[] pose = new float[BodyClips.CHANNELS];

	private Swing(LivingEntity owner) {
		this.owner = owner;
	}

	public static void init() {
		if (!FightModules.SWINGS) {
			return;
		}
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Phase.TYPE, Phase.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Landed.TYPE, Landed.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> press(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(Swing::tickAll);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
	}

	/** Whether {@code stack} fights on the new core. */
	public static boolean fights(ItemStack stack) {
		return Greatsword.ITEM != null && stack.is(Greatsword.ITEM);
	}

	/** Whether {@code player} may swing on the new core now. */
	public static boolean ready(Player player) {
		return FightModules.SWINGS && player.isAlive() && !player.isSpectator() && FightMode.on(player) && fights(player.getMainHandItem())
			&& !player.isUsingItem() && !player.isSleeping();
	}

	/** Whether {@code entity} is mid-swing (winding up, striking or recovering). */
	public static boolean busy(LivingEntity entity) {
		Swing swing = LIVE.get(entity);
		return swing != null && swing.state != State.IDLE;
	}

	/** The swing {@code entity} has going, if any. */
	static @Nullable Swing of(LivingEntity entity) {
		return LIVE.get(entity);
	}

	/** A click from {@code player}: a first stroke, the second queued or begun, or nothing while it can't be. */
	static void press(ServerPlayer player) {
		if (!ready(player)) {
			return;
		}
		Swing swing = LIVE.computeIfAbsent(player, Swing::new);
		int elapsed = player.tickCount - swing.start;
		switch (swing.state) {
			case IDLE -> {
				Move air = AirFight.pickPress(player);
				swing.begin(air != null ? air : Move.GREATSWORD_FIRST);
			}
			case ATTACK -> {
				if (!swing.recoil && swing.move != null && swing.move != Move.GREATSWORD_PLUNGE
					&& swing.move.duration - elapsed <= BUFFER) {
					if (swing.move == Move.GREATSWORD_FIRST
						|| (AirFight.isAerial(swing.move) || swing.move == Move.GREATSWORD_RISING)
							&& !player.onGround() && AirFight.canFollow(player)) {
						swing.queued = true;
					}
				}
			}
			case RECOVERY -> {
				if (swing.move == Move.GREATSWORD_FIRST && !swing.recoil && elapsed < CHAIN) {
					swing.begin(Move.GREATSWORD_SECOND);
				} else if (!swing.recoil && elapsed < CHAIN && !player.onGround() && AirFight.canFollow(player)
					&& (AirFight.isAerial(swing.move) || swing.move == Move.GREATSWORD_RISING)) {
					Move next = swing.move == Move.GREATSWORD_AERIAL ? Move.GREATSWORD_AERIAL_COMBO
						: (player.isShiftKeyDown() || player.isCrouching()) ? Move.GREATSWORD_PLUNGE : Move.GREATSWORD_AERIAL;
					swing.begin(next);
				} else if (swing.move != null && swing.move.recovery - elapsed <= CANCEL_RECOVERY) {
					Move air = AirFight.pickPress(player);
					swing.begin(air != null ? air : Move.GREATSWORD_FIRST);
				}
			}
		}
	}

	void begin(Move next) {
		this.move = next;
		this.state = State.ATTACK;
		this.start = this.owner.tickCount;
		this.weapon = this.owner.getMainHandItem();
		this.queued = false;
		this.sounded = false;
		this.landed = false;
		this.lifted = false;
		this.recoil = false;
		this.bonus = 1.0F;
		this.struck.clear();
		this.last = null;
		AirFight.onBegin(this, next);
		send();
	}

	/** Out of the stroke into its recovery, jolted ({@code recoil}: a wall, or a clash lost) or not. */
	void recover(boolean recoil) {
		this.state = State.RECOVERY;
		this.start = this.owner.tickCount;
		this.queued = false;
		this.recoil = recoil;
		this.last = null;
		send();
	}

	void stop() {
		this.state = State.IDLE;
		this.move = null;
		this.queued = false;
		this.recoil = false;
		this.last = null;
		this.weapon = ItemStack.EMPTY;
		AirFight.onStop(this);
		pace(1.0);
		send();
	}

	static void tickAll(MinecraftServer server) {
		if (LIVE.isEmpty()) {
			return;
		}
		List<Swing> live = new ArrayList<>(LIVE.values());
		List<Swing> striking = new ArrayList<>();
		for (Swing swing : live) {
			if (swing.owner.isRemoved() || !swing.owner.isAlive()) {
				LIVE.remove(swing.owner);
				swing.pace(1.0);
				continue;
			}
			swing.tick();
			if (swing.state == State.IDLE) {
				LIVE.remove(swing.owner);
			} else if (swing.state == State.ATTACK && swing.move != null && swing.move != Move.GREATSWORD_PLUNGE
				&& swing.move.live(swing.owner.tickCount - swing.start)) {
				striking.add(swing);
			}
		}
		if (!striking.isEmpty()) {
			BladeSweep.sweep(striking);
		}
	}

	private void tick() {
		if (this.state == State.IDLE || this.move == null) {
			return;
		}
		if (this.owner instanceof Player player && (!ready(player) || player.getMainHandItem() != this.weapon) && this.state == State.ATTACK) {
			stop();
			return;
		}
		int elapsed = this.owner.tickCount - this.start;
		if (this.state == State.ATTACK) {
			if (this.move == Move.GREATSWORD_PLUNGE) {
				AirFight.tickPlunge(this);
				return;
			}
			if (!this.sounded && elapsed >= this.move.peak - 1) {
				this.sounded = true;
				sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.85F, 0.7F);
				sound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.4F, 0.6F);
			}
			if (elapsed >= this.move.duration) {
				if (this.queued && this.move == Move.GREATSWORD_FIRST) {
					begin(Move.GREATSWORD_SECOND);
				} else if (this.queued && this.owner instanceof ServerPlayer p && !p.onGround() && AirFight.canFollow(p)) {
					if (this.move == Move.GREATSWORD_AERIAL) {
						begin(Move.GREATSWORD_AERIAL_COMBO);
					} else if (this.move == Move.GREATSWORD_AERIAL_COMBO) {
						begin(Move.GREATSWORD_AERIAL);
					} else if (this.move == Move.GREATSWORD_RISING) {
						begin((p.isShiftKeyDown() || p.isCrouching()) ? Move.GREATSWORD_PLUNGE : Move.GREATSWORD_AERIAL);
					} else {
						recover(false);
					}
				} else {
					recover(false);
				}
				return;
			}
			if (elapsed < this.move.liveFrom()) {
				pace(WINDUP_PACE);
			} else if (this.move.live(elapsed)) {
				pace(LIVE_PACE);
			} else {
				pace(FOLLOW_PACE);
			}
			return;
		}
		if (elapsed >= this.move.recovery) {
			stop();
			return;
		}
		pace(elapsed < this.move.recovery / 2 ? RECOVERY_PACE : 1.0);
	}

	/** The fighter's speed while it swings ({@code share} of its own; 1 lets it go). */
	private void pace(double share) {
		AttributeInstance speed = this.owner.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (share >= 1.0) {
			speed.removeModifier(PACE);
		} else {
			speed.addOrUpdateTransientModifier(new AttributeModifier(PACE, share - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	void sound(SoundEvent sound, float volume, float pitch) {
		float spread = 0.04F * (this.owner.getRandom().nextFloat() * 2.0F - 1.0F);
		this.owner.level().playSound(null, this.owner.getX(), this.owner.getY(), this.owner.getZ(), sound, SoundSource.PLAYERS, volume, pitch + spread);
	}

	/**
	 * The blade's edge at {@code tick} ticks into this stroke: {@code out[0]} where the edge starts, {@code out[1]} the tip.
	 * The clip at that tick laid on the body as it stands now (turned as the fighter is turned, the head's look in it).
	 */
	void edge(float tick, Vec3[] out) {
		BodyClips.Clip clip = BodyClips.GREATSWORD.get(this.move.clip);
		if (clip == null) {
			out[0] = out[1] = this.owner.getEyePosition();
			return;
		}
		clip.sample(tick, this.pose);
		int hand = this.owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		float headYaw = this.owner.getYHeadRot() - this.owner.yBodyRot;
		this.rig.standing().apply(this.pose, hand, headYaw, this.owner.getXRot(), 0.0F, this.owner.onGround(), this.owner.isCrouching(),
			this.owner.isPassenger(), false);
		this.rig.blade(this.owner.position(), this.owner.yBodyRot, this.owner.getScale(), out);
	}

	/** Tells the fighter and everyone who sees it where the swing is. */
	void send() {
		if (!(this.owner.level() instanceof ServerLevel)) {
			return;
		}
		int elapsed = this.state == State.IDLE ? 0 : Math.max(0, this.owner.tickCount - this.start);
		Phase phase = new Phase(this.owner.getId(), (byte) this.state.ordinal(), (byte) (this.move == null ? 0 : this.move.ordinal()), (short) elapsed,
			this.recoil);
		for (ServerPlayer viewer : PlayerLookup.tracking(this.owner)) {
			ServerPlayNetworking.send(viewer, phase);
		}
		if (this.owner instanceof ServerPlayer self) {
			ServerPlayNetworking.send(self, phase);
		}
	}

	/** A click to swing (client to server). */
	public record Press() implements CustomPacketPayload {
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("swing_press"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Press> CODEC = StreamCodec.unit(new Press());

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	/** Where a fighter's swing is: its state (0 none, 1 striking, 2 recovering), its move, how many ticks in, and whether it was thrown back. */
	public record Phase(int id, byte state, byte move, short elapsed, boolean recoil) implements CustomPacketPayload {
		public static final Type<Phase> TYPE = new Type<>(JaymosPowers.id("swing_phase"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Phase> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.id);
			buf.writeByte(p.state);
			buf.writeByte(p.move);
			buf.writeShort(p.elapsed);
			buf.writeBoolean(p.recoil);
		}, buf -> new Phase(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readShort(), buf.readBoolean()));

		@Override
		public Type<Phase> type() {
			return TYPE;
		}
	}

	/** Your blade landed on {@code count} bodies (for the camera's kick). */
	public record Landed(int count, float weight) implements CustomPacketPayload {
		public static final Type<Landed> TYPE = new Type<>(JaymosPowers.id("swing_landed"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Landed> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.count);
			buf.writeFloat(p.weight);
		}, buf -> new Landed(buf.readVarInt(), buf.readFloat()));

		@Override
		public Type<Landed> type() {
			return TYPE;
		}
	}
}
