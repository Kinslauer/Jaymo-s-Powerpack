package com.jaymoskingdoms.client;

import com.zigythebird.playeranim.animation.PlayerAnimResources;
import com.zigythebird.playeranim.util.RenderUtil;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.animation.AnimationController;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.animation.HumanoidAnimationController;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.animation.layered.modifier.SpeedModifier;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.zigythebird.playeranimcore.molang.MolangLoader;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The part of {@link MobAnimations} that uses Player Animation Library (only loaded when it is). One humanoid animation
 * controller per swinging mob, kept while it plays: the attack (an animation Better Combat ships, loaded by the library
 * from every resource pack's {@code player_animations}) is stretched over the swing's length, ticked with the game,
 * evaluated once a frame, and read bone by bone onto the model's parts.
 */
final class PalMobAnimator {
	/** The animated mobs on this client, by entity id. */
	private static final Map<Integer, Playing> PLAYING = new HashMap<>();
	/** The library's names for the humanoid bones, in {@link #pose}'s order. */
	private static final String[] BONES = {"head", "torso", "right_arm", "left_arm", "right_leg", "left_leg"};
	/** Set if the library can't be used as expected (then nothing is animated). */
	private static boolean broken;
	/** Mobs holding a two-handed weapon in both hands between swings ({@link #hold}), by entity id. */
	private static final Map<Integer, Held> HOLDING = new HashMap<>();
	/** Fiery stances, guards, parries, stuns and local NPC rolls, by entity id. */
	private static final Map<Integer, Fiery> FIERY = new HashMap<>();
	/** A hold not drawn for this long (client ticks: off screen, or a swing playing) is let go. */
	private static final int HOLD_FORGET_TICKS = 100;
	/** Client ticks counted, for {@link #HOLD_FORGET_TICKS}. */
	private static long ticks;

	private PalMobAnimator() {
	}

	// ===== the wind-up hold (Andy's pick t3, 2026-12-22) ==================================================================
	/**
	 * Where in its wind-up a swing is held: this share of the way to its blow (the swing's own frames), as far back as the
	 * clips draw the weapon before they start to bring it round.
	 */
	static final float HOLD_AT = 0.6F;
	/** How fast the draw back and the release run (the clip's own frames a tick: 1 is its own pace). */
	static final float DRAW_PACE = 1.0F, RELEASE_PACE = 1.0F;
	/** A heavy (red) swing draws the weapon this much further back while it's held (its arms' and body's turn from rest). */
	static final float HEAVY_DRAW = 1.25F;
	/** Ticks the heavy draw eases in and out over. */
	static final float HEAVY_EASE = 4.0F;
	// ====================================================================================================================

	/** A mob's controller, its speed (the stretch), its mirror (an off-hand blade's swing), and a bone to read each part through. */
	private static final class Playing {
		final HumanoidAnimationController controller;
		final SpeedModifier speed = new SpeedModifier(1.0F);
		final MirrorModifier mirror = new MirrorModifier();
		final PlayerAnimBone[] bones = new PlayerAnimBone[BONES.length];
		/**
		 * The wind-up hold, if this swing has one ({@code windup} > 0): the clip's frames to the blow ({@code hit}), where it
		 * is held ({@code peak}), its frames from the hold to the blow ({@code release}), how fast its recovery runs, the
		 * swing's ticks so far, and whether it's heavy (drawn further).
		 */
		int windup, elapsed;
		float hit, peak, release, after;
		boolean heavy;
		/** This frame's extra draw of a held heavy swing (0 to 1), set as it's extracted. */
		float draw;

		Playing() {
			this.controller = newController();
			this.controller.addModifierLast(this.speed);
			this.mirror.enabled = false;
			this.controller.addModifierLast(this.mirror);
			for (int i = 0; i < BONES.length; i++) {
				this.bones[i] = new PlayerAnimBone(BONES[i]);
			}
		}
	}

	/** A two-handed hold: its own controller looping the weapon's pose, which pose, and when it was last drawn. */
	private static final class Held {
		final Playing playing;
		final String pose;
		long seen;

		Held(Playing playing, String pose) {
			this.playing = playing;
			this.pose = pose;
		}
	}

	/** A Fiery controller and the event identity it last started. */
	private static final class Fiery {
		final Playing playing;
		final FieryMobAnimations.Clip clip;
		long seen;

		Fiery(Playing playing, FieryMobAnimations.Clip clip) {
			this.playing = playing;
			this.clip = clip;
		}
	}

	/**
	 * A humanoid controller with the library's own Molang engine, built reflectively: the engine's type lives in a
	 * library nested in Player Animation Library's jar, which isn't on our compile path. Triggered animations play
	 * whatever the state handler says, so it plays nothing on its own.
	 */
	private static HumanoidAnimationController newController() {
		try {
			Method create = MolangLoader.class.getMethod("createNewEngine", AnimationController.class);
			Function<Object, Object> engine = controller -> {
				try {
					return create.invoke(null, controller);
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException(e);
				}
			};
			AnimationController.AnimationStateHandler idle = (controller, data, setter) -> PlayState.STOP;
			return HumanoidAnimationController.class.getConstructor(AnimationController.AnimationStateHandler.class, Function.class)
				.newInstance(idle, engine);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Player Animation Library's humanoid controller has changed", e);
		}
	}

	/** The mob's swing playing stops where it is (a feint drawn back). */
	static void stop(int entityId) {
		PLAYING.remove(entityId);
	}

	/**
	 * Starts {@code animation} on the mob, stretched over {@code length} ticks; {@code mirror}ed (left for right) for an
	 * off-hand blade. With a {@code windup} (ticks to its blow; 0: none) the swing isn't just slowed through its wind-up: it is
	 * drawn back at its own pace to where it starts to come round ({@link #HOLD_AT}), held there, and let go just in time to
	 * land its blow ({@code upswing}: the share of the clip where the blow falls), so the body shows where it comes from
	 * (Andy's pick t3, 2026-12-22). A {@code heavy} one is drawn further back while held.
	 */
	static void play(int entityId, String animation, int length, boolean mirror, float upswing, int windup, boolean heavy) {
		Identifier id = Identifier.tryParse(animation);
		if (id == null) {
			return;
		}
		Animation anim = PlayerAnimResources.getAnimation(id);
		if (anim == null) {
			return;
		}
		if (broken) {
			return;
		}
		Playing playing;
		try {
			playing = PLAYING.computeIfAbsent(entityId, k -> new Playing());
		} catch (RuntimeException e) {
			// the library changed under us: mobs keep vanilla's swing from now on
			broken = true;
			com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Can't animate mobs' Better Combat swings", e);
			return;
		}
		float animLength = anim.data().<Number>get("endTick").map(Number::floatValue).orElse(anim.length());
		playing.speed.speed = Math.max(0.05F, animLength / Math.max(1, length));
		playing.mirror.enabled = mirror;
		playing.windup = 0;
		playing.heavy = heavy;
		if (windup > 0 && length > windup && upswing > 0.0F && upswing < 1.0F) {
			playing.windup = windup;
			playing.elapsed = 0;
			playing.hit = animLength * upswing;
			playing.peak = playing.hit * HOLD_AT;
			playing.release = playing.hit - playing.peak;
			playing.after = Math.max(0.05F, (animLength - playing.hit) / (length - windup));
			playing.speed.speed = Math.max(0.0F, frameAt(playing, 1) - frameAt(playing, 0));
		}
		playing.controller.triggerAnimation(anim);
	}

	/**
	 * Where in its clip (frames) a held swing is {@code t} ticks in: drawn back at {@link #DRAW_PACE} to its {@code peak}, held,
	 * let go at {@link #RELEASE_PACE} to reach its blow at its wind-up's end, then on through its recovery. A wind-up too short
	 * to hold in is only stretched, as before.
	 */
	private static float frameAt(Playing p, int t) {
		float draw = p.peak / DRAW_PACE, release = p.release / RELEASE_PACE;
		if (t >= p.windup) {
			return p.hit + (t - p.windup) * p.after;
		}
		if (draw + release > p.windup) {
			return p.hit * t / p.windup;
		}
		if (t <= draw) {
			return t * DRAW_PACE;
		}
		float letGo = p.windup - release;
		return t <= letGo ? p.peak : p.peak + (t - letGo) * RELEASE_PACE;
	}

	/** How far a held heavy swing is drawn further back just now (0 to 1), {@code partialTicks} into the tick. */
	private static float heavyDraw(Playing p, float partialTicks) {
		if (!p.heavy || p.windup <= 0) {
			return 0.0F;
		}
		float t = p.elapsed + partialTicks, release = p.release / RELEASE_PACE;
		float in = Mth.clamp(t / HEAVY_EASE, 0.0F, 1.0F);
		float out = Mth.clamp((p.windup - release - t) / HEAVY_EASE + 1.0F, 0.0F, 1.0F);
		return Math.min(in, out);
	}

	/** Starts or continues a Fiery clip. A finished one-off with the same key is not restarted on the next frame. */
	static @Nullable Object fiery(LivingEntity entity, FieryMobAnimations.Clip clip, float partialTicks) {
		Fiery fiery = begin(entity.getId(), clip, 0);
		if (fiery == null) {
			return null;
		}
		fiery.seen = ticks;
		if (!fiery.playing.controller.isActive()) {
			return null;
		}
		fiery.playing.controller.setupAnim(new AnimationData(velocity(entity), partialTicks, false));
		return fiery.playing;
	}

	/** A local NPC roll started by the existing MobSwing packet; zero speed means stretch the clip over length ticks. */
	static void fiery(int entityId, FieryMobAnimations.Clip clip, int length) {
		begin(entityId, clip, length);
	}

	/** The local roll takes precedence over the mob's usual fighting stance until its clip finishes. */
	static @Nullable Object localRoll(LivingEntity entity, float partialTicks) {
		Fiery fiery = FIERY.get(entity.getId());
		if (fiery == null || !fiery.clip.group().equals("roll")) {
			return null;
		}
		if (!fiery.playing.controller.isActive() || !entity.isAlive()) {
			FIERY.remove(entity.getId());
			return null;
		}
		fiery.seen = ticks;
		fiery.playing.controller.setupAnim(new AnimationData(velocity(entity), partialTicks, false));
		return fiery.playing;
	}

	static void stopFiery(int entityId) {
		Fiery fiery = FIERY.remove(entityId);
		if (fiery != null) {
			fiery.playing.controller.stopTriggeredAnimation();
			fiery.playing.controller.stop();
		}
	}

	private static @Nullable Fiery begin(int entityId, FieryMobAnimations.Clip clip, int length) {
		Fiery old = FIERY.get(entityId);
		if (old != null && old.clip.equals(clip)) {
			return old;
		}
		Identifier id = Identifier.tryParse(clip.id());
		Animation animation = id == null ? null : PlayerAnimResources.getAnimation(id);
		if (animation == null || broken) {
			return null;
		}
		try {
			Playing playing = old == null ? new Playing() : old.playing;
			playing.speed.speed = clip.speed() > 0.0F ? clip.speed() : animation.length() / Math.max(1, length);
			playing.mirror.enabled = clip.mirror();
			playing.controller.forceAnimationReset();
			if (old != null && old.clip.fade() > 0) {
				// (a fade in from where the last clip left the body, which the library drops once it's done. A fade out was
				// never dropped: it stayed on the controller and, once it ran past the new clip's length, hid every clip after)
				playing.controller.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(old.clip.fade(), EasingType.LINEAR), animation);
			} else {
				playing.controller.stopTriggeredAnimation();
				playing.controller.stop();
				playing.controller.triggerAnimation(animation);
			}
			Fiery now = new Fiery(playing, clip);
			now.seen = ticks;
			FIERY.put(entityId, now);
			return now;
		} catch (RuntimeException e) {
			broken = true;
			com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Can't play Fiery Combat's mob animations", e);
			return null;
		}
	}
	/**
	 * This frame's two-handed hold for the mob ({@code pose}, Better Combat's pose for its weapon, looped on a controller
	 * of its own), or null if the library can't play it.
	 */
	static @Nullable Object hold(LivingEntity entity, String pose, float partialTicks) {
		if (broken) {
			return null;
		}
		Held held = HOLDING.get(entity.getId());
		if (held == null || !held.pose.equals(pose) || !held.playing.controller.isActive()) {
			Identifier id = Identifier.tryParse(pose);
			Animation anim = id == null ? null : PlayerAnimResources.getAnimation(id);
			if (anim == null) {
				return null;
			}
			Playing playing;
			try {
				playing = new Playing();
			} catch (RuntimeException e) {
				broken = true;
				com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Can't animate mobs' two-handed holds", e);
				return null;
			}
			playing.controller.triggerAnimation(anim);
			held = new Held(playing, pose);
			HOLDING.put(entity.getId(), held);
		}
		held.seen = ticks;
		held.playing.controller.setupAnim(new AnimationData(velocity(entity), partialTicks, false));
		return held.playing;
	}

	static void tick(@Nullable ClientLevel level) {
		ticks++;
		if (level == null) {
			PLAYING.clear();
			HOLDING.clear();
			FIERY.clear();
			return;
		}
		for (Iterator<Map.Entry<Integer, Held>> it = HOLDING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, Held> entry = it.next();
			Entity entity = level.getEntity(entry.getKey());
			// (2026-12-09) a figure never put in the world (the life story's realm cards, a creator's preview) isn't in the
			// level: its hold is kept while it's drawn and played on, standing still. Dropped every tick, it was started afresh
			// every frame and never got past its first frame
			if (entity != null && !(entity instanceof LivingEntity living && living.isAlive()) || ticks - entry.getValue().seen > HOLD_FORGET_TICKS) {
				it.remove();
				continue;
			}
			entry.getValue().playing.controller.tick(new AnimationData(entity instanceof LivingEntity living ? velocity(living) : 0.0F, 1.0F, false));
		}
		for (Iterator<Map.Entry<Integer, Fiery>> it = FIERY.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, Fiery> entry = it.next();
			Entity entity = level.getEntity(entry.getKey());
			Fiery fiery = entry.getValue();
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || ticks - fiery.seen > HOLD_FORGET_TICKS) {
				it.remove();
				continue;
			}
			fiery.playing.controller.tick(new AnimationData(velocity(living), 1.0F, false));
		}
		if (PLAYING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<Integer, Playing>> it = PLAYING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, Playing> entry = it.next();
			Entity entity = level.getEntity(entry.getKey());
			Playing playing = entry.getValue();
			HumanoidAnimationController controller = playing.controller;
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || !controller.isActive()) {
				it.remove();
				continue;
			}
			if (playing.windup > 0) {
				// (the held wind-up: this tick's pace is how far its clip moves on to the next tick's frame)
				playing.speed.speed = Math.max(0.0F, frameAt(playing, playing.elapsed + 1) - frameAt(playing, playing.elapsed));
				playing.elapsed++;
			}
			controller.tick(new AnimationData(velocity(living), 1.0F, false));
		}
	}

	/** This frame's pose of the mob's animation (the handle {@link #pose} reads), or null when it isn't swinging. */
	static @Nullable Object extract(LivingEntity entity, float partialTicks) {
		Playing playing = PLAYING.get(entity.getId());
		if (playing == null || !playing.controller.isActive()) {
			return null;
		}
		playing.controller.setupAnim(new AnimationData(velocity(entity), partialTicks, false));
		playing.draw = heavyDraw(playing, partialTicks);
		return playing;
	}

	/** Lays the animation's bones onto the model's parts (any may be null: an illager has no body to bend). */
	static void pose(Object handle, @Nullable ModelPart head, @Nullable ModelPart body, @Nullable ModelPart rightArm,
		@Nullable ModelPart leftArm, @Nullable ModelPart rightLeg, @Nullable ModelPart leftLeg) {
		if (!(handle instanceof Playing playing)) {
			return;
		}
		ModelPart[] parts = {head, body, rightArm, leftArm, rightLeg, leftLeg};
		for (int i = 0; i < parts.length; i++) {
			ModelPart part = parts[i];
			if (part == null) {
				continue;
			}
			PlayerAnimBone bone = RenderUtil.copyVanillaPart(part, playing.bones[i]);
			playing.controller.get3DTransform(bone);
			RenderUtil.translatePartToBone(part, bone, part.getInitialPose());
			if (playing.draw > 0.0F && (i == 1 || i == 2 || i == 3)) {
				// (a held heavy swing: the body and arms turned further from rest, the weapon drawn further back)
				float k = 1.0F + (HEAVY_DRAW - 1.0F) * playing.draw;
				net.minecraft.client.model.geom.PartPose rest = part.getInitialPose();
				part.xRot = rest.xRot() + (part.xRot - rest.xRot()) * k;
				part.yRot = rest.yRot() + (part.yRot - rest.yRot()) * k;
				part.zRot = rest.zRot() + (part.zRot - rest.zRot()) * k;
			}
		}
	}

	private static float velocity(LivingEntity entity) {
		return (float) entity.getDeltaMovement().horizontalDistance();
	}
}
