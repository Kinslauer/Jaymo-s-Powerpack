package com.jaymospowers.client.combat;

import com.jaymospowers.core.finisher.Finishers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The figure in the Within's editor ({@link WithinEditorScreen}) holds the weapon whose string is being edited, in the hand
 * its demo swing swings, though your own hands are empty there. Only while the figure itself is drawn: the stack is set
 * around that one draw and put on that render state alone, so you in the world (and the stance clips, which read your
 * real hands) are untouched.
 * <p>
 * The Executions page's stands act out executions ({@link WithinFigures.Figure#execute}): the one finishing is played by
 * {@code FinisherPose} as anyone's finisher is ({@link #finish}), and the one being finished is turned, laid down or put
 * on a knee here ({@link #rotate}, {@link #kneels}).
 */
public final class WithinFigure {
	/** How a stand is posed as one side of an execution: turned (degrees about its feet), and lying (1 on its back, -1 face down, 0 not). */
	public record Demo(float turn, int lie) {
	}

	public static final RenderStateDataKey<Demo> DEMO = RenderStateDataKey.create(() -> "jaymospowers:within_demo");
	/** A lying stand raised off the ground by half its depth (blocks). */
	static final float LIE_LIFT = 0.15F;

	private static @Nullable Avatar drawing;
	private static ItemStack held = ItemStack.EMPTY;
	private static HumanoidArm arm = HumanoidArm.RIGHT;

	private WithinFigure() {
	}

	/** Around the figure's draw: {@code avatar} holds {@code stack} in {@code hand} (empty: as it is). */
	static void begin(Avatar avatar, ItemStack stack, HumanoidArm hand) {
		drawing = avatar;
		held = stack;
		arm = hand;
	}

	static void end() {
		drawing = null;
		held = ItemStack.EMPTY;
	}

	/** From ArmedAvatarRendererMixin, after the hands' items are on the render state. */
	public static void extract(Avatar entity, AvatarRenderState state) {
		state.setData(DEMO, entity instanceof WithinFigures.Figure figure ? figure.demo() : null);
		if (entity != drawing || held.isEmpty()) {
			return;
		}
		if (arm == HumanoidArm.RIGHT) {
			state.rightHandItemStack = held;
			Minecraft.getInstance().getItemModelResolver().updateForLiving(state.rightHandItemState, held, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, entity);
		} else {
			state.leftHandItemStack = held;
			Minecraft.getInstance().getItemModelResolver().updateForLiving(state.leftHandItemState, held, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, entity);
		}
	}

	/** The execution a stand of the editor acts out just now, as a finisher's state (null: none, or not one of them). */
	public static Finishers.@Nullable Finish finish(Entity entity) {
		return entity instanceof WithinFigures.Figure figure ? figure.finish(entity.level().getGameTime()) : null;
	}

	/** Whether {@code entity} is a stand of the editor kneeling as one whose guard broke. */
	public static boolean kneels(Entity entity) {
		return entity instanceof WithinFigures.Figure figure && figure.kneels();
	}

	/** From setupRotations, before a finisher's bend: a stand turned about its feet, and laid down. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		Demo demo = state.getData(DEMO);
		if (demo == null) {
			return;
		}
		poseStack.rotateDegrees(Axis.YP, demo.turn());
		if (demo.lie() != 0) {
			// (+X tips back onto the heels: on its back; the other way, face down)
			poseStack.translate(0.0F, LIE_LIFT, 0.0F);
			poseStack.rotateDegrees(Axis.XP, 90.0F * demo.lie());
		}
	}
}
