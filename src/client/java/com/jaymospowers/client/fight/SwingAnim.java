package com.jaymospowers.client.fight;

import static com.jaymospowers.fight.anim.BodyClips.*;

import com.jaymospowers.fight.FightMode;
import com.jaymospowers.fight.FightModules;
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
 * ThirdPersonAnimation, without the guard and air moves that come in later steps): carried at rest, walking, running,
 * crouched or in the air, the equip when it comes out, and the strokes and recoveries the server's swing calls for
 * ({@link Swing.Phase}). A change blends from the pose it left, and a blow thrown back off a wall or out of a clash
 * jolts the recovery.
 */
public final class SwingAnim {
	private static final Int2ObjectOpenHashMap<SwingAnim> PLAYERS = new Int2ObjectOpenHashMap<>();

	private final float[] from = new float[CHANNELS];
	private final float[] pose = new float[CHANNELS];
	private final float[] returnPose = new float[CHANNELS];
	/** How the weapon in hand fights, and how far from the grip it lands. */
	Style style;
	float edgeTo;
	Motion motion = Motion.EQUIP;
	private Motion movement = Motion.IDLE;
	/** The server's swing: 0 none, 1 striking, 2 recovering; and its move. */
	int state;
	@Nullable Move move;
	private int started;
	private int blendStart;
	private int blendTicks;
	private float lastSwing;
	private int impactTick = Integer.MIN_VALUE;
	private float impactStrength;

	private SwingAnim(int tick, Style style) {
		this.started = tick;
		this.style = style;
		this.edgeTo = 0;
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(SwingAnim::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PLAYERS.clear());
	}

	/**
	 * The style {@code player} is drawn in now, or null: with a greatsword always (it takes both hands to carry), with any
	 * other weapon in combat mode, unless they're drinking, aiming or holding up a shield.
	 */
	static @Nullable Style style(Player player) {
		if (!FightModules.SWINGS || !player.isAlive() || player.isSleeping() || player.isSpectator()) {
			return null;
		}
		ItemStack held = player.getMainHandItem();
		if (Greatsword.is(held)) {
			return Style.GREATSWORD;
		}
		return FightMode.on(player) && !player.isUsingItem() ? Style.of(held) : null;
	}

	static boolean animates(Player player) {
		return style(player) != null;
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
			anim.movement = locomotion(player);
			if (anim.state == 0) {
				anim.updateMovement(player.tickCount);
			}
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
		if (phase.state() != 0 && style != anim.style) {
			return; // (the hand has changed since)
		}
		Move[] moves = style.moves;
		Move next = phase.move() >= 0 && phase.move() < moves.length ? moves[phase.move()] : null;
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
		if (anim.state == phase.state() && anim.move == next && anim.motion == clip && !phase.recoil()) {
			return;
		}
		anim.state = phase.state();
		anim.move = next;
		int blend = striking ? Math.min(next.index() == 0 ? 5 : 4, next.peak() / 3) : 2;
		anim.transition(clip, tick, phase.elapsed(), phase.elapsed() > 0 ? 0 : blend);
		if (phase.recoil()) {
			anim.impactTick = tick;
			anim.impactStrength = 1.4F;
		}
	}

	/** {@code player}'s animation, begun afresh (with the weapon coming up) when the weapon in hand is of another style. */
	private static SwingAnim get(Player player) {
		Style style = style(player);
		SwingAnim anim = PLAYERS.get(player.getId());
		if (anim == null || style != null && anim.style != style) {
			anim = new SwingAnim(player.tickCount, style == null ? Style.GREATSWORD : style);
			PLAYERS.put(player.getId(), anim);
		}
		anim.edgeTo = anim.style.edgeTo(player.getMainHandItem());
		return anim;
	}

	private void updateMovement(int tick) {
		Clip clip = this.style.clips.get(this.motion);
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
		if (this.style.clips.get(this.motion) == null) {
			blend = 0;
		}
		if (blend > 0) {
			float[] now = sample(tick, this.lastSwing);
			if (now != null) {
				System.arraycopy(now, 0, this.from, 0, CHANNELS);
			}
		}
		this.motion = next;
		this.started = tick - elapsed;
		this.blendStart = tick;
		this.blendTicks = blend;
		this.impactStrength = 0;
	}

	/** Whether the blade is in a stroke's swing now (for the trail). */
	boolean striking() {
		return this.state == 1 && this.move != null;
	}

	/** The time into the current stroke, at {@code tick} (with the partial tick). */
	float strokeTime(float tick) {
		return tick - this.started;
	}

	/** The pose at {@code tick} (game ticks with the partial), the legs at {@code limbSwing}. */
	float @Nullable [] sample(float tick, float limbSwing) {
		Clip clip = this.style.clips.get(this.motion);
		if (clip == null) {
			return null;
		}
		this.lastSwing = limbSwing;
		float motionTime = tick - this.started;
		clip.sample(sampleTime(this.motion, clip, motionTime, limbSwing), this.pose);
		int tail = switch (this.motion) {
			case EQUIP, RECOVERY_01, RECOVERY_02, RECOVERY_03 -> 7;
			default -> 0;
		};
		if (this.movement != Motion.IDLE && tail > 0 && motionTime > clip.duration() - tail) {
			Clip target = this.style.clips.get(this.movement);
			if (target != null) {
				target.sample(sampleTime(this.movement, target, 0, limbSwing), this.returnPose);
				blendTo(this.returnPose, 1 - (clip.duration() - motionTime) / tail);
			}
		}
		if (this.blendTicks > 0 && tick - this.blendStart < this.blendTicks) {
			blendTo(this.from, 1 - (tick - this.blendStart) / this.blendTicks);
		}
		float sinceImpact = tick - this.impactTick;
		if (this.impactStrength > 0 && sinceImpact >= 0 && sinceImpact < 7) {
			float recoil = this.impactStrength * Mth.sin(sinceImpact * 0.9F) * (1 - sinceImpact / 7);
			this.pose[REACH] -= recoil * 1.35F;
			this.pose[BLADE_LIFT] += recoil * 8;
			this.pose[LEAN] -= recoil * 5;
			this.pose[HEAD_PITCH] -= recoil * 5;
		}
		return this.pose;
	}

	private void blendTo(float[] target, float progress) {
		float t = Math.clamp(progress, 0.0F, 1.0F);
		float weight = t * t * (3 - 2 * t);
		for (int i = 1; i < CHANNELS; i++) {
			this.pose[i] = Mth.lerp(weight, this.pose[i], target[i]);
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
