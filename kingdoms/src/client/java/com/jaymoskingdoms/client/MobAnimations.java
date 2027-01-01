package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.tactics.MobCombat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.illager.AbstractIllager;

/**
 * Better Combat's attack animations on mobs (the client half of {@link MobCombat}). Player Animation Library only
 * animates players' models, but its animation core is model-agnostic: {@link PalMobAnimator} plays the attack on a
 * controller of our own per mob and lays its bones onto the mob's humanoid (or illager) model after vanilla posed it
 * (the {@code ModelFeatureRenderer} and {@code LivingEntityRenderer} mixins), so armour and held items follow the swing.
 * <p>
 * Between swings, a mob holding a two-handed weapon holds it in both hands in the weapon's Better Combat pose
 * ({@link MobCombat#holdPose}, {@link PalMobAnimator#hold}), as a player does; and someone fishing plays the angler's poses
 * ({@code com.jaymoskingdoms.Anglers#pose}: our own animations in {@code assets/jaymoskingdoms/player_animations}).
 * <p>
 * This class never touches the library's classes; without it (or without Better Combat), mobs swing their arm as
 * vanilla does.
 */
public final class MobAnimations {
	/** Player Animation Library's mod id. */
	static final boolean PAL = FabricLoader.getInstance().isModLoaded("player_animation_library");

	/** The mob's animation for this frame (the library's controller, opaque here), on its render state. */
	static final RenderStateDataKey<Object> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:mob_swing");
	/** True while a PAL attack, Fiery clip or angling animation has the model: Powers' Java stances yield to it. */
	public static final RenderStateDataKey<Boolean> SWINGING = RenderStateDataKey.create(() -> "jaymoskingdoms:mob_swinging");

	private MobAnimations() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(MobCombat.MobSwing.TYPE, (payload, context) -> {
			// (a dodger's roll is our own keyframes, with or without the library: NpcRollPose)
			if (com.jaymoskingdoms.fight.tactics.NpcDodge.ROLL_ANIMATION.equals(payload.animation())) {
				if (!PAL || !FieryMobAnimations.roll(context.client(), payload.entityId(), payload.length(), payload.mirror())) {
					NpcRollPose.start(context.client(), payload.entityId(), payload.length(), payload.mirror());
				}
				return;
			}
			if (PAL && MobCombat.STOP_ANIMATION.equals(payload.animation())) {
				// (a feint drawn back: MobCombat.feint)
				PalMobAnimator.stop(payload.entityId());
			} else if (PAL) {
				PalMobAnimator.play(payload.entityId(), payload.animation(), payload.length(), payload.mirror(), payload.upswing(),
					payload.windup(), payload.heavy());
			}
		});
		NpcRollPose.register();
		if (PAL) {
			ClientTickEvents.END_CLIENT_TICK.register(client -> PalMobAnimator.tick(client.level));
		}
	}

	/** Render-state extraction: hands this frame's animation to the models (none for players: they have their own). */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (!PAL || entity instanceof Avatar) {
			state.setData(SWINGING, null);
			return;
		}
		if (rebuilt(entity)) {
			// (2026-12-09) Andy: a pillager's "axe was just floating", "the swings are not tethered to their arms". Fresh
			// Animations rebuilds the illagers and Entity Model Features draws their arms again as each part renders, after our
			// poses, while the held item had already taken its place from our posed arm: the axe hung where our swing or Fiery
			// stance put the hand, the arm where Fresh Animations did. A model a resource pack rebuilt is left to it, as the
			// golem and wolf are (Powers' EmfCompat#foreignRig), so the axe stays in the hand it draws.
			PalMobAnimator.stopFiery(entity.getId());
			state.setData(SWINGING, null);
			state.setData(KEY, null);
			return;
		}
		Object animation = PalMobAnimator.extract(entity, partialTicks);
		// a blade's swing leads with its point: Powers turns the held blade while a melee swing plays (BladeLead)
		BladeLeadMark.mark(state, entity.getId(), animation != null);
		boolean ported = false;
		if (com.jaymoskingdoms.fight.tactics.FightStances.person(entity)) {
			// (FightSkill) when a blow starts and ends, for the stance's windup and recovery (NpcStances)
			FieryMobAnimations.Clip stance = FieryMobAnimations.clip(entity);
			NpcStances.swinging(entity, animation != null, stance);
			FieryMobAnimations.Clip windup = animation != null ? NpcStances.windup(entity) : null;
			if (windup != null) {
				// the windup takes the first ticks of a string's first blow; the blow still lands when it always did
				Object drawn = PalMobAnimator.fiery(entity, windup, partialTicks);
				if (drawn != null) {
					animation = drawn;
					ported = true;
				}
			}
		}
		String angling = animation == null ? com.jaymoskingdoms.Anglers.pose(entity) : null;
		if (angling != null) {
			// fishing: casting, waiting on a bite, fighting a fish, swinging it in (Anglers)
			animation = PalMobAnimator.hold(entity, angling, partialTicks);
		}
		if (animation == null) {
			animation = PalMobAnimator.localRoll(entity, partialTicks);
			ported = animation != null;
		}
		if (animation == null) {
			FieryMobAnimations.Clip clip = NpcStances.adjust(entity, vindicator(entity, FieryMobAnimations.clip(entity)));
			if (clip != null) {
				animation = PalMobAnimator.fiery(entity, clip, partialTicks);
				ported = animation != null;
			}
			if (clip == null) {
				PalMobAnimator.stopFiery(entity.getId());
			}
		} else if (!ported) {
			PalMobAnimator.stopFiery(entity.getId());
		}
		state.setData(SWINGING, animation != null ? Boolean.TRUE : null);
		if (animation == null && !ported && entity instanceof net.minecraft.world.entity.Mob mob) {
			// between swings: a two-handed weapon held in both hands (MobCombat.holdPose)
			String pose = MobCombat.holdPose(mob);
			if (pose != null) {
				animation = PalMobAnimator.hold(entity, pose, partialTicks);
			}
		}
		if (animation != null && state instanceof IllagerRenderState illager) {
			// Separate arms must be visible for a Fiery pose; CROSSED would hide them behind the folded-arms model part.
			illager.armPose = AbstractIllager.IllagerArmPose.ATTACKING;
		}
		state.setData(KEY, animation);
	}

	/** (m9) The vindicator's combat stance clips (Spirit of Fight's, converted by {@code tools/sof_clips.py}): standing, walking. */
	static final String VINDICATOR_IDLE = "jaymoskingdoms:sof_vindicator_idle", VINDICATOR_WALK = "jaymoskingdoms:sof_vindicator_walk";
	/** How fast its legs must go to count as walking, and the fade between the two (ticks). */
	static final float VINDICATOR_WALKING = 0.15F;
	static final int VINDICATOR_FADE = 4;

	/**
	 * (Andy's Spirit of Fight pick m9, 2026-12-18) An angry vindicator stands and walks in its own combat stance, the axe
	 * ready, in place of the plain stance Fiery would give it; a guard, parry or stun Fiery chose still shows.
	 */
	static FieryMobAnimations.@org.jspecify.annotations.Nullable Clip vindicator(LivingEntity entity, FieryMobAnimations.@org.jspecify.annotations.Nullable Clip clip) {
		if (entity.getType() != net.minecraft.world.entity.EntityTypes.VINDICATOR || !(entity instanceof net.minecraft.world.entity.Mob mob)
			|| !mob.isAggressive() || clip != null && !clip.group().equals("stance")) {
			return clip;
		}
		boolean walking = entity.walkAnimation.speed() > VINDICATOR_WALKING;
		return new FieryMobAnimations.Clip(walking ? VINDICATOR_WALK : VINDICATOR_IDLE, "stance", 0L, 1.0F, VINDICATOR_FADE, false);
	}

	private static boolean emfLooked;
	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle foreignRig;

	/**
	 * Whether {@code entity}'s model is one a resource pack rebuilt (Fresh Animations' illagers): not a humanoid model and
	 * its parts Entity Model Features' own. Asked of Powers ({@code EmfCompat#foreignRig}); false without it or EMF.
	 */
	public static boolean rebuilt(LivingEntity entity) {
		if (!emfLooked) {
			emfLooked = true;
			try {
				foreignRig = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.EmfCompat"),
					"foreignRig", java.lang.invoke.MethodType.methodType(boolean.class, Model.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				foreignRig = null;
			}
		}
		if (foreignRig == null
			|| !(net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity) instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> renderer)) {
			return false;
		}
		try {
			return (boolean) foreignRig.invoke((Model<?>) renderer.getModel());
		} catch (Throwable e) {
			return false;
		}
	}

	private static boolean brokenLooked;
	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle brokenCheck;

	/**
	 * (2026-12-09) Whether {@code entity}'s posture is broken just now (Powers' {@code Vulnerable#broken}); false without
	 * Powers. A rebuilt rig shows it with {@code KneePose}, since its Fiery clip is left to Fresh Animations.
	 */
	public static boolean postureBroken(LivingEntity entity) {
		if (!brokenLooked) {
			brokenLooked = true;
			try {
				brokenCheck = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.Vulnerable"),
					"broken", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				brokenCheck = null;
			}
		}
		if (brokenCheck == null) {
			return false;
		}
		try {
			return (boolean) brokenCheck.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Right after a model was posed for this state: lays the attack animation over it. */
	public static void apply(Model<?> model, Object state) {
		if (!PAL || !(state instanceof LivingEntityRenderState living)) {
			return;
		}
		Object animation = living.getData(KEY);
		if (animation == null) {
			return;
		}
		if (model instanceof HumanoidModel<?> humanoid) {
			PalMobAnimator.pose(animation, humanoid.head, humanoid.body, humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg);
		} else if (model instanceof IllagerModel<?> && state instanceof IllagerRenderState && model instanceof IllagerParts parts) {
			// (the torso too: left standing, it stays behind while the head and arms lean off it)
			ModelPart root = model.root();
			PalMobAnimator.pose(animation, parts.jaymoskingdoms$head(), root.hasChild("body") ? root.getChild("body") : null, parts.jaymoskingdoms$rightArm(), parts.jaymoskingdoms$leftArm(),
				parts.jaymoskingdoms$rightLeg(), parts.jaymoskingdoms$leftLeg());
		}
	}

	/** An illager model's limbs (its fields are private; {@code IllagerModelAccessor} implements this). */
	public interface IllagerParts {
		ModelPart jaymoskingdoms$head();

		ModelPart jaymoskingdoms$rightArm();

		ModelPart jaymoskingdoms$leftArm();

		ModelPart jaymoskingdoms$rightLeg();

		ModelPart jaymoskingdoms$leftLeg();
	}
}
