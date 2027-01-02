package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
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
 * <p>Every weapon with a {@link Style} fights on it, in combat mode: click for the first stroke, click again near its end
 * or early in its recovery for the next, late in a recovery to start over. Click just as a blow lands and the next stroke
 * starts at once, the follow-through skipped ({@link #links}). Off with {@code swings} in
 * {@code fight.properties}; {@code weapons} off leaves it to the greatsword.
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

	/** A click from this many ticks before a blow lands to this many after it links the next stroke (Absolver's gold links). */
	static final int LINK_BEFORE = 2, LINK_AFTER = 4;

	/** What's left of the wind-up of a stroke that answers a parry by itself (ticks). */
	static final int ANSWER_WINDUP = 2;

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
	int queuedDirection = Strings.NONE;
	/** Which hand's button asked for the next stroke, and for the ones kept above ({@link Wield#ANY}: none did). */
	private byte asked = Wield.ANY, queuedHand = Wield.ANY, pressedHand = Wield.ANY;
	int beat, riposteDepth;
	/** The ticks this stroke really takes, for a punch ({@link Fists#ticks}), or 0 for a weapon's own; and punches thrown so far. */
	int paced, punches;
	/** Whether this is a player's bare-handed blow of the string at their own tempo, not a rush's ({@link Fists#weight}). */
	boolean measured;
	/** Whether this is the kick off the guard key, which knocks a held guard aside ({@link FrontKick}). */
	boolean guardKick;
	/** How many punches of a rush are left with this one ({@link KinStrings#rush}), 0 outside one; and what the next stroke begun will have. */
	int rush;
	private int rushing;
	java.util.@Nullable UUID answerTo;
	/** Locked in a bind ({@link BladeBind}); answering a parry just made; and which way it was steered, or {@link Strings#NONE}. */
	boolean bound, riposte;
	int steered = Strings.NONE;
	boolean running;
	int linked = -1;
	boolean sounded;
	boolean landed;
	boolean lifted;
	/** The tick of this stroke its first click came at and that click's direction, and the tick its blow landed at (-1: not yet). */
	int pressedAt = -1, pressedDirection = Strings.NONE, landedAt = -1;
	/** This stroke came out of a timed link ({@link #links}); and the next one begun will have. */
	boolean timed;
	private boolean linking;
	/** Thrown back off a wall or out-struck in a clash: the recovery plays with the jolt. */
	boolean recoil, parried, fullPace;
	/** The evade this punch answers a slipped blow out of ({@link Evade#punch}), or null. */
	@Nullable Evade counter;
	/** Thrown by a boxer with nothing left ({@link Fists#gassed}). */
	boolean gassed;
	/** The attack button is down on the last click; the stroke waits drawn back for it ({@link Hold}), or has done and went. */
	boolean down, holding, waited, let;
	/** The tick this stroke began at, whatever its clock says since; the tick it stopped to wait; and whether that was off the ground. */
	int began, heldFrom;
	boolean airborne;
	/** The move's ticks this stroke's clock is ahead of the world's (while it waits, where it stands), and how much it gathered (0 to 1). */
	float ahead, charge;
	/** Where in the move a click let go late caught up from this tick: the blade is swept from there; -1: nothing to catch up. */
	private float caughtFrom = -1.0F;
	/** Ticks the stroke that begins now is already into. */
	private int owed;
	/** The limb thrown out long, instead of the clip's edge ({@link Hold#stretch}). */
	Hold.@Nullable Stretch stretch;
	/** The carry this stroke was thrown out of a dash with ({@link DashBlow#carry}). */
	DashBlow.@Nullable Lunge lunge;
	/** Which hands this stroke is ({@link Wield#MAIN}, {@link Wield#OFF}, {@link Wield#BOTH}), and the grip its weapon is in. */
	byte hands;
	int grip;
	/** The blow's share: 1, or more for one that won a clash. */
	float bonus = 1.0F;
	/** Damage a power puts on top of this stroke, and who it tells of what it hurts ({@link #answer}). */
	float extra;
	java.util.function.@Nullable Consumer<LivingEntity> answered;
	ItemStack weapon = ItemStack.EMPTY;
	/** How that weapon fights, and how far from the grip it lands (blocks). */
	Style style = Style.GREATSWORD;
	float edgeTo;
	final Set<LivingEntity> struck = new HashSet<>();
	/** Where the edge was at the last sweep (from, tip), or null before the blade went live. */
	Vec3 @Nullable [] last;
	/** The same of a pair's off blade, in a stroke of both. */
	Vec3 @Nullable [] lastOff;
	final BodyRig rig = new BodyRig();
	final float[] pose = new float[BodyClips.CHANNELS];
	private float @Nullable [] pairBody, pairOff, pairRest;

	private Swing(LivingEntity owner) {
		this.owner = owner;
	}

	public static void init() {
		if (!FightModules.SWINGS) {
			return;
		}
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Release.TYPE, Release.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Phase.TYPE, Phase.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Landed.TYPE, Landed.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> {
			press(context.player(), payload.direction(), payload.hand());
			Hold.press(context.player());
		});
		ServerPlayNetworking.registerGlobalReceiver(Release.TYPE, (payload, context) -> Hold.release(context.player()));
		Contact.init();
		Wield.init();
		Counters.init();
		Evade.init();
		Guard.init();
		Opening.init();
		Drill.init();
		Coaching.init();
		BladeBind.init();
		net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents.START_TRACKING.register((entity, viewer) -> {
			if (entity instanceof net.minecraft.world.entity.Mob mob) {
				Swing swing = of(mob);
				if (swing != null && busy(mob)) {
					ServerPlayNetworking.send(viewer, swing.phase());
				}
				Guard.sync(mob, viewer);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Swing::tickAll);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.clear();
			MonsterBlows.clear();
			Fencer.clear();
			ZombieLunge.clear();
			KatanaSheath.clear();
			BowStance.clear();
			DashBlow.clear();
			Drill.clear();
			Coaching.clear();
			BladeBind.clear();
		});
	}

	/** How far into its move this stroke is (the move's own ticks; a punch runs through them quicker than the world's). */
	int elapsed() {
		return (int) (this.holding ? this.ahead : time(this.owner.tickCount - this.start));
	}

	/** The move's own tick, {@code real} of the world's in. */
	float time(float real) {
		return real * pace(this.paced, this.move) + this.ahead;
	}

	/** The world's ticks from this stroke's start to {@code tick} of its move. */
	float real(float tick) {
		return (tick - this.ahead) / pace(this.paced, this.move);
	}

	/** The move's own tick at {@code share} of the world's tick just gone (past 1, the ones to come). */
	float within(float share) {
		float now = time(this.owner.tickCount - this.start), pace = pace(this.paced, this.move);
		return share < 1.0F && this.caughtFrom >= 0.0F ? net.minecraft.util.Mth.lerp(share, this.caughtFrom, now) : now + (share - 1.0F) * pace;
	}

	/** The stroke stops {@code at} so far into its move, and waits there. */
	void hold(float at) {
		this.holding = this.waited = true;
		this.ahead = at;
		this.heldFrom = this.owner.tickCount;
		this.airborne = !this.owner.onGround() && (this.style.isAerial(this.move) || this.move == this.style.plunge);
		AirFight.onHold(this);
		DashBlow.wait(this);
		send();
	}

	/** This stroke's blade is locked with another's, and stands where it is ({@link BladeBind}). */
	void lock() {
		this.ahead = time(this.owner.tickCount - this.start);
		this.bound = this.holding = true;
		this.caughtFrom = -1.0F;
		this.heldFrom = this.owner.tickCount;
		send();
	}

	/** The button is up after {@code held} ticks: the stroke goes on. */
	void letGo(int held) {
		float at = this.ahead;
		this.holding = false;
		if (held <= Hold.TAP) {
			// only a click: on to where it would have been, though never past the blow itself
			this.ahead = 0.0F;
			float now = time(this.owner.tickCount - this.start);
			this.ahead = Math.min(0.0F, this.move.liveTo() + 0.01F - now);
			this.caughtFrom = at;
		} else {
			this.start = this.owner.tickCount;
			this.charge = Hold.share(held);
		}
		AirFight.onLetGo(this, held);
		DashBlow.go(this, held);
		if (this.charge > 0.0F && this.owner instanceof ServerPlayer player) {
			if (this.style == Style.FIST) {
				this.bonus *= FistArt.charged(player, this.move, finisher());
			}
		}
		send();
	}

	/** The blade goes live no sooner than {@code ticks} from now: the arm draws back a little further first. */
	void drawBack(int ticks) {
		float left = real(this.move.liveFrom()) - (this.owner.tickCount - this.start);
		if (left < ticks) {
			this.ahead -= (ticks - left) * pace(this.paced, this.move);
		}
	}

	/** How many of {@code move}'s ticks go by in one of the world's, for a stroke that really takes {@code paced} (0: its own). */
	public static float pace(int paced, @Nullable Move move) {
		return paced <= 0 || move == null ? 1.0F : move.duration() / (float) paced;
	}

	/** Whether {@code stack} fights on the new core. */
	public static boolean fights(ItemStack stack) {
		return Style.of(stack) != null;
	}

	/** Whether {@code player} fights on the new core with what is in hand, a bare fist too. */
	public static boolean armed(Player player) {
		return Fists.style(player) != null;
	}

	/** Whether {@code player} may swing on the new core now. */
	public static boolean ready(Player player) {
		return FightModules.SWINGS && !Stagger.reeling(player) && !com.jaymospowers.power.darktide.DarktideUnder.away(player) && player.isAlive() && !player.isSpectator() && FightMode.on(player) && armed(player)
			&& !player.isUsingItem() && !player.isSleeping();
	}

	/** Whether {@code entity} is mid-swing (winding up, striking or recovering). */
	public static boolean busy(LivingEntity entity) {
		Swing swing = LIVE.get(entity);
		return swing != null && swing.state != State.IDLE;
	}

	/** Which stroke of their string {@code entity} is currently on (1-based, 0 if idle or not on a string). */
	public static int beat(LivingEntity entity) {
		Swing swing = LIVE.get(entity);
		return swing != null && swing.state != State.IDLE ? swing.beat : 0;
	}

	/** The swing {@code entity} has going, if any. */
	static @Nullable Swing of(LivingEntity entity) {
		return LIVE.get(entity);
	}

	/** Practice partners use the same clip clock, buffered follow-ups and interruptions as a player. */
	public static void practice(com.jaymospowers.core.within.WithinShadow shadow, ServerPlayer opponent) {
		mobStroke(shadow, opponent);
	}

	/** A real fighter takes one stroke. Only a practice shadow copies its partner's string. */
	static void mobStroke(LivingEntity body, @Nullable ServerPlayer opponent) {
		Style style = Fists.style(body);
		if (style == null || busy(body) || Stagger.reeling(body) || Ripostes.locked(body)) {
			return;
		}
		Swing swing = LIVE.computeIfAbsent(body, Swing::new);
		if (opponent == null || !FightModules.STRINGS) {
			if (body instanceof net.minecraft.world.entity.Mob mob) {
				swing.run(mob, Fencer.stroke(mob, style), 1);
			} else {
				swing.begin(style.moves[0]);
			}
			return;
		}
		swing.practiceRow = Strings.row(opponent, style, body.getMainHandItem());
		if (style == Style.FIST) {
			// (bare hands' blows are their boxing's or their power's, whatever isn't picked)
			List<Integer> thrown = new ArrayList<>(swing.practiceRow);
			for (int number = 1; number <= 4; number++) {
				thrown.set(Strings.place(number, Strings.NONE), Fists.choose(opponent, number, Strings.NONE).index());
			}
			swing.practiceRow = thrown;
		}
		swing.ground(swing.practiceMove(style, 1), 1, Strings.NONE);
	}

	/** Which stroke of its string an armed mob is at, from 1 (0: none of its own). */
	int run;

	/** {@code mob}'s stroke {@code number} of its string, with the hand (or both) whose turn it is. */
	private void run(net.minecraft.world.entity.Mob mob, Move next, int number) {
		this.throwing = Fencer.hands(mob, number);
		begin(next);
		this.throwing = Wield.MAIN;
		this.run = number;
	}

	private List<Integer> practiceRow = List.of();

	private Move practiceMove(Style style, int number) {
		int pick = this.practiceRow.get(Strings.place(number, Strings.NONE));
		return style.moves[pick < 0 ? (number == 4 ? style.moves.length - 1 : (number - 1) % style.moves.length) : pick];
	}

	/** {@code player} throws the front kick, on no string. False while another stroke is under way (a boxing return gives way). */
	static boolean kick(ServerPlayer player) {
		cancelRecovery(player);
		if (busy(player)) {
			return false;
		}
		Swing swing = LIVE.computeIfAbsent(player, Swing::new);
		swing.begin(Style.FIST.moves[Fists.FRONT_KICK], false, false, true);
		return true;
	}

	/**
	 * {@code player} throws both blades of a pair across at once, on no string, carried {@code past} blocks out behind the foe ahead
	 * ({@link PairBlow}); a short step in with none there. False while another stroke is under way.
	 */
	static boolean cross(ServerPlayer player, float share, double past) {
		cancelRecovery(player);
		if (busy(player)) {
			return false;
		}
		Swing swing = LIVE.computeIfAbsent(player, Swing::new);
		swing.throwing = Wield.BOTH;
		swing.begin(style(player).moves[0]);
		swing.throwing = Wield.MAIN;
		swing.bonus *= share;
		swing.waited = true; // (its button isn't held for a heavier one)
		Vec3 way = Vec3.directionFromRotation(0.0F, player.getYRot());
		LivingEntity foe = DashBlow.foe(player, way, DashBlow.REACH, Set.of());
		double out = foe == null ? 0.0 : past + foe.getBbWidth() * 0.5;
		// (as far as it takes to come out behind them, wherever in reach they stand)
		DashBlow.carry(player, way, foe == null ? DashBlow.PLAIN : DashBlow.REACH + out, out, Set.of());
		return true;
	}

	/** A click from {@code player}: a first stroke, the second queued or begun, or nothing while it can't be. */
	static void press(ServerPlayer player) {
		press(player, Strings.NONE);
	}

	static void press(ServerPlayer player, int direction) {
		press(player, direction, Wield.ANY);
	}

	/** {@code hand}: whose button it was, for a weapon in each hand. */
	static void press(ServerPlayer player, int direction, byte hand) {
		if (com.jaymospowers.power.darktide.DarktideBells.press(player) || BladeBind.push(player) || BowStance.press(player, direction) || Guard.attack(player) || !ready(player) || Ripostes.locked(player)
			|| Hampered.dazed(player)) {
			return;
		}
		Swing swing = LIVE.computeIfAbsent(player, Swing::new);
		Style style = Fists.style(player);
		if (style == null) {
			return;
		}
		if (swing.state != State.IDLE && swing.style != style && !swing.guardKick) {
			swing.stop(); // (another weapon in the hand since)
		}
		swing.asked = (hand == Wield.MAIN || hand == Wield.OFF) && Wield.eachHand(player) ? hand : Wield.ANY;
		int elapsed = swing.elapsed();
		Move next = swing.follow(direction);
		switch (swing.state) {
			case IDLE -> {
				Move air = AirFight.pickPress(player, style);
				swing.open(style, air, direction);
			}
			case ATTACK -> {
				if (swing.guardKick) {
					// (a click late in the kick is kept: a string opens as the foot comes down)
					if (FightModules.BUFFER && swing.move.duration() - elapsed <= Math.min(BUFFER, swing.move.duration() * 2 / 3)) {
						swing.queued = true;
						swing.queuedDirection = direction;
						swing.queuedHand = swing.asked;
					}
					return;
				}
				if (swing.pressedAt < 0) {
					swing.pressedAt = elapsed; // (the first click alone is judged, so mashing never links)
					swing.pressedDirection = direction;
					swing.pressedHand = swing.asked;
				}
				// (a click any time in a punch is kept for the next: it's over sooner than a hand can time it)
				if (FightModules.BUFFER && !swing.recoil && swing.move != null && swing.move != style.plunge
					&& (swing.flurry() || swing.move.duration() - elapsed <= Math.min(BUFFER, swing.move.duration() * 2 / 3))) {
					if (next != null
						|| (style.isAerial(swing.move) || swing.move == style.rising)
							&& !player.onGround() && AirFight.canFollow(player)
							&& (FightModules.airSlashOn() || FightModules.plungeOn())) {
						swing.queued = true;
						swing.queuedDirection = direction;
						swing.queuedHand = swing.asked;
					}
				}
			}
			case RECOVERY -> {
				if (next != null && !swing.recoil && elapsed < CHAIN) {
					swing.continueWith(next, direction);
				} else if (!swing.recoil && elapsed < CHAIN && !player.onGround() && AirFight.canFollow(player)
					&& (style.isAerial(swing.move) || swing.move == style.rising)) {
					boolean crouch = player.isShiftKeyDown() || player.isCrouching();
					Move follow = crouch && FightModules.plungeOn() ? style.plunge
						: FightModules.airSlashOn() ? (swing.move == style.aerial ? style.aerialCombo : style.aerial) : null;
					if (follow != null) {
						swing.lone(follow);
					}
				} else if (swing.freeRecovery() || swing.move != null && yields(true, swing.move, elapsed)) {
					Move air = AirFight.pickPress(player, style);
					swing.open(style, air, direction);
				}
			}
		}
	}

	/** A stroke on no string (in the air, or after one): by the hand asked for, else the main one's. */
	private void lone(Move next) {
		this.throwing = this.asked == Wield.OFF && Wield.pair(this.owner) ? Wield.OFF : Wield.MAIN;
		begin(next);
		this.throwing = Wield.MAIN;
	}

	private void open(Style style, @Nullable Move air, int direction) {
		if (air != null) {
			lone(air);
			return;
		}
		boolean sprint = Strings.sprint(this.owner);
		int number = 1 + (sprint || style != Style.FIST ? 0 : KinStrings.kept(this.owner));
		Move opener = FightModules.STRINGS ? Strings.choose(this.owner, style, number, direction, this.asked) : style.moves[0];
		ground(opener, number, direction, sprint);
		if (sprint) {
			this.bonus *= 1.25F;
		}
	}

	private @Nullable Move follow(int direction) {
		if (this.move == null || this.recoil || this.guardKick) {
			return null;
		}
		if (this.beat == 0) {
			return this.style.after(this.move);
		}
		if (!this.practiceRow.isEmpty() && this.beat < 4) {
			return practiceMove(this.style, this.beat + 1);
		}
		return this.beat < Strings.last(this.owner) ? Strings.choose(this.owner, this.style, this.beat + 1, direction, this.asked) : null;
	}

	/** Whether this is the string's last stroke. */
	boolean finisher() {
		return this.beat > 0 && Strings.step(this.owner, this.beat) == Strings.FINISH;
	}

	private void continueWith(Move next, int direction) {
		if (this.beat == 0) {
			lone(next);
		} else {
			ground(next, this.beat + 1, direction);
		}
	}

	private void ground(Move next, int number, int direction) {
		ground(next, number, direction, false);
	}

	private void ground(Move next, int number, int direction, boolean sprint) {
		Evade counter = Fists.style(this.owner) == Style.FIST ? Dodge.counter(this.owner) : null;
		this.throwing = !FightModules.STRINGS || !(this.owner instanceof Player) ? Wield.MAIN
			: sprint ? this.asked == Wield.OFF && Wield.pair(this.owner) ? Wield.OFF : Wield.MAIN
			: Strings.hands(this.owner, style(this.owner), number, direction, this.asked);
		this.rushing = counter == null && this.practiceRow.isEmpty() && this.owner instanceof Player ? KinStrings.rush(this.owner, Strings.step(this.owner, number), direction) : 0;
		begin(counter == null ? next : counter.punch(this.owner), sprint, true);
		this.throwing = Wield.MAIN;
		if (counter != null) {
			this.counter = counter;
			this.edgeTo += counter.reach;
		}
		if (this.style == Style.FIST && this.owner instanceof ServerPlayer boxer) {
			com.jaymospowers.boxing.Boxing.wind(boxer, Fists.kick(this.move));
		}
		if (FightModules.STRINGS) {
			this.beat = number;
			Strings.start(this, direction);
			this.queued = !this.practiceRow.isEmpty() && number < 4;
		}
		if (this.rush > 0) {
			this.bonus *= KinStrings.RUSH_HARM;
			this.beat = number - 1; // (only its last punch ends the string, and reels them)
		}
		if (this.owner instanceof ServerPlayer player) {
			if (this.style == Style.FIST) {
				FistArt.begun(player, Strings.step(player, number), direction, this.move);
			}
			DashBlow.thrown(player, number == 1);
		}
	}

	/** The next punch of a rush, the hands in turn. */
	private void rushOn() {
		float share = this.bonus, held = this.charge;
		int at = this.beat;
		this.rushing = this.rush - 1;
		begin(Fists.punch(Fists.STRAIGHT, this.rushing % 2 == 0), false, true);
		this.beat = this.rush > 1 ? at : at + 1;
		this.bonus = share;
		// (held, the whole rush gathers behind its first punch; the rest follow at once)
		this.charge = held;
		this.waited = true;
	}

	/** The hands the stroke about to begin is thrown with. */
	private byte throwing;

	private static Style style(LivingEntity owner) {
		Style style = Fists.style(owner);
		return style == null ? Style.SWORD : style;
	}

	void begin(Move next) {
		begin(next, false, false);
	}

	private void begin(Move next, boolean sprint, boolean string) {
		begin(next, sprint, string, false);
	}

	/** {@code kick}: the guard key's kick, a bare body's blow whatever is in the hand. */
	private void begin(Move next, boolean sprint, boolean string, boolean kick) {
		this.holding = this.waited = this.let = this.airborne = this.bound = false;
		this.guardKick = kick;
		this.steered = Strings.NONE;
		this.ahead = this.charge = 0.0F;
		this.caughtFrom = -1.0F;
		this.began = this.owner.tickCount;
		this.stretch = null;
		this.lunge = null;
		this.beat = 0;
		this.fullPace = false;
		this.running = sprint;
		this.linked = -1;
		this.counter = null;
		Ripostes.take(this);
		this.move = next;
		this.state = State.ATTACK;
		// A riposte picks up the very same clip closer to contact. Phase sends that offset to every viewer.
		this.start = this.owner.tickCount - (this.riposteDepth > 0 ? Math.max(0, next.liveFrom() - 8) : 0);
		this.weapon = this.owner.getMainHandItem();
		this.style = kick ? Style.FIST : style(this.owner);
		this.hands = this.throwing;
		this.grip = Wield.grip(this.owner, this.style);
		// (a flurry's punches go at the fighter's own pace; launches, air blows and plunges at their clips')
		this.rush = string && this.style == Style.FIST ? this.rushing : 0;
		this.rushing = 0;
		this.measured = string && this.style == Style.FIST && this.rush == 0 && this.owner instanceof Player;
		this.paced = this.rush > 0 ? Fists.LEAST : string && this.style == Style.FIST ? Fists.ticks(Fists.cycle(this.owner) * Fists.slowness(this.owner, next), this.punches++) : Wield.ticks(this.grip, this.style, next);
		float boost = KingdomsCompat.furnaceBoost(this.owner);
		if (boost > 0) {
			int duration = this.paced > 0 ? this.paced : next.duration();
			this.paced = Math.max(Fists.LEAST, Math.round(duration / (1 + boost)));
		}
		this.paced = Drill.slowed(this.owner, this.paced, next);
		if (this.owed > 0) {
			if ((int) time(this.owed + 1) <= next.liveTo()) {
				this.start -= this.owed;
			}
			this.owed = 0;
		}
		this.gassed = this.style == Style.FIST && Fists.gassed(this.owner);
		this.edgeTo = (kick ? Style.FIST.edgeTo(ItemStack.EMPTY) : School.edgeTo(this.owner, this.style, striker())) + Fists.reach(this.style, next);
		this.queued = false;
		this.queuedHand = Wield.ANY;
		this.sounded = false;
		this.landed = false;
		this.pressedAt = this.landedAt = -1;
		this.timed = this.linking;
		this.linking = false;
		this.lifted = false;
		this.parried = false;
		this.recoil = false;
		float won = Guard.riposte(this.owner);
		this.riposte = won > 1.0F;
		this.bonus = Math.max(won, Dodge.opening(this.owner));
		this.extra = 0.0F;
		this.answered = null;
		this.struck.clear();
		this.last = this.lastOff = null;
		if (!kick) {
			KatanaSheath.draw(this);
		}
		AirFight.onBegin(this, next);
		if (FightModules.HEAVIES && (School.heavy(next) || Drill.red(this.owner)) && this.owner.level() instanceof ServerLevel level) {
			com.jaymospowers.combat.AttackTells.red(level, this.owner.getEyePosition().add(0.0, 0.5, 0.0), Math.max(1, (int) real(next.liveFrom())));
		}
		send();
	}

	/** This stroke's blow lands no sooner than {@code ticks} from now: a punch waits for the body to be carried in. */
	void waitFor(int ticks) {
		if (this.move != null && real(this.move.liveFrom()) < ticks) {
			this.paced = (int) Math.ceil(this.move.duration() * ticks / (float) this.move.liveFrom());
			send();
		}
	}

	/**
	 * {@code owner} answers a parry at once: the string's first stroke with its wind-up all but over, {@code extra} damage
	 * harder, {@code landed} told of whoever it hurts. False if they can't strike now.
	 */
	public static boolean answer(ServerPlayer owner, float extra, java.util.function.Consumer<LivingEntity> landed) {
		Style style = Fists.style(owner);
		if (style == null || !ready(owner)) {
			return false;
		}
		Swing swing = LIVE.computeIfAbsent(owner, Swing::new);
		swing.ground(FightModules.STRINGS ? Strings.choose(owner, style, 1, Strings.NONE) : style.moves[0], 1, Strings.NONE);
		swing.start -= Math.max(0, (int) swing.real(swing.move.liveFrom()) - ANSWER_WINDUP - (owner.tickCount - swing.start));
		swing.extra = extra;
		swing.answered = landed;
		swing.waited = true; // (it's already on its way)
		swing.send();
		return true;
	}

	/** A feint: this stroke is drawn back in its wind-up and {@code real} thrown from there, {@code ahead} ticks into it. */
	void turnInto(Move real, int ahead) {
		float won = this.bonus; // (a parry answered through a feint still lands the harder)
		this.throwing = this.hands; // (it's the same hand's blow, whatever becomes of it)
		begin(real);
		this.throwing = Wield.MAIN;
		this.bonus = Math.max(this.bonus, won);
		this.start -= ahead;
		send();
	}

	/** Where a stroke's edge would go through its live ticks, from {@code owner} as it stands now: every half tick, from just before. */
	static List<Vec3[]> preview(LivingEntity owner, Style style, ItemStack weapon, Move move, boolean running) {
		Swing swing = new Swing(owner);
		swing.style = style;
		swing.weapon = weapon;
		swing.edgeTo = School.edgeTo(owner, style, weapon) + Fists.reach(style, move);
		swing.move = move;
		swing.running = running;
		List<Vec3[]> edges = new ArrayList<>();
		for (float tick = move.liveFrom() - 1; tick <= move.liveTo(); tick += 0.5F) {
			Vec3[] edge = new Vec3[2];
			swing.edge(tick, edge);
			edges.add(edge);
		}
		return edges;
	}

	/** Out of the stroke into its recovery, jolted ({@code recoil}: a wall, or a clash lost) or not. */
	void recover(boolean recoil) {
		recover(recoil, false);
	}

	void recover(boolean recoil, boolean parried) {
		this.parried = parried;
		if (recoil) {
			this.beat = 0;
		}
		this.running = this.holding = this.bound = false;
		this.ahead = 0.0F;
		this.owed = 0;
		this.state = State.RECOVERY;
		this.start = this.owner.tickCount;
		this.queued = false;
		this.recoil = recoil;
		if (freeRecovery()) {
			// Run the return clip at half speed on both sides, independent of punch speed.
			this.paced = this.move.duration() * Fists.RETURN_STRETCH;
			pace(1.0);
		}
		this.last = this.lastOff = null;
		send();
	}

	boolean freeRecovery() {
		return this.state == State.RECOVERY && freeRecovery(this.style, this.move, this.recoil);
	}

	public static boolean freeRecovery(Style style, Move move, boolean recoil) {
		return !recoil && style == Style.FIST && move.index() >= 0 && move.index() < style.moves.length;
	}

	/** A fresh action takes over as soon as a boxer starts drawing back. */
	public static void cancelRecovery(Player player) {
		Swing swing = LIVE.get(player);
		if (swing != null && swing.freeRecovery()) {
			swing.stop();
		}
	}

	/** Ends any stroke's recovery phase immediately (never cuts short a live blade). */
	public static boolean cancelAnyRecovery(Player player) {
		Swing swing = LIVE.get(player);
		if (swing != null && swing.state == State.RECOVERY) {
			swing.stop();
			return true;
		}
		return false;
	}

	void stop() {
		if (this.owner instanceof net.minecraft.world.entity.Mob mob && (ArmedHumanoids.supported(mob) || ArmedHumanoids.ordered(mob))) {
			ArmedHumanoids.recovered(mob);
		}
		this.beat = 0;
		this.running = this.holding = this.bound = false;
		this.ahead = this.charge = 0.0F;
		this.state = State.IDLE;
		this.move = null;
		this.queued = false;
		this.parried = false;
		this.recoil = false;
		this.last = this.lastOff = null;
		this.hands = Wield.MAIN;
		this.weapon = ItemStack.EMPTY;
		AirFight.onStop(this);
		pace(1.0);
		send();
	}

	/**
	 * Whether {@code owner}'s stroke gives way to a dodge or a dash now: while it winds up, throughout a boxing return, or late in other recoveries (as late
	 * as a new first stroke may cut it, {@link #CANCEL_RECOVERY}). Never while the blade is live, in the follow-through or
	 * early in a weapon recovery: a stroke thrown is seen through. True with none going. The dodge cuts it ({@link #cut}) and
	 * drops the guard too ({@link Guard#drop}).
	 */
	static boolean yields(LivingEntity owner) {
		Swing swing = LIVE.get(owner);
		return swing == null || swing.state == State.IDLE || swing.move == null
			|| swing.freeRecovery() || yields(swing.state == State.RECOVERY, swing.move, swing.elapsed());
	}

	/** The same rule for a stroke of {@code move} known to be {@code elapsed} ticks in (either side). */
	public static boolean yields(boolean recovering, Move move, int elapsed) {
		return recovering ? move.recovery() - elapsed <= Math.min(CANCEL_RECOVERY, move.recovery() * 3 / 5) : elapsed < move.liveFrom();
	}

	/** {@code owner}'s stroke ends here, for a dodge. */
	static void cut(LivingEntity owner) {
		Swing swing = LIVE.get(owner);
		if (swing != null && swing.state != State.IDLE) {
			swing.stop();
		}
	}

	static void tickAll(MinecraftServer server) {
		Guard.tickAll();
		MonsterBlows.tickAll();
		ZombieLunge.tickAll();
		DashBlow.tickAll();
		KatanaSheath.tickAll();
		BowStance.tickAll();
		Drill.tickAll();
		BladeBind.tickAll();
		Coaching.tickAll(server);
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
			} else if (swing.state == State.ATTACK && !swing.bound && swing.move != null && swing.move != swing.style.plunge
				&& swing.move.live(swing.elapsed())) {
				striking.add(swing);
			}
		}
		if (!striking.isEmpty()) {
			BladeSweep.sweep(striking);
			for (Swing swing : striking) {
				if (swing.caughtFrom >= 0.0F) {
					// (a click caught up as far as its blow; that's thrown, so its clock is right again)
					swing.caughtFrom = -1.0F;
					swing.ahead = Math.max(0.0F, swing.ahead);
				}
				if (swing.landed && swing.landedAt < 0 && swing.state == State.ATTACK) {
					swing.landedAt = swing.elapsed();
				}
			}
		}
	}

	/**
	 * Whether the next stroke may start now, the rest of this one skipped: its blow landed, and the first click of the stroke
	 * came as it did. A string's strokes only, and not a flurry's punches, which already follow each other at once.
	 */
	private boolean links(int elapsed) {
		return FightModules.TIMED_LINKS && this.owner instanceof Player && this.beat > 0 && !flurry() && !this.recoil
			&& this.landedAt >= 0 && elapsed > this.move.liveTo() && inTime(this.pressedAt, this.landedAt);
	}

	/** Whether this is a punch of a flurry, thrown at the fighter's own pace. */
	private boolean flurry() {
		return this.style == Style.FIST && this.paced > 0;
	}

	/** The weapon that strikes: the off hand's in its own stroke. */
	ItemStack striker() {
		return this.hands == Wield.OFF ? this.owner.getOffhandItem() : this.weapon;
	}

	/** Whether a first click at {@code pressed} is on time for a blow that landed at {@code landed} (ticks of the stroke). */
	static boolean inTime(int pressed, int landed) {
		return pressed >= 0 && pressed >= landed - LINK_BEFORE && pressed <= landed + LINK_AFTER;
	}

	private void tick() {
		if (this.state == State.IDLE || this.move == null) {
			return;
		}
		if (!(this.owner instanceof Player) && (Stagger.reeling(this.owner) || !Fists.same(this.weapon, this.owner.getMainHandItem())
			|| this.owner instanceof net.minecraft.world.entity.Mob mob && (ArmedHumanoids.ordered(mob) ? ArmedHumanoids.interrupted(mob, false) : ArmedHumanoids.supported(mob) && ArmedHumanoids.disabled(mob)))) {
			stop();
			return;
		}
		if (this.owner instanceof Player player && (this.state == State.ATTACK || freeRecovery()) && (!ready(player) || !Fists.same(this.weapon, player.getMainHandItem())
			|| this.hands != Wield.MAIN && !Wield.pair(player))) {
			stop();
			return;
		}
		if (this.bound) {
			return;
		}
		if (freeRecovery() && this.owner instanceof ServerPlayer player
			&& (player.getLastClientInput().jump() || com.jaymospowers.compat.SpellEngineCompat.casting(player))) {
			stop();
			return;
		}
		boolean waits = this.state == State.ATTACK && Hold.tick(this);
		int elapsed = elapsed();
		if (this.state == State.ATTACK) {
			if (this.running && (elapsed >= 6 || waits)) {
				this.owner.setSprinting(false);
			}
			if (waits) {
				if (this.move == this.style.plunge) {
					AirFight.tickPlunge(this);
				}
				pace(WINDUP_PACE);
				return;
			}
			if (this.linked >= 0 && elapsed >= this.move.liveFrom()) {
				int key = this.linked;
				this.linked = -1;
				Strings.fire(this.owner, key);
				if (this.state != State.ATTACK) {
					return;
				}
			}
			if (this.move == this.style.plunge) {
				AirFight.tickPlunge(this);
				return;
			}
			if (!this.sounded && elapsed >= this.move.peak() - 1) {
				this.sounded = true;
				float pitch = 1.15F - 0.45F * School.drag(this.style, this.move); // (light ones whistle, heavy ones whoosh)
				sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.55F + 0.3F * School.drag(this.style, this.move), pitch);
				sound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.4F, pitch - 0.1F);
			}
			if (links(elapsed)) {
				this.asked = this.pressedHand;
				Move next = follow(this.pressedDirection);
				if (next != null) {
					this.linking = true;
					continueWith(next, this.pressedDirection);
					sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 1.5F);
					return;
				}
			}
			if (elapsed >= this.move.duration()) {
				if (this.rush > 1) {
					rushOn();
					return;
				}
				if (!this.landed && this.struck.isEmpty()) {
					Coaching.missed(this);
				}
				if (this.guardKick) {
					Style hand = this.queued ? Fists.style(this.owner) : null;
					if (hand != null && this.owner instanceof ServerPlayer player) {
						this.asked = this.queuedHand;
						open(hand, AirFight.pickPress(player, hand), this.queuedDirection);
					} else {
						recover(false);
					}
					return;
				}
				// (a punch whose button was let go late ends late: the next is that much further on)
				this.owed = flurry() && this.waited && this.charge == 0.0F ? Math.clamp(this.owner.tickCount - this.start - this.paced, 0, 1) : 0;
				if (this.queued) {
					this.asked = this.queuedHand;
				}
				Move next = this.queued ? follow(this.queuedDirection) : null;
				Move string = this.owner instanceof net.minecraft.world.entity.Mob mob ? Fencer.next(mob, this) : null;
				if (string != null) {
					run((net.minecraft.world.entity.Mob) this.owner, string, this.run + 1);
				} else if (next != null) {
					continueWith(next, this.queuedDirection);
				} else if (this.queued && this.owner instanceof ServerPlayer p && !p.onGround() && AirFight.canFollow(p)) {
					boolean crouch = p.isShiftKeyDown() || p.isCrouching();
					if (this.move == this.style.aerial && FightModules.airSlashOn()) {
						begin(crouch && FightModules.plungeOn() ? this.style.plunge : this.style.aerialCombo);
					} else if (this.move == this.style.aerialCombo && FightModules.airSlashOn()) {
						begin(crouch && FightModules.plungeOn() ? this.style.plunge : this.style.aerial);
					} else if (this.move == this.style.rising) {
						Move follow = crouch && FightModules.plungeOn() ? this.style.plunge
							: FightModules.airSlashOn() ? this.style.aerial : null;
						if (follow != null) {
							begin(follow);
						} else {
							recover(false);
						}
					} else {
						recover(false);
					}
				} else {
					recover(false);
				}
				return;
			}
			if (elapsed < this.move.liveFrom()) {
				if (this.owner instanceof net.minecraft.world.entity.Mob mob) {
					if (Fencer.feint(mob, this, elapsed)) {
						return;
					}
					ArmedHumanoids.face(mob);
				}
				pace(this.running && elapsed < 6 ? 1.0 : WINDUP_PACE);
			} else if (this.move.live(elapsed)) {
				pace(LIVE_PACE);
			} else {
				pace(FOLLOW_PACE);
			}
			return;
		}
		if (elapsed >= this.move.recovery()) {
			KinStrings.keep(this);
			stop();
			return;
		}
		pace(!freeRecovery() && elapsed < this.move.recovery() / 2 ? RECOVERY_PACE : 1.0);
	}

	/** The fighter's speed while it swings ({@code share} of its own; 1 lets it go). */
	private void pace(double share) {
		if (this.fullPace) {
			share = 1.0;
		}
		share = 1.0 - (1.0 - share) * School.drag(this.style, this.move);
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
		edge(tick, out, false);
	}

	/** {@link #edge(float, Vec3[])}; {@code second}: of a pair's off blade, in a stroke of both. */
	void edge(float tick, Vec3[] out, boolean second) {
		if (this.stretch != null) {
			this.stretch.edge(this, tick, out);
			return;
		}
		BodyClips.Clip clip = School.clip(this.style, this.move, false);
		if (clip == null) {
			out[0] = out[1] = this.owner.getEyePosition();
			return;
		}
		clip.sample(tick, this.pose);
		if (this.running) {
			Strings.runningPose(this.pose, tick);
		}
		int hand = this.owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		float headYaw = this.owner.getYHeadRot() - this.owner.yBodyRot;
		float[] pose = this.pose;
		this.rig.second = null;
		if (!this.guardKick && Wield.pair(this.owner)) {
			if (this.pairRest == null) {
				this.pairBody = new float[BodyClips.CHANNELS];
				this.pairOff = new float[BodyClips.CHANNELS];
				this.pairRest = new float[BodyClips.CHANNELS];
			}
			Wield.split(this.pose, this.hands, Wield.rest(this.style, this.pairRest), this.pairBody, this.pairOff);
			pose = this.pairBody;
			this.rig.second = this.pairOff;
		}
		this.rig.standing().apply(pose, hand, headYaw, this.owner.getXRot(), 0.0F, this.owner.onGround(), this.owner.isCrouching(),
			this.owner.isPassenger(), false, this.guardKick ? com.jaymospowers.fight.anim.BodyRig.Grip.FISTS : School.grip(this.owner, this.style), !this.owner.getOffhandItem().isEmpty());
		if (this.style == Style.FIST) {
			Fists.strikeWith(this.rig, this.move);
		}
		boolean other = this.rig.second != null && (second || this.hands == Wield.OFF);
		if (other) {
			this.rig.strikeWithOther();
		}
		com.jaymospowers.compat.McaBladeCompat.blade(this.rig, this.owner, this.style.edgeFrom,
			second && other ? School.edgeTo(this.owner, this.style, this.owner.getOffhandItem()) : this.edgeTo, out);
		if (Fists.kick(this.style, this.move)) {
			// (a low kick skims the ground it's swept over, it doesn't strike it)
			double ground = this.owner.getY() + Fists.SKIM;
			for (int i = 0; i < 2; i++) {
				if (out[i].y < ground) {
					out[i] = new Vec3(out[i].x, ground, out[i].z);
				}
			}
		}
	}

	/** Include elapsed body ticks so a late viewer starts at the current frame. */
	Phase phase() {
		int elapsed = this.state == State.IDLE ? 0 : Math.max(0, this.owner.tickCount - (this.holding ? this.heldFrom : this.start));
		return new Phase(this.owner.getId(), (byte) this.state.ordinal(), (byte) this.style.ordinal(), (byte) (this.move == null ? 0 : this.move.index()), (short) elapsed,
			this.recoil, this.running, this.parried, (byte) this.paced, this.timed, this.hands, this.ahead, this.holding);
	}

	void send() {
		if (!(this.owner.level() instanceof ServerLevel)) {
			return;
		}
		Phase phase = phase();
		for (ServerPlayer viewer : PlayerLookup.tracking(this.owner)) {
			ServerPlayNetworking.send(viewer, phase);
		}
		if (this.owner instanceof ServerPlayer self) {
			ServerPlayNetworking.send(self, phase);
		}
	}

	/** A click to swing (client to server): the way it's steered, and which hand's button it was ({@link Wield#ANY}, none's). */
	public record Press(int direction, byte hand) implements CustomPacketPayload {
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("swing_press"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Press> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeByte(p.direction);
				buf.writeByte(p.hand);
			}, buf -> new Press(buf.readByte(), buf.readByte()));

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	/** The attack button came up (client to server). */
	public record Release() implements CustomPacketPayload {
		public static final Type<Release> TYPE = new Type<>(JaymosPowers.id("swing_release"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Release> CODEC = StreamCodec.unit(new Release());

		@Override
		public Type<Release> type() {
			return TYPE;
		}
	}

	/** Where a fighter's swing is: its state (0 none, 1 striking, 2 recovering), its move, how many ticks in, whether it was thrown back, the ticks it really takes ({@link Swing#paced}), whether it came of a timed link, which hands it is, how far its clock is ahead (the move's ticks), and whether it waits there, held ({@link Hold}). */
	public record Phase(int id, byte state, byte style, byte move, short elapsed, boolean recoil, boolean running, boolean parried, byte paced, boolean timed, byte hands, float ahead, boolean held) implements CustomPacketPayload {
		public static final Type<Phase> TYPE = new Type<>(JaymosPowers.id("swing_phase"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Phase> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.id);
			buf.writeByte(p.state);
			buf.writeByte(p.style);
			buf.writeByte(p.move);
			buf.writeShort(p.elapsed);
			buf.writeBoolean(p.recoil);
			buf.writeBoolean(p.running);
			buf.writeBoolean(p.parried);
			buf.writeByte(p.paced);
			buf.writeBoolean(p.timed);
			buf.writeByte(p.hands);
			buf.writeFloat(p.ahead);
			buf.writeBoolean(p.held);
		}, buf -> new Phase(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readShort(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readByte(), buf.readBoolean(), buf.readByte(), buf.readFloat(), buf.readBoolean()));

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
