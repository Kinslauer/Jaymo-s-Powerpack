package com.jaymoskingdoms.client.spirits;

import com.jaymoskingdoms.spirits.Move;
import com.jaymoskingdoms.spirits.Poses;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The spirit stepping out of its keeper to strike (Andy's picks, 2026-12-17, after his clips: "all 3 for the appropriate
 * attacks"). Which blows bring out what:
 * <ul>
 * <li><b>The whole figure</b> ({@link #WHOLE}): a blade's or a weapon's blow, an execution, the parry strike and any art from
 * level {@link #HIGH_ART} that lands. It rises out of its keeper's body on its own legs, strides out ahead to where the blow
 * lands ({@link #STEP_MIN} to {@link #STEP_MAX} blocks), strikes in a lunge with the blade's streak, then walks back into
 * them and is gone. Its arms aren't drawn at their back meanwhile ({@link #hidesArms}).</li>
 * <li><b>Beside them</b> ({@link #BESIDE}): a barrage or a flurry: it stands at their right hand on its legs, trading blows.</li>
 * <li><b>The arms alone</b>: everything else (reaching, holding, grabbing, Aegis, a fist's jab), drawn as before.</li>
 * </ul>
 * A blow that reaches further than {@link #FAR} blocks is a reach: the arms do it. Two as One has its own figure
 * ({@link AsOneFigure}), and the Quiet One has no body: neither steps out here. Nothing is kept: what is drawn is worked out
 * from the synced {@link SpiritState} (the pose and when it was shown) each frame, so every viewer sees the same.
 */
public final class SpiritStepOut {
	/** What a blow brings out. */
	static final int NONE = 0, WHOLE = 1, BESIDE = 2;
	/** The lowest level of art that brings the whole figure out. */
	static final int HIGH_ART = 9;
	/** How far it steps (blocks), and the reach past which the arms do it alone. */
	static final double STEP_MIN = 1.2, STEP_MAX = 2.4, FAR = 3.0;
	/** Whole: ticks after the blow lands that it swings through, then walks back; beside: how long it stays. */
	static final float FOLLOW = 6.0F, BACK = 8.0F, BESIDE_TICKS = 24.0F;
	/** Ticks it takes to rise out of its keeper before setting off, at the start of a blow that lands at once. */
	static final float RISE = 3.0F;
	/** Beside: how far to their right (blocks) and how fast it trades blows (blows a tick). */
	static final double BESIDE_RIGHT = 0.9;
	static final float BESIDE_RATE = 0.2F;
	/** The right arm's path in the figure, for the blade's streak; the shapes' key (entity id * 8 + this). */
	static final String BLADE = "body/figure_right_arm/";
	static final int KEY = 2;

	private SpiritStepOut() {
	}

	/** What {@code spirit}'s blow now brings out of its keeper (by its pose, its reach and the art being cast). */
	static int mode(SpiritState spirit) {
		if (spirit.show() == 0L || !spirit.out() || spirit.kind() == Spirits.QUIET || spirit.toggled(SpiritState.AS_ONE)) {
			return NONE;
		}
		int pose = spirit.pose();
		if (pose == Poses.BARRAGE || pose == Poses.FLURRY) {
			return BESIDE;
		}
		if (!SpiritRig.lands(pose) || spirit.reach() > FAR) {
			return NONE;
		}
		return switch (pose) {
			case Poses.SWORD, Poses.GREATSWORD, Poses.SPEAR, Poses.AXE, Poses.HAMMER, Poses.SLAM, Poses.FINISH -> WHOLE;
			default -> {
				Move move = Spirits.selected(spirit);
				yield move != null && move.level() >= HIGH_ART && move.pose() == pose ? WHOLE : NONE;
			}
		};
	}

	/** Ticks from the blow being shown to its end, for {@code mode}. */
	static float length(SpiritState spirit, int mode) {
		return mode == BESIDE ? BESIDE_TICKS : SpiritRig.hit(spirit.told()) + FOLLOW + BACK;
	}

	/** Whether {@code entity}'s spirit is stepped out whole now, so its arms aren't drawn at their back. */
	static boolean hidesArms(LivingEntity entity, SpiritState spirit, double now) {
		int mode = mode(spirit);
		if (mode != WHOLE) {
			return false;
		}
		double age = now - spirit.shownAt();
		return age >= 0.0 && age < length(spirit, mode);
	}

	/**
	 * Draws {@code entity}'s spirit stepped out, if a blow brings it out now, for a viewer who sees it. Returns whether it did,
	 * so the faint figure at their back isn't drawn as well.
	 */
	static boolean draw(LevelRenderContext context, Vec3 camera, LivingEntity entity, SpiritState spirit, float partial, double now) {
		int mode = mode(spirit);
		if (mode == NONE) {
			return false;
		}
		float age = (float)(now - spirit.shownAt());
		float length = length(spirit, mode);
		if (age < 0.0F || age >= length) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (entity.isInvisible() || !SpiritArms.visibleToAttuned(entity)
			|| entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson() && mode == BESIDE) {
			return mode == WHOLE;
		}
		int kind = spirit.kind();
		Vec3 at = entity.getPosition(partial);
		float yaw = Mth.rotLerp(partial, entity.yRotO, entity.getYRot()) * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
		float hit = SpiritRig.hit(spirit.told());
		double x, z;
		float strike, phase, stride, light;
		if (mode == BESIDE) {
			// at their right hand, trading blows
			x = at.x - fz * BESIDE_RIGHT;
			z = at.z + fx * BESIDE_RIGHT;
			strike = 1.0F;
			phase = age * BESIDE_RATE;
			stride = 0.0F;
			light = Mth.clamp(age / RISE, 0.0F, 1.0F) * Mth.clamp((length - age) / BACK, 0.0F, 1.0F);
		} else {
			// out to where the blow lands as it winds up, through the swing, then back into them
			double reach = Mth.clamp(spirit.reach() > 0 ? spirit.reach() - 0.8 : STEP_MIN, STEP_MIN, STEP_MAX);
			float out = age < hit ? Mth.clamp((age - Math.min(RISE, hit * 0.3F)) / Math.max(1.0F, hit - Math.min(RISE, hit * 0.3F)), 0.0F, 1.0F)
				: age < hit + FOLLOW ? 1.0F : 1.0F - (age - hit - FOLLOW) / BACK;
			out = out * out * (3.0F - 2.0F * out);
			x = at.x + fx * reach * out;
			z = at.z + fz * reach * out;
			// the swing: drawn back over the wind-up, thrown as it lands, recovered as it follows through
			phase = age < hit ? SpiritFigure.STRIKE_DRAW * age / Math.max(1.0F, hit)
				: SpiritFigure.STRIKE_DRAW + (1.0F - SpiritFigure.STRIKE_DRAW) * Math.min(1.0F, (age - hit) / FOLLOW);
			strike = age < hit + FOLLOW ? 1.0F : Math.max(0.0F, 1.0F - (age - hit - FOLLOW) / (BACK * 0.5F));
			// a stride out and a stride back; set in the lunge for the blow itself
			stride = age < hit ? 0.5F * out : age < hit + FOLLOW ? 0.0F : 0.5F + 0.5F * (age - hit - FOLLOW) / BACK;
			light = Mth.clamp(age / RISE, 0.0F, 1.0F) * Mth.clamp((length - age) / (BACK * 0.4F), 0.0F, 1.0F);
			strike = Math.min(strike, age < hit ? 0.6F + 0.4F * age / Math.max(1.0F, hit) : 1.0F);
		}
		float solid = SpiritManifest.solid(spirit.level());
		int color = GrueClient.tint(entity, SpiritArms.mix(Spirits.of(kind).color()));
		SpiritFigure.Frame frame = new SpiritFigure.Frame(kind, true, kind, Spirits.of(kind).size(spirit), 1.0F, 0.0F, -1.0F, 0.0F, 0.0F, false, strike,
			phase, 0.0F, false, 0.5F, stride);
		PoseStack pose = context.poseStack();
		pose.pushPose();
		pose.translate(x - camera.x, at.y - camera.y, z - camera.z);
		pose.scale(entity.getScale(), entity.getScale(), entity.getScale());
		pose.rotateDegrees(Axis.YP, 180.0F - yaw * Mth.RAD_TO_DEG);
		pose.scale(-1.0F, -1.0F, 1.0F);
		pose.scale(SpiritArms.PLAYER_SCALE, SpiritArms.PLAYER_SCALE, SpiritArms.PLAYER_SCALE);
		pose.translate(0.0F, SpiritArms.MODEL_DROP, 0.0F);
		int key = entity.getId() * 8 + KEY;
		Crystal.Shape shape = SpiritManifest.submit(context.submitNodeCollector(), pose, entity, frame, kind, light * solid * SpiritManifest.STAGE_LIGHT,
			SpiritManifest.CORE_ALPHA * light * solid, now, color, SpiritArms.ghost(color), BLADE, key);
		pose.popPose();
		SpiritManifest.drawn(key, color, camera);
		// the blade's streak, from its blow's throw to the end of its follow-through
		boolean swinging = mode == BESIDE ? (phase % 1.0F) > SpiritFigure.STRIKE_DRAW : age >= hit - 1.0F && age < hit + FOLLOW;
		if (swinging && shape.tip) {
			int edge = Crystal.edgeOf(color, SpiritManifest.EDGE_PALE);
			CrystalPieces.streak(key, shape.tipX + camera.x, shape.tipY + camera.y, shape.tipZ + camera.z, edge);
		}
		return true;
	}
}
