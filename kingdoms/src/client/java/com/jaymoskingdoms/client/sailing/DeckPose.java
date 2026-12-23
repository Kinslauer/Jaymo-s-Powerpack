package com.jaymoskingdoms.client.sailing;

import com.jaymoskingdoms.ShipLife;
import com.jaymoskingdoms.client.MobAnimations;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.illager.AbstractIllager;

/**
 * A ship's hand at what they're at ({@link ShipLife#DOING}), laid over the pose the game gave them, on people's models and
 * on the illagers' own. An illager whose model a resource pack rebuilt ({@link MobAnimations#rebuilt}) keeps the pack's
 * arms: only the lean of the whole body, what's in the hand and its swings show there. Arm turns are the model's
 * (radians): x forward and up from hanging (negative), y in across the chest (right arm: negative), z out to the side
 * (right arm: positive).
 */
public final class DeckPose {
	/** This frame's {doing, age in ticks, 1 if the food's in the main hand}, on the render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:deck_pose");
	/** Legs out in front, sitting. */
	private static final float LEGS_OUT = -1.45F;
	/** How far the body leans over a rail and over a brush, and rocks at a haul (degrees). */
	private static final float RAIL = 8.0F, BRUSH = 12.0F, HEAVE = 7.0F;
	/** How fast the brush and the haul go (radians a tick). */
	private static final float SWEEP = 0.26F, PULL = 0.31F;

	private DeckPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer doing = entity.getAttached(ShipLife.DOING);
		state.setData(KEY, doing == null || doing <= 0 ? null : new float[] {doing, entity.tickCount + partialTicks + entity.getId() % 37,
			entity.getMainHandItem().has(DataComponents.FOOD) ? 1.0F : 0.0F,
			entity instanceof AbstractIllager && MobAnimations.rebuilt(entity) ? 1.0F : 0.0F});
	}

	/** (after {@code setupRotations}) The whole body leant over a rail or a brush, or rocking at a rope. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] data = state.getData(KEY);
		if (data == null || state.deathTime > 0.0F) {
			return;
		}
		float lean = switch ((int)data[0]) {
			case ShipLife.LEAN -> RAIL;
			case ShipLife.SWAB -> BRUSH;
			case ShipLife.HAUL -> HEAVE * Mth.sin(data[1] * PULL);
			default -> 0.0F;
		};
		if (lean != 0.0F) {
			poseStack.rotate(Axis.XP.rotationDegrees(-lean));
		}
	}

	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living)) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null || living.deathTime > 0.0F) {
			return;
		}
		if (model instanceof HumanoidModel<?> m) {
			pose(data, m.head, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg);
		} else if (data[3] == 0.0F && model instanceof MobAnimations.IllagerParts m) {
			pose(data, m.jaymoskingdoms$head(), m.jaymoskingdoms$rightArm(), m.jaymoskingdoms$leftArm(), m.jaymoskingdoms$rightLeg(),
				m.jaymoskingdoms$leftLeg());
		}
	}

	private static void pose(float[] data, ModelPart head, ModelPart right, ModelPart left, ModelPart rightLeg, ModelPart leftLeg) {
		float age = data[1];
		int doing = (int)data[0];
		if (doing == ShipLife.SIT || doing == ShipLife.EAT || doing == ShipLife.MEND) {
			set(rightLeg, LEGS_OUT, 0.12F, 0.04F);
			set(leftLeg, LEGS_OUT, -0.12F, -0.04F);
		}
		switch (doing) {
			case ShipLife.HELM -> {
				// both hands on the wheel, easing it over and back
				float turn = Mth.sin(age * 0.04F) * 0.14F;
				set(right, -1.2F + turn, -0.18F, 0.0F);
				set(left, -1.2F - turn, 0.18F, 0.0F);
			}
			case ShipLife.LEAN -> {
				// forearms on the rail, one foot behind the other
				set(right, -0.95F, -0.4F, 0.0F);
				set(left, -0.95F, 0.4F, 0.0F);
				set(rightLeg, 0.14F, 0.0F, 0.02F);
				set(leftLeg, 0.3F, 0.0F, -0.1F);
			}
			case ShipLife.SIT -> {
				// leant back on the hands
				set(right, 0.45F, 0.0F, 0.22F);
				set(left, 0.45F, 0.0F, -0.22F);
			}
			case ShipLife.EAT, ShipLife.EAT_STOOD -> {
				// up to the mouth and down again
				float up = 0.5F + 0.5F * Mth.sin(age * Mth.TWO_PI / 30.0F);
				float x = Mth.lerp(up, -0.95F, -1.95F), y = Mth.lerp(up, 0.2F, 0.55F);
				if (data[2] > 0.0F) {
					set(right, x, -y, 0.0F);
				} else {
					set(left, x, y, 0.0F);
				}
			}
			case ShipLife.SWAB -> {
				// both hands to the brush, pushed out and drawn back
				float stroke = Mth.sin(age * SWEEP);
				set(right, -0.75F - stroke * 0.3F, -0.35F, 0.0F);
				set(left, -0.95F - stroke * 0.3F, 0.45F, 0.0F);
				head.xRot = Math.max(head.xRot, 0.4F);
			}
			case ShipLife.MEND -> {
				// the work held in the lap, the needle hand drawing the thread out
				float draw = Math.max(0.0F, Mth.sin(age * 0.18F));
				set(left, -0.95F, 0.5F, 0.0F);
				set(right, -0.95F - draw * 0.45F, -0.5F + draw * 0.5F, 0.0F);
				head.xRot = Math.max(head.xRot, 0.45F);
			}
			case ShipLife.HAUL -> {
				// hand over hand on a rope overhead
				float pull = Mth.sin(age * PULL);
				set(right, -2.3F + pull * 0.65F, -0.15F, 0.0F);
				set(left, -2.3F - pull * 0.65F, 0.15F, 0.0F);
			}
			case ShipLife.LOOKOUT -> {
				if (Mth.sin(age * 0.012F) > 0.0F) {
					// a hand up to shade the eyes
					set(right, -2.25F + head.xRot, -0.55F + head.yRot, 0.0F);
				}
			}
			default -> {
			}
		}
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
