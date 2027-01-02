package com.jaymospowers.client.fight;

import static com.jaymospowers.fight.anim.BodyClips.*;

import com.jaymospowers.fight.FightMode;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Fists;
import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.Move;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.Swing;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.gear.Greatsword;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Which of its weapon's clips each fighting player is playing (adapted from DH1120's Cleave, MIT: its
 * ThirdPersonAnimation, without the air moves that come in later steps): carried at rest, walking, running,
 * crouched or in the air, the equip when it comes out, and the strokes and recoveries the server's swing calls for
 * ({@link Swing.Phase}). A change blends from the pose it left, and a blow thrown back off a wall or out of a clash
 * jolts the recovery. A raised guard ({@link Guard}) stands over all of it in its own pose ({@link GuardStance}).
 */
public final class SwingAnim {
	private static final Int2ObjectOpenHashMap<SwingAnim> PLAYERS = new Int2ObjectOpenHashMap<>();

	private final float[] from = new float[CHANNELS];
	private final float[] pose = new float[CHANNELS];
	private final float[] returnPose = new float[CHANNELS];
	/** A weapon in each hand: whether there is, the off hand's frame, the one it came from, and each hand's carry; and which hands the stroke is. */
	boolean pair;
	final float[] second = new float[CHANNELS];
	private final float[] secondFrom = new float[CHANNELS], clipPose = new float[CHANNELS], rest = new float[CHANNELS];
	private int hands;
	/** The guard key's kick over a weapon's carry: its own frame, the stance it starts from, and how the weapon was carried as it began. */
	private final float[] kickPose = new float[CHANNELS], kickRest = new float[CHANNELS];
	private Motion kickOver = Motion.IDLE;
	/** How the weapon's held: its style's way, or the other grip. */
	com.jaymospowers.fight.anim.BodyRig.Grip grip = com.jaymospowers.fight.anim.BodyRig.Grip.ONE;
	/** How the weapon in hand fights, and how far from the grip it lands. */
	Style style;
	float edgeTo;
	Motion motion = Motion.EQUIP;
	private Motion movement = Motion.IDLE;
	/** The server's swing: 0 none, 1 striking, 2 recovering; and its move. */
	int state;
	@Nullable Move move;
	private int started;
	/** How fast the clip runs: 1, or a punch's own pace ({@link Swing#pace}). */
	private float rate = 1.0F;
	/** How far the stroke's clock is ahead ({@link Swing.Phase#ahead}), and whether it waits there, held. */
	private float ahead;
	private boolean waits, freeRecovery;
	private int blendStart;
	private int blendTicks;
	private float lastSwing;
	private boolean running;
	/** This stroke came of a timed link: its trail is gold. */
	boolean timed;
	private float heldAt = -1;
	/** A blade that has met something stands still this long, and has caught up with its stroke after this long (ticks): sooner, a quick blow would leap. */
	private static final float HELD = 0.75F, CAUGHT_UP = 4.0F;
	/** Sooner than this after it stood still, it isn't stopped again (ticks). */
	private static final float STOPS = 2.0F;
	/** Where its clock stood when it was stopped. */
	private float heldFrom;

	static void hold(Entity entity, float now) {
		SwingAnim anim = of(entity);
		if (anim != null && now - anim.heldAt > STOPS) {
			anim.heldFrom = anim.drawn(now);
			anim.heldAt = now;
		}
	}

	private int impactTick = Integer.MIN_VALUE;
	private float impactStrength;
	/** The guard held up, or null; when it was raised or stepped, and when its last bash began. */
	@Nullable GuardStance guard;
	/** Whether the current guard is held with a shield. */
	boolean shieldGuard;
	/** The blend going on is one guard to another, or out of a guard. */
	private boolean stepping, lowering;
	/** Drawn for your own eyes, in first person. */
	boolean ownView;
	private int guardAt, bashAt = Integer.MIN_VALUE / 2;
	/** How far a boxer at rest has settled into their style's stance (0 to 1), and when that was last asked. */
	private float settled, settledAt;
	private int fistsUntil;

	/** A charged blow or a grab by this fighter, excluding the person being held. */
	static boolean usingHands(net.minecraft.world.entity.LivingEntity fighter) {
		var hands = fighter.getAttached(com.jaymospowers.mortal.gravitas.Hands.HANDS);
		return hands != null && hands.doing() != com.jaymospowers.mortal.gravitas.Hands.CHOKED
			|| fighter.hasAttached(com.jaymospowers.mortal.gravitas.ChargedPunch.WIND);
	}

	/** Keep accepting strokes even while normal locomotion owns the body. */
	public static boolean fistsUp(Player player) {
		SwingAnim anim = of(player);
		return anim != null && anim.style == Style.FIST && (anim.state != 0 || anim.guard != null
			|| player.tickCount < anim.fistsUntil || FightMode.recentCast(player));
	}

	private SwingAnim(int tick, Style style) {
		this.started = tick;
		this.style = style;
		this.edgeTo = 0;
	}

	static void init() {
		HeldKinds.init();
		ClientTickEvents.END_CLIENT_TICK.register(SwingAnim::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PLAYERS.clear());
	}

	/**
	 * The style {@code player} is drawn in now, or null: with a greatsword always (it takes both hands to carry), with any
	 * other weapon, or bare fists, in combat mode, unless they're drinking, aiming or holding up a shield.
	 */
	static @Nullable Style style(Player player) {
		if (!FightModules.SWINGS || !player.isAlive() || player.isSleeping() || player.isSpectator()) {
			return null;
		}
		ItemStack held = player.getMainHandItem();
		if (Greatsword.is(held)) {
			return Style.GREATSWORD;
		}
		return FightMode.on(player) && !player.isUsingItem() ? Fists.style(player) : null;
	}

	/** Whether {@code entity}'s strokes and guard are the fight core's to draw now, so a power's own poses for them stand aside. */
	public static boolean draws(Entity entity) {
		return entity instanceof Player player && animates(player) && (style(player) != Style.FIST || fistsUp(player));
	}

	static boolean animates(Player player) {
		if (style(player) != null) {
			return true;
		}
		if (!com.jaymospowers.fight.FightModules.shieldsOn() || !player.isAlive() || player.isSleeping() || player.isSpectator()
			|| com.jaymospowers.fight.Shields.hand(player) == null) {
			return false;
		}
		SwingAnim anim = PLAYERS.get(player.getId());
		return anim != null && anim.shieldGuard && anim.guard != null;
	}

	/** Whether {@code entity} is raising {@code stack} as a shield on the new core (drives the {@code using_item} model). */
	public static boolean shielding(net.minecraft.world.entity.LivingEntity entity, ItemStack stack) {
		if (!com.jaymospowers.fight.FightModules.shieldsOn() || !HeldKinds.shield(stack)) {
			return false;
		}
		if (entity instanceof Player player) {
			if (player == Minecraft.getInstance().player && GuardClient.shielding()) {
				net.minecraft.world.InteractionHand hand = GuardClient.shieldHand();
				return hand != null && player.getItemInHand(hand) == stack;
			}
			SwingAnim anim = PLAYERS.get(player.getId());
			return anim != null && anim.shieldGuard && anim.guard != null && com.jaymospowers.fight.Shields.held(player) == stack;
		}
		return entity instanceof net.minecraft.world.entity.Mob mob && MobSwingPose.shielding(mob, stack);
	}

	/** Whether {@code body} holds a shield up on the new core. Kitchen asks by reflection (its BodySigns), to set its legs behind it. */
	public static boolean shieldUp(net.minecraft.world.entity.LivingEntity body) {
		return shielding(body, body.getOffhandItem()) || shielding(body, body.getMainHandItem());
	}

	/** How far through a shield bash this animation is (0..1), or 0 if not bashing. */
	float bashProgress(float tick) {
		float age = tick - this.bashAt;
		return age >= 0.0F && age < GuardStance.BASH ? age / GuardStance.BASH : 0.0F;
	}

	static @Nullable SwingAnim of(Entity entity) {
		return PLAYERS.get(entity.getId());
	}

	private static void tick(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null) {
			PLAYERS.clear();
			return;
		}
		PLAYERS.int2ObjectEntrySet().removeIf(e -> !(level.getEntity(e.getIntKey()) instanceof Player p) || !animates(p));
		for (Player player : level.players()) {
			if (!animates(player)) {
				continue;
			}
			SwingAnim anim = get(player);
			if (anim.style == Style.FIST && (anim.state != 0 || anim.guard != null || player.isSwinging() || player.isBlocking()
				|| EvadePose.boxer(player, 0.0F) != null || GrapplePose.poses(player)
				|| usingHands(player))) {
				anim.fistsUntil = player.tickCount + FightMode.FIST_TICKS;
			}
			anim.movement = locomotion(player);
			if (anim.state == 0 && anim.guard == null) {
				anim.updateMovement(player.tickCount);
			}
		}
	}

	/** Whether your stroke, as far as it's known here, gives way to a dodge now ({@link Swing#yields}). */
	static boolean yields(Player player) {
		SwingAnim anim = of(player);
		return anim == null || anim.state == 0 || anim.move == null || anim.freeRecovery || Swing.yields(anim.state == 2, anim.move, (int) anim.strokeTime(player.tickCount));
	}

	/** Whether {@code entity} is in a stroke (not its recovery). */
	static boolean swinging(Entity entity) {
		SwingAnim anim = of(entity);
		return anim != null && anim.striking();
	}

	/** A dodge of your own cuts the stroke and the guard here and now, not a round trip later: a hard cut, no blend. */
	static void cut(Player player) {
		SwingAnim anim = of(player);
		if (anim == null) {
			return;
		}
		if (anim.guard != null) {
			anim.setGuard(null, player.tickCount);
		}
		if (anim.state != 0) {
			anim.state = 0;
			anim.move = null;
			anim.transition(locomotion(player), player.tickCount, 0, 0);
		}
	}

	/** The server says where {@code id}'s swing is. */
	static void phase(Swing.Phase phase) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || !(client.level.getEntity(phase.id()) instanceof Player player) || !animates(player)) {
			return;
		}
		SwingAnim anim = get(player);
		int tick = player.tickCount;
		Style style = phase.style() >= 0 && phase.style() < Style.values().length ? Style.values()[phase.style()] : anim.style;
		boolean kick = style == Style.FIST && style != anim.style && Fists.kick(style, style.move(phase.move()));
		if (phase.state() != 0 && style != anim.style && !kick) {
			return; // (the hand has changed since)
		}
		if (anim.style == Style.FIST && (phase.state() != 0 || anim.state != 0)) {
			anim.fistsUntil = tick + FightMode.FIST_TICKS;
		}
		Move next = style.move(phase.move());
		if (phase.state() == 0 || next == null) {
			if (anim.state != 0) {
				anim.state = 0;
				anim.move = null;
				anim.transition(locomotion(player), tick, 0, 5);
			}
			return;
		}
		boolean striking = phase.state() == 1;
		Motion clip = striking ? next.clip() : next.recoveryClip();
		if (!striking && anim.state == phase.state() && anim.move == next && anim.motion == clip && !phase.recoil()) {
			return;
		}
		boolean guarding = anim.guard != null || anim.lowering && tick - anim.blendStart < anim.blendTicks;
		anim.state = phase.state();
		anim.freeRecovery = !striking && Swing.freeRecovery(style, next, phase.recoil());
		anim.move = next;
		boolean fists = style == Style.FIST && !kick;
		if (kick && striking) {
			anim.kickOver = anim.style.clips.get(anim.movement) == null ? Motion.IDLE : anim.movement;
		}
		// (a linked stroke leaves from the last one's follow-through, further off than its end)
		// (a stroke stopping to wait, or going on from there, is the same one: it only eases over what the wire was late by)
		boolean on = striking && anim.waits && !phase.held() && anim.motion == clip;
		int blend = phase.held() ? 2 : on ? 1 : fists ? 1 : striking && phase.timed() ? Math.min(5, next.peak() / 2) : striking ? Math.min(next.index() == 0 ? 5 : 4, next.peak() / 3)
			: clip == Motion.PLUNGE_RECOVERY ? 6 : 2; // (from over the head to the ground: in fewer ticks that's a jump)
		anim.transition(clip, tick, phase.elapsed(), phase.elapsed() > (clip == Motion.PLUNGE_RECOVERY ? 2 : 0) && !guarding && !on && !phase.held() ? 0 : blend); // (a landing is told a tick late at times: cut, the weapon was in another place at once)
		anim.ahead = phase.ahead();
		anim.waits = phase.held();
		anim.hands = phase.hands();
		anim.rate = Swing.pace(phase.paced(), next);
		anim.running = phase.running();
		anim.timed = phase.timed();
		anim.guard = null;
		anim.lowering = guarding;
		if (FightModules.HIT_FEEL && phase.recoil()) {
			anim.impactTick = tick;
			anim.impactStrength = 1.4F;
		}
	}

	/** The server's word on {@code id}'s guard. */
	static void guard(Guard.State state) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || !(client.level.getEntity(state.id()) instanceof Player player)) {
			return;
		}
		if (!animates(player) && !(state.up() && state.shield() && com.jaymospowers.fight.FightModules.shieldsOn()
			&& com.jaymospowers.fight.Shields.hand(player) != null)) {
			return;
		}
		SwingAnim anim = get(player);
		int tick = player.tickCount;
		GuardStance to = state.up() ? GuardStance.values()[Math.clamp(state.stance(), 0, GuardStance.values().length - 1)] : null;
		anim.shieldGuard = state.up() && state.shield();
		if (player != client.player || to == null || anim.guard == null) {
			// (your own steps are drawn as you make them, and the server's word on them comes in a step behind)
			anim.setGuard(to, tick);
		}
		switch (state.event()) {
			case BASH -> anim.bashAt = tick;
			case BLOCK, PARRY -> {
				if (!FightModules.HIT_FEEL) {
					return;
				}
				anim.impactTick = tick;
				anim.impactStrength = state.event() == Guard.Event.PARRY ? 0.6F : 1.0F;
			}
			case NONE -> {
			}
		}
	}

	/** Your own guard, drawn as the key goes down; not over a stroke, which it waits for. */
	static void predictGuard(Player player, @Nullable GuardStance stance, boolean shield) {
		if (!animates(player) && !(stance != null && shield && com.jaymospowers.fight.FightModules.shieldsOn()
			&& com.jaymospowers.fight.Shields.hand(player) != null)) {
			return;
		}
		SwingAnim anim = get(player);
		anim.shieldGuard = stance != null && shield;
		if (stance == null || anim.state == 0 || anim.freeRecovery) {
			anim.setGuard(stance, player.tickCount);
		}
	}

	private void setGuard(@Nullable GuardStance to, int tick) {
		if (this.guard == to || to != null && this.state == 1) {
			return;
		}
		if (this.style == Style.FIST) {
			this.fistsUntil = tick + FightMode.FIST_TICKS;
		}
		GuardStance was = this.guard;
		if (to == null) {
			transition(this.movement, tick, 0, 5);
			this.guard = null;
			this.lowering = true;
			return;
		}
		if (this.state != 0) {
			this.state = 0;
			this.move = null;
		}
		transition(this.motion, tick, tick - this.started, was == null ? GuardStance.RAISE : GuardStance.STEP);
		this.stepping = was != null;
		this.guard = to;
		this.guardAt = tick;
	}

	/** {@code player}'s animation, begun afresh (with the weapon coming up) when the weapon in hand is of another style. */
	private static SwingAnim get(Player player) {
		Style style = style(player);
		SwingAnim anim = PLAYERS.get(player.getId());
		if (anim == null || style != null && anim.style != style) {
			anim = new SwingAnim(player.tickCount, style == null ? Style.SWORD : style);
			PLAYERS.put(player.getId(), anim);
		}
		anim.grip = com.jaymospowers.fight.School.grip(player, anim.style);
		anim.pair = com.jaymospowers.fight.Wield.pair(player);
		anim.edgeTo = anim.style.edgeTo(anim.offStroke() ? player.getOffhandItem() : player.getMainHandItem());
		return anim;
	}

	/** Whether the clip playing is a kick thrown with a weapon in hand, or the foot coming back from one. */
	boolean kicking() {
		return this.style != Style.FIST && (this.motion == Motion.FRONT_KICK || this.motion == Motion.BARE_RECOVERY);
	}

	private @Nullable Clip clip() {
		return (kicking() ? Style.FIST : this.style).clips.get(this.motion);
	}

	private void updateMovement(int tick) {
		Clip clip = clip();
		if (clip == null) {
			return;
		}
		boolean finished = tick - this.started >= clip.duration();
		if (this.motion == Motion.EQUIP && !finished) {
			return;
		}
		if (this.movement != this.motion) {
			transition(this.movement, tick, 0, this.movement == Motion.AIRBORNE ? 4 : 6);
		}
	}

	private static Motion locomotion(Player player) {
		if (!player.onGround() && !player.isPassenger()) {
			return Motion.AIRBORNE;
		}
		boolean moving = player.walkAnimation.speed() > 0.04F;
		if (player.isCrouching()) {
			return moving ? Motion.CROUCH_WALK : Motion.CROUCH_IDLE;
		}
		if (!moving) {
			return Motion.IDLE;
		}
		return player.isSprinting() ? Motion.SPRINT : Motion.WALK;
	}

	private void transition(Motion next, int tick, int elapsed, int blend) {
		if (clip() == null) {
			blend = 0;
		}
		if (blend > 0) {
			float[] now = sample(tick, this.lastSwing);
			if (now != null) {
				System.arraycopy(now, 0, this.from, 0, CHANNELS);
				System.arraycopy(this.second, 0, this.secondFrom, 0, CHANNELS);
				// (come round, it's as good as never turned: nothing unwinds)
				this.from[SPIN] = Mth.wrapDegrees(this.from[SPIN]);
			}
		}
		this.lowering = false;
		this.motion = next;
		this.started = tick - elapsed;
		this.rate = 1.0F;
		this.ahead = 0.0F;
		this.waits = false;
		this.blendStart = tick;
		this.blendTicks = blend;
		this.impactStrength = 0;
	}

	/** Whether the stroke going on (or being come back from) is a pair's off hand's. */
	boolean offStroke() {
		return this.pair && this.state != 0 && this.hands == 1;
	}

	/** Whether the blade is in a stroke's swing now (for the trail). */
	boolean striking() {
		return this.state == 1 && this.move != null;
	}

	/** The time into the current stroke (its move's own ticks), at {@code tick} (with the partial tick). */
	float strokeTime(float tick) {
		return this.waits ? this.ahead : (tick - this.started) * this.rate + this.ahead;
	}

	/** Drawn back and held, the pose sinks a little further into it and shakes as the blow gathers; full, it shakes harder. */
	private void strain(float tick) {
		shake(this.pose, tick - this.started, tick);
	}

	/** {@code pose}, held back or against another blade for {@code held} ticks, at {@code tick}. */
	static void shake(float[] pose, float held, float tick) {
		float share = com.jaymospowers.fight.Hold.share((int) held);
		if (share <= 0.0F) {
			return;
		}
		float shake = Mth.sin(tick * 2.7F) * (share >= 1.0F ? 1.0F : 0.55F * share);
		pose[TWIST] -= 4.0F * share;
		pose[BLADE_LIFT] += shake * 1.6F;
		pose[REACH_LIFT] += shake * 0.9F;
		pose[LEAN] += shake * 0.4F;
	}

	/** How far your view was round with a turning kick (degrees), and when that was asked. */
	private float viewAt, viewAsked;

	/**
	 * How far your own view is round with a turning stroke at {@code tick} (degrees, to the right; {@link BodyClips#viewTurn}).
	 * One cut short goes on to the nearer way round rather than snapping back.
	 */
	float viewTurn(float tick, int hand) {
		float since = Math.clamp(tick - this.viewAsked, 0.0F, 1.0F);
		this.viewAsked = tick;
		float now = striking() ? BodyClips.viewTurn(this.motion, strokeTime(tick)) * hand : 0.0F;
		if (now == 0.0F && this.viewAt != 0.0F) {
			float left = Mth.wrapDegrees(this.viewAt), step = VIEW_HOME * since;
			now = Math.abs(left) <= step ? 0.0F : left - Math.copySign(step, left);
		}
		return this.viewAt = now;
	}

	/** Degrees a tick a turned view comes home by. */
	private static final float VIEW_HOME = 60.0F;

	/** The time that's drawn at {@code tick}: held, then catching up. Only drawn: the start of a stroke and the server's clock stay as they are. */
	float drawn(float tick) {
		float age = tick - this.heldAt;
		if (this.heldAt < 0 || age < 0 || age >= CAUGHT_UP) {
			return tick;
		}
		return this.heldFrom + Math.max(0, age - HELD) * ((this.heldAt + CAUGHT_UP - this.heldFrom) / (CAUGHT_UP - HELD));
	}

	/** The pose at {@code tick} (game ticks with the partial), the legs at {@code limbSwing}. */
	float @Nullable [] sample(float tick, float limbSwing) {
		tick = drawn(tick);
		Clip clip = clip();
		if (clip == null) {
			return null;
		}
		this.lastSwing = limbSwing;
		float motionTime = strokeTime(tick);
		if (this.guard != null) {
			return guardPose(tick);
		}
		if (kicking()) {
			return kickPose(clip, motionTime, limbSwing, tick);
		}
		if (striking() && !this.waits && !this.ownView && this.style != com.jaymospowers.fight.Style.FIST) {
			gathered(clip, motionTime, this.rate * (this.motion == Motion.PLUNGE ? DIVES : 1.0F), this.pose);
		} else {
			clip.sample(sampleTime(this.motion, clip, motionTime, limbSwing), this.pose);
		}
		if (this.running && striking()) {
			com.jaymospowers.fight.Strings.runningPose(this.pose, motionTime);
		}
		if (this.waits && striking()) {
			strain(tick);
		}
		int tail = switch (this.motion) {
			case EQUIP, RECOVERY_01, RECOVERY_02, RECOVERY_03, PLUNGE_RECOVERY -> 7;
			case RECOVERY_04, RECOVERY_05, RECOVERY_06, BARE_RECOVERY -> 4;
			default -> 0;
		};
		if (this.movement != Motion.IDLE && tail > 0 && motionTime > clip.duration() - tail) {
			Clip target = this.style.clips.get(this.movement);
			if (target != null) {
				target.sample(sampleTime(this.movement, target, 0, limbSwing), this.returnPose);
				blendTo(this.returnPose, 1 - (clip.duration() - motionTime) / tail);
			}
		}
		hands(this.state == 0 ? 2 : this.hands);
		return finish(tick);
	}

	/** The weapon carried as it was, and the kick's lean and legs over it: only how far the clip moves from the stance it starts in. */
	private float[] kickPose(Clip clip, float time, float limbSwing, float tick) {
		Clip carry = this.style.clips.get(this.kickOver);
		if (carry == null) {
			return this.pose;
		}
		carry.sample(sampleTime(this.kickOver, carry, time, limbSwing), this.pose);
		hands(2);
		clip.sample(0.0F, this.kickRest);
		clip.sample(Math.min(time, clip.duration()), this.kickPose);
		for (int channel : KICK) {
			this.pose[channel] += this.kickPose[channel] - this.kickRest[channel];
		}
		return finish(tick);
	}

	private static final int[] KICK = {TWIST, LEAN, BANK, HEAD_YAW, HEAD_PITCH, STRIDE, MAIN_LEG, MAIN_LEG + 1, MAIN_LEG + 2, MAIN_LEG + 3, OFF_LEG, OFF_LEG + 1, OFF_LEG + 2, OFF_LEG + 3};

	/** Lays the frame on both hands of a pair; at rest both are carried alike. */
	private void hands(int hands) {
		if (this.pair) {
			System.arraycopy(this.pose, 0, this.clipPose, 0, CHANNELS);
			com.jaymospowers.fight.Wield.split(this.clipPose, hands, com.jaymospowers.fight.Wield.rest(this.style, this.rest), this.pose, this.second);
		}
	}

	/**
	 * How far {@code #pose} goes toward a boxing style's own stance at {@code tick}: all the way at rest, eased into over
	 * {@link #SETTLE} ticks, and dropped as a punch or a guard starts.
	 */
	float settle(float tick) {
		float since = Math.clamp(tick - this.settledAt, 0.0F, SETTLE);
		this.settledAt = tick;
		boolean rest = this.state == 0 && this.guard == null;
		this.settled = Math.clamp(this.settled + (rest ? since / SETTLE : -since), 0.0F, 1.0F);
		return this.settled * this.settled * (3.0F - 2.0F * this.settled);
	}

	private static final float SETTLE = 6.0F;
	/** How far a boxer is into being spent (0 to 1), and when that was last asked. */
	private float spent, spentAt;

	/** How spent a boxer looks at {@code tick}: into it and out of it over half a second. */
	float spent(float tick, boolean gassed) {
		float since = Math.clamp((tick - this.spentAt) / 10.0F, 0.0F, 1.0F);
		this.spentAt = tick;
		return this.spent = Math.clamp(this.spent + (gassed ? since : -since), 0.0F, 1.0F);
	}

	/** How far into (or out of) a guard the pose is at {@code tick}, 0 to 1. */
	float guarding(float tick) {
		float since = Math.clamp((tick - this.blendStart) / Math.max(1, this.blendTicks), 0.0F, 1.0F);
		if (this.guard != null) {
			return this.stepping ? 1.0F : since;
		}
		return this.lowering ? 1.0F - since : 0.0F;
	}

	/** The guard held: its pose, breathing a little, the feet left to the walk, and a bash's shove over it. */
	private float[] guardPose(float tick) {
		System.arraycopy(this.shieldGuard ? this.guard.shieldPose(this.grip) : this.guard.pose(this.grip), 0, this.pose, 0, CHANNELS);
		if (this.ownView && !this.shieldGuard) {
			GuardView.place(this.guard, this.grip, this.pose);
		}
		float breath = Mth.sin((tick - this.guardAt) * 0.12F);
		this.pose[REACH_LIFT] += breath * 0.8F;
		this.pose[BLADE_LIFT] += breath * 1.2F;
		if (this.movement != Motion.IDLE && this.movement != Motion.CROUCH_IDLE) {
			this.pose[STRIDE] = 0.0F;
		}
		GuardStance.bash(tick - this.bashAt, this.pose, this.grip);
		System.arraycopy(this.pose, 0, this.second, 0, CHANNELS);
		return finish(tick);
	}

	/** Eases {@link #pose} out of the pose it left, and jolts it if a blow has just met it. */
	private float[] finish(float tick) {
		if (this.blendTicks > 0 && tick - this.blendStart < this.blendTicks) {
			float back = Math.min(1, 1 - (tick - this.blendStart) / this.blendTicks);
			if (this.motion == Motion.PLUNGE_RECOVERY) {
				// (a landing cuts the dive's stroke short as it's at its quickest: it goes on from there as fast, and slows down)
				lean(this.from, back * back);
			} else {
				blendTo(this.from, back);
			}
			for (int i = 1; this.pair && i < CHANNELS; i++) {
				this.second[i] = Mth.lerp(back * back * (3 - 2 * back), this.second[i], this.secondFrom[i]);
			}
		}
		float sinceImpact = tick - this.impactTick;
		if (this.impactStrength > 0 && sinceImpact >= 0 && sinceImpact < 7) {
			float recoil = this.impactStrength * Mth.sin(sinceImpact * 0.9F) * (1 - sinceImpact / 7);
			this.pose[REACH] -= recoil * 1.35F;
			if (this.grip == com.jaymospowers.fight.anim.BodyRig.Grip.FISTS) {
				this.pose[OFF_REACH] -= recoil * 1.35F;
			}
			this.pose[BLADE_LIFT] += recoil * 8;
			this.pose[LEAN] -= recoil * 5;
			this.pose[HEAD_PITCH] -= recoil * 5;
		}
		return this.pose;
	}

	private void blendTo(float[] target, float progress) {
		float t = Math.clamp(progress, 0.0F, 1.0F);
		lean(target, t * t * (3 - 2 * t));
	}

	/** {@link #pose} {@code weight} of the way to {@code target}. */
	private void lean(float[] target, float weight) {
		for (int i = 1; i < CHANNELS; i++) {
			this.pose[i] = Mth.lerp(weight, this.pose[i], target[i]);
		}
	}

	/** How long before its time a weapon's stroke, as others see it, starts to go where the clip goes, and how long after it comes to rest (ticks); and how much longer for a plunge's, which comes down from over the head. */
	private static final float GATHER = 0.8F, DIVES = 1.5F;
	/** (the render thread's own) */
	private static final float[] NEAR = new float[CHANNELS];

	/**
	 * {@code clip} at {@code time}, each part of it setting off a little sooner and coming to rest a little later: a thrust that
	 * goes from drawn back to all the way out between two ticks is seen on its way. It's through its middle when it was, and the
	 * blow lands when it did. {@code rate}: the clip's ticks to a game tick.
	 */
	static void gathered(Clip clip, float time, float rate, float[] pose) {
		clip.sample(time, pose);
		float round = Math.min(GATHER * rate, Math.min(time, clip.duration() - time));
		if (round <= 0.0F) {
			return;
		}
		float[] near = NEAR;
		for (int i = 1; i < CHANNELS; i++) {
			pose[i] *= 0.5F;
		}
		for (int side = -1; side <= 1; side += 2) {
			clip.sample(time + side * round, near);
			for (int i = 1; i < CHANNELS; i++) {
				pose[i] += near[i] * 0.25F;
			}
		}
	}

	private static float sampleTime(Motion motion, Clip clip, float elapsed, float limbSwing) {
		return switch (motion) {
			case WALK, SPRINT, CROUCH_WALK -> (limbSwing * 0.6662F / Mth.TWO_PI % 1.0F) * clip.duration();
			case IDLE, CROUCH_IDLE, GUARD_IDLE -> elapsed % clip.duration();
			default -> elapsed;
		};
	}
}
