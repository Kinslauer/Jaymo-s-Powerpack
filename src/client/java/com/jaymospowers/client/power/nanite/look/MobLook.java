package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.mixin.LivingAnimationAccessor;
import com.jaymospowers.power.nanite.form.MobCopyRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A finished mob copy is drawn as the real mob: once the change is done, nothing gives it away (no cubes, no light,
 * no name). The copy's stand-in mob follows the player every frame: where they are, which way they face, how their
 * legs and arms move, what they hold and wear, when they're hurt.
 */
public final class MobLook {
	private MobLook() {
	}

	/** What to draw for a copying player this frame: the mob's own renderer and what it gathered. */
	public record Drawn(EntityRenderer<?, ?> renderer, EntityRenderState state) {
	}

	/** The slots the stand-in copies from the player (armor and hands; a player has no saddle or body armor). */
	private static final EquipmentSlot[] WORN = {
		EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
	};

	/** Gathers what to draw for this player's copy (null when they aren't copying a mob). */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static @Nullable Drawn extract(final Player player, final float partialTicks) {
		final Mob mob = MobCopyRules.standIn(player);
		if (mob == null) {
			return null;
		}
		follow(mob, player);
		final EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer((Entity) mob);
		final EntityRenderState state = renderer.createRenderState(mob, partialTicks);
		return new Drawn(renderer, state);
	}

	/** The stand-in takes the player's place: position, facing, animations, hurt flash, held items and armor. */
	private static void follow(final Mob mob, final Player player) {
		mob.setSilent(true);
		mob.setPos(player.getX(), player.getY(), player.getZ());
		mob.xo = player.xo;
		mob.yo = player.yo;
		mob.zo = player.zo;
		mob.xOld = player.xOld;
		mob.yOld = player.yOld;
		mob.zOld = player.zOld;
		mob.setYRot(player.getYRot());
		mob.yRotO = player.yRotO;
		mob.setXRot(player.getXRot());
		mob.xRotO = player.xRotO;
		mob.yBodyRot = player.yBodyRot;
		mob.yBodyRotO = player.yBodyRotO;
		mob.yHeadRot = player.yHeadRot;
		mob.yHeadRotO = player.yHeadRotO;
		final LivingAnimationAccessor mobAnimation = (LivingAnimationAccessor) mob;
		mobAnimation.nanotech$setWalkAnimation(player.walkAnimation);
		mobAnimation.nanotech$setSwingState(((LivingAnimationAccessor) player).nanotech$swingState());
		mob.tickCount = player.tickCount;
		mob.setOnGround(player.onGround());
		mob.hurtTime = player.hurtTime;
		mob.hurtDuration = player.hurtDuration;
		mob.deathTime = player.deathTime;
		mob.setInvisible(player.isInvisible());
		// drawing a bow (or eating, or blocking): a skeleton copy raises its bow like a real one taking aim
		mob.setAggressive(player.isUsingItem());
		for (EquipmentSlot slot : WORN) {
			final ItemStack wanted = player.getItemBySlot(slot);
			if (!ItemStack.matches(mob.getItemBySlot(slot), wanted)) {
				mob.setItemSlot(slot, wanted.copy());
			}
		}
	}

	/**
	 * Draws the copy where the player stands ({@code root} is the pose at their feet, {@code lift} undoes the drop
	 * the game gives a crouching player), with the mob's own shadow. A glowing player's copy glows the same.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void submit(
		final Drawn drawn, final PoseStack.Pose root, final float lift, final int outlineColor, final SubmitNodeCollector collector,
		final CameraRenderState camera
	) {
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(root);
		poseStack.translate(0.0F, lift, 0.0F);
		final EntityRenderState state = drawn.state();
		if (outlineColor != 0) {
			state.outlineColor = outlineColor;
		}
		((EntityRenderer) drawn.renderer()).submit(state, poseStack, collector, camera);
		if (state.shadowRadius > 0.0F && !state.shadowPieces.isEmpty()) {
			collector.submitShadow(poseStack, state.shadowRadius, state.shadowPieces);
		}
	}
}
