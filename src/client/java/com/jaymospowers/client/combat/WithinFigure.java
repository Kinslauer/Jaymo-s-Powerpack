package com.jaymospowers.client.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The figure in the Within's editor ({@link WithinEditorScreen}) holds the weapon whose string is being edited, in the hand
 * its demo swing swings, though your own hands are empty there. Only while the figure itself is drawn: the stack is set
 * around that one draw and put on that render state alone, so you in the world (and the stance clips, which read your
 * real hands) are untouched.
 */
public final class WithinFigure {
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
}
