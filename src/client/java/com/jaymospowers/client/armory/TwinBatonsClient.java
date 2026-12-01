package com.jaymospowers.client.armory;

import com.jaymospowers.armory.TwinBatons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * The second of the twin batons ({@link TwinBatons}), drawn in the free hand: the off hand really is empty (the pair is
 * one item, so there is nothing there to drop or copy), so its look is put on the render state as if it held one. In
 * third person for everyone, in first person for you. While one is out on its throw the hand is drawn empty.
 */
public final class TwinBatonsClient {
	private TwinBatonsClient() {
	}

	/** From HeldItems.extract (LivingEntityRenderer.extractRenderState): a player holding the pair holds two. */
	static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (!(entity instanceof Player player) || !(state instanceof ArmedEntityRenderState armed) || !TwinBatons.showsSecond(player)) {
			return;
		}
		ItemStack second = player.getMainHandItem().copyWithCount(1);
		boolean offLeft = player.getMainArm() == HumanoidArm.RIGHT;
		if (offLeft) {
			armed.leftHandItemStack = second;
			Minecraft.getInstance().getItemModelResolver().updateForLiving(armed.leftHandItemState, second, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
		} else {
			armed.rightHandItemStack = second;
			Minecraft.getInstance().getItemModelResolver().updateForLiving(armed.rightHandItemState, second, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
		}
	}

	/** From TwinBatonsFirstPersonMixin, after your hands' render state is filled in: the free hand holds the second. */
	public static void firstPerson(LocalPlayer player, FirstPersonHandsAndItemsRenderState state) {
		if (!TwinBatons.showsSecond(player) || !state.offHandItem.isEmpty()) {
			return;
		}
		ItemStack second = player.getMainHandItem().copyWithCount(1);
		state.offHandItem = second;
		state.offHandHeight = 1.0F;
		state.oldOffHandHeight = 1.0F;
		ItemDisplayContext context = player.getMainArm() == HumanoidArm.RIGHT ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
		Minecraft.getInstance().getItemModelResolver().updateForTopItem(state.offHandRenderState, second, context, player.level(), player, player.getId() + context.ordinal());
	}
}
