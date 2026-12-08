package com.jaymospowers.client.combat;

import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.client.stamina.EvadePose;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.Grip;
import com.jaymospowers.combat.WeaponKind;
import com.jaymospowers.stamina.Dodge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The client side of Fiery Combat's synced state. The shared server class is looked up by name so this client track also
 * compiles before the server track is integrated. The two channels stay separate: {@link Pose} drives bodies, while
 * {@link Feedback} is consumed independently by {@link FieryFeedback}; a hit sound or red flash never replaces a pose.
 * Weapon stances, guards, alternating parries, stun and rolls use fieryabyss's clips (see licenses/fiery-combat).
 */
public final class FieryCombatClient {
	static final boolean PAL = FabricLoader.getInstance().isModLoaded("player_animation_library");

	/** The body clip to play. Key distinguishes a new one-off event; speed 2.5 and fade 4 are Fiery's parry timing. */
	public record Clip(String id, String group, long key, float speed, int fade, boolean mirror) {
	}

	/** Mirrors FieryCombat.State without a compile-time dependency on the concurrent server track. */
	public record Pose(long at, int ticks, String action) {
	}

	/** Mirrors FieryCombat.Feedback. Sequence distinguishes feedback emitted on the same game tick. */
	public record Feedback(long at, int sequence, String action, float strength) {
	}

	/** The roll's travel direction, carried to the renderer for Fiery's one dynamic root-yaw expression. */
	private record Roll(float x, float z, boolean backward) {
	}

	private static final RenderStateDataKey<Roll> ROLL = RenderStateDataKey.create(() -> "jaymospowers:fiery_roll");

	private record Parry(long at, String action, int variant) {
	}

	private static final Map<Integer, Parry> PARRIES = new HashMap<>();
	private static boolean looked;
	private static @Nullable AttachmentType<Object> stateType, feedbackType, guardingType;
	private static @Nullable Method stateAt, stateTicks, stateAction, feedbackAt, feedbackSequence, feedbackAction, feedbackStrength;

	private FieryCombatClient() {
	}

	public static void init() {
		FieryFeedback.init();
		if (PAL) {
			FieryAnimations.init();
		}
	}

	/** Carries the local-or-synced roll onto the avatar's render state. */
	public static void extractRoll(Avatar avatar, AvatarRenderState state) {
		Roll roll = null;
		if (PAL && avatar instanceof Player player) {
			Dodge.Rolling rolling = EvadePose.currentRoll(player);
			if (rolling != null && !Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY))) {
				double ahead = -rolling.x() * Mth.sin(state.bodyRot * Mth.DEG_TO_RAD)
					+ rolling.z() * Mth.cos(state.bodyRot * Mth.DEG_TO_RAD);
				roll = new Roll(rolling.x(), rolling.z(), ahead < Dodge.BACKWARD_COS);
			}
		}
		state.setData(ROLL, roll);
	}

	/** Fiery's roll root yaw is the travel direction relative to the body; its backward clip needs no such turn. */
	public static void rotateRoll(AvatarRenderState state, PoseStack poseStack, float bodyRot) {
		Roll roll = state.getData(ROLL);
		Minecraft minecraft = Minecraft.getInstance();
		if (roll == null || roll.backward() || minecraft.player != null && state.id == minecraft.player.getId()
			&& minecraft.options.getCameraType().isFirstPerson()) {
			return;
		}
		float yaw = -bodyRot + (float) Math.toDegrees(Mth.atan2(roll.x(), -roll.z())) - 180.0F;
		poseStack.rotate(Axis.YP.rotationDegrees(yaw));
	}

	/** Whether the old Java guard/stance should leave this player's model to the ported clip this frame. */
	public static boolean overrides(Player player) {
		return PAL && !(player == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson())
			&& clip(player) != null;
	}

	/** Fiery's roll playing on this player: used to keep our previous keyed roll from being applied over it. */
	public static boolean rollPlaying(Player player) {
		Clip clip = PAL ? clip(player) : null;
		return clip != null && clip.group().equals("roll");
	}

	/** The current clip for a player or humanoid NPC, or null to leave vanilla and our other motions alone. */
	public static @Nullable Clip clip(LivingEntity entity) {
		if (!entity.isAlive() || entity.isPassenger() || entity.isSwimming() || entity.isFallFlying()) {
			return null;
		}
		if (entity instanceof Player player) {
			Dodge.Rolling rolling = EvadePose.currentRoll(player);
			if (rolling != null && !Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY))) {
				double ahead = -rolling.x() * Mth.sin(player.getYRot() * Mth.DEG_TO_RAD)
					+ rolling.z() * Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);
				String name = ahead < Dodge.BACKWARD_COS ? "fiery_roll_backward" : "fiery_roll";
				float speed = (float) (20.0 / Dodge.drawn(Dodge.ROLL));
				return new Clip("jaymospowers:" + name, "roll", rolling.start(), speed, 0, false);
			}
		}
		String weapon = weapon(entity);
		Pose pose = pose(entity);
		if (active(entity, pose)) {
			String action = pose.action();
			if (weapon != null && (action.equals("parry") || action.equals("perfect_parry"))) {
				int variant = parry(entity, pose);
				return new Clip("jaymospowers:fiery_" + weapon + "_parry_" + variant, "parry", pose.at(), 2.5F, 4,
					entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			}
			if (action.equals("stunned") || action.equals("recoil") || action.equals("clash_draw")) {
				return new Clip("jaymospowers:fiery_stunned", action, pose.at(), action.equals("stunned") ? 1.0F : 1.5F, 2, false);
			}
		}
		if (entity instanceof Player player) {
			if (CombatAnimCompat.attack(player) != null || player.isSwinging()
				|| com.jaymospowers.client.freerun.CoreMotionClient.active(player) || com.jaymospowers.combat.Seize.grappling(player)) {
				return null;
			}
			if (player instanceof net.minecraft.client.player.AbstractClientPlayer avatar) {
				String motion = com.jaymospowers.client.compat.ComboClashClient.motion(avatar);
				if (motion != null && !motion.equals("run") && !motion.equals("jump") && !motion.equals("fall")) {
					return null;
				}
			}
		}
		if (weapon == null || !CombatStance.fighting(entity) || entity.isUsingItem() && !guarding(entity)) {
			return null;
		}
		boolean guard = guarding(entity);
		boolean moving = entity.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
		String name = "fiery_" + weapon + "_" + (moving ? "move" : "base") + (guard ? "_guard" : "_pose");
		return new Clip("jaymospowers:" + name, guard ? "guard" : "stance", 0L, 1.0F, 0,
			entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
	}

	private static boolean active(LivingEntity entity, @Nullable Pose pose) {
		if (pose == null) {
			return false;
		}
		long age = entity.level().getGameTime() - pose.at();
		return age >= 0L && age < Math.max(1, pose.ticks());
	}

	private static int parry(LivingEntity entity, Pose pose) {
		Parry old = PARRIES.get(entity.getId());
		if (old != null && old.at() == pose.at() && old.action().equals(pose.action())) {
			return old.variant();
		}
		int variant = old == null || old.variant() == 2 ? 1 : 2;
		if (PARRIES.size() > 512) {
			PARRIES.clear();
		}
		PARRIES.put(entity.getId(), new Parry(pose.at(), pose.action(), variant));
		return variant;
	}

	/** Fiery's four animation sets, from our weapon classification. Null means no weapon stance. */
	public static @Nullable String weapon(LivingEntity entity) {
		if (entity instanceof Player player && Grip.kind(player) == com.jaymospowers.combat.Armed.Kind.TWO_HAND) {
			return "greatsword";
		}
		WeaponKind kind = WeaponKind.of(entity.getMainHandItem());
		if (kind == null) {
			return entity.getMainHandItem().isEmpty() && CombatStance.fighting(entity) ? "gauntlet" : null;
		}
		return switch (kind) {
			case DAGGER, RAPIER -> "rapier";
			case GREATSWORD, POLEARM, POLEHAMMER, SPEAR, STAFF -> "greatsword";
			case FIST, CLAW -> "gauntlet";
			default -> "sword";
		};
	}

	/** The server's explicit all-watchers guard state, falling back to the existing ordinary held block. */
	public static boolean guarding(LivingEntity entity) {
		lookup();
		if (guardingType != null) {
			Boolean value = (Boolean) entity.getAttached(guardingType);
			if (value != null) {
				return value;
			}
		}
		return entity instanceof Player player ? Guard.raised(player)
			: entity.isUsingItem() && Guard.weaponGuard(entity.getUseItem());
	}

	public static @Nullable Pose pose(LivingEntity entity) {
		lookup();
		if (stateType == null) {
			return null;
		}
		Object value = entity.getAttached(stateType);
		if (value == null || stateAt == null || stateTicks == null || stateAction == null) {
			return null;
		}
		try {
			return new Pose((long) stateAt.invoke(value), (int) stateTicks.invoke(value), (String) stateAction.invoke(value));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	public static @Nullable Feedback feedback(LivingEntity entity) {
		lookup();
		if (feedbackType == null) {
			return null;
		}
		Object value = entity.getAttached(feedbackType);
		if (value == null || feedbackAt == null || feedbackSequence == null || feedbackAction == null || feedbackStrength == null) {
			return null;
		}
		try {
			return new Feedback((long) feedbackAt.invoke(value), (int) feedbackSequence.invoke(value),
				(String) feedbackAction.invoke(value), (float) feedbackStrength.invoke(value));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private static void lookup() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> fiery = Class.forName("com.jaymospowers.combat.FieryCombat");
			stateType = attachment(fiery.getField("STATE"));
			feedbackType = attachment(fiery.getField("FEEDBACK"));
			guardingType = attachment(fiery.getField("GUARDING"));
			Class<?> stateRecord = Class.forName("com.jaymospowers.combat.FieryCombat$State");
			stateAt = stateRecord.getMethod("at");
			stateTicks = stateRecord.getMethod("ticks");
			stateAction = stateRecord.getMethod("action");
			Class<?> feedbackRecord = Class.forName("com.jaymospowers.combat.FieryCombat$Feedback");
			feedbackAt = feedbackRecord.getMethod("at");
			feedbackSequence = feedbackRecord.getMethod("sequence");
			feedbackAction = feedbackRecord.getMethod("action");
			feedbackStrength = feedbackRecord.getMethod("strength");
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			stateType = null;
			feedbackType = null;
			guardingType = null;
		}
	}

	@SuppressWarnings("unchecked")
	private static @Nullable AttachmentType<Object> attachment(Field field) throws IllegalAccessException {
		return field.get(null) instanceof AttachmentType<?> type ? (AttachmentType<Object>) type : null;
	}
}
