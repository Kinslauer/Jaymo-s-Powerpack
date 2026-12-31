package com.jaymospowers.client.fight;

import com.jaymospowers.mortal.gravitas.GrabAim;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Tells the server what the crosshair is on just before Grab and Carry's key goes ({@link GrabAim}): the same pick the attack and use
 * keys act on, so the grab takes the body or the block that is marked, the over-the-shoulder camera's included.
 */
public final class GrabAimClient {
	private GrabAimClient() {
	}

	/** Sends what {@code minecraft}'s crosshair is on now. Cheap: one small packet, only as a key goes down. */
	public static void send(Minecraft minecraft) {
		if (minecraft.player == null || !ClientPlayNetworking.canSend(GrabAim.Aim.TYPE)) {
			return;
		}
		HitResult hit = minecraft.hitResult;
		GrabAim.Aim aim;
		if (hit instanceof EntityHitResult entity && hit.getType() == HitResult.Type.ENTITY) {
			aim = new GrabAim.Aim(GrabAim.BODY, entity.getEntity().getId(), BlockPos.ZERO, 0);
		} else if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			aim = new GrabAim.Aim(GrabAim.BLOCK, -1, block.getBlockPos(), block.getDirection().get3DDataValue());
		} else {
			aim = new GrabAim.Aim(GrabAim.NOTHING, -1, BlockPos.ZERO, 0);
		}
		ClientPlayNetworking.send(aim);
	}
}
