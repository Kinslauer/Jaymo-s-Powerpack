package com.jaymospowers.client.power.web;

import com.jaymospowers.client.KneelLegs;
import com.jaymospowers.client.KneelWalk;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.power.web.WebExecutions;
import com.jaymospowers.power.web.WebExecutions.Move;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * (0.16.8) How the symbiote's executions look ({@link WebExecutions}), for everyone, the way FinisherPose draws a
 * weapon's: the body turned to face whoever lies downed, a step in toward them if they lie further off than the move
 * reaches, and the move played key by key ({@link #KEYS}, one table per {@link Move}, its ticks matching the server's
 * length and beats). Each key sets how far the body sinks (onto a knee, into a crouch; below the ground for a leap),
 * how far it bends forward from the hips and turns, both arms, both legs (as the world sees them, so they stay planted
 * under the bend), the head, a lunge forward (a knee drop landing on them, a stomp), whether the teeth are bared
 * ({@code mouth}: WebHulk.teeth opens the jaw for the bite) and how far the tendrils reach ({@code tendril}:
 * WebTendrilLayer.execution draws them from the shoulder roots into the body, {@link #tendrilEnds}). Between keys it
 * eases, and the whole pose eases in and out ({@link WebEase}) from whatever the body was doing (the hunch, the brute
 * walk, vanilla), so nothing snaps. Your own execution is watched from behind (FinisherPose's cinematic view covers it).
 */
public final class WebExecutionPose {
	// ===== the knobs ================================================================================================
	/** Ticks the pose takes to blend in and out. */
	static final float BLEND_TICKS = 4.0F;
	/** How far ahead the moves reach (blocks): someone lying further off is stepped in toward, up to {@link #STEP_MAX}. */
	static final float REACH = 1.3F, STEP_MAX = 1.4F;
	/** The hips over the feet (blocks, before your size): the bend and the turn are about them. */
	static final float HIP = 0.75F;
	/** The head's turn after the body is kept within this (degrees). */
	static final float HEAD_TURN = 50.0F;
	// ================================================================================================================

	/**
	 * A key: at tick {@code t}; sink (blocks), bend and turn (degrees), the arms' x y z (radians), the legs, the head
	 * (radians), the lunge ahead (blocks), the teeth bared (0-1), the tendrils' reach (0-1).
	 */
	public record Key(float t, float sink, float pitch, float twist, float rax, float ray, float raz, float lax, float lay, float laz,
		float rightLeg, float leftLeg, float head, float lunge, float mouth, float tendril) {
		Key lunge(float ahead) {
			return new Key(t, sink, pitch, twist, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, ahead, mouth, tendril);
		}

		Key mouth(float open) {
			return new Key(t, sink, pitch, twist, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, lunge, open, tendril);
		}

		Key tendril(float reach) {
			return new Key(t, sink, pitch, twist, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, lunge, mouth, reach);
		}

		Key at(float when) {
			return new Key(when, sink, pitch, twist, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, lunge, mouth, tendril);
		}

		Key turned(float when, float turn) {
			return new Key(when, sink, pitch, turn, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, lunge, mouth, tendril);
		}
	}

	private static Key k(float t, float sink, float pitch, float twist, float rax, float ray, float raz, float lax, float lay, float laz,
		float rightLeg, float leftLeg, float head) {
		return new Key(t, sink, pitch, twist, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, 0.0F, 0.0F, 0.0F);
	}

	/** Standing at the start and the end of every move: arms low, looking down at them. */
	private static Key rest(float t) {
		return k(t, 0.0F, 0.0F, 0.0F, -0.25F, 0.0F, 0.05F, -0.25F, 0.0F, -0.05F, 0.0F, 0.0F, 0.35F);
	}

	/** Bent double over them, arms reaching down to take hold. */
	private static Key stoop(float t) {
		return k(t, 0.35F, 45, 0, -0.9F, -0.3F, 0.1F, -0.9F, 0.3F, -0.1F, -0.5F, 0.4F, 0.6F);
	}

	/** Down on one knee at them. */
	private static Key kneel(float t, float pitch, float rax, float ray, float raz, float lax, float lay, float laz, float head) {
		return k(t, 0.45F, pitch, 0, rax, ray, raz, lax, lay, laz, -1.15F, 1.35F, head);
	}

	/** Astride them on both knees, lunged onto them. */
	private static Key astride(float t, float pitch, float rax, float ray, float raz, float lax, float lay, float laz, float head) {
		return k(t, 0.5F, pitch, 0, rax, ray, raz, lax, lay, laz, -1.25F, -1.25F, head).lunge(0.5F);
	}

	/** Every move's keys. */
	static final Map<Move, Key[]> KEYS = new EnumMap<>(Move.class);

	static {
		// ---- the thin suit ----------------------------------------------------------------------------------------------
		// Knee Drop: a crouch, a leap, both knees landing on the chest, the head taken in both hands and wrenched round
		KEYS.put(Move.KNEE_TWIST, new Key[] {
			rest(0),
			k(6, 0.25F, 22, 0, -0.9F, 0.1F, 0.1F, -0.9F, -0.1F, -0.1F, -0.4F, 0.3F, 0.55F),
			k(11, -0.55F, 10, 0, -2.4F, 0.1F, 0.3F, -2.4F, -0.1F, -0.3F, -1.3F, -1.3F, 0.5F).lunge(0.25F),
			astride(16, 38, -0.9F, -0.2F, 0.1F, -0.9F, 0.2F, -0.1F, 0.7F),
			astride(22, 40, -0.6F, -0.4F, 0.05F, -0.6F, 0.4F, -0.05F, 0.7F),
			astride(30, 42, -0.55F, -0.3F, 0, -0.5F, 0.35F, 0, 0.72F).turned(30, -10),
			astride(36, 42, -0.3F, -0.65F, 0.2F, -0.65F, 0.6F, -0.1F, 0.75F).turned(36, 22),
			astride(40, 36, -0.4F, -0.3F, 0.1F, -0.4F, 0.3F, -0.1F, 0.6F).turned(40, 8),
			rest(44)});
		// Heel Stomp: the right leg raised high, arms out for balance, the heel brought down on the head, raised, and down again
		Key heelUp = k(0, -0.05F, -8, 0, -0.6F, -0.5F, 0.3F, -0.6F, 0.5F, -0.3F, -1.6F, 0.1F, 0.55F);
		Key heelDown = k(0, 0.12F, 20, 0, -0.3F, -0.2F, 0.2F, -0.3F, 0.2F, -0.2F, 0.05F, 0.1F, 0.7F).lunge(0.4F);
		KEYS.put(Move.HEEL_STOMP, new Key[] {
			rest(0),
			heelUp.at(6), heelDown.at(12), heelDown.at(14),
			heelUp.at(17), k(22, 0.2F, 28, 0, -0.25F, -0.2F, 0.2F, -0.25F, 0.2F, -0.2F, 0.05F, 0.15F, 0.75F).lunge(0.4F),
			heelDown.at(26),
			rest(30)});
		// Lift and Slam: stooped to take the collar in the right hand, hauled up and held at arm's length, then slammed down
		KEYS.put(Move.LIFT_SLAM, new Key[] {
			rest(0),
			stoop(6),
			k(12, 0.1F, 10, -6, -1.6F, -0.25F, 0.1F, -0.6F, 0.2F, -0.1F, -0.2F, 0.2F, 0.45F),
			k(18, 0.0F, -10, -10, -2.2F, -0.2F, 0.15F, -0.5F, 0.2F, -0.1F, -0.1F, 0.1F, 0.0F),
			k(26, 0.0F, -12, -8, -2.3F, -0.2F, 0.15F, -0.5F, 0.3F, -0.1F, -0.1F, 0.1F, -0.05F),
			k(30, 0.3F, 42, 6, -0.4F, -0.3F, 0.05F, -0.8F, 0.3F, -0.1F, -0.8F, 0.65F, 0.65F).lunge(0.3F),
			k(34, 0.28F, 38, 4, -0.5F, -0.3F, 0.05F, -0.7F, 0.3F, -0.1F, -0.8F, 0.65F, 0.6F).lunge(0.3F),
			rest(40)});
		// Choke-out: kneeling behind them, the right arm locked round the neck and the left clamped over it, tightened
		// twice, leaning back on it, until the neck goes
		Key choke = kneel(0, 15, -1.3F, -0.9F, 0.05F, -1.1F, 0.5F, -0.1F, 0.5F);
		Key tight = kneel(0, -6, -1.45F, -0.95F, 0.1F, -1.25F, 0.55F, -0.15F, 0.35F);
		KEYS.put(Move.CHOKE_OUT, new Key[] {
			rest(0),
			kneel(7, 30, -0.7F, -0.3F, 0, -0.7F, 0.3F, 0, 0.6F),
			choke.at(13),
			tight.turned(22, 6), choke.turned(28, 2),
			tight.turned(42, -6), choke.turned(48, -2),
			tight.turned(56, -8),
			kneel(60, -12, -1.5F, -1.0F, 0.15F, -1.3F, 0.6F, -0.2F, 0.3F).turned(60, 16),
			kneel(66, 0, -1.3F, -0.8F, 0.05F, -1.0F, 0.4F, -0.1F, 0.45F).turned(66, 10),
			rest(70)});
		// Mounted Pummel: astride them, right, left, right, left into the face, then both fists raised and brought down
		Key rightIn = astride(0, 34, -1.45F, -0.25F, 0.05F, -0.5F, 0.3F, -0.1F, 0.7F).turned(0, 8);
		Key leftIn = astride(0, 34, -0.5F, -0.3F, 0.1F, -1.45F, 0.25F, -0.05F, 0.7F).turned(0, -8);
		KEYS.put(Move.PUMMEL, new Key[] {
			rest(0),
			k(4, -0.3F, 15, 0, -1.6F, 0.1F, 0.3F, -1.6F, -0.1F, -0.3F, -1.2F, -1.2F, 0.5F).lunge(0.2F),
			astride(8, 30, -0.9F, -0.2F, 0.1F, -0.9F, 0.2F, -0.1F, 0.65F),
			rightIn.at(12), leftIn.at(17), rightIn.at(22), leftIn.at(27),
			astride(32, 12, -2.3F, -0.2F, 0.3F, -2.3F, 0.2F, -0.3F, 0.5F),
			astride(38, 44, -1.25F, -0.25F, 0.05F, -1.25F, 0.25F, -0.05F, 0.75F),
			astride(42, 40, -1.1F, -0.25F, 0.05F, -1.1F, 0.25F, -0.05F, 0.7F),
			rest(46)});
		// Throat Punch: down on a knee, the right fist drawn back behind the hip with a turn, and driven straight in
		KEYS.put(Move.THROAT_PUNCH, new Key[] {
			rest(0),
			kneel(6, 25, -0.6F, -0.2F, 0.05F, -0.6F, 0.2F, -0.05F, 0.6F),
			kneel(11, 15, 0.55F, -0.1F, 0.15F, -0.9F, 0.4F, -0.1F, 0.55F).turned(11, -28),
			kneel(14, 18, 0.4F, -0.1F, 0.15F, -0.9F, 0.4F, -0.1F, 0.55F).turned(14, -30),
			kneel(16, 40, -1.55F, -0.15F, 0.05F, -0.4F, 0.3F, -0.1F, 0.7F).turned(16, 18),
			kneel(21, 38, -1.45F, -0.15F, 0.05F, -0.4F, 0.3F, -0.1F, 0.7F).turned(21, 14),
			rest(28)});
		// ---- Living Armor and the big suit ------------------------------------------------------------------------------
		// Torn in Half: stooped to take them up, held in front, a grip taken high and low, strained at, and pulled apart
		KEYS.put(Move.RIP_HALF, new Key[] {
			rest(0),
			stoop(4),
			k(14, 0.0F, -8, 0, -1.5F, -0.35F, 0.1F, -1.5F, 0.35F, -0.1F, -0.1F, 0.1F, 0.2F),
			k(16, 0.0F, -8, 0, -2.0F, -0.3F, 0.15F, -1.0F, 0.3F, -0.15F, -0.1F, 0.1F, 0.15F).lunge(0.1F),
			k(22, 0.0F, -14, 10, -2.15F, -0.3F, 0.4F, -0.85F, 0.3F, -0.4F, -0.15F, 0.15F, 0.1F),
			k(28, 0.0F, -15, -10, -2.3F, -0.3F, 0.5F, -0.75F, 0.3F, -0.5F, -0.15F, 0.15F, 0.1F),
			k(33, 0.0F, -16, 8, -2.4F, -0.3F, 0.6F, -0.7F, 0.3F, -0.6F, -0.15F, 0.15F, 0.1F),
			k(36, 0.0F, -22, 0, -2.6F, -0.8F, 0.95F, -0.6F, 0.8F, -0.95F, -0.2F, 0.2F, -0.1F),
			k(42, 0.0F, -12, 0, -1.4F, -0.5F, 0.6F, -0.5F, 0.5F, -0.6F, -0.1F, 0.1F, 0.1F),
			rest(50)});
		// Neck Bite: stooped to take them up to the face in both hands, the jaw opening, the head lunging down into the neck
		KEYS.put(Move.NECK_BITE, new Key[] {
			rest(0),
			stoop(4),
			k(12, 0.0F, -5, 0, -1.6F, -0.4F, 0.1F, -1.6F, 0.4F, -0.1F, -0.1F, 0.1F, -0.2F).mouth(1.0F),
			k(20, 0.0F, 6, 0, -1.7F, -0.4F, 0.1F, -1.7F, 0.4F, -0.1F, -0.1F, 0.1F, 0.1F).mouth(1.0F),
			k(26, 0.0F, 15, 4, -1.75F, -0.4F, 0.1F, -1.75F, 0.4F, -0.1F, -0.1F, 0.1F, 0.5F).mouth(1.0F),
			k(28, 0.02F, 22, 8, -1.8F, -0.4F, 0.1F, -1.8F, 0.4F, -0.1F, -0.1F, 0.1F, 0.7F).mouth(1.0F),
			k(32, 0.02F, 18, -12, -1.75F, -0.4F, 0.1F, -1.75F, 0.4F, -0.1F, -0.1F, 0.1F, 0.4F).mouth(0.8F),
			k(36, 0.1F, 25, -4, -1.0F, -0.3F, 0.1F, -1.0F, 0.3F, -0.1F, -0.3F, 0.3F, 0.5F),
			rest(40)});
		// Ground Pound: both arms raised high, brought down on the chest, raised again, and down with the whole body behind them
		Key poundUp = k(0, -0.05F, -12, 0, -2.9F, -0.1F, 0.3F, -2.9F, 0.1F, -0.3F, -0.3F, 0.25F, 0.3F);
		Key poundDown = k(0, 0.3F, 45, 0, -0.5F, -0.3F, 0, -0.5F, 0.3F, 0, -0.8F, 0.65F, 0.65F).lunge(0.3F);
		KEYS.put(Move.GROUND_POUND, new Key[] {
			rest(0),
			poundUp.at(8), poundDown.at(14), poundDown.at(16),
			k(22, -0.08F, -16, 0, -3.05F, -0.1F, 0.3F, -3.05F, 0.1F, -0.3F, -0.35F, 0.3F, 0.3F),
			k(30, 0.45F, 55, 0, -0.35F, -0.3F, 0, -0.35F, 0.3F, 0, -0.95F, 0.8F, 0.7F).lunge(0.3F),
			k(34, 0.42F, 52, 0, -0.4F, -0.3F, 0, -0.4F, 0.3F, 0, -0.95F, 0.8F, 0.68F).lunge(0.3F),
			rest(38)});
		// Overhead Throw: stooped to take them up, heaved up overhead in both hands, leaning back under the weight, and hurled down ahead
		KEYS.put(Move.OVERHEAD_THROW, new Key[] {
			rest(0),
			stoop(6),
			k(14, 0.05F, 5, 0, -2.2F, -0.3F, 0.2F, -2.2F, 0.3F, -0.2F, -0.3F, 0.3F, 0.1F),
			k(22, -0.05F, -18, 0, -3.0F, -0.3F, 0.25F, -3.0F, 0.3F, -0.25F, -0.25F, 0.3F, -0.3F),
			k(30, -0.05F, -22, -10, -3.05F, -0.3F, 0.3F, -3.05F, 0.3F, -0.3F, -0.3F, 0.35F, -0.35F),
			k(34, 0.25F, 48, 6, -1.0F, -0.3F, 0.1F, -1.0F, 0.3F, -0.1F, -0.8F, 0.6F, 0.6F).lunge(0.4F),
			k(38, 0.22F, 40, 4, -0.8F, -0.3F, 0.1F, -0.8F, 0.3F, -0.1F, -0.7F, 0.55F, 0.6F).lunge(0.4F),
			rest(46)});
		// Skull Crush: down on a knee, the head taken between the palms, squeezed, eased, squeezed, and cracked
		Key palms = kneel(0, 32, -0.6F, -0.45F, 0.15F, -0.6F, 0.45F, -0.15F, 0.6F);
		Key squeeze = kneel(0, 38, -0.55F, -0.25F, 0.1F, -0.55F, 0.25F, -0.1F, 0.65F);
		KEYS.put(Move.SKULL_CRUSH, new Key[] {
			rest(0),
			kneel(8, 30, -0.7F, -0.3F, 0.05F, -0.7F, 0.3F, -0.05F, 0.6F),
			palms.at(12), squeeze.at(18), squeeze.at(21), palms.at(26),
			kneel(34, 42, -0.5F, -0.15F, 0.1F, -0.5F, 0.15F, -0.1F, 0.7F), kneel(37, 42, -0.5F, -0.15F, 0.1F, -0.5F, 0.15F, -0.1F, 0.7F),
			palms.at(41),
			kneel(46, 46, -0.45F, -0.05F, 0.1F, -0.45F, 0.05F, -0.1F, 0.75F).turned(46, 6),
			kneel(50, 38, -0.4F, -0.3F, 0.1F, -0.4F, 0.3F, -0.1F, 0.6F),
			rest(54)});
		// Quake Stomp: a crouch, a hop with the knees drawn up, the right knee raised high in the air, and the foot
		// brought down on them with everything, arms flung out as the ground cracks
		KEYS.put(Move.QUAKE_STOMP, new Key[] {
			rest(0),
			k(8, 0.25F, 15, 0, -0.7F, 0.1F, 0.2F, -0.7F, -0.1F, -0.2F, -0.4F, 0.3F, 0.5F),
			k(13, -0.6F, 5, 0, -1.8F, 0.1F, 0.35F, -1.8F, -0.1F, -0.35F, -1.0F, -1.0F, 0.4F),
			k(17, -0.5F, -5, 0, -1.6F, 0.1F, 0.4F, -1.6F, -0.1F, -0.4F, -1.5F, -0.2F, 0.45F).lunge(0.2F),
			k(22, 0.1F, 25, 0, -0.5F, -0.6F, 0.45F, -0.5F, 0.6F, -0.45F, 0.0F, -0.4F, 0.7F).lunge(0.5F),
			k(26, 0.1F, 24, 0, -0.5F, -0.55F, 0.4F, -0.5F, 0.55F, -0.4F, 0.0F, -0.4F, 0.7F).lunge(0.5F),
			k(31, 0.05F, 12, 0, -0.35F, -0.2F, 0.15F, -0.35F, 0.2F, -0.15F, 0.0F, -0.2F, 0.5F).lunge(0.3F),
			rest(36)});
		// ---- the tendrils, over the thin suit ---------------------------------------------------------------------------
		// Skewer: standing tall, the right shoulder rearing up as its tendril grows, driven down through the chest, twisted
		KEYS.put(Move.TENDRIL_SKEWER, new Key[] {
			rest(0),
			k(6, 0.0F, -8, 0, 0.2F, 0, 0.5F, -0.3F, 0, -0.05F, 0, 0, 0.3F).tendril(0.0F),
			k(12, -0.02F, -12, -6, 0.3F, 0, 0.6F, -0.3F, 0, -0.05F, 0, 0, 0.25F).tendril(0.6F),
			k(16, 0.03F, 12, -10, -0.2F, 0, 0.4F, -0.3F, 0, -0.05F, -0.1F, 0.1F, 0.55F).lunge(0.2F).tendril(1.0F),
			k(22, 0.03F, 14, 8, -0.2F, 0, 0.4F, -0.3F, 0, -0.05F, -0.1F, 0.1F, 0.55F).lunge(0.2F).tendril(1.0F),
			k(26, 0.03F, 16, 18, -0.25F, 0, 0.45F, -0.3F, 0, -0.05F, -0.1F, 0.1F, 0.6F).lunge(0.2F).tendril(1.0F),
			k(30, 0.0F, 6, 8, -0.2F, 0, 0.25F, -0.3F, 0, -0.05F, 0, 0, 0.45F).tendril(0.3F),
			rest(34)});
		// Tendril Snap: both shoulders rear up as two tendrils wind round the neck, hoist them off the ground, hold them
		// dangling (palms open, looking up at them), and snap it with a wrench
		KEYS.put(Move.TENDRIL_SNAP, new Key[] {
			rest(0),
			k(6, 0.0F, -6, 0, 0.1F, 0, 0.4F, 0.1F, 0, -0.4F, 0, 0, 0.3F).tendril(0.4F),
			k(12, 0.0F, -8, 0, -0.5F, -0.5F, 0.4F, -0.5F, 0.5F, -0.4F, 0, 0, 0.1F).tendril(1.0F),
			k(28, 0.0F, -12, 0, -0.6F, -0.5F, 0.45F, -0.6F, 0.5F, -0.45F, -0.1F, 0.1F, -0.3F).tendril(1.0F),
			k(32, 0.0F, -12, -8, -0.6F, -0.5F, 0.45F, -0.6F, 0.5F, -0.45F, -0.1F, 0.1F, -0.3F).tendril(1.0F),
			k(34, 0.0F, -16, 20, -0.7F, -0.6F, 0.5F, -0.7F, 0.6F, -0.5F, -0.15F, 0.15F, -0.25F).tendril(1.0F),
			k(38, 0.0F, 8, 6, -0.5F, -0.3F, 0.3F, -0.5F, 0.3F, -0.3F, -0.1F, 0.1F, 0.3F).tendril(0.6F),
			rest(44)});
		// Drag In: the tendrils hook them, the body leans back and hauls them in across the ground, and the knee comes up
		KEYS.put(Move.DRAG_KNEE, new Key[] {
			rest(0),
			k(6, 0.0F, 10, 0, -0.5F, 0.2F, 0.3F, -0.5F, -0.2F, -0.3F, -0.3F, 0.3F, 0.55F).tendril(0.5F),
			k(10, 0.0F, 10, 0, -0.3F, 0.2F, 0.35F, -0.3F, -0.2F, -0.35F, -0.3F, 0.3F, 0.55F).tendril(1.0F),
			k(16, 0.05F, -14, 0, 0.3F, 0.2F, 0.4F, 0.3F, -0.2F, -0.4F, -0.4F, 0.4F, 0.4F).tendril(1.0F),
			k(24, 0.05F, -10, 0, 0.2F, 0.1F, 0.35F, 0.2F, -0.1F, -0.35F, -0.3F, 0.3F, 0.5F).tendril(1.0F),
			k(28, -0.1F, 24, 4, -0.9F, -0.3F, 0.2F, -0.9F, 0.3F, -0.2F, -1.7F, 0.1F, 0.6F).lunge(0.1F).tendril(0.6F),
			k(31, -0.08F, 22, 4, -0.8F, -0.3F, 0.2F, -0.8F, 0.3F, -0.2F, -1.6F, 0.1F, 0.6F).lunge(0.1F).tendril(0.3F),
			k(35, 0.0F, 8, 0, -0.4F, -0.1F, 0.1F, -0.4F, 0.1F, -0.1F, -0.3F, 0.1F, 0.45F),
			rest(40)});
		// ---- the red one's pounce ---------------------------------------------------------------------------------------
		// Rupture: a crouch and a leap, landing astride them with both hands pinning, two tendrils reared over the
		// shoulders and driven down into the chest in turn, six times, the last held in and twisted
		Key pinned = astride(0, 40, -0.8F, -0.3F, 0.1F, -0.8F, 0.3F, -0.1F, 0.7F);
		KEYS.put(Move.RUPTURE_STAB, new Key[] {
			rest(0),
			k(5, 0.25F, 20, 0, -0.9F, 0.1F, 0.1F, -0.9F, -0.1F, -0.1F, -0.4F, 0.3F, 0.55F),
			k(9, -0.55F, 10, 0, -2.4F, 0.1F, 0.3F, -2.4F, -0.1F, -0.3F, -1.3F, -1.3F, 0.5F).lunge(0.25F).tendril(0.3F),
			pinned.at(13).tendril(0.6F), pinned.at(14).tendril(1.0F).turned(14, 6),
			pinned.at(18).tendril(0.4F), pinned.at(20).tendril(1.0F).turned(20, -6),
			pinned.at(24).tendril(0.4F), pinned.at(26).tendril(1.0F).turned(26, 6),
			pinned.at(30).tendril(0.4F), pinned.at(32).tendril(1.0F).turned(32, -6),
			pinned.at(36).tendril(0.4F), pinned.at(38).tendril(1.0F).turned(38, 6),
			astride(44, 16, -2.3F, -0.2F, 0.3F, -2.3F, 0.2F, -0.3F, 0.5F).tendril(0.6F),
			astride(52, 46, -1.2F, -0.25F, 0.05F, -1.2F, 0.25F, -0.05F, 0.75F).tendril(1.0F).turned(52, -10),
			astride(57, 42, -1.0F, -0.25F, 0.05F, -1.0F, 0.25F, -0.05F, 0.7F).tendril(0.4F),
			rest(62)});
		// ---- the tendrils, over the armour ------------------------------------------------------------------------------
		// Quartered: the arms spread as four tendrils take the limbs, hoist them, strain this way and that, and tear
		KEYS.put(Move.QUARTER, new Key[] {
			rest(0),
			k(8, 0.0F, 4, 0, -0.9F, -0.5F, 0.3F, -0.9F, 0.5F, -0.3F, -0.1F, 0.1F, 0.45F).tendril(0.5F),
			k(16, 0.0F, 0, 0, -1.0F, -0.5F, 0.4F, -1.0F, 0.5F, -0.4F, -0.1F, 0.1F, 0.4F).tendril(1.0F),
			k(32, 0.0F, -14, 0, -1.2F, -0.5F, 0.6F, -1.2F, 0.5F, -0.6F, -0.2F, 0.2F, -0.1F).tendril(1.0F),
			k(37, 0.0F, -16, 8, -1.0F, -0.4F, 0.8F, -1.0F, 0.4F, -0.8F, -0.2F, 0.2F, -0.1F).tendril(1.0F),
			k(41, 0.0F, -18, -8, -0.9F, -0.4F, 0.9F, -0.9F, 0.4F, -0.9F, -0.2F, 0.2F, -0.1F).tendril(1.0F),
			k(44, 0.0F, -24, 0, -1.6F, -0.6F, 1.2F, -1.6F, 0.6F, -1.2F, -0.25F, 0.25F, -0.3F).tendril(1.0F),
			k(50, 0.0F, -10, 0, -0.9F, -0.3F, 0.6F, -0.9F, 0.3F, -0.6F, -0.1F, 0.1F, 0.2F).tendril(0.4F),
			rest(56)});
		// Impale and Slam: the right shoulder's tendril through the chest, them lifted on it, looked up at, and slammed down
		KEYS.put(Move.IMPALE_SLAM, new Key[] {
			rest(0),
			k(6, 0.0F, -6, 0, 0.2F, 0, 0.5F, -0.3F, 0, -0.05F, 0, 0, 0.3F).tendril(0.4F),
			k(14, 0.03F, 10, -8, -0.2F, 0, 0.45F, -0.3F, 0, -0.05F, -0.1F, 0.1F, 0.55F).lunge(0.2F).tendril(1.0F),
			k(26, 0.0F, -16, -4, -0.3F, 0, 0.55F, -0.4F, 0.1F, -0.1F, -0.15F, 0.15F, -0.4F).tendril(1.0F),
			k(32, 0.0F, -16, -4, -0.3F, 0, 0.55F, -0.4F, 0.1F, -0.1F, -0.15F, 0.15F, -0.4F).tendril(1.0F),
			k(36, 0.3F, 45, 6, -0.5F, -0.2F, 0.3F, -0.6F, 0.3F, -0.1F, -0.8F, 0.65F, 0.65F).lunge(0.3F).tendril(1.0F),
			k(40, 0.28F, 40, 4, -0.5F, -0.2F, 0.3F, -0.6F, 0.3F, -0.1F, -0.8F, 0.65F, 0.6F).lunge(0.3F).tendril(0.6F),
			rest(46)});
		// Wrap and Crush: the tendrils wind round the whole body as the hands close, it's lifted a little, squeezed,
		// eased, and crushed as the hands clench
		KEYS.put(Move.WRAP_CRUSH, new Key[] {
			rest(0),
			k(8, 0.0F, 8, 0, -0.7F, -0.3F, 0.2F, -0.7F, 0.3F, -0.2F, -0.1F, 0.1F, 0.5F).tendril(0.5F),
			k(18, 0.0F, 6, 0, -0.8F, -0.3F, 0.25F, -0.8F, 0.3F, -0.25F, -0.1F, 0.1F, 0.45F).tendril(1.0F),
			k(26, 0.0F, -6, 0, -0.85F, -0.25F, 0.25F, -0.85F, 0.25F, -0.25F, -0.1F, 0.1F, 0.3F).tendril(1.0F),
			k(36, 0.0F, 0, 6, -0.9F, -0.1F, 0.2F, -0.9F, 0.1F, -0.2F, -0.1F, 0.1F, 0.4F).tendril(1.0F),
			k(42, 0.0F, -4, 0, -0.85F, -0.25F, 0.25F, -0.85F, 0.25F, -0.25F, -0.1F, 0.1F, 0.35F).tendril(1.0F),
			k(52, 0.1F, 10, -6, -1.1F, -0.05F, 0.1F, -1.1F, 0.05F, -0.1F, -0.2F, 0.2F, 0.5F).tendril(1.0F),
			k(56, 0.05F, 4, 0, -0.8F, -0.2F, 0.15F, -0.8F, 0.2F, -0.15F, -0.1F, 0.1F, 0.4F).tendril(0.5F),
			rest(60)});
	}

	/**
	 * What's drawn: how far into the pose ({@code in}, 0-1), the move, its pose at this moment, how far it steps in
	 * (blocks), the body's middle in the model's root space (pixels, +Y down; null if it's gone) with its width and
	 * height in pixels (for the tendrils), the time (ticks, for trembles), and its legs at tick
	 * {@code t} of it (not for the big body, whose own are longer: {@link WebHulk}), {@code on} till it's over.
	 */
	public record Run(float in, Move move, Key key, float step, @Nullable Vec3 target, float targetWidth, float targetHeight, float time,
		KneelWalk legs, float t, boolean on, boolean big) {
	}

	/** Each move's legs, made once. */
	private static final Map<Move, KneelWalk> LEGS = new EnumMap<>(Move.class);

	private static KneelWalk legs(Move move) {
		Key[] keys = KEYS.get(move);
		float[] times = new float[keys.length], lunges = new float[keys.length];
		float[][] stances = new float[keys.length][];
		for (int i = 0; i < keys.length; i++) {
			times[i] = keys[i].t();
			lunges[i] = keys[i].lunge() * 16.0F / 0.9375F;
			stances[i] = KneelLegs.stance(keys[i].sink(), keys[i].rightLeg(), keys[i].leftLeg());
		}
		return new KneelWalk(times, stances, lunges);
	}

	public static final RenderStateDataKey<Run> KEY = RenderStateDataKey.create(() -> "jaymospowers:web_execution");

	/** Entity id → how far into the pose, eased. */
	private static final WebEase IN = new WebEase();
	/** Entity id → the last run seen, so the pose can ease out from it. */
	private static final Map<Integer, Run> LAST = new java.util.HashMap<>();

	private WebExecutionPose() {
	}

	/** From the renderer's extractRenderState: the pose now, and the body turned to face them. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (!(entity instanceof Player player) || !(state instanceof AvatarRenderState avatar)) {
			state.setData(KEY, null);
			return;
		}
		WebExecutions.Execution execution = WebExecutions.of(player);
		Move move = execution == null ? null : execution.type();
		Key[] keys = move == null ? null : KEYS.get(move);
		float t = execution == null ? 0.0F : entity.level().getGameTime() - execution.start() + partialTicks;
		boolean on = keys != null && t >= 0.0F && t < move.length;
		if (!on && goesBack(player, avatar, partialTicks)) {
			return;
		}
		float in = WebEase.smooth(IN.to(entity.getId(), on ? 1.0F : 0.0F, BLEND_TICKS));
		if (in <= 0.001F) {
			LAST.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		if (!on) {
			// easing out of the last pose seen
			Run last = LAST.get(entity.getId());
			state.setData(KEY, last == null ? null : new Run(in, last.move(), last.key(), last.step(), null, 0.0F, 0.0F, last.time(), last.legs(), last.t(), false, last.big()));
			return;
		}
		if (LAST.size() > 64) {
			LAST.keySet().removeIf(id -> id != entity.getId() && entity.level().getEntity(id) == null);
		}
		float step = 0.0F;
		Vec3 target = null;
		float width = 0.0F, height = 0.0F;
		Entity body = entity.level().getEntity(execution.target());
		if (body != null) {
			// the moves done at the head kneel to it, not the middle
			Vec3 at = atHead(move) && body instanceof LivingEntity living ? Finishers.headAt(living) : body.getPosition(partialTicks);
			double dx = at.x - entity.getX(), dz = at.z - entity.getZ();
			float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
			float head = avatar.bodyRot + avatar.yRot;
			avatar.bodyRot = yaw;
			avatar.yRot = Mth.clamp(Mth.wrapDegrees(head - yaw), -HEAD_TURN, HEAD_TURN);
			// (a step in, over the first few ticks, if they lie further off than the move reaches)
			float ease = Mth.clamp(t / 5.0F, 0.0F, 1.0F);
			step = Mth.clamp((float) Math.sqrt(dx * dx + dz * dz) - REACH, 0.0F, STEP_MAX) * ease * ease * (3.0F - 2.0F * ease);
			// its middle in the model's root space: the renderer turns the body to face its way, flips the model and lifts it 1.501
			Vec3 d = body.getPosition(partialTicks).add(0.0, body.getBbHeight() * 0.5, 0.0).subtract(entity.getPosition(partialTicks));
			float scale = Math.max(avatar.scale, 0.01F) * WebHulk.fit(avatar);
			Vector3f q = Axis.YP.rotationDegrees(-(180.0F - yaw)).transform(new Vector3f((float) d.x / scale, (float) d.y / scale, (float) d.z / scale));
			target = new Vec3(-q.x, 1.501F - q.y, q.z).scale(16.0);
			width = body.getBbWidth() / scale * 16.0F;
			height = body.getBbHeight() / scale * 16.0F;
		}
		avatar.walkAnimationSpeed = 0.0F;
		// (a move is stood in one way from beginning to end, also by a body that grows big in it)
		Run before = LAST.get(entity.getId());
		boolean big = before != null && before.on() && before.move() == move && before.t() <= t ? before.big() : WebSuitGrowth.grown(player);
		Run run = new Run(in, move, sample(keys, t), step, target, width, height, entity.level().getGameTime() + partialTicks,
			LEGS.computeIfAbsent(move, WebExecutionPose::legs), t, true, big);
		LAST.put(entity.getId(), run);
		state.setData(KEY, run);
		Back back = BACKS.get(entity.getId());
		if (back == null) {
			if (BACKS.size() > 64) {
				BACKS.clear();
			}
			BACKS.put(entity.getId(), back = new Back());
		}
		back.keys = null;
		back.seen = now(player, partialTicks);
		back.yaw = avatar.bodyRot;
	}

	/** One body's way back from where it stepped to in a move that's over, or was broken off: null till it sets out. */
	private static final class Back {
		private Key @Nullable [] keys;
		private KneelWalk legs;
		private float seen, yaw, rises;
	}

	private static final Map<Integer, Back> BACKS = new java.util.HashMap<>();
	private static final int DAY = 24000;
	/** A model pixel (blocks). */
	private static final float PIXEL = 0.9375F / 16.0F;
	/** It gets up over this long (ticks), and a little longer for every pixel it has to step back, if it was seen in the move no longer ago than this. */
	private static final float RISES = 8.0F, RISES_FAR = 0.25F, LATELY = 2.0F;
	/** Nearer to where it is than this (blocks), or to standing than this (model pixels), or going faster than this (blocks a tick), it doesn't. */
	private static final float NEAR = 0.03F, STOOD = 0.5F, GOES = 0.02F;
	/** How high the hips of one that stands are (model pixels). */
	private static final float STANDS = 12.0F;

	private static float now(Player player, float partialTicks) {
		return player.level().getGameTime() % DAY + partialTicks;
	}

	/**
	 * A move that's over, or was broken off (they died of the first blow, or got away), leaves its body where it had stepped to, and down maybe:
	 * it stands up and steps back to where it is, as after a finisher, and doesn't glide. Whether it does now.
	 */
	private static boolean goesBack(Player player, AvatarRenderState state, float partialTicks) {
		Back back = BACKS.isEmpty() ? null : BACKS.get(player.getId());
		if (back == null) {
			return false;
		}
		Run last = LAST.get(player.getId());
		float now = now(player, partialTicks), passed = now - back.seen;
		double goX = player.getX() - player.xo, goZ = player.getZ() - player.zo;
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		// (your own view is back in your head by then)
		boolean free = last != null && !big(last, state) && passed >= 0.0F && player.isAlive() && player.getPose() == net.minecraft.world.entity.Pose.STANDING
			&& (player != minecraft.player || !minecraft.options.getCameraType().isFirstPerson())
			&& player.onGround() && !player.isPassenger() && !player.isCrouching() && !com.jaymospowers.core.wounds.Downed.isDowned(player);
		if (free && back.keys == null) {
			float ahead = last.step() + last.key().lunge(), hip = last.legs().hip(last.t());
			free = passed < LATELY && hip < STANDS + STOOD && (hip < STANDS - STOOD || ahead > NEAR) && (ahead > NEAR || goX * goX + goZ * goZ < GOES * GOES);
			if (free) {
				float rises = back.rises = RISES + (ahead < NEAR ? 0.0F : ahead / PIXEL * RISES_FAR), up = 2.0F * rises - 1.0F;
				// (it has stood as it was left for a while, and then gets up)
				Key key = last.key().lunge(0.0F);
				back.keys = new Key[] {key.at(0), key.at(rises), rest(up)};
				float[] stance = last.legs().stance(last.t());
				back.legs = new KneelWalk(new float[] {0.0F, rises, up}, new float[][] {stance, stance, KneelLegs.stance(0.0F, 0.0F, 0.0F)}, new float[3],
					ahead < NEAR ? null : new KneelWalk.Strides(ahead / PIXEL, -2.0F, -1.0F, rises, up - 0.5F));
				back.seen = now;
				passed = 0.0F;
			}
		} else if (free) {
			free = goX * goX + goZ * goZ < GOES * GOES || last.step() > NEAR;
		}
		if (!free || passed >= back.rises) {
			BACKS.remove(player.getId());
			return false;
		}
		float t = back.rises + passed, head = state.bodyRot + state.yRot;
		state.bodyRot = Mth.rotLerp(WebEase.smooth(passed / back.rises), back.yaw, state.bodyRot);
		state.yRot = Mth.clamp(Mth.wrapDegrees(head - state.bodyRot), -HEAD_TURN, HEAD_TURN);
		state.walkAnimationSpeed = 0.0F;
		Run run = new Run(WebEase.smooth(IN.to(player.getId(), 1.0F, BLEND_TICKS)), last.move(), sample(back.keys, t), back.legs.ahead(t) * PIXEL, null, 0.0F, 0.0F,
			player.level().getGameTime() + partialTicks, back.legs, t, true, false);
		// (once it's there the pose itself is let go of)
		LAST.put(player.getId(), new Run(run.in(), run.move(), run.key(), run.step(), null, 0.0F, 0.0F, run.time(), run.legs(), t, false, false));
		state.setData(KEY, run);
		return true;
	}

	/** The moves done kneeling at the head. */
	private static boolean atHead(Move move) {
		return switch (move) {
			case KNEE_TWIST, HEEL_STOMP, CHOKE_OUT, PUMMEL, THROAT_PUNCH, SKULL_CRUSH, RUPTURE_STAB -> true;
			default -> false;
		};
	}

	/** The move's pose at tick {@code t}, eased between its keys. */
	private static Key sample(Key[] keys, float t) {
		if (t <= keys[0].t()) {
			return keys[0];
		}
		for (int i = 0; i < keys.length - 1; i++) {
			Key a = keys[i], b = keys[i + 1];
			if (t < b.t()) {
				float p = (t - a.t()) / Math.max(0.001F, b.t() - a.t());
				p = p * p * (3.0F - 2.0F * p);
				return new Key(t, Mth.lerp(p, a.sink(), b.sink()), Mth.lerp(p, a.pitch(), b.pitch()), Mth.lerp(p, a.twist(), b.twist()),
					Mth.lerp(p, a.rax(), b.rax()), Mth.lerp(p, a.ray(), b.ray()), Mth.lerp(p, a.raz(), b.raz()),
					Mth.lerp(p, a.lax(), b.lax()), Mth.lerp(p, a.lay(), b.lay()), Mth.lerp(p, a.laz(), b.laz()),
					Mth.lerp(p, a.rightLeg(), b.rightLeg()), Mth.lerp(p, a.leftLeg(), b.leftLeg()), Mth.lerp(p, a.head(), b.head()),
					Mth.lerp(p, a.lunge(), b.lunge()), Mth.lerp(p, a.mouth(), b.mouth()), Mth.lerp(p, a.tendril(), b.tendril()));
			}
		}
		return keys[keys.length - 1];
	}

	/** The bite is closing on them: the teeth bare (WebHulk.teeth). */
	static boolean biting(AvatarRenderState state) {
		Run run = state.getData(KEY);
		return run != null && run.key().mouth() > 0.5F;
	}

	/** After the body faces its way: the step and lunge in, the sink, the turn and the bend from the hips. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Run run = state.getData(KEY);
		if (run == null || state.deathTime > 0.0F) {
			return;
		}
		float w = run.in();
		Key key = run.key();
		float hip = HIP * Math.max(state.scale, 0.01F);
		// (after the body's turn, forward is -Z)
		// (0.21.28) a kneel sinks one thigh's length (KneelLegs)
		float sink = big(run, state) ? KneelLegs.remap(key.sink(), key.rightLeg(), key.leftLeg()).sink() * w
			: KneelLegs.sunk(run.legs().hip(run.t())) * (run.on() ? 1.0F : w);
		poseStack.translate(0.0F, -sink, -(run.step() + key.lunge()) * w);
		poseStack.translate(0.0F, hip, 0.0F);
		poseStack.rotateDegrees(Axis.YP, key.twist() * w);
		poseStack.rotateDegrees(Axis.XP, -key.pitch() * w);
		poseStack.translate(0.0F, -hip, 0.0F);
	}

	/** After the model animates: the arms, legs and head into the move, eased from whatever the body was doing. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Run run = avatar.getData(KEY);
		if (run == null || avatar.getData(WebArms.KEY) != null) {
			return;
		}
		// (the big body kept in its frame: WebSuitGrowth.frame)
		WebSuitGrowth.frame(h, avatar);
		float[] was = WebFeral.snapshot(h);
		pose(h, avatar, run.key());
		WebSuitGrowth.frame(h, avatar);
		WebFeral.blend(h, was, run.in());
		WebSuitGrowth.framed(h, avatar);
		if (!big(run, avatar)) {
			walk(h, avatar, run, was);
			// (the legs are in its frame as well)
			WebSuitGrowth.framed(h, avatar);
			return;
		}
		// (0.21.28) a kneel's knees (KneelLegs)
		KneelLegs.Legs legs = KneelLegs.remap(run.key().sink(), run.key().rightLeg(),
			run.key().leftLeg());
		KneelLegs.want(avatar, legs.rightKnee() * run.in(), legs.leftKnee() * run.in());
	}

	/** Whether the move is stood in the big body's own way: it was big as it began (the slender one stands like a player). */
	private static boolean big(Run run, LivingEntityRenderState state) {
		return run.big() && state instanceof AvatarRenderState avatar && !WebSuitGrowth.slender(avatar);
	}

	/** The legs: planted, whatever the body over them does. */
	private static void walk(HumanoidModel<?> h, AvatarRenderState avatar, Run run, float[] was) {
		float most = run.on() ? 1.0F : run.in(), pivot = 16.0F * (1.501F - HIP * Math.max(avatar.scale, 0.01F) / 0.9375F);
		float right = leg(h.rightLeg, 0, run, was, most, pivot), left = leg(h.leftLeg, 1, run, was, most, pivot);
		float k = WebSuitGrowth.big(avatar) ? WebSuitGrowth.hulkness(avatar) : 0.0F;
		if (k > 0.0F) {
			right = grown(h.rightLeg, 0, run, was, most, pivot, k, right);
			left = grown(h.leftLeg, 1, run, was, most, pivot, k, left);
		}
		KneelLegs.want(avatar, right, left);
	}

	// (the render thread's own, used over and over)
	private static final org.joml.Quaternionf TURN = new org.joml.Quaternionf(), TILT = new org.joml.Quaternionf();
	private static final Vector3f ANKLE = new Vector3f(), HIPS = new Vector3f(), LINE = new Vector3f();
	/** Half of a player's leg (pixels). */
	private static final float HALF = 6.0F;

	/**
	 * The same leg of a body that has grown {@code k} of the way to the big one since the move began: its hips go up and apart with its longer legs,
	 * and its foot stays where it stood. {@code knee}: how far the leg's knee was bent; returns how far it is now.
	 */
	private static float grown(net.minecraft.client.model.geom.ModelPart leg, int foot, Run run, float[] was, float most, float pivot, float k, float knee) {
		float side = foot == 0 ? -1.0F : 1.0F, half = HALF + WebHulkMesh.LEG_LIFT * 0.5F * k;
		TURN.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
		TURN.transform(ANKLE.set(0.0F, HALF + HALF * Mth.cos(knee), HALF * Mth.sin(knee))).add(leg.x, leg.y, leg.z);
		TILT.rotationX(-run.key().pitch() * Mth.DEG_TO_RAD * run.in()).rotateY(run.key().twist() * Mth.DEG_TO_RAD * run.in());
		TILT.transform(HIPS.set(side * (1.9F + WebHulkMesh.LEG_OUT * k), 12.0F - WebHulkMesh.LEG_LIFT * k - pivot, 0.0F)).add(0.0F, pivot, 0.0F);
		ANKLE.sub(HIPS);
		float bend = 2.0F * (float) Math.acos(Math.min(1.0F, ANKLE.length() / (2.0F * half)));
		TURN.transform(LINE.set(0.0F, 1.0F + Mth.cos(bend), Mth.sin(bend))).normalize();
		TURN.premul(TILT.rotationTo(LINE, ANKLE.normalize()));
		// (let go of, it goes back to how the body stands by itself)
		int i = (4 + foot) * 6;
		TILT.rotationZYX(was[i + 5], was[i + 4], was[i + 3]).slerp(TURN, most).getEulerAnglesZYX(LINE);
		leg.setRotation(LINE.x, LINE.y, LINE.z);
		leg.setPos(Mth.lerp(most, was[i], HIPS.x), Mth.lerp(most, was[i + 1], HIPS.y), Mth.lerp(most, was[i + 2], HIPS.z));
		return bend * most;
	}

	private static float leg(net.minecraft.client.model.geom.ModelPart leg, int foot, Run run, float[] was, float most, float pivot) {
		int i = (4 + foot) * 6 + 3; // (WebFeral.posed)
		leg.setRotation(was[i], was[i + 1], was[i + 2]);
		leg.setPos(foot == 0 ? -1.9F : 1.9F, 12.0F, 0.0F);
		return run.legs().leg(leg, foot, run.t(), run.in(), run.key().pitch(), run.key().twist(), foot == 0 ? 0.08F : -0.08F, pivot, most);
	}

	/** The move outright: set from the render state alone, so applying it twice changes nothing. */
	private static void pose(HumanoidModel<?> h, AvatarRenderState avatar, Key key) {
		boolean slim = avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		float armY = slim ? 2.5F : 2.0F;
		// upright at the hip (the bend is the whole body's, in rotate), from wherever the hunch had everything
		WebFeral.place(h.body, 0.0F, 0.0F, 0.0F);
		WebFeral.place(h.head, 0.0F, 0.0F, 0.0F);
		WebFeral.place(h.rightArm, -5.0F, armY, 0.0F);
		WebFeral.place(h.leftArm, 5.0F, armY, 0.0F);
		h.body.xRot = 0.0F;
		h.body.yRot = 0.0F;
		h.body.zRot = 0.0F;
		h.rightArm.xRot = key.rax();
		h.rightArm.yRot = key.ray();
		h.rightArm.zRot = key.raz();
		h.leftArm.xRot = key.lax();
		h.leftArm.yRot = key.lay();
		h.leftArm.zRot = key.laz();
		// the legs as the world sees them, so they stay planted under the bend
		float bend = key.pitch() * Mth.DEG_TO_RAD;
		// (0.21.28) a kneel's thighs as a body really kneels (KneelLegs)
		KneelLegs.Legs legs = KneelLegs.remap(key.sink(), key.rightLeg(), key.leftLeg());
		h.rightLeg.xRot = legs.right() - bend;
		h.leftLeg.xRot = legs.left() - bend;
		h.rightLeg.yRot = 0.08F;
		h.leftLeg.yRot = -0.08F;
		h.rightLeg.zRot = 0.0F;
		h.leftLeg.zRot = 0.0F;
		h.head.xRot = key.head();
		h.head.yRot = avatar.yRot * Mth.DEG_TO_RAD;
		h.head.zRot = 0.0F;
		h.root().y = 0.0F;
	}

	// ---- the tendrils (drawn by WebTendrilLayer.execution) ------------------------------------------------------------

	/** Which of the layer's shoulder roots the move's tendrils grow from (indices into its ROOTS), none for a move without. */
	public static int[] tendrilRoots(Move move) {
		return switch (move) {
			case TENDRIL_SKEWER, IMPALE_SLAM -> new int[] {1};
			case TENDRIL_SNAP, RUPTURE_STAB -> new int[] {0, 1};
			case DRAG_KNEE -> new int[] {2, 3};
			case QUARTER -> new int[] {0, 1, 4, 5};
			case WRAP_CRUSH -> new int[] {0, 1, 4, 5, 6, 7};
			default -> new int[0];
		};
	}

	/**
	 * Where each of the move's tendrils ends on the body (root space, pixels, one per {@link #tendrilRoots}): the chest
	 * for a skewer, the neck for the snap, the hips for the drag, the four limbs for the quartering, round the torso for
	 * the wrap. Null if the body is gone.
	 */
	public static Vec3 @Nullable [] tendrilEnds(Run run) {
		Vec3 at = run.target();
		if (at == null) {
			return null;
		}
		double w = run.targetWidth() * 0.5, h = run.targetHeight() * 0.5;
		return switch (run.move()) {
			case TENDRIL_SKEWER, IMPALE_SLAM -> new Vec3[] {at.add(0.0, -h * 0.2, 0.0)};
			case TENDRIL_SNAP -> new Vec3[] {at.add(-1.5, -h * 0.6, 0.0), at.add(1.5, -h * 0.6, 0.0)};
			case RUPTURE_STAB -> new Vec3[] {at.add(-w * 0.3, h * 0.1, 0.0), at.add(w * 0.3, h * 0.1, 0.0)};
			case DRAG_KNEE -> new Vec3[] {at.add(-w * 0.6, h * 0.2, 0.0), at.add(w * 0.6, h * 0.2, 0.0)};
			case QUARTER -> new Vec3[] {at.add(-w * 0.9, -h * 0.5, 0.0), at.add(w * 0.9, -h * 0.5, 0.0), at.add(-w * 0.6, h * 0.7, 0.0),
				at.add(w * 0.6, h * 0.7, 0.0)};
			case WRAP_CRUSH -> new Vec3[] {at.add(-w, -h * 0.3, 0.0), at.add(w, -h * 0.3, 0.0), at.add(-w, h * 0.1, 0.0), at.add(w, h * 0.1, 0.0),
				at.add(-w * 0.7, h * 0.5, 0.0), at.add(w * 0.7, h * 0.5, 0.0)};
			default -> new Vec3[0];
		};
	}

	/** What the move's tendrils end in: 0 a spear point, 1 a hooked blade, -1 a bare tip (the ones that wind round). */
	public static int tendrilBlade(Move move) {
		return switch (move) {
			case TENDRIL_SKEWER, IMPALE_SLAM, QUARTER, RUPTURE_STAB -> 0;
			case DRAG_KNEE -> 1;
			default -> -1;
		};
	}
}
