package com.jaymospowers.client.finisher;

import com.jaymospowers.client.fight.SharedHilt;
import com.jaymospowers.client.KneelLegs;
import com.jaymospowers.client.KneelWalk;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.finisher.Finishers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * (0.15.98) How a finisher looks ({@link Finishers}), for everyone: the body turned to face whoever lies downed, a step
 * in toward them if they're further off than the move reaches, and the move played key by key ({@link #KEYS}). Each key
 * sets how far the body sinks (onto a knee, into a lunge), how far it bends forward from the hips and turns (a
 * wind-up), both arms, both legs (as the world sees them, so they stay planted under the bend), the head, and the grip:
 * how far the held weapon is turned in the hand toward the arm's own line (0 as held, 90 along the arm like a thrust,
 * 180 turned point down; a turn through a full circle is a twirl). Between keys it eases, and the limbs follow on
 * {@link PoseBlend}'s springs, so a strike lands with a little follow-through.
 * <p>
 * Your own finisher is watched from behind ({@link #CINEMATIC}): first person goes to third for it and comes back after.
 */
public final class FinisherPose {
	// ===== the knobs ================================================================================================
	/** Watch your own finisher from behind (first person is put back after it). */
	static final boolean CINEMATIC = true;
	/**
	 * How far the step in may go (blocks), if they're further off than the move reaches ({@link Finishers#reach}). The
	 * server walks you to that reach before the move begins ({@link Finishers#standSpot}), so this only covers a
	 * spot it couldn't fit you.
	 */
	static final float STEP_MAX = 1.4F;
	/** How far off their middle a drop attack may land before it turns to face them (blocks). */
	static final float DROP_TURN = 0.6F;
	/** The hips over the feet (blocks): the bend and the turn are about them. */
	static final float HIP = 0.75F;
	/** The same in a player's model (pixels down), and how high the hips of one that stands are. */
	private static final float PIVOT = 16.0F * (1.501F - HIP / 0.9375F);
	/** How quick the move eases in and out (the weight's spring, times its usual), and how stiff the limbs follow it. */
	static final float ENTRY_SPEED = 1.6F, LIMB_STIFFNESS = 1.6F;
	// ================================================================================================================

	/** A key: at tick {@code t}; sink (blocks), bend and turn (degrees), the arms' x y z, the legs, the head (radians), the grip (degrees); how it stands ({@link KneelLegs#stance}). */
	private record Key(float t, float sink, float pitch, float twist, float rax, float ray, float raz, float lax, float lay, float laz,
		float rightLeg, float leftLeg, float head, float grip, float @Nullable [] stance) {
	}

	private static Key k(float t, float sink, float pitch, float twist, float rax, float ray, float raz, float lax, float lay, float laz,
		float rightLeg, float leftLeg, float head, float grip) {
		return new Key(t, sink, pitch, twist, rax, ray, raz, lax, lay, laz, rightLeg, leftLeg, head, grip,
			KneelLegs.stance(sink, rightLeg, leftLeg));
	}

	/** Standing at the start and the end of every move: weapon low, looking down at them. */
	private static Key rest(float t, float grip) {
		return k(t, 0.0F, 0.0F, 0.0F, -0.25F, 0.0F, 0.05F, -0.25F, 0.0F, -0.05F, 0.0F, 0.0F, 0.35F, grip);
	}

	/** Every move's keys (ticks match {@link Finishers.Kind}'s length and beats). */
	static final Map<Finishers.Kind, Key[]> KEYS = new EnumMap<>(Finishers.Kind.class);
	/**
	 * The choke hold's keys for what's in hand, by the questioning hold that hand would make ({@link Finishers#holdFor}): a
	 * blade, a club, a gun or bow. Bare-handed (or a whip) it's {@link #KEYS}' own {@code Q_CHOKE}.
	 */
	static final Map<Finishers.Kind, Key[]> CHOKE_HOLDS = new EnumMap<>(Finishers.Kind.class);
	/**
	 * Stamped Out with something in hand (Andy, 2026-12-17: the head stomp is every weapon's fallen-foe finisher): the weapon
	 * held low at the side, the off arm thrown out for balance, the feet as the bare-handed stomp's.
	 */
	static Key[] STOMP_ARMED;

	static {
		// Run Through: both hands up high with the point turned down, driven in on one knee, twisted, wrenched free
		KEYS.put(Finishers.Kind.SWORD, new Key[] {
			rest(0, 0),
			k(6, 0.0F, 0, 0, -1.3F, -0.45F, 0, -1.3F, 0.45F, 0, 0, 0, 0.5F, 90),
			k(13, -0.04F, -8, 0, -2.9F, 0, 0.3F, -2.9F, 0, -0.3F, 0, 0, 0.45F, 160),
			k(15, -0.05F, -10, 0, -2.95F, 0, 0.3F, -2.95F, 0, -0.3F, 0, 0, 0.45F, 165),
			k(17, 0.45F, 35, 0, -0.4F, -0.4F, 0, -0.4F, 0.4F, 0, -1.0F, 1.35F, 0.6F, 90),
			k(20, 0.5F, 38, 0, -0.35F, -0.4F, 0, -0.35F, 0.4F, 0, -1.0F, 1.35F, 0.65F, 90),
			k(25, 0.5F, 38, 12, -0.3F, -0.65F, 0, -0.45F, 0.2F, 0, -1.0F, 1.35F, 0.7F, 105),
			k(28, 0.3F, 25, 0, -1.1F, -0.4F, 0, -1.1F, 0.4F, 0, -0.8F, 1.1F, 0.5F, 90),
			k(32, 0.08F, 8, 0, -0.8F, -0.1F, 0.05F, -0.5F, 0, -0.05F, -0.2F, 0.3F, 0.45F, 30),
			rest(38, 0)});
		// Headsman's Stroke: the blade swept low, up behind and right round overhead in one full circle, and down through the neck
		KEYS.put(Finishers.Kind.GREATSWORD, new Key[] {
			rest(0, 0),
			k(6, 0, -2, -30, -1, -0.5F, 0.2F, -1, 0.5F, 0, 0.15F, -0.2F, 0.35F, 0),
			k(13, 0.02F, -8, -35, -2.6F, -0.3F, 0.5F, -2.3F, 0.5F, 0.1F, 0.25F, -0.3F, 0.35F, 0),
			k(20, 0.04F, -14, -10, -3.3F, -0.1F, 0.1F, -3.15F, 0.2F, -0.1F, 0.3F, -0.35F, 0.45F, -20),
			k(23, 0.08F, 12, 4, -2, -0.3F, 0, -1.95F, 0.3F, 0, 0.45F, -0.5F, 0.45F, 10),
			k(25, 0.14F, 40, 10, -0.5F, -0.35F, 0, -0.5F, 0.35F, 0, 0.62F, -0.62F, 0.5F, 0),
			k(31, 0.14F, 43, 10, -0.5F, -0.35F, 0, -0.5F, 0.35F, 0, 0.62F, -0.62F, 0.5F, 0),
			k(39, 0.05F, 14, 0, -0.7F, -0.3F, 0, -0.6F, 0.3F, 0, 0.3F, -0.35F, 0.45F, 30),
			rest(46, 0)});
		// Mercy Stroke: a knee dropped beside them, the off hand on their chest, the point set under the ear, driven in and turned
		KEYS.put(Finishers.Kind.DAGGER, new Key[] {
			rest(0, 0),
			k(7, 0.42F, 20, 0, -1, -0.1F, 0.1F, -0.7F, 0.3F, -0.1F, -1.15F, 1.35F, 0.6F, 70),
			k(14, 0.42F, 24, -8, -1.6F, -0.2F, 0.1F, -1, 0.35F, -0.1F, -1.15F, 1.35F, 0.65F, 170),
			k(20, 0.42F, 24, -12, -1.72F, -0.2F, 0.1F, -1, 0.35F, -0.1F, -1.15F, 1.35F, 0.65F, 170),
			k(24, 0.45F, 38, 4, -1.15F, -0.2F, 0, -1.1F, 0.35F, -0.1F, -1.15F, 1.35F, 0.75F, 170),
			k(28, 0.45F, 38, 14, -1.15F, -0.55F, 0.25F, -1.1F, 0.35F, -0.1F, -1.15F, 1.35F, 0.75F, 170),
			k(33, 0.4F, 20, 0, -0.7F, -0.1F, 0.1F, -0.5F, 0.1F, -0.1F, -1.15F, 1.35F, 0.55F, 60),
			rest(40, 0)});
		// Woodcutter: one chop into the neck, a boot set on them to haul the axe free, and the second takes the head
		KEYS.put(Finishers.Kind.AXE, new Key[] {
			rest(0, 0),
			k(6, 0.01F, -4, -10, -1.9F, -0.3F, 0.25F, -1.8F, 0.4F, -0.1F, 0.15F, -0.2F, 0.4F, 0),
			k(12, 0.03F, -13, -8, -3.05F, -0.1F, 0.3F, -3, 0.2F, -0.2F, 0.3F, -0.3F, 0.4F, -20),
			k(17, 0.11F, 38, 6, -0.7F, -0.35F, 0, -0.7F, 0.35F, 0, 0.55F, -0.55F, 0.5F, 20),
			k(20, 0.11F, 38, 6, -0.7F, -0.35F, 0, -0.7F, 0.35F, 0, 0.55F, -0.55F, 0.5F, 20),
			k(24, 0.02F, 18, 6, -1.05F, -0.35F, 0, -1.05F, 0.35F, 0, 0.12F, -1, 0.5F, 20),
			k(27, 0.02F, 2, -8, -1.3F, -0.35F, 0, -1.25F, 0.35F, 0, 0.2F, -0.95F, 0.5F, 30),
			k(32, 0.05F, -16, -10, -3.15F, -0.1F, 0.3F, -3.1F, 0.2F, -0.2F, 0.38F, -0.38F, 0.4F, -25),
			k(36, 0.18F, 46, 8, -0.7F, -0.35F, 0, -0.7F, 0.35F, 0, 0.7F, -0.7F, 0.55F, 10),
			k(41, 0.18F, 46, 8, -0.7F, -0.35F, 0, -0.7F, 0.35F, 0, 0.7F, -0.7F, 0.55F, 10),
			k(45, 0.05F, 16, 0, -0.8F, -0.25F, 0, -0.6F, 0.25F, 0, 0.3F, -0.35F, 0.45F, 30),
			rest(50, 0)});
		// Skull Crusher: a backhand across the jaw, the weapon carried on up overhead, and brought straight down
		KEYS.put(Finishers.Kind.BLUNT, new Key[] {
			rest(0, 0),
			k(7, 0.03F, 6, -42, -1.35F, -0.9F, 0.2F, -0.3F, 0, -0.3F, 0.2F, -0.25F, 0.45F, 10),
			k(10, 0.04F, 20, -20, -1.1F, -0.5F, 0, -0.3F, 0, -0.3F, 0.3F, -0.3F, 0.5F, 20),
			k(13, 0.05F, 28, 34, -1.35F, 0.55F, 0, -0.75F, 0, -0.35F, 0.35F, -0.35F, 0.5F, 130),
			k(18, 0.02F, 8, 30, -2, 0.5F, 0.5F, -1.2F, 0.2F, -0.1F, 0.2F, -0.25F, 0.45F, 0),
			k(25, 0.05F, -16, 0, -3.1F, -0.05F, 0.3F, -3.1F, 0.05F, -0.3F, 0.35F, -0.38F, 0.35F, -20),
			k(30, 0.15F, 46, 0, -0.7F, -0.35F, 0, -0.7F, 0.35F, 0, 0.65F, -0.65F, 0.55F, 7.5F),
			k(35, 0.15F, 46, 0, -0.7F, -0.35F, 0, -0.7F, 0.35F, 0, 0.65F, -0.65F, 0.55F, 7.5F),
			k(39, 0.05F, 16, 0, -0.8F, -0.25F, 0, -0.6F, 0.25F, 0, 0.3F, -0.35F, 0.45F, 30),
			rest(44, 0)});
		// Pinned: turned point down, driven through, both hands leant on it and turned, and wrenched out
		KEYS.put(Finishers.Kind.SPEAR, new Key[] {
			rest(0, 0),
			k(5, 0, 0, 0, -1.4F, -0.4F, 0, -1.2F, 0.4F, 0, 0.05F, -0.05F, 0.45F, 80),
			k(9, 0.02F, -8, 0, -2.8F, -0.15F, 0.2F, -2.5F, 0.3F, -0.2F, 0.2F, -0.25F, 0.45F, 215),
			k(12, 0.02F, -8, 0, -2.8F, -0.15F, 0.2F, -2.5F, 0.3F, -0.2F, 0.2F, -0.25F, 0.45F, 215),
			k(15, 0.13F, 24, 0, -1.75F, -0.35F, 0, -1.6F, 0.4F, 0, 0.6F, -0.6F, 0.6F, 162.5F),
			k(21, 0.13F, 24, 0, -1.75F, -0.35F, 0, -1.6F, 0.4F, 0, 0.6F, -0.6F, 0.6F, 162.5F),
			k(29, 0.2F, 40, 16, -1.4F, -0.4F, 0, -1.3F, 0.4F, 0, 0.75F, -0.75F, 0.7F, 112.5F),
			k(32, 0.2F, 40, -6, -1.4F, -0.4F, 0, -1.3F, 0.4F, 0, 0.75F, -0.75F, 0.7F, 112.5F),
			k(37, 0.03F, 4, 0, -2.3F, -0.35F, 0, -2.15F, 0.4F, 0, 0.3F, -0.3F, 0.6F, 162.5F),
			k(41, 0, 4, 0, -0.9F, -0.3F, 0, -0.7F, 0.3F, 0, 0.1F, -0.1F, 0.45F, 50),
			rest(46, 0)});
		// Reaping: hooked and dragged round by the blade, swung out wide behind, and one long arc through them
		KEYS.put(Finishers.Kind.POLEARM, new Key[] {
			rest(0, 0),
			k(7, 0.02F, -6, -24, -2.2F, -0.3F, 0.3F, -1.9F, 0.5F, 0, 0.25F, -0.25F, 0.4F, 0),
			k(14, 0.06F, 26, -10, -0.65F, -0.4F, 0, -0.6F, 0.45F, 0, 0.4F, -0.4F, 0.5F, 30),
			k(20, 0.09F, 6, -34, -0.75F, -0.4F, 0, -0.8F, 0.45F, 0, 0.5F, -0.5F, 0.5F, 30),
			k(26, 0.06F, -10, -60, -2, -0.4F, 0.8F, -1.7F, 0.7F, 0.1F, 0.4F, -0.4F, 0.4F, 0),
			k(31, 0.15F, 38, 40, -0.55F, -0.2F, 0, -0.5F, 0.5F, 0, 0.65F, -0.65F, 0.5F, 0),
			k(35, 0.15F, 38, 58, -0.55F, -0.2F, 0, -0.5F, 0.5F, 0, 0.65F, -0.65F, 0.5F, 0),
			k(41, 0.03F, 12, 20, -0.7F, -0.3F, 0, -0.6F, 0.3F, 0, 0.2F, -0.25F, 0.45F, 25),
			rest(46, 0)});
		// Laid to Rest: one end swung round into the temple, the staff turned over, and the end driven down with all their weight
		KEYS.put(Finishers.Kind.STAFF, new Key[] {
			rest(0, 0),
			k(6, 0.02F, 2, -44, -1.3F, -0.6F, 0.2F, -1.2F, 0.6F, 0.1F, 0.25F, -0.25F, 0.4F, 0),
			k(11, 0.04F, 14, -16, -1.15F, -0.35F, 0.1F, -1.15F, 0.5F, 0, 0.35F, -0.35F, 0.45F, 15),
			k(15, 0.07F, 24, 32, -1.45F, 0.1F, 0, -1.5F, 0.5F, 0, 0.4F, -0.45F, 0.5F, 130),
			k(21, 0.02F, 0, 8, -1.6F, -0.35F, 0, -1.4F, 0.4F, 0, 0.2F, -0.2F, 0.45F, -10),
			k(27, 0.03F, -8, 0, -2.6F, -0.2F, 0.15F, -2.4F, 0.3F, -0.15F, 0.3F, -0.3F, 0.5F, 150),
			k(31, 0.18F, 36, 0, -1.7F, -0.35F, 0, -1.6F, 0.4F, 0, 0.7F, -0.7F, 0.65F, 132.31F),
			k(36, 0.18F, 40, 0, -1.7F, -0.35F, 0, -1.6F, 0.4F, 0, 0.7F, -0.7F, 0.65F, 132.31F),
			k(41, 0.04F, 12, 0, -0.8F, -0.3F, 0, -0.6F, 0.3F, 0, 0.25F, -0.3F, 0.45F, 60),
			rest(46, 0)});
		// Last Salute: the blade raised upright before the face, drawn back, and one long lunging thrust down through the heart
		KEYS.put(Finishers.Kind.RAPIER, new Key[] {
			rest(0, 0),
			k(6, 0, -2, 0, -1.55F, -0.5F, 0, -0.15F, 0, -0.1F, 0, 0, 0.1F, 0),
			k(11, 0, -3, 0, -1.85F, -0.6F, 0, -0.1F, 0, -0.15F, 0, 0, 0.1F, 0),
			k(15, 0, 4, -10, -0.5F, -0.1F, 0.35F, -0.2F, 0, -0.2F, 0, 0.05F, 0.35F, 10),
			k(20, 0.04F, -6, -28, -0.75F, -0.2F, 0.45F, -0.7F, 0, -0.4F, 0.3F, -0.3F, 0.4F, 55),
			k(24, 0.2F, 30, 14, -0.65F, -0.1F, 0, 0.9F, 0, -0.35F, -0.75F, 0.75F, 0.45F, 22.5F),
			k(30, 0.2F, 33, 14, -0.65F, -0.1F, 0, 0.9F, 0, -0.35F, -0.75F, 0.75F, 0.45F, 22.5F),
			k(36, 0.03F, 4, -8, -0.7F, -0.1F, 0.2F, -0.1F, 0, -0.2F, -0.2F, 0.3F, 0.4F, 45),
			rest(44, 0)});
		// Anvil: wound up from low behind, heaved right over the top, and dropped with the whole body
		KEYS.put(Finishers.Kind.HAMMER, new Key[] {
			rest(0, 0),
			k(7, 0.08F, 16, -38, -0.45F, -0.4F, 0.35F, -0.6F, 0.7F, 0, 0.3F, -0.45F, 0.45F, 20),
			k(12, 0.1F, 10, -50, -0.15F, -0.4F, 0.75F, -0.35F, 0.9F, 0.1F, 0.35F, -0.5F, 0.45F, 0),
			k(19, 0.02F, -10, -22, -2.6F, -0.3F, 0.5F, -2.3F, 0.5F, 0, 0.25F, -0.3F, 0.4F, -10),
			k(23, 0.05F, -18, 0, -3.2F, -0.05F, 0.2F, -3.15F, 0.05F, -0.2F, 0.35F, -0.35F, 0.4F, -30),
			k(27, 0.23F, 52, 0, -0.75F, -0.35F, 0, -0.75F, 0.35F, 0, 0.8F, -0.75F, 0.6F, 0),
			k(34, 0.23F, 54, 0, -0.75F, -0.35F, 0, -0.75F, 0.35F, 0, 0.8F, -0.75F, 0.6F, 0),
			k(41, 0.08F, 18, 0, -0.8F, -0.3F, 0, -0.7F, 0.3F, 0, 0.4F, -0.45F, 0.45F, 30),
			rest(48, 0)});
		// Loosed Close: the bow brought up, an arrow drawn slow to the cheek, aimed straight down, loosed
		KEYS.put(Finishers.Kind.BOW, new Key[] {
			rest(0, 0),
			k(6, 0.1F, 15, 0, -1.2F, -0.2F, 0, -1.2F, 0.6F, 0, -0.3F, 0.3F, 0.6F, 0),
			k(18, 0.12F, 25, 0, -0.4F, -0.1F, 0, -1.25F, 0.85F, 0, -0.4F, 0.35F, 0.65F, 0),
			k(21, 0.12F, 25, 0, -0.38F, -0.1F, 0, -1.3F, 0.9F, 0, -0.4F, 0.35F, 0.65F, 0),
			k(22, 0.12F, 22, 0, -0.45F, -0.1F, 0, -0.9F, 0.2F, -0.3F, -0.4F, 0.35F, 0.6F, 0),
			k(26, 0.1F, 18, 0, -0.6F, -0.1F, 0, -0.5F, 0.1F, -0.2F, -0.35F, 0.3F, 0.55F, 0),
			rest(32, 0)});
		// A bolt to the heart: the crossbow levelled at them in both hands, the shot, the kick
		KEYS.put(Finishers.Kind.CROSSBOW, new Key[] {
			rest(0, 0),
			k(6, 0.05F, 15, 0, -0.6F, -0.3F, 0, -0.7F, 0.6F, 0, -0.2F, 0.2F, 0.6F, 0),
			k(12, 0.05F, 18, 0, -0.55F, -0.3F, 0, -0.65F, 0.6F, 0, -0.2F, 0.2F, 0.6F, 0),
			k(13, 0.03F, 10, 0, -0.95F, -0.3F, 0, -1.05F, 0.6F, 0, -0.2F, 0.2F, 0.5F, 0),
			k(18, 0.05F, 12, 0, -0.7F, -0.3F, 0, -0.75F, 0.5F, 0, -0.2F, 0.2F, 0.55F, 0),
			rest(26, 0)});
		// (0.15.114) Point Blank: the gun brought up at arm's length, cocked, levelled down at the head, fired, the kick
		KEYS.put(Finishers.Kind.GUN, new Key[] {
			rest(0, 0),
			k(6, 0.0F, 8, 0, -1.5F, -0.1F, 0, -0.5F, 0.3F, 0, -0.1F, 0.1F, 0.45F, 0),
			k(11, 0.05F, 16, 0, -1.2F, -0.05F, 0, -0.9F, 0.6F, 0, -0.2F, 0.2F, 0.6F, 0),
			k(19, 0.05F, 18, 0, -1.1F, -0.05F, 0, -0.35F, 0.1F, 0, -0.2F, 0.2F, 0.65F, 0),
			k(20, 0.02F, 10, 0, -1.75F, -0.05F, 0.05F, -0.35F, 0.1F, 0, -0.2F, 0.2F, 0.5F, 0),
			k(24, 0.03F, 12, 0, -1.3F, -0.05F, 0, -0.35F, 0.1F, 0, -0.2F, 0.2F, 0.55F, 0),
			rest(30, 0)});
		// (0.20.100) a future gun's, one-handed: Head Shot's one round, Three Shots on semi a beat apart, on full auto at once
		KEYS.put(Finishers.Kind.FUTURE_SHOT, oneHanded(Finishers.Kind.FUTURE_SHOT));
		KEYS.put(Finishers.Kind.FUTURE_BURST, oneHanded(Finishers.Kind.FUTURE_BURST));
		KEYS.put(Finishers.Kind.FUTURE_AUTO, oneHanded(Finishers.Kind.FUTURE_AUTO));
		// (0.20.100) the untrained snap shot, without Executioner
		KEYS.put(Finishers.Kind.FUTURE_WILD, oneHanded(Finishers.Kind.FUTURE_WILD));
		// Bare hands: on a knee at the head, taken in both hands, one strain against them, wound back the other way, and snapped
		KEYS.put(Finishers.Kind.FIST, new Key[] {
			rest(0, 0),
			k(8, 0.45F, 30, 0, -1, 0, -0.05F, -1, 0, 0.05F, -1.15F, 1.35F, 0.6F, 0),
			k(14, 0.5F, 46, 0, -1.08F, -0.3F, -0.05F, -1.08F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0),
			k(20, 0.5F, 46, -6, -1.16F, -0.3F, -0.05F, -0.98F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0),
			k(24, 0.5F, 46, 16, -0.92F, -0.45F, -0.05F, -1.3F, 0.45F, 0.05F, -1.15F, 1.35F, 0.75F, 0),
			k(29, 0.5F, 46, 5, -1.08F, -0.3F, -0.05F, -1.08F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0),
			k(38, 0.5F, 42, -20, -1.3F, -0.3F, -0.05F, -0.86F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0),
			k(41, 0.5F, 42, -22, -1.32F, -0.3F, -0.05F, -0.84F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0),
			k(44, 0.5F, 46, 30, -0.72F, -0.6F, -0.05F, -1.5F, 0.2F, 0.05F, -1.15F, 1.35F, 0.8F, 0),
			k(49, 0.5F, 46, 26, -0.78F, -0.5F, -0.05F, -1.4F, 0.2F, 0.05F, -1.15F, 1.35F, 0.75F, 0),
			k(52, 0.3F, 18, 0, -0.5F, 0, 0.1F, -0.5F, 0, -0.1F, -1, 1.2F, 0.5F, 0),
			rest(56, 0)});
		// (0.15.146) Wild Slam: whatever's in hand swung up over the head in both hands and hammered down three times, turned
		// a little this way, then that, the last with the whole body behind it
		Key up = k(0, -0.05F, -14, 0, -3.1F, 0, 0.3F, -3.1F, 0, -0.3F, -0.35F, 0.3F, 0.35F, -20);
		Key down = k(0, 0.3F, 40, 0, -0.45F, -0.35F, 0, -0.45F, 0.35F, 0, -0.8F, 0.65F, 0.6F, 65);
		KEYS.put(Finishers.Kind.SLAM, new Key[] {
			rest(0, 0),
			at(up, 7), at(down, 10), at(down, 12),
			turned(up, 16, 10), turned(down, 19, 10), turned(down, 21, 8),
			turned(up, 25, -8), k(28, 0.38F, 48, -6, -0.4F, -0.35F, 0, -0.4F, 0.35F, 0, -0.95F, 0.8F, 0.65F, 65),
			k(32, 0.36F, 46, -4, -0.42F, -0.35F, 0, -0.42F, 0.35F, 0, -0.95F, 0.8F, 0.62F, 65),
			rest(36, 0)});
		// (0.15.146) Stabbed Through: the blade up point down and driven through them on one knee; then stuck: tugged at
		// leaning back, this way and that, and the last heave wrenches it out with a stagger back
		Key pull = k(0, 0.32F, 14, 0, -0.85F, -0.3F, 0, -0.85F, 0.3F, 0, -0.9F, 1.2F, 0.5F, 95);
		Key stuck = k(0, 0.44F, 32, 0, -0.45F, -0.4F, 0, -0.45F, 0.4F, 0, -1.0F, 1.35F, 0.6F, 90);
		KEYS.put(Finishers.Kind.IMPALE, new Key[] {
			rest(0, 0),
			k(5, -0.03F, -6, 0, -2.8F, 0, 0.3F, -2.8F, 0, -0.3F, 0, 0, 0.45F, 160),
			k(9, -0.05F, -10, 0, -2.95F, 0, 0.3F, -2.95F, 0, -0.3F, 0, 0, 0.45F, 165),
			k(12, 0.45F, 36, 0, -0.4F, -0.4F, 0, -0.4F, 0.4F, 0, -1.0F, 1.35F, 0.6F, 90),
			at(stuck, 17), turned(pull, 21, 8), at(stuck, 24), turned(pull, 28, -8), at(stuck, 31),
			k(34, 0.25F, 4, 0, -1.0F, -0.3F, 0, -1.0F, 0.3F, 0, -0.8F, 1.0F, 0.45F, 100),
			k(38, 0.3F, 10, 0, -0.9F, -0.3F, 0, -0.9F, 0.3F, 0, -0.85F, 1.1F, 0.5F, 95),
			k(40, 0.02F, -10, 0, -1.5F, -0.3F, 0.1F, -1.3F, 0.3F, -0.1F, -0.2F, 0.35F, 0.3F, 60),
			k(43, 0.0F, -4, 0, -0.9F, -0.1F, 0.05F, -0.6F, 0, -0.05F, -0.1F, 0.2F, 0.35F, 30),
			rest(46, 0)});
		// (0.15.148) Ball and Chain: the flail held up overhead and whirled (the handle twirling in the hand; the ball and
		// chain are LashRenderer's), brought down on them, whirled again, and down with the whole body behind it
		Key whirl = k(0, -0.03F, -6, 0, -3.0F, 0, 0.35F, -0.5F, 0.1F, -0.3F, -0.25F, 0.25F, 0.3F, 0);
		Key crash = k(0, 0.32F, 40, 0, -0.45F, -0.3F, 0, -0.5F, 0.3F, 0, -0.85F, 0.7F, 0.6F, 60);
		KEYS.put(Finishers.Kind.FLAIL, new Key[] {
			rest(0, 0),
			at(whirl, 4), twirl(whirl, 9, 180), twirl(whirl, 14, 360),
			at(crash, 18), at(crash, 22),
			twirl(whirl, 26, 0), twirl(whirl, 30, 180), twirl(whirl, 33, 360),
			k(36, 0.4F, 50, 0, -0.35F, -0.35F, 0, -0.4F, 0.35F, 0, -1.0F, 0.85F, 0.65F, 65),
			k(41, 0.38F, 46, 0, -0.4F, -0.35F, 0, -0.42F, 0.35F, 0, -1.0F, 0.85F, 0.62F, 65),
			rest(46, 0)});
		// (0.15.148) Garrotte: the whip drawn back and cracked out round their neck, then both hands on the lash, leaning
		// back on it, feet braced, three hauls, the last one hard
		Key haul = k(0, 0.12F, -12, 0, -1.0F, -0.15F, 0, -1.1F, 0.25F, 0, -0.45F, 0.55F, 0.45F, 0);
		Key tight = k(0, 0.2F, -22, 0, -0.55F, -0.2F, 0, -0.65F, 0.3F, 0, -0.6F, 0.75F, 0.5F, 0);
		KEYS.put(Finishers.Kind.WHIP, new Key[] {
			rest(0, 0),
			k(5, 0.0F, -6, -15, -2.7F, -0.2F, 0.2F, -0.4F, 0, -0.1F, -0.15F, 0.2F, 0.3F, 0),
			k(Finishers.Kind.WHIP_CRACK, 0.05F, 18, 5, -1.0F, -0.1F, 0, -0.5F, 0, -0.1F, -0.4F, 0.4F, 0.5F, 0),
			at(haul, 14), at(haul, 20), at(tight, 24), at(haul, 30), at(haul, 37), at(tight, 42), at(haul, 48), at(haul, 53),
			k(58, 0.28F, -30, 10, -0.3F, -0.25F, 0, -0.4F, 0.35F, 0, -0.7F, 0.9F, 0.5F, 0),
			at(haul, 61), rest(64, 0)});
		// (0.17.181) Stoned: down on a knee at their head, the off hand flat on their chest, the rock raised high in the main
		// hand and smashed down three times, quicker each time; then both hands under it, lifted overhead, and dropped onto
		// the skull with the whole body behind it, held a moment, and up
		Key raise = k(0, 0.4F, 10, -6, -2.85F, -0.1F, 0.25F, -0.75F, 0.25F, -0.1F, -1.15F, 1.35F, 0.5F, 0);
		Key smash = k(0, 0.46F, 38, 4, -0.55F, -0.2F, 0.05F, -0.75F, 0.3F, -0.1F, -1.15F, 1.35F, 0.7F, 0);
		Key heave = k(0, 0.32F, -8, 0, -3.05F, 0.3F, 0.15F, -3.05F, -0.3F, -0.15F, -1.15F, 1.35F, 0.35F, 0);
		Key drop = k(0, 0.52F, 48, 0, -0.5F, 0.35F, 0, -0.5F, -0.35F, 0, -1.15F, 1.35F, 0.75F, 0);
		KEYS.put(Finishers.Kind.ROCK, new Key[] {
			rest(0, 0),
			k(5, 0.42F, 25, 0, -0.8F, -0.1F, 0.1F, -0.75F, 0.3F, -0.1F, -1.15F, 1.35F, 0.6F, 0),
			at(raise, 9), at(smash, 12), at(smash, 13),
			turned(raise, 17, -10), turned(smash, 20, 6), turned(smash, 21, 6),
			turned(raise, 25, -4), turned(smash, 28, 2), at(smash, 29),
			at(heave, 36), at(drop, 40), at(drop, 44),
			k(48, 0.3F, 15, 0, -0.5F, -0.1F, 0.1F, -0.4F, 0.1F, -0.1F, -1.0F, 1.2F, 0.5F, 0),
			rest(52, 0)});
		// Stamped Out: stood over the head, one stamp to pin it, then the knee drawn high and the heel put through it
		KEYS.put(Finishers.Kind.STOMP, new Key[] {
			rest(0, 0),
			k(6, 0, -6, 0, -0.4F, 0, 0.45F, -0.45F, 0, -0.5F, -0.6F, 0.05F, 0.55F, 0),
			k(12, 0, -10, 0, -0.5F, 0, 0.6F, -0.55F, 0, -0.65F, -1.25F, 0.1F, 0.55F, 0),
			k(16, 0.09F, 12, 0, -0.3F, 0, 0.35F, -0.4F, 0, -0.4F, -0.42F, 0.38F, 0.7F, 0),
			k(19, 0.09F, 12, 0, -0.3F, 0, 0.35F, -0.4F, 0, -0.4F, -0.42F, 0.38F, 0.7F, 0),
			k(25, 0, -16, 0, -0.9F, 0, 0.85F, -0.9F, 0, -0.95F, -1.75F, 0.16F, 0.6F, 0),
			k(27, 0, -16, 0, -0.95F, 0, 0.9F, -0.95F, 0, -1, -1.8F, 0.16F, 0.6F, 0),
			k(29, 0.13F, 24, 0, 0.35F, 0, 0.5F, 0.2F, 0, -0.6F, -0.45F, 0.5F, 0.8F, 0),
			k(33, 0.13F, 24, 0, 0.35F, 0, 0.5F, 0.2F, 0, -0.6F, -0.45F, 0.5F, 0.8F, 0),
			k(36, 0.02F, 8, 0, -0.2F, 0, 0.2F, -0.25F, 0, -0.25F, -0.1F, 0.15F, 0.5F, 0),
			rest(40, 0)});
		// (the same stomp with something in hand: the weapon held out at the side, the off arm wide for balance)
		STOMP_ARMED = new Key[] {
			rest(0, 0),
			k(6, 0, -6, 0, -0.2F, 0, 0.15F, -0.45F, 0, -0.5F, -0.6F, 0.05F, 0.55F, 0),
			k(12, 0, -10, 0, -0.2F, 0, 0.15F, -0.55F, 0, -0.65F, -1.25F, 0.1F, 0.55F, 0),
			k(16, 0.09F, 12, 0, -0.2F, 0, 0.15F, -0.4F, 0, -0.4F, -0.42F, 0.38F, 0.7F, 0),
			k(19, 0.09F, 12, 0, -0.2F, 0, 0.15F, -0.4F, 0, -0.4F, -0.42F, 0.38F, 0.7F, 0),
			k(25, 0, -16, 0, -0.2F, 0, 0.15F, -0.9F, 0, -0.95F, -1.75F, 0.16F, 0.6F, 0),
			k(27, 0, -16, 0, -0.2F, 0, 0.15F, -0.95F, 0, -1, -1.8F, 0.16F, 0.6F, 0),
			k(29, 0.13F, 24, 0, -0.2F, 0, 0.15F, 0.2F, 0, -0.6F, -0.45F, 0.5F, 0.8F, 0),
			k(33, 0.13F, 24, 0, -0.2F, 0, 0.15F, 0.2F, 0, -0.6F, -0.45F, 0.5F, 0.8F, 0),
			k(36, 0.02F, 8, 0, -0.2F, 0, 0.15F, -0.25F, 0, -0.25F, -0.1F, 0.15F, 0.5F, 0),
			rest(40, 0)};
		// Head on the Stone (a zombie, bare-handed): down on a knee at the head, both hands on it, lifted and beaten on the
		// ground three times, the last from higher up
		Key hold = k(0, 0.5F, 42, 0, -0.45F, -0.3F, -0.05F, -0.4F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0);
		Key hoist = k(0, 0.45F, 26, 0, -0.95F, -0.3F, -0.05F, -0.95F, 0.3F, 0.05F, -1.15F, 1.35F, 0.55F, 0);
		Key beat = k(0, 0.56F, 50, 0, -0.3F, -0.3F, -0.05F, -0.3F, 0.3F, 0.05F, -1.15F, 1.35F, 0.8F, 0);
		KEYS.put(Finishers.Kind.HEAD_SMASH, new Key[] {
			rest(0, 0),
			k(7, 0.45F, 30, 0, -0.6F, 0.1F, -0.1F, -0.6F, -0.1F, 0.1F, -1.15F, 1.35F, 0.6F, 0),
			at(hold, 11), at(hoist, 15), at(beat, 18), at(beat, 20),
			turned(hoist, 26, 5), turned(beat, 30, 3), at(beat, 32),
			k(36, 0.4F, 14, 0, -1.25F, -0.3F, -0.05F, -1.25F, 0.3F, 0.05F, -1.15F, 1.35F, 0.5F, 0),
			k(40, 0.58F, 54, 0, -0.25F, -0.3F, -0.05F, -0.25F, 0.3F, 0.05F, -1.15F, 1.35F, 0.82F, 0),
			at(beat, 42),
			rest(46, 0)});
		tears();
		zfighter();
		powers();
		drops();
		standing();
		stealthArms();
		cleaves();
		// (2026-11-23) Cut Down, a blade's on a small body: drawn back to the right, one quick slice down and across it, and up
		KEYS.put(Finishers.Kind.SLICE, new Key[] {
			rest(0, 0),
			k(4, 0.15F, 10, -25, -2.4F, -0.3F, 0.6F, -0.6F, 0.0F, -0.2F, -0.2F, 0.2F, 0.45F, 20),
			k(8, 0.3F, 35, 25, -0.6F, 0.7F, -0.2F, -0.3F, 0.0F, -0.3F, -0.5F, 0.4F, 0.6F, 90),
			k(11, 0.28F, 33, 30, -0.4F, 0.9F, -0.3F, -0.3F, 0.0F, -0.3F, -0.5F, 0.4F, 0.6F, 80),
			k(15, 0.1F, 12, 5, -0.5F, 0.2F, 0.05F, -0.3F, 0.0F, -0.1F, -0.2F, 0.2F, 0.45F, 30),
			rest(18, 0)});
		// (2026-11-23) Smashed, a club's on a small body: raised high in both hands, and one blow straight down onto it
		KEYS.put(Finishers.Kind.SMASH, new Key[] {
			rest(0, 0),
			k(4, -0.04F, -10, 0, -3.0F, -0.3F, 0.0F, -3.0F, 0.3F, 0.0F, -0.3F, 0.3F, 0.35F, 0),
			k(7, 0.32F, 42, 0, -0.5F, -0.35F, 0.0F, -0.5F, 0.35F, 0.0F, -0.8F, 0.7F, 0.6F, 60),
			k(10, 0.32F, 42, 0, -0.5F, -0.35F, 0.0F, -0.5F, 0.35F, 0.0F, -0.8F, 0.7F, 0.6F, 60),
			k(13, 0.1F, 15, 0, -0.8F, -0.2F, 0.0F, -0.7F, 0.2F, 0.0F, -0.3F, 0.3F, 0.45F, 20),
			rest(16, 0)});
	}

	/**
	 * A raging Brute's or an orc's bare hands ({@code Tears}). Torn Off: down on a knee at the head, the hands under the jaw
	 * and round the skull, then up off the knee to a crouch with a foot set on the shoulder, leaning back on it, the arms
	 * hauling up and back twice (26, 44) and settling between, a wind back, and at 60 the wrench that tears it off, the arms
	 * flung up and out with it. Torn in Two: stood over the head and stooped low, both hands together on the skull, prised
	 * apart (it cracks at 28), the grip taken lower and the arms hauled wider at each give (the ribs at 46, the belly and the
	 * pelvis at 64), and at the last the arms flung out wide as the halves go down to either side. Andy's ask after Limb by
	 * Limb's split: "both hands on the skull, torn in two down the middle"; the keys are our own.
	 */
	private static void tears() {
		KEYS.put(Finishers.Kind.TEAR_HEAD, new Key[] {
			rest(0, 0),
			k(7, 0.45F, 30, 0, -0.6F, 0.1F, -0.1F, -0.6F, -0.1F, 0.1F, -1.15F, 1.35F, 0.6F, 0),
			k(13, 0.5F, 44, 0, -0.4F, -0.3F, -0.05F, -0.4F, 0.3F, 0.05F, -1.15F, 1.35F, 0.7F, 0),
			// up off the knee, a foot on the shoulder, the head hauled up off the ground in both hands
			k(20, 0.22F, 16, 0, -1.0F, -0.32F, 0.0F, -1.0F, 0.32F, 0.0F, -0.75F, 0.35F, 0.55F, 0),
			k(26, 0.18F, 2, 6, -1.25F, -0.35F, 0.05F, -1.2F, 0.35F, -0.05F, -0.85F, 0.4F, 0.4F, 0),
			k(32, 0.22F, 14, -2, -1.0F, -0.3F, 0.0F, -1.0F, 0.3F, 0.0F, -0.75F, 0.35F, 0.55F, 0),
			k(40, 0.2F, 8, -4, -1.15F, -0.34F, 0.04F, -1.12F, 0.34F, -0.04F, -0.85F, 0.4F, 0.48F, 0),
			k(44, 0.15F, -4, -8, -1.4F, -0.38F, 0.08F, -1.35F, 0.38F, -0.08F, -0.95F, 0.45F, 0.35F, 0),
			k(50, 0.2F, 10, 0, -1.05F, -0.3F, 0.0F, -1.05F, 0.3F, 0.0F, -0.8F, 0.4F, 0.5F, 0),
			k(57, 0.12F, -6, 4, -1.5F, -0.4F, 0.1F, -1.45F, 0.4F, -0.1F, -1.0F, 0.45F, 0.3F, 0),
			// it gives: wrenched up and out, the arms flung up with it
			k(60, 0.0F, -14, 10, -2.5F, -0.2F, 0.2F, -2.4F, 0.2F, -0.2F, -0.3F, 0.2F, 0.15F, 0),
			k(64, -0.02F, -8, 14, -2.2F, 0.1F, 0.7F, -2.0F, -0.1F, -0.6F, -0.15F, 0.15F, 0.2F, 0),
			k(68, 0.0F, 0, 0, -0.9F, -0.1F, 0.1F, -0.8F, 0.1F, -0.1F, -0.05F, 0.05F, 0.35F, 0),
			rest(72, 0)});
		KEYS.put(Finishers.Kind.TEAR_SPLIT, new Key[] {
			rest(0, 0),
			// stooped low over the head, both hands together on the skull, the thumbs in at the crown
			k(8, 0.3F, 50, 0, -0.55F, -0.32F, 0.0F, -0.55F, 0.32F, 0.0F, -0.9F, 0.75F, 0.75F, 0),
			k(14, 0.34F, 54, 0, -0.45F, -0.38F, -0.05F, -0.45F, 0.38F, 0.05F, -0.95F, 0.8F, 0.8F, 0),
			k(24, 0.3F, 48, 0, -0.55F, -0.15F, 0.2F, -0.55F, 0.15F, -0.2F, -0.9F, 0.75F, 0.7F, 0),
			// the skull cracks: the hands jerk apart
			k(28, 0.28F, 44, 0, -0.65F, 0.1F, 0.45F, -0.65F, -0.1F, -0.45F, -0.9F, 0.75F, 0.65F, 0),
			// the grip taken lower, in the chest, and hauled wider
			k(34, 0.38F, 58, 0, -0.35F, -0.05F, 0.3F, -0.35F, 0.05F, -0.3F, -1.0F, 0.85F, 0.8F, 0),
			k(42, 0.34F, 52, 0, -0.45F, 0.1F, 0.55F, -0.45F, -0.1F, -0.55F, -0.95F, 0.8F, 0.7F, 0),
			k(46, 0.3F, 46, 0, -0.6F, 0.25F, 0.75F, -0.6F, -0.25F, -0.75F, -0.9F, 0.75F, 0.6F, 0),
			// lower again, the belly, and the last haul down through the pelvis
			k(52, 0.42F, 60, 0, -0.3F, 0.0F, 0.4F, -0.3F, 0.0F, -0.4F, -1.05F, 0.9F, 0.8F, 0),
			k(62, 0.34F, 50, 0, -0.5F, 0.25F, 0.85F, -0.5F, -0.25F, -0.85F, -0.95F, 0.8F, 0.65F, 0),
			// in two: the arms flung out wide as the halves go down to either side
			k(64, 0.15F, 25, 0, -0.9F, 0.3F, 1.2F, -0.9F, -0.3F, -1.2F, -0.6F, 0.5F, 0.45F, 0),
			k(70, 0.05F, 8, 0, -0.5F, 0.1F, 0.7F, -0.5F, -0.1F, -0.7F, -0.2F, 0.2F, 0.4F, 0),
			rest(80, 0)});
	}

	/**
	 * (0.18.46) A Z Fighter's bare hands ({@code ZFighterExecutions}): the ki in them is the server's (particles, beams,
	 * the film); these are the bodies under it.
	 */
	/** The powers' own (PowerFinishers): three shapes, shared by the powers whose beats match. */
	private static void powers() {
		// a hand held out at them, the off hand bracing it; a kick as each blow goes
		Key[] cast = {
			rest(0, 0),
			k(6, 0.1F, 18, -10, -1.0F, 0.1F, 0.1F, -0.3F, 0, -0.15F, -0.35F, 0.3F, 0.55F, 0),
			k(15, 0.12F, 20, -12, -1.05F, 0.15F, 0.12F, -0.45F, 0.25F, -0.1F, -0.4F, 0.35F, 0.58F, 0),
			k(16, 0.08F, 14, -8, -1.3F, 0.1F, 0.15F, -0.5F, 0.3F, -0.1F, -0.35F, 0.3F, 0.5F, 0),
			k(22, 0.12F, 20, -12, -1.05F, 0.15F, 0.12F, -0.5F, 0.3F, -0.1F, -0.4F, 0.35F, 0.58F, 0),
			k(31, 0.15F, 24, -14, -1.05F, 0.15F, 0.12F, -0.55F, 0.35F, -0.1F, -0.4F, 0.35F, 0.6F, 0),
			k(32, 0.05F, 10, -8, -1.35F, 0.1F, 0.15F, -0.6F, 0.3F, -0.1F, -0.3F, 0.3F, 0.45F, 0),
			k(36, 0.08F, 14, -6, -1.2F, 0.1F, 0.1F, -0.4F, 0.2F, -0.1F, -0.3F, 0.3F, 0.5F, 0),
			rest(42, 0)};
		for (Finishers.Kind kind : new Finishers.Kind[] {Finishers.Kind.P_ARSENAL, Finishers.Kind.P_CHRONO, Finishers.Kind.P_CRYO,
			Finishers.Kind.P_RESONANCE, Finishers.Kind.P_SMOKE, Finishers.Kind.P_XENOFORM}) {
			KEYS.put(kind, cast);
		}
		// the right hand raised high over them and brought down, up again, and down with the whole body
		Key raised = k(0, -0.04F, -10, 0, -3.0F, -0.25F, 0, -0.35F, 0, -0.1F, -0.3F, 0.3F, 0.25F, 0);
		Key down = k(0, 0.25F, 34, 0, -0.6F, -0.3F, 0, -0.4F, 0.1F, -0.1F, -0.8F, 0.65F, 0.6F, 0);
		Key[] slam = {
			rest(0, 0),
			at(raised, 8), at(raised, 17), at(down, 18), at(down, 22), at(raised, 30),
			k(34, 0.42F, 50, 0, -0.45F, -0.35F, 0, -0.45F, 0.2F, -0.1F, -1.0F, 0.85F, 0.7F, 0),
			k(38, 0.42F, 49, 0, -0.47F, -0.35F, 0, -0.47F, 0.2F, -0.1F, -1.0F, 0.85F, 0.68F, 0),
			rest(44, 0)};
		KEYS.put(Finishers.Kind.P_GRAVITY, slam);
		KEYS.put(Finishers.Kind.P_WIND, slam);
		// both hands out at them, hauled half back, out again, and flung wide apart
		Key out = k(0, 0.14F, 22, 0, -1.2F, -0.2F, 0, -1.2F, 0.2F, 0, -0.5F, 0.5F, 0.55F, 0);
		Key wide = k(0, 0.1F, -8, 0, -0.2F, 0, 1.35F, -0.2F, 0, -1.35F, -0.35F, 0.35F, 0.2F, 0);
		Key[] pull = {
			rest(0, 0),
			at(out, 6), at(out, 13),
			k(14, 0.1F, 4, 0, -0.6F, 0, 0.6F, -0.6F, 0, -0.6F, -0.4F, 0.4F, 0.4F, 0),
			at(out, 20), at(out, 29), at(wide, 30), at(wide, 34),
			rest(40, 0)};
		KEYS.put(Finishers.Kind.P_WEB, pull);
		KEYS.put(Finishers.Kind.P_DARKTIDE, pull);
	}

	private static void zfighter() {
		// Point-Blank: stood over them, the palm thrust down at the chest, the off hand bracing the wrist as it fills, the kick
		KEYS.put(Finishers.Kind.Z_PALM, new Key[] {
			rest(0, 0),
			k(6, 0.1F, 20, -10, -1.0F, 0.1F, 0.1F, -0.3F, 0, -0.15F, -0.35F, 0.3F, 0.55F, 0),
			k(18, 0.15F, 24, -14, -1.05F, 0.15F, 0.12F, -0.5F, 0.3F, -0.1F, -0.4F, 0.35F, 0.6F, 0),
			k(21, 0.12F, 22, -16, -1.0F, 0.15F, 0.12F, -0.55F, 0.35F, -0.1F, -0.4F, 0.35F, 0.6F, 0),
			k(22, 0.05F, 10, -8, -1.35F, 0.1F, 0.15F, -0.6F, 0.3F, -0.1F, -0.3F, 0.3F, 0.45F, 0),
			k(26, 0.08F, 14, -6, -1.2F, 0.1F, 0.1F, -0.4F, 0.2F, -0.1F, -0.3F, 0.3F, 0.5F, 0),
			rest(34, 0)});
		// Flurry: down on a knee over them, right, left, right... too fast to follow, then the right fist raised high and
		// brought down with everything
		Key right = k(0, 0.45F, 36, 6, -0.55F, 0, 0, 0.1F, 0, -0.1F, -1.15F, 1.35F, 0.65F, 0);
		Key left = k(0, 0.45F, 36, -6, 0.1F, 0, 0.1F, -0.55F, 0, 0, -1.15F, 1.35F, 0.65F, 0);
		KEYS.put(Finishers.Kind.Z_FLURRY, new Key[] {
			rest(0, 0),
			k(5, 0.42F, 30, 0, -0.8F, 0, 0.1F, -0.8F, 0, -0.1F, -1.15F, 1.35F, 0.6F, 0),
			at(right, 8), at(left, 11), at(right, 14), at(left, 17), at(right, 20), at(left, 23), at(right, 26),
			k(32, 0.38F, 20, -14, -2.9F, 0, 0.3F, -0.4F, 0, -0.1F, -1.15F, 1.35F, 0.5F, 0),
			k(33, 0.38F, 19, -15, -2.95F, 0, 0.3F, -0.4F, 0, -0.1F, -1.15F, 1.35F, 0.5F, 0),
			k(36, 0.5F, 46, 6, -0.4F, 0, 0, -0.5F, 0.1F, -0.1F, -1.15F, 1.35F, 0.75F, 0),
			k(40, 0.5F, 45, 5, -0.42F, 0, 0, -0.5F, 0.1F, -0.1F, -1.15F, 1.35F, 0.72F, 0),
			rest(46, 0)});
		// Hammer Fist: both fists clasped overhead, down on them, up again, and down with the whole body behind it
		Key overhead = k(0, -0.04F, -10, 0, -3.0F, -0.3F, 0, -3.0F, 0.3F, 0, -0.3F, 0.3F, 0.35F, 0);
		Key hammered = k(0, 0.3F, 40, 0, -0.6F, -0.35F, 0, -0.6F, 0.35F, 0, -0.85F, 0.7F, 0.6F, 0);
		KEYS.put(Finishers.Kind.Z_HAMMER, new Key[] {
			rest(0, 0),
			at(overhead, 9), at(hammered, 14), at(hammered, 17), at(overhead, 25),
			k(30, 0.42F, 50, 0, -0.45F, -0.35F, 0, -0.45F, 0.35F, 0, -1.0F, 0.85F, 0.7F, 0),
			k(34, 0.42F, 49, 0, -0.47F, -0.35F, 0, -0.47F, 0.35F, 0, -1.0F, 0.85F, 0.68F, 0),
			rest(40, 0)});
		// Cupped Wave: turned to the right with both hands cupped at the hip as it gathers, then thrust down at them
		Key hip = k(0, 0.12F, 8, -35, 0.3F, -0.1F, 0.15F, -0.2F, 0.7F, 0.35F, -0.45F, 0.5F, 0.4F, 0);
		Key thrust = k(0, 0.2F, 26, 0, -1.15F, -0.25F, 0, -1.15F, 0.25F, 0, -0.6F, 0.55F, 0.55F, 0);
		KEYS.put(Finishers.Kind.Z_WAVE, new Key[] {
			rest(0, 0),
			at(hip, 6),
			k(26, 0.14F, 6, -38, 0.35F, -0.1F, 0.15F, -0.15F, 0.72F, 0.35F, -0.5F, 0.55F, 0.4F, 0),
			at(thrust, 30), at(thrust, 37),
			k(40, 0.15F, 20, 0, -1.25F, -0.25F, 0, -1.25F, 0.25F, 0, -0.5F, 0.5F, 0.5F, 0),
			rest(46, 0)});
		// Crimson Cannon: the arms flung wide as it gathers, the head back, then the palms slammed together at them, the recoil
		Key wide = k(0, 0.1F, -6, 0, -0.2F, 0, 1.35F, -0.2F, 0, -1.35F, -0.35F, 0.35F, 0.2F, 0);
		Key palms = k(0, 0.15F, 22, 0, -1.25F, -0.3F, 0, -1.25F, 0.3F, 0, -0.55F, 0.5F, 0.55F, 0);
		KEYS.put(Finishers.Kind.Z_CANNON, new Key[] {
			rest(0, 0),
			at(wide, 7),
			k(22, 0.12F, -10, 0, -0.3F, 0, 1.45F, -0.3F, 0, -1.45F, -0.4F, 0.4F, 0.15F, 0),
			at(palms, 26), at(palms, 28),
			k(30, 0.1F, 12, 0, -1.45F, -0.3F, 0, -1.45F, 0.3F, 0, -0.5F, 0.5F, 0.45F, 0),
			at(palms, 36), rest(44, 0)});
		// Spiral Lance: two fingers to the brow, the off hand gripping the wrist, crackling; then the arm thrown down at them
		Key point = k(0, 0.1F, 18, 0, -1.05F, -0.05F, 0, -0.3F, 0, -0.1F, -0.4F, 0.35F, 0.55F, 0);
		KEYS.put(Finishers.Kind.Z_LANCE, new Key[] {
			rest(0, 0),
			k(6, 0.05F, 0, 0, -2.5F, -0.6F, 0, -1.5F, 0.6F, 0, -0.3F, 0.3F, 0.15F, 0),
			k(26, 0.05F, -2, 0, -2.55F, -0.62F, 0, -1.55F, 0.62F, 0, -0.3F, 0.3F, 0.1F, 0),
			at(point, 29), at(point, 30),
			k(32, 0.06F, 10, 0, -1.3F, -0.05F, 0, -0.3F, 0, -0.1F, -0.4F, 0.35F, 0.45F, 0),
			at(point, 36), rest(42, 0)});
		// Frost Needle: stood tall, the off hand behind the back, one finger pointed down: a leg, an arm, a moment's
		// look at the head, and the last
		Key aim = k(0, 0.0F, 6, 0, -0.95F, -0.05F, 0.05F, 0.55F, 0.4F, 0.15F, -0.1F, 0.1F, 0.5F, 0);
		Key flick = k(0, 0.0F, 4, 0, -1.15F, -0.05F, 0.05F, 0.55F, 0.4F, 0.15F, -0.1F, 0.1F, 0.45F, 0);
		KEYS.put(Finishers.Kind.Z_NEEDLE, new Key[] {
			rest(0, 0),
			turned(aim, 6, 8), turned(aim, 11, 8), turned(flick, 12, 8),
			turned(aim, 18, -6), turned(aim, 21, -6), turned(flick, 22, -6),
			k(28, 0.0F, 4, 0, -1.0F, -0.05F, 0.05F, 0.55F, 0.4F, 0.15F, -0.1F, 0.1F, 0.6F, 0),
			k(35, 0.0F, 4, 0, -1.0F, -0.05F, 0.05F, 0.55F, 0.4F, 0.15F, -0.1F, 0.1F, 0.6F, 0),
			at(flick, 36), at(flick, 39), rest(48, 0)});
		// Supernova Palm: on a knee, the palm flat on their chest, trembling as the aura pours through it, and the flare
		Key pressed = k(0, 0.45F, 36, 0, -0.6F, 0, 0.05F, 0.05F, 0, -0.2F, -1.15F, 1.35F, 0.65F, 0);
		KEYS.put(Finishers.Kind.Z_NOVA, new Key[] {
			rest(0, 0),
			at(pressed, 6), turned(pressed, 12, 3), turned(pressed, 16, -3), turned(pressed, 20, 3), turned(pressed, 24, -3),
			turned(pressed, 28, 0),
			k(30, 0.4F, 28, 0, -0.75F, 0, 0.05F, 0.1F, 0, -0.3F, -1.15F, 1.35F, 0.5F, 0),
			k(36, 0.4F, 28, 0, -0.75F, 0, 0.05F, 0.1F, 0, -0.3F, -1.15F, 1.35F, 0.5F, 0),
			rest(44, 0)});
		// Questioning holds (Andy, 2026-10-31): held still for as long as the talk lasts, one hold per weapon kind
		float q = Finishers.QUESTION_TICKS;
		// The blade at the throat: on a knee at their head, the edge laid across the neck, the off hand on the chest
		Key throat = k(0, 0.45F, 34, 0, -0.55F, -0.2F, 0.1F, -0.35F, 0.25F, -0.1F, -1.15F, 1.35F, 0.65F, 100);
		KEYS.put(Finishers.Kind.Q_BLADE, new Key[] {rest(0, 0), at(throat, 8), turned(throat, q * 0.5F, 2), at(throat, q - 8), rest(q, 0)});
		// The club raised: standing over them, the weapon up and ready to come down
		Key raised = k(0, 0.0F, 6, -8, -2.6F, -0.1F, 0.25F, -0.5F, 0.2F, -0.2F, -0.2F, 0.2F, 0.55F, 0);
		KEYS.put(Finishers.Kind.Q_BLUNT, new Key[] {rest(0, 0), at(raised, 8), turned(raised, q * 0.5F, -4), at(raised, q - 8), rest(q, 0)});
		// The shot levelled at the face from a step off
		Key levelled = k(0, 0.05F, 18, 0, -1.15F, -0.1F, 0, -1.1F, 0.6F, 0, -0.2F, 0.2F, 0.65F, 0);
		KEYS.put(Finishers.Kind.Q_AIM, new Key[] {rest(0, 0), at(levelled, 8), at(levelled, q - 8), rest(q, 0)});
		// A fist in the collar: on a knee, the head pulled up by the collar, the other fist drawn back
		Key collar = k(0, 0.45F, 32, 6, -1.4F, 0.2F, 0.3F, -0.6F, 0.1F, 0.1F, -1.15F, 1.35F, 0.65F, 0);
		KEYS.put(Finishers.Kind.Q_GRIP, new Key[] {rest(0, 0), at(collar, 8), turned(collar, q * 0.5F, 2), at(collar, q - 8), rest(q, 0)});
		// (Quiet Word) The choke hold, pressed against their back (2026-12-13: "holding them from behind, hand around mouth or
		// blade on throat to keep them quiet. even gun pressed against the head"), by what's in hand (CHOKE_HOLDS):
		// bare-handed, the right arm hooked round the throat and the left hand clamped over the mouth
		Key choke = k(0, 0.05F, 6, 0, -1.75F, 0.8F, 0.0F, -1.95F, -0.5F, 0.0F, -0.1F, 0.1F, 0.2F, 0);
		KEYS.put(Finishers.Kind.Q_CHOKE, new Key[] {rest(0, 0), at(choke, 6), turned(choke, q * 0.5F, 3), at(choke, q - 8), rest(q, 0)});
		// a blade: the left hand over the mouth, the right arm across the front with the edge laid along the throat
		Key edge = k(0, 0.05F, 6, 0, -1.65F, 0.6F, 0.0F, -1.95F, -0.55F, 0.0F, -0.1F, 0.1F, 0.2F, 90);
		CHOKE_HOLDS.put(Finishers.Kind.Q_BLADE, new Key[] {rest(0, 0), at(edge, 6), turned(edge, q * 0.5F, 3), at(edge, q - 8), rest(q, 0)});
		// a club or the like: barred across the throat from behind, held there by the right hand
		Key bar = k(0, 0.05F, 8, 0, -1.7F, 0.85F, 0.0F, -1.6F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 90);
		CHOKE_HOLDS.put(Finishers.Kind.Q_BLUNT, new Key[] {rest(0, 0), at(bar, 6), turned(bar, q * 0.5F, 3), at(bar, q - 8), rest(q, 0)});
		// a gun or a bow: the left arm hooked round the neck, the right hand pressing the muzzle (or the nocked point) to the
		// side of the head
		Key muzzle = k(0, 0.05F, 4, 0, -1.9F, 0.2F, 0.0F, -1.75F, -0.8F, 0.0F, -0.1F, 0.1F, 0.15F, 0);
		CHOKE_HOLDS.put(Finishers.Kind.Q_AIM, new Key[] {rest(0, 0), at(muzzle, 6), turned(muzzle, q * 0.5F, 2), at(muzzle, q - 8), rest(q, 0)});
		// Stealth kills: stood close behind someone on their feet, then down on a knee as they're let down
		// Silent Blade: the off hand over their mouth, the blade drawn back low and driven in under the skull
		Key mouth = k(0, 0.05F, 8, -6, -0.5F, 0.0F, 0.35F, -1.9F, -0.55F, 0.0F, -0.15F, 0.15F, 0.2F, 90);
		Key driven = k(0, 0.08F, 12, 6, -1.45F, 0.3F, 0.0F, -1.9F, -0.5F, 0.0F, -0.2F, 0.2F, 0.25F, 90);
		Key letDown = k(0, 0.3F, 30, 0, -0.9F, 0.2F, 0.05F, -1.1F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 90);
		KEYS.put(Finishers.Kind.S_BLADE, new Key[] {
			rest(0, 0), at(mouth, 5),
			k(11, 0.05F, 6, -12, -0.2F, 0.0F, 0.45F, -1.95F, -0.55F, 0.0F, -0.15F, 0.15F, 0.2F, 90),
			at(driven, 14), turned(driven, 17, 8), at(letDown, 23), rest(28, 0)});
		// Lights Out: a hand on their shoulder, the weapon up, and one blow to the back of the head
		Key shoulder = k(0, 0.0F, -4, -8, -2.8F, -0.1F, 0.25F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 0);
		Key struck = k(0, 0.1F, 22, 6, -1.0F, 0.0F, 0.05F, -1.25F, -0.3F, 0.0F, -0.4F, 0.35F, 0.45F, 40);
		KEYS.put(Finishers.Kind.S_BLUNT, new Key[] {
			rest(0, 0), at(shoulder, 6),
			k(10, -0.02F, -8, -10, -3.0F, -0.1F, 0.3F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.15F, -10),
			at(struck, 13), at(struck, 16),
			k(21, 0.25F, 28, 0, -0.7F, 0.0F, 0.05F, -0.9F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 20), rest(26, 0)});
		// Silent Snap: both hands on their head from behind, braced, and one sharp twist
		Key hands = k(0, 0.05F, 6, 0, -1.75F, 0.45F, 0.1F, -1.75F, -0.45F, -0.1F, -0.1F, 0.1F, 0.25F, 0);
		Key snapped = k(0, 0.05F, 8, 16, -1.7F, 0.1F, 0.1F, -1.85F, -0.7F, -0.1F, -0.15F, 0.15F, 0.3F, 0);
		KEYS.put(Finishers.Kind.S_SNAP, new Key[] {
			rest(0, 0), at(hands, 6),
			k(12, 0.05F, 6, -10, -1.8F, 0.6F, 0.1F, -1.7F, -0.25F, -0.1F, -0.1F, 0.1F, 0.25F, 0),
			at(snapped, 14), at(snapped, 17),
			k(22, 0.3F, 28, 0, -0.9F, 0.2F, 0.05F, -0.9F, -0.2F, 0.0F, -0.6F, 0.5F, 0.5F, 0), rest(26, 0)});
		// Stealth kills on someone asleep: stood at their head, leant down over the bed (or the bedroll), looking down at them
		// Across the Throat: the off hand pressed over the mouth, the blade brought round and drawn across the throat
		Key overMouth = k(0, 0.12F, 40, 0, -0.95F, 0.65F, 0.2F, -0.75F, -0.3F, 0.0F, -0.35F, 0.3F, 0.6F, 60);
		Key across = k(0, 0.14F, 42, -10, -0.8F, -0.45F, 0.0F, -0.75F, -0.3F, 0.0F, -0.35F, 0.3F, 0.65F, 60);
		KEYS.put(Finishers.Kind.SL_BLADE, new Key[] {
			rest(0, 0), at(overMouth, 6),
			k(12, 0.12F, 40, 8, -1.05F, 0.85F, 0.25F, -0.75F, -0.3F, 0.0F, -0.35F, 0.3F, 0.6F, 60),
			at(across, 16), at(across, 20),
			k(24, 0.08F, 18, 0, -0.6F, 0.1F, 0.05F, -0.5F, -0.1F, 0.0F, -0.2F, 0.15F, 0.5F, 30), rest(30, 0)});
		// Never Woke: the off hand on their shoulder, the weapon raised over the bed, and one blow down on the head
		Key raisedOver = k(0, 0.0F, 10, -6, -3.0F, -0.1F, 0.3F, -1.0F, -0.25F, 0.0F, -0.2F, 0.15F, 0.45F, -10);
		Key broughtDown = k(0, 0.15F, 42, 4, -0.85F, 0.0F, 0.05F, -0.9F, -0.25F, 0.0F, -0.4F, 0.35F, 0.65F, 40);
		KEYS.put(Finishers.Kind.SL_BLUNT, new Key[] {
			rest(0, 0),
			k(5, 0.08F, 28, 0, -0.5F, 0.0F, 0.05F, -0.9F, -0.25F, 0.0F, -0.3F, 0.25F, 0.6F, 0),
			at(raisedOver, 11), at(broughtDown, 15), at(broughtDown, 18),
			k(22, 0.08F, 20, 0, -0.7F, 0.0F, 0.05F, -0.6F, -0.1F, 0.0F, -0.2F, 0.15F, 0.5F, 20), rest(28, 0)});
		// Hand Over the Mouth (Silent Snap): one hand pressed over the mouth, the other on the brow, held, and one sharp twist
		Key held = k(0, 0.12F, 40, 0, -0.75F, 0.25F, 0.1F, -0.75F, -0.3F, 0.0F, -0.35F, 0.3F, 0.6F, 0);
		Key twisted = k(0, 0.12F, 42, 14, -0.7F, -0.2F, 0.1F, -0.8F, -0.5F, 0.0F, -0.35F, 0.3F, 0.65F, 0);
		KEYS.put(Finishers.Kind.SL_SNAP, new Key[] {
			rest(0, 0), at(held, 6), turned(held, 13, 4), turned(held, 15, -6),
			at(twisted, 17), at(twisted, 21),
			k(25, 0.08F, 18, 0, -0.6F, 0.1F, 0.05F, -0.6F, -0.1F, 0.0F, -0.2F, 0.15F, 0.5F, 0), rest(30, 0)});
		// The spare's knockouts (Shift + right click; picks page "Rebind and takedowns windows"): held till they go limp, nobody killed
		// Choked Out: the choke hold from behind, held through their struggle (it pulls side to side), then let down with them
		KEYS.put(Finishers.Kind.KO_CHOKE, new Key[] {
			rest(0, 0), at(choke, 6), turned(choke, 12, -5), turned(choke, 18, 7), turned(choke, 25, -5), turned(choke, 32, 6),
			turned(choke, 39, -3), at(choke, 46),
			k(52, 0.3F, 28, 0, -1.0F, 0.4F, 0.05F, -1.2F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 0), rest(56, 0)});
		// Smothered: leant over one lying there, a hand pressed over mouth and nose, held while they fight it, till they're still
		KEYS.put(Finishers.Kind.KO_SMOTHER, new Key[] {
			rest(0, 0), at(held, 6), turned(held, 11, 4), turned(held, 14, -5), turned(held, 20, 4), turned(held, 26, -4),
			turned(held, 32, 2), at(held, 38),
			k(42, 0.08F, 18, 0, -0.6F, 0.1F, 0.05F, -0.6F, -0.1F, 0.0F, -0.2F, 0.15F, 0.5F, 0), rest(46, 0)});
	}

	/**
	 * Each weapon's own stealth kill (Kingdoms' Tools of the Trade): stood close behind someone on their feet, as the stealth
	 * kills above. Picks page "Stealth kills for every weapon".
	 */
	private static void stealthArms() {
		// the off hand clamped over the mouth, the blade low (as Silent Blade's)
		Key mouth = k(0, 0.05F, 8, -6, -0.5F, 0.0F, 0.35F, -1.9F, -0.55F, 0.0F, -0.15F, 0.15F, 0.2F, 90);
		// lowered: down on a knee with them as they go
		Key lowered = k(0, 0.3F, 30, 0, -0.9F, 0.2F, 0.05F, -1.1F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 90);
		// a hand on their shoulder, the weapon raised behind the head
		Key shoulder = k(0, 0.0F, -4, -8, -2.8F, -0.1F, 0.25F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 0);
		// Cut Throat: the blade brought up under the right side of the jaw, then drawn hard across to the left
		Key throatSet = k(0, 0.05F, 8, -10, -1.6F, -0.55F, 0.2F, -1.9F, -0.55F, 0.0F, -0.15F, 0.15F, 0.2F, 100);
		Key throatDrawn = k(0, 0.05F, 10, 12, -1.55F, 0.75F, 0.1F, -1.9F, -0.5F, 0.0F, -0.2F, 0.2F, 0.25F, 100);
		KEYS.put(Finishers.Kind.S_THROAT, new Key[] {
			rest(0, 0), at(mouth, 6), at(throatSet, 13), turned(throatSet, 19, -14), at(throatDrawn, 22), at(throatDrawn, 26),
			at(lowered, 31), rest(36, 0)});
		// Behind the Ear: the blade drawn back beside their head and jabbed in under the ear, three times
		Key earBack = k(0, 0.05F, 6, -10, -1.2F, -0.3F, 0.35F, -1.9F, -0.55F, 0.0F, -0.15F, 0.15F, 0.2F, 90);
		Key earIn = k(0, 0.06F, 9, 4, -1.75F, 0.25F, 0.1F, -1.9F, -0.55F, 0.0F, -0.2F, 0.2F, 0.25F, 90);
		KEYS.put(Finishers.Kind.S_EAR, new Key[] {
			rest(0, 0), at(mouth, 5), at(earBack, 10), at(earIn, 14), at(earBack, 17), at(earIn, 20), at(earBack, 23), at(earIn, 25),
			turned(earIn, 28, 8), at(lowered, 32), rest(36, 0)});
		// Run Through: the off hand on the shoulder, the blade drawn back at the hip, driven in level through the back, held,
		// and them eased down off it
		Key runBack = k(0, 0.02F, 4, -14, -0.55F, 0.1F, 0.35F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 90);
		Key runIn = k(0, 0.12F, 14, 8, -1.3F, 0.2F, 0.05F, -1.25F, -0.35F, 0.0F, -0.35F, 0.3F, 0.3F, 90);
		KEYS.put(Finishers.Kind.S_RUN_THROUGH, new Key[] {
			rest(0, 0), at(runBack, 6), at(runBack, 11), at(runIn, 15), turned(runIn, 19, 12),
			k(24, 0.25F, 24, 0, -0.85F, 0.15F, 0.1F, -1.0F, -0.3F, 0.0F, -0.55F, 0.45F, 0.45F, 90), rest(30, 0)});
		// Headsman's Turn: turned away with the greatsword back over the right shoulder, then one level two-handed swing
		// through the neck from right to left
		Key headWind = k(0, 0.0F, -4, -40, -2.2F, -0.9F, 0.3F, -2.0F, 0.2F, 0.0F, -0.15F, 0.15F, 0.25F, 40);
		Key headCut = k(0, 0.1F, 8, 35, -1.45F, 0.8F, 0.0F, -1.45F, 1.1F, 0.0F, -0.4F, 0.3F, 0.3F, 90);
		KEYS.put(Finishers.Kind.S_HEADSMAN, new Key[] {
			rest(0, 0), at(headWind, 6), turned(headWind, 11, -48),
			k(13, 0.05F, 4, 0, -1.5F, -0.1F, 0.05F, -1.5F, 0.3F, 0.0F, -0.3F, 0.25F, 0.25F, 90),
			at(headCut, 15), at(headCut, 18),
			k(21, 0.05F, 10, 15, -0.7F, 0.3F, 0.05F, -0.7F, 0.4F, 0.0F, -0.2F, 0.15F, 0.35F, 60), rest(24, 0)});
		// Hatchet to the Skull: a hand on the shoulder, the hatchet up, one chop into the back of the head, and let down
		Key chopped = k(0, 0.1F, 22, 6, -1.05F, 0.0F, 0.05F, -1.25F, -0.3F, 0.0F, -0.4F, 0.35F, 0.45F, 70);
		KEYS.put(Finishers.Kind.S_HATCHET, new Key[] {
			rest(0, 0), at(shoulder, 6),
			k(11, -0.02F, -8, -10, -3.05F, -0.1F, 0.3F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.15F, -10),
			at(chopped, 14), at(chopped, 18),
			k(23, 0.25F, 28, 0, -0.7F, 0.0F, 0.05F, -0.9F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 40), rest(28, 0)});
		// Hooked: the hatchet reached round in front of their throat, the beard hooked under the jaw, then yanked back and
		// drawn across, leaning back with it
		Key hookOn = k(0, 0.05F, 8, 10, -1.75F, 0.75F, 0.15F, -1.3F, -0.35F, 0.0F, -0.15F, 0.15F, 0.2F, 150);
		Key hookBack = k(0, 0.0F, -6, -16, -1.15F, -0.45F, 0.3F, -1.2F, -0.3F, 0.0F, -0.1F, 0.25F, 0.15F, 150);
		KEYS.put(Finishers.Kind.S_HOOKED, new Key[] {
			rest(0, 0), k(6, 0.02F, 6, 6, -2.2F, 0.5F, 0.2F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 120),
			at(hookOn, 11), turned(hookOn, 15, 14), at(hookBack, 18), at(hookBack, 21),
			k(25, 0.25F, 26, 0, -0.8F, 0.1F, 0.05F, -0.9F, -0.3F, 0.0F, -0.55F, 0.45F, 0.45F, 90), rest(30, 0)});
		// Felled: the great axe swung back over the right shoulder, then round and in at the neck, two-handed
		Key fellWind = k(0, 0.0F, -6, -30, -2.6F, -0.6F, 0.3F, -2.4F, 0.4F, 0.0F, -0.2F, 0.2F, 0.25F, 0);
		Key fellIn = k(0, 0.12F, 12, 25, -1.4F, 0.5F, 0.0F, -1.4F, 0.8F, 0.0F, -0.45F, 0.35F, 0.35F, 60);
		KEYS.put(Finishers.Kind.S_FELLED, new Key[] {
			rest(0, 0), at(fellWind, 6), turned(fellWind, 11, -38), at(fellIn, 14), at(fellIn, 18),
			k(21, 0.05F, 8, 10, -0.8F, 0.2F, 0.05F, -0.8F, 0.4F, 0.0F, -0.25F, 0.2F, 0.35F, 40), rest(24, 0)});
		// Split: the great axe heaved straight up in both hands, and down between the shoulders
		Key splitUp = k(0, -0.03F, -10, 0, -3.1F, 0.0F, 0.3F, -3.1F, 0.0F, -0.3F, -0.3F, 0.3F, 0.3F, -15);
		Key splitDown = k(0, 0.18F, 24, 0, -1.0F, -0.3F, 0.0F, -1.0F, 0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 70);
		KEYS.put(Finishers.Kind.S_SPLIT, new Key[] {
			rest(0, 0), k(5, 0.0F, -4, 0, -2.5F, -0.2F, 0.25F, -2.5F, 0.2F, -0.25F, -0.2F, 0.2F, 0.35F, 0), at(splitUp, 10),
			at(splitDown, 13), at(splitDown, 17), rest(22, 0)});
		// Pole-axed: the hammer heaved high overhead in both hands, and down on the crown with the whole body
		Key hammerUp = k(0, -0.04F, -12, 0, -3.1F, 0.0F, 0.3F, -3.1F, 0.0F, -0.3F, -0.3F, 0.3F, 0.25F, -20);
		Key hammerDown = k(0, 0.25F, 32, 0, -0.75F, -0.3F, 0.0F, -0.75F, 0.3F, 0.0F, -0.75F, 0.6F, 0.55F, 65);
		KEYS.put(Finishers.Kind.S_POLEAXED, new Key[] {
			rest(0, 0), k(5, 0.0F, -4, 0, -2.4F, -0.2F, 0.25F, -2.4F, 0.2F, -0.25F, -0.2F, 0.2F, 0.35F, 0), at(hammerUp, 10),
			at(hammerDown, 13), at(hammerDown, 17), rest(22, 0)});
		// Skewered: the off hand over the mouth, the spear low at the hip, driven in level through the back, and them lowered
		// off the point
		Key skewerBack = k(0, 0.02F, 4, -12, -0.6F, 0.15F, 0.35F, -1.9F, -0.55F, 0.0F, -0.1F, 0.1F, 0.2F, 90);
		Key skewerIn = k(0, 0.1F, 12, 8, -1.35F, 0.25F, 0.05F, -1.9F, -0.55F, 0.0F, -0.3F, 0.3F, 0.25F, 90);
		KEYS.put(Finishers.Kind.S_SKEWERED, new Key[] {
			rest(0, 0), at(skewerBack, 6), at(skewerBack, 11), at(skewerIn, 15), turned(skewerIn, 19, 10),
			k(25, 0.28F, 30, 0, -0.75F, 0.2F, 0.05F, -1.0F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 90), rest(30, 0)});
		// Reaped: the polearm reached up over their shoulder, the blade hooked round the front of the throat, then both hands
		// haul it back hard, leaning back with it
		Key reapOn = k(0, 0.02F, 6, 6, -2.0F, 0.3F, 0.1F, -1.85F, 0.5F, 0.0F, -0.15F, 0.15F, 0.2F, 150);
		Key reapDrawn = k(0, 0.0F, -8, -14, -1.15F, -0.2F, 0.25F, -1.1F, 0.4F, 0.0F, -0.1F, 0.3F, 0.1F, 150);
		KEYS.put(Finishers.Kind.S_REAPED, new Key[] {
			rest(0, 0), k(6, 0.0F, 0, 0, -2.5F, 0.1F, 0.2F, -2.3F, 0.4F, 0.0F, -0.1F, 0.1F, 0.25F, 90),
			at(reapOn, 11), at(reapDrawn, 17), at(reapDrawn, 21),
			k(26, 0.25F, 26, 0, -0.8F, 0.1F, 0.05F, -0.8F, 0.3F, 0.0F, -0.55F, 0.45F, 0.45F, 90), rest(30, 0)});
		// Barred: the staff brought over their head and across the throat in both hands, hauled back and held while they
		// struggle, until they go limp
		Key barOn = k(0, 0.02F, 6, 0, -1.85F, -0.5F, 0.2F, -1.85F, 0.5F, -0.2F, -0.15F, 0.15F, 0.2F, 90);
		Key barHauled = k(0, 0.0F, -8, 0, -1.3F, -0.45F, 0.3F, -1.3F, 0.45F, -0.3F, -0.05F, 0.3F, 0.1F, 90);
		KEYS.put(Finishers.Kind.S_BARRED, new Key[] {
			rest(0, 0), at(barOn, 6), at(barHauled, 10), turned(barHauled, 13, 6), turned(barHauled, 16, -6), turned(barHauled, 19, 4),
			turned(barHauled, 22, 0), k(26, 0.25F, 26, 0, -0.9F, -0.3F, 0.1F, -0.9F, 0.3F, -0.1F, -0.55F, 0.45F, 0.45F, 90), rest(30, 0)});
		// A rock's: a hand on the shoulder, the rock raised, and down on the back of the head, twice
		Key rockUp = k(0, 0.0F, -4, -8, -2.9F, -0.1F, 0.25F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 0);
		Key rockDown = k(0, 0.12F, 24, 6, -1.0F, 0.0F, 0.05F, -1.25F, -0.3F, 0.0F, -0.45F, 0.35F, 0.5F, 0);
		KEYS.put(Finishers.Kind.S_ROCK, new Key[] {
			rest(0, 0), at(rockUp, 6), at(rockDown, 12), at(rockUp, 16), at(rockDown, 19), at(rockDown, 22),
			k(25, 0.25F, 28, 0, -0.7F, 0.0F, 0.05F, -0.9F, -0.3F, 0.0F, -0.6F, 0.5F, 0.5F, 0), rest(28, 0)});
		// held while they struggle, then down on a knee with them
		Key strangledDown = k(0, 0.25F, 26, 0, -0.9F, -0.2F, 0.1F, -0.9F, 0.2F, -0.1F, -0.55F, 0.45F, 0.45F, 0);
		// Bowstring: the bow raised in both hands over their head, brought down in front of the throat, and pulled back
		Key overHead = k(0, 0.0F, 0, 0, -2.7F, -0.3F, 0.2F, -2.7F, 0.3F, -0.2F, -0.1F, 0.1F, 0.25F, 0);
		Key stringOn = k(0, 0.02F, 6, 0, -1.8F, -0.35F, 0.15F, -1.8F, 0.35F, -0.15F, -0.15F, 0.15F, 0.2F, 0);
		Key stringPulled = k(0, 0.0F, -8, 0, -1.2F, -0.3F, 0.3F, -1.2F, 0.3F, -0.3F, -0.05F, 0.3F, 0.1F, 0);
		KEYS.put(Finishers.Kind.S_BOWSTRING, new Key[] {
			rest(0, 0), at(overHead, 7), at(stringOn, 11), at(stringPulled, 15), turned(stringPulled, 18, 6), turned(stringPulled, 21, -6),
			turned(stringPulled, 24, 4), turned(stringPulled, 26, 0), at(strangledDown, 31), rest(36, 0)});
		// Bolt Behind the Ear: the crossbow raised level in both hands, its head to the back of the skull, loosed, and lowered
		Key boltAim = k(0, 0.02F, 4, 0, -1.55F, 0.05F, 0.0F, -1.45F, 0.55F, 0.0F, -0.1F, 0.1F, 0.15F, 0);
		Key boltKick = k(0, 0.0F, 0, 0, -1.85F, 0.0F, 0.05F, -1.6F, 0.5F, 0.0F, -0.1F, 0.15F, 0.1F, 0);
		KEYS.put(Finishers.Kind.S_BOLT, new Key[] {
			rest(0, 0), at(boltAim, 7), at(boltAim, 14), at(boltKick, 16), at(boltAim, 19),
			k(23, 0.2F, 20, 0, -0.8F, 0.0F, 0.05F, -0.8F, 0.4F, 0.0F, -0.5F, 0.4F, 0.45F, 0), rest(28, 0)});
		// Butt Stroke: the gun turned about in both hands, raised, and the stock brought down on the back of the head
		Key buttUp = k(0, 0.0F, -4, -6, -2.6F, -0.1F, 0.2F, -2.2F, 0.4F, -0.1F, -0.1F, 0.1F, 0.2F, 160);
		Key buttDown = k(0, 0.12F, 22, 4, -1.1F, 0.0F, 0.05F, -1.05F, 0.35F, 0.0F, -0.45F, 0.35F, 0.45F, 160);
		KEYS.put(Finishers.Kind.S_BUTT, new Key[] {
			rest(0, 0), at(buttUp, 7), at(buttDown, 13), at(buttDown, 16),
			k(21, 0.2F, 22, 0, -0.8F, 0.0F, 0.05F, -0.8F, 0.3F, 0.0F, -0.5F, 0.4F, 0.45F, 0), rest(26, 0)});
		// Garrotte: the chain or the lash over their head and round the throat, the hands crossed behind the neck, hauled tight
		Key lashOn = k(0, 0.02F, 6, 0, -1.8F, -0.3F, 0.15F, -1.8F, 0.3F, -0.15F, -0.15F, 0.15F, 0.2F, 0);
		Key lashTight = k(0, 0.0F, -8, 0, -1.3F, 0.45F, 0.3F, -1.3F, -0.45F, -0.3F, -0.05F, 0.3F, 0.1F, 0);
		KEYS.put(Finishers.Kind.S_GARROTTE, new Key[] {
			rest(0, 0), at(overHead, 6), at(lashOn, 10), at(lashTight, 13), turned(lashTight, 16, 6), turned(lashTight, 19, -6),
			turned(lashTight, 22, 0), at(strangledDown, 26), rest(30, 0)});
		// Claws: the off hand on the shoulder, the claws reached round the right of the neck and drawn across the throat
		Key clawSet = k(0, 0.05F, 8, -10, -1.65F, -0.6F, 0.2F, -1.3F, -0.35F, 0.0F, -0.15F, 0.15F, 0.2F, 0);
		Key clawDrawn = k(0, 0.05F, 10, 14, -1.55F, 0.8F, 0.1F, -1.3F, -0.35F, 0.0F, -0.2F, 0.2F, 0.25F, 0);
		KEYS.put(Finishers.Kind.S_CLAWS, new Key[] {
			rest(0, 0), at(clawSet, 8), turned(clawSet, 13, -14), at(clawDrawn, 15), at(clawDrawn, 19),
			k(23, 0.25F, 26, 0, -0.8F, 0.1F, 0.05F, -0.9F, -0.3F, 0.0F, -0.55F, 0.45F, 0.45F, 0), rest(28, 0)});
		// Knuckles: the off hand on the shoulder, the fist drawn back high, and one hammer blow behind the ear
		Key knuckleBack = k(0, 0.0F, -2, -12, -2.4F, -0.4F, 0.4F, -1.3F, -0.35F, 0.0F, -0.1F, 0.1F, 0.2F, 0);
		Key knuckleIn = k(0, 0.08F, 16, 8, -1.3F, 0.25F, 0.05F, -1.25F, -0.3F, 0.0F, -0.35F, 0.3F, 0.4F, 0);
		KEYS.put(Finishers.Kind.S_KNUCKLES, new Key[] {
			rest(0, 0), at(knuckleBack, 7), at(knuckleIn, 13), at(knuckleIn, 16),
			k(21, 0.25F, 26, 0, -0.8F, 0.1F, 0.05F, -0.9F, -0.3F, 0.0F, -0.55F, 0.45F, 0.45F, 0), rest(26, 0)});
	}

	/**
	 * (2026-12-09) The standing finishers, on one whose posture is broken, reeling on a knee in front of you: the blows go in
	 * level or slanting down at a kneeling body, not down at the ground as on the downed.
	 */
	private static void standing() {
		// Through the Guard: the off hand on their shoulder, the blade drawn back at the hip, driven in, turned, and a boot
		// in the chest sends them off it
		KEYS.put(Finishers.Kind.B_THRUST, new Key[] {
			rest(0, 0),
			k(5, 0.05F, -4, -15, -0.5F, 0.1F, 0.1F, -0.9F, 0.3F, 0, 0.2F, -0.3F, 0.2F, 90),
			k(11, 0.08F, -2, -20, -0.3F, 0.4F, 0.15F, -1.3F, 0.2F, 0, 0.3F, -0.4F, 0.2F, 90),
			k(14, 0.15F, 18, 12, -1.45F, -0.1F, 0, -1.2F, 0.4F, 0, -0.5F, 0.6F, 0.3F, 90),
			k(18, 0.15F, 18, 14, -1.4F, -0.05F, 0, -1.0F, 0.4F, 0, -0.5F, 0.6F, 0.3F, 110),
			k(22, 0.05F, 6, 0, -1.2F, -0.1F, 0, -0.5F, 0.2F, 0, -1.2F, 0.2F, 0.25F, 90),
			k(25, 0.0F, 0, 0, -0.9F, -0.2F, 0.05F, -0.3F, 0.1F, 0, -0.1F, 0.1F, 0.3F, 60),
			rest(30, 0)});
		// Collarbone: the weapon swung up over the right shoulder, and down slantwise into the neck, and wrenched free
		KEYS.put(Finishers.Kind.B_CLEAVE, new Key[] {
			rest(0, 0),
			k(7, 0.0F, -6, -30, -2.6F, -0.6F, 0.3F, -2.3F, 0.6F, 0, -0.1F, 0.15F, 0.15F, 0),
			k(14, -0.03F, -10, -40, -3.0F, -0.5F, 0.4F, -2.7F, 0.5F, -0.1F, -0.15F, 0.2F, 0.1F, -10),
			k(18, 0.25F, 30, 20, -0.7F, 0.3F, 0.1F, -0.7F, 0.5F, 0, -0.7F, 0.6F, 0.45F, 60),
			k(22, 0.27F, 32, 22, -0.6F, 0.35F, 0.1F, -0.6F, 0.5F, 0, -0.7F, 0.6F, 0.5F, 60),
			k(26, 0.15F, 18, 10, -0.9F, 0.1F, 0.05F, -0.8F, 0.3F, 0, -0.4F, 0.3F, 0.4F, 40),
			rest(32, 0)});
		// Back and Across: wound across the body, a backhand cut through them, wound the other way, and the forehand back
		// across the throat
		KEYS.put(Finishers.Kind.B_CROSS, new Key[] {
			rest(0, 0),
			k(5, 0.0F, 0, 35, -1.4F, 1.1F, 0, -0.4F, 0.2F, 0, 0.1F, -0.1F, 0.15F, 0),
			k(9, 0.05F, 6, -35, -1.5F, -0.9F, 0, -0.5F, 0.3F, 0, -0.2F, 0.2F, 0.2F, 0),
			k(13, 0.05F, 4, -45, -1.6F, -1.1F, 0.1F, -0.6F, 0.3F, 0, -0.2F, 0.2F, 0.2F, 0),
			k(19, 0.1F, 10, 35, -1.4F, 1.0F, 0, -0.5F, 0.3F, 0, -0.3F, 0.3F, 0.25F, 0),
			k(23, 0.1F, 10, 40, -1.3F, 1.1F, 0, -0.5F, 0.3F, 0, -0.3F, 0.3F, 0.25F, 0),
			rest(30, 0)});
		// Brought Down: heaved high in both hands, and down on the crown of the bowed head
		KEYS.put(Finishers.Kind.B_SKULL, new Key[] {
			rest(0, 0),
			k(8, 0.0F, -6, 0, -2.6F, -0.2F, 0.25F, -2.6F, 0.2F, -0.25F, -0.2F, 0.2F, 0.15F, 0),
			k(15, -0.05F, -14, 0, -3.1F, 0, 0.3F, -3.1F, 0, -0.3F, -0.3F, 0.3F, 0.1F, -20),
			k(20, 0.3F, 38, 0, -0.6F, -0.3F, 0, -0.6F, 0.3F, 0, -0.8F, 0.6F, 0.55F, 60),
			k(24, 0.32F, 40, 0, -0.5F, -0.3F, 0, -0.5F, 0.3F, 0, -0.8F, 0.6F, 0.6F, 60),
			k(29, 0.15F, 20, 0, -1.0F, -0.2F, 0, -1.0F, 0.2F, 0, -0.4F, 0.3F, 0.45F, 30),
			rest(34, 0)});
		// Knee and Hilt: the off hand takes their head and hauls it down onto a rising knee, then the hilt (or the fist) comes
		// down on the back of the neck
		KEYS.put(Finishers.Kind.B_KNEE, new Key[] {
			rest(0, 0),
			k(5, 0.0F, 6, 0, -0.5F, 0, 0.1F, -1.5F, -0.3F, 0, 0, 0, 0.3F, 0),
			k(9, -0.05F, 4, 0, -0.5F, 0, 0.1F, -1.2F, -0.2F, 0, 0.2F, 0, 0.3F, 0),
			k(12, -0.1F, 10, 0, -0.6F, 0, 0.15F, -0.9F, -0.2F, 0, -1.4F, 0, 0.35F, 0),
			k(15, -0.05F, 8, 0, -0.6F, 0, 0.1F, -1.1F, -0.2F, 0, -0.3F, 0, 0.35F, 0),
			k(20, -0.03F, -6, -10, -2.9F, 0, 0.25F, -1.1F, -0.2F, 0, -0.1F, 0.1F, 0.25F, -20),
			k(24, 0.2F, 30, 5, -0.8F, 0, 0.05F, -0.8F, -0.2F, 0, -0.5F, 0.45F, 0.55F, 60),
			k(30, 0.15F, 20, 0, -0.9F, 0, 0.05F, -0.6F, 0.1F, 0, -0.4F, 0.3F, 0.45F, 30),
			rest(36, 0)});
	}

	/**
	 * Drop attacks ({@code DropAttacks}): each starts where the fall ends, down on one knee astride their back with the arms
	 * flung out, and stands back up at the end. The first beat is the landing's.
	 */
	private static void drops() {
		Key landed = k(0, 0.55F, 20, 0, -0.3F, 0, 1.35F, -0.3F, 0, -1.35F, -1.15F, 1.35F, 0.5F, 0);
		Key braced = k(0, 0.6F, 30, 0, -0.2F, 0, 1.2F, -0.2F, 0, -1.2F, -1.15F, 1.35F, 0.6F, 0);
		// From Above (the hidden blade): arms wide for balance, the off hand down onto the shoulders, the blade hand up,
		// plunged into the neck, held there a beat, and up off them
		Key bladeUp = k(0, 0.5F, 15, -8, -2.9F, 0, 0.3F, -0.9F, 0.3F, -0.1F, -1.15F, 1.35F, 0.45F, 0);
		Key plunged = k(0, 0.62F, 45, 4, -0.35F, -0.2F, 0, -0.5F, 0.35F, -0.1F, -1.15F, 1.35F, 0.75F, 0);
		KEYS.put(Finishers.Kind.D_HIDDEN_BLADE, new Key[] {
			at(landed, 0), at(braced, 4),
			k(9, 0.52F, 22, 0, -0.4F, 0, 1.35F, -0.5F, 0, -1.3F, -1.15F, 1.35F, 0.55F, 0),
			at(bladeUp, 14), at(plunged, 18), at(plunged, 22), turned(plunged, 26, 8),
			k(32, 0.3F, 20, 0, -0.6F, -0.1F, 0.1F, -0.4F, 0.1F, -0.1F, -0.7F, 0.8F, 0.5F, 0),
			rest(40, 0)});
		// Driven Down (a blade): the blade raised point down in both hands, driven through, and drawn out
		Key raisedDown = k(0, 0.5F, -5, 0, -2.9F, 0, 0.3F, -2.9F, 0, -0.3F, -1.15F, 1.35F, 0.4F, 165);
		Key driven = k(0, 0.62F, 40, 0, -0.4F, -0.4F, 0, -0.4F, 0.4F, 0, -1.15F, 1.35F, 0.7F, 90);
		KEYS.put(Finishers.Kind.D_BLADE, new Key[] {
			at(landed, 0), at(braced, 3), at(raisedDown, 10), at(driven, 16), at(driven, 22),
			k(28, 0.3F, 15, 0, -0.8F, -0.1F, 0.05F, -0.5F, 0, -0.05F, -0.6F, 0.7F, 0.45F, 30),
			rest(36, 0)});
		// Brought Down (a club, an axe, anything else): landed with it coming down two-handed on the back of the head,
		// heaved up again, and down once more
		Key overhead = k(0, 0.3F, -10, 0, -3.0F, -0.3F, 0, -3.0F, 0.3F, 0, -0.9F, 0.9F, 0.3F, 0);
		Key smashed = k(0, 0.58F, 45, 0, -0.45F, -0.35F, 0, -0.45F, 0.35F, 0, -1.15F, 1.35F, 0.7F, 65);
		KEYS.put(Finishers.Kind.D_BLUNT, new Key[] {
			at(overhead, 0), at(smashed, 3), at(smashed, 6), at(overhead, 11), at(smashed, 14), at(smashed, 20),
			k(26, 0.3F, 20, 0, -0.9F, -0.3F, 0, -0.9F, 0.3F, 0, -0.7F, 0.8F, 0.45F, 30),
			rest(34, 0)});
		// Pinned From Above (a spear): landed point first through them, leant on with all the weight, wrenched out
		Key pointDown = k(0, 0.35F, 30, 0, -0.5F, -0.35F, 0, -0.5F, 0.35F, 0, -0.9F, 0.8F, 0.6F, 180);
		Key leant = k(0, 0.62F, 48, 0, -0.35F, -0.35F, 0, -0.35F, 0.35F, 0, -1.15F, 1.35F, 0.7F, 180);
		KEYS.put(Finishers.Kind.D_SPEAR, new Key[] {
			at(pointDown, 0), at(leant, 2), at(leant, 10), turned(leant, 16, 6), at(leant, 20),
			k(26, 0.2F, 10, 0, -1.4F, -0.35F, 0, -1.4F, 0.35F, 0, -0.6F, 0.6F, 0.4F, 150),
			rest(36, 0)});
		// Kneed Down (bare hands): a knee driven into the back on landing, the head taken in both hands, lifted, and
		// slammed on the ground
		Key knee = k(0, 0.6F, 25, 0, -0.3F, 0, 1.3F, -0.3F, 0, -1.3F, -1.6F, 1.35F, 0.5F, 0);
		Key gripped = k(0, 0.55F, 40, 0, -0.9F, -0.3F, -0.05F, -0.9F, 0.3F, 0.05F, -1.15F, 1.35F, 0.6F, 0);
		Key hoisted = k(0, 0.45F, 26, 0, -1.25F, -0.3F, -0.05F, -1.25F, 0.3F, 0.05F, -1.15F, 1.35F, 0.55F, 0);
		Key slammed = k(0, 0.6F, 52, 0, -0.25F, -0.3F, -0.05F, -0.25F, 0.3F, 0.05F, -1.15F, 1.35F, 0.8F, 0);
		KEYS.put(Finishers.Kind.D_FIST, new Key[] {
			at(knee, 0), at(knee, 3), at(gripped, 10), at(hoisted, 16), at(slammed, 20), at(slammed, 24),
			k(30, 0.3F, 18, 0, -0.6F, -0.1F, 0.1F, -0.6F, 0.1F, -0.1F, -0.7F, 0.8F, 0.45F, 0),
			rest(38, 0)});
	}

	/**
	 * The Killing Cleave's kills ({@code core.finisher.KillingCleave}), one for each family of weapon. Each picks up from the
	 * heavy's follow-through (low, leant in, weapon across), with no stand-up to rest between: the cleave flows straight
	 * on into it. Each blow has its wind-up and a held beat at the top before it falls, lands deep and stays down a beat,
	 * and the move settles back up through a slower recovery.
	 */
	private static void cleaves() {
		// the heavy's follow-through, leant on into the kill
		Key follow = k(0, 0.12F, 26, 12, -0.6F, -0.35F, 0.05F, -0.55F, 0.3F, -0.05F, -0.4F, 0.35F, 0.55F, 60);
		// Cleaved Through (a blade): drawn up from the follow-through into a high two-handed grip, point down, a held beat,
		// driven down through them onto one knee, leant on, then ripped out sideways
		Key pointUp = k(0, -0.03F, -12, 0, -2.95F, 0, 0.3F, -2.95F, 0, -0.3F, -0.2F, 0.25F, 0.38F, 165);
		Key through = k(0, 0.52F, 40, 0, -0.4F, -0.4F, 0, -0.4F, 0.4F, 0, -1.05F, 1.35F, 0.68F, 90);
		KEYS.put(Finishers.Kind.K_BLADE, new Key[] {
			at(follow, 0),
			k(5, 0.04F, 4, -8, -1.7F, -0.3F, 0.1F, -1.5F, 0.35F, -0.1F, -0.3F, 0.3F, 0.45F, 125),
			at(pointUp, 9), k(11, -0.05F, -14, 0, -3.0F, 0, 0.3F, -3.0F, 0, -0.3F, -0.22F, 0.27F, 0.36F, 168),
			at(through, 13), k(16, 0.56F, 44, 0, -0.36F, -0.4F, 0, -0.36F, 0.4F, 0, -1.1F, 1.35F, 0.72F, 90),
			turned(through, 19, 10),
			k(22, 0.36F, 24, -32, -1.25F, -0.9F, 0.25F, -0.6F, 0.3F, 0, -0.85F, 1.1F, 0.5F, 60),
			k(25, 0.26F, 14, -38, -0.95F, -1.1F, 0.3F, -0.4F, 0.2F, 0, -0.6F, 0.8F, 0.45F, 45),
			k(30, 0.08F, 6, -10, -0.5F, -0.2F, 0.05F, -0.35F, 0, -0.05F, -0.2F, 0.25F, 0.4F, 20),
			rest(34, 0)});
		// Felled (an axe or a great weapon): the swing carried on round and up over the right shoulder, high behind the
		// head with a lean back and a held beat, and one chop straight down through the neck that sinks with it
		Key behind = k(0, -0.05F, -15, -6, -3.1F, 0, 0.3F, -3.1F, 0, -0.3F, -0.35F, 0.3F, 0.3F, -20);
		Key chopped = k(0, 0.32F, 42, 4, -0.42F, -0.35F, 0, -0.42F, 0.35F, 0, -0.8F, 0.7F, 0.62F, 65);
		KEYS.put(Finishers.Kind.K_HEAVY, new Key[] {
			k(0, 0.12F, 28, 25, -0.5F, -0.5F, 0, -0.5F, 0.2F, 0, -0.4F, 0.35F, 0.55F, 60),
			k(6, 0.0F, -3, -22, -2.4F, -0.4F, 0.1F, -2.2F, 0.6F, 0, -0.15F, 0.15F, 0.35F, 0),
			at(behind, 12), k(15, -0.06F, -17, -6, -3.15F, 0, 0.32F, -3.15F, 0, -0.32F, -0.37F, 0.32F, 0.28F, -24),
			at(chopped, 18), k(20, 0.37F, 46, 4, -0.38F, -0.35F, 0, -0.38F, 0.35F, 0, -0.85F, 0.75F, 0.66F, 65),
			at(chopped, 26),
			k(30, 0.1F, 12, 0, -0.6F, -0.2F, 0.05F, -0.5F, 0.2F, -0.05F, -0.2F, 0.2F, 0.45F, 30),
			rest(34, 0)});
		// Hammered Flat (a club or anything blunt): heaved up overhead and brought down two-handed on the chest, a bounce,
		// heaved up higher with a lean back, and down on the head, harder
		Key heaved = k(0, -0.02F, -12, 0, -3.05F, -0.3F, 0, -3.05F, 0.3F, 0, -0.3F, 0.3F, 0.3F, 0);
		Key flat = k(0, 0.45F, 42, 0, -0.45F, -0.35F, 0, -0.45F, 0.35F, 0, -1.0F, 1.0F, 0.68F, 65);
		KEYS.put(Finishers.Kind.K_BLUNT, new Key[] {
			at(follow, 0),
			k(6, 0.0F, 0, 0, -2.0F, -0.3F, 0, -2.0F, 0.3F, 0, -0.2F, 0.2F, 0.4F, 0),
			at(heaved, 10), at(flat, 12), k(15, 0.4F, 36, 0, -0.55F, -0.35F, 0, -0.55F, 0.35F, 0, -0.95F, 0.95F, 0.64F, 60),
			k(19, 0.08F, 4, 0, -2.4F, -0.3F, 0, -2.4F, 0.3F, 0, -0.3F, 0.3F, 0.4F, 0),
			k(23, -0.05F, -18, 0, -3.15F, -0.3F, 0, -3.15F, 0.3F, 0, -0.35F, 0.35F, 0.26F, 0),
			k(25, 0.52F, 48, 0, -0.38F, -0.35F, 0, -0.38F, 0.35F, 0, -1.1F, 1.2F, 0.74F, 65),
			k(29, 0.5F, 46, 0, -0.4F, -0.35F, 0, -0.4F, 0.35F, 0, -1.1F, 1.2F, 0.72F, 65),
			k(33, 0.15F, 15, 0, -0.85F, -0.25F, 0, -0.8F, 0.25F, 0, -0.4F, 0.45F, 0.45F, 25),
			rest(38, 0)});
		// Beaten Down (bare hands): dropped to a knee over them, the right fist hammered down, then the left, then both
		// raised together with the back arched, a held beat, and brought down as one
		Key bothUp = k(0, 0.47F, -10, 0, -3.0F, 0, 0.3F, -3.0F, 0, -0.3F, -1.15F, 1.35F, 0.38F, 0);
		Key bothDown = k(0, 0.62F, 52, 0, -0.3F, -0.35F, 0, -0.3F, 0.35F, 0, -1.15F, 1.35F, 0.8F, 0);
		KEYS.put(Finishers.Kind.K_FIST, new Key[] {
			k(0, 0.1F, 22, 10, -0.6F, -0.2F, 0.1F, -0.4F, 0.2F, -0.1F, -0.4F, 0.35F, 0.5F, 0),
			k(4, 0.55F, 20, -6, -2.6F, -0.1F, 0.3F, -0.5F, 0.3F, -0.2F, -1.15F, 1.35F, 0.58F, 0),
			k(7, 0.53F, 14, -10, -2.85F, -0.1F, 0.35F, -0.5F, 0.3F, -0.2F, -1.15F, 1.35F, 0.55F, 0),
			k(9, 0.6F, 45, 6, -0.3F, -0.2F, 0, -0.5F, 0.3F, -0.2F, -1.15F, 1.35F, 0.75F, 0),
			k(12, 0.55F, 18, 10, -0.5F, -0.2F, 0.1F, -2.8F, 0.1F, -0.35F, -1.15F, 1.35F, 0.58F, 0),
			k(15, 0.6F, 45, -6, -0.5F, -0.2F, 0.1F, -0.3F, 0.2F, 0, -1.15F, 1.35F, 0.75F, 0),
			k(19, 0.5F, -4, 0, -2.6F, 0, 0.25F, -2.6F, 0, -0.25F, -1.15F, 1.35F, 0.42F, 0),
			at(bothUp, 22), k(24, 0.46F, -13, 0, -3.1F, 0, 0.32F, -3.1F, 0, -0.32F, -1.15F, 1.35F, 0.36F, 0),
			at(bothDown, 26), at(bothDown, 29),
			k(34, 0.25F, 15, 0, -0.5F, 0, 0.1F, -0.5F, 0, -0.1F, -0.6F, 0.7F, 0.45F, 0),
			rest(38, 0)});
	}

	/** {@code key} at {@code t} with the weapon turned {@code grip} degrees in the hand (a full circle twirls it). */
	/**
	 * (0.20.100) A one-handed blast for {@code kind}'s beats: the gun swung up in the gun hand, the arm straight down at them,
	 * the off hand hanging at the side, the muzzle kicking up on each shot (less, on full auto) and settling between, and
	 * lowered after the last. The body leans a little into it.
	 */
	private static Key[] oneHanded(Finishers.Kind kind) {
		int[] shots = kind.beats;
		int first = shots[0], last = shots[shots.length - 1];
		boolean rapid = shots.length > 1 && shots[1] - first <= 2;
		float aim = -1.15F, kick = rapid ? -1.45F : -1.7F;
		java.util.List<Key> keys = new java.util.ArrayList<>();
		keys.add(rest(0, 0));
		// swung up past the line, then brought down onto them
		keys.add(k(first - 9, 0.0F, 4, 0, -1.95F, -0.1F, 0.1F, 0.1F, 0.05F, -0.15F, -0.05F, 0.05F, 0.45F, 0));
		keys.add(k(first - 5, 0.02F, 12, 0, aim, -0.05F, 0.0F, 0.12F, 0.05F, -0.15F, -0.15F, 0.15F, 0.65F, 0));
		keys.add(k(first - 1, 0.02F, 12, 0, aim + 0.02F, -0.05F, 0.0F, 0.12F, 0.05F, -0.15F, -0.15F, 0.15F, 0.65F, 0));
		for (int i = 0; i < shots.length; i++) {
			int s = shots[i];
			int next = i + 1 < shots.length ? shots[i + 1] : s + 4;
			// the kick: the muzzle up, the body rocked back a touch
			keys.add(k(s, 0.0F, 6, 0, kick, -0.05F, 0.05F, 0.15F, 0.05F, -0.15F, -0.12F, 0.12F, 0.55F, 0));
			// back on them before the next
			keys.add(k(s + Math.max(1, (next - s) / 2), 0.02F, 11, 0, aim - 0.05F, -0.05F, 0.0F, 0.12F, 0.05F, -0.15F, -0.15F, 0.15F, 0.62F, 0));
		}
		keys.add(k(last + 5, 0.01F, 9, 0, aim - 0.1F, -0.05F, 0.0F, 0.12F, 0.05F, -0.15F, -0.12F, 0.12F, 0.6F, 0));
		keys.add(k(kind.length - 4, 0.0F, 5, 0, -0.6F, -0.05F, 0.05F, -0.1F, 0.0F, -0.1F, -0.05F, 0.05F, 0.45F, 0));
		keys.add(rest(kind.length, 0));
		return keys.toArray(Key[]::new);
	}

	private static Key twirl(Key key, float t, float grip) {
		return k(t, key.sink(), key.pitch(), key.twist(), key.rax(), key.ray(), key.raz(), key.lax(), key.lay(), key.laz(), key.rightLeg(),
			key.leftLeg(), key.head(), grip);
	}

	private static Key turned(Key key, float t, float twist) {
		return new Key(t, key.sink(), key.pitch(), twist, key.rax(), key.ray(), key.raz(), key.lax(), key.lay(), key.laz(), key.rightLeg(),
			key.leftLeg(), key.head(), key.grip(), key.stance());
	}

	private static Key at(Key key, float t) {
		return new Key(t, key.sink(), key.pitch(), key.twist(), key.rax(), key.ray(), key.raz(), key.lax(), key.lay(), key.laz(), key.rightLeg(),
			key.leftLeg(), key.head(), key.grip(), key.stance());
	}

	/** {@code key} with its feet and hips somewhere of their own ({@link KneelLegs#stance}), whatever its legs say. */
	private static Key stood(Key key, float... stance) {
		return new Key(key.t(), key.sink(), key.pitch(), key.twist(), key.rax(), key.ray(), key.raz(), key.lax(), key.lay(), key.laz(), key.rightLeg(),
			key.leftLeg(), key.head(), key.grip(), stance);
	}

	private static final PoseBlend.Channel BLEND = PoseBlend.channel("finisher");

	/** Each move's legs, made once. */
	private static final Map<Key[], Walk> WALKS = new IdentityHashMap<>();
	/** How the body makes room for both arms in the moves whose two hands hold one thing, and so long a move is looked through for it (ticks). */
	private static final Map<Key[], SharedHilt> HILTS = new IdentityHashMap<>();
	private static final float HELD = 240.0F;
	/** How far either leg is turned outward (radians). */
	private static final float SPLAY = 0.08F;
	/** Fists this near to each other hold the same thing: a hilt, a shaft, a bow and its string (model pixels). */
	private static final float SHARES = 5.0F;
	/** A move that steps in less than this is done on the spot (blocks). */
	private static final float NEAR = 0.03F;
	/** It's there so long before its first blow, and takes this long to get there at least, and to step back (ticks). */
	private static final float BEFORE = 5.0F, STEPS_IN = 10.0F, STEPS_BACK = 15.0F, STANDS = 0.5F;
	/** With its hips lower than this it doesn't walk (model pixels). */
	private static final float CROUCHED = 10.0F;
	private static final float PIXEL = 0.9375F / 16.0F;

	/** How a move stands, and, if its two hands hold one thing in it, how the body makes room for that. */
	private record Walk(KneelWalk legs, @Nullable SharedHilt hilt) {
		/** How far ahead of where it began the body is (blocks). */
		float ahead(float t) {
			return this.legs.ahead(t) * PIXEL;
		}
	}

	/**
	 * {@code far}: how far it steps in (blocks), before its first blow ({@code blow}); once the last is done ({@code kill}) it goes back to where its
	 * body is, or stays if there's no time for that before the move is over: then {@link #rise} takes it back.
	 */
	private static Walk walk(Key[] keys, float far, float blow, float kill) {
		// (and not before it's up again: on bent legs the feet would drag)
		for (Key key : keys) {
			if (kill < keys[keys.length - 1].t() && key.t() > kill && key.stance()[KneelLegs.HIP] < CROUCHED) {
				kill = key.t();
			}
		}
		float end = keys[keys.length - 1].t() - STANDS, there = Math.max(STEPS_IN, blow - BEFORE), leaves = Math.max(Math.max(there, kill), end - STEPS_BACK);
		return walk(keys, far < NEAR ? null : end - kill < STEPS_IN - 1.0F && kill < end
			? new KneelWalk.Strides(far / PIXEL, 0.0F, there, NEVER, 2.0F * NEVER) : new KneelWalk.Strides(far / PIXEL, 0.0F, there, Math.min(leaves, end - STEPS_IN), end));
	}

	private static Walk walk(Key[] keys, KneelWalk.@Nullable Strides strides) {
		final int n = keys.length;
		float[] times = new float[n];
		float[][] stances = new float[n][];
		for (int i = 0; i < n; i++) {
			Key key = keys[i];
			times[i] = key.t();
			stances[i] = key.stance();
		}
		return new Walk(new KneelWalk(times, stances, new float[n], strides), HILTS.get(keys));
	}

	/** Whether the two hands hold one thing somewhere in a move. */
	private static boolean shares(Key[] keys) {
		for (Key key : keys) {
			Vector3f fist = new Vector3f(-1.0F, 10.0F, 0.0F).rotate(new Quaternionf().rotationZYX(key.raz(), key.ray(), key.rax())).add(-10.0F, 0.0F, 0.0F);
			if (fist.distance(new Vector3f(1.0F, 10.0F, 0.0F).rotate(new Quaternionf().rotationZYX(key.laz(), key.lay(), key.lax()))) < SHARES) {
				return true;
			}
		}
		return false;
	}

	/** What the weapon of such a move has across it, or null if it's no wider there. */
	private static float @Nullable [] across(Finishers.Kind kind) {
		return switch (kind) {
			case GREATSWORD, S_HEADSMAN, K_HEAVY, B_CLEAVE -> SharedHilt.GUARD;
			case HAMMER -> SharedHilt.HAMMER;
			default -> null;
		};
	}

	private static void hilt(Key @Nullable [] keys, Finishers.Kind kind) {
		if (keys != null && shares(keys)) {
			// (as it stands once it's there: the steps to it are taken before the first blow)
			KneelWalk legs = walk(keys, null).legs();
			HILTS.computeIfAbsent(keys, k -> new SharedHilt(Math.min(k[k.length - 1].t(), HELD), kind.beats, across(kind), t -> {
				Key key = sample(k, t);
				float[] at = new float[SharedHilt.LEGS + KneelWalk.LEGS];
				at[0] = key.rax();
				at[1] = key.ray();
				at[2] = key.raz();
				at[3] = key.lax();
				at[4] = key.lay();
				at[5] = key.laz();
				at[6] = key.head();
				at[7] = key.grip();
				legs.legs(t, key.pitch(), key.twist(), SPLAY, PIVOT, at, SharedHilt.LEGS);
				return at;
			}));
		}
	}

	/** Every move's room for its arms, looked for while the game starts. */
	private static void hilts() {
		KEYS.forEach((kind, keys) -> hilt(keys, kind));
		CHOKE_HOLDS.values().forEach(keys -> hilt(keys, Finishers.Kind.Q_CHOKE));
		hilt(STOMP_ARMED, Finishers.Kind.STOMP);
		java.util.List<SharedHilt> all = java.util.List.copyOf(HILTS.values());
		java.util.concurrent.CompletableFuture.runAsync(() -> all.forEach(SharedHilt::work), net.minecraft.util.Util.backgroundExecutor());
	}

	/**
	 * What's drawn: the move's pose at this moment, how far it steps in (blocks), whether the main hand is the right, how its legs stand in it
	 * at tick {@code t}, and how it makes room for its arms if both its hands hold one thing.
	 */
	public record Pose(Key key, float step, boolean rightHanded, KneelWalk legs, float t, @Nullable SharedHilt hilt) {
		/** The held weapon's turn in the hand (degrees, toward the arm's line). */
		public float grip() {
			return this.key.grip();
		}

		/** Whether it begins low already: come down on them, and not out of standing. */
		public boolean lands() {
			return this.legs.hip(0.0F) < 12.0F - STOOD;
		}
	}

	/** A move shown on the Within's Executions page: set only round that figure's draw. */
	public record Demo(Finishers.Kind kind, float time, boolean armed) {
		static final int ID = -61_273;
		public static @Nullable Demo shown;
	}

	public static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymospowers:finisher");

	/** Whether we put the view in third person for our own finisher (and so put it back after). */
	private static boolean viewTaken;

	private FinisherPose() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(FinisherPose::tick);
		hilts();
	}

	/** Whether our own finisher has the view from behind now (first person comes back after it). */
	public static boolean holdsView() {
		return viewTaken;
	}

	/** Our own finisher watched from behind, and first person given back after. */
	private static void tick(Minecraft minecraft) {
		if (!CINEMATIC) {
			return;
		}
		boolean on = minecraft.player != null && Finishers.busy(minecraft.player);
		if (on && !viewTaken && minecraft.options.getCameraType() == CameraType.FIRST_PERSON) {
			viewTaken = true;
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		} else if (!on && viewTaken) {
			viewTaken = false;
			if (minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
				minecraft.options.setCameraType(CameraType.FIRST_PERSON);
			}
		}
	}

	/** From the avatar renderer's extractRenderState: the pose now, and the body turned to face them. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		Finishers.Finish finish = Finishers.of(entity);
		Demo demo = Demo.shown;
		if (demo != null) {
			// (the Executions page's figure: its own id, so its springs aren't your body's in the world)
			state.id = Demo.ID;
		} else if (finish == null) {
			rise(entity, state, entity.level().getGameTime() % DAY + partialTicks);
			return;
		}
		Finishers.Kind kind = demo != null ? demo.kind() : finish.type();
		float t = demo != null ? demo.time() : finish.at(entity.level().getGameTime(), partialTicks);
		Key[] keys = KEYS.get(kind);
		if (kind == Finishers.Kind.Q_CHOKE) {
			keys = CHOKE_HOLDS.getOrDefault(Finishers.holdFor(entity.getMainHandItem()), keys);
		}
		if (kind == Finishers.Kind.STOMP && (demo != null ? demo.armed() : !entity.getMainHandItem().isEmpty())) {
			keys = STOMP_ARMED;
		}
		if (keys == null || t < 0.0F || t >= kind.length) {
			if (demo != null) {
				state.setData(KEY, null);
			} else {
				rise(entity, state, entity.level().getGameTime() % DAY + partialTicks);
			}
			return;
		}
		float now = entity.level().getGameTime() % DAY + partialTicks;
		if (demo != null) {
			lay(entity, state, WALKS.computeIfAbsent(keys, k -> walk(k, 0.0F, 0.0F, 0.0F)), keys, t);
			return;
		}
		float far = 0.0F;
		Entity body = entity.level().getEntity(finish.target());
		if (body != null) {
			// (0.15.146) the neck snap kneels to the head, not the middle; (0.17.181) so does the rock
			// (0.20.100) and a future gun's shots stand over it
			net.minecraft.world.phys.Vec3 at = body instanceof net.minecraft.world.entity.LivingEntity living
				? Finishers.aimedAt(living, kind) : body.position();
			double dx = at.x - entity.getX(), dz = at.z - entity.getZ();
			// (a drop attack is astride them, on top: it keeps the way it came down facing, unless it landed off to one side)
			if (!kind.drop() || dx * dx + dz * dz > DROP_TURN * DROP_TURN) {
				turn(state, (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F);
			}
			// (a step in, if they lie further off than the move reaches; a stealth kill is done close behind them, or at the head of one
			// asleep; a drop attack on top of them)
			far = Mth.clamp((float) Math.sqrt(dx * dx + dz * dz) - Finishers.reach(kind), 0.0F, STEP_MAX);
		}
		Shown shown = SHOWN.get(entity.getId());
		if (shown == null || shown.keys != keys || shown.rising || shown.t > t + LATELY) {
			if (SHOWN.size() > MOST) {
				SHOWN.clear();
			}
			shown = new Shown();
			shown.keys = keys;
			shown.yaw = state.bodyRot;
			shown.met = now;
			// (how far is settled as it sets out)
			shown.walk = far < NEAR ? WALKS.computeIfAbsent(keys, k -> walk(k, 0.0F, 0.0F, 0.0F))
				: walk(keys, far, kind.beats.length == 0 ? 0.0F : kind.beats[0], kind.beats.length == 0 ? NEVER : kind.dies());
			SHOWN.put(entity.getId(), shown);
		}
		shown.t = t;
		shown.seen = now;
		if (body != null) {
			shown.yaw = state.bodyRot;
			shown.met = now;
		} else {
			// (they're gone, and it turns back to its own way while it ends)
			turn(state, Mth.rotLerp(PoseBlend.smooth(Mth.clamp((now - shown.met) / RISES, 0.0F, 1.0F)), shown.yaw, state.bodyRot));
		}
		lay(entity, state, shown.walk, keys, t);
	}

	/** One body's move as it's drawn: its own way through it, or back up out of it. */
	private static final class Shown {
		private Key[] keys;
		private Walk walk;
		private float t, seen, met, yaw, rises;
		private boolean rising;
	}

	private static final Int2ObjectOpenHashMap<Shown> SHOWN = new Int2ObjectOpenHashMap<>();
	private static final int MOST = 256, DAY = 24000;
	private static final float NEVER = 1.0E6F;
	/** A move cut short gets up over this long (ticks), and a little longer for every pixel it has to step back, if it was seen no longer ago than this. */
	private static final float RISES = 8.0F, RISES_FAR = 0.25F, LATELY = 2.0F;
	/** So long before it gets up it still stands as it was left (ticks): its knees set out a little sooner than its keys have them. */
	private static final float STILL = 3.0F;
	/** Nearer to standing than this (model pixels), or going faster than this (blocks a tick), it doesn't. */
	private static final float STOOD = 0.5F, GOES = 0.02F;

	private static void lay(Avatar entity, AvatarRenderState state, Walk walk, Key[] keys, float t) {
		state.walkAnimationSpeed = 0.0F;
		state.setData(KEY, new Pose(sample(keys, t), walk.ahead(t), entity.getMainArm() == HumanoidArm.RIGHT, walk.legs(), t, walk.hilt()));
	}

	/** No move now: one that was broken off (a question is over, the downed got up) is stood up from and stepped back from. */
	private static void rise(Avatar entity, AvatarRenderState state, float now) {
		state.setData(KEY, null);
		Shown shown = SHOWN.isEmpty() ? null : SHOWN.get(entity.getId());
		if (shown == null) {
			return;
		}
		double goX = entity.getX() - entity.xo, goZ = entity.getZ() - entity.zo;
		float passed = now - shown.seen;
		// (your own view is back in your head by then: a body still bent over would be in front of it)
		Minecraft minecraft = Minecraft.getInstance();
		boolean seen = entity != minecraft.player || !minecraft.options.getCameraType().isFirstPerson();
		boolean free = seen && entity.isAlive() && !com.jaymospowers.core.wounds.Downed.isDowned(entity) && entity.getPose() == net.minecraft.world.entity.Pose.STANDING
			&& entity.onGround() && !entity.isPassenger() && !entity.isCrouching()
			// (one that walks off at once is still brought back to where it is, and not all in one picture)
			&& (goX * goX + goZ * goZ < GOES * GOES || shown.walk.ahead(shown.rising ? shown.rises - STILL + passed : shown.t) > NEAR);
		if (!shown.rising && free && passed >= 0.0F && passed < LATELY && (shown.walk.legs().hip(shown.t) < 12.0F - STOOD || shown.walk.ahead(shown.t) > NEAR)) {
			Key last = sample(shown.keys, shown.t);
			float ahead = shown.walk.ahead(shown.t);
			// (it has stood as it was left for a while, and then gets up)
			// (its feet are wherever the walk had them, a knee still up maybe, and not where its key wants them)
			last = stood(last, shown.walk.legs().stance(shown.t));
			float rises = shown.rises = RISES + (ahead < NEAR ? 0.0F : ahead / PIXEL * RISES_FAR);
			shown.keys = new Key[] {at(last, 0), at(last, rises), rest(2.0F * rises - 1.0F, 0)};
			SharedHilt hilt = shown.walk.hilt() == null ? null : shown.walk.hilt().settling(shown.t, rises);
			shown.walk = walk(shown.keys, ahead < NEAR ? null : new KneelWalk.Strides(ahead / PIXEL, -2.0F, -1.0F, rises, 2.0F * rises - 1.0F - STANDS));
			shown.walk = new Walk(shown.walk.legs(), hilt);
			shown.rising = true;
			shown.seen = now;
			passed = 0.0F;
		}
		if (!shown.rising || !free || passed < 0.0F || passed >= shown.rises + STILL) {
			SHOWN.remove(entity.getId());
			return;
		}
		turn(state, Mth.rotLerp(PoseBlend.smooth(Math.min(1.0F, passed / shown.rises)), shown.yaw, state.bodyRot));
		lay(entity, state, shown.walk, shown.keys, shown.rises - STILL + passed);
	}

	/** The body facing {@code yaw}, the head still where it looks as far as the neck goes. */
	private static void turn(AvatarRenderState state, float yaw) {
		float head = state.bodyRot + state.yRot;
		state.bodyRot = yaw;
		state.yRot = Mth.clamp(Mth.wrapDegrees(head - yaw), -50.0F, 50.0F);
	}

	/** The move's pose at tick {@code t}, eased between its keys; how it stands goes into {@link #STANDS}. */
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
					Mth.lerp(p, a.grip(), b.grip()), null);
			}
		}
		return keys[keys.length - 1];
	}

	/** From setupRotations, after the body faces its way: the step in, the sink, the turn and the bend from the hips. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		Pose pose = state.getData(KEY);
		if (pose == null) {
			return;
		}
		PoseBlend.Track track = BLEND.peek(state.id);
		float w = track == null ? 0.0F : track.amount();
		if (track != null) {
			// (the weight has gone on by the time the legs are laid: they're laid for the body as it was put here)
			track.memoTime = w;
		}
		Key key = pose.key();
		// (after the body's turn, forward is -Z)
		poseStack.translate(0.0F, -KneelLegs.sunk(pose.legs().hip(pose.t())), -pose.step());
		poseStack.translate(0.0F, HIP, 0.0F);
		poseStack.rotateDegrees(Axis.YP, (pose.rightHanded() ? key.twist() : -key.twist()) * w);
		poseStack.rotateDegrees(Axis.XP, -key.pitch() * w);
		poseStack.translate(0.0F, -HIP, 0.0F);
	}

	/** After the model animates: the arms, legs and head into the move, eased in and out. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Pose pose = state.getData(KEY);
		PoseBlend.Track track = BLEND.track(state.id, pose != null, 0.0F, ENTRY_SPEED);
		if (track == null) {
			return;
		}
		if (pose == null) {
			track.apply(h, null);
			return;
		}
		Key key = pose.key();
		PoseBlend.Frame frame = new PoseBlend.Frame(h);
		// (the moves are made right-handed; a left-handed one mirrors them)
		float m = pose.rightHanded() ? 1.0F : -1.0F;
		int main = pose.rightHanded() ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM;
		int off = pose.rightHanded() ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		frame.set(main, key.rax(), key.ray() * m, key.raz() * m);
		frame.set(off, key.lax(), key.lay() * m, key.laz() * m);
		frame.set(PoseBlend.BODY, 0.0F, 0.0F, 0.0F);
		frame.set(PoseBlend.HEAD, key.head(), frame.vanilla(PoseBlend.HEAD + 1), 0.0F);
		track.apply(h, frame, LIMB_STIFFNESS);
		if (com.jaymospowers.client.PosedCopy.of(h)) {
			return;
		}
		float w = Mth.clamp(track.memoTime, 0.0F, 1.0F);
		// (the main hand's leg is the keys' right one)
		float knee = pose.legs().leg(pose.rightHanded() ? h.rightLeg : h.leftLeg, 0, pose.t(), w, key.pitch(), key.twist() * m, SPLAY * m, PIVOT, 1.0F);
		float other = pose.legs().leg(pose.rightHanded() ? h.leftLeg : h.rightLeg, 1, pose.t(), w, key.pitch(), key.twist() * m, -SPLAY * m, PIVOT, 1.0F);
		KneelLegs.want(state, pose.rightHanded() ? knee : other, pose.rightHanded() ? other : knee);
	}

	/**
	 * From the held-item layer, just before the main hand's item is drawn (the pose stack at the grip): the weapon turned
	 * in the hand (the main hand's only).
	 */
	public static void grip(Object renderState, HumanoidArm arm, PoseStack poseStack) {
		if (!(renderState instanceof AvatarRenderState state)) {
			return;
		}
		@Nullable Pose pose = state.getData(KEY);
		if (pose != null) {
			com.jaymospowers.client.fight.PoseGuard.raised(state, arm, poseStack);
		}
		if (pose == null || arm != state.mainArm || Math.abs(pose.grip()) < 0.01F) {
			return;
		}
		// (about the hand's own side-to-side axis: + turns the weapon toward the line of the arm)
		poseStack.rotateDegrees(Axis.XP, -pose.grip());
	}
}
