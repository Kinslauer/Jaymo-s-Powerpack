package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Weapons through the rift to a friend (stylish combat, Andy's pick {@code hand-off}): "Arsenal can toss a rift weapon to
 * an ally mid-fight; it lands in their hand." G (Return) while looking at an ally within {@link #RANGE}: the weapon in
 * hand goes into a rift by you and comes out of one by them, into their empty hand (else their pack). A Darktide ally can
 * swap to it inside a string like any swap ({@code combat.SwapString}). A pulled weapon still goes home when its time is up.
 */
public final class ArsenalHandOff {
	// ===== the knobs ================================================================================================
	static final double RANGE = 24.0;
	// ================================================================================================================

	private ArsenalHandOff() {
	}

	/** G: true when it was a toss to an ally in sight (the press is spent on it). */
	static boolean toss(ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		if (!ArsenalRack.rackable(held)) {
			return false;
		}
		ServerPlayer ally = allyInSight(player);
		if (ally == null) {
			return false;
		}
		ItemStack gift = held.copy();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		if (ally.getMainHandItem().isEmpty()) {
			ally.setItemInHand(InteractionHand.MAIN_HAND, gift);
		} else {
			ally.getInventory().placeItemBackInInventory(gift, Prediction.SERVER_ONLY);
		}
		rift(player);
		rift(ally);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.hand_off", gift.getHoverName(), ally.getDisplayName())
			.withStyle(ChatFormatting.LIGHT_PURPLE));
		ally.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.hand_off_got", gift.getHoverName(), player.getDisplayName())
			.withStyle(ChatFormatting.LIGHT_PURPLE));
		return true;
	}

	private static @Nullable ServerPlayer allyInSight(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
		BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 stop = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, stop, player.getBoundingBox().expandTowards(stop.subtract(eye)).inflate(1.0),
			e -> e instanceof ServerPlayer other && other != player && other.isAlive() && !other.isSpectator()
				&& (player.isAlliedTo(other) || com.jaymospowers.core.TeamTime.allied(player, other)), RANGE * RANGE);
		return hit != null && hit.getEntity() instanceof ServerPlayer ally ? ally : null;
	}

	/** A small rift at the weapon hand. */
	private static void rift(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.4, 0.0);
		level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 14, 0.12, 0.15, 0.12, 0.03);
		level.sendParticles(MagicFx.mote(MagicFx.VOID_COLOR, 1.3F), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.6F);
	}
}
